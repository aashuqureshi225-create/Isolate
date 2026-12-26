package io.github.isolate.ipc

import android.app.Activity
import android.os.Build
import android.os.Bundle
import android.util.Log
import io.github.isolate.admin.WorkProfilePolicyManager

/**
 * Transparent trampoline Activity executed solely inside the Work Profile.
 *
 * It is disabled by default in AndroidManifest.xml and enabled programmatically
 * only when isProfileOwnerApp(packageName) == true, so Personal launches resolve
 * unambiguously through IntentForwarderActivity with zero chooser dialog.
 *
 * Protected by signature-level permission io.github.isolate.permission.WORK_BRIDGE.
 */
class WorkProfileBridgeActivity : Activity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        disableTransition(open = true)

        val policyManager = WorkProfilePolicyManager(applicationContext)
        if (intent?.action != WorkProfilePolicyManager.ACTION_WORK_IPC_BRIDGE) {
            Log.w(TAG, "Ignoring unexpected action: ${intent?.action}")
        } else if (!policyManager.isProfileOwner) {
            Log.w(TAG, "Refusing bridge request: not running as Profile Owner")
        } else {
            val bridgeBundle = intent.getBundleExtra(EXTRA_BRIDGE_BUNDLE)
            val callbackBinder = bridgeBundle?.getBinder(EXTRA_RESULT_BINDER)
            if (callbackBinder == null) {
                Log.w(TAG, "Bridge intent arrived without callback Binder extra")
            } else {
                val callback = IWorkProfileResultCallback.Stub.asInterface(callbackBinder)
                val controller = controllerSingleton ?: WorkProfileControllerImpl(applicationContext).also {
                    controllerSingleton = it
                }
                runCatching { callback.onControllerReady(controller.asBinder()) }
                    .onFailure { Log.w(TAG, "onControllerReady callback failed", it) }
            }
        }

        finish()
        disableTransition(open = false)
    }

    private fun disableTransition(open: Boolean) {
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                val type = if (open) OVERRIDE_TRANSITION_OPEN else OVERRIDE_TRANSITION_CLOSE
                overrideActivityTransition(type, 0, 0)
            } else {
                @Suppress("DEPRECATION")
                overridePendingTransition(0, 0)
            }
        }
    }

    companion object {
        private const val TAG = "IsolateBridge"
        const val EXTRA_BRIDGE_BUNDLE = "io.github.isolate.extra.BRIDGE_BUNDLE"
        const val EXTRA_RESULT_BINDER = "io.github.isolate.extra.RESULT_BINDER"

        @Volatile
        private var controllerSingleton: WorkProfileControllerImpl? = null
    }
}
