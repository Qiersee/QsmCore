plugins {
    id("com.android.application")
}

android {
    namespace = "app.qsmcore.sample"
    compileSdk = 37
    sourceSets.getByName("main").assets.directories.add("../third-party/runtime")
    buildFeatures { viewBinding = true; buildConfig = true }
    defaultConfig {
        applicationId = "app.qsmcore.sample"
        minSdk = 26
        targetSdk = 37
        versionCode = 1
        versionName = rootProject.version.toString()
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

dependencies {
    implementation(project(":qsmcore-android"))
    implementation(project(":sample-library"))
    implementation("androidx.media3:media3-exoplayer:1.11.1")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.11.0")
    androidTestImplementation("androidx.test:runner:1.6.2")
    androidTestImplementation("androidx.test.ext:junit:1.2.1")
}
