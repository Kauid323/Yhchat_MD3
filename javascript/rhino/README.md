# Embedded Rhino source

The `:javascript` module vendors the Java runtime from
https://github.com/mozilla/rhino/tree/e549e6c7ada775396953c061b0732b325f2c4ace
(the class-support branch, including its async/await and async-generator prerequisites).
It is an unmerged upstream snapshot, not the released Rhino 1.9.2 artifact.

## Import

- Source: upstream `rhino/src/main/java` and `rhino/src/main/resources`.
- Excluded: desktop JPMS `module-info.java` and package HTML documentation.
- Runtime resources and `META-INF/services/org.mozilla.javascript.RegExpLoader` retained.
- Upstream MPL 2.0 license is retained in `LICENSE.txt` and source headers.
- `upstream-files.sha256.json` records the imported bytes **before** local patches.
- `:javascript:rhinoJar` builds JVM 17 bytecode and services with the full JDK;
  the app handles Android desugaring. No JNI, C/C++,
  QuickJS, Babel, or external transpiler is used.

## Local patches

1. `SlotMapOwner`: replace Android-33-only VarHandle compare-and-exchange with
   AtomicReferenceFieldUpdater plus a volatile slotMap field. The CAS loop returns
   the witnessed map, preserving the upstream replacement contract. The updater
   is initialized in the declaring class for private-field access on older ART.
2. `UnhandledRejectionTracker`: make the rejection map instance-owned rather than
   static, avoiding cross-context retention and concurrent access between pages.
3. `Context.processMicrotasks`: invoke the embedding's instruction observer for
   every microtask when observation is enabled, so native Promise jobs also obey
   the host's deadline/cancellation budget.
4. `Parser`: parse ES6 generator `yield`/`yield*` operands as AssignmentExpression,
   retaining surrounding comma-expression and argument-list boundaries. Relax the
   old parenthesization guards only in the current ES6 generator body; its yield
   statements use the normal expression-statement path. Bare yield accepts comma
   and ternary-colon delimiters, delegation requires an operand, and a line break
   between yield and `*` cannot start delegation. ES6 yield outside a generator
   body (including parameter defaults) is rejected; nested functions do not
   inherit generator permission. Pre-ES6 return/yield parsing remains unchanged.
   This is a local grammar correction to the pinned upstream snapshot, reviewed
   statically only; it is not evidence that a complete bundle executes successfully.

5. `Parser`: clear and restore the single-statement context flags around braced
   catch bodies, as for ordinary blocks. This permits lexical declarations inside
   `if (...) try { ... } catch (...) { let ... }` without weakening restrictions
   on declarations in unbraced statement bodies.
6. `CodeGenerator`: record the first LINE instruction's operand offset in
   `firstLinePC`, not its source line number. Fresh generator frames can expose
   this value to stack capture before executing a LINE instruction. `Interpreter`
   validates diagnostic line offsets before reading the two-byte operand; invalid
   offsets retain the frame's source/function with an unknown line instead of
   throwing during stack formatting. These changes were reviewed statically;
   Java/Gradle and runtime regression tests were not run locally.

7. `Parser`: recognize single-binding async arrows (`async i => ...`) at the
   assignment-expression boundary and enter the existing async function scope
   before parsing the body. Preserve the `async` identifier and its source position
   across scanner lookahead, including ordinary calls, properties, labels and
   synchronous `async => async`. The arrow's source range includes its async prefix.
   Enforce both no-LineTerminator boundaries, including multiline comments and
   recorded comments; a newline after `async` can still separate ordinary statements
   by ASI. Parenthesized async arrows cannot cross a newline after `async`, and
   constructor calls, optional calls, parenthesized callees and escaped spellings
   of the contextual async keyword are not reinterpreted as async arrow heads.
   A simple async-arrow parameter named `await` is rejected. Contextual `let` and
   `yield` bindings retain strict-mode/enclosing-generator restrictions.
   Reference: Chromium's [V8 parser-base.h](https://raw.githubusercontent.com/v8/v8/main/src/parsing/parser-base.h),
   `ParsePrimaryExpression` and `ParseLeftHandSideContinuation` (source inspected
   2026-12-08). This is a static source review, not a Rhino execution result or a
   claim of full ECMAScript/async-parameter conformance. No Java/Gradle execution
   or local regression-test files were added for this patch.

8. `Parser` / `IRFactory`: accept ES6 `const` loop heads; require initializers
   in classic `for` and reject initializers/multiple declarations in `for-in/of`.
   `for-of` parses its RHS as AssignmentExpression, including parenthesized comma
   expressions but rejecting a bare comma list. `ConstLoopScope.java` supplies TDZ
   reads and writes, one-time initialization and immutable bindings in both strict
   and non-strict code. Classic `for` shares one head environment; `for-in/of` and
   `for-await-of` create a fresh environment each round, after evaluating the RHS
   under separate uninitialized head bindings. Compiler temporaries retain their
   existing scope. Both interpreter and optimizer emit the new scope operation;
   the embedding continues to select the interpreter. Const `for-in` patterns
   destructure the property key; other declarations retain Rhino's legacy pair
   extension. References: V8 [parser-base.h](https://raw.githubusercontent.com/v8/v8/main/src/parsing/parser-base.h)
   (`ParseForEachStatementWithDeclarations`) and
   [parser.cc](https://raw.githubusercontent.com/v8/v8/main/src/parsing/parser.cc)
   (`DesugarBindingInForEachStatement`, `CreateForEachStatementTDZ`), inspected
   2026-12-10.
9. `NodeTransformer`: evaluate a generator's pending return expression before
   unwinding lexical environments or running outer `finally` blocks. Keep the
   value in a dedicated local, including the interpreter's numeric payload, so
   `yield`/`await` inside `finally` cannot overwrite it. The optimizer stores and
   restores the same local through its existing generator-local machinery.

10. `IRFactory` / `CodeGenerator` / `Interpreter`: compile spread arguments in ordinary
    calls and `new` expressions as an internal expanded array plus dedicated call
    instructions. Keep the existing callee/receiver lookup and optional-call jumps;
    do not look up page-visible `Reflect.apply` or `Reflect.construct`. Expanded
    arguments use the existing off-stack argument path, including bound functions,
    apply/call and interpreted frames. Normalize rest-parameter input before slicing
    so expanded arguments are not read from the caller's fixed-size stack. Mixed and
    multiple spread arguments in `super(...)` use the same array-spread machinery.
    The optimizer converts the array to arguments and skips fixed-arity direct-call
    detection. Spread `eval` uses the ordinary indirect-call path, matching Node 24.
    Reference: V8 [bytecode-generator.cc](https://raw.githubusercontent.com/v8/v8/main/src/interpreter/bytecode-generator.cc),
    `VisitCall`, `VisitCallSuper` and `VisitCallNew`, inspected 2026-12-11. V8 also
    separates receiver lookup from argument expansion and uses internal spread call
    operations / intrinsics. Java syntax parsing and 20 Node/V8 reference assertions
    passed; they do not execute the patched Rhino or verify page hydration.

11. `UnicodeProperties` / `UnicodeXidProperties`: support `XID_Start` / `XIDS` and
    `XID_Continue` / `XIDC` as binary regular-expression properties. Exact, inclusive
    code-point ranges come from Unicode 17.0.0
    [DerivedCoreProperties.txt](https://www.unicode.org/Public/17.0.0/ucd/DerivedCoreProperties.txt),
    with aliases from [PropertyAliases.txt](https://www.unicode.org/Public/17.0.0/ucd/PropertyAliases.txt).
    The generated source records the data SHA-256 and Unicode license. A binary
    search handles BMP and supplementary code points independently of Android/JDK
    `Character` tables; neither Java identifier predicates nor a normalization
    heuristic approximates XID membership. These properties do not add ECMAScript's
    extra identifier characters (`$`, `_` as a start, etc.). Names/aliases match
    exactly; binary `name=value` syntax remains rejected. `NativeRegExp` requires
    a nonempty body and closing brace before looking up an escape and keeps
    `p`/`P` as identity escapes outside Unicode mode.
    Reference: V8 [regexp-parser.cc](https://raw.githubusercontent.com/v8/v8/main/src/regexp/regexp-parser.cc),
    `IsSupportedBinaryProperty`, `ParsePropertyClassName` and `AddPropertyClassRange`,
    inspected 2026-12-11. This does not update the other existing Java-backed
    Unicode properties, add all ECMAScript properties, or implement `/v` mode.

12. `Parser`: recognize statement-start async function declarations before parsing
    call/member/binary expression suffixes. Previously `async function f(){}(guard)`
    was parsed as an async function expression called with `guard`, so its truthy
    Promise result bypassed a following short-circuit guard. Device diagnostics
    identified Next.js document-v2 factory 302428 (`callServer`); the exact fixture
    reproduces the error in cloud Rhino before this correction. The fixture is
    UTF-16 range [740,1335) of `25bn534bgy_ow.js`, SHA-256
    `5aad429f95449d92cd317c74ee6d287783a09bcd9e4d994cdeeb874f9d24da62`.
    A one-shot parsed name preserves ordinary `async` expressions when lookahead
    does not find a same-line function keyword. Original-factory and grammar-boundary
    regressions execute in GitHub Actions; no local compiler is used. Full page
    hydration still requires device validation.

Static Java/Kotlin syntax checks and external Node/V8 reference cases cover the
loop grammar, closure capture, TDZ, immutable writes, destructuring and generator
return/finally ordering. These do not execute Rhino. Existing gaps include iterator
closing for abrupt `for-of` completion, legacy `let` loop semantics and other
browser/runtime requirements; this patch does not claim full language conformance.

## Android embedding

The app explicitly selects interpreter mode and the ES6 language setting. Its
embedding uses this snapshot's TopLevel/VarScope APIs and TypeInfo wrapping hook.
Java host access remains denied. A session re-enters the same Context only while
holding its mutex and exits before suspension. Event callbacks drain microtasks
before the host snapshots the DOM. Budget exhaustion discards the script runtime.
The optional desktop optimizer remains in the source but is not selected by the
Android embedding; existing R8 Dynalink/JavaBeans rules still apply.

Run `./gradlew :javascript:testDebugUnitTest -PenableNativeJavaScript=true` to
include the Rhino regression tests. JVM tests alone do not verify the full
Tailwind bundle or Android release build.
