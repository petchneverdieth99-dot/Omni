# Build errors (run 3, commit 6865c31b69770f17f9953021a7e02489e7395353)

```
74:> Task :app:compileReleaseKotlin FAILED
75:e: file:///home/runner/work/Omni/Omni/app/src/main/java/com/omni/browser/MainActivity.kt:542:35 Unresolved reference 'errorDescription'.
76:e: file:///home/runner/work/Omni/Omni/app/src/main/java/com/omni/browser/data/RulesRepository.kt:152:5 Modifier 'companion' is not applicable inside 'standalone object'.
77:e: file:///home/runner/work/Omni/Omni/app/src/main/java/com/omni/browser/ui/RuleEditorActivity.kt:123:17 Condition type mismatch: inferred type is 'com.omni.browser.data.SiteRule?' but 'Boolean' was expected.
78:e: file:///home/runner/work/Omni/Omni/app/src/main/java/com/omni/browser/ui/RuleEditorActivity.kt:123:17 Type mismatch: inferred type is 'com.omni.browser.data.SiteRule?', but 'kotlin.Boolean' was expected.
80:> Task :app:compileDebugKotlin FAILED
81:e: file:///home/runner/work/Omni/Omni/app/src/main/java/com/omni/browser/MainActivity.kt:542:35 Unresolved reference 'errorDescription'.
82:e: file:///home/runner/work/Omni/Omni/app/src/main/java/com/omni/browser/data/RulesRepository.kt:152:5 Modifier 'companion' is not applicable inside 'standalone object'.
83:e: file:///home/runner/work/Omni/Omni/app/src/main/java/com/omni/browser/ui/RuleEditorActivity.kt:123:17 Condition type mismatch: inferred type is 'com.omni.browser.data.SiteRule?' but 'Boolean' was expected.
84:e: file:///home/runner/work/Omni/Omni/app/src/main/java/com/omni/browser/ui/RuleEditorActivity.kt:123:17 Type mismatch: inferred type is 'com.omni.browser.data.SiteRule?', but 'kotlin.Boolean' was expected.
87:FAILURE: Build completed with 2 failures.
91:* What went wrong:
92:Execution failed for task ':app:compileDebugKotlin'.
105:* What went wrong:
106:Execution failed for task ':app:compileReleaseKotlin'.

--- last 120 lines ---

Welcome to Gradle 8.9!

Here are the highlights of this release:
 - Enhanced Error and Warning Messages
 - IDE Integration Improvements
 - Daemon JVM Information

For more details see https://docs.gradle.org/8.9/release-notes.html

To honour the JVM settings for this build a single-use Daemon process will be forked. For more on this, please refer to https://docs.gradle.org/8.9/userguide/gradle_daemon.html#sec:disabling_the_daemon in the Gradle documentation.
Daemon will be stopped at the end of the build 
> Task :app:preBuild UP-TO-DATE
> Task :app:preDebugBuild UP-TO-DATE
> Task :app:mergeDebugNativeDebugMetadata NO-SOURCE
> Task :app:checkKotlinGradlePluginConfigurationErrors SKIPPED
> Task :app:generateDebugResValues
> Task :app:dataBindingMergeDependencyArtifactsDebug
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
> Task :app:mergeDebugShaders
> Task :app:parseDebugLocalResources
> Task :app:compileDebugShaders NO-SOURCE
> Task :app:dataBindingGenBaseClassesDebug
> Task :app:generateDebugAssets UP-TO-DATE
> Task :app:mergeDebugAssets
> Task :app:compressDebugAssets
> Task :app:desugarDebugFileDependencies
> Task :app:checkDebugDuplicateClasses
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

> Task :app:compileReleaseKotlin FAILED
e: file:///home/runner/work/Omni/Omni/app/src/main/java/com/omni/browser/MainActivity.kt:542:35 Unresolved reference 'errorDescription'.
e: file:///home/runner/work/Omni/Omni/app/src/main/java/com/omni/browser/data/RulesRepository.kt:152:5 Modifier 'companion' is not applicable inside 'standalone object'.
e: file:///home/runner/work/Omni/Omni/app/src/main/java/com/omni/browser/ui/RuleEditorActivity.kt:123:17 Condition type mismatch: inferred type is 'com.omni.browser.data.SiteRule?' but 'Boolean' was expected.
e: file:///home/runner/work/Omni/Omni/app/src/main/java/com/omni/browser/ui/RuleEditorActivity.kt:123:17 Type mismatch: inferred type is 'com.omni.browser.data.SiteRule?', but 'kotlin.Boolean' was expected.

> Task :app:compileDebugKotlin FAILED
e: file:///home/runner/work/Omni/Omni/app/src/main/java/com/omni/browser/MainActivity.kt:542:35 Unresolved reference 'errorDescription'.
e: file:///home/runner/work/Omni/Omni/app/src/main/java/com/omni/browser/data/RulesRepository.kt:152:5 Modifier 'companion' is not applicable inside 'standalone object'.
e: file:///home/runner/work/Omni/Omni/app/src/main/java/com/omni/browser/ui/RuleEditorActivity.kt:123:17 Condition type mismatch: inferred type is 'com.omni.browser.data.SiteRule?' but 'Boolean' was expected.
e: file:///home/runner/work/Omni/Omni/app/src/main/java/com/omni/browser/ui/RuleEditorActivity.kt:123:17 Type mismatch: inferred type is 'com.omni.browser.data.SiteRule?', but 'kotlin.Boolean' was expected.
gradle/actions: Writing build results to /home/runner/work/_temp/.gradle-actions/build-results/__run_2-1797875730942.json

FAILURE: Build completed with 2 failures.

1: Task failed with an exception.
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

2: Task failed with an exception.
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

BUILD FAILED in 2m 18s
49 actionable tasks: 45 executed, 4 from cache
```
