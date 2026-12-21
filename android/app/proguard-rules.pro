# OmniGet Android: aturan R8 untuk build rilis.
# JNA (dipakai binding UniFFI) memakai refleksi dan nama kelas lewat JNI.
-keep class com.sun.jna.** { *; }
-keep class * implements com.sun.jna.** { *; }
-dontwarn java.awt.**
-dontwarn com.sun.jna.**
# Binding Kotlin yang dibuat UniFFI: struktur JNA dibaca lewat refleksi.
-keep class uniffi.** { *; }
# Fungsi JNI dari libomniget_mobile.so dicari berdasarkan nama kelas dan metode.
-keep class wtf.tonho.omniget.core.** { *; }
# rustls-platform-verifier: Rust memanggil kelas Kotlin ini lewat JNI.
-keep class org.rustls.platformverifier.** { *; }
# Metode native dan kelas yang dipanggil dari native tetap utuh.
-keepclasseswithmembernames,includedescriptorclasses class * { native <methods>; }
