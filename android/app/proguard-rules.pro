# Media3 / ExoPlayer
-keep class androidx.media3.** { *; }
-dontwarn androidx.media3.**

# OkHttp
-dontwarn okhttp3.**
-dontwarn okio.**

# Keep the hidden portal configuration
-keep class com.moviedeck.app.BuildConfig { *; }

# Coil
-dontwarn coil.**
