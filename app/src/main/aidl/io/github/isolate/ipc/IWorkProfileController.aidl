package io.github.isolate.ipc;

import android.app.PendingIntent;
import android.os.Bundle;
import android.os.ParcelFileDescriptor;
import io.github.isolate.data.AppEntry;

/**
 * Private one-way management interface served exclusively by the Work Profile
 * copy of Isolate (Profile Owner). Never exposes personal files, photos, contacts,
 * or arbitrary intents.
 */
interface IWorkProfileController {
    boolean isProfileOwner();
    List<AppEntry> listWorkApps();
    List<AppEntry> listAvailableSystemApps();
    Bundle getIsolationPolicy();
    String updateIsolationPolicy(String policyKey, boolean value);
    String cloneOrEnableApp(String packageName, boolean isSystemHint);
    String installFromDescriptors(String packageName, in ParcelFileDescriptor[] apkDescriptors);
    String installApkStream(in ParcelFileDescriptor apkDescriptor);
    String copyFileToWork(String displayName, String mimeType, in ParcelFileDescriptor fileDescriptor);
    String setAppFrozen(String packageName, boolean frozen);
    String removeWorkApp(String packageName, boolean isSystemApp);
    String launchWorkApp(String packageName);
    String freezeAllWorkApps(boolean frozen);
    String wipeWorkProfile();
    PendingIntent takePendingInstallConfirmation();
}
