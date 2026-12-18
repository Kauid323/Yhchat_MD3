# Partial Krusty compilation

`rhino-android` and `data` apply `dev.krustythecompiler` **2.4.21-build.2589**.
Rhino uses Kotlin/JVM 2.4.21; data uses AGP's built-in Kotlin support. Supported
Kotlin compilations run through Krusty. Java compilation continues through javac;
D8/R8 and Android packaging are unchanged.

The data library runs Room and Hilt processors through KSP2 before Kotlin compilation;
Krusty compiles their generated Kotlin together with the library sources. Protobuf
Java remains with javac and generated Kotlin is included in the Kotlin compilation.
Its ImageVector/material-icons API does not apply the Compose compiler plugin.

The `app`, `player` and `live` modules use Compose compiler plugins and do not opt
in. Krusty currently reports Compose as unsupported, so applying it there would
leave those entire compile tasks with kotlinc rather than split individual files.
There is only a small amount of Kotlin in Rhino, so no overall speedup is claimed.
Krusty is a build-time compiler and does not execute page JavaScript or change
Rhino's browser compatibility.

The official release's portable Maven repository is vendored under
`gradle/krusty-gradle-plugin-2.4.21-build.2589/`. Only the runtime plugin JAR,
POM/module metadata, marker POM, associated SHA-256 files and release documentation
are retained. Plugin-source and javadoc JARs are not needed for builds.

Source archive:
https://github.com/qnox/krusty/releases/download/v2.4.21-build.2589/krusty-gradle-plugin-2.4.21-build.2589.zip

Archive SHA-256: `60bb6e0ac486ed31ffe1d25385395a84734267736ff4881fe3f22cd0df3ec4e3`.
The upstream license is preserved. On first use the plugin downloads its matching
host compiler and verifies the signed checksums using the release key bundled in
the plugin. This introduces a GitHub release download dependency on a cold cache.
Unsupported compilation requests are logged and left to kotlinc by upstream's
plugin; a successful APK build alone does not prove Krusty actually compiled it.

Remote CI should show the Krusty replacements for
`:data:compileDebugKotlin` / `:data:compileReleaseKotlin`. With the optional
`-PenableNativeJavaScript=true` build it also includes `:rhino-android:compileKotlin`;
default builds keep Rhino and JavaScript module tasks disabled. Inspect their
support-check messages and the corresponding module's
`build/krusty/<compileTask>/handoff.txt` when diagnosing fallback.
To compare output with kotlinc, run `./gradlew krustyVerify`
on a build host; its report is under `build/reports/krusty-verify/`. No Java/Gradle
execution is performed on the phone for this integration.

Official usage and supported plugins:
https://github.com/qnox/krusty#gradle
