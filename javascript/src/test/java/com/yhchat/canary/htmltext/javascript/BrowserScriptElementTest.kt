package com.yhchat.canary.htmltext.javascript

import org.jsoup.Jsoup
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.mozilla.javascript.BaseFunction
import org.mozilla.javascript.Context
import org.mozilla.javascript.ScriptableObject
import org.mozilla.javascript.VarScope

class BrowserScriptElementTest {
    private fun browser(test: (Context, VarScope, NativeDomBridge) -> Unit) {
        Context.enter().use { cx ->
            cx.languageVersion = Context.VERSION_ES6
            cx.setInterpretedMode(true)
            cx.setClassShutter { false }
            val scope = cx.initSafeStandardObjects()
            val document = Jsoup.parse(
                "<html><head><script src='/document-v2/_next/static/chunks/26hwu41r6xjsy.js'></script></head><body><div id='other'></div></body></html>",
                "https://www.yhchat.com/document-v2/community-api"
            )
            val dom = NativeDomBridge(document, {}, {})
            dom.currentScript = document.selectFirst("script")
            val host = object : BaseFunction(scope) {
                override fun call(cx: Context, scope: VarScope, thisObj: Any?, args: Array<out Any>): Any =
                    dom.command(args[0].toString(), args[1].toString())
            }.apply { parentScope = scope; prototype = ScriptableObject.getFunctionPrototype(scope) }
            scope.defineProperty("__nativeDom", host, ScriptableObject.DONTENUM)
            cx.evaluateString(scope, NATIVE_DOM_BOOTSTRAP, "native-dom", 1, null)
            scope.delete("__nativeDom")
            val urlHost = object : BaseFunction(scope) {
                override fun call(cx: Context, scope: VarScope, thisObj: Any?, args: Array<out Any>): Any =
                    NativeUrl.command(args[0].toString())
            }.apply { parentScope = scope; prototype = ScriptableObject.getFunctionPrototype(scope) }
            scope.defineProperty("__nativeUrl", urlHost, ScriptableObject.DONTENUM)
            cx.evaluateString(scope, URL_BOOTSTRAP, "native-url", 1, null)
            scope.delete("__nativeUrl")
            test(cx, scope, dom)
        }
    }

    private fun expect(expected: String, code: String) = browser { cx, scope, _ ->
        assertEquals(expected, Context.toString(cx.evaluateString(scope, code, "script-element-test", 1, null)))
    }

    @Test fun currentScriptHasScriptElementPrototypeAndStableIdentity() = expect(
        "true|true|true|true|true|true|true|[object HTMLScriptElement]|https://www.yhchat.com/document-v2/_next/static/chunks/26hwu41r6xjsy.js",
        """var script=document.currentScript;
            [script instanceof HTMLScriptElement,script instanceof HTMLElement,script instanceof Element,script instanceof Node,
             Object.getPrototypeOf(script)===HTMLScriptElement.prototype,script.constructor===HTMLScriptElement,
             script===document.querySelector('script'),Object.prototype.toString.call(script),script.src].join('|')"""
    )

    @Test fun scriptIdentitySurvivesEveryDomEntryPoint() = expect(
        "true|true|true|true|true|true|true",
        """var created=document.createElement('ScRiPt'),clone=document.currentScript.cloneNode(true);
            var holder=document.createElement('div');holder.innerHTML='<script src="/fragment.js"></script>';
            var fragment=holder.firstChild;document.body.appendChild(created);created.id='created';
            [created instanceof HTMLScriptElement,clone instanceof HTMLScriptElement,fragment instanceof HTMLScriptElement,
             document.getElementById('created')===created,document.body.lastChild===created,
             clone.src===document.currentScript.src,created.ownerDocument===document].join('|')"""
    )

    @Test fun unrelatedNodesCannotPassScriptElementChecks() = expect(
        "false|true|true|true|false|false|false|true|false|true|false",
        """var div=document.getElementById('other'),text=document.createTextNode('hello');
            div.tagName='SCRIPT';
            [div instanceof HTMLScriptElement,div instanceof HTMLElement,div instanceof Element,div instanceof Node,
             document instanceof HTMLScriptElement,document instanceof HTMLElement,text instanceof HTMLScriptElement,
             text instanceof Node,text instanceof Element,document instanceof Node,({tagName:'SCRIPT'}) instanceof HTMLScriptElement].join('|')"""
    )

    @Test fun constructorsAndPrototypeInheritanceMatchBrowserInterfaces() = expect(
        "true|true|true|true|true|true|true|true|true|true|true",
        """var constructors=[Node,Element,HTMLElement,HTMLScriptElement];
            var rejected=constructors.map(function(C){try{new C();return false;}catch(e){return e instanceof TypeError;}});
            rejected.concat([
              Object.getPrototypeOf(HTMLScriptElement.prototype)===HTMLElement.prototype,
              Object.getPrototypeOf(HTMLElement.prototype)===Element.prototype,
              Object.getPrototypeOf(Element.prototype)===Node.prototype,
              Object.getPrototypeOf(HTMLScriptElement)===HTMLElement,
              Object.getPrototypeOf(HTMLElement)===Element,Object.getPrototypeOf(Element)===Node,
              window.HTMLScriptElement===HTMLScriptElement]).join('|')"""
    )

    @Test fun supportsOnlyAdvertisesImplementedScriptTypes() = expect(
        "true|false|false|false|false|false|false|false|false|true|true|true",
        """var types=['classic','module','importmap','speculationrules','webbundle','CLASSIC',' classic ','text/javascript',''];
            var supported=types.map(function(type){return HTMLScriptElement.supports(type);});
            var missing=false,symbol=false;
            try{HTMLScriptElement.supports();}catch(e){missing=e instanceof TypeError;}
            try{HTMLScriptElement.supports(Symbol('classic'));}catch(e){symbol=e instanceof TypeError;}
            supported.concat([HTMLScriptElement.supports({toString:function(){return 'classic';}}),missing,symbol]).join('|')"""
    )

    @Test fun clearingCurrentScriptDoesNotLoseCachedElementIdentity() = browser { cx, scope, dom ->
        cx.evaluateString(scope, "var executing=document.currentScript;", "test", 1, null)
        dom.currentScript = null
        assertEquals("true|true|true", Context.toString(cx.evaluateString(scope,
            "[document.currentScript===null,executing===document.querySelector('script'),executing instanceof HTMLScriptElement].join('|')",
            "test", 1, null)))
    }

    @Test fun actualNextAssetPrefixFactoryAcceptsScriptAndKeepsInvariantErrors() = browser { cx, scope, dom ->
        val factory = requireNotNull(javaClass.getResource("/next-get-asset-prefix.js")).readText()
        cx.evaluateString(scope, "var assetPrefixFactory=$factory;", "next-get-asset-prefix.js", 1, null)
        cx.evaluateString(scope, """
            var prefixExports={};
            assetPrefixFactory({r:function(id){
              if(id!==13244)throw new Error('Unexpected dependency '+id);
              return {InvariantError:Error};
            }},{exports:{}},prefixExports);
            """.trimIndent(), "next-factory-registration", 1, null)
        fun evaluate(code: String) = Context.toString(cx.evaluateString(scope, code, "next-asset-prefix-test", 1, null))
        assertEquals("/document-v2", evaluate("prefixExports.getAssetPrefix()"))
        assertEquals("E784", evaluate("""
            document.currentScript.src='/outside-next.js';
            try{prefixExports.getAssetPrefix();}catch(e){e.__NEXT_ERROR_CODE;}
            """.trimIndent()))
        dom.currentScript = null
        assertEquals("E783", evaluate("try{prefixExports.getAssetPrefix();}catch(e){e.__NEXT_ERROR_CODE;}"))
    }

    @Test fun actualNamedExportFactorySkipsMissingDefaultInterop() = browser { cx, scope, _ ->
        val factory = requireNotNull(javaClass.getResource("/next-find-source-map-url.js")).readText()
        cx.evaluateString(scope, "var namedFactory=$factory;", "next-find-source-map-url.js", 1, null)
        assertEquals("true|true", Context.toString(cx.evaluateString(scope, """
            [false,true].map(function(nullPrototype){
              var exports=nullPrototype?Object.create(null):{},module={exports:exports},dependencies=[];
              namedFactory({i:function(id){dependencies.push(id);return {}; }},module,exports);
              return dependencies.join(',')==='54273' && module.exports===exports && exports.__esModule===true &&
                !Object.prototype.hasOwnProperty.call(exports,'default') && exports.findSourceMapURL===undefined;
            }).join('|')
            """.trimIndent(), "named-export-test", 1, null)))
    }

    @Test fun actualNamedExportFactoryLoadsThroughOriginalTurbopackRuntime() = browser { cx, scope, _ ->
        val factory = requireNotNull(javaClass.getResource("/next-find-source-map-url.js")).readText()
        val runtime = requireNotNull(javaClass.getResource("/turbopack-2w07lee3uhdkt.js")).readText()
        cx.evaluateString(scope, runtime, "turbopack-2w07lee3uhdkt.js", 1, null)
        cx.evaluateString(scope, """
            var namedFactory=$factory, namedResult;
            TURBOPACK.push(['named-module.js',54273,function(ctx){ctx.s({});},88573,namedFactory,
              999999,function(ctx){
                var exports=ctx.r(88573);
                namedResult=[exports.__esModule===true,
                  !Object.prototype.hasOwnProperty.call(exports,'default'),exports.findSourceMapURL===undefined].join('|');
              }]);
            TURBOPACK.push(['named-entry.js',{otherChunks:[],runtimeModuleIds:[999999]}]);
            """.trimIndent(), "named-entry.js", 1, null)
        cx.processMicrotasks()
        assertEquals("true|true|true", Context.toString(cx.evaluateString(scope, "namedResult", "result", 1, null)))
    }

    @Test fun runtimeDiagnosticIdentifiesFunctionInsideMinifiedLine() = browser { cx, scope, _ ->
        val failure = assertThrows(org.mozilla.javascript.JavaScriptException::class.java) {
            cx.evaluateString(scope,
                "var before=()=>{var OTHER_FACTORY=1;};var failing=()=>{var FAILING_FACTORY=2;undefined.__esModule;};try{failing();}catch(error){throw error;}",
                "minified.js", 1, null)
        }
        val description = describeJavaScriptFailure("failure", failure)
        assertTrue(description.contains("异常创建时的执行函数/脚本"))
        assertTrue(description.contains("原始 Error 来源函数/脚本"))
        assertTrue(description.contains("FAILING_FACTORY"))
    }
}
