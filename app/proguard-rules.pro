# kotlinx.serialization: keep generated serializers for app models
-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.**
-keepclassmembers @kotlinx.serialization.Serializable class app.rainerr.weather.** {
    *** Companion;
    *** INSTANCE;
    kotlinx.serialization.KSerializer serializer(...);
}
-keepclasseswithmembers class app.rainerr.weather.** {
    kotlinx.serialization.KSerializer serializer(...);
}
