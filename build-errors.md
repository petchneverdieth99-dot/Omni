# Build errors (run 81, commit c66ae665a33b1c7735d6247c900737f6febe5ba9)

```
92:> Task :app:compileDebugKotlin FAILED
93:e: file:///home/runner/work/Omni/Omni/app/src/main/java/com/omni/browser/browser/PinchWebView.kt:59:5 'onScaleChanged' overrides nothing.
94:e: file:///home/runner/work/Omni/Omni/app/src/main/java/com/omni/browser/browser/PinchWebView.kt:60:15 Unresolved reference 'onScaleChanged'.
96:> Task :app:compileReleaseKotlin FAILED
97:e: file:///home/runner/work/Omni/Omni/app/src/main/java/com/omni/browser/browser/PinchWebView.kt:59:5 'onScaleChanged' overrides nothing.
98:e: file:///home/runner/work/Omni/Omni/app/src/main/java/com/omni/browser/browser/PinchWebView.kt:60:15 Unresolved reference 'onScaleChanged'.
101:FAILURE: Build completed with 2 failures.
105:* What went wrong:
106:Execution failed for task ':app:compileReleaseKotlin'.
119:* What went wrong:
120:Execution failed for task ':app:compileDebugKotlin'.

--- last 120 lines ---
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
> Task :app:javaPreCompileDebugUnitTest
> Task :app:javaPreCompileDebug
> Task :app:mergeDebugNativeDebugMetadata NO-SOURCE
> Task :app:mergeDebugShaders
> Task :app:compileDebugShaders NO-SOURCE
> Task :app:generateDebugAssets UP-TO-DATE
> Task :app:mergeDebugAssets
> Task :app:processDebugManifestForPackage
> Task :app:desugarDebugFileDependencies
> Task :app:compressDebugAssets
> Task :app:mergeDebugJniLibFolders
> Task :app:checkDebugDuplicateClasses
> Task :app:mergeDebugNativeLibs NO-SOURCE
> Task :app:processDebugResources
> Task :app:mergeExtDexDebug
> Task :app:stripDebugDebugSymbols NO-SOURCE
> Task :app:mergeLibDexDebug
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
> Task :app:mapReleaseSourceSetPaths
> Task :app:createReleaseCompatibleScreenManifests
> Task :app:extractDeepLinksRelease FROM-CACHE
> Task :app:checkReleaseAarMetadata
> Task :app:processReleaseMainManifest
> Task :app:processReleaseManifest
> Task :app:processReleaseManifestForPackage
> Task :app:javaPreCompileRelease FROM-CACHE
> Task :app:mergeReleaseArtProfile
> Task :app:extractProguardFiles
> Task :app:mergeReleaseStartupProfile
> Task :app:mergeReleaseShaders
> Task :app:compileReleaseShaders NO-SOURCE
> Task :app:generateReleaseAssets UP-TO-DATE
> Task :app:mergeReleaseAssets
> Task :app:compressReleaseAssets
> Task :app:extractReleaseVersionControlInfo
> Task :app:collectReleaseDependencies
> Task :app:sdkReleaseDependencyData
> Task :app:validateSigningRelease
> Task :app:writeReleaseAppMetadata
> Task :app:mergeReleaseResources
> Task :app:writeReleaseSigningConfigVersions
> Task :app:dataBindingGenBaseClassesRelease FROM-CACHE
> Task :app:processReleaseResources
> Task :app:convertLinkedResourcesToProtoRelease

> Task :app:compileDebugKotlin FAILED
e: file:///home/runner/work/Omni/Omni/app/src/main/java/com/omni/browser/browser/PinchWebView.kt:59:5 'onScaleChanged' overrides nothing.
e: file:///home/runner/work/Omni/Omni/app/src/main/java/com/omni/browser/browser/PinchWebView.kt:60:15 Unresolved reference 'onScaleChanged'.

> Task :app:compileReleaseKotlin FAILED
e: file:///home/runner/work/Omni/Omni/app/src/main/java/com/omni/browser/browser/PinchWebView.kt:59:5 'onScaleChanged' overrides nothing.
e: file:///home/runner/work/Omni/Omni/app/src/main/java/com/omni/browser/browser/PinchWebView.kt:60:15 Unresolved reference 'onScaleChanged'.
gradle/actions: Writing build results to /home/runner/work/_temp/.gradle-actions/build-results/__run_3-1798218696047.json

FAILURE: Build completed with 2 failures.

1: Task failed with an exception.
-----------
* What went wrong:
Execution failed for task ':app:compileReleaseKotlin'.
> A failure occurred while executing org.jetbrains.kotlin.compilerRunner.GradleCompilerRunnerWithWorkers$GradleKotlinCompilerWorkAction
   > Compilation error. See log for more details

* Try:
> Run with --stacktrace option to get the stack trace.
> Run with --info or --debug option to get more log output.
> Run with --scan to get full insights.
> Get more help at https://help.gradle.org.
==============================================================================

2: Task failed with an exception.
-----------
* What went wrong:
Execution failed for task ':app:compileDebugKotlin'.
> A failure occurred while executing org.jetbrains.kotlin.compilerRunner.GradleCompilerRunnerWithWorkers$GradleKotlinCompilerWorkAction
   > Compilation error. See log for more details

* Try:
> Run with --stacktrace option to get the stack trace.
> Run with --info or --debug option to get more log output.
> Run with --scan to get full insights.
> Get more help at https://help.gradle.org.
==============================================================================

BUILD FAILED in 1m 36s
64 actionable tasks: 59 executed, 5 from cache
```
