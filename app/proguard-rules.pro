# Keep kotlinx.serialization annotations and generated serializers
-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.AnnotationsKt

-keepclassmembers class kotlinx.serialization.json.** {
    *** Companion;
}
-keepclasseswithmembers class kotlinx.serialization.json.** {
    kotlinx.serialization.KSerializer serializer(...);
}

-keep,includedescriptorclasses class io.github.t0saki.droidexit.**$$serializer { *; }
-keepclassmembers class io.github.t0saki.droidexit.** {
    *** Companion;
}
-keepclasseswithmembers class io.github.t0saki.droidexit.** {
    kotlinx.serialization.KSerializer serializer(...);
}

# Keep core model classes
-keep class io.github.t0saki.droidexit.core.model.** { *; }
