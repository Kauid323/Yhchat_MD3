# Various flavor

The app now exposes one product flavor, `various` (dimension `variant`). It includes the
previous `standard`, `player`, `live` and `full` capabilities:

- `WITH_PLAYER` and `WITH_LIVE` are always `true`.
- `:player` (Media3/ExoPlayer) is an unconditional app dependency. The main
  `VideoMessageView` uses `Media3VideoMessageView`; the fallback
  `VideoDownloadMessageView` remains available.
- `:live` is an unconditional app dependency. The live room list, join flow,
  `LiveRoomsViewModel`, launcher, room UI and hang-up request remain available.

## Live room media

The native LiveKit Android SDK and its WebRTC dependency are not used. In an earlier
build they added roughly 23 MB to the APK archive, mostly native WebRTC libraries.
The room instead hosts the reference project's LiveKit browser client:

- `live/src/main/assets/live/livekit-client.umd.js` is the unmodified minified UMD
  build from `livekit-client` 2.23.0 (610,302 bytes, Apache-2.0). The license is
  included as `LIVEKIT-LICENSE.txt` in the same directory.
- `live/src/main/assets/live/room.html` is a small local page that connects to
  `wss://livekit.jwznb.com` with the `joinToken` from `/v1/live/add`, subscribes to
  remote audio/video, and publishes the microphone/camera only when the user enables
  them. Both start disabled, matching the reference voice-room flow.
- Android WebView supplies the browser WebRTC stack. `LiveRoomActivity` loads the
  page from an intercepted HTTPS origin, grants runtime audio/camera permissions to
  WebView media requests, handles fullscreen orientation and sends `/v1/live/hang_up`
  on leave. `LiveRoomViewModel` only owns those credentials and the hang-up request.
- No `internet`-hosted script or CDN is required. The WebView may only navigate
  within the local `appassets.androidplatform.net` room assets.

Compatibility depends on the device's Android System WebView supporting modern
WebRTC (camera/microphone capture, WebSocket signaling and WebAudio). The native
SDK path previously decoded and published through its own WebRTC binaries instead.

## CI workflows

The Android CI, Android Debug CI and manual Release workflows each build only
`assembleVariousDebug` or `assembleVariousRelease`. Artifacts, release notes and bot
uploads use the `various` name.

The old names such as `assembleStandardDebug` and `assembleStandardRelease` remain
registered as Gradle `Copy` compatibility aliases that depend on
`assembleVariousDebug` / `assembleVariousRelease` and copy the built APK into the old
output directory expected by CI. They do not define any extra product flavor. Prefer
`assembleVariousDebug` / `assembleVariousRelease` for new commands.
