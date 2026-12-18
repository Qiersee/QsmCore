// Resolve the optional Android plugin alongside the same Kotlin compiler as the JVM SDK.
buildscript {
    if (providers.gradleProperty("withAndroid").orNull == "true") {
        dependencies { classpath("com.android.tools.build:gradle:9.5.3") }
    }
}

plugins {
    id("org.jetbrains.kotlin.jvm")
    `java-library`
    `maven-publish`
}

group = "app.qsmcore"
if (project != rootProject) {
    // A host and the standalone SDK may be built concurrently from the same checkout.
    layout.buildDirectory.set(rootProject.layout.buildDirectory.dir("qsmcore/jvm"))
}
version = providers.fileContents(layout.projectDirectory.file("VERSION")).asText.get().trim()
require(version.toString().matches(Regex("[0-9]+[.][0-9]+[.][0-9]+(-[a-zA-Z0-9.-]+)?"))) {
    "Expected a release or pre-release version in VERSION"
}
apply(from = "gradle/publish.gradle.kts")
if (project == rootProject) apply(from = "gradle/review.gradle.kts")

val versionSource = """
    package app.qsmcore

    /** Version of the linked library, including for clients compiled against an earlier build. */
    val QSMCORE_VERSION: String get() = "$version"
""".trimIndent() + "\n"
val generateVersion = tasks.register("generateVersion") {
    val directory = layout.buildDirectory.dir("generated/version")
    // The template is an input too. Changing how the version is accessed must invalidate old code.
    inputs.property("source", versionSource)
    outputs.dir(directory)
    doLast {
        val output = directory.get().file("app/qsmcore/Version.kt").asFile
        output.parentFile.mkdirs()
        output.writeText(versionSource)
    }
}

tasks.withType<Jar>().configureEach {
    from(project.files("LICENSE", "NOTICE")) { into("META-INF/qsmcore") }
}

java {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
    withSourcesJar()
}

kotlin {
    sourceSets.named("main") { kotlin.srcDir(generateVersion) }
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
    }
}

dependencies {
    api("org.jetbrains.kotlinx:kotlinx-coroutines-core:1.11.0")
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.jetbrains.kotlinx:kotlinx-coroutines-test:1.11.0")
}

publishing {
    publications {
        create<MavenPublication>("sdk") {
            from(components["java"])
            pom {
                name.set("QsmCore")
                description.set("Music providers, search, playback and synchronized lyrics for Kotlin/JVM")
            }
        }
    }
}
