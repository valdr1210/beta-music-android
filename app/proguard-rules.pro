# Keep kotlinx.serialization serializers
-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.AnnotationsKt

-keepclassmembers class kotlinx.serialization.json.** {
    *** Companion;
}
-keepclasseswithmembers class kotlinx.serialization.json.** {
    kotlinx.serialization.KSerializer serializer(...);
}

-keep,includedescriptorclasses class com.bettermusic.app.data.**$$serializer { *; }
-keepclassmembers class com.bettermusic.app.data.** {
    *** Companion;
}
-keepclasseswithmembers class com.bettermusic.app.data.** {
    kotlinx.serialization.KSerializer serializer(...);
}
-keep class com.bettermusic.app.data.Track { *; }

# Keep Media3 / WebView JS interfaces if any
-dontwarn javax.annotation.**
-dontwarn org.checkerframework.**
