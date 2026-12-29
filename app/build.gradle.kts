plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "com.example.dynamicglass"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.example.dynamicglass"
        minSdk = 31
        targetSdk = 35
        versionCode = 1
        versionName = "1.0"
    }

    testOptions {
        unitTests.isIncludeAndroidResources = true
        unitTests.all {
            // Robolectric downloads instrumented Android framework jars at test runtime,
            // independently of Gradle's dependency repositories. Use Maven Central's
            // canonical endpoint instead of the repo1 hostname default.
            it.systemProperty("robolectric.dependency.repo.url", "https://repo.maven.apache.org/maven2")
            it.systemProperty("robolectric.dependency.repo.id", "mavenCentralApache")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
}

dependencies {
    implementation("androidx.core:core:1.17.0")
    // Bundled Lottie compositions are rendered locally; no runtime network access.
    implementation("com.airbnb.android:lottie:6.7.1")
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.robolectric:robolectric:4.14.1")
}
