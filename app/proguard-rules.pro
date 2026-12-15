# Glance creates widget tap handlers by class name.
-keep class * implements androidx.glance.appwidget.action.ActionCallback { <init>(); }

# Saved settings (beam.json) and watch messages use kotlinx.serialization.
-keepattributes *Annotation*, InnerClasses
-keepclassmembers @kotlinx.serialization.Serializable class dev.beam.lights.** {
    static ** Companion;
    *** Companion;
    kotlinx.serialization.KSerializer serializer(...);
}
-keepclassmembers class dev.beam.lights.**$$serializer { *; }
-keepclasseswithmembers class dev.beam.lights.** { kotlinx.serialization.KSerializer serializer(...); }
-keep,includedescriptorclasses class dev.beam.lights.**$$serializer { *; }
# Enum names are stored in the settings file.
-keepclassmembers enum dev.beam.lights.** { *; }

# Debug-only timing logs are stripped from release builds.
-assumenosideeffects class android.util.Log {
    public static int d(...);
    public static int v(...);
}
