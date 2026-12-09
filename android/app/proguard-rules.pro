# Material calls these by name from JavaScript (window.NativeReceiver).
-keepclassmembers class com.musicd.material.NativeReceiver { @android.webkit.JavascriptInterface <methods>; }
# The native code's (src/main/cpp): its JNI is named after these classes and methods.
-keepclasseswithmembernames class * { native <methods>; }
# The Opus decoder the app builds itself (Mallard's rule): DefaultRenderersFactory finds LibopusAudioRenderer by name,
# and the native code calls back into SimpleDecoderOutputBuffer.init by name, which R8 can't see from Java.
-keep class androidx.media3.decoder.opus.** { *; }
-keep class androidx.media3.decoder.SimpleDecoderOutputBuffer { *; }
