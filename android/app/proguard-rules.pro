# Add project specific ProGuard rules here.
# Keep kotlinx.serialization serializers & enum metadata
-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.SerializationKt

-keep,includedescriptorclasses class com.pixel.meteo.domain.model.**$$serializer { *; }
-keepclassmembers class com.pixel.meteo.domain.model.** {
    *** Companion;
}
-keepclasseswithmembers class com.pixel.meteo.domain.model.** {
    kotlinx.serialization.KSerializer serializer(...);
}
-keepclassmembers enum com.pixel.meteo.domain.model.** {
    **[] values();
    ** valueOf(java.lang.String);
}

# Keep WorkManager CoroutineWorker constructor
-keepclassmembers class com.pixel.meteo.WeatherSyncWorker {
    public <init>(android.content.Context, androidx.work.WorkerParameters);
}

# OkHttp / Okio optional platform classes
-dontwarn okhttp3.**
-dontwarn okio.**
-dontwarn org.conscrypt.**
-dontwarn org.bouncycastle.**
-dontwarn org.openjsse.**
