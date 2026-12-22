# Omni browser ProGuard rules.
# The app does not use reflection except for the JavaScript bridge, which is
# annotated, so nothing extra needs to be kept in the current build.
-keepattributes *Annotation*
-keepclassmembers class com.omni.browser.** {
    @android.webkit.JavascriptInterface <methods>;
}
