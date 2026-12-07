# Embedded Rhino source

This module vendors the pure-Java runtime from
https://github.com/mozilla/rhino/tree/e549e6c7ada775396953c061b0732b325f2c4ace
(the class-support branch, including its async/await and async-generator prerequisites).
It is an unmerged upstream snapshot, not the released Rhino 1.9.2 artifact.

## Import

- Source: upstream `rhino/src/main/java` and `rhino/src/main/resources`.
- Excluded: desktop JPMS `module-info.java` and package HTML documentation.
- Runtime resources and `META-INF/services/org.mozilla.javascript.RegExpLoader` retained.
- Upstream MPL 2.0 license is retained in `LICENSE.txt` and source headers.
- `upstream-files.sha256.json` records the imported bytes **before** local patches.
- Build is a Java-library module with Java 17 bytecode; the app handles Android
  desugaring. No JNI, C/C++, QuickJS, Babel, or external transpiler is used.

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

## Android embedding

The app explicitly selects interpreter mode and the ES6 language setting. Its
embedding uses this snapshot's TopLevel/VarScope APIs and TypeInfo wrapping hook.
Java host access remains denied. A session re-enters the same Context only while
holding its mutex and exits before suspension. Event callbacks drain microtasks
before the host snapshots the DOM. Budget exhaustion discards the script runtime.
The optional desktop optimizer remains in the source but is not selected by the
Android embedding; existing R8 Dynalink/JavaBeans rules still apply.

No local Java/Gradle execution is performed. Import and API integration do not
constitute a claim that the full Tailwind bundle or Android release build works.
