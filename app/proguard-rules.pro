# Add project specific ProGuard rules here.
# Keep kotlinx.serialization route classes intact for release builds.
-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.AnnotationsKt
-keepclassmembers class kotlinx.serialization.json.** {
    *** Companion;
}
-keepclasseswithmembers class kotlinx.serialization.json.** {
    kotlinx.serialization.KSerializer serializer(...);
}
-keep,includedescriptorclasses class com.ledgerline.app.**$$serializer { *; }
-keepclassmembers class com.ledgerline.app.** {
    *** Companion;
}
-keepclasseswithmembers class com.ledgerline.app.** {
    kotlinx.serialization.KSerializer serializer(...);
}
