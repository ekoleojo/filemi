# Keep Filemi models & JNI/reflection libraries safe under R8
-keep class com.shiftandchangemedia.filemi.model.** { *; }

# jcifs-ng (SMB2/3)
-dontwarn jcifs.**
-dontwarn org.bouncycastle.**
-keep class jcifs.** { *; }

# JSch (SFTP)
-dontwarn com.jcraft.jsch.**
-keep class com.jcraft.jsch.** { *; }

# Apache Commons Net & Compress
-dontwarn org.apache.commons.**
-dontwarn org.tukaani.xz.**
-dontwarn com.github.luben.zstd.**
-dontwarn org.brotli.**
-keep class org.apache.commons.compress.** { *; }

# OkHttp
-dontwarn okhttp3.**
-dontwarn okio.**
-dontwarn javax.annotation.**
-dontwarn org.conscrypt.**
-dontwarn org.openjsse.**
-dontwarn org.bouncycastle.**

# Media3
-dontwarn androidx.media3.**

# SLF4J (used by jcifs-ng)
-dontwarn org.slf4j.**

# Google Play Services Auth
-dontwarn com.google.android.gms.**
