# Keep org.json (provided by Android at runtime)
-keep class org.json.** { *; }

# OkHttp
-dontwarn okhttp3.**
-dontwarn okio.**
-dontwarn javax.annotation.**
-dontwarn org.conscrypt.**
-dontwarn org.bouncycastle.**
-dontwarn org.openjsse.**

# Keep runtime annotations (critical: @JavascriptInterface must survive R8 for WebView JS bridges)
-keepattributes *Annotation*
-keepattributes Signature

# WebView JS bridge: methods annotated with @JavascriptInterface must keep their names
-keepclassmembers class * {
    @android.webkit.JavascriptInterface <methods>;
}
-keep class com.xuyu.chat.ui.components.HostBridge { *; }
-keep class com.xuyu.chat.ui.components.FrontendBridge { *; }

# Keep the bundled compatibility shim asset name (referenced from Kotlin)
-keep class com.xuyu.chat.R$* { *; }
