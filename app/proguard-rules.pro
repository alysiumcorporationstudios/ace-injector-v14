# Keep rules for real tunnel engines, V2Ray/Go runtime, MMKV, and SSH2 crypto
-keep class go.** { *; }
-keep class libv2ray.** { *; }
-keep class com.v2ray.ang.** { *; }
-keep class com.tencent.mmkv.** { *; }
-keep class com.trilead.ssh2.** { *; }
-keep class net.i2p.crypto.eddsa.** { *; }
-keep class org.spongycastle.** { *; }
-keepattributes SourceFile,LineNumberTable
-dontwarn org.ietf.jgss.**
-dontwarn java.lang.management.**

# Start.io (primary ad network)
-keep class com.startapp.** { *; }
-keepnames class com.startapp.** { *; }
-dontwarn com.startapp.**
-keepattributes Exceptions, InnerClasses, Signature, Deprecated, SourceFile, LineNumberTable, *Annotation*, EnclosingMethod
-dontwarn android.webkit.JavascriptInterface
-dontwarn org.jetbrains.annotations.**
-keep class com.startapp.sdk.ads.video.VASTJson { *; }
-keep class * extends com.startapp.sdk.adsbase.adrules.AdRule
-keepclassmembers class * extends com.startapp.json.TypeParser {
    <init>();
}
-keepclassmembers class com.startapp.** {
    @android.webkit.JavascriptInterface <methods>;
}
-keepclassmembers class com.startapp.** implements android.os.Parcelable {
    public static final ** CREATOR;
}
-keepclassmembers enum com.startapp.** {
    public static **[] values();
    public static ** valueOf(java.lang.String);
}

# Standalone Unity Ads (fallback only)
-keep class com.unity3d.ads.** { *; }
-keep class com.unity3d.services.** { *; }
-dontwarn com.unity3d.**
