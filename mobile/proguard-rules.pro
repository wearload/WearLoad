# Add project specific ProGuard rules here.

# Keep all classes in the Conscrypt and Harmony packages, as they are used via reflection.
-keep class org.conscrypt.** { *; }
-keep class com.android.org.conscrypt.** { *; }
-keep class org.apache.harmony.xnet.provider.jsse.** { *; }

# Keep the BouncyCastle provider, used for key generation and other crypto operations.
-keep class org.bouncycastle.** { *; }
-dontwarn org.bouncycastle.**

# General networking and security classes that might be needed.
-keep class java.security.** { *; }
-keep class javax.net.ssl.** { *; }

# Keep kotlinx.serialization classes and annotations
-keepclassmembers class * {
    @kotlinx.serialization.SerialName <fields>;
    @kotlinx.serialization.Transient <fields>;
}
-keep class kotlinx.serialization.** { *; }
-keep interface kotlinx.serialization.** { *; }
-keep class * implements kotlinx.serialization.Serializable { *; }
-keep class * implements kotlinx.serialization.KSerializer { *; }

# If you use Kotlin reflection for serialization (usually not needed if direct serializer is generated)
-dontwarn kotlin.reflect.**

# Keep models, which might be serialized or reflected upon.
-keep class com.serhio.wearload.models.** { *; }
-keep class com.serhio.wearload.AppInfoEntity { *; }

-dontwarn org.conscrypt.**
-dontwarn com.android.org.conscrypt.**
-dontwarn org.apache.harmony.xnet.provider.jsse.**
