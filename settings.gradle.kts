pluginManagement {
    repositories {
        if (providers.gradleProperty("useMirrors").orNull == "true") {
            maven("https://maven.aliyun.com/repository/google")
            maven("https://maven.aliyun.com/repository/gradle-plugin")
            maven("https://maven.aliyun.com/repository/public")
        }
        if (providers.gradleProperty("withAndroid").orNull == "true") google()
        gradlePluginPortal()
        mavenCentral()
    }
    plugins {
        id("org.jetbrains.kotlin.jvm") version "2.2.10"
    }
}

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        if (providers.gradleProperty("useMirrors").orNull == "true") {
            maven("https://maven.aliyun.com/repository/google")
            maven("https://maven.aliyun.com/repository/public")
        }
        if (providers.gradleProperty("withAndroid").orNull == "true") google()
        mavenCentral()
    }
}

rootProject.name = "qsmcore"
include(":sample", ":sample-library")
if (providers.gradleProperty("withAndroid").orNull == "true") {
    include(":qsmcore-android", ":android-sample")
}
