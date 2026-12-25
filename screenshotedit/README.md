# ScreenshotEdit module

This is the AviumUI ScreenshotEdit project integrated as the `:screenshotedit`
Android library module in Yhchat_MD3. Upstream source is pinned to
`avium-16.2` at commit `d0f14be79dbe0c2dec949d7aba4b6463a6496be2`.

The editor source remains in this module, separate from `app/`. The module
adapts the upstream editor's Done action to return the saved image URI to the
calling chat. The upstream Apache License 2.0 is retained in `LICENSE`.
