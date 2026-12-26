package io.github.isolate.installer

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageInstaller
import android.os.Build
import android.os.ParcelFileDescriptor
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.withTimeoutOrNull
import java.io.FileInputStream
import java.util.UUID

/**
 * Installs (via split-aware APK stream) and uninstalls packages inside the Work Profile
 * using Android's PackageInstaller API.
 *
 * When executed by the Profile Owner, PackageInstaller commits silently without
 * launching any external system installer UI or requiring REQUEST_INSTALL_PACKAGES.
 */
class ApkSessionInstaller(private val context: Context) {

    suspend fun installFromFileDescriptors(
        packageName: String?,
        apkDescriptors: List<ParcelFileDescriptor>
    ): Result<Unit> {
        val displayName = packageName?.takeIf { it.isNotBlank() } ?: "APK"
        if (apkDescriptors.isEmpty()) {
            return Result.failure(IllegalArgumentException("No APK streams supplied for $displayName"))
        }

        val packageInstaller = context.packageManager.packageInstaller
        val action = "$ACTION_INSTALL_PREFIX.${UUID.randomUUID()}"
        val deferred = CompletableDeferred<Result<Unit>>()

        val receiver = object : BroadcastReceiver() {
            override fun onReceive(ctx: Context?, intent: Intent?) {
                val status = intent?.getIntExtra(
                    PackageInstaller.EXTRA_STATUS,
                    PackageInstaller.STATUS_FAILURE
                ) ?: PackageInstaller.STATUS_FAILURE
                val message = intent?.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE)

                when (status) {
                    PackageInstaller.STATUS_SUCCESS -> deferred.complete(Result.success(Unit))
                    PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                        val confirmIntent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                            intent?.getParcelableExtra(Intent.EXTRA_INTENT, Intent::class.java)
                        } else {
                            @Suppress("DEPRECATION")
                            intent?.getParcelableExtra(Intent.EXTRA_INTENT)
                        }
                        if (confirmIntent != null) {
                            confirmIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                            runCatching { context.startActivity(confirmIntent) }.onFailure {
                                deferred.complete(
                                    Result.failure(
                                        IllegalStateException("Confirmation prompt blocked for $displayName")
                                    )
                                )
                            }
                        } else {
                            deferred.complete(
                                Result.failure(
                                    IllegalStateException("System confirmation required to install $displayName")
                                )
                            )
                        }
                    }
                    else -> deferred.complete(
                        Result.failure(
                            IllegalStateException(
                                message ?: describeStatus(status, displayName)
                            )
                        )
                    )
                }
            }
        }

        ContextCompat.registerReceiver(
            context,
            receiver,
            IntentFilter(action),
            ContextCompat.RECEIVER_NOT_EXPORTED
        )

        var sessionId = -1
        return try {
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
            val session = packageInstaller.openSession(sessionId)

            session.use { activeSession ->
                apkDescriptors.forEachIndexed { index, pfd ->
                    val sizeBytes = pfd.statSize.takeIf { it >= 0 } ?: -1L
                    val entryName = if (index == 0) "base.apk" else "split_$index.apk"
                    FileInputStream(pfd.fileDescriptor).use { input ->
                        activeSession.openWrite(entryName, 0, sizeBytes).use { output ->
                            input.copyTo(output)
                            activeSession.fsync(output)
                        }
                    }
                }

                // Android 14+ requires mutable PendingIntents to carry an explicit package.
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

            withTimeoutOrNull(INSTALL_TIMEOUT_MS) {
                deferred.await()
            } ?: Result.failure(IllegalStateException("Timed out installing $packageName"))
        } catch (t: Throwable) {
            if (sessionId != -1) {
                runCatching { packageInstaller.abandonSession(sessionId) }
            }
            Result.failure(t)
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

        ContextCompat.registerReceiver(
            context,
            receiver,
            IntentFilter(action),
            ContextCompat.RECEIVER_NOT_EXPORTED
        )

        return try {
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
            Result.failure(t)
        } finally {
            runCatching { context.unregisterReceiver(receiver) }
        }
    }

    companion object {
        private const val ACTION_INSTALL_PREFIX = "io.github.isolate.action.INSTALL_RESULT"
        private const val ACTION_UNINSTALL_PREFIX = "io.github.isolate.action.UNINSTALL_RESULT"
        private const val INSTALL_TIMEOUT_MS = 60_000L

        private fun describeStatus(status: Int, target: String): String = when (status) {
            PackageInstaller.STATUS_FAILURE_ABORTED -> "Install aborted for $target"
            PackageInstaller.STATUS_FAILURE_BLOCKED -> "Install blocked by system/Play Protect for $target"
            PackageInstaller.STATUS_FAILURE_CONFLICT -> "Conflicting package/signature already installed for $target"
            PackageInstaller.STATUS_FAILURE_INCOMPATIBLE -> "$target is incompatible with this device/profile"
            PackageInstaller.STATUS_FAILURE_INVALID -> "Invalid or incomplete APK package for $target"
            PackageInstaller.STATUS_FAILURE_STORAGE -> "Insufficient storage to install $target"
            PackageInstaller.STATUS_FAILURE_TIMEOUT -> "Install timed out for $target"
            else -> "Install failed (status $status) for $target"
        }
    }
}
