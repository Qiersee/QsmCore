# QsmCore runtime dependencies

This inventory covers the external components Gradle resolved for the desktop sample,
the Android library and the Android demo in 0.2.0-beta.1. The rows include metadata
modules, version alignment and empty compatibility artifacts. They describe the dependency
graphs. Applications package only the code and resources selected by their build.

The published POMs for these components, including the Guava parent POMs, declare
the [Apache License, Version 2.0](Apache-2.0.txt). The text is included for these
dependencies. Original QsmCore code uses Apache-2.0. See [the MIT notice](QsMusic-LICENSE.txt) for portions from QsMusic.

| Component and version | Runtime graph |
| --- | --- |
| `androidx.annotation:annotation-experimental:1.3.1` | Android library, Android demo |
| `androidx.annotation:annotation-jvm:1.6.0` | Android library, Android demo |
| `androidx.annotation:annotation:1.6.0` | Android library, Android demo |
| `androidx.databinding:viewbinding:9.5.3` | Android demo |
| `androidx.exifinterface:exifinterface:1.3.6` | Android library, Android demo |
| `androidx.media3:media3-common:1.11.1` | Android library, Android demo |
| `androidx.media3:media3-container:1.11.1` | Android demo |
| `androidx.media3:media3-database:1.11.1` | Android library, Android demo |
| `androidx.media3:media3-datasource:1.11.1` | Android library, Android demo |
| `androidx.media3:media3-decoder:1.11.1` | Android demo |
| `androidx.media3:media3-exoplayer:1.11.1` | Android demo |
| `androidx.media3:media3-extractor:1.11.1` | Android demo |
| `com.google.guava:failureaccess:1.0.2` | Android library, Android demo |
| `com.google.guava:guava:33.3.1-android` | Android library, Android demo |
| `com.google.guava:listenablefuture:9999.0-empty-to-avoid-conflict-with-guava` | Android library, Android demo |
| `org.jetbrains.kotlin:kotlin-stdlib:2.2.20` | Android library, CLI, Android demo |
| `org.jetbrains.kotlinx:kotlinx-coroutines-android:1.11.0` | Android library, Android demo |
| `org.jetbrains.kotlinx:kotlinx-coroutines-bom:1.11.0` | Android library, CLI, Android demo |
| `org.jetbrains.kotlinx:kotlinx-coroutines-core-jvm:1.11.0` | Android library, CLI, Android demo |
| `org.jetbrains.kotlinx:kotlinx-coroutines-core:1.11.0` | Android library, CLI, Android demo |
| `org.jetbrains:annotations:23.0.0` | Android library, CLI, Android demo |

The AndroidX components come from the Android Open Source Project. Kotlin, coroutines
and JetBrains annotations come from JetBrains. The Guava family comes from Google.
Review notices and any bundled code again when upgrading or preparing a public release.

To reproduce the graphs in the standalone source checkout, use JDK 21 and run the
following from the project root.

```sh
./gradlew :sample:dependencies --configuration runtimeClasspath
./gradlew -PwithAndroid=true :qsmcore-android:dependencies --configuration releaseRuntimeClasspath
./gradlew -PwithAndroid=true :android-sample:dependencies --configuration debugRuntimeClasspath
```
