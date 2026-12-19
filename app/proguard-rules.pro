-keepattributes *Annotation*,InnerClasses
-dontnote kotlinx.serialization.AnnotationsKt
-keepclassmembers class kotlinx.serialization.json.** {
    *** Companion;
}
-keepclasseswithmembers class kotlinx.serialization.json.** {
    kotlinx.serialization.KSerializer serializer(...);
}
-keep,includedescriptorclasses class dev.openinbox.android.data.**$$serializer { *; }
-keepclassmembers class dev.openinbox.android.data.** {
    *** Companion;
}
-keepclasseswithmembers class dev.openinbox.android.data.** {
    kotlinx.serialization.KSerializer serializer(...);
}
