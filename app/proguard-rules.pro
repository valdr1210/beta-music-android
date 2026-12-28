# Keep kotlinx.serialization serializers
-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.AnnotationsKt

-keepclassmembers class kotlinx.serialization.json.** {
    *** Companion;
}
-keepclasseswithmembers class kotlinx.serialization.json.** {
    kotlinx.serialization.KSerializer serializer(...);
}

-keep,includedescriptorclasses class com.mmsalww.dev.betamusic.data.**$$serializer { *; }
-keepclassmembers class com.mmsalww.dev.betamusic.data.** {
    *** Companion;
}
-keepclasseswithmembers class com.mmsalww.dev.betamusic.data.** {
    kotlinx.serialization.KSerializer serializer(...);
}
-keep class com.mmsalww.dev.betamusic.data.Track { *; }

# Strip debug/verbose logs in release builds (keep warnings and errors)
-assumenosideeffects class android.util.Log {
    public static boolean isLoggable(java.lang.String, int);
    public static int v(...);
    public static int d(...);
}

# Keep Media3 / WebView JS interfaces if any
-dontwarn javax.annotation.**
-dontwarn org.checkerframework.**
