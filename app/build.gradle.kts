plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "com.omni.browser"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.omni.browser"
        minSdk = 26
        targetSdk = 35
        versionCode = 64
        versionName = "38.0"
        vectorDrawables.useSupportLibrary = true
        // Ship only the two languages the app is written in: every library
        // translation that is dropped is download size saved.
        resourceConfigurations += setOf("en", "th")
    }

    // Release signing: a keystore is committed under /keystore so that every
    // build of the same version line can upgrade the previous install.
    val keystoreFile = rootProject.file("keystore/omni-release.jks")
    val hasKeystore = keystoreFile.exists()

    signingConfigs {
        if (hasKeystore) {
            create("release") {
                storeFile = keystoreFile
                storePassword = System.getenv("OMNI_STORE_PASSWORD") ?: "omni-browser"
                keyAlias = System.getenv("OMNI_KEY_ALIAS") ?: "omni"
                keyPassword = System.getenv("OMNI_KEY_PASSWORD") ?: "omni-browser"
            }
        }
    }

    buildTypes {
        release {
            // R8 + resource shrinking: the release APK is roughly a third
            // smaller, which is the download the user actually pays for.
            isMinifyEnabled = true
            isShrinkResources = true
            if (hasKeystore) {
                signingConfig = signingConfigs.getByName("release")
            }
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
        debug {
            isMinifyEnabled = false
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
    }

    buildFeatures {
        viewBinding = true
        buildConfig = true
    }

    lint {
        abortOnError = false
        checkReleaseBuilds = false
    }

    packaging {
        resources {
            excludes += setOf(
                "META-INF/AL2.0",
                "META-INF/LGPL2.1",
                "META-INF/*.kotlin_module",
                "META-INF/*.version",
                "META-INF/DEPENDENCIES",
                "META-INF/LICENSE*",
                "META-INF/NOTICE*",
                "DebugProbesKt.bin",
                "kotlin-toolkit.properties",
                "kotlin-tooling-metadata.json"
            )
        }
    }
}

dependencies {
    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.appcompat:appcompat:1.7.0")
    implementation("androidx.activity:activity-ktx:1.9.3")
    implementation("com.google.android.material:material:1.12.0")
    implementation("androidx.recyclerview:recyclerview:1.3.2")
    implementation("androidx.constraintlayout:constraintlayout:2.1.4")
    implementation("androidx.webkit:webkit:1.12.1")
    implementation("androidx.documentfile:documentfile:1.0.1")
    implementation("androidx.drawerlayout:drawerlayout:1.2.0")
    implementation("com.google.zxing:core:3.5.3")
    // 23.0: on-device translation and language detection (Google ML Kit)
    implementation("com.google.mlkit:translate:17.0.3")
    implementation("com.google.mlkit:language-id:17.0.6")
    // 24.0: secure DNS over HTTPS, in the app, with no VPN
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    implementation("com.squareup.okhttp3:okhttp-dnsoverhttps:4.12.0")

    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20240303")
}
