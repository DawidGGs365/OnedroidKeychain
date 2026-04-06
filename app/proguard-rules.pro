# SQLCipher
-keep class net.zetetic.** { *; }
-dontwarn net.zetetic.**

# Room
-keep class * extends androidx.room.RoomDatabase { *; }
-keep @androidx.room.Entity class * { *; }
-keep @androidx.room.Dao interface * { *; }

# Security Crypto
-keep class androidx.security.crypto.** { *; }

# Kotlin Serialization
-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.AnnotationsKt
-keep,includedescriptorclasses class com.vaultapp.**$$serializer { *; }
-keepclassmembers class com.vaultapp.** { *** Companion; }
-keepclasseswithmembers class com.vaultapp.** {
    kotlinx.serialization.KSerializer serializer(...);
}

# Biometric
-keep class androidx.biometric.** { *; }

# Google Tink (transitive via androidx.security.crypto) references annotation
# classes that are not present at runtime. These are compile-time only and safe
# to ignore during R8 minification.
-dontwarn com.google.errorprone.annotations.**
-dontwarn javax.annotation.**
-dontwarn javax.annotation.concurrent.**