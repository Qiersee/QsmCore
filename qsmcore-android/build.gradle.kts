plugins {
    id("com.android.library")
    `maven-publish`
}

val core = if (projectDir.parentFile == rootProject.projectDir) rootProject else project(":qsmcore")
if (core != rootProject) {
    layout.buildDirectory.set(rootProject.layout.buildDirectory.dir("qsmcore/android"))
}
group = "app.qsmcore"
version = core.file("VERSION").readText().trim()
apply(from = core.file("gradle/publish.gradle.kts"))

abstract class GenerateNotices : DefaultTask() {
    @get:InputFiles @get:PathSensitive(PathSensitivity.NAME_ONLY)
    abstract val texts: ConfigurableFileCollection
    @get:OutputDirectory abstract val output: DirectoryProperty

    @TaskAction fun generate() {
        val dir = output.get().dir("qsmcore").asFile
        dir.mkdirs()
        texts.forEach { it.copyTo(dir.resolve(it.name), overwrite = true) }
    }
}

val notices = core.files("LICENSE", "NOTICE")
tasks.withType<Jar>().configureEach {
    from(notices) { into("META-INF/qsmcore-android") }
}
androidComponents.onVariants { variant ->
    val generate = tasks.register<GenerateNotices>("generate${variant.name.replaceFirstChar { it.uppercase() }}Notices") {
        texts.from(notices)
    }
    variant.sources.assets!!.addGeneratedSourceDirectory(generate, GenerateNotices::output)
}

android {
    namespace = "app.qsmcore.android"
    compileSdk = 37
    defaultConfig { minSdk = 23 }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    publishing { singleVariant("release") { withSourcesJar() } }
}

dependencies {
    api(project(core.path))
    api("androidx.media3:media3-common:1.11.1")
    api("androidx.media3:media3-datasource:1.11.1")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.11.0")
}

afterEvaluate {
    publishing {
        publications {
            create<MavenPublication>("android") {
                from(components["release"])
                pom {
                    name.set("QsmCore Android")
                    description.set("Media3 playback and cache adapters for QsmCore")
                }
            }
        }
    }
}
