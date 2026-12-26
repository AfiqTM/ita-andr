# kotlinx.serialization
-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.AnnotationsKt
-keepclassmembers class kotlinx.serialization.json.** {
    *** Companion;
}
-keepclasseswithmembers class kotlinx.serialization.json.** {
    kotlinx.serialization.KSerializer serializer(...);
}
-keep,includedescriptorclasses class com.afiq.italeem.**$$serializer { *; }
-keepclassmembers class com.afiq.italeem.** {
    *** Companion;
}
-keepclasseswithmembers class com.afiq.italeem.** {
    kotlinx.serialization.KSerializer serializer(...);
}
-keep @kotlinx.serialization.Serializable class com.afiq.italeem.** { *; }

# Keep Glance widgets & WorkManager workers referenced by manifest/reflection
-keep class com.afiq.italeem.widget.** { *; }
-keep class * extends androidx.work.ListenableWorker {
    public <init>(android.content.Context, androidx.work.WorkerParameters);
}
-keep class * extends android.appwidget.AppWidgetProvider { *; }

# Keep JavaScript interface methods in WebView
-keepclassmembers class * {
    @android.webkit.JavascriptInterface <methods>;
}

# OkHttp / Coil / PDFBox / Play Services / Security Crypto warnings
-dontwarn okhttp3.**
-dontwarn okio.**
-dontwarn javax.annotation.**
-dontwarn org.conscrypt.**
-dontwarn org.bouncycastle.**
-dontwarn org.openjsse.**
-dontwarn com.tom_roush.**
-keep class com.tom_roush.pdfbox.** { *; }
-dontwarn com.google.errorprone.annotations.**
-dontwarn com.google.crypto.tink.**
-keepclassmembers class * extends androidx.lifecycle.ViewModel {
    <init>(...);
}
