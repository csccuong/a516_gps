# ==============================================================================
# R8 / DEX Optimization Rules for GPS Tracker: Phone Location
# ==============================================================================
# Crashlytics-friendly stack traces (compact obfuscated package + line numbers)
-keepattributes SourceFile,LineNumberTable,*Annotation*,Signature,InnerClasses,EnclosingMethod
-renamesourcefileattribute SourceFile

# Aggressive DEX size reduction:
# - Collapse obfuscated package names into a single short package to shrink DEX string pools
# - Allow cross-package method inlining and class merging
-repackageclasses 'o'
-allowaccessmodification

# Strip verbose / debug / info logging calls and their string builders in release DEX
-assumenosideeffects class android.util.Log {
    public static boolean isLoggable(java.lang.String, int);
    public static int v(...);
    public static int d(...);
    public static int i(...);
}

# ---------------------- App Models & Reflection Entry Points ------------------
# Note: Activities, Services, BroadcastReceivers, Fragments, and Views declared in
# AndroidManifest.xml / XML layouts are already kept precisely by AAPT2 generated rules,
# and ViewModel constructors are kept by androidx.lifecycle consumer rules.
-keep class com.geotrack.phonelocation.gpstracker.data.model.** { *; }
-keep class com.geotrack.phonelocation.gpstracker.ads.RemoteConfigs { *; }

# ---------------------- CSC Library (library-gma) -----------------------------
# library-gma has no consumer proguard.txt and uses reflection for RemoteConfig & cscOpenAds
-keep class com.cscapp.** { *; }
-keep class com.cscmobi.libraryads.** { *; }
-keep interface com.cscmobi.libraryads.** { *; }
-keepclassmembers class * implements com.cscmobi.libraryads.commons.remote.CSCKonfigModel { *; }
-dontwarn com.cscapp.**
-dontwarn com.cscmobi.libraryads.**
-dontwarn com.appsflyer.**

# ---------------------- Ads Mediation Adapters --------------------------------
# Google Mobile Ads SDK instantiates mediation adapters via reflection.
# Individual SDK internals (Unity Ads, InMobi, Meta Audience Network, Facebook Core,
# AppLovin, Adjust, Mintegral, Pangle) ship their own precision consumer proguard.txt
# files inside their AARs — do NOT override their allowshrinking rules with blanket keeps!
-keep class com.google.ads.mediation.** { *; }

# Pubscale adapter AAR ships empty consumer rules
-keep class com.pubscale.** { *; }
-dontwarn com.pubscale.**

# Pangle JNI & native bidding token extras not covered by pag-sdk-ad consumer rules
-keep class ms.bd.c.** { *; }
-keep class ms.bd.o.** { *; }
-keep class com.pgl.sys.ces.** { *; }
-dontwarn com.bytedance.sdk.openadsdk.**
-dontwarn com.squareup.picasso.**
-dontwarn com.unity3d.coherence.**

# Mintegral handler callback subclass safety
-keep class * extends com.mbridge.msdk.out.BaseExtraInterfaceForHandler { *; }

# ---------------------- Gson Serialization ------------------------------------
-keep class com.google.gson.reflect.TypeToken { *; }
-keep class * extends com.google.gson.reflect.TypeToken
-keepclassmembers,allowobfuscation class * {
    @com.google.gson.annotations.SerializedName <fields>;
}
-keepclassmembers class * implements java.io.Serializable {
    static final long serialVersionUID;
    private static final java.io.ObjectStreamField[] serialPersistentFields;
    private void writeObject(java.io.ObjectOutputStream);
    private void readObject(java.io.ObjectInputStream);
    java.lang.Object writeReplace();
    java.lang.Object readResolve();
}
