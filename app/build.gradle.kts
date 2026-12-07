import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    id("com.google.gms.google-services")
}

val syncConfig = Properties().apply {
    val file = rootProject.file("sync-access.properties")
    if (file.exists()) file.inputStream().use { load(it) }
}
val syncVerifier = providers.environmentVariable("CHINLEARN_SYNC_PASSWORD_SHA256")
    .orElse(syncConfig.getProperty("syncPasswordSha256", "")).get()
require(syncVerifier.isEmpty() || syncVerifier.matches(Regex("[0-9a-fA-F]{64}"))) {
    "Sync verifier must be a SHA-256 hex digest."
}

android {
    buildFeatures { buildConfig = true }

    namespace = "com.example.chinlern"
    compileSdk {
        version = release(37)
    }

    defaultConfig {
        applicationId = "com.example.chinlern"
        minSdk = 24
        targetSdk = 37
        versionCode = 19
        versionName = "2.9.4"
        buildConfigField("String", "SYNC_PASSWORD_SHA256", "\"$syncVerifier\"")

        testInstrumentationRunner = "com.example.chinlern.SafeTestRunner"
    }

    buildTypes {
        release {
            optimization {
                enable = true
                packageScope = setOf("androidx.**", "kotlin.**", "kotlinx.**")
            }
        }
        create("rustore") {
            initWith(getByName("release"))
            // Partial R8 optimization produces an inaccessible Kotlin superclass
            // during AndroidX Startup when the Firebase dependencies are absent.
            optimization { enable = false }
            buildConfigField("String", "SYNC_PASSWORD_SHA256", "\"\"")
        }
    }
    sourceSets {
        getByName("debug").kotlin.directories.add("src/online/java")
        getByName("release").kotlin.directories.add("src/online/java")
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
}

androidComponents.onVariants(androidComponents.selector().withBuildType("rustore")) { variant ->
    variant.outputs.forEach {
        it.versionCode.set(18)
        it.versionName.set("2.9.3-rustore")
    }
}

// The offline variant ships without Firebase resources or runtime dependencies.
tasks.matching { it.name == "processRustoreGoogleServices" }.configureEach { enabled = false }

dependencies {
    // BoM 35 requires Kotlin 2.4 metadata; AGP's bundled compiler is currently 2.2.
    for (configuration in listOf("debugImplementation", "releaseImplementation")) {
        add(configuration, platform("com.google.firebase:firebase-bom:34.16.0"))
        add(configuration, "com.google.firebase:firebase-auth")
        add(configuration, "com.google.firebase:firebase-firestore")
    }
    implementation(libs.androidx.activity.ktx)
    implementation(libs.androidx.appcompat)
    implementation(libs.androidx.constraintlayout)
    implementation(libs.androidx.core.ktx)
    implementation("androidx.viewpager:viewpager:1.0.0")
    implementation("androidx.webkit:webkit:1.12.1")
    implementation(libs.material)
    testImplementation(libs.junit)
    testImplementation("org.json:json:20240303")
    androidTestImplementation(libs.androidx.espresso.core)
    androidTestImplementation(libs.androidx.junit)
}
