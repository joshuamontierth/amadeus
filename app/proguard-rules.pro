# MediaPipe reaches its Java classes from native code, and its protos by reflection.
-keep class com.google.mediapipe.** { *; }
# Its logger looks for its own class names on the call stack.
-keep class com.google.common.flogger.** { *; }
-keepclassmembers class * extends com.google.protobuf.GeneratedMessageLite { <fields>; }
-dontwarn com.google.mediapipe.**
-dontwarn com.google.auto.value.**
-dontwarn javax.lang.model.**
