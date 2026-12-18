import java.security.MessageDigest
import java.util.zip.ZipFile

// These archives are review inputs. Nothing in this build contacts a publishing service.
val tag = project.version.toString()
val sourceFiles = listOf(
    "README.md", "README_CN.md", "CONTRIBUTING.md", "THIRD_PARTY.md", "CHANGELOG.md",
    "ROADMAP.md", "VERSION", "build.gradle.kts", "settings.gradle.kts", "gradle.properties",
    "gradlew.bat", "gradle/wrapper/gradle-wrapper.jar",
    "gradle/wrapper/gradle-wrapper.properties",
    "gradle/publish.gradle.kts", "gradle/review.gradle.kts", "third-party/gradle/LICENSE",
    "third-party/gradle/NOTICE", "third-party/runtime/Apache-2.0.txt",
    "third-party/runtime/QsMusic-LICENSE.txt", "third-party/runtime/DEPENDENCIES.md", "docs/*.md",
)
val modules = listOf("", "qsmcore-android/", "sample/", "sample-library/", "android-sample/", "consumer/")

// File trees exclude these Git files by default. Stage only the two intended files under
// plain names and add their leading dots at archive time without changing global exclusions.
val gitFiles = listOf("gitignore", "gitattributes").associateWith { file(".$it") }
val stagedGit = layout.buildDirectory.dir("generated/review")
val stageGitFiles = tasks.register("stageGitFiles") {
    inputs.files(gitFiles.values)
    outputs.dir(stagedGit)
    doLast {
        gitFiles.forEach { (name, input) -> input.copyTo(stagedGit.get().file(name).asFile, overwrite = true) }
    }
}

val sourceArchive = tasks.register<Zip>("sourceArchive") {
    group = "distribution"
    archiveFileName.set("qsmcore-$tag-source.zip")
    destinationDirectory.set(layout.buildDirectory.dir("review"))
    into("qsmcore-$tag") {
        from(projectDir) {
            include(sourceFiles)
            include("LICENSE", "NOTICE")
            for (module in modules) {
                for (set in listOf("main", "test", "androidTest")) include("${module}src/$set/kotlin/**/*.kt")
                include("${module}src/main/res/**/*.xml")
                include("${module}src/main/AndroidManifest.xml")
                if (module.isNotEmpty()) include("${module}build.gradle.kts")
            }
            include("consumer/settings.gradle.kts", "consumer/gradle.properties")
        }
        from(stageGitFiles) { include(gitFiles.keys); rename { ".$it" } }
        from("gradlew") { filePermissions { unix("755") } }
    }
}

val androidEnabled = providers.gradleProperty("withAndroid").orNull == "true"
val publishedFiles = buildList {
    fun artifact(module: String, extension: String) {
        val base = "app/qsmcore/$module/$tag/$module-$tag"
        addAll(listOf("$base.$extension", "$base-sources.jar", "$base.pom", "$base.module"))
    }
    artifact("qsmcore", "jar")
    if (androidEnabled) artifact("qsmcore-android", "aar")
}
val repositoryArchive = tasks.register<Zip>("repositoryArchive") {
    group = "distribution"
    dependsOn(":publishAllPublicationsToStagingRepository")
    if (androidEnabled) dependsOn(":qsmcore-android:publishAllPublicationsToStagingRepository")
    archiveFileName.set("qsmcore-$tag-" + (if (androidEnabled) "maven" else "jvm-maven") + ".zip")
    destinationDirectory.set(layout.buildDirectory.dir("review"))
    into("repository") {
        from(projectDir) { include("LICENSE", "NOTICE", "THIRD_PARTY.md")
            include(sourceFiles.filter { it.startsWith("third-party/") }) }
        from(layout.buildDirectory.dir("repository")) {
            for (path in publishedFiles) {
                include(path, "$path.md5", "$path.sha1", "$path.sha256", "$path.sha512")
            }
        }
    }
}

// Inspect the same archive that a new maintainer receives, including on JVM-only machines.
val verifySourceArchive = tasks.register("verifySourceArchive") {
    group = "verification"
    dependsOn(sourceArchive)
    doLast {
        ZipFile(sourceArchive.get().archiveFile.get().asFile).use { zip ->
            val prefix = "qsmcore-$tag/"
            val paths = mutableSetOf<String>()
            val required = sourceFiles.filterNot { '*' in it } + listOf(
                "gradlew", ".gitignore", ".gitattributes", "consumer/build.gradle.kts",
                "consumer/settings.gradle.kts", "consumer/gradle.properties",
                "src/main/kotlin/app/qsmcore/QsmCore.kt", "qsmcore-android/build.gradle.kts",
                "docs/api.md", "docs/android.md", "docs/provider.md", "docs/provider_CN.md", "docs/release.md",
                "consumer/src/main/kotlin/example/ExampleProvider.kt", "src/main/kotlin/app/qsmcore/catalog/ProviderCapabilities.kt", "docs/device-checks.md",
            ) + listOf("LICENSE", "NOTICE").filter { file(it).isFile }
            for (entry in zip.entries()) {
                if (entry.isDirectory) continue
                val path = entry.name.removePrefix(prefix)
                check(entry.name.startsWith(prefix) && '\\' !in path && ':' !in path &&
                    path.split('/').none { it in listOf("", ".", "..", ".gradle", ".git", "build", ".idea") } &&
                    paths.add(path.lowercase())) { "Unexpected or duplicate archive path: ${entry.name}" }
                val data = zip.getInputStream(entry).use { it.readBytes() }
                check(data.contentEquals(file(path).readBytes())) { "Source ZIP differs from checkout: $path" }
                if (path.endsWith(".kt") || path.endsWith(".xml") || path.endsWith(".properties")) {
                    val body = data.toString(Charsets.UTF_8)
                    check(!body.contains("app.qsmusic.") && !body.contains("BEGIN PRIVATE KEY") &&
                        !Regex("""(?i)(?<![a-z])(?:[a-z]:[\\/]|/Users/|/home/)[^\s]+""").containsMatchIn(body)) {
                        "Review possible host-specific data in $path"
                    }
                }
            }
            required.forEach { path ->
                check(zip.getEntry(prefix + path) != null) { "Source ZIP missing $path" }
            }
            logger.lifecycle("Verified ${paths.size} source files in ${zip.name}")
        }
    }
}

tasks.register("verifySourceRelease") {
    group = "verification"
    description = "Check source distribution metadata without publishing anything."
    dependsOn(verifySourceArchive)
    doLast {
        ZipFile(sourceArchive.get().archiveFile.get().asFile).use { zip ->
            fun read(path: String): String = zip.getEntry("qsmcore-$tag/$path")?.let {
                zip.getInputStream(it).bufferedReader().use { reader -> reader.readText() }
            }.orEmpty()
            val issues = mutableListOf<String>()
            if (read("LICENSE").isBlank()) issues += "Missing project LICENSE at the archive root"
            val mit = read("third-party/runtime/QsMusic-LICENSE.txt").trim()
            if (mit.isEmpty() || !read("NOTICE").contains(mit)) issues += "Missing QsMusic MIT notice"
            if (read("LICENSE") != read("third-party/runtime/Apache-2.0.txt")) issues += "Expected Apache-2.0"
            val pending = mapOf(
                "README.md" to "Local review build",
                "README_CN.md" to "尚待确认",
                "THIRD_PARTY.md" to "has not selected a license",
                "CONTRIBUTING.md" to "Contribution terms and a public tracker are pending",
                "third-party/runtime/DEPENDENCIES.md" to "distribution terms remain pending",
            )
            for ((path, marker) in pending) {
                if (read(path).contains(marker)) issues += "Pending release wording in $path"
            }
            check(issues.isEmpty()) { issues.joinToString("\n") }
        }
    }
}

tasks.register("review") {
    group = "verification"
    description = "Check the SDK and stage a local source archive, Maven repository and runnable samples."
    dependsOn(verifySourceArchive, repositoryArchive, ":test", ":sample:test", ":sample:run", ":sample:distZip")
    if (androidEnabled) {
        dependsOn(":qsmcore-android:lintRelease", ":android-sample:assembleDebug",
            ":android-sample:assembleDebugAndroidTest", ":android-sample:lintDebug")
    }
    doLast {
        check(file("consumer/build.gradle.kts").readText().contains("app.qsmcore:qsmcore:$tag\"")) {
            "Update the pinned consumer example to match VERSION"
        }
        val sourceZip = sourceArchive.get().archiveFile.get().asFile
        val mavenZip = repositoryArchive.get().archiveFile.get().asFile
        ZipFile(mavenZip).use { zip ->
            publishedFiles.forEach { path ->
                check(zip.getEntry("repository/$path") != null) { "Maven ZIP missing $path" }
            }
        }
        val dir = layout.buildDirectory.dir("review").get().asFile
        val files = mutableListOf(File(dir, "qsmcore-$tag-cli.zip"), sourceZip, mavenZip)
        val preview = File(dir, "qsmcore-$tag-preview.wav")
        file("sample/build/qsmcore-demo/preview.wav").copyTo(preview, overwrite = true)
        files += preview
        if (androidEnabled) {
            val apk = File(dir, "qsmcore-$tag-demo.apk")
            file("android-sample/build/outputs/apk/debug/android-sample-debug.apk").copyTo(apk, overwrite = true)
            files += apk
        }
        val sums = files.sortedBy { it.name }.joinToString("\n", postfix = "\n") { artifact ->
            val digest = MessageDigest.getInstance("SHA-256").digest(artifact.readBytes())
            digest.joinToString("") { "%02x".format(it) } + "  " + artifact.name
        }
        File(dir, "SHA256SUMS").writeText(sums)
        logger.lifecycle("Local review files: $dir")
    }
}
