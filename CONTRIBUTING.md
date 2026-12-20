# Android development

Use JDK 21 and the included Gradle wrapper. The JVM-only API and queue tests can run without an Android SDK.

```sh
./gradlew :core-client:test
```

## Building the app

Use Linux or macOS with the Android 35 SDK, build tools 35.0.0, NDK 27.2.12479018, Python 3, Rust and a C linker. Set `ANDROID_HOME` and `ANDROID_NDK_HOME` to the SDK and NDK directories. CI uses Rust 1.98.1.

```sh
rustup target add aarch64-linux-android x86_64-linux-android armv7-linux-androideabi
scripts/build-client-core
./gradlew :bridge:test :app:lintDebug :app:assembleDebug
```

The build script checks out [client-core](https://github.com/suyori-project/client-core) at [the pinned revision](gradle/client-core.rev). It generates the Kotlin bindings from a host library and compiles a separate library for each Android ABI. Run the script again after cleaning or changing the pin. The APK is in `app/build/outputs/apk/debug/`.

The app uses OkHttp for the [public API](https://github.com/suyori-project/contracts) and authenticated room subscriptions. Session credentials remain in memory. UniFFI supplies PKCE, the Media3 capability declaration and the offline playback queue. Android Keystore protects queue snapshots scoped to the server, user and profile.

## Release verification

On Linux, install the Android SDK command-line tools, `unzip`, `openssl` and GNU coreutils. From a clean commit after the native build, use an empty directory for the output.

```sh
output=$(mktemp -d)
scripts/package-apks 0.1.0 "$output"
scripts/check-rebuild 0.1.0 "$output"
scripts/test-signing 0.1.0 "$output"
```

`package-apks` runs `:app:assembleRelease` and checks both optimized APKs. It verifies the manifest, real Media3 classes, native ABIs and alignment, the pinned client-core libraries, license files and SHA-256 checksums. The arm64-v8a APK contains only 64-bit ARM libraries. The universal APK adds armeabi-v7a and x86_64.

`check-rebuild` builds an independent `git archive HEAD` with the same toolchain and compares SHA-256 checksums. `test-signing` uses a disposable keystore and verifies both signature schemes, the signing certificate and every packaged file against the unsigned inputs. Never distribute these test APKs.

### Tagged builds

The [APK workflow](.github/workflows/apk.yml) publishes only for numeric `vMAJOR.MINOR.PATCH` tags pointing to a verified commit on `main`. Each component supports up to three digits. Android’s version code is `major × 1000000 + minor × 1000 + patch`. The signing step reads the following repository secrets.

| Secret | Contents |
| --- | --- |
| `ANDROID_KEYSTORE_BASE64` | Base64-encoded release keystore |
| `ANDROID_KEYSTORE_PASSWORD` | Keystore password |
| `ANDROID_KEY_ALIAS` | Signing key alias |
| `ANDROID_KEY_PASSWORD` | Signing key password |

The workflow stages signing inputs in a temporary private directory, verifies APK v2 and v3 signatures against the keystore certificate and compares all payload files with the reproducible unsigned build. It publishes both signed APKs and `SHA256SUMS` together. Pull requests and pushes to `main` receive unsigned verification artifacts only.

## Testing playback

On a disposable Linux runner with KVM, install the default x86_64 emulator images for API 26 and 35 and FFmpeg with libx264. After the native build, run the following commands.

```sh
scripts/make-test-media
scripts/test-emulator 26
scripts/test-emulator 35
```

The test generates a moving video with audio, drives the installed app through device sign-in and verifies distinct decoded frames, drawn WebVTT and ASS cues, seeking, offline recovery, room control and teardown. Separate tests cover all six library statuses and Android TV D-pad selection. The runner requires an empty adb device list. The debug network policy allows loopback HTTP for local test fixtures.

## Optional integration with Core

Use a disposable [deploy E2E stack](https://github.com/suyori-project/deploy/tree/main/e2e) and an isolated emulator. The test signs in as the fixture user, links the fixture tracker, pulls its library and writes playback progress. Use a fresh fixture database. Expose Core over TLS with a certificate valid for 127.0.0.1. Forward the Core, fixture and media ports into the emulator with `adb reverse`. The storage plugin must return media URLs that both Core and the emulator can reach.

Copy only the fixture CA **public certificate** to `app/build/generated/live/fixture-ca.crt`. Set `CORE_PORT` and `FIXTURE_PORT` to the forwarded ports. Run the optional test after the native build.

```sh
./gradlew :app:connectedDebugAndroidTest \
  -Psuyori.liveCore=true \
  -Pandroid.testInstrumentationRunnerArguments.corePort="$CORE_PORT" \
  -Pandroid.testInstrumentationRunnerArguments.fixturePort="$FIXTURE_PORT" \
  -Pandroid.testInstrumentationRunnerArguments.class=io.suyori.android.LiveCoreTest
```

## Host capability check

The deploy gate can exercise the same Kotlin and native capability builder without an Android SDK. Supply the video and audio codec lists, maximum height, bit depth and channels. This example describes a test device with HEVC Main 10 support. The installed app obtains its inputs from Android's codec registry.

```sh
scripts/export-capabilities /tmp/android-capabilities.json hevc,h264 aac 2160 10 2
```
