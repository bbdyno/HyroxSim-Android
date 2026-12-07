# Keep Wear OS & kotlinx.serialization classes
-keepattributes *Annotation*
-keepclassmembers class * {
    @kotlinx.serialization.SerialName <fields>;
}
