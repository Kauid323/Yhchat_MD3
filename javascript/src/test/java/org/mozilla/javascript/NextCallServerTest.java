package org.mozilla.javascript;

import static org.junit.Assert.assertEquals;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import org.junit.Test;

/** Exact module identified by the device's original-source diagnostic. */
public class NextCallServerTest {
    private String factory() throws IOException {
        try (var stream = getClass().getResourceAsStream("/next-call-server.js")) {
            if (stream == null) throw new IOException("Missing callServer fixture");
            return new String(stream.readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    @Test
    public void namedAsyncExportDoesNotReadMissingDefaultAfterNestedImports() throws IOException {
        try (Context cx = Context.enter()) {
            cx.setLanguageVersion(Context.VERSION_ES6);
            cx.setInterpretedMode(true);
            var scope = cx.initSafeStandardObjects();
            cx.evaluateString(scope, "var factory=" + factory() + ";", "next-call-server.js", 1, null);
            assertEquals("true|true", Context.toString(cx.evaluateString(scope, """
                    [false,true].map(function(nullPrototype){
                      var exports=nullPrototype?Object.create(null):{},module={exports:exports},imports=[];
                      function dependency(id){
                        imports.push(id);
                        // Use interpreted calls, not a host-only stub: actual imports enter JS frames.
                        function nested(){return {};}
                        return nested();
                      }
                      factory({r:dependency},module,exports);
                      return module.exports===exports && exports.__esModule===true &&
                        typeof exports.callServer==='function' && !('default' in exports) &&
                        imports.join(',')==='76422,397691,823602';
                    }).join('|')
                    """, "call-server-import-test", 1, null)));
        }
    }

    @Test
    public void asyncExportIsNotCalledDuringFactoryInitialization() throws IOException {
        try (Context cx = Context.enter()) {
            cx.setLanguageVersion(Context.VERSION_ES6);
            cx.setInterpretedMode(true);
            var scope = cx.initSafeStandardObjects();
            cx.evaluateString(scope, "var factory=" + factory() + ";", "next-call-server.js", 1, null);
            assertEquals("0|function|false", Context.toString(cx.evaluateString(scope, """
                    var calls=0,exports={},module={exports:exports};
                    var transition={startTransition:function(){calls++;}};
                    factory({r:function(id){return id===76422?transition:{};}},module,exports);
                    [calls,typeof exports.callServer,'default' in exports].join('|')
                    """, "call-server-not-invoked", 1, null)));
        }
    }

    @Test
    public void guardSkipsUndefinedWithCapturedParametersAndAsyncDeclaration() {
        try (Context cx = Context.enter()) {
            cx.setLanguageVersion(Context.VERSION_ES6);
            cx.setInterpretedMode(true);
            var scope = cx.initSafeStandardObjects();
            assertEquals("false|false|undefined", Context.toString(cx.evaluateString(scope, """
                    var result=(function(r){
                      let n={},a={},l={};
                      async function u(e,t){return new Promise((r,u)=>{n.run(()=>l.run(a,e,t,r,u));});}
                      return [('function'==typeof r.default||'object'==typeof r.default&&null!==r.default),
                        ('function'==typeof r.default||'object'==typeof r.default&&null!==r.default)&&
                          void 0===r.default.__esModule,typeof r.default].join('|');
                    })({});result;
                    """, "call-server-guard", 1, null)));
        }
    }
}
