# Build errors (run 27, commit 66a4dbd6275d7ca4ea5c3adb876277d4a60d8cb9)

```
47:e: file:///home/runner/work/Omni/Omni/app/src/main/java/com/omni/browser/MainActivity.kt:1710:44 Unresolved reference 'hitTestResult'.
48:e: file:///home/runner/work/Omni/Omni/app/src/main/java/com/omni/browser/MainActivity.kt:2379:27 Unresolved reference 'v'.
49:e: file:///home/runner/work/Omni/Omni/app/src/main/java/com/omni/browser/MainActivity.kt:2379:27 Unsupported [literal prefixes and suffixes].
50:e: file:///home/runner/work/Omni/Omni/app/src/main/java/com/omni/browser/MainActivity.kt:2379:41 Unresolved reference 'optString'.
52:> Task :app:compileDebugKotlin FAILED
55:FAILURE: Build failed with an exception.
57:* What went wrong:
58:Execution failed for task ':app:compileDebugKotlin'.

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
> Task :app:mergeDebugResources
> Task :app:processDebugMainManifest
> Task :app:packageDebugResources
> Task :app:parseDebugLocalResources
> Task :app:processDebugManifest
> Task :app:dataBindingGenBaseClassesDebug
> Task :app:processDebugManifestForPackage
> Task :app:javaPreCompileDebug
> Task :app:preDebugUnitTestBuild UP-TO-DATE
> Task :app:javaPreCompileDebugUnitTest FROM-CACHE
> Task :app:mergeDebugNativeDebugMetadata NO-SOURCE
> Task :app:mergeDebugShaders
> Task :app:compileDebugShaders NO-SOURCE
> Task :app:generateDebugAssets UP-TO-DATE
> Task :app:mergeDebugAssets
> Task :app:compressDebugAssets
> Task :app:desugarDebugFileDependencies
> Task :app:processDebugResources
> Task :app:checkDebugDuplicateClasses
> Task :app:compileDebugKotlin
> Task :app:mergeExtDexDebug

> Task :app:compileDebugKotlin
e: file:///home/runner/work/Omni/Omni/app/src/main/java/com/omni/browser/MainActivity.kt:1710:44 Unresolved reference 'hitTestResult'.
e: file:///home/runner/work/Omni/Omni/app/src/main/java/com/omni/browser/MainActivity.kt:2379:27 Unresolved reference 'v'.
e: file:///home/runner/work/Omni/Omni/app/src/main/java/com/omni/browser/MainActivity.kt:2379:27 Unsupported [literal prefixes and suffixes].
e: file:///home/runner/work/Omni/Omni/app/src/main/java/com/omni/browser/MainActivity.kt:2379:41 Unresolved reference 'optString'.

> Task :app:compileDebugKotlin FAILED
gradle/actions: Writing build results to /home/runner/work/_temp/.gradle-actions/build-results/__run_3-1797973000819.json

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

BUILD FAILED in 2m 59s
25 actionable tasks: 24 executed, 1 from cache
```
