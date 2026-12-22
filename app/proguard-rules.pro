# Omni browser R8 rules.
#
# The app has no reflection-heavy code: data is plain org.json, the WebView
# bridge is a JavaScriptInterface/WebMessageListener that R8 keeps because it is
# referenced directly. These rules keep the pieces that Android itself calls by
# name and the annotation metadata the WebView bridge needs.

-keepattributes *Annotation*, JavascriptInterface, Signature, InnerClasses, EnclosingMethod, *SourceFile*, LineNumberTable

# Everything the page can call back into.
-keepclassmembers class * {
    @android.webkit.JavascriptInterface <methods>;
}

# WebView client/chrome subclasses are instantiated by us, but their overridden
# framework callbacks must keep their names.
-keepclassmembers class * extends android.webkit.WebViewClient {
    public *;
}
-keepclassmembers class * extends android.webkit.WebChromeClient {
    public *;
}
-keepclassmembers class * implements android.webkit.WebMessageListener { *; }

# AndroidX WebKit calls these through the compat layer.
-keep class androidx.webkit.** { *; }

# Activities, services and receivers declared in the manifest.
-keep class com.omni.browser.MainActivity { *; }
-keep class com.omni.browser.OmniApp { *; }
-keep class com.omni.browser.BaseActivity { *; }
-keep class com.omni.browser.ui.** extends android.app.Activity { *; }

# Keep the data model field names: the JSON files are written by hand and an
# obfuscated field name would be a silent data loss on an app update.
-keepclassmembers class com.omni.browser.data.** {
    <fields>;
    <init>(...);
}

-dontwarn org.jetbrains.annotations.**
-dontwarn javax.annotation.**
