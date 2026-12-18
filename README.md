# Suyori Android & Android TV Client

> **Status:** Pre-alpha scaffold — paused pending Milestone 1. CI currently tests only the pure-Kotlin `:core-client` JVM library (not `:app` APK builds), `:core-client` uses `java.net.http.HttpClient` (unsupported on Android ART), `LibmpvPlayerEngine` is a stub, and Watch Together / progress reporting are not wired. See [issue #1](https://github.com/suyori-project/client-android/issues/1) and the [Suyori Roadmap](https://github.com/orgs/suyori-project/projects/1).

Native Kotlin and Jetpack Compose client for [Suyori](https://github.com/suyori-project) targeting Android phones, tablets, and Android TV (`LEANBACK_LAUNCHER`), licensed under `GPL-3.0-or-later`.

`client-android` connects exclusively to the Suyori Public API (`suyori.api.v1.*`) over ConnectRPC JSON to sign in with OIDC PKCE or Device Code, browse server-evaluated shelves across anime, shows, and movies, track six native watch statuses with offline coalescing, play media with Jetpack Media3 (ExoPlayer) or an optional `libmpv` backend, and synchronize Watch Together rooms.

## Modules

- **`:core-client`** — Pure Kotlin/JVM client core testable with zero Android SDK required: typed ConnectRPC client for all 7 `suyori.api.v1.*` services, RFC 7636 PKCE S256, coalescing `OfflineProgressQueue` with UUIDv7 idempotency keys, `WatchTogetherClockSync`, and Media3 / `libmpv` / Android TV capability presets.
- **`:app`** — Android & Android TV Jetpack Compose application (Material 3 + Compose for TV, Custom Tabs OIDC PKCE + TV Device Code sign-in, D-pad focusable shelves with degraded-shelf banners, 6-status library sheet, Media3 + optional `libmpv` player abstraction, skip-intro/outro prompts, `FallbackTrace` inspection dialog, Watch Together bar, and UniFFI `client-core` bridge wiring).

## Testing & Building

Run the pure-Kotlin client core tests without an Android SDK:

```bash
./gradlew :core-client:test
# or with system Gradle + JDK 21:
gradle :core-client:test
```

When an Android SDK is configured (`ANDROID_HOME` or `local.properties`), `:app` is included automatically:

```bash
./gradlew :app:assembleDebug
```

## Documentation & Licensing

- User and developer guides: [`suyori-project/docs`](https://github.com/suyori-project/docs)
- Wire contracts (`suyori.api.v1.*`): [`suyori-project/contracts`](https://github.com/suyori-project/contracts)
- Third-party and `libmpv` binary audit requirements: [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md)
