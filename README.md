# Isolate

**Isolate** is a clean, lightweight, 100% offline Android app (Kotlin · Jetpack Compose · Material 3) that creates and manages an isolated **Android Work Profile (Managed Profile)** — similar in spirit to Shelter and Island — so you can run work apps and a separate Google account completely separated from your personal profile.

- **minSdk:** 26 (Android 8.0) · **targetSdk / compileSdk:** 35 (Android 15)
- **Privacy:** Zero `INTERNET` permission, zero analytics, zero trackers, zero backups (`allowBackup="false"`).
- **UI:** Pure AMOLED black (`#000000`) with translucent glass cards and monochrome vector icons.

---

## Project Structure

```text
Isolate/
├── settings.gradle.kts
├── build.gradle.kts
├── gradle.properties
├── gradle/libs.versions.toml
└── app/
    ├── build.gradle.kts
    ├── proguard-rules.pro
    └── src/
        ├── main/
        │   ├── AndroidManifest.xml
        │   ├── aidl/io/github/isolate/
        │   │   ├── data/AppEntry.aidl
        │   │   └── ipc/
        │   │       ├── IWorkProfileController.aidl
        │   │       └── IWorkProfileResultCallback.aidl
        │   ├── java/io/github/isolate/
        │   │   ├── IsolateApp.kt
        │   │   ├── MainActivity.kt
        │   │   ├── admin/
        │   │   │   ├── MyDeviceAdminReceiver.kt
        │   │   │   ├── PackageReplacedReceiver.kt
        │   │   │   └── WorkProfilePolicyManager.kt
        │   │   ├── data/
        │   │   │   ├── AppEntry.kt
        │   │   │   ├── AppRepository.kt
        │   │   │   ├── IsolateRules.kt
        │   │   │   ├── IsolationPolicyState.kt
        │   │   │   ├── ProfileStatus.kt
        │   │   │   └── WorkProfileFileImporter.kt
        │   │   ├── installer/
        │   │   │   └── ApkSessionInstaller.kt
        │   │   ├── ipc/
        │   │   │   ├── WorkProfileBridgeActivity.kt
        │   │   │   ├── WorkProfileBridgeClient.kt
        │   │   │   └── WorkProfileControllerImpl.kt
        │   │   └── ui/
        │   │       ├── MainViewModel.kt
        │   │       ├── theme/ (Color.kt, Theme.kt, Type.kt)
        │   │       ├── components/
        │   │       │   ├── AppIconImage.kt
        │   │       │   ├── AppRowItem.kt
        │   │       │   ├── DeleteProfileDialog.kt
        │   │       │   ├── GlassComponents.kt
        │   │       │   ├── IsolationSheet.kt
        │   │       │   └── StatusCard.kt
        │   │       └── screens/IsolateScreen.kt
        │   └── res/
        │       ├── xml/ (device_admin.xml, data_extraction_rules.xml)
        │       ├── values/ (strings.xml, themes.xml)
        │       ├── mipmap-anydpi-v26/ (ic_launcher.xml, ic_launcher_round.xml)
        │       └── drawable/ (monochrome vector icons)
        └── test/java/io/github/isolate/IsolateRulesTest.kt
```

---

## Architecture & Isolation Design

1. **Provisioning & Lifecycle (`MyDeviceAdminReceiver`, `WorkProfilePolicyManager`)**
   - Uses `DevicePolicyManager.ACTION_PROVISION_MANAGED_PROFILE` with `EXTRA_PROVISIONING_DEVICE_ADMIN_COMPONENT_NAME` and `EXTRA_PROVISIONING_LEAVE_ALL_SYSTEM_APPS_ENABLED = false` so the new Work Profile starts minimal and encrypted.
   - Detects `FEATURE_MANAGED_USERS`, existing third-party Work Profiles (Android allows only **one** Work Profile per device), Device Owner conflicts, and Quiet Mode (`Profile Active`, `Profile Paused`, `Not Set Up Yet`).
   - Inside `onProfileProvisioningComplete()`, strict isolation policies are applied **before** calling `setProfileEnabled(admin)`.

2. **Fail-Closed Data & Account Isolation**
   - `setCrossProfileContactsSearchDisabled(admin, true)`
   - `setCrossProfileCallerIdDisabled(admin, true)`
   - `setBluetoothContactSharingDisabled(admin, true)`
   - `setCrossProfileCalendarPackages(admin, emptySet())` *(API 29+)*
   - `UserManager.DISALLOW_SHARE_INTO_MANAGED_PROFILE` *(API 28+, toggleable in Isolation Controls)*
   - `UserManager.DISALLOW_CROSS_PROFILE_COPY_PASTE` *(toggleable in Isolation Controls)*
   - **Zero** `ACTION_SEND`, `ACTION_VIEW`, `ACTION_PICK`, or file-sharing intent filters are registered.

3. **Private One-Way Control Bridge (`WorkProfileBridgeActivity`)**
   - Only the **Work Profile** copy of Isolate holds `isProfileOwnerApp() == true`.
   - To manage Work apps from the **Personal (Main)** UI without adding any data/file-sharing bridge, the Profile Owner registers **one** private non-data intent filter (`io.github.isolate.action.WORK_IPC_BRIDGE`) with `FLAG_MANAGED_CAN_ACCESS_PARENT` (one-way: intents sent from Personal are handled inside Work).
   - `WorkProfileBridgeActivity` is **disabled by default in the manifest**, enabled programmatically **only inside the Work Profile** (preventing disambiguation dialogs), auto-healed on app updates via non-exported `PackageReplacedReceiver`, and guarded by a **`signature`-level custom permission** (`io.github.isolate.permission.WORK_BRIDGE`).

4. **App Cloning, File Copy, Freezing & Teardown (`v2.0.2`)**
   - **Clean 2-tab UI:** **Work Space** (tap to launch, switch to pause/resume, trash to remove) and **Add Apps** (shows user-installed apps like *Mandi ERP* first by default, with a **System** chip and instant search).
   - **User apps (Android 9–17):** Personally-owned Work Profiles are unaffiliated (`isAffiliatedUser() == false`), so `dpm.installExistingPackage()` fails on Android 9–17. Isolate streams base + split APKs straight into `PackageInstaller.Session` with `USER_ACTION_NOT_REQUIRED` (API 31+) and `INSTALL_REASON_USER`.
   - **System apps:** `DevicePolicyManager.enableSystemApp()` (disabled system apps like Play Store and Chrome remain discoverable via `listAvailableSystemApps()`), with APK-stream fallback if needed.
   - **Copy File & Install `.apk`:** Uses Android's Storage Access Framework (`OpenMultipleDocuments` / `OpenDocument`, zero broad storage permissions) to copy user-selected photos/docs into Work Space (`Pictures/Isolate` or `Download/Isolate`) or install standalone `.apk` files.
   - **Pause / Freeze:** `DevicePolicyManager.setApplicationHidden(admin, pkg, true)` hides and stops work apps until resumed. Guards against freezing Isolate itself.
   - **Delete Work Space:** `DevicePolicyManager.wipeData(0)` guarded by an explicit `isProfileOwner` runtime check and a typed **`DELETE`** confirmation dialog — erases **only** the Work Profile.
   - **Android 17 compatibility:** Uses Binder IPC over `FLAG_MANAGED_CAN_ACCESS_PARENT` (does **not** use cross-profile `127.0.0.1` loopback, which Android 17 blocks by default).

---

## Permissions Audit

| Permission | Reason |
| --- | --- |
| `QUERY_ALL_PACKAGES` | Required on Android 11+ (API 30+) to list installed, system, and frozen/hidden apps for cloning and management. |
| `REQUEST_INSTALL_PACKAGES` | Required on Android 8–17 (including Samsung One UI) when unaffiliated Work Profiles need user confirmation for `PackageInstaller` APK sessions. |
| `io.github.isolate.permission.WORK_BRIDGE` | Custom `signature`-level permission protecting the private one-way IPC trampoline. |

**Explicitly omitted:** `INTERNET`, `ACCESS_NETWORK_STATE`, `READ_CONTACTS`, `READ_MEDIA_*`, `READ_EXTERNAL_STORAGE`, `READ_PHONE_STATE`, `CAMERA`, `RECORD_AUDIO`, `ACCESS_*_LOCATION`, `RECEIVE_BOOT_COMPLETED`.

---

## Build & Install

### Option A — Android Studio
1. Open the `Isolate/` directory in Android Studio (Koala / Ladybug or newer with JDK 17/21 and Android SDK 35).
2. Let Gradle sync.
3. Run the `app` configuration on a physical Android 8.0+ device or emulator (with a primary user account and no existing Work Profile).

### Option B — CLI / Gradle
```bash
# Ensure ANDROID_HOME and JAVA_HOME point to Android SDK (API 35) and JDK 17/21
gradle testDebugUnitTest assembleDebug

# Install onto a connected device via ADB
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

> **Note:** On Xiaomi/MIUI, OnePlus/ColorOS, or Samsung devices, you may need to disable OEM-specific "Dual Apps" or ensure no corporate MDM Work Profile is already configured before provisioning.

---

## Post-Install Isolation Verification Checklist

Run through these checks after creating your Work Space:

### On-Device Checks
- [ ] **Status badge** reads **Profile Active** and **Work** tab appears in your launcher.
- [ ] **Personal Google account absent:** Open cloned Play Store inside Work Space — it asks you to sign in fresh with no personal Google account listed.
- [ ] **Contacts isolated:** Search a personal contact inside a Work phone/messaging/email app — personal contacts must not appear, and incoming calls should not leak cross-profile caller ID.
- [ ] **Photos & files isolated:** Open a Work browser or cloned app and trigger a file picker — personal gallery photos, Downloads, and WhatsApp media must not appear.
- [ ] **Share sheet blocked:** Share a photo/link from Personal — Work Space apps should not appear under the Work tab while *Block Share Into Work Space* is enabled.
- [ ] **Clipboard isolated:** Copy text in Personal and paste inside Work Space — paste should be empty/blocked while *Isolate Clipboard* is enabled.
- [ ] **Freeze / Resume verified:** Toggle an app off in **Work Space** — confirm its work-badged icon disappears from the launcher; toggle back on to restore it.
- [ ] **Clean wipe verified (optional test):** Open **Isolation → Delete Work Profile**, type `DELETE`, and confirm the Work tab disappears while personal apps, photos, contacts, and Google accounts remain untouched.

### Optional `adb` Audit Commands
```bash
# 1. Confirm ZERO network permission in installed APK
adb shell dumpsys package io.github.isolate | grep -i "permission"

# 2. Inspect created managed profile user ID (usually UserInfo{10:...})
adb shell pm list users

# 3. Verify DevicePolicyManager Profile Owner & isolation flags
adb shell dumpsys device_policy | grep -A 25 -E "Profile Owner|crossProfile|DISALLOW_SHARE_INTO|DISALLOW_CROSS_PROFILE_COPY_PASTE"

# 4. Confirm only ONE private cross-profile intent filter exists (no SEND/VIEW/PICK)
adb shell dumpsys package io.github.isolate | grep -A 15 "CrossProfile"
```
