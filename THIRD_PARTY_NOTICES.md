# Third-party notices

Suyori for Android is licensed under [GPL-3.0-or-later](LICENSE). Its dependencies retain their own licenses.

## Runtime components

- Kotlin, kotlinx.serialization and kotlinx.coroutines are distributed under Apache-2.0.
- AndroidX Core, Activity, Lifecycle, Browser, Jetpack Compose, Compose for TV and Jetpack Media3 are distributed under Apache-2.0.
- [OkHttp](https://github.com/square/okhttp) and [Okio](https://github.com/square/okio) use Apache-2.0.
- [Suyori client-core](https://github.com/suyori-project/client-core) and its Android adapter offer MIT or Apache-2.0. See the [adapter notices](https://github.com/suyori-project/client-core/blob/6530aec9cfef1d864d3f96996b9af1271b4067de/THIRD_PARTY_NOTICES.md) and [locked dependency versions](https://github.com/suyori-project/client-core/blob/6530aec9cfef1d864d3f96996b9af1271b4067de/bindings/android/Cargo.lock).
- The adapter uses [Mozilla UniFFI 0.33.0](https://github.com/mozilla/uniffi-rs/tree/98a29231317036ab3c228a8e4c05b88e40d6e439), available under [MPL-2.0](https://www.mozilla.org/MPL/2.0/). That link provides the unmodified source.
- [JNA 5.16.0](https://github.com/java-native-access/jna/tree/5.16.0) provides the native dispatch library under the Apache-2.0 license option. Preserve the [upstream notices](https://github.com/java-native-access/jna/blob/5.16.0/AL2.0) and notices for its native dependencies in binary distributions.

## Test tools and media libraries

Tests use JUnit Jupiter (EPL-2.0), JUnit 4 (EPL-1.0), AndroidX Test and MockWebServer (Apache-2.0). FFmpeg generates synthetic media on the test host. The application packages Media3 and uses platform decoders. It ships no libmpv or FFmpeg binaries.

Before distributing a build with libmpv or FFmpeg, audit the license configuration of all native libraries and linked codecs. Include corresponding license texts, copyright notices and the required source offers.
