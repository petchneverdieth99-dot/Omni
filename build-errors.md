# Build errors (run 83, commit 95a75d62130ad4222a9f4e6f6f486c82263dcb18)

```
45:e: The daemon has terminated unexpectedly on startup attempt #1 with error code: 0. The daemon process output:
71:e: file:///home/runner/work/Omni/Omni/app/src/main/java/com/omni/browser/MainActivity.kt:50:24 Conflicting import: imported name 'WebViewCompat' is ambiguous.
72:e: file:///home/runner/work/Omni/Omni/app/src/main/java/com/omni/browser/MainActivity.kt:51:24 Conflicting import: imported name 'WebViewFeature' is ambiguous.
73:e: file:///home/runner/work/Omni/Omni/app/src/main/java/com/omni/browser/MainActivity.kt:69:24 Conflicting import: imported name 'WebViewCompat' is ambiguous.
74:e: file:///home/runner/work/Omni/Omni/app/src/main/java/com/omni/browser/MainActivity.kt:70:24 Conflicting import: imported name 'WebViewFeature' is ambiguous.
75:e: file:///home/runner/work/Omni/Omni/app/src/main/java/com/omni/browser/MainActivity.kt:3520:33 Unresolved reference 'selectAll'.
76:e: file:///home/runner/work/Omni/Omni/app/src/main/java/com/omni/browser/browser/AdOverlayGuard.kt:82:4 Syntax error: Missing '}.
78:> Task :app:compileDebugKotlin FAILED
84:FAILURE: Build failed with an exception.
86:* What went wrong:
87:Execution failed for task ':app:compileDebugKotlin'.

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
> Task :app:packageDebugResources
> Task :app:mergeDebugResources
> Task :app:generateDebugBuildConfig
> Task :app:parseDebugLocalResources
> Task :app:checkDebugAarMetadata
> Task :app:dataBindingGenBaseClassesDebug
> Task :app:mapDebugSourceSetPaths
> Task :app:createDebugCompatibleScreenManifests
> Task :app:extractDeepLinksDebug
> Task :app:processDebugMainManifest
> Task :app:processDebugManifest
> Task :app:preDebugUnitTestBuild UP-TO-DATE
> Task :app:javaPreCompileDebug
> Task :app:processDebugManifestForPackage
> Task :app:javaPreCompileDebugUnitTest FROM-CACHE
> Task :app:mergeDebugNativeDebugMetadata NO-SOURCE
> Task :app:mergeDebugShaders
> Task :app:compileDebugShaders NO-SOURCE
> Task :app:generateDebugAssets UP-TO-DATE
> Task :app:mergeDebugAssets
> Task :app:desugarDebugFileDependencies
> Task :app:compressDebugAssets
> Task :app:processDebugResources
> Task :app:checkDebugDuplicateClasses

> Task :app:compileDebugKotlin
e: The daemon has terminated unexpectedly on startup attempt #1 with error code: 0. The daemon process output:
    1. Kotlin compile daemon is ready

> Task :app:mergeDebugJniLibFolders
> Task :app:mergeLibDexDebug
> Task :app:mergeDebugNativeLibs NO-SOURCE
> Task :app:stripDebugDebugSymbols NO-SOURCE
> Task :app:validateSigningDebug
> Task :app:writeDebugAppMetadata
> Task :app:writeDebugSigningConfigVersions
> Task :app:preReleaseBuild UP-TO-DATE
> Task :app:mergeReleaseJniLibFolders
> Task :app:mergeReleaseNativeLibs NO-SOURCE
> Task :app:stripReleaseDebugSymbols NO-SOURCE
> Task :app:extractReleaseNativeSymbolTables NO-SOURCE
> Task :app:mergeReleaseNativeDebugMetadata NO-SOURCE
> Task :app:buildKotlinToolingMetadata
> Task :app:checkReleaseDuplicateClasses
> Task :app:dataBindingMergeDependencyArtifactsRelease
> Task :app:generateReleaseResValues FROM-CACHE
> Task :app:generateReleaseResources
> Task :app:packageReleaseResources
> Task :app:parseReleaseLocalResources FROM-CACHE
> Task :app:generateReleaseBuildConfig

> Task :app:compileDebugKotlin
e: file:///home/runner/work/Omni/Omni/app/src/main/java/com/omni/browser/MainActivity.kt:50:24 Conflicting import: imported name 'WebViewCompat' is ambiguous.
e: file:///home/runner/work/Omni/Omni/app/src/main/java/com/omni/browser/MainActivity.kt:51:24 Conflicting import: imported name 'WebViewFeature' is ambiguous.
e: file:///home/runner/work/Omni/Omni/app/src/main/java/com/omni/browser/MainActivity.kt:69:24 Conflicting import: imported name 'WebViewCompat' is ambiguous.
e: file:///home/runner/work/Omni/Omni/app/src/main/java/com/omni/browser/MainActivity.kt:70:24 Conflicting import: imported name 'WebViewFeature' is ambiguous.
e: file:///home/runner/work/Omni/Omni/app/src/main/java/com/omni/browser/MainActivity.kt:3520:33 Unresolved reference 'selectAll'.
e: file:///home/runner/work/Omni/Omni/app/src/main/java/com/omni/browser/browser/AdOverlayGuard.kt:82:4 Syntax error: Missing '}.

> Task :app:compileDebugKotlin FAILED
> Task :app:checkReleaseAarMetadata
> Task :app:mergeReleaseResources
> Task :app:mergeExtDexDebug
gradle/actions: Writing build results to /home/runner/work/_temp/.gradle-actions/build-results/__run_3-1798229849909.json

FAILURE: Build failed with an exception.

* What went wrong:
Execution failed for task ':app:compileDebugKotlin'.
> A failure occurred while executing org.jetbrains.kotlin.compilerRunner.GradleCompilerRunnerWithWorkers$GradleKotlinCompilerWorkAction
   > Compilation error. See log for more details

* Try:
> Run with --stacktrace option to get the stack trace.
> Run with --info or --debug option to get more log output.
> Run with --scan to get full insights.
> Get more help at https://help.gradle.org.

BUILD FAILED in 1m 27s
41 actionable tasks: 38 executed, 3 from cache
```
