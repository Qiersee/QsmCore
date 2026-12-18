# Local release checklist

The canonical version is [VERSION](../VERSION). It sets the JVM and Android Maven
versions, the sample version name, and `app.qsmcore.QSMCORE_VERSION`. This Kotlin
property reads the linked library's version at runtime. Ship only
immutable coordinates outside a development sandbox.

## Acceptance run

Use JDK 21. Run these commands from the root of the standalone SDK. Windows users can
substitute `.\gradlew.bat` for `./gradlew`.

```sh
./gradlew -PwithAndroid=true review
./gradlew -p consumer run
./gradlew -PwithAndroid=true :android-sample:connectedDebugAndroidTest
```

- `review` compiles and tests the JVM SDK and sample, renders audio, runs Android lint,
  builds demo and test APKs, and stages local source and Maven archives with SHA-256 hashes.
  It does not install APKs, perform an external release, or run the consumer.
- `consumer` uses the POM directly with no Gradle project dependency on the SDK.
  To check a copied repository, pass `-PqsmcoreRepo=/absolute/path/to/repository`.
- Device tests need a test device or emulator. They exercise decoding, seeking, changing
  sources, queue controls, external callbacks, cache behavior and the player screen.
  The fake device-library provider tests require API 29+.
- With no Android SDK, `./gradlew review` stages only JVM deliverables. Use an empty
  output directory or select files listed in the new `build/review/SHA256SUMS`.

For each candidate, extract its source ZIP in a new directory and run the same checks.
Extract the Maven ZIP, inspect the module metadata and source JARs, and use a clean
consumer to ensure the release works without sibling sources. Never package the
repository working directory, app signing data, Gradle caches or local properties.

## Upgrading a consumer

1. Update `VERSION`, the explicit dependency in `consumer/build.gradle.kts`, example pins
   and the change log together. Review public API and behavioral changes.
2. Create a fresh repository with the commands above. Check exact version resolution.
3. Pin that version in the consuming project. Verify tests and release builds before
   rolling out. Retain the prior version and its matching app source for rollback.

Within a monorepo, a direct Gradle project dependency recompiles the SDK as needed.
An already-installed application receives changes through the application's next update.

### Check an existing JVM client against a new binary

Keep a copy of the consumer with its current dependency pin. Put both versions under
the same local Maven repository, each in its own version directory. Run these two
commands from the old checkout, replacing `NEW_VERSION` with the candidate version.

```sh
./gradlew -p consumer -PqsmcoreRepo=/path/to/repository run
./gradlew -p consumer -PqsmcoreRepo=/path/to/repository -PqsmcoreRuntimeVersion=NEW_VERSION run
```

The second run changes only the runtime resolution. It checks the version returned by
the linked JAR, searches a library, reads timed lyrics, resolves a track and calls the
repeat controller. This probes only those APIs. Also rebuild and test each real client.

## Before any public distribution

Run `./gradlew verifySourceRelease` from the SDK root. This local check examines the
source ZIP for Apache-2.0, the QsMusic MIT notice and unresolved review wording.
The ordinary `review` task also checks source archive integrity.
These checks do not determine ownership, authorize publication or upload files.
Use only the contents of the versioned source ZIP for a new source repository.

- Confirm authorship, upstream attribution and distribution scope.
- Verify control of the repository and Maven namespace. Supply approved POM metadata,
  including URL, maintainers and SCM information, before external publishing.
- Recheck dependencies, platform rights, privacy and required notices for each artifact.
  Retain signed release credentials outside the source tree.
- Run physical device checks for audio focus, headset transitions, service lifecycle,
  repeated playback and interruptions. Distinguish mock provider coverage from live services.
- Obtain the maintainer's release decision. There is no remote publishing target in this project.
