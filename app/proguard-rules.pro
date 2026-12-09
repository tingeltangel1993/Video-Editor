# Projektdateien werden per kotlinx.serialization gelesen/geschrieben.
-keep class com.tingeltangel.videoeditor.core.model.** { *; }

# Typsichere Navigationsrouten (kotlinx.serialization).
-keep class com.tingeltangel.videoeditor.navigation.** { *; }

-keepattributes *Annotation*, InnerClasses, Signature
-dontnote kotlinx.serialization.**

# JNI: native Methoden (LAME, whisper.cpp) und die von C++ aufgerufenen Rückmeldungen.
-keepclasseswithmembernames class * { native <methods>; }
-keep class com.tingeltangel.videoeditor.engine.android.speech.WhisperNative$Listener { *; }
-keep class * implements com.tingeltangel.videoeditor.engine.android.speech.WhisperNative$Listener { *; }
