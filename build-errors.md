# Build errors (run 8, commit 24ad2dc4914519b0cde2af910e0d35ce3dfcb6b4)

```
41:> Task :app:processDebugResources FAILED
45:FAILURE: Build failed with an exception.
47:* What went wrong:
48:Execution failed for task ':app:processDebugResources'.
51:     ERROR: AAPT: error: resource style/Widget.Omni (aka com.omni.browser:style/Widget.Omni) not found.
52:     error: resource style/Widget.Omni (aka com.omni.browser:style/Widget.Omni) not found.
53:     error: failed linking references.

--- last 120 lines ---

Welcome to Gradle 8.9!

Here are the highlights of this release:
 - Enhanced Error and Warning Messages
 - IDE Integration Improvements
 - Daemon JVM Information

For more details see https://docs.gradle.org/8.9/release-notes.html

To honour the JVM settings for this build a single-use Daemon process will be forked. For more on this, please refer to https://docs.gradle.org/8.9/userguide/gradle_daemon.html#sec:disabling_the_daemon in the Gradle documentation.
Daemon will be stopped at the end of the build 
> Task :app:checkKotlinGradlePluginConfigurationErrors SKIPPED
> Task :app:preBuild UP-TO-DATE
> Task :app:preDebugBuild UP-TO-DATE
> Task :app:dataBindingMergeDependencyArtifactsDebug
> Task :app:generateDebugResValues
> Task :app:generateDebugResources
> Task :app:generateDebugBuildConfig
> Task :app:checkDebugAarMetadata
> Task :app:mapDebugSourceSetPaths
> Task :app:createDebugCompatibleScreenManifests
> Task :app:extractDeepLinksDebug
> Task :app:processDebugMainManifest
> Task :app:mergeDebugResources
> Task :app:processDebugManifest
> Task :app:packageDebugResources
> Task :app:processDebugManifestForPackage
> Task :app:javaPreCompileDebug
> Task :app:parseDebugLocalResources
> Task :app:preDebugUnitTestBuild UP-TO-DATE
> Task :app:dataBindingGenBaseClassesDebug
> Task :app:javaPreCompileDebugUnitTest FROM-CACHE
> Task :app:mergeDebugNativeDebugMetadata NO-SOURCE
> Task :app:mergeDebugShaders
> Task :app:compileDebugShaders NO-SOURCE
> Task :app:generateDebugAssets UP-TO-DATE
> Task :app:mergeDebugAssets
> Task :app:compressDebugAssets
> Task :app:desugarDebugFileDependencies
> Task :app:processDebugResources FAILED
> Task :app:checkDebugDuplicateClasses
gradle/actions: Writing build results to /home/runner/work/_temp/.gradle-actions/build-results/__run_3-1797941237344.json

FAILURE: Build failed with an exception.

* What went wrong:
Execution failed for task ':app:processDebugResources'.
> A failure occurred while executing com.android.build.gradle.internal.res.LinkApplicationAndroidResourcesTask$TaskAction
   > Android resource linking failed
     ERROR: AAPT: error: resource style/Widget.Omni (aka com.omni.browser:style/Widget.Omni) not found.
     error: resource style/Widget.Omni (aka com.omni.browser:style/Widget.Omni) not found.
     error: failed linking references.
     
         

* Try:
> Run with --stacktrace option to get the stack trace.
> Run with --info or --debug option to get more log output.
> Run with --scan to get full insights.
> Get more help at https://help.gradle.org.

BUILD FAILED in 1m 35s
23 actionable tasks: 22 executed, 1 from cache
```
