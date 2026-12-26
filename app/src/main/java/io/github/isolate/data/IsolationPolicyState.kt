package io.github.isolate.data

import android.os.Bundle

/**
 * Snapshot of active DevicePolicyManager isolation policies enforced inside the Work Profile.
 * Every control defaults to strict isolation (enabled/blocked).
 */
data class IsolationPolicyState(
    val contactsSearchDisabled: Boolean = true,
    val callerIdDisabled: Boolean = true,
    val bluetoothContactSharingDisabled: Boolean = true,
    val crossProfileCalendarDisabled: Boolean = true,
    val shareIntoWorkBlocked: Boolean = true,
    val crossProfileCopyPasteBlocked: Boolean = true
) {
    fun toBundle(): Bundle = Bundle().apply {
        putBoolean(KEY_CONTACTS_SEARCH, contactsSearchDisabled)
        putBoolean(KEY_CALLER_ID, callerIdDisabled)
        putBoolean(KEY_BT_CONTACTS, bluetoothContactSharingDisabled)
        putBoolean(KEY_CALENDAR, crossProfileCalendarDisabled)
        putBoolean(KEY_SHARE_INTO_WORK, shareIntoWorkBlocked)
        putBoolean(KEY_COPY_PASTE, crossProfileCopyPasteBlocked)
    }

    companion object {
        private const val KEY_CONTACTS_SEARCH = "contacts_search_disabled"
        private const val KEY_CALLER_ID = "caller_id_disabled"
        private const val KEY_BT_CONTACTS = "bt_contacts_disabled"
        private const val KEY_CALENDAR = "calendar_disabled"
        private const val KEY_SHARE_INTO_WORK = "share_into_work_blocked"
        private const val KEY_COPY_PASTE = "copy_paste_blocked"

        fun fromBundle(bundle: Bundle?): IsolationPolicyState {
            if (bundle == null) return IsolationPolicyState()
            return IsolationPolicyState(
                contactsSearchDisabled = bundle.getBoolean(KEY_CONTACTS_SEARCH, true),
                callerIdDisabled = bundle.getBoolean(KEY_CALLER_ID, true),
                bluetoothContactSharingDisabled = bundle.getBoolean(KEY_BT_CONTACTS, true),
                crossProfileCalendarDisabled = bundle.getBoolean(KEY_CALENDAR, true),
                shareIntoWorkBlocked = bundle.getBoolean(KEY_SHARE_INTO_WORK, true),
                crossProfileCopyPasteBlocked = bundle.getBoolean(KEY_COPY_PASTE, true)
            )
        }
    }
}
