# R8 rules for the published release variant (minified and resource-shrunk since 2026-10-30).
# The fold variant deployed for tests stays unminified on purpose (ART verifier), see app/build.gradle.kts.

# Protobuf: the runtime reflects on descriptors, extensions and generated messages when parsing the robot frames.
-keep class com.google.protobuf.** { *; }
-keep class fr.luba.poc.proto.** { *; }
-dontwarn com.google.protobuf.**

-dontwarn javax.naming.**

# Crash reports: keep the line numbers and the original source file name.
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile

# @JavascriptInterface methods of the camera bridge are kept by the default Android rules (proguard-android-optimize).

# Release builds skip R8's optimisation passes (shrinking stays) to build faster. AGP 9 refuses the old
# proguard-android.txt, which did the same; AGP calls this a temporary measure, so a later version may warn about it.
-dontoptimize

# Called by Android under this name, hidden in the SDK before API 37.2: kept even when compiled against an older one.
-keepclassmembers class * extends android.bluetooth.BluetoothGattCallback {
    public void onConnectionUpdated(android.bluetooth.BluetoothGatt, int, int, int, int);
}
