# Android Manifest entry points
-keep class kz.nokia.shell.NokiaApplication { *; }
-keep class kz.nokia.shell.MainActivity { *; }
-keep class kz.nokia.shell.CallActivity { *; }
-keep class kz.nokia.shell.AlarmRingActivity { *; }
-keep class kz.nokia.shell.telecom.NokiaInCallService { *; }
-keep class kz.nokia.shell.alarm.AlarmRingingService { *; }
-keep class kz.nokia.shell.alarm.AlarmReceiver { *; }
-keep class kz.nokia.shell.alarm.AlarmBootReceiver { *; }
-keep class kz.nokia.shell.kiosk.NokiaDeviceAdminReceiver { *; }

# CameraX
-keep class androidx.camera.** { *; }
-dontwarn androidx.camera.**
