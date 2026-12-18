# QsmCore

[简体中文](README_CN.md) · [API guide](docs/api.md) · [Android](docs/android.md) · [Write a provider](docs/provider.md)

**Build a Kotlin music player that searches multiple catalogs and keeps your place when you switch sources.** QsmCore extracts search, playback queues and timed lyrics from QsMusic into a standalone Kotlin/JVM library with Android adapters.

**0.2.0-beta.1** includes two local demo providers that synthesize the same music in different octaves. Your app supplies commercial service clients, sign-in and access policies.

| Goal | Start here |
| --- | --- |
| Search catalogs in parallel and group alternative recordings | [Core API](docs/api.md) |
| Play device music and resolve tracks on demand | [MediaStore and Media3](docs/android.md) |
| Connect a catalog you control | [Provider guide](docs/provider.md) · [Standalone consumer](consumer) |

**Add a source** · [Provider contract](docs/provider.md) · [Copy the template](consumer/src/main/kotlin/example/ExampleProvider.kt) · [Run the checks](consumer/src/main/kotlin/example/Main.kt)

## Run the sample

Install Git and JDK 21. The first build downloads Gradle and dependencies. The desktop sample runs offline without an Android SDK.

```sh
git clone https://github.com/Qiersee/QsmCore.git
cd QsmCore
./gradlew :sample:run
```

On Windows use `.\gradlew.bat :sample:run`. Open `sample/build/qsmcore-demo/preview.wav` to hear four seconds of each track. Add `--args="--play"` to the Gradle command to play all three tracks through Java Sound.

## Build from source

The first build downloads dependencies. Use `.\gradlew.bat` on Windows.

```sh
./gradlew :test :sample:test :sample:run
./gradlew :publishAllPublicationsToStagingRepository
./gradlew -p consumer run
```

The [consumer](consumer) is a separate build that uses the SDK through its Maven POM.
It is intentionally excluded from the SDK's Gradle project graph.

For Android, set `ANDROID_HOME` to an SDK containing platform 37 and build tools.
The SDK adapter supports API 23+. The demonstration app uses API 26+.

```sh
./gradlew -PwithAndroid=true review
./gradlew -PwithAndroid=true :android-sample:connectedDebugAndroidTest
```

The second command needs an emulator or test device. The first produces local archives in
`build/review` and a Maven repository in `build/repository`. Run `./gradlew review` for
a JVM-only bundle on a machine without an Android SDK.

Install `build/review/qsmcore-0.2.0-beta.1-demo.apk` on Android 8 or later. Play the first track, seek to 9 seconds and tap **Studio**. **Archive** continues one octave lower from the same position.

## Add the SDK to an existing project

Copy the generated `build/repository` directory as `repository` beside the consuming project's settings file.
In `settings.gradle.kts`, inside `dependencyResolutionManagement`, add the local repository
and keep Maven Central for transitive libraries. Android projects also need Google Maven.

```kotlin
repositories {
    exclusiveContent {
        forRepository { maven { url = file("repository").toURI() } }
        filter { includeGroup("app.qsmcore") }
    }
    google()
    mavenCentral()
}
```

In your module's `build.gradle.kts` choose one SDK dependency. Use JVM bytecode target 17
or higher and a Kotlin compiler compatible with Kotlin 2.2 metadata. The standalone SDK uses Kotlin 2.2.10 to work with the built-in compiler in Android Gradle plugin 9.5.3.

```kotlin
dependencies {
    implementation("app.qsmcore:qsmcore:0.2.0-beta.1")
    // For Android use qsmcore-android in place of qsmcore. It includes the JVM SDK.
}
```

## First query

```kotlin
import app.qsmcore.QsmCore
import app.qsmcore.catalog.*
import app.qsmcore.lyrics.LyricsParser

suspend fun findSong(audioUri: String): AudioResource {
    val song = Track(MediaId("home", "01"), "First Light", listOf(Artist("Demo")))
    val lyrics = LyricsParser.parse("[00:01]Welcome")
    val source = LibraryProvider("home", listOf(LibraryEntry(song, AudioResource(audioUri), lyrics)))
    val core = QsmCore(listOf(source))
    val hit = core.search("first").hits.single().primary
    check(core.lyrics(hit.key).indexAt(1_000) == 0)
    return core.resolve(hit.key)
}
```

Supply a URI your application can read. A provider owns its content and access policy.
Use [MediaStoreProvider](docs/android.md) for device music, or implement [MusicProvider](docs/provider.md)
for an authorized catalog. The SDK includes no commercial service clients, credentials or bypasses.

## Explore

- [Playback and queue semantics](docs/api.md#playback) describes the native Media3 adapter and single-item outputs.
- [Desktop sample](sample/src/main/kotlin/demo/Main.kt) uses Java Sound. [Android sample](android-sample) uses ExoPlayer.
- [Compatibility and updates](docs/release.md) covers version pinning and local verification.
- [Changes](CHANGELOG.md), [roadmap](ROADMAP.md), [contributing](CONTRIBUTING.md) and [third-party notices](THIRD_PARTY.md).

## License

Original QsmCore code uses [Apache-2.0](LICENSE). Keep the [MIT notice](NOTICE) for portions adapted from QsMusic. See [third-party credits](THIRD_PARTY.md).
