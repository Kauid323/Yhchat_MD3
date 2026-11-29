# Native HTML compatibility update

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
