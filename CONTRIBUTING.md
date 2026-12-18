# Contributing

Unless explicitly stated otherwise, contributions intentionally submitted for inclusion in QsmCore are licensed under [Apache-2.0](LICENSE). Preserve the [original MIT notice](NOTICE) for code adapted from QsMusic and identify any other third-party sources and terms.

## Development

Use JDK 21 and the checked-in Gradle wrapper. See [the release guide](docs/release.md)
for commands. In a change description, include the affected API, a minimal example,
test results and any migration notes. Keep optional Android APIs in the Android module.
Use plain Kotlin and deterministic tests for state transitions, timestamps and matching.

## Test boundaries

- Use generated media and synthetic identifiers. No private libraries, account exports or user recordings.
- Treat provider errors and cancellation separately. Keep service credentials outside this project.
- Verify queue commands with late events, duplicate tracks and paused restoration.
- When changing distribution, validate the POM consumer, both source archives and the APK on a test device.
- For a new dependency, document the owner, version, purpose, declared license and redistribution impact.

Do not upload build directories, debug keys, local configuration, account data, unredacted
logs or customer-derived test fixtures. Send review reports through the maintainer's approved channel.
