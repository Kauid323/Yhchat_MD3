package org.mozilla.javascript;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class ScriptSourceDiagnosticTest {
    private Context context() {
        Context cx = Context.enter();
        cx.setLanguageVersion(Context.VERSION_ES6);
        cx.setInterpretedMode(true);
        return cx;
    }

    @Test
    public void identifiesActualAnonymousFactoryOnSameMinifiedLine() {
        String excerpt;
        try (Context cx = context()) {
            var scope = cx.initSafeStandardObjects();
            JavaScriptException failure = assertThrows(JavaScriptException.class,
                    () -> cx.evaluateString(scope,
                            "var first=()=>{var EARLIER_FACTORY=1;};"
                            + "var second=()=>{var ACTUAL_FACTORY=2;undefined.__esModule;};"
                            + "try{second();}catch(error){throw error;}",
                            "chunk.js", 1, null));
            excerpt = RhinoException.getErrorSourceExcerpt(failure.getValue());
            assertNotNull(excerpt);
            assertTrue(excerpt.contains("chunk.js [UTF-16 "));
            assertTrue(excerpt.contains("ACTUAL_FACTORY"));
            assertFalse(excerpt.contains("EARLIER_FACTORY"));
            assertEquals("chunk.js", failure.sourceName());
            assertEquals(1, failure.lineNumber());
        }
        // Metadata is immutable text and needs no entered Context when formatted later.
        assertTrue(excerpt.contains("undefined.__esModule"));
    }

    @Test
    public void retainsOriginAcrossRethrowStackReplacementAndPromiseRejection() {
        try (Context cx = context()) {
            cx.setTrackUnhandledPromiseRejections(true);
            var scope = cx.initSafeStandardObjects();
            cx.evaluateString(scope, """
                    var hooks=0, caught;
                    Function.prototype.toString=function(){hooks++;throw 'toString hook';};
                    Error.prepareStackTrace=function(){hooks++;throw 'stack hook';};
                    var factory=()=>{var ORIGINAL_FACTORY=1;undefined.__esModule;};
                    async function outer(){
                      try{factory();}catch(error){
                        caught=error;
                        error.stack='replacement';
                        Object.defineProperty(error,'stack',{get:function(){hooks++;throw 'getter hook';}});
                        throw error;
                      }
                    }
                    outer();
                    """, "promise-chunk.js", 1, null);
            cx.processMicrotasks();
            java.util.List<Object> reasons = new java.util.ArrayList<>();
            cx.getUnhandledPromiseTracker().process(reasons::add);
            assertEquals(1, reasons.size());
            String excerpt = RhinoException.getErrorSourceExcerpt(reasons.get(0));
            assertNotNull(excerpt);
            assertTrue(excerpt.contains("ORIGINAL_FACTORY"));
            assertFalse(excerpt.contains("async function outer"));
            assertEquals("0", Context.toString(cx.evaluateString(scope, "hooks", "result.js", 1, null)));
            assertNull(RhinoException.getErrorSourceExcerpt(new Object()));
            assertNull(RhinoException.getErrorSourceExcerpt(null));
        }
    }

    @Test
    public void preservesEngineExceptionOriginInEveryPromiseConversionPath() {
        try (Context cx = context()) {
            cx.setTrackUnhandledPromiseRejections(true);
            var scope = cx.initSafeStandardObjects();
            cx.evaluateString(scope, """
                    var factory=()=>{var ENGINE_FAULT_ORIGIN=1;undefined.__esModule;};
                    async function outer(){factory();}
                    outer();
                    async function afterAwait(){await Promise.resolve();factory();}
                    afterAwait();
                    async function afterRejectedAwait(){
                      try{await Promise.reject('resume through rejection');}catch(ignored){factory();}
                    }
                    afterRejectedAwait();
                    Promise.resolve().then(function reaction(){factory();});
                    new Promise(function executor(resolve,reject){factory();});
                    """, "native-promise-error.js", 1, null);
            cx.processMicrotasks();
            java.util.List<Object> reasons = new java.util.ArrayList<>();
            cx.getUnhandledPromiseTracker().process(reasons::add);
            assertEquals(5, reasons.size());
            for (Object reason : reasons) {
                String excerpt = RhinoException.getErrorSourceExcerpt(reason);
                assertNotNull(excerpt);
                assertTrue(excerpt.contains("ENGINE_FAULT_ORIGIN"));
                assertFalse(excerpt.contains("async function outer"));
                assertFalse(excerpt.contains("async function afterAwait"));
                assertFalse(excerpt.contains("async function afterRejectedAwait"));
                assertFalse(excerpt.contains("function reaction"));
                assertFalse(excerpt.contains("function executor"));
            }
        }
    }

    @Test
    public void boundsLargeFunctionWithoutCopyingItsMiddle() {
        try (Context cx = context()) {
            var scope = cx.initSafeStandardObjects();
            String source = "function fail(){/*BEGIN_FACTORY*/undefined.__esModule;/*"
                    + "x".repeat(2000) + "MIDDLE_MUST_BE_OMITTED" + "y".repeat(2000)
                    + "*/ /*END_FACTORY*/}fail();";
            EcmaError failure = assertThrows(EcmaError.class,
                    () -> cx.evaluateString(scope, source, "large.js", 1, null));
            String excerpt = failure.getInterpreterSourceExcerpt();
            assertNotNull(excerpt);
            assertTrue(excerpt.length() < 1500);
            assertTrue(excerpt.contains("BEGIN_FACTORY"));
            assertTrue(excerpt.contains("END_FACTORY"));
            assertFalse(excerpt.contains("MIDDLE_MUST_BE_OMITTED"));
        }
    }

    @Test
    public void toleratesUnavailableSourceAndNoContext() {
        assertNull(new EvaluatorException("outside JS").getInterpreterSourceExcerpt());
        try (Context cx = context()) {
            cx.setGeneratingSource(false);
            var scope = cx.initSafeStandardObjects();
            EcmaError failure = assertThrows(EcmaError.class,
                    () -> cx.evaluateString(scope, "undefined.__esModule", "no-source.js", 1, null));
            assertNull(failure.getInterpreterSourceExcerpt());
            assertEquals("TypeError", failure.getName());
        }
    }
}
