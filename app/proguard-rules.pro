# Add project specific ProGuard rules here.
#
# Room: generated database/DAO implementations are referenced directly by
# generated code, but keep the database class and its impl intact.
-keep class com.ledgerline.app.data.local.LedgerlineDatabase { *; }
-keep class com.ledgerline.app.data.local.LedgerlineDatabase_Impl { *; }
-keep class * extends androidx.room.RoomDatabase { *; }

# kotlinx.serialization: backup manifest + type-converted List<String> fields.
-keep @kotlinx.serialization.Serializable class com.ledgerline.app.** { *; }
-keepclassmembers class com.ledgerline.app.**$$serializer { *; }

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
