# Change log

## 0.2.0-beta.1

- Added optional DescribedMusicProvider and QsmCore.capabilities for discovery without network requests.
- LibraryProvider and MediaStoreProvider declare supported operations. Existing MusicProvider implementations still work.
- Added a standalone adapter fixture and [English](docs/provider.md) and [Chinese](docs/provider_CN.md) integration guides.
- Consumers should update both SDK coordinates together. Commercial service clients remain app-owned.

## 0.1.0-beta.1

- Licensed original code under Apache-2.0 and retained the QsMusic MIT notice.
- Added a standalone Kotlin/JVM build and an optional Android artifact.
- Added provider-scoped IDs, catalog lookups, timed lyrics, in-memory and MediaStore libraries.
- Added concurrent search, partial failures, source priority, recording matching and independent cancellation.
- Added queue selection, shuffle and repeat control, a single-item output port, and Android Media3 controls.
- Added deferred audio lookup for single-resource Media3 tracks, with host URI checks and per-open timeouts.
- Moved external playback synchronization, progress recovery and Android cache eviction into reusable components.
- Added original generated music, desktop and Android examples, a separate Maven consumer and device tests.
- Added a runtime version property and a command to probe an existing consumer against a candidate JVM binary.

This beta can change source and binary APIs. Pin exact versions and review updates before integrating.
