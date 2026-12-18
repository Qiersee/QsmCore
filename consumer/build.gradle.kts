plugins {
    kotlin("jvm") version "2.2.10"
    application
}

val sdk = "app.qsmcore:qsmcore:0.1.0-beta.1"
dependencies { implementation(sdk) }

application { mainClass.set("example.MainKt") }

// Set this only for an upgrade check. The compile classpath stays pinned to the old SDK.
val runtimeVersion = providers.gradleProperty("qsmcoreRuntimeVersion").orNull
if (runtimeVersion != null) {
    configurations.named("runtimeClasspath") {
        resolutionStrategy.force("app.qsmcore:qsmcore:$runtimeVersion")
    }
}
tasks.named<JavaExec>("run") {
    systemProperty("qsmcore.expected", runtimeVersion ?: sdk.substringAfterLast(':'))
}
