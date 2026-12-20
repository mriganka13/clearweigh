# Keep kotlinx.serialization annotations and generated serializers
-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.AnnotationsKt

-keepclassmembers class kotlinx.serialization.json.** {
    *** Companion;
}
-keepclasseswithmembers class kotlinx.serialization.json.** {
    kotlinx.serialization.KSerializer serializer(...);
}

-keep,includedescriptorclasses class io.github.mriganka13.clearweigh.model.**$$serializer { *; }
-keepclassmembers class io.github.mriganka13.clearweigh.model.** {
    *** Companion;
}

# Health Connect client uses reflection on Record metadata in some paths
-keep class androidx.health.connect.client.records.** { *; }
