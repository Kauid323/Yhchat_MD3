package com.yhchat.canary.htmltext.javascript

internal val URL_BOOTSTRAP: String get() = """
(function(host, paramsRuntime) {
  'use strict';
  var parse=JSON.parse, stringify=JSON.stringify, states=new WeakMap(), define=Object.defineProperty;
  function usv(value) {
    if(typeof value==='symbol') throw new TypeError('Cannot convert a Symbol to a string');
    return String(value).replace(/[\uD800-\uDBFF][\uDC00-\uDFFF]|[\uD800-\uDFFF]/g,function(s){return s.length===2?s:'\uFFFD';});
  }
  function address(args) {
    var result=parse(host(stringify(args)));
    if(result.error) throw new TypeError('Invalid URL');
    return result;
  }
  function state(target) { var s=states.get(target); if(!s) throw new TypeError('Illegal invocation'); return s; }
  function URL(input,base) {
    if(!(this instanceof URL)) throw new TypeError('URL requires new');
    if(!arguments.length) throw new TypeError('URL requires an argument');
    var s={parts:address([usv(input),base===undefined?null:usv(base)]),params:null};
    s.params=new URLSearchParams(s.parts.search);
    states.set(this,s);
    paramsRuntime.bind(s.params,function(query){s.parts=address([s.parts.href,null,'search',query]);});
  }
  ['href','protocol','username','password','host','hostname','port','pathname','search','hash'].forEach(function(name){
    define(URL.prototype,name,{enumerable:true,configurable:true,get:function(){return state(this).parts[name];},set:function(value){
      var s=state(this), text=usv(value), result;
      try { result=address([s.parts.href,null,name,text]); } catch(error) { if(name==='href')throw error;return; }
      s.parts=result;
      if(name==='href'||name==='search') paramsRuntime.replace(s.params,result.search);
    }});
  });
  define(URL.prototype,'origin',{enumerable:true,configurable:true,get:function(){return state(this).parts.origin;}});
  define(URL.prototype,'searchParams',{enumerable:true,configurable:true,get:function(){return state(this).params;}});
  define(URL.prototype,'toString',{enumerable:true,configurable:true,writable:true,value:function(){return state(this).parts.href;}});
  define(URL.prototype,'toJSON',{enumerable:true,configurable:true,writable:true,value:URL.prototype.toString});
  define(URL.prototype,Symbol.toStringTag,{configurable:true,value:'URL'});
  URL.canParse=function(input,base){if(!arguments.length)throw new TypeError('URL requires an argument');var text=usv(input),root=base===undefined?undefined:usv(base);try{new URL(text,root);return true;}catch(e){return false;}};
  URL.parse=function(input,base){if(!arguments.length)throw new TypeError('URL requires an argument');var text=usv(input),root=base===undefined?undefined:usv(base);try{return new URL(text,root);}catch(e){return null;}};
  define(globalThis,'URL',{value:URL,writable:true,configurable:true});
  // Location is a read-only page address; navigation continues through the native UI.
  if(typeof location!=='undefined' && location.href) {
    var parts=address([location.href,null]);
    parts.toString=function(){return this.href;};
    define(globalThis,'location',{value:Object.freeze(parts),configurable:true});
  }
})(__nativeUrl,
""" + URL_SEARCH_PARAMS_BOOTSTRAP + ");"
