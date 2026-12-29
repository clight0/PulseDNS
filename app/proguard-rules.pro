# OkHttp
-dontwarn okhttp3.**
-dontwarn okio.**
-dontwarn javax.annotation.**
-dontwarn org.conscrypt.**
-keepnames class okhttp3.internal.publicsuffix.PublicSuffixDatabase

# AmneziaWG GoBackend JNI bridge & crypto classes
-keep class org.amnezia.awg.backend.** { *; }
-keep class org.amnezia.awg.crypto.** { *; }
-keep class org.amnezia.awg.config.** { *; }
-keep class com.getkeepsafe.relinker.** { *; }

# OpenVPN 3 (io.github.tim06:openvpn) JNI bridge & service classes
-keep class com.tim.openvpn.** { *; }
-keep class com.tim.basevpn.** { *; }
-keep class net.openvpn.ovpn3.** { *; }

# ZXing QR Scanner
-keep class com.journeyapps.barcodescanner.** { *; }
-keep class com.google.zxing.** { *; }

# Suppress harmless missing annotation warnings in release R8
-dontwarn com.google.errorprone.annotations.**
-dontwarn org.jspecify.**
-dontwarn kotlin.annotations.**
