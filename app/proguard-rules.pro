# Keep readable stack traces (class/method names & line numbers) for release crash diagnostics
# -keepnames implies allowshrinking, so R8 still strips all unused code while keeping traces readable.
-keepattributes SourceFile,LineNumberTable,Exceptions,InnerClasses
-keepnames class com.tobus.** { *; }

# Application entrypoint & crash diagnostics
-keep public class com.tobus.ToBusApplication { *; }

# Android AppWidget providers & RemoteViewsService
-keep public class com.tobus.widget.** { *; }

# MapLibre Native / JNI callbacks & reflection hooks
-keep class org.maplibre.android.** { *; }
-keep class org.maplibre.geojson.** { *; }
-dontwarn org.maplibre.**

# Kotlin Coroutines (ServiceLoader & FastServiceLoader)
-keepnames class kotlinx.coroutines.internal.MainDispatcherFactory {}
-keepnames class kotlinx.coroutines.CoroutineExceptionHandler {}
-dontwarn kotlinx.coroutines.**

# OkHttp / Okio optional JVM/platform integrations
-dontwarn okhttp3.**
-dontwarn okio.**
-dontwarn javax.annotation.**
-dontwarn org.conscrypt.**
-dontwarn org.bouncycastle.**
-dontwarn org.openjsse.**
