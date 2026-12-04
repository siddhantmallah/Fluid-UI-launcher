import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
}

android {
    namespace = "app.kite.launcher"
    compileSdk = 37

    defaultConfig {
        // The Play Store package name: permanent once the app is uploaded. (The Kotlin code keeps its
        // app.kite.launcher package via `namespace`; that's internal and never shown.)
        applicationId = "app.fluidai.launcher"
        // Android 8.0+ gives us adaptive icons, app shortcuts and work-profile APIs on every device.
        minSdk = 26
        // Track the newest platform so the launcher opts into current behaviour (edge-to-edge, predictive back, ...).
        targetSdk = 37
        versionCode = 12
        versionName = "1.4.0"
        // Where in-app "Report AI response" sends reports (Play's AI-generated content policy). Set
        // aiReportUrl in gradle.properties or ~/.gradle/gradle.properties, e.g. a Google Form's formResponse URL
        // or any HTTPS endpoint that accepts a form POST. Empty: reports fall back to the issue tracker.
        buildConfigField("String", "AI_REPORT_URL", "\"${(project.findProperty("aiReportUrl") as String?).orEmpty()}\"")
        // For a Google Form: which form field (entry.N) receives each report field, as
        // aiReportFields=reason=entry.1,note=entry.2,question=entry.3,answer=entry.4,version=entry.5
        buildConfigField("String", "AI_REPORT_FIELDS", "\"${(project.findProperty("aiReportFields") as String?).orEmpty()}\"")
    }

    // Google Play upload key, kept out of git: create keystore.properties in the project root with
    //   storeFile=C:/path/to/upload-key.jks
    //   storePassword=...
    //   keyAlias=upload
    //   keyPassword=...
    val uploadProps = rootProject.file("keystore.properties")
    signingConfigs {
        if (uploadProps.exists()) {
            val p = Properties().apply { uploadProps.inputStream().use { load(it) } }
            create("upload") {
                storeFile = file(p.getProperty("storeFile"))
                storePassword = p.getProperty("storePassword")
                keyAlias = p.getProperty("keyAlias")
                keyPassword = p.getProperty("keyPassword")
            }
        }
    }

    buildTypes {
        debug {
            // Installs next to the Google Play copy (which is signed with Play's key) instead of clashing with it.
            applicationIdSuffix = ".dev"
            versionNameSuffix = "-dev"
        }
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            // Signed with your upload key from keystore.properties. Without it the release build stops (see
            // checkUploadKey below) instead of quietly signing with the debug key: a debug-signed build that got
            // out could be replaced by anyone holding the well-known debug key. To try release code on a phone
            // without the upload key, build the bench variant.
            signingConfig = signingConfigs.findByName("upload")
        }
        // Release code (R8, not debuggable) installed as the .dev copy, for measuring real smoothness on a phone.
        create("bench") {
            initWith(getByName("release"))
            applicationIdSuffix = ".dev"
            versionNameSuffix = "-bench"
            signingConfig = signingConfigs.getByName("debug")
            matchingFallbacks += listOf("release")
        }
    }
    // The bench build also carries the debug-only lab pages (buddies, glass), to measure them on release code.
    sourceSets.getByName("bench") {
        java.directories += "src/debug/java"
        kotlin.directories += "src/debug/java"
        manifest.srcFile("src/debug/AndroidManifest.xml")
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    packaging {
        resources.excludes += "/META-INF/{AL2.0,LGPL2.1}"
    }
}

// Fails a release APK / bundle early, with the reason, when the upload key isn't set up. Only checks that
// keystore.properties exists; AGP itself reports a wrong or incomplete key. Debug and bench builds are unaffected.
val checkUploadKey = tasks.register("checkUploadKey") {
    val missing = !rootProject.file("keystore.properties").exists()
    doLast {
        if (missing) {
            throw GradleException(
                "Release builds must be signed with the upload key, and keystore.properties is missing from the " +
                    "project root (see the comment above signingConfigs in app/build.gradle.kts). For a release-like " +
                    "build to install on a phone, use the bench variant (assembleBench).",
            )
        }
    }
}
tasks.configureEach {
    if (name in setOf("assembleRelease", "bundleRelease", "packageRelease", "packageReleaseBundle", "signReleaseBundle")) {
        dependsOn(checkUploadKey)
    }
}

dependencies {
    testImplementation("junit:junit:4.13.2")
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.datastore.preferences)
    // Foldables: where the hinge is and how the device is held, so nothing sits across the fold.
    implementation(libs.androidx.window)
    implementation(libs.kotlinx.coroutines.android)
    // On-device Gemini Nano (via Android AICore) for Fluid AI. Optional at runtime: Kite falls back to rules.
    implementation(libs.mlkit.genai.prompt)
    // "Update available" prompts through Google Play (Play installs it; the app never updates itself).
    implementation(libs.play.app.update)
    // Installs the ahead-of-time compile profile (src/main/baseline-prof.txt) on sideloaded installs too,
    // so the first scrolls and animations after an update don't stutter while the JIT warms up.
    implementation(libs.androidx.profileinstaller)

    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    // Clock and Breath fonts, downloaded once from Google Fonts through Play services.
    implementation(libs.androidx.compose.ui.text.google.fonts)
    implementation(libs.androidx.compose.foundation)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material.icons)
    implementation(libs.androidx.compose.ui.tooling.preview)
    debugImplementation(libs.androidx.compose.ui.tooling)
}
