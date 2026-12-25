# Third-party notices

Suyori for Android is licensed under [GPL-3.0-or-later](LICENSE). Its dependencies retain their own licenses.

## Runtime components

- Kotlin, kotlinx.serialization and kotlinx.coroutines are distributed under Apache-2.0.
- AndroidX Core, Activity, Lifecycle, Browser, Jetpack Compose, Compose for TV, Graphics Path 1.0.1 and Jetpack Media3 1.9.4 (`media3-exoplayer`, `media3-exoplayer-hls`, `media3-ui`, `media3-datasource-okhttp`) are distributed under Apache-2.0. Graphics Path supplies `libandroidx.graphics.path.so`.
- [OkHttp](https://github.com/square/okhttp) and [Okio](https://github.com/square/okio) use Apache-2.0.
- [Coil 3](https://github.com/coil-kt/coil) 3.1.0 (`coil-compose`, `coil-network-okhttp`) uses Apache-2.0.
- [Suyori client-core](https://github.com/suyori-project/client-core) and its Android adapter offer MIT or Apache-2.0. See the [adapter notices](https://github.com/suyori-project/client-core/blob/d70ca9d0f2e4df821042901a43cd66eefe2d5cb2/THIRD_PARTY_NOTICES.md) and [locked dependency versions](https://github.com/suyori-project/client-core/blob/d70ca9d0f2e4df821042901a43cd66eefe2d5cb2/bindings/android/Cargo.lock).
- The adapter uses [Mozilla UniFFI 0.33.0](https://github.com/mozilla/uniffi-rs/tree/98a29231317036ab3c228a8e4c05b88e40d6e439), available under [MPL-2.0](https://www.mozilla.org/MPL/2.0/). That link provides the unmodified source.
- [JNA 5.16.0](https://github.com/java-native-access/jna/tree/5.16.0) provides `libjnidispatch.so` under the [Apache-2.0 option](licenses/JNA.txt). The dispatch library uses [libffi](https://github.com/java-native-access/jna/tree/5.16.0/native/libffi), copyright Anthony Green, Red Hat, Inc. and others. Its [license](licenses/libffi.txt) accompanies this build.

## Release APK contents

The APK includes this document, the application license and the exact client-core revision under `assets/`. The `assets/licenses/` directory contains [Apache-2.0](licenses/Apache-2.0.txt), [MPL-2.0](licenses/MPL-2.0.txt), JNA and libffi notices and a generated `Rust.txt` inventory for `libsuyori_client_core.so`. The inventory includes the licenses and copyright notices for MIT, Zlib and Unicode dependencies in the Android build. When an upstream package offers Apache-2.0 as an alternative, this distribution uses that option.

The [Android source](https://github.com/suyori-project/client-android/releases) for each tagged release is available alongside its APKs. The pinned [client-core source](https://github.com/suyori-project/client-core/tree/d70ca9d0f2e4df821042901a43cd66eefe2d5cb2) includes the native adapter and generator.

## Test tools and media libraries

Tests use JUnit Jupiter (EPL-2.0), JUnit 4 (EPL-1.0), AndroidX Test and MockWebServer (Apache-2.0). FFmpeg generates synthetic media on the test host. The application packages Media3 and uses platform decoders. It ships no libmpv or FFmpeg binaries.

Before distributing a build with libmpv or FFmpeg, audit the license configuration of all native libraries and linked codecs. Include corresponding license texts, copyright notices and the required source offers.
