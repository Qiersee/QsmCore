pluginManagement {
    repositories {
        if (providers.gradleProperty("useMirrors").orNull == "true") {
            maven("https://maven.aliyun.com/repository/gradle-plugin")
            maven("https://maven.aliyun.com/repository/public")
        }
        gradlePluginPortal()
        mavenCentral()
    }
}

dependencyResolutionManagement {
    repositories {
        exclusiveContent {
            forRepository {
                maven {
                    url = file(providers.gradleProperty("qsmcoreRepo").getOrElse("../build/repository")).toURI()
                    // Exercise the POM as well as Gradle module metadata in the regular app build.
                    metadataSources { mavenPom(); ignoreGradleMetadataRedirection() }
                }
            }
            filter { includeGroup("app.qsmcore") }
        }
        if (providers.gradleProperty("useMirrors").orNull == "true") {
            maven("https://maven.aliyun.com/repository/public")
        }
        mavenCentral()
    }
}

rootProject.name = "qsmcore-consumer"
