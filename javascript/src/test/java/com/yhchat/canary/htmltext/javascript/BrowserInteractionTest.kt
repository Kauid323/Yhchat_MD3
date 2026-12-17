package com.yhchat.canary.htmltext.javascript

import org.jsoup.Jsoup
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.mozilla.javascript.BaseFunction
import org.mozilla.javascript.Context
import org.mozilla.javascript.Function
import org.mozilla.javascript.Scriptable
import org.mozilla.javascript.ScriptableObject
import org.mozilla.javascript.VarScope

class BrowserInteractionTest {
    private fun browser(test: (Context, VarScope, NativeDomBridge, Scriptable) -> Unit) {
        Context.enter().use { cx ->
            cx.languageVersion = Context.VERSION_ES6
            cx.setInterpretedMode(true)
            cx.setClassShutter { false }
            val scope = cx.initSafeStandardObjects()
            val document = Jsoup.parse(
                "<html><head></head><body><div id='root'><a id='link' href='/next'><span id='leaf'>go</span></a><div id='control' role='button'><svg id='icon'><path id='path'></path></svg></div></div></body></html>",
                "https://www.yhchat.com/document-v2/"
            )
            val dom = NativeDomBridge(document, {}, {})
            val host = object : BaseFunction(scope) {
                override fun call(cx: Context, scope: VarScope, thisObj: Any?, args: Array<out Any>): Any =
                    dom.command(args[0].toString(), args[1].toString())
            }.apply { parentScope = scope; prototype = ScriptableObject.getFunctionPrototype(scope) }
            scope.defineProperty("__nativeDom", host, ScriptableObject.DONTENUM)
            val runtime = cx.evaluateString(scope, NATIVE_DOM_BOOTSTRAP, "native-dom", 1, null) as Scriptable
            scope.delete("__nativeDom")
            test(cx, scope, dom, runtime)
        }
    }

    private fun expect(expected: String, source: String) = browser { cx, scope, _, _ ->
        assertEquals(expected, Context.toString(cx.evaluateString(scope, source, "interaction-test", 1, null)))
    }

    @Test fun delegatedClicksKeepDeepSpanAndSvgTargetsAndDefaultNavigation() = browser { cx, scope, dom, runtime ->
        cx.evaluateString(scope, """
            var seen=[];document.getElementById('root').addEventListener('click',function(e){
              seen.push([e.target.id,e.currentTarget.id,e.eventPhase,e instanceof MouseEvent,e instanceof UIEvent,e instanceof Event,e.button,e.detail,e.view===window].join(':'));
            });
            """.trimIndent(), "delegated-listener", 1, null)
        val snapshot = Jsoup.parse(dom.snapshot())
        for (id in listOf("link", "leaf", "control", "icon", "path")) {
            assertTrue("Missing delegated target $id", snapshot.getElementById(id)!!.attr("data-native-event-href").startsWith("native-html-js:"))
        }
        assertEquals("/next", snapshot.getElementById("link")!!.attr("href"))
        val click = runtime.get("click", runtime) as Function
        val target = dom.eventNodeId(snapshot.getElementById("leaf")!!.attr("data-native-event-href").removePrefix("native-html-js:"))
        assertNotNull(target)
        assertEquals(false, click.call(cx, scope, runtime, arrayOf(target)))
        assertEquals("https://www.yhchat.com/next", dom.defaultNavigation(target!!))
        val path = dom.eventNodeId(snapshot.getElementById("path")!!.attr("data-native-event-href").removePrefix("native-html-js:"))!!
        assertEquals(false, click.call(cx, scope, runtime, arrayOf(path)))
        assertEquals("leaf:root:3:true:true:true:0:1:true|path:root:3:true:true:true:0:1:true",
            Context.toString(cx.evaluateString(scope, "seen.join('|')", "delegated-results", 1, null)))
    }

    @Test fun customDispatchRunsCaptureTargetBubbleAndClearsTransientState() = expect(
        "window:1,root:1,leaf:2:42,root:3|true|leaf|true|0|0|false",
        """var root=document.getElementById('root'),leaf=document.getElementById('leaf'),seen=[];
            window.addEventListener('example',function(e){seen.push('window:'+e.eventPhase);},true);
            root.addEventListener('example',function(e){seen.push('root:'+e.eventPhase);},true);
            leaf.addEventListener('example',function(e){seen.push('leaf:'+e.eventPhase+':'+e.detail);});
            root.addEventListener('example',function(e){seen.push('root:'+e.eventPhase);});
            var event=new CustomEvent('example',{bubbles:true,detail:42}),result=leaf.dispatchEvent(event);
            [seen.join(','),result,event.target.id,event.currentTarget===null,event.eventPhase,event.composedPath().length,event.isTrusted].join('|')"""
    )

    @Test fun nonBubblingEventsStillCaptureAndDetachedNodesStayDetached() = expect(
        "window,root,leaf|detached|true",
        """var seen=[],leaf=document.getElementById('leaf'),root=document.getElementById('root');
            window.addEventListener('test',function(){seen.push('window');},true);
            root.addEventListener('test',function(){seen.push('root');},true);
            leaf.addEventListener('test',function(){seen.push('leaf');});
            root.addEventListener('test',function(){seen.push('bubble');});
            leaf.dispatchEvent(new Event('test'));
            var connected=seen.join(',');seen=[];
            var detached=document.createElement('div');detached.addEventListener('test',function(e){seen.push('detached');});
            var event=new Event('test',{bubbles:true});detached.dispatchEvent(event);
            [connected,seen.join(','),event.target===detached].join('|')"""
    )

    @Test fun cancellationOncePassiveAndImmediatePropagationMatchEventDispatch() = expect(
        "once,passive,active,passive,active|false|true|false|true|true|false",
        """var leaf=document.getElementById('leaf'),seen=[];
            leaf.addEventListener('click',function(){seen.push('once');},{once:true});
            leaf.addEventListener('click',function(e){seen.push('passive');e.preventDefault();},{passive:true});
            leaf.addEventListener('click',function(e){seen.push('active');e.preventDefault();e.stopImmediatePropagation();});
            leaf.addEventListener('click',function(){seen.push('never');});
            var first=new MouseEvent('click',{bubbles:true,cancelable:true}),one=leaf.dispatchEvent(first);
            var second=new MouseEvent('click',{bubbles:true}),two=leaf.dispatchEvent(second);
            [seen.join(','),one,first.defaultPrevented,first.cancelBubble,two,first.returnValue===false,second.defaultPrevented].join('|')"""
    )

    @Test fun dispatchRejectsInvalidEventsAndReentryAndSupportsRedispatch() = expect(
        "true|true|InvalidStateError|true|2|0",
        """var leaf=document.getElementById('leaf'),invalid=false,empty=false,reentry='',count=0;
            try{leaf.dispatchEvent({type:'test'});}catch(e){invalid=e instanceof TypeError;}
            leaf.addEventListener('',function(){empty=true;});leaf.dispatchEvent(new Event(''));
            var event=new Event('test');leaf.addEventListener('test',function(e){
              count++;try{leaf.dispatchEvent(e);}catch(error){reentry=error.name;}
            });
            leaf.dispatchEvent(event);var again=leaf.dispatchEvent(event);
            [invalid,empty,reentry,again,count,event.composedPath().length].join('|')"""
    )

    @Test fun mouseEventInitAndReadOnlyFieldsPreserveEventIdentity() = expect(
        "click|true|true|true|2|3|7|-4|true|false|true|leaf|[object MouseEvent]|2",
        """var leaf=document.getElementById('leaf'),event=new MouseEvent('click',{
              bubbles:true,cancelable:true,composed:true,button:2,buttons:3,clientX:7,clientY:-4,
              ctrlKey:true,relatedTarget:leaf,detail:2
            });
            event.type='different';
            [event.type,event.bubbles,event.cancelable,event.composed,event.button,event.buttons,event.x,event.y,
             event.getModifierState('Control'),event.getModifierState('Alt'),event.relatedTarget===leaf,
             leaf.id,Object.prototype.toString.call(event),event.detail].join('|')"""
    )

    @Test fun removingDelegatedListenerRemovesDescendantEventTokens() = browser { cx, scope, dom, _ ->
        cx.evaluateString(scope, "var root=document.getElementById('root');var handler=function(){};root.addEventListener('click',handler);", "register", 1, null)
        assertTrue(Jsoup.parse(dom.snapshot()).getElementById("leaf")!!.hasAttr("data-native-event-href"))
        cx.evaluateString(scope, "root.removeEventListener('click',handler);", "unregister", 1, null)
        assertFalse(Jsoup.parse(dom.snapshot()).getElementById("leaf")!!.hasAttr("data-native-event-href"))
    }
}
