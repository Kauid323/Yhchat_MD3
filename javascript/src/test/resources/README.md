Turbopack regression fixture downloaded from:
https://www.yhchat.com/document-v2/_next/static/chunks/turbopack-2w07lee3uhdkt.js

SHA-256: 5bf4a2001b0edd8b3f9052570e712ccc17cdef2e4e050810d771ece89ad52ffe

The fixture is the exact 10,857-byte public runtime involved in the reported URL error.
Tests execute it offline with the native DOM bridge and register an isolated module;
they do not fetch chunks or assume full Next.js browser compatibility.
Upstream Turbopack source: https://github.com/vercel/next.js/tree/canary/turbopack/crates/turbopack-ecmascript-runtime

The `next-get-asset-prefix.js` fixture is the unmodified module 108345 factory
from https://www.yhchat.com/document-v2/_next/static/chunks/26hwu41r6xjsy.js,
wrapped in parentheses to evaluate it independently. The complete chunk is
228,956 bytes, SHA-256:
44aea9211180e2ae9d5152008def95e198297fa670e616af88b797d35697201c

This is the actual `document.currentScript instanceof HTMLScriptElement` call
from the reported failure. The test supplies only its InvariantError dependency;
the DOM, URL implementation and factory execute in Rhino with no network access.
It checks the `/document-v2` asset prefix and preserves the upstream E783/E784
errors for missing currentScript and an invalid script path.

DOM interface references (Chromium/Blink):
https://chromium.googlesource.com/chromium/src/+/main/third_party/blink/renderer/core/html/html_script_element.idl
https://chromium.googlesource.com/chromium/src/+/main/third_party/blink/renderer/core/html/html_script_element.cc
https://chromium.googlesource.com/chromium/src/+/main/third_party/blink/renderer/bindings/core/v8/v8_html_constructor.cc

The native runtime exposes the script element inheritance and illegal constructor
behavior, but `HTMLScriptElement.supports` only returns true for `classic`, the
script type this runtime executes. Chromium's other supported types are not
implemented here.

The `next-find-source-map-url.js` fixture is the exact 389-byte module 88573 factory
from https://www.yhchat.com/document-v2/_next/static/chunks/25bn534bgy_ow.js.
It has no added wrapper, formatting, or trailing newline. Factory SHA-256:
5b4d8ec1310076d28e5090b50ef3dcd1b957af91e97143e5f0c668e2ecc62805

The complete chunk is 170,885 bytes, SHA-256:
52aa9bb97232c07d9edfcfe22617f58cb93475837f0facc2cbf54e803baee403

It exercises the real `typeof r.default` / `r.default.__esModule` short-circuit
guard with named exports and no default export, both directly and through the
original Turbopack runtime. Dependency 54273 is stubbed as an empty namespace.
These focused offline cases do not establish that the full page or the reported
Rhino failure has been reproduced or fixed.

The `next-cache-busting.js` fixture is the exact 878-byte module 16929 factory
from the same `25bn534bgy_ow.js` chunk, UTF-16 range [155619, 156497).
Factory SHA-256: 6f6948e7f48a9f5ffda598b66933988de804fa7fcb83bdbe74893b2633367c1c
It has no added wrapper or newline. Device diagnostics reached its top-level
`new TextEncoder` after the async declaration parser correction. Tests execute
factory initialization, its empty async result and a legacy cache-key branch,
with only dependency 931185's hexHash stubbed. SHA-256 Web Crypto and btoa are
not implemented or exercised by these branches.

TextEncoder semantics follow the Encoding Standard and Chromium/Blink:
https://encoding.spec.whatwg.org/#interface-textencoder
https://chromium.googlesource.com/chromium/src/+/main/third_party/blink/renderer/modules/encoding/text_encoder.cc
https://chromium.googlesource.com/chromium/src/+/main/third_party/blink/renderer/modules/encoding/text_encoder.idl
https://github.com/web-platform-tests/wpt/blob/master/encoding/encodeInto.any.js

Focused Rhino cases cover UTF-8 boundaries, lone-surrogate replacement,
UTF-16 read counts, complete-scalar capacity checks, view offsets, typed-array
brands (including foreign realms and detached buffers), and Web IDL coercion.
