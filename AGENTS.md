# Repository Instructions (`client-android`)

## Scope
Native Android and Android TV client (`GPL-3.0-or-later`) in Kotlin, Jetpack Compose, Material 3, Compose for TV, Media3 (ExoPlayer), and optional `libmpv`. Consumes only the Suyori Public Client API (`suyori.api.v1.*`).

## Rules
- Keep `:core-client` strictly pure Kotlin/JVM with zero Android framework imports so `gradle :core-client:test` passes without an Android SDK.
- Never call `suyori.ops.v1.OpsService` or render server/plugin administration controls inside `client-android`.
- Maintain full Android TV D-pad focus navigation, `LEANBACK_LAUNCHER` support, and Device Code sign-in alongside mobile Custom Tabs OIDC PKCE.
- Keep all six native watch statuses (`Watching`, `Rewatching`, `Paused`, `Completed`, `Plan to Watch`, `Dropped`) intact in both `:core-client` and Compose UI.
- Audit native `libmpv`/FFmpeg build license flags per ADR-0010 before shipping APK/AAB binaries bundling `libmpv`.
- Remain strictly protocol-generic and respect the public legal boundary.

## Validation
- Run `gradle :core-client:test` (JDK 21) and sign commits with SSH (`git commit -S`).
