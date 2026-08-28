import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.ksp)
    alias(libs.plugins.hilt)
}

android {
    namespace = "io.shelldroid"
    compileSdk = libs.versions.compileSdk.get().toInt()

    signingConfigs {
        create("release") {
            // Resolve relative to the repo root so the path works regardless of
            // which module evaluates it (file() alone resolves against app/).
            storeFile = rootProject.file(System.getenv("SHELLDROID_KEYSTORE") ?: "shelldroid-upload.jks")
            storePassword = System.getenv("SHELLDROID_KEYSTORE_PASS") ?: ""
            keyAlias = "upload"
            keyPassword = System.getenv("SHELLDROID_KEY_PASS") ?: ""
        }
    }

    defaultConfig {
        applicationId = "com.ebadenes.shelldroid"
        minSdk = libs.versions.minSdk.get().toInt()
        targetSdk = libs.versions.targetSdk.get().toInt()
        versionCode = 7
        versionName = "1.5.0"
        ndk {
            // Align with :core:ssh-native. We only ship 64-bit.
            abiFilters += listOf("arm64-v8a", "x86_64")
        }
    }

    flavorDimensions += "distribution"
    productFlavors {
        create("prod") {
            dimension = "distribution"
        }
        create("dev") {
            dimension = "distribution"
            applicationId = "dev.ebadenes.shelldroid"
        }
    }

    buildTypes {
        getByName("release") {
            isMinifyEnabled = false
            signingConfig = signingConfigs.getByName("release")
        }
    }

    lint {
        disable += "Instantiatable"
    }

    buildFeatures {
        compose = true
    }

    packaging {
        jniLibs {
            // libtermux.so is Termux's createSubprocess JNI; we override
            // initializeEmulator and never spawn a local process, so the
            // native lib is dead weight — and it's not 16 KB aligned.
            excludes += "**/libtermux.so"
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

}

kotlin {
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_17)
    }
}

dependencies {
    implementation(project(":core:ssh"))
    implementation(project(":core:ssh-native"))
    implementation(project(":core:db"))
    implementation(project(":core:security"))
    implementation(project(":core:ui"))
    implementation(project(":feature:hosts"))
    implementation(project(":feature:identities"))
    implementation(project(":feature:terminal"))
    implementation(project(":feature:snippets"))
    implementation(project(":feature:portforward"))
    implementation(project(":feature:herdr"))
    implementation(project(":service:session"))

    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.bundles.compose)
    implementation(libs.androidx.compose.material.icons.extended)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.core.splashscreen)
    implementation("androidx.appcompat:appcompat:1.7.1")
    implementation(libs.androidx.navigation.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.lifecycle.process)

    implementation(libs.hilt.android)
    implementation("androidx.hilt:hilt-navigation-compose:1.2.0")
    ksp(libs.hilt.compiler)
}
