# Distribution status and third-party inventory

QsmCore's original code is licensed under [Apache-2.0](LICENSE).
Retain [NOTICE](NOTICE) with the original MIT terms for portions adapted from QsMusic.
Third-party components retain their own terms.

The first extraction reuses QsMusic's playback progress checks, external synchronization,
lyric parsing and speaker tags, cross-source song matching, Media3 queue and cache handling,
and local-library mapping. The standalone source archive contains no platform-specific
commercial catalog client, app account configuration or signing key. The sample synthesizes
its own audio and draws its covers from code.

## Code adapted from QsMusic

The [original QsMusic MIT notice](third-party/runtime/QsMusic-LICENSE.txt) credits
Qiersee and QsMusic contributors. Keep this notice with the adapted code.

| QsmCore files | Origin in QsMusic and scope of the changes |
| --- | --- |
| `PlaybackProgress.kt`, `PlaybackSample.kt` | Existing timing model and stall recovery from the initial extraction. |
| `ExternalSession.kt`, `ExternalSync.kt` | Player synchronization separated into a Kotlin state machine and Media3 callbacks. |
| `Lyrics.kt` | Timed lyrics and singer detection separated from host labels and lookup services. |
| `Search.kt`, `Queues.kt` | Matching, source ordering and queue mixing generalized for caller-defined track types. |
| `Media3Controller.kt`, `AudioCache.kt`, `MediaStoreProvider.kt` | Player commands, cache eviction and local library scanning separated from host preferences and permissions. |

The samples use synthetic tracks. Commercial service request implementations,
recommendation engines, fingerprinting, host artwork and UI libraries are outside
the standalone source archive.

## Dependency inventory

See the [full runtime graphs](third-party/runtime/DEPENDENCIES.md) and the
[Apache License 2.0 text](third-party/runtime/Apache-2.0.txt). The CLI ZIP includes
both files. The demo APK carries them in its assets directory. The dependency metadata
below is a working inventory. Public distribution still needs a separate review.

| Component | Purpose | Declared license or notice |
| --- | --- | --- |
| Kotlin stdlib 2.2.20 | JVM / Android runtime, CLI distribution | Apache 2.0 |
| kotlinx-coroutines-core and Android 1.11.0 | Structured concurrency | Apache 2.0 |
| JetBrains annotations 23.0.0 | CLI runtime dependency | Apache 2.0 |
| AndroidX Media3 common, datasource and ExoPlayer 1.11.1 | Android adapter and demo | Apache 2.0 |
| JUnit 4.13.2 | JVM tests | Eclipse Public License 1.0 |
| kotlinx-coroutines-test 1.11.0 | Virtual-time tests | Apache 2.0 |
| AndroidX Test runner and JUnit extension | Device tests | AndroidX test tooling |
| Gradle wrapper 9.9.3 | Build tooling | [Distribution license](third-party/gradle/LICENSE) and [notices](third-party/gradle/NOTICE) |

The wrapper uses Gradle's binary distribution and pins its SHA-256 digest. Kotlin and
coroutines are from JetBrains. AndroidX components are from the Android Open Source
Project. The Gradle distribution license file includes the Apache License 2.0 text.
The JVM JAR and Android AAR use Maven dependencies. The desktop application ZIP also
contains runtime JARs, and the demo APK contains Android runtime libraries.

Before distributing binaries, review the resolved transitive graphs and any additional
notices per target. From this directory, inspect `./gradlew :sample:dependencies --configuration runtimeClasspath` and
`./gradlew -PwithAndroid=true :android-sample:dependencies --configuration debugRuntimeClasspath`.
The APK provided for evaluation is debug-signed.
