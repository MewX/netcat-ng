# Keep kotlinx.serialization serializers & Room entities
-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.AnnotationsKt

-keepclassmembers class kotlinx.serialization.json.** {
    *** Companion;
}
-keepclasseswithmembers class kotlinx.serialization.json.** {
    kotlinx.serialization.KSerializer serializer(...);
}

-keep,includedescriptorclasses class org.mewx.nc.**$$serializer { *; }
-keepclassmembers class org.mewx.nc.** {
    *** Companion;
}
-keepclasseswithmembers class org.mewx.nc.** {
    kotlinx.serialization.KSerializer serializer(...);
}

# Play In-App Review (compiled only into the `play` flavor)
-keep class com.google.android.play.core.review.** { *; }
-keep class com.google.android.gms.tasks.** { *; }
-dontwarn com.google.android.play.core.**
-dontwarn com.google.android.gms.tasks.**
