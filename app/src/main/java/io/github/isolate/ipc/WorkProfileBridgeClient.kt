package io.github.isolate.ipc

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.os.IBinder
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
 * Automatically handles Binder death and retries once while the Work Profile warms up.
 */
class WorkProfileBridgeClient(private val appContext: Context) {

    private val mutex = Mutex()

    @Volatile
    private var activityRef: WeakReference<Activity>? = null

    @Volatile
    private var controller: IWorkProfileController? = null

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

    suspend fun getOrConnect(): IWorkProfileController? = mutex.withLock {
        val current = controller
        if (current != null && current.asBinder().isBinderAlive) {
            return@withLock current
        }
        controller = null

        val activity = activityRef?.get()?.takeIf { !it.isFinishing && !it.isDestroyed }
        val launcherContext: Context = activity ?: appContext

        repeat(2) { attempt ->
            val connected = attemptConnect(launcherContext)
            if (connected != null && connected.asBinder().isBinderAlive) {
                controller = connected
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

        // Verify Android resolves the IntentForwarderActivity cross-profile target before launching.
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
        if (resolved == null) {
            return null
        }

        val started = runCatching {
            launcherContext.startActivity(bridgeIntent)
        }.isSuccess
        if (!started) {
            return null
        }

        return withTimeoutOrNull(CONNECT_TIMEOUT_MS) {
            deferred.await()
        }
    }

    fun clear() {
        val current = controller
        controller = null
        runCatching { current?.asBinder()?.unlinkToDeath(deathRecipient, 0) }
    }

    companion object {
        private const val CONNECT_TIMEOUT_MS = 4_000L
        private const val RETRY_DELAY_MS = 350L
    }
}
