plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
}

android {
    namespace = "dev.sam.asteroidsparts"
    compileSdk {
        version = release(37) {
            minorApiLevel = 2
        }
    }

    defaultConfig {
        applicationId = "dev.sam.asteroidsparts"
        minSdk = 37
        targetSdk = 37
        versionCode = 2
        versionName = "1.0.1"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    val legacy = providers.gradleProperty("legacyGlyphBridge").orNull == "true"
    buildTypes {
        debug {
            buildConfigField("boolean", "LEGACY_GLYPH_BRIDGE", legacy.toString())
        }
        create("rom") {
            isDebuggable = false
            matchingFallbacks += "release"
            // Shrink and obfuscate everything. Classes named in the manifest keep their names.
            optimization { enable = true }
        }
        release {
            optimization {
                enable = true
                packageScope = setOf("androidx.**", "kotlin.**", "kotlinx.**")
            }
        }
    }
    sourceSets["debug"].kotlin.directories.addAll(listOf("src/standalone/java", "src/monitors/java"))
    sourceSets["release"].kotlin.directories.add("src/standalone/java")
    sourceSets["rom"].kotlin.directories.add("src/monitors/java")
    // Plain Java that the ROM's key handler compiles into system_server.
    sourceSets["test"].java.directories.add("../rom/assistkey/policy")
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
    buildFeatures {
        buildConfig = true
        compose = true
        aidl = true
    }
}

dependencies {
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.datastore.preferences)
    testImplementation(libs.junit)
    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.compose.ui.test.junit4)
    androidTestImplementation(libs.androidx.espresso.core)
    androidTestImplementation(libs.androidx.junit)
    debugImplementation(libs.androidx.compose.ui.test.manifest)
    debugImplementation(libs.androidx.compose.ui.tooling)
}
