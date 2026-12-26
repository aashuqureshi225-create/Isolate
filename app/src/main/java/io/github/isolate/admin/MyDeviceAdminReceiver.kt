package io.github.isolate.admin

import android.app.admin.DeviceAdminReceiver
import android.app.admin.DevicePolicyManager
import android.content.Context
import android.content.Intent
import io.github.isolate.MainActivity
import io.github.isolate.R

/**
 * Receives Device Policy lifecycle callbacks for the managed Work Profile.
 *
 * When ACTION_PROVISION_MANAGED_PROFILE finishes, Android delivers
 * ACTION_PROFILE_PROVISIONING_COMPLETE inside the newly created Work Profile.
 * At that point we apply strict isolation policies BEFORE enabling the profile
 * so the workspace starts fail-closed from the very first moment.
 */
class MyDeviceAdminReceiver : DeviceAdminReceiver() {

    override fun onProfileProvisioningComplete(context: Context, intent: Intent) {
        super.onProfileProvisioningComplete(context, intent)

        val policyManager = WorkProfilePolicyManager(context.applicationContext)
        val dpm = context.getSystemService(DevicePolicyManager::class.java) ?: return
        val admin = policyManager.adminComponent

        // Apply strict isolation defaults before bringing the Work Profile online.
        policyManager.applyStrictIsolationDefaults()
        policyManager.ensureInternalBridgeConfigured(force = true)

        // Label and enable the newly provisioned Work Profile.
        dpm.setProfileName(admin, context.getString(R.string.work_profile_name))
        dpm.setProfileEnabled(admin)

        // Open Isolate inside the Work Profile so setup completes smoothly.
        val launchIntent = Intent(context, MainActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            putExtra(EXTRA_FROM_PROVISIONING, true)
        }
        context.startActivity(launchIntent)
    }

    override fun onEnabled(context: Context, intent: Intent) {
        super.onEnabled(context, intent)
        val policyManager = WorkProfilePolicyManager(context.applicationContext)
        if (policyManager.isProfileOwner) {
            policyManager.ensureInternalBridgeConfigured(force = true)
        }
    }

    companion object {
        const val EXTRA_FROM_PROVISIONING = "io.github.isolate.extra.FROM_PROVISIONING"
    }
}
