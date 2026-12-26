# Preserve DeviceAdminReceiver and AIDL stubs
-keep public class * extends android.app.admin.DeviceAdminReceiver
-keep class io.github.isolate.ipc.** { *; }
-keepclassmembers class io.github.isolate.ipc.WorkProfileControllerImpl {
    public *;
}
