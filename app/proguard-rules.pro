# ---- Logging -----------------------------------------------------------------
# No Timber tree is planted in release, and every log call is removed outright,
# so no string (plaintext, key, PIN) can reach logcat even by mistake.
-assumenosideeffects class timber.log.Timber {
    public static *** v(...);
    public static *** d(...);
    public static *** i(...);
    public static *** w(...);
    public static *** e(...);
    public static *** wtf(...);
    public static *** tag(...);
}
-assumenosideeffects class android.util.Log {
    public static int v(...);
    public static int d(...);
    public static int i(...);
    public static int w(...);
    public static int e(...);
    public static int wtf(...);
}

# ---- Tink ----------------------------------------------------------------------
# Tink's shaded protobuf-lite reads generated message fields reflectively.
-keepclassmembers class * extends com.google.crypto.tink.shaded.protobuf.GeneratedMessageLite {
    <fields>;
}
-dontwarn com.google.errorprone.annotations.**
-dontwarn javax.annotation.**
-dontwarn com.google.api.client.**
-dontwarn org.joda.time.**

# ---- SQLCipher -----------------------------------------------------------------
# Native code calls back into these classes through JNI by name.
-keep class net.zetetic.database.** { *; }

# ---- Room ----------------------------------------------------------------------
# Room instantiates the generated *_Impl class reflectively.
-keep class * extends androidx.room.RoomDatabase { <init>(); }

# ---- kotlinx.serialization (message envelope + navigation routes) ---------------
-keepclassmembers @kotlinx.serialization.Serializable class com.cuberchat.messenger.** {
    static <fields>;
    *** Companion;
    kotlinx.serialization.KSerializer serializer(...);
}
-keepclasseswithmembers class com.cuberchat.messenger.** {
    kotlinx.serialization.KSerializer serializer(...);
}
-keep,includedescriptorclasses class com.cuberchat.messenger.**$$serializer { *; }

# Firestore documents are mapped by hand (no toObject()), so model classes need no rules.

# ---- WebRTC --------------------------------------------------------------------
# Native code (libjingle_peerconnection_so) calls back into org.webrtc by name via JNI.
-keep class org.webrtc.** { *; }
-dontwarn org.webrtc.**
