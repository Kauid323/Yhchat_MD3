# Native HTML compatibility update

## Native renderer test route and JavaScript interpreter

Settings → HTML renderer test accepts an HTTP(S) URL or pasted HTML and opens
an explicitly marked route in `WebViewActivity`. Ordinary URLs/HTML continue to
use the platform WebView. The test page provides 100–500% two-finger pinch zoom,
clipped panning, reset and reload. Large pasted HTML travels through a temporary cache file.
Downloaded HTML is displayed before JavaScript initialization. Runtime/linkage failures
retain that static HTML. The top bar provides Log and Copy actions; diagnostics and the
static-text fallback toggle live in a dialog, leaving the content viewport to the document.

External classic scripts are fetched concurrently without a script-count or external-count
quota. Ordinary scripts execute in document order; external defer scripts execute in order
at interactive readiness, before DOMContentLoaded. External async scripts execute as they
become ready after their script position is encountered, including while a preceding
ordinary/defer download is pending. Load waits for async completion. Inline async/defer
attributes do not change classic inline execution. JavaScript/DOM execution is serialized;
Rhino contexts are exited before every suspension and re-entered for execution.
A single external script may be up to 8 MiB (previously 128 KiB), with no aggregate script
size quota. Network waits do not consume interpreter budgets; each script/event has its
own execution budget. The DOM is built by jsoup before scripts run, so parser-blocking
DOM visibility and document.write do not fully match an incremental browser parser.

The independent `com.yhchat.canary.htmltext.javascript` package runs Rhino in
interpreter mode, with a JSON-only jsoup DOM bridge. It supports bounded classic
scripts, basic DOM mutations, DOMContentLoaded/load, click capture/bubbling,
once/passive listeners, cancellation and default HTTP(S) link navigation.
The DOM facade also provides iterable, case-sensitive classList and bounded
MutationObserver queues (attributes, childList, characterData, subtree and old values).
Sessions retain their Context between serialized script calls, exit it before suspension,
and process Promise/observer jobs after direct event callbacks before snapshotting.
Unhandled rejections are isolated per Context and reported without remote error bodies.
This is not V8/JIT or a complete browser DOM: modules, timers, fetch/XHR, storage,
layout-query APIs and full site-library compatibility are not implemented.

Android does not provide the desktop JavaBeans introspection classes referenced
by Rhino's optional `JavaToJSONConverters.BEAN`. The runtime uses the embedded
pure-Java `:rhino-android` module pinned to upstream commit
`e549e6c7ada775396953c061b0732b325f2c4ace`, including its class/async interpreter changes.
Local Android patches and provenance are documented in [Rhino source notes](../rhino-android/README.md).
Each native session installs
a rejecting Java-host JSON converter alongside its Java-access restrictions;
ordinary JavaScript `JSON.parse/stringify` remains available. Release rules ignore
only the five missing JavaBeans types reported by R8; they do not add JavaBeans
support or disable shrinking. Recheck this boundary before exposing host objects.

The explicit page budget is 1 MiB, 12,000 nodes, depth 128, up to 64 external
stylesheets of 2 MiB each (16 MiB total). Chat message budgets remain separate.
CSS loading starts independently of JavaScript, resolves links against the final
page URL / first active base element, and rebases CSS resources against the final
stylesheet response URL. Leading @import rules in external and inline styles load
recursively, preserving order, media and layer wrappers; cycles and nesting beyond
eight levels are reported. Import supports() conditions remain unsupported and are
reported rather than applied unconditionally. HTTP errors, timeouts and limits appear
in the top-bar log dialog. Successful responses are cached for the renderer lifetime;
DOM-only updates do not cancel unchanged stylesheet requests. Reload clears the cache.
Rhino's complete org.mozilla.javascript package is retained in release builds, including
reflective RegExp / interpreter / VMBridge entry points and members.
The renderer and script layer use HTML5 tree construction and context-aware fragment
parsing. Script snapshots retain original element tags for CSS matching.

Validation must use the GitHub-built APK installed on a phone; local Java/Gradle
execution is not used. Device validation remains pending until that APK is built
and installed. Check pasted DOM/click examples, the supplied Bilibili Wiki URL,
relative resources, zoom/reset/reload, back navigation and ordinary WebView URLs.

## Earlier compatibility notes

This renderer uses jsoup for HTML5 tree construction and Compose for display. It is not Blink and does not claim browser conformance.

Implemented in this update:
- Stylesheet @layer declarations/blocks, named and nested author layers with normal/important precedence; limited screen/all, theme and width media queries.
- Simple compound :where()/:is() selector arguments, with zero/max specificity respectively.
- horizontal-ltr logical size, margin, padding and border properties; rem lengths and max-height bounds.
- Modern rgb/hsl, oklab/oklch, color-mix in srgb/oklab and light-dark. Out-of-gamut colors are clamped to sRGB.
- Raw/percent/base64 image data URIs decoded as bytes (literal + preserved), picture source selection, image object/embed, blank no-script canvas, native srcdoc up to three levels.
- Video/audio render a poster/source action that opens an external player; not inline playback. Remote iframe does not fetch/render a web page.
- center/font/big/tt/strike/acronym and semantic inline defaults; mark background, q quotes, wbr break opportunity, bdi/bdo Unicode direction boundaries.

Still unsupported or limited:
- CSS Grid, container queries, @supports/@property/@scope, pseudo-element generated content/counters, animation/keyframes, backdrop-filter, scroll snap, vertical writing/multi-column layout, calc/clamp and full CSS nesting.
- HTML forms/submission validation, image map hotspots, native popover/dialog actions, MathML layout and ruby annotation layout.
- Legacy marquee is static text; it does not animate.
- Missing sample.mp4/mp3 URLs cannot play without actual media. Relative sources need baseUrl.
- Width media queries use the device viewport passed by the host; no complete browsing-context/container sizing engine.

Sources consulted:
https://raw.githubusercontent.com/chromium/chromium/main/third_party/blink/renderer/core/css/resolver/cascade_priority.h

Only static review performed, no build or tests. This update addresses specific parsing/rendering gaps; it does not make the full supplied browser feature test pass.
