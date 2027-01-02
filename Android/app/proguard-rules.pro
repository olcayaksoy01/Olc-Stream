# VLC'nin C tarafı bu sınıfları adıyla çağırır.
-keep class org.videolan.** { *; }
-dontwarn org.videolan.**
-dontwarn okhttp3.internal.platform.**
-keep class androidx.media3.decoder.ffmpeg.** { *; }
