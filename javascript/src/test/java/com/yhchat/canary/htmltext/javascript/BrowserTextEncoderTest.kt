package com.yhchat.canary.htmltext.javascript

import org.junit.Assert.assertEquals
import org.junit.Test
import org.mozilla.javascript.Context
import org.mozilla.javascript.VarScope

class BrowserTextEncoderTest {
    private fun encoder(test: (Context, VarScope) -> Unit) {
        Context.enter().use { cx ->
            cx.languageVersion = Context.VERSION_ES6
            cx.setInterpretedMode(true)
            cx.setClassShutter { false }
            val scope = cx.initSafeStandardObjects()
            cx.evaluateString(scope, TEXT_ENCODER_BOOTSTRAP, "native-text-encoder", 1, null)
            test(cx, scope)
        }
    }

    private fun expect(expected: String, code: String) = encoder { cx, scope ->
        assertEquals(expected, Context.toString(cx.evaluateString(scope, code, "text-encoder-test", 1, null)))
    }

    @Test fun encodesUtf8ScalarsAndReplacesUnpairedSurrogates() = expect(
        "0,65,127,194,128,223,191,224,160,128,228,184,173,239,191,191,240,144,128,128,244,143,191,191,239,191,189,65,239,191,189,239,191,189",
        """Array.from(new TextEncoder().encode('\u0000A\u007f\u0080\u07ff\u0800中\uffff\ud800\udc00\udbff\udfff\ud800A\udc00\ud800')).join(',')"""
    )

    @Test fun encodeDefaultsCoercionsAndFreshStorage() = expect(
        "0|0|110,117,108,108|49,50|2|true|true|true",
        """var encoder=new TextEncoder(),calls=0;
            var object={toString:function(){calls++;return '12';}};
            var a=encoder.encode(object),b=encoder.encode(object);
            var symbol=false;try{encoder.encode(Symbol());}catch(e){symbol=e instanceof TypeError;}
            [encoder.encode().length,encoder.encode(undefined).length,Array.from(encoder.encode(null)).join(','),
             Array.from(a).join(','),calls,a instanceof Uint8Array,a.buffer!==b.buffer,symbol].join('|')"""
    )

    @Test fun encodeIntoConsumesOnlyCompleteScalarsAndCountsUtf16Units() = expect(
        "0:0:9,9,9|2:4:240,159,152,128|1:3:239,191,189|1:1:65,9,9,9|3:5:65,240,159,152,128|1:2:195,169",
        """var encoder=new TextEncoder();
            [['\ud83d\ude00',3],['\ud83d\ude00',4],['\ud800',3],['A\ud83d\ude00',4],['A\ud83d\ude00',5],['éX',2]].map(function(item){
              var dest=new Uint8Array(item[1]);dest.fill(9);
              var result=encoder.encodeInto(item[0],dest);
              return result.read+':'+result.written+':'+Array.from(dest).join(',');
            }).join('|')"""
    )

    @Test fun encodeIntoPreservesViewOffsetsAndRejectsSpoofedDestinations() = expect(
        "2|3|8,8,65,195,169,8,8,8|true|true|true|true|true|true|true|true|true|true",
        """var encoder=new TextEncoder(),buffer=new Uint8Array(8);buffer.fill(8);
            var view=buffer.subarray(2,5);Object.defineProperty(view,'length',{value:0});
            var result=encoder.encodeInto('AéZ',view);
            var invalid=[[],new Int8Array(8),new Uint8ClampedArray(8),new Uint16Array(8),
              new DataView(new ArrayBuffer(8)),new ArrayBuffer(8),Object.create(Uint8Array.prototype),
              new Proxy(new Uint8Array(8),{}),{[Symbol.toStringTag]:'Uint8Array',length:8},null];
            [result.read,result.written,Array.from(buffer).join(',')].concat(invalid.map(function(dest){
              try{encoder.encodeInto('a',dest);return false;}catch(e){return e instanceof TypeError;}
            })).join('|')"""
    )

    @Test fun webIdlBrandsArgumentsAndDescriptors() = expect(
        "true|utf-8|[object TextEncoder]|true|true|true|true|true|true|true|true|true|true|true|9",
        """var encoder=new TextEncoder(Symbol('ignored'));
            function fails(fn){try{fn();return false;}catch(e){return e instanceof TypeError;}}
            var order=[],value={toString:function(){order.push('string');return 'a';}};
            fails(function(){encoder.encodeInto(value,[]);});
            var missing=fails(function(){encoder.encodeInto(value);});
            class Derived extends TextEncoder {}
            [encoder instanceof TextEncoder,encoder.encoding,Object.prototype.toString.call(encoder),
             fails(function(){TextEncoder();}),fails(function(){TextEncoder.call(encoder);}),
             fails(function(){TextEncoder.prototype.encode.call({});}),
             fails(function(){Object.getOwnPropertyDescriptor(TextEncoder.prototype,'encoding').get.call({});}),
             fails(function(){new encoder.encode();}),fails(function(){encoder.encodeInto(Symbol(),new Uint8Array(8));}),
             missing,order.join(',')==='string',new Derived().encode('x')[0]===120,
             TextEncoder.prototype.encode.length===0,TextEncoder.prototype.encodeInto.length===2,
             encoder.encodeInto(undefined,new Uint8Array(20)).read].join('|')"""
    )

    @Test fun originalCacheBustingFactoryInitializesWithNativeTextEncoder() = encoder { cx, scope ->
        val factory = requireNotNull(javaClass.getResource("/next-cache-busting.js")).readText()
        cx.evaluateString(scope, "var factory=$factory;", "next-cache-busting.js", 1, null)
        cx.evaluateString(scope, """
            var exports={},module={exports:exports},result;
            factory({r:function(id){if(id!==931185)throw new Error('Unexpected dependency '+id);
              return {hexHash:function(value){return 'hash:'+value;}};}},module,exports);
            exports.computeCacheBustingSearchParam().then(function(value){result=value;});
            """.trimIndent(), "cache-busting-init", 1, null)
        cx.processMicrotasks()
        assertEquals("true|function|function||hash:中,0,0,0", Context.toString(cx.evaluateString(scope, """
            [module.exports===exports,typeof exports.computeCacheBustingSearchParam,
             typeof exports.computeLegacyCacheBustingSearchParam,result,
             exports.computeLegacyCacheBustingSearchParam('中')].join('|')
            """.trimIndent(), "cache-busting-result", 1, null)))
    }

    @Test fun acceptsForeignRealmUint8ArrayAndDetachedBuffers() = encoder { cx, scope ->
        val foreign = cx.initSafeStandardObjects()
        scope.put("foreignBytes", scope, cx.evaluateString(foreign, "new Uint8Array(4)", "foreign-array", 1, null))
        assertEquals("2|4|240,159,152,128|0|0", Context.toString(cx.evaluateString(scope, """
            var encoder=new TextEncoder(),result=encoder.encodeInto('\ud83d\ude00',foreignBytes);
            var buffer=new ArrayBuffer(4),detached=new Uint8Array(buffer);buffer.transfer();
            var empty=encoder.encodeInto('abc',detached);
            [result.read,result.written,Array.from(foreignBytes).join(','),empty.read,empty.written].join('|')
            """.trimIndent(), "foreign-and-detached", 1, null)))
    }
}
