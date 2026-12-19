# Various flavor

The app now exposes one product flavor, `various` (dimension `variant`). It includes the
previous `standard`, `player`, `live` and `full` capabilities:

- `WITH_PLAYER` and `WITH_LIVE` are always `true`.
- `:player` (Media3/ExoPlayer) is an unconditional app dependency. The main
  `VideoMessageView` uses `Media3VideoMessageView`; the fallback
  `VideoDownloadMessageView` remains available.
- `:live` is an unconditional app dependency. The live room list, join flow,
  `LiveRoomsViewModel`, launcher, signaling WebSocket, hang-up request and room UI
  remain available.

## LiveKit removal

The LiveKit SDK dependencies were removed from `live/build.gradle.kts`. Direct
LiveKit calls were removed from `LiveRoomViewModel` and `LiveRoomActivity`: room
creation, event collection, connect/disconnect/release, remote track subscription,
microphone/camera/playback SDK calls and the LiveKit `VideoTrackView`. The remaining
room state toggles, signal socket, hang-up HTTP request, permission gate, controls,
full-screen behavior and error state are retained. No real-time media transport is
provided by the app after this removal; Media3 video-message playback is unaffected.

## Legacy CI task aliases

Old workflow files still invoke names such as `assembleStandardDebug` and
`assembleStandardRelease`. Those names are registered as Gradle `Copy` compatibility
aliases that depend on `assembleVariousDebug` / `assembleVariousRelease` and copy the
built APK into the old output directory expected by CI. They do not define any extra
product flavor. Prefer `assembleVariousDebug` / `assembleVariousRelease` for new
commands and update workflows to those names when possible.
