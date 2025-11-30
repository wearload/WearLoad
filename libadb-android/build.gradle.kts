plugins {
    id("com.android.library")
    kotlin("android")
}

android {
    namespace = "com.github.muntashirakon.adb"
    compileSdk = 36

    defaultConfig {
        minSdk = 26
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    // Modern way to set targetSdk for libraries
    testOptions {
        targetSdk = 36
    }
    lint {
        targetSdk = 36
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
}

kotlin {
    jvmToolchain(11)
}

dependencies {
    implementation(libs.androidx.annotation)
    implementation(libs.bouncycastle)
    implementation(libs.spake2)
}
