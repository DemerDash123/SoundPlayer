# SoundPlayer uses Android framework APIs plus TensorFlow Lite (YAMNet) and a small JNI library (whisper.cpp).
# Components and custom views referenced from XML are kept automatically by AAPT rules.
-keepattributes SourceFile,LineNumberTable
-keep class org.tensorflow.lite.** { *; }
-dontwarn org.tensorflow.lite.**
-keep class com.demerdash.soundplayer.ai.NativeAi { native <methods>; }
