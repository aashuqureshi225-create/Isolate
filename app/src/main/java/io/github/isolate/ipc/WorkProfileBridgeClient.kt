package io.github.isolate.ipc

import android.app.Activity
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.os.IBinder
import android.util.Log
import io.github.isolate.admin.WorkProfilePolicyManager
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import java.lang.ref.WeakReference

/**
 * Connects the Personal (Main) instance of Isolate to the Work Profile's
 * Profile Owner stub over the private one-way ACTION_WORK_IPC_BRIDGE filter.
 *
 * Automatically handles Binder death, retries once during cold start,
 * explicitly targets Android's IntentForwarderActivity, and exposes [lastError]
 * for transparent troubleshooting on OEM ROMs.
 */
class WorkProfileBridgeClient(private val appContext: Context) {

    private val mutex = Mutex()

    @Volatile
    private var activityRef: WeakReference<Activity>? = null

    @Volatile
    private var controller: IWorkProfileController? = null

    @Volatile
    var lastError: String? = null
        private set

    private val deathRecipient = IBinder.DeathRecipient {
        controller = null
    }

    fun attachActivity(activity: Activity) {
        activityRef = WeakReference(activity)
    }

    fun detachActivity(activity: Activity) {
        if (activityRef?.get() === activity) {
            activityRef = null
        }
    }

    fun isConnected(): Boolean {
        return controller?.asBinder()?.isBinderAlive == true
    }

    fun getActiveActivity(): Activity? {
        return activityRef?.get()?.takeIf { !it.isFinishing && !it.isDestroyed }
    }

    suspend fun forceReconnect(): IWorkProfileController? {
        clear()
        return getOrConnect()
    }

    suspend fun getOrConnect(): IWorkProfileController? = mutex.withLock {
        val current = controller
        if (current != null && current.asBinder().isBinderAlive) {
            lastError = null
            return@withLock current
        }
        controller = null

        val activity = activityRef?.get()?.takeIf { !it.isFinishing && !it.isDestroyed }
        val launcherContext: Context = activity ?: appContext

        repeat(2) { attempt ->
            val connected = attemptConnect(launcherContext)
            if (connected != null && connected.asBinder().isBinderAlive) {
                controller = connected
                lastError = null
                return@withLock connected
            }
            if (attempt == 0) {
                delay(RETRY_DELAY_MS)
            }
        }
        null
    }

    private suspend fun attemptConnect(launcherContext: Context): IWorkProfileController? {
        val deferred = CompletableDeferred<IWorkProfileController?>()

        val receiver = object : IWorkProfileResultCallback.Stub() {
            override fun onControllerReady(binder: IBinder?) {
                if (binder == null) {
                    lastError = "Work Profile returned a null Binder"
                    deferred.complete(null)
                    return
                }
                val iface = IWorkProfileController.Stub.asInterface(binder)
                runCatching { binder.linkToDeath(deathRecipient, 0) }
                deferred.complete(iface)
            }
        }

        val bundle = Bundle().apply {
            putBinder(WorkProfileBridgeActivity.EXTRA_RESULT_BINDER, receiver.asBinder())
        }
        val bridgeIntent = Intent(WorkProfilePolicyManager.ACTION_WORK_IPC_BRIDGE).apply {
            addCategory(Intent.CATEGORY_DEFAULT)
            putExtra(WorkProfileBridgeActivity.EXTRA_BRIDGE_BUNDLE, bundle)
            addFlags(Intent.FLAG_ACTIVITY_NO_ANIMATION or Intent.FLAG_ACTIVITY_EXCLUDE_FROM_RECENTS)
            if (launcherContext !is Activity) {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        }

        val queryNotes = mutableListOf<String>()
        val candidates = findBridgeCandidates(bridgeIntent, queryNotes)

        val forwarder = candidates.firstOrNull { it.activityInfo.packageName == "android" }
            ?: candidates.firstOrNull()

        var routeLabel = "implicit"
        val started: Result<Unit> = if (forwarder != null) {
            routeLabel = "${forwarder.activityInfo.packageName}/${forwarder.activityInfo.name}"
            bridgeIntent.component = ComponentName(
                forwarder.activityInfo.packageName,
                forwarder.activityInfo.name
            )
            val explicitAttempt = runCatching { launcherContext.startActivity(bridgeIntent) }
            if (explicitAttempt.isSuccess) {
                explicitAttempt
            } else {
                // Retry implicitly in case an OEM forwards differently when component is unset.
                val explicitErr = explicitAttempt.exceptionOrNull()
                queryNotes += "explicitErr=${explicitErr?.javaClass?.simpleName}"
                bridgeIntent.component = null
                routeLabel = "implicit-after-$routeLabel"
                runCatching { launcherContext.startActivity(bridgeIntent) }
            }
        } else {
            // Even if queryIntentActivities returns empty (OEM query-filtering quirk on Android 17),
            // attempt an implicit startActivity once to capture the real framework exception.
            bridgeIntent.component = null
            runCatching { launcherContext.startActivity(bridgeIntent) }
        }

        if (started.isFailure) {
            val err = started.exceptionOrNull()
            val noteSuffix = if (queryNotes.isNotEmpty()) " [${queryNotes.joinToString(", ")}]" else ""
            lastError = when (err) {
                is android.content.ActivityNotFoundException ->
                    "Work bridge not registered yet (v${io.github.isolate.BuildConfig.VERSION_NAME}, sdk=${Build.VERSION.SDK_INT}). Open Work Isolate once, then tap Retry.$noteSuffix"
                is SecurityException ->
                    "Work bridge blocked (${err.message ?: "signature mismatch"}). Update Work Isolate to v${io.github.isolate.BuildConfig.VERSION_NAME}.$noteSuffix"
                else ->
                    "Could not start bridge ($routeLabel): ${err?.javaClass?.simpleName}: ${err?.message}$noteSuffix"
            }
            Log.w(TAG, lastError.orEmpty())
            return null
        }

        val result = withTimeoutOrNull(CONNECT_TIMEOUT_MS) {
            deferred.await()
        }
        if (result == null && lastError == null) {
            lastError = "Bridge handshake timed out ($routeLabel, v${io.github.isolate.BuildConfig.VERSION_NAME}, sdk=${Build.VERSION.SDK_INT}). Open Work Isolate once or check background restrictions."
            Log.w(TAG, lastError.orEmpty())
        }
        return result
    }

    private fun findBridgeCandidates(
        bridgeIntent: Intent,
        notes: MutableList<String>
    ): List<android.content.pm.ResolveInfo> {
        val flagOptions = listOf(
            PackageManager.MATCH_DEFAULT_ONLY to "default",
            0 to "zero",
            PackageManager.MATCH_ALL to "all"
        )
        for ((flag, name) in flagOptions) {
            val matches = runCatching {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    appContext.packageManager.queryIntentActivities(
                        bridgeIntent,
                        PackageManager.ResolveInfoFlags.of(flag.toLong())
                    )
                } else {
                    @Suppress("DEPRECATION")
                    appContext.packageManager.queryIntentActivities(bridgeIntent, flag)
                }
            }.getOrElse { t ->
                notes += "q_$name=${t.javaClass.simpleName}"
                emptyList()
            }
            if (matches.isNotEmpty()) {
                notes += "q_$name=${matches.size}"
                return matches
            }
        }
        val resolved = runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                appContext.packageManager.resolveActivity(
                    bridgeIntent,
                    PackageManager.ResolveInfoFlags.of(PackageManager.MATCH_DEFAULT_ONLY.toLong())
                )
            } else {
                @Suppress("DEPRECATION")
                appContext.packageManager.resolveActivity(bridgeIntent, PackageManager.MATCH_DEFAULT_ONLY)
            }
        }.getOrNull()
        if (resolved != null) {
            notes += "resolve=1"
            return listOf(resolved)
        }
        notes += "q=0"
        return emptyList()
    }

    fun clear() {
        val current = controller
        controller = null
        lastError = null
        runCatching { current?.asBinder()?.unlinkToDeath(deathRecipient, 0) }
    }

    companion object {
        private const val TAG = "IsolateBridge"
        private const val CONNECT_TIMEOUT_MS = 4_000L
        private const val RETRY_DELAY_MS = 350L
    }
}
