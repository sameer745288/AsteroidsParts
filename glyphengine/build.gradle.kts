plugins {
    alias(libs.plugins.android.application)
}

android {
    namespace = "dev.sam.glyphengine"
    compileSdk {
        version = release(37) { minorApiLevel = 2 }
    }
    defaultConfig {
        applicationId = "dev.sam.glyphengine"
        minSdk = 37
        targetSdk = 37
        versionCode = 2
        versionName = "1.0.1"
    }
    buildTypes {
        release {
            // Shrink and obfuscate everything. Classes named in the manifest keep their names.
            optimization { enable = true }
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
    buildFeatures { aidl = true }
    sourceSets["main"].apply {
        // Share the device contract, never the application's UI, preferences or event handlers.
        kotlin.srcDir("../app/src/main/java/dev/sam/asteroidsparts/features/glyph/hardware")
        aidl.srcDir("../app/src/rom/aidl")
    }
}

dependencies {
    testImplementation(libs.junit)
}
