# R8 rules for release builds.

# Native code looks these up by name over JNI: renaming or removing them crashes at start.
-keepclasseswithmembernames class * {
    native <methods>;
}
-keep class ai.ibiko.llm.NativeLlm { *; }
-keep class ai.ibiko.linux.Pty { *; }
# ibiko_llm_jni.cpp calls onText(String) by name on whatever object is passed as the sink. The interface itself
# must be kept: when R8 removed it (0.99.742), the rule below matched nothing and onText became "a" (NoSuchMethodError)
-keep interface ai.ibiko.llm.NativeLlm$Sink { *; }
-keepclassmembers class * implements ai.ibiko.llm.NativeLlm$Sink {
    boolean onText(java.lang.String);
}
-keep class com.k2fsa.sherpa.onnx.** { *; }

# Readable crash traces in CrashLog
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile

# MediaPipe (SmartCut): its native code reaches the Java and protobuf classes by name.
-keep class com.google.mediapipe.** { *; }
-keep class com.google.protobuf.** { *; }
-dontwarn com.google.mediapipe.**
-dontwarn com.google.auto.value.**
-dontwarn autovalue.shaded.**
-dontwarn javax.lang.model.**
