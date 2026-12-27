# Build errors (run 89, commit 6d82493604fa2db899b70ece63a585ed9754826a)

```
92:> Task :app:compileReleaseKotlin FAILED
93:e: file:///home/runner/work/Omni/Omni/app/src/main/java/com/omni/browser/util/PageTranslator.kt:29:23 Conflicting declarations:
95:e: file:///home/runner/work/Omni/Omni/app/src/main/java/com/omni/browser/util/PageTranslator.kt:36:23 Conflicting declarations:
97:e: file:///home/runner/work/Omni/Omni/app/src/main/java/com/omni/browser/util/PageTranslator.kt:319:57 Overload resolution ambiguity between candidates:
101:> Task :app:compileDebugKotlin FAILED
102:e: file:///home/runner/work/Omni/Omni/app/src/main/java/com/omni/browser/util/PageTranslator.kt:29:23 Conflicting declarations:
104:e: file:///home/runner/work/Omni/Omni/app/src/main/java/com/omni/browser/util/PageTranslator.kt:36:23 Conflicting declarations:
106:e: file:///home/runner/work/Omni/Omni/app/src/main/java/com/omni/browser/util/PageTranslator.kt:319:57 Overload resolution ambiguity between candidates:
111:FAILURE: Build completed with 2 failures.
115:* What went wrong:
116:Execution failed for task ':app:compileReleaseKotlin'.
129:* What went wrong:
130:Execution failed for task ':app:compileDebugKotlin'.

--- last 120 lines ---
> Task :app:mapDebugSourceSetPaths
> Task :app:checkDebugAarMetadata
> Task :app:dataBindingGenBaseClassesDebug
> Task :app:createDebugCompatibleScreenManifests
> Task :app:extractDeepLinksDebug
> Task :app:processDebugMainManifest
> Task :app:processDebugManifest
> Task :app:preDebugUnitTestBuild UP-TO-DATE
> Task :app:javaPreCompileDebug
> Task :app:javaPreCompileDebugUnitTest
> Task :app:mergeDebugNativeDebugMetadata NO-SOURCE
> Task :app:mergeDebugShaders
> Task :app:compileDebugShaders NO-SOURCE
> Task :app:generateDebugAssets UP-TO-DATE
> Task :app:mergeDebugAssets
> Task :app:compressDebugAssets
> Task :app:desugarDebugFileDependencies
> Task :app:mergeDebugJniLibFolders
> Task :app:checkDebugDuplicateClasses
> Task :app:mergeDebugNativeLibs NO-SOURCE
> Task :app:processDebugManifestForPackage
> Task :app:stripDebugDebugSymbols NO-SOURCE
> Task :app:mergeLibDexDebug
> Task :app:processDebugResources
> Task :app:validateSigningDebug
> Task :app:mergeExtDexDebug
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
> Task :app:processReleaseMainManifest
> Task :app:processReleaseManifest
> Task :app:processReleaseManifestForPackage
> Task :app:javaPreCompileRelease FROM-CACHE
> Task :app:checkReleaseAarMetadata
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
> Task :app:writeReleaseSigningConfigVersions
> Task :app:mergeReleaseResources
> Task :app:dataBindingGenBaseClassesRelease FROM-CACHE
> Task :app:processReleaseResources
> Task :app:convertLinkedResourcesToProtoRelease

> Task :app:compileReleaseKotlin FAILED
e: file:///home/runner/work/Omni/Omni/app/src/main/java/com/omni/browser/util/PageTranslator.kt:29:23 Conflicting declarations:
val MAX_BATCH_CHARS: Int
e: file:///home/runner/work/Omni/Omni/app/src/main/java/com/omni/browser/util/PageTranslator.kt:36:23 Conflicting declarations:
val MAX_BATCH_CHARS: Int
e: file:///home/runner/work/Omni/Omni/app/src/main/java/com/omni/browser/util/PageTranslator.kt:319:57 Overload resolution ambiguity between candidates:
val MAX_BATCH_CHARS: Int
val MAX_BATCH_CHARS: Int

> Task :app:compileDebugKotlin FAILED
e: file:///home/runner/work/Omni/Omni/app/src/main/java/com/omni/browser/util/PageTranslator.kt:29:23 Conflicting declarations:
val MAX_BATCH_CHARS: Int
e: file:///home/runner/work/Omni/Omni/app/src/main/java/com/omni/browser/util/PageTranslator.kt:36:23 Conflicting declarations:
val MAX_BATCH_CHARS: Int
e: file:///home/runner/work/Omni/Omni/app/src/main/java/com/omni/browser/util/PageTranslator.kt:319:57 Overload resolution ambiguity between candidates:
val MAX_BATCH_CHARS: Int
val MAX_BATCH_CHARS: Int
gradle/actions: Writing build results to /home/runner/work/_temp/.gradle-actions/build-results/__run_3-1798371079534.json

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

BUILD FAILED in 1m 28s
64 actionable tasks: 59 executed, 5 from cache
```
