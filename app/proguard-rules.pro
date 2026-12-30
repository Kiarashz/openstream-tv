# Keep ExoPlayer and Media3 classes intact if minification is enabled later
-keep class androidx.media3.** { *; }
-dontwarn androidx.media3.**
