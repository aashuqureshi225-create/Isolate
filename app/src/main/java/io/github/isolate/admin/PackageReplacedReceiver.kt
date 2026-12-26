package io.github.isolate.admin

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/**
 * Re-applies the Work Profile's private Personal -> Work bridge automatically after
 * an in-place app update so users do not need to manually open the Work copy first.
 */
class PackageReplacedReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_MY_PACKAGE_REPLACED) return
        val policyManager = WorkProfilePolicyManager(context.applicationContext)
        if (policyManager.isProfileOwner) {
            policyManager.ensureInternalBridgeConfigured(force = true)
        }
    }
}
