# Third-Party Notices

`suyori-project/client-android` is licensed under `GPL-3.0-or-later` (see [LICENSE](LICENSE)).

## Optional Native `libmpv` / FFmpeg Binary Audit Notice

`client-android` ships with Jetpack Media3 (ExoPlayer, `Apache-2.0`) as its default playback engine and provides an optional `libmpv` (`LibmpvPlayerEngine`) playback backend for full native ASS/SSA styling and embedded font attachments.

Per Suyori licensing policy (ADR-0010):

- Upstream `mpv` / `libmpv` defaults to `GPL-2.0-or-later`; LGPL-only builds require explicit build-time flags disabling GPL components (`-Dgpl=false`) and linking against an LGPL-configured `FFmpeg` build.
- Linked `FFmpeg` native `.so` artifacts carry either `LGPL-2.1-or-later` or `GPL-2.0-or-later`/`GPL-3.0-or-later` obligations depending on compile-time flags (`--enable-gpl`, `--enable-version3`, and enabled decoders/filters).
- **Before distributing any APK or Android App Bundle (AAB) that packages native `libmpv` or `FFmpeg` shared libraries**, maintainers MUST:
  1. Audit the exact compile-time license configuration of every bundled native library (`libmpv.so`, `libavcodec.so`, `libavformat.so`, `libass.so`, and transitive codecs).
  2. Verify compatibility with `GPL-3.0-or-later` and ensure no non-redistributable or incompatible GPLv2-only binaries are included.
  3. Include corresponding license texts, copyright notices, and Complete Corresponding Source offers in the release artifacts.

## Key Upstream Dependencies

- Kotlin Standard Library & `kotlinx-serialization-json` (`Apache-2.0`)
- AndroidX Core, Activity Compose, Lifecycle, Browser Custom Tabs (`Apache-2.0`)
- Jetpack Compose Material 3 & Compose for TV (`androidx.tv:tv-material`) (`Apache-2.0`)
- AndroidX Media3 (`media3-exoplayer`, `media3-ui`, `media3-session`) (`Apache-2.0`)
- Optional UniFFI `suyori-client-core` native bridge (`MIT OR Apache-2.0`) and JNA (`Apache-2.0 OR LGPL-2.1-or-later`)
- JUnit Jupiter (`EPL-2.0`) — Test runner for `:core-client`
