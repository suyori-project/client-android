# Suyori for Android and Android TV

Watch your [Suyori](https://github.com/suyori-project) library on phones, tablets and Android TV. This pre-alpha client requires Android 8.0 or later and a Suyori server with an HTTPS address. Follow [issue #1](https://github.com/suyori-project/client-android/issues/1) for integration status.

## Getting started

1. Enter the server URL and choose **Find providers**.
2. Sign in through a browser on your phone or tablet. On TV, use a provider that offers device codes.
3. Choose a title and episode. Use the D-pad on TV and hold Select to edit your library entry.

The app opens your default profile. You can set Watching, Rewatching, Paused, Completed, Plan to Watch or Dropped. Pending updates are encrypted on the device and retried while you're signed in. If you close the app, sign in to the same server and account to resume syncing.

## Playback

Media3 uses the decoders available on the device. Use the controls below the video to seek, select subtitles, skip a segment, jump to a chapter or inspect delivery details. On smaller screens, scroll horizontally to see more controls.

WebVTT, SubRip and basic ASS/SSA cues are supported. Embedded fonts and full ASS typesetting are unavailable. The app advertises SDR and stereo output. Leaving playback or putting the app in the background ends the session.

To watch with someone else, open the same title and episode. Choose **Watch Together**, create a room and share the room ID. Other viewers can join from the same menu. The host controls the shared timeline.

## Building and licensing

Tagged builds use the [Releases page](https://github.com/suyori-project/client-android/releases). Choose the arm64-v8a APK for a 64-bit ARM device. The universal APK also supports 32-bit ARM and x86_64. To check a download, compare its SHA-256 hash with the corresponding entry in `SHA256SUMS`. Pull request builds are unsigned and intended for verification.

See [CONTRIBUTING.md](CONTRIBUTING.md) for build requirements, APK assembly and device tests. Suyori for Android is licensed under [GPL-3.0-or-later](LICENSE). Bundled components are listed in [third-party notices](THIRD_PARTY_NOTICES.md).
