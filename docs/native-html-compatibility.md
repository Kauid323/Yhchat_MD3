# Native HTML compatibility update

## Gradle modules

- Default builds do not compile or test `:javascript` or `:rhino-android`, and the app
  dependency graph excludes both. Existing Gradle task names remain available as
  disabled tasks so CI and local commands can use the same entry points.
  HTML parsing, external CSS loading, responsive layout, images, ordinary HTTP(S)
  links and CSS motion continue through the unconditional `:htmltext` module.
  Pages requiring JavaScript-generated content or script event handlers need an opt-in build.
- Enable the interpreter explicitly with `-PenableNativeJavaScript=true`, for example
  `./gradlew :app:assembleStandardDebug -PenableNativeJavaScript=true`.
  Use the same flag for `:javascript:testDebugUnitTest` and `:rhino-android:test`.
  The app selects a script adapter source directory only for opt-in builds; default
  builds use a null session factory and never initialize or download page scripts.
- `:htmltext` owns HTML parsing, CSS, layout and Compose rendering. It uses the
  rendered-text search state from `:markdown`. An application can implement
  `HtmlImageRequestFactory` to customize Coil requests using the rendering context.
- `:javascript` uses the parser and URL resolution from `:htmltext` and owns the
  DOM bridge, script sessions, fetch and diagnostics. It depends on `:rhino-android`.
- `:app` selects the renderer, supplies the image policy and manages the test page
  lifecycle. Rendering ordinary HTML does not initialize a JavaScript session.

## Native renderer test route and JavaScript interpreter

Settings → HTML renderer test has separate HTTP(S) URL and pasted-HTML inputs and opens
an explicitly marked route in `WebViewActivity`. The selected input type is preserved;
request URL, redirect hops, HTTP status and final address appear in page diagnostics. Ordinary URLs/HTML continue to
use the platform WebView. The test page provides 100–500% two-finger pinch zoom,
clipped panning, reset and reload. Large pasted HTML travels through a temporary cache file.
Downloaded HTML is displayed before JavaScript initialization. Runtime/linkage failures
retain that static HTML. The top bar provides Log and Copy actions; diagnostics and the
static-text fallback toggle live in a dialog, leaving the content viewport to the document.
The UI subscribes before script initialization finishes: snapshots after each executed script
and DOMContentLoaded can appear while later downloads are pending. The loading indicator
shows the current download/execution stage, also included when copying logs during loading.
Successful downloads, script execution and total initialization report elapsed milliseconds.
Static-text extraction runs only when that fallback is selected. Cancellation or failed
initialization closes even a session whose Compose disposal effect has not yet committed.

External classic scripts are fetched concurrently without a script-count or external-count
quota. Ordinary scripts execute in document order; external defer scripts execute in order
at interactive readiness, before DOMContentLoaded. External async scripts execute as they
become ready after their script position is encountered, including while a preceding
ordinary/defer download is pending. Load waits for async completion. Inline async/defer
attributes do not change classic inline execution. JavaScript/DOM execution is serialized;
Rhino contexts are exited before every suspension and re-entered for execution.
A single external script may be up to 8 MiB (previously 128 KiB), with no aggregate script
size quota. Network waits do not consume interpreter time. Script execution has no fixed wall-time,
instruction or host-operation quota; cooperative cancellation remains available when the
renderer closes or its owning job is cancelled. The DOM is built by jsoup before scripts run,
so parser-blocking DOM visibility and document.write do not fully match an incremental browser parser.

The independent `com.yhchat.canary.htmltext.javascript` package runs Rhino in
interpreter mode, with a JSON-only jsoup DOM bridge. It supports classic scripts with no fixed
execution time/instruction/operation quota, basic DOM mutations, DOMContentLoaded/load, click capture/bubbling,
once/passive listeners, cancellation and default HTTP(S) link navigation.
The DOM facade also provides iterable, case-sensitive classList and bounded
MutationObserver queues (attributes, childList, characterData, subtree and old values),
active-observer delivery snapshots in construction order, and transient-registration cleanup
on re-observation. `closest()` checks the receiver and its ancestors. Empty text replacement
emits only actual removal/insertion records. Snapshot budgeting counts raw stylesheet data
without HTML-escaping multiplication and omits script bodies.
Sessions retain their Context between serialized script calls, exit it before suspension,
and process Promise/observer jobs after direct event callbacks before snapshotting.
Unhandled rejections are isolated per Context and reported without remote error bodies.
Interpreter failures now capture the original executing function/script's UTF-16 source
range and a bounded head/tail excerpt. Native Error origins survive catch/rethrow, stack
replacement and conversion to Promise rejection reasons. Reading this extra metadata does
not call page getters or replace the standard stack output; ranges identify functions,
not exact failing columns. Excerpts are local source diagnostics, not redacted text.
Device source diagnostics identified document-v2 module 302428 (`callServer`) as the
origin of `undefined.__esModule`. Its exact 595-byte factory reproduces the failure
in cloud Rhino tests, while module 88573 and the same code under Node pass. The parser
was recognizing an async function declaration only after parsing a full expression:
the following parenthesized guard became an unintended call of that async function.
Async declarations are now recognized before expression suffixes; ordinary uses of
the `async` identifier and async arrows retain expression parsing. Regressions cover
the original factory, following expression statements, hoisting and lookahead boundaries.
Cloud Rhino tests and the Debug build passed for this correction; the next device
log progressed to module 16929 and reported a missing TextEncoder.

The runtime now installs TextEncoder before page scripts. Its encoding is always
UTF-8, with Encoding Standard/Blink surrogate replacement and encodeInto behavior:
read counts UTF-16 units and a scalar is consumed only when all its bytes fit.
Intrinsic typed-array getters validate Uint8Array destinations without trusting
page-defined tags or lengths. Original module 16929 initialization and focused
UTF-8/Web IDL tests are included and passed in the `840a19a` cloud Debug build.
Complete document-v2 device hydration remains unverified; Web Crypto and TextDecoder
remain unimplemented.

Fetch supports HTTP(S) GET/HEAD URL strings with asynchronous headers and body completion,
`ok/status/url/headers`, and single-consumption `text()`/`json()`. HTTP error responses resolve;
network/CORS/body failures reject. Its independent transport forwards no app credentials,
checks CORS and every redirect, and limits requests to eight concurrent / 64 per session,
2 MiB per body / 8 MiB total, five redirects and 20 seconds per request. Custom headers,
uploads, AbortSignal, streams, cloning, credential inclusion and opaque/manual modes are
explicitly unsupported. Completion tasks wait until initialization releases its session mutex.
Closing a session cancels outstanding transport and timer jobs.

Bounded `setTimeout`/`clearTimeout`, `requestAnimationFrame`/`cancelAnimationFrame` and
monotonic `performance.now()` are available. Animation callbacks use the Compose frame clock;
callbacks scheduled inside a frame run in a later frame. Revisioned snapshots update the UI,
while native scroll/open requests use a separate bounded action queue. Scroll listeners receive
actual native viewport offsets. Measured block and inline-text bounds support
`getBoundingClientRect()`; connected DOM changes invalidate measurements and version their
layout tokens, so delayed reports from an older snapshot cannot restore stale geometry.
Snapshot event/layout maps publish only after serialization succeeds. Unchanged viewport,
scroll and animation tasks reuse the last successful serialized snapshot and its token maps;
connected DOM mutations and click-listener changes invalidate that cache. This removes the
whole-document clone/serialization from callbacks that do not change rendered content.
`scrollIntoView`
and vertical `scrollTo` use native scrolling, and
`window.open` hands HTTP(S) links to Android without pretending to create a child Window.

This remains an asynchronous Compose/jsoup layout bridge, not synchronous Blink layout.
Unmeasured geometry and `offsetTop` (offset-parent layout) fail explicitly. The homepage's
anchor handler that reads `offsetTop` after cancelling the default click remains unsupported;
this update does not claim that every homepage interaction works. Horizontal scripted
scrolling, full inline box geometry, CSS positioning and browser layout conformance remain
limited. Individual table rows/cells, empty inline nodes and br/wbr
are not yet measured by this bridge and report missing geometry instead of invented boxes.
Pinch zoom is a visual transformation of the layout viewport. Modules, XHR,
setInterval, persistent storage and full site-library compatibility are not implemented.
The fetched Nuxt post uses classic deferred bundles; successful hydration and its full
browser-API requirements have not been verified in Rhino. Tailwind pages that
rely solely on parser mutation notifications for initial compilation remain limited; the
verified homepage supplies a configuration assignment that triggers compilation.

### Responsive native layout, interaction and motion

The document-v2 regression uses actual rules extracted from its published Tailwind
stylesheet, including their layer/media wrappers and a recorded source hash. The
native CSS reader now understands rem/em breakpoints, width ranges and negated
media queries. Escaped class identifiers remain inert during selector tokenization;
compound `:is()` / `:not()` and descendant/direct-child compound `:has()` support the
page's ancestor layout variables. Unsupported complex relative selectors stay
unmatched. `display:contents` children participate in grid placement, and
`inline-flex` uses the native flex renderer.

Flex now distributes basis/grow/scaled-shrink sizes with min/max freezing, wrapping,
order, row/column gaps and alignment. Grid supports quoted named areas in
`grid-template`, spans and row-major auto placement; oversized minmax tracks can
shrink to the available viewport. Layout uses Compose measurements. Where nested
SubcomposeLayout cannot answer intrinsic queries, flex uses a content estimate;
baseline alignment, automatic margins and full intrinsic grid sizing remain limited.
Direct absolute children overlay their current container instead of taking a flow
slot. Relative offsets and overflow clipping are supported. Viewport-fixed/sticky
positioning and containing-block traversal through static ancestors remain incomplete.

Delegated click snapshots now preserve ordinary element targets, including div/span.
Native hit targets attach to measured element boxes without an extra sizing wrapper;
inline text resolves overlapping ancestor/descendant ranges to the deepest target.
The script facade supplies Event/CustomEvent/UIEvent/MouseEvent and dispatchEvent
with capture/target/bubble, once/passive, cancellation and reentry checks. Actual
native event sources remain click/load/scroll/DOMContentLoaded; this does not add
keyboard/input/pointer sources or SVG path hit testing.

CSS keyframes and transitions for opacity and 2D transforms run on the Compose frame
clock. Delay, negative delay, timing functions, iteration/direction/fill and paused
state are supported, with node-local custom properties and platform animation scale.
No active effect means no motion frame loop. Current scope is one animation layer;
animation DOM events, other animated properties and full transition reversal rules
remain unsupported. Canvas transforms affect painting but do not yet transform DOM
geometry or pointer hit testing. Passing cloud tests/builds is not proof of visual
parity or complete React hydration on the device.

Behavior references: [CSS Flexbox flexible lengths](https://drafts.csswg.org/css-flexbox-1/#resolve-flexible-lengths),
[Blink FlexLayoutAlgorithm](https://source.chromium.org/chromium/chromium/src/+/main:third_party/blink/renderer/core/layout/flex/flex_layout_algorithm.cc),
[CSS Grid areas](https://drafts.csswg.org/css-grid-2/#grid-template-areas-property),
[Blink absolute positioning](https://source.chromium.org/chromium/chromium/src/+/main:third_party/blink/renderer/core/layout/absolute_utils.cc),
[CSS Animations](https://drafts.csswg.org/css-animations-1/) and
[CSS transform interpolation](https://drafts.csswg.org/css-transforms-1/#interpolation-of-transforms).

External Node harnesses verified the complete unmodified Tailwind 3.4.16 bundle (407,279
bytes), config/dynamic-class/authored-style compilation, observer ordering and cleanup,
callback exception isolation, viewport/scroll/geometry facade behavior, Fetch body semantics,
and timer/frame scheduling. These are host-mock checks, not Rhino or device execution.
The real homepage version endpoint returned HTTP 200 and Access-Control-Allow-Origin: *.
Android build validation is performed remotely; device behavior still requires the built APK.

Android does not provide the desktop JavaBeans introspection classes referenced
by Rhino's optional `JavaToJSONConverters.BEAN`. The runtime uses the embedded
Java/Kotlin `:rhino-android` module pinned to upstream commit
`e549e6c7ada775396953c061b0732b325f2c4ace`, including its class/async interpreter changes.
Local Android patches and provenance are documented in [Rhino source notes](../rhino-android/README.md).
The local loop patch accepts ES6 `const` heads with separate immutable lexical bindings
per `for-in/of` round, RHS temporal-dead-zone checks, destructuring and classic-for
initializer validation. The new scope implementation is Kotlin; the imported runtime
and its compiler edits remain Java. Generator return expressions are evaluated before
scope unwinding and preserved across suspension in `finally`. Java/Kotlin syntax and
Node/V8 reference checks pass; Rhino execution and page hydration remain unverified.
Existing iterator-close and legacy let-loop limitations remain.
Function/new argument spread (`...`, token 197) now uses internal expanded-argument
call instructions instead of sending a spread node to the ordinary expression compiler.
The conversion preserves callee/receiver lookup and optional-call short-circuiting,
reuses array iteration for mixed/multiple spreads, handles mixed `super(...)` arguments,
and normalizes off-stack rest arguments. Optimizer calls also consume expanded arrays.
Static Java parsing and 20 Node/V8 reference assertions passed; these are not patched
Rhino execution or confirmation that the supplied Nuxt page hydrates successfully.
The `8156f4f8` revision compiled successfully in remote CI for Standard Debug and
Standard/Live/Full/Player Release. Device logs subsequently reached the main Nuxt
bundle and exposed unsupported `XID_Start` / `XID_Continue` regular-expression
properties; successful APK compilation did not establish successful hydration.
The follow-up adds exact Unicode 17.0.0 `XID_Start` / `XID_Continue` tables and their
`XIDS` / `XIDC` aliases, plus validation of property-escape termination. Both tables
match Node/V8's Unicode 17 data over every code point; this is a generated-data and
reference check, not patched Rhino execution or page hydration validation.
Each native session installs
a rejecting Java-host JSON converter alongside its Java-access restrictions;
ordinary JavaScript `JSON.parse/stringify` remains available. Release rules ignore
only the five missing JavaBeans types reported by R8; they do not add JavaBeans
support or disable shrinking. Recheck this boundary before exposing host objects.

Explicit page testing has no application-imposed HTML byte/character limit:
downloads, pasted source, parsing, script initialization, DOM text reads/writes
and rendered snapshots preserve the full document. Structural budgets remain
12,000 nodes and depth 128, with up to 64 external stylesheets of 2 MiB each
(16 MiB total). Chat message budgets remain separate.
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
