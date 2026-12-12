# Wallpaper color extraction

Chat wallpaper colors use Google's Material Color Utilities Java implementation, pinned to [9889de141b3b5194b8574f9e378e55f4428bdb5e](https://github.com/material-foundation/material-color-utilities/tree/9889de141b3b5194b8574f9e378e55f4428bdb5e/java).

The 27 required Java source files live under `app/src/main/java/com/yhchat/canary/thirdparty/materialcolor/`. Each retains Google's Apache-2.0 copyright header. The directory includes `LICENSE.txt` and `UPSTREAM-SHA256.txt` (hashes of original, unmodified upstream files).

Local source adaptations only:

- Prefix packages and internal imports with `com.yhchat.canary.thirdparty.materialcolor`.
- Remove Error Prone's compile-time-only `@Var` annotations and their import.
- Add a local-adaptation comment to each Java file. Algorithms are unchanged.

AndroidX nullability annotations use the app's existing AndroidX dependencies; no Material Views dependency or restricted AndroidX internal API is used.

## Pipeline

1. Coil decodes a bounded software sample, fitting the full image within 112 × 112. This bounds extraction work similarly to [AOSP WallpaperColors](https://android.googlesource.com/platform/frameworks/base/+/refs/heads/main/core/java/android/app/WallpaperColors.java), whose maximum extraction area is 112 × 112. The app uses a longest-side bound, rather than AOSP's area scaling.
2. Ignore pixels below 50% alpha and normalize retained pixels to opaque ARGB. This is app-specific transparent-padding handling.
3. `QuantizerCelebi` uses Wu initialization followed by weighted square-means clustering, up to 128 colors.
4. `Score.score(populations, 1, fallback, true)` ranks by hue population and HCT chroma. The fallback is the most populous quantized image color instead of Google's default blue, so grayscale images remain neutral.
5. `SchemeContent(Hct.fromInt(seed), dark, 0.0)` builds source-faithful HCT palettes and Material color roles. This is Google's content scheme, not an exact reproduction of Android's default Tonal Spot style. It retains source chroma and derives the primary container from the source, making the wallpaper relationship visible in chat bubbles.
6. Map all 48 Compose color roles, including foregrounds, surface tint, fixed roles and surface containers. Apply only within the existing chat MaterialTheme.

The Compose extraction state is recreated when the URL, enable switch or context changes. Removing wallpaper or disabling the switch immediately drops the old seed. Image/quantization failures fall back to the surrounding app theme; coroutine cancellation propagates normally.

Validation: checked import closure and all 48 getter mappings; compared relocated Java sources to the pinned originals after the documented transformations. Java/Gradle and device visual validation were not run locally.
