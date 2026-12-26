package io.github.isolate.installer

import android.app.PendingIntent
import android.app.admin.DevicePolicyManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageInstaller
import android.os.Build
import android.os.ParcelFileDescriptor
import android.os.UserManager
import android.system.Os
import android.system.OsConstants
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.withTimeoutOrNull
import java.io.FileInputStream
import java.util.UUID

/**
 * Installs (via split-aware APK stream) and uninstalls packages inside the Work Profile
 * using Android's PackageInstaller API.
 *
 * When Android requires user confirmation (STATUS_PENDING_USER_ACTION), this class stores a
 * Work-scoped PendingIntent instead of calling startActivity() from a background Work process
 * (which Android 14-17 silently drops under BAL rules). Foreground Personal/Work UI then
 * launches that confirmation immediately.
 */
class ApkSessionInstaller(private val context: Context) {

    suspend fun installFromFileDescriptors(
        packageName: String?,
        apkDescriptors: List<ParcelFileDescriptor>
    ): Result<Unit> {
        val displayName = packageName?.takeIf { it.isNotBlank() } ?: "APK"
        val diagPrefix = buildInstallDiag(displayName, apkDescriptors.size)
        if (apkDescriptors.isEmpty()) {
            return Result.failure(IllegalArgumentException("No APK streams supplied ($diagPrefix)"))
        }

        val packageInstaller = context.packageManager.packageInstaller
        val action = "$ACTION_INSTALL_PREFIX.${UUID.randomUUID()}"
        val deferred = CompletableDeferred<Result<Unit>>()
        var stage = "register_receiver"
        var totalBytesWritten = 0L

        val receiver = object : BroadcastReceiver() {
            override fun onReceive(ctx: Context?, intent: Intent?) {
                val status = intent?.getIntExtra(
                    PackageInstaller.EXTRA_STATUS,
                    PackageInstaller.STATUS_FAILURE
                ) ?: PackageInstaller.STATUS_FAILURE
                val message = intent?.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE)
                val otherPkg = intent?.getStringExtra(PackageInstaller.EXTRA_OTHER_PACKAGE_NAME)

                when (status) {
                    PackageInstaller.STATUS_SUCCESS -> {
                        clearPendingConfirmation()
                        deferred.complete(Result.success(Unit))
                    }
                    PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                        val confirmIntent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                            intent?.getParcelableExtra(Intent.EXTRA_INTENT, Intent::class.java)
                        } else {
                            @Suppress("DEPRECATION")
                            intent?.getParcelableExtra(Intent.EXTRA_INTENT)
                        }
                        if (confirmIntent != null) {
                            confirmIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                            val sessionIdExtra = intent?.getIntExtra(
                                PackageInstaller.EXTRA_SESSION_ID,
                                0
                            ) ?: 0
                            val piFlags = PendingIntent.FLAG_UPDATE_CURRENT or
                                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                                    PendingIntent.FLAG_IMMUTABLE
                                } else {
                                    0
                                }
                            pendingConfirmIntent = confirmIntent
                            pendingConfirmPendingIntent = runCatching {
                                PendingIntent.getActivity(context, sessionIdExtra, confirmIntent, piFlags)
                            }.getOrNull()
                            deferred.complete(
                                Result.failure(
                                    IllegalStateException("$PENDING_USER_ACTION_PREFIX$displayName")
                                )
                            )
                        } else {
                            deferred.complete(
                                Result.failure(
                                    IllegalStateException("System confirmation required but no intent returned ($diagPrefix)")
                                )
                            )
                        }
                    }
                    else -> {
                        val otherNote = otherPkg?.takeIf { it.isNotBlank() }?.let { " other=$it" }.orEmpty()
                        val rawMsg = message?.takeIf { it.isNotBlank() }
                        val desc = describeStatus(status, displayName)
                        deferred.complete(
                            Result.failure(
                                IllegalStateException(
                                    if (rawMsg != null) "$desc · $rawMsg$otherNote [$diagPrefix bytes=$totalBytesWritten]"
                                    else "$desc (status=$status)$otherNote [$diagPrefix bytes=$totalBytesWritten]"
                                )
                            )
                        )
                    }
                }
            }
        }

        var sessionId = -1
        return try {
            ContextCompat.registerReceiver(
                context,
                receiver,
                IntentFilter(action),
                ContextCompat.RECEIVER_NOT_EXPORTED
            )

            stage = "create_session"
            val params = PackageInstaller.SessionParams(
                PackageInstaller.SessionParams.MODE_FULL_INSTALL
            ).apply {
                if (!packageName.isNullOrBlank()) {
                    setAppPackageName(packageName)
                }
                setInstallReason(android.content.pm.PackageManager.INSTALL_REASON_USER)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED)
                }
            }
            sessionId = packageInstaller.createSession(params)

            stage = "open_session"
            val session = packageInstaller.openSession(sessionId)

            session.use { activeSession ->
                apkDescriptors.forEachIndexed { index, pfd ->
                    stage = "write_apk_$index"
                    runCatching { Os.lseek(pfd.fileDescriptor, 0L, OsConstants.SEEK_SET) }
                    val sizeBytes = pfd.statSize.takeIf { it > 0L } ?: -1L
                    val entryName = if (index == 0) "base.apk" else "split_$index.apk"
                    pfd.dup().use { dup ->
                        FileInputStream(dup.fileDescriptor).use { input ->
                            activeSession.openWrite(entryName, 0, sizeBytes).use { output ->
                                totalBytesWritten += input.copyTo(output)
                                output.flush()
                                activeSession.fsync(output)
                            }
                        }
                    }
                }

                stage = "commit_session"
                val resultIntent = Intent(action).setPackage(context.packageName)
                val flags = PendingIntent.FLAG_UPDATE_CURRENT or
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                        PendingIntent.FLAG_MUTABLE
                    } else {
                        0
                    }
                val pendingIntent = PendingIntent.getBroadcast(
                    context,
                    sessionId,
                    resultIntent,
                    flags
                )
                activeSession.commit(pendingIntent.intentSender)
            }

            stage = "await_status"
            withTimeoutOrNull(INSTALL_TIMEOUT_MS) {
                deferred.await()
            } ?: Result.failure(
                IllegalStateException(
                    "Timed out waiting for installer status [$diagPrefix bytes=$totalBytesWritten]"
                )
            )
        } catch (t: Throwable) {
            if (sessionId != -1) {
                runCatching { packageInstaller.abandonSession(sessionId) }
            }
            Result.failure(
                IllegalStateException(
                    "stage=$stage ${t.javaClass.simpleName}: ${t.message ?: "(no message)"} [$diagPrefix bytes=$totalBytesWritten]",
                    t
                )
            )
        } finally {
            apkDescriptors.forEach { runCatching { it.close() } }
            runCatching { context.unregisterReceiver(receiver) }
        }
    }

    suspend fun uninstall(packageName: String): Result<Unit> {
        val packageInstaller = context.packageManager.packageInstaller
        val action = "$ACTION_UNINSTALL_PREFIX.${UUID.randomUUID()}"
        val deferred = CompletableDeferred<Result<Unit>>()

        val receiver = object : BroadcastReceiver() {
            override fun onReceive(ctx: Context?, intent: Intent?) {
                val status = intent?.getIntExtra(
                    PackageInstaller.EXTRA_STATUS,
                    PackageInstaller.STATUS_FAILURE
                ) ?: PackageInstaller.STATUS_FAILURE
                val message = intent?.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE)
                if (status == PackageInstaller.STATUS_SUCCESS) {
                    deferred.complete(Result.success(Unit))
                } else {
                    deferred.complete(
                        Result.failure(
                            IllegalStateException(
                                message ?: "Uninstall failed (status $status) for $packageName"
                            )
                        )
                    )
                }
            }
        }

        return try {
            ContextCompat.registerReceiver(
                context,
                receiver,
                IntentFilter(action),
                ContextCompat.RECEIVER_NOT_EXPORTED
            )
            val resultIntent = Intent(action).setPackage(context.packageName)
            val flags = PendingIntent.FLAG_UPDATE_CURRENT or
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    PendingIntent.FLAG_MUTABLE
                } else {
                    0
                }
            val pendingIntent = PendingIntent.getBroadcast(
                context,
                packageName.hashCode(),
                resultIntent,
                flags
            )
            packageInstaller.uninstall(packageName, pendingIntent.intentSender)

            withTimeoutOrNull(INSTALL_TIMEOUT_MS) {
                deferred.await()
            } ?: Result.failure(IllegalStateException("Timed out uninstalling $packageName"))
        } catch (t: Throwable) {
            Result.failure(
                IllegalStateException("${t.javaClass.simpleName}: ${t.message ?: "(no message)"}", t)
            )
        } finally {
            runCatching { context.unregisterReceiver(receiver) }
        }
    }

    private fun buildInstallDiag(target: String, fdCount: Int): String {
        val canInstall = runCatching { context.packageManager.canRequestPackageInstalls() }.getOrNull()
        val um = context.getSystemService(UserManager::class.java)
        val restrictions = runCatching { um?.userRestrictions }.getOrNull()
        val noUnknown = restrictions?.getBoolean(UserManager.DISALLOW_INSTALL_UNKNOWN_SOURCES, false)
        val noUnknownGlobal = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            restrictions?.getBoolean(UserManager.DISALLOW_INSTALL_UNKNOWN_SOURCES_GLOBALLY, false)
        } else {
            null
        }
        val noApps = restrictions?.getBoolean(UserManager.DISALLOW_INSTALL_APPS, false)
        val dpm = context.getSystemService(DevicePolicyManager::class.java)
        val affiliated = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            runCatching { dpm?.isAffiliatedUser }.getOrNull()
        } else {
            null
        }
        return "pkg=$target fds=$fdCount sdk=${Build.VERSION.SDK_INT} canInstall=$canInstall noUnknown=$noUnknown noUnknownG=$noUnknownGlobal noApps=$noApps aff=$affiliated"
    }

    companion object {
        private const val ACTION_INSTALL_PREFIX = "io.github.isolate.action.INSTALL_RESULT"
        private const val ACTION_UNINSTALL_PREFIX = "io.github.isolate.action.UNINSTALL_RESULT"
        private const val INSTALL_TIMEOUT_MS = 30_000L
        const val PENDING_USER_ACTION_PREFIX = "PENDING_USER_ACTION:"

        @Volatile
        private var pendingConfirmPendingIntent: PendingIntent? = null

        @Volatile
        private var pendingConfirmIntent: Intent? = null

        fun takePendingConfirmationPendingIntent(): PendingIntent? {
            val pi = pendingConfirmPendingIntent
            pendingConfirmPendingIntent = null
            return pi
        }

        fun takePendingConfirmationIntent(): Intent? {
            val intent = pendingConfirmIntent
            pendingConfirmIntent = null
            pendingConfirmPendingIntent = null
            return intent
        }

        fun clearPendingConfirmation() {
            pendingConfirmIntent = null
            pendingConfirmPendingIntent = null
        }

        private fun describeStatus(status: Int, target: String): String = when (status) {
            PackageInstaller.STATUS_FAILURE_ABORTED -> "Install aborted for $target"
            PackageInstaller.STATUS_FAILURE_BLOCKED -> "Install blocked by system/Play Protect/Auto Blocker for $target"
            PackageInstaller.STATUS_FAILURE_CONFLICT -> "Conflicting package/signature already installed for $target"
            PackageInstaller.STATUS_FAILURE_INCOMPATIBLE -> "$target is incompatible with this device/profile"
            PackageInstaller.STATUS_FAILURE_INVALID -> "Invalid or incomplete APK package for $target"
            PackageInstaller.STATUS_FAILURE_STORAGE -> "Insufficient storage to install $target"
            PackageInstaller.STATUS_FAILURE_TIMEOUT -> "Install timed out for $target"
            else -> "Install failed (status $status) for $target"
        }
    }
}
