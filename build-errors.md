# Build errors (run 9, commit 80239834b38dda5e5dca6d7ed436fbf794f4d1d8)

```
76:e: file:///home/runner/work/Omni/Omni/app/src/main/java/com/omni/browser/browser/ContextScript.kt:6:24 Const 'val' initializer should be a constant value.
77:e: file:///home/runner/work/Omni/Omni/app/src/main/java/com/omni/browser/browser/EditorScript.kt:11:24 Const 'val' initializer should be a constant value.
78:e: file:///home/runner/work/Omni/Omni/app/src/main/java/com/omni/browser/ui/BookmarksActivity.kt:161:14 No value passed for parameter 'selected'.
79:e: file:///home/runner/work/Omni/Omni/app/src/main/java/com/omni/browser/ui/HomePage.kt:68:44 Unresolved reference 'LayoutParams'.
80:e: file:///home/runner/work/Omni/Omni/app/src/main/java/com/omni/browser/ui/Panels.kt:136:44 Unresolved reference 'LayoutParams'.
81:e: file:///home/runner/work/Omni/Omni/app/src/main/java/com/omni/browser/util/ThemeManager.kt:65:52 Return type mismatch: expected 'kotlin.Pair<kotlin.Int, kotlin.Int>', actual 'kotlin.Pair<kotlin.Long, kotlin.Long>'.
83:> Task :app:compileDebugKotlin FAILED
85:> Task :app:compileReleaseKotlin FAILED
86:e: file:///home/runner/work/Omni/Omni/app/src/main/java/com/omni/browser/browser/ContextScript.kt:6:24 Const 'val' initializer should be a constant value.
87:e: file:///home/runner/work/Omni/Omni/app/src/main/java/com/omni/browser/browser/EditorScript.kt:11:24 Const 'val' initializer should be a constant value.
88:e: file:///home/runner/work/Omni/Omni/app/src/main/java/com/omni/browser/ui/BookmarksActivity.kt:161:14 No value passed for parameter 'selected'.
89:e: file:///home/runner/work/Omni/Omni/app/src/main/java/com/omni/browser/ui/HomePage.kt:68:44 Unresolved reference 'LayoutParams'.
90:e: file:///home/runner/work/Omni/Omni/app/src/main/java/com/omni/browser/ui/Panels.kt:136:44 Unresolved reference 'LayoutParams'.
91:e: file:///home/runner/work/Omni/Omni/app/src/main/java/com/omni/browser/util/ThemeManager.kt:65:52 Return type mismatch: expected 'kotlin.Pair<kotlin.Int, kotlin.Int>', actual 'kotlin.Pair<kotlin.Long, kotlin.Long>'.
94:FAILURE: Build completed with 2 failures.
98:* What went wrong:
99:Execution failed for task ':app:compileReleaseKotlin'.
112:* What went wrong:
113:Execution failed for task ':app:compileDebugKotlin'.

--- last 120 lines ---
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
> Task :app:processDebugManifest
> Task :app:processDebugManifestForPackage
> Task :app:javaPreCompileDebug
> Task :app:preDebugUnitTestBuild UP-TO-DATE
> Task :app:javaPreCompileDebugUnitTest FROM-CACHE
> Task :app:mergeDebugNativeDebugMetadata NO-SOURCE
> Task :app:mergeDebugShaders
> Task :app:compileDebugShaders NO-SOURCE
> Task :app:generateDebugAssets UP-TO-DATE
> Task :app:mergeDebugResources
> Task :app:mergeDebugAssets
> Task :app:packageDebugResources
> Task :app:compressDebugAssets
> Task :app:desugarDebugFileDependencies
> Task :app:parseDebugLocalResources
> Task :app:checkDebugDuplicateClasses
> Task :app:dataBindingGenBaseClassesDebug
> Task :app:processDebugResources
> Task :app:mergeExtDexDebug
> Task :app:mergeLibDexDebug
> Task :app:mergeDebugJniLibFolders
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
> Task :app:checkReleaseDuplicateClasses
> Task :app:buildKotlinToolingMetadata
> Task :app:dataBindingMergeDependencyArtifactsRelease
> Task :app:generateReleaseResValues FROM-CACHE
> Task :app:generateReleaseResources
> Task :app:mergeReleaseResources
> Task :app:packageReleaseResources
> Task :app:parseReleaseLocalResources FROM-CACHE
> Task :app:dataBindingGenBaseClassesRelease FROM-CACHE
> Task :app:generateReleaseBuildConfig
> Task :app:checkReleaseAarMetadata
> Task :app:mapReleaseSourceSetPaths
> Task :app:createReleaseCompatibleScreenManifests
> Task :app:extractDeepLinksRelease FROM-CACHE
> Task :app:processReleaseMainManifest
> Task :app:processReleaseManifest
> Task :app:processReleaseManifestForPackage
> Task :app:processReleaseResources
> Task :app:compileDebugKotlin
e: file:///home/runner/work/Omni/Omni/app/src/main/java/com/omni/browser/browser/ContextScript.kt:6:24 Const 'val' initializer should be a constant value.
e: file:///home/runner/work/Omni/Omni/app/src/main/java/com/omni/browser/browser/EditorScript.kt:11:24 Const 'val' initializer should be a constant value.
e: file:///home/runner/work/Omni/Omni/app/src/main/java/com/omni/browser/ui/BookmarksActivity.kt:161:14 No value passed for parameter 'selected'.
e: file:///home/runner/work/Omni/Omni/app/src/main/java/com/omni/browser/ui/HomePage.kt:68:44 Unresolved reference 'LayoutParams'.
e: file:///home/runner/work/Omni/Omni/app/src/main/java/com/omni/browser/ui/Panels.kt:136:44 Unresolved reference 'LayoutParams'.
e: file:///home/runner/work/Omni/Omni/app/src/main/java/com/omni/browser/util/ThemeManager.kt:65:52 Return type mismatch: expected 'kotlin.Pair<kotlin.Int, kotlin.Int>', actual 'kotlin.Pair<kotlin.Long, kotlin.Long>'.

> Task :app:compileDebugKotlin FAILED

> Task :app:compileReleaseKotlin FAILED
e: file:///home/runner/work/Omni/Omni/app/src/main/java/com/omni/browser/browser/ContextScript.kt:6:24 Const 'val' initializer should be a constant value.
e: file:///home/runner/work/Omni/Omni/app/src/main/java/com/omni/browser/browser/EditorScript.kt:11:24 Const 'val' initializer should be a constant value.
e: file:///home/runner/work/Omni/Omni/app/src/main/java/com/omni/browser/ui/BookmarksActivity.kt:161:14 No value passed for parameter 'selected'.
e: file:///home/runner/work/Omni/Omni/app/src/main/java/com/omni/browser/ui/HomePage.kt:68:44 Unresolved reference 'LayoutParams'.
e: file:///home/runner/work/Omni/Omni/app/src/main/java/com/omni/browser/ui/Panels.kt:136:44 Unresolved reference 'LayoutParams'.
e: file:///home/runner/work/Omni/Omni/app/src/main/java/com/omni/browser/util/ThemeManager.kt:65:52 Return type mismatch: expected 'kotlin.Pair<kotlin.Int, kotlin.Int>', actual 'kotlin.Pair<kotlin.Long, kotlin.Long>'.
gradle/actions: Writing build results to /home/runner/work/_temp/.gradle-actions/build-results/__run_3-1797941392171.json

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

BUILD FAILED in 2m 27s
50 actionable tasks: 45 executed, 5 from cache
```
