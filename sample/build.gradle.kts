plugins {
    id("org.jetbrains.kotlin.jvm")
    application
}

java {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
}

kotlin.compilerOptions.jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)

dependencies {
    implementation(project(":"))
    implementation(project(":sample-library"))
    testImplementation("junit:junit:4.13.2")
}

application {
    mainClass.set("demo.MainKt")
    applicationName = "qsmcore-demo"
}

distributions {
    main {
        contents {
            from(rootProject.files("LICENSE", "NOTICE", "THIRD_PARTY.md"))
            from(rootProject.file("third-party")) { into("third-party") }
        }
    }
}

tasks.named<Zip>("distZip") {
    archiveFileName.set("qsmcore-${rootProject.version}-cli.zip")
    destinationDirectory.set(rootProject.layout.buildDirectory.dir("review"))
    isPreserveFileTimestamps = false
    isReproducibleFileOrder = true
}
