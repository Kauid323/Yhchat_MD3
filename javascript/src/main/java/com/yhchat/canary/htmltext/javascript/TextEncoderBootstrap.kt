package com.yhchat.canary.htmltext.javascript

/** Encoding Standard UTF-8 encoder, installed before page scripts without Java host access. */
internal val TEXT_ENCODER_BOOTSTRAP = """
(function(global) {
  'use strict';
  var define=Object.defineProperty, string=String, U8=Uint8Array;
  var call=Function.prototype.call.bind(Function.prototype.call);
  var charCode=String.prototype.charCodeAt;
  var typedPrototype=Object.getPrototypeOf(U8.prototype);
  var typedTag=Object.getOwnPropertyDescriptor(typedPrototype,Symbol.toStringTag).get;
  var typedLength=Object.getOwnPropertyDescriptor(typedPrototype,'length').get;
  var instances=new WeakSet(), add=WeakSet.prototype.add, has=WeakSet.prototype.has;
  function check(receiver) {
    if (!call(has,instances,receiver)) throw new TypeError('Illegal invocation');
  }
  function inputString(value) {
    // Web IDL ToString rejects Symbols, unlike the explicit String(Symbol) conversion.
    if (typeof value==='symbol') throw new TypeError('Cannot convert a Symbol to a string');
    return string(value);
  }
  function utf8(source,destination,capacity) {
    var read=0,written=0;
    while (read<source.length) {
      var point=call(charCode,source,read), units=1;
      if (point>=0xd800 && point<=0xdbff) {
        var low=read+1<source.length ? call(charCode,source,read+1) : 0;
        if (low>=0xdc00 && low<=0xdfff) {
          point=0x10000+((point-0xd800)<<10)+(low-0xdc00); units=2;
        } else point=0xfffd;
      } else if (point>=0xdc00 && point<=0xdfff) point=0xfffd;
      var bytes=point<=0x7f ? 1 : point<=0x7ff ? 2 : point<=0xffff ? 3 : 4;
      // Encoding Standard / Blink: do not consume or partly write a scalar that cannot fit.
      if (written+bytes>capacity) break;
      if (destination!==null) {
        if (bytes===1) destination[written]=point;
        else {
          if (bytes===2) destination[written]=0xc0|(point>>6);
          else {
            if (bytes===3) destination[written]=0xe0|(point>>12);
            else {
              destination[written]=0xf0|(point>>18);
              destination[written+1]=0x80|((point>>12)&63);
            }
            destination[written+bytes-2]=0x80|((point>>6)&63);
          }
          destination[written+bytes-1]=0x80|(point&63);
        }
      }
      read+=units; written+=bytes;
    }
    return {read:read,written:written};
  }
  function TextEncoder() {
    if (!new.target) throw new TypeError("TextEncoder requires 'new'");
    call(add,instances,this);
  }
  var encodingGetter=Object.getOwnPropertyDescriptor({
    get encoding() { check(this); return 'utf-8'; }
  },'encoding').get;
  define(TextEncoder.prototype,'encoding',{enumerable:true,configurable:true,get:encodingGetter});
  // Method definitions are not constructors, matching Web IDL operations.
  var methods={
    encode(source='') {
      check(this);
      source=source===undefined ? '' : inputString(source);
      var length=utf8(source,null,Infinity).written, result=new U8(length);
      utf8(source,result,length);
      return result;
    },
    encodeInto(source,destination) {
      check(this);
      if (arguments.length<2) throw new TypeError('TextEncoder.encodeInto requires 2 arguments');
      source=inputString(source);
      // Call the intrinsic getter, not a spoofable tag, constructor, prototype or length property.
      if (call(typedTag,destination)!=='Uint8Array') throw new TypeError('Expected Uint8Array');
      return utf8(source,destination,call(typedLength,destination));
    }
  };
  ['encode','encodeInto'].forEach(function(name) {
    define(TextEncoder.prototype,name,{value:methods[name],writable:true,enumerable:true,configurable:true});
  });
  define(TextEncoder.prototype,Symbol.toStringTag,{value:'TextEncoder',configurable:true});
  define(TextEncoder,'prototype',{writable:false});
  define(global,'TextEncoder',{value:TextEncoder,writable:true,configurable:true});
})(globalThis);
""".trimIndent()
