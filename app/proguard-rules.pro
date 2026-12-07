# Projektdateien werden per kotlinx.serialization gelesen/geschrieben.
-keep class com.tingeltangel.videoeditor.core.model.** { *; }

# Typsichere Navigationsrouten (kotlinx.serialization).
-keep class com.tingeltangel.videoeditor.navigation.** { *; }

-keepattributes *Annotation*, InnerClasses, Signature
-dontnote kotlinx.serialization.**
