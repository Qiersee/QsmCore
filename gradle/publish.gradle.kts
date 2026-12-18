// Only a repository under the local build directory. No publishing credentials required.
configure<PublishingExtension> {
    publications.withType<MavenPublication>().configureEach {
        pom.licenses {
            license {
                name.set("Apache License, Version 2.0")
                url.set("https://www.apache.org/licenses/LICENSE-2.0.txt")
                distribution.set("repo")
                comments.set("See NOTICE for MIT-licensed portions adapted from QsMusic.")
            }
        }
    }
    repositories {
        maven {
            name = "staging"
            url = rootProject.layout.buildDirectory.dir("repository").get().asFile.toURI()
        }
    }
}

tasks.withType<AbstractArchiveTask>().configureEach {
    isPreserveFileTimestamps = false
    isReproducibleFileOrder = true
}
