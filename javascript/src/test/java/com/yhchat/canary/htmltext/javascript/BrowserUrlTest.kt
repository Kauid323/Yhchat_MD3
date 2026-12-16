package com.yhchat.canary.htmltext.javascript

import org.jsoup.Jsoup
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.mozilla.javascript.BaseFunction
import org.mozilla.javascript.Context
import org.mozilla.javascript.Scriptable
import org.mozilla.javascript.ScriptableObject
import org.mozilla.javascript.VarScope

class BrowserUrlTest {
    private val page = "https://www.yhchat.com/document-v2/community-api"

    private fun browser(test: (Context, VarScope) -> Unit) {
        Context.enter().use { cx ->
            cx.languageVersion = Context.VERSION_ES6
            cx.setInterpretedMode(true)
            cx.setClassShutter { false }
            val scope = cx.initSafeStandardObjects()
            val document = Jsoup.parse("<html><head><script src='/document-v2/_next/static/chunks/turbopack-2w07lee3uhdkt.js'></script></head><body></body></html>", page)
            val dom = NativeDomBridge(document, {}, {})
            dom.currentScript = document.selectFirst("script")
            fun host(name: String, action: (Array<out Any>) -> String) {
                val fn = object : BaseFunction(scope) {
                    override fun call(cx: Context, scope: VarScope, thisObj: Any?, args: Array<out Any>): Any = action(args)
                }.apply { parentScope = scope; prototype = ScriptableObject.getFunctionPrototype(scope) }
                scope.defineProperty(name, fn, ScriptableObject.DONTENUM)
            }
            host("__nativeDom") { dom.command(it[0].toString(), it[1].toString()) }
            cx.evaluateString(scope, NATIVE_DOM_BOOTSTRAP, "native-dom", 1, null)
            scope.delete("__nativeDom")
            host("__nativeUrl") { NativeUrl.command(it[0].toString()) }
            cx.evaluateString(scope, URL_BOOTSTRAP, "native-url", 1, null)
            scope.delete("__nativeUrl")
            test(cx, scope)
        }
    }

    private fun expect(expected: String, code: String) = browser { cx, scope ->
        assertEquals(expected, Context.toString(cx.evaluateString(scope, code, "url-test", 1, null)))
    }

    @Test fun relativeAndOpaqueBases() = expect(
        "x:/icons/check.svg?q=1#ok|https://www.yhchat.com/document-v2/next?q=1#ok|data:text/plain,hello",
        """[new URL('icons/check.svg?q=1#ok','x:/').href,new URL('./next?q=1#ok',location.href).href,new URL('data:text/plain,hello').href].join('|')"""
    )

    @Test fun componentsAndDefaultPort() = expect(
        "https:|user|pass|example.com|example.com||/b|?q=1|#ok|https://example.com",
        """var u=new URL('https://user:pass@EXAMPLE.com:443/a/../b?q=1#ok');[u.protocol,u.username,u.password,u.host,u.hostname,u.port,u.pathname,u.search,u.hash,u.origin].join('|')"""
    )

    @Test fun queryParamsStayLive() = expect(
        "true|https://example.com/?q=hello+world&x=%7E|2|https://example.com/?next=2|2|false",
        """var u=new URL('https://example.com/?q=hello%20world'),p=u.searchParams;p.append('x','~');var first=u.href;var n=p.size;u.search='?next=2';[p===u.searchParams,first,n,u.href,p.get('next'),p.has('x')].join('|')"""
    )

    @Test fun paramsDuplicatesUnicodeAndMalformedEncoding() = expect(
        "1,2|a=1&a=2&space=one+two&utf=%E4%BA%91%E6%B9%96&bad=%25ZZ|a=9&space=one+two&utf=%E4%BA%91%E6%B9%96&bad=%25ZZ",
        """var p=new URLSearchParams('?a=1&a=2&space=one+two&utf=%E4%BA%91%E6%B9%96&bad=%ZZ');var before=p.toString();var values=p.getAll('a').join(',');p.set('a','9');[values,before,p.toString()].join('|')"""
    )

    @Test fun paramsIterationSortingAndValueDeletion() = expect(
        "a1,a2,z3|a=2&z=3|true|x=1&x=2",
        """var p=new URLSearchParams([['z','3'],['a','1'],['a','2']]);p.sort();var values=[];for(var pair of p)values.push(pair.join(''));p.delete('a','1');[values.join(','),p.toString(),p.has('a','2'),new URLSearchParams({x:1}).toString()+'&x=2'].join('|')"""
    )

    @Test fun urlSettersAndInvalidInput() = expect(
        "https://other.test:8443/p?q=1#h|true|false|true|true",
        """var u=new URL('https://example.com');u.host='other.test:8443';u.pathname='/p';u.search='q=1';u.hash='h';var failed=false;try{new URL('/relative')}catch(e){failed=e instanceof TypeError;}[u.href,URL.canParse('a','x:/'),URL.canParse('http://['),URL.parse('http://[')===null,failed].join('|')"""
    )

    @Test fun actualTurbopackRuntimeAndRelativeUrlHelper() = browser { cx, scope ->
        val runtime = requireNotNull(javaClass.getResource("/turbopack-2w07lee3uhdkt.js")).readText()
        cx.evaluateString(scope, runtime, "turbopack-2w07lee3uhdkt.js", 1, null)
        assertEquals("false", Context.toString(cx.evaluateString(scope, "Array.isArray(TURBOPACK)", "test", 1, null)))
        cx.evaluateString(scope, """
            var relativeResult;
            TURBOPACK.push(['test-module.js',999999,function(ctx){relativeResult=new ctx.U('icons/a.svg?q=1#h');}]);
            TURBOPACK.push(['test-entry.js',{otherChunks:[],runtimeModuleIds:[999999]}]);
            """.trimIndent(), "test-entry", 1, null)
        cx.processMicrotasks()
        assertEquals("icons/a.svg?q=1#h|icons/a.svg||", Context.toString(cx.evaluateString(scope,
            "[String(relativeResult),relativeResult.pathname,relativeResult.protocol,relativeResult.origin].join('|')", "test", 1, null)))
        assertTrue(Context.toBoolean(cx.evaluateString(scope, "relativeResult instanceof URL", "test", 1, null)))
    }
}
