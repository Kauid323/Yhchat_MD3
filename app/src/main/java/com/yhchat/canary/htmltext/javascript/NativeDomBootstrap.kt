package com.yhchat.canary.htmltext.javascript

/** A deliberately small browser facade. The only host function accepts/returns JSON strings. */
internal val NATIVE_DOM_BOOTSTRAP = """
(function (host) {
  'use strict';
  var cache = Object.create(null), listeners = Object.create(null), handlers = Object.create(null);
  var styleNames = 'display visibility color background backgroundColor backgroundImage width height minWidth maxWidth minHeight maxHeight margin marginTop marginRight marginBottom marginLeft padding paddingTop paddingRight paddingBottom paddingLeft border borderColor borderWidth borderRadius fontSize fontWeight fontFamily lineHeight textAlign textDecoration opacity position top right bottom left overflow transform flex flexDirection alignItems justifyContent gap gridTemplateColumns'.split(' ');
  function call(op, args) { return JSON.parse(host(op, JSON.stringify(args))); }
  function own(obj, key) { return Object.prototype.hasOwnProperty.call(obj, key); }
  function define(obj, key, get, set) { Object.defineProperty(obj, key, {get:get, set:set, enumerable:true}); }
  function cssName(name) { return name.replace(/[A-Z]/g, function(c) { return '-' + c.toLowerCase(); }); }
  function list(ids) {
    var result = ids.map(wrap);
    Object.defineProperty(result, 'item', {value:function(i) { return result[i] || null; }});
    return result;
  }
  function keyOf(node) {
    if (!node || !own(node, '__nodeId')) throw new TypeError('Expected DOM node');
    return node.__nodeId;
  }
  function updateClick(id) {
    var items = listeners[id] && listeners[id].click;
    var property = handlers[id] && handlers[id].click;
    call('listen', [id, 'click', !!property || !!(items && items.length)]);
  }
  function captureOption(options) { return typeof options === 'boolean' ? options : !!(options && options.capture); }
  function add(id, type, fn, options) {
    if (typeof fn !== 'function' && !(fn && typeof fn.handleEvent === 'function')) return;
    type = String(type);
    if (type !== 'click' && type !== 'DOMContentLoaded' && type !== 'load') return;
    if (!listeners[id]) listeners[id] = Object.create(null);
    var items = listeners[id][type] || (listeners[id][type] = []), capture = captureOption(options);
    if (!items.some(function(item) { return item.fn === fn && item.capture === capture; }) && items.length < 32) {
      items.push({fn:fn,capture:capture,once:!!(options && options.once),passive:!!(options && options.passive)});
    }
    if (type === 'click') updateClick(id);
  }
  function remove(id, type, fn, options) {
    var items = listeners[id] && listeners[id][String(type)], capture=captureOption(options);
    if (!items) return;
    for (var i=items.length-1;i>=0;i--) if(items[i].fn===fn && items[i].capture===capture) items.splice(i,1);
    if (String(type) === 'click') updateClick(id);
  }
  function propertyHandler(target, id, type) {
    define(target, 'on' + type, function() { return handlers[id] && handlers[id][type] || null; }, function(fn) {
      if (!handlers[id]) handlers[id] = Object.create(null);
      handlers[id][type] = typeof fn === 'function' ? fn : null;
      if (type === 'click') updateClick(id);
    });
  }
  function eventMethods(target, id) {
    target.addEventListener = function(type, fn, options) { add(id, type, fn, options); };
    target.removeEventListener = function(type, fn, options) { remove(id, type, fn, options); };
    propertyHandler(target, id, 'click'); propertyHandler(target, id, 'load');
  }
  function makeStyle(id) {
    var style = Object.create(null);
    define(style, 'cssText', function() { return call('style', [id, 'all']); }, function(text) { call('style', [id, 'replace', String(text)]); });
    style.getPropertyValue = function(name) { return call('style', [id, 'get', String(name)]); };
    style.setProperty = function(name, value, priority) { call('style', [id, 'set', String(name), String(value) + (priority === 'important' ? ' !important' : '')]); };
    style.removeProperty = function(name) { return call('style', [id, 'remove', String(name), '']); };
    styleNames.forEach(function(name) {
      define(style, name, function() { return style.getPropertyValue(cssName(name)); }, function(value) { style.setProperty(cssName(name), value); });
    });
    return style;
  }
  function makeClasses(id) {
    return {
      add:function() { for (var i=0; i<arguments.length; i++) call('class', [id,'add',String(arguments[i])]); },
      remove:function() { for (var i=0; i<arguments.length; i++) call('class', [id,'remove',String(arguments[i])]); },
      contains:function(name) { return call('class', [id,'contains',String(name)]); },
      toggle:function(name, force) { return call('class', [id,'toggle',String(name),arguments.length > 1 ? String(!!force) : '']); },
      toString:function() { return call('get', [id,'className']); }
    };
  }
  function wrap(id) {
    if (id === null || id === undefined) return null;
    id = String(id);
    if (cache[id]) return cache[id];
    var node = Object.create(nodePrototype);
    Object.defineProperty(node, '__nodeId', {value:id});
    cache[id] = node;
    ['nodeType','nodeName','tagName','outerHTML','readyState','URL','baseURI'].forEach(function(name) {
      define(node, name, function() { return call('get', [id,name]); });
    });
    ['id','className','textContent','innerText','innerHTML','title','value','checked','disabled','hidden','href','src','name','type','alt','role'].forEach(function(name) {
      define(node, name, function() { return call('get', [id,name]); }, function(value) { call('set', [id,name,String(value)]); });
    });
    ['parentNode','parentElement','firstChild','lastChild','nextSibling','previousSibling','body','head','documentElement','currentScript'].forEach(function(name) {
      define(node, name, function() { return wrap(call('get', [id,name])); });
    });
    ['children','childNodes'].forEach(function(name) { define(node,name,function() { return list(call('get',[id,name])); }); });
    define(node,'firstElementChild',function() { return node.children[0] || null; });
    define(node,'lastElementChild',function() { var all=node.children; return all[all.length-1] || null; });
    Object.defineProperty(node, 'style', {value:makeStyle(id)});
    Object.defineProperty(node, 'classList', {value:makeClasses(id)});
    eventMethods(node, id);
    return node;
  }
  var nodePrototype = Object.create(null);
  nodePrototype.getAttribute = function(name) { return call('attribute', [keyOf(this),String(name),'get']); };
  nodePrototype.setAttribute = function(name,value) { call('attribute', [keyOf(this),String(name),'set',String(value)]); };
  nodePrototype.removeAttribute = function(name) { call('attribute', [keyOf(this),String(name),'remove']); };
  nodePrototype.hasAttribute = function(name) { return call('attribute', [keyOf(this),String(name),'has']); };
  nodePrototype.querySelectorAll = function(selector) { return list(call('query', [keyOf(this),String(selector)])); };
  nodePrototype.querySelector = function(selector) { return this.querySelectorAll(selector)[0] || null; };
  nodePrototype.getElementsByTagName = function(tag) { return this.querySelectorAll(String(tag)); };
  nodePrototype.getElementsByClassName = function(name) { return this.querySelectorAll('.' + String(name).trim().split(/\s+/).join('.')); };
  nodePrototype.appendChild = function(child) { call('insert',[keyOf(this),keyOf(child),'']); return child; };
  nodePrototype.insertBefore = function(child,reference) { call('insert',[keyOf(this),keyOf(child),reference ? keyOf(reference) : '']); return child; };
  nodePrototype.removeChild = function(child) {
    if (child.parentNode !== this) throw new Error('Not a child');
    call('remove',[keyOf(child)]); return child;
  };
  nodePrototype.replaceChild = function(child,old) { this.insertBefore(child,old); return this.removeChild(old); };
  nodePrototype.remove = function() { call('remove',[keyOf(this)]); };
  nodePrototype.cloneNode = function(deep) { return wrap(call('clone',[keyOf(this),String(!!deep)])); };
  nodePrototype.append = function() {
    for (var i=0;i<arguments.length;i++) this.appendChild(typeof arguments[i] === 'string' ? document.createTextNode(arguments[i]) : arguments[i]);
  };
  nodePrototype.prepend = function() {
    for (var i=arguments.length-1;i>=0;i--) this.insertBefore(typeof arguments[i] === 'string' ? document.createTextNode(arguments[i]) : arguments[i], this.firstChild);
  };
  nodePrototype.click = function() { click(keyOf(this)); };
  var document = wrap('0');
  document.getElementById = function(id) { return wrap(call('byId',[String(id)])); };
  document.createElement = function(tag) { return wrap(call('create',[String(tag)])); };
  document.createTextNode = function(text) { return wrap(call('text',[String(text)])); };
  document.write = function(text) { call('write',[String(text)]); };
  document.writeln = function(text) { document.write(String(text) + '\n'); };
  function makeEvent(type,target) {
    return {
      type:type,target:target,currentTarget:null,eventPhase:0,bubbles:type === 'click',cancelable:type === 'click',defaultPrevented:false,
      preventDefault:function() { if(this.cancelable && !this.__passive) this.defaultPrevented=true; },
      stopPropagation:function() { this.__stopped=true; },
      stopImmediatePropagation:function() { this.__stopped=true; this.__immediate=true; }
    };
  }
  function protectedCallback(callback,target,event) {
    try { return callback.call(target,event); }
    catch (error) { call('warn',[]); }
  }
  function fire(id,type,event,capture,phase) {
    var target = id === 'window' ? window : wrap(id);
    event.currentTarget=target; event.eventPhase=phase;
    var queue=listeners[id] && listeners[id][type];
    if (queue) queue.slice().forEach(function(item) {
      if(event.__immediate || item.capture !== capture || queue.indexOf(item)<0) return;
      if(item.once) remove(id,type,item.fn,{capture:item.capture});
      event.__passive=item.passive;
      if(typeof item.fn === 'function') protectedCallback(item.fn,target,event);
      else protectedCallback(item.fn.handleEvent,item.fn,event);
      event.__passive=false;
    });
    if(!capture && !event.__immediate) {
      var fn=handlers[id] && handlers[id][type];
      if(!fn && target && target.getAttribute) {
        var code=target.getAttribute('on'+type);
        if(code) {
          try { fn=new Function('event',code); } catch(error) { call('warn',[]); }
        }
      }
      if(fn && protectedCallback(fn,target,event) === false) event.preventDefault();
    }
  }
  function click(id) {
    var target=wrap(id), current=target, event=makeEvent('click',target), path=[],depth=0;
    if(target.disabled) return true;
    while(current && depth++ < 128) { path.push(keyOf(current)); current=current.parentNode; }
    path.push('window');
    for(var i=path.length-1;i>0;i--) {
      fire(path[i],'click',event,true,1);
      if(event.__stopped) { event.currentTarget=null; event.eventPhase=0; return event.defaultPrevented; }
    }
    fire(id,'click',event,true,2);
    if(!event.__immediate) fire(id,'click',event,false,2);
    if(!event.__stopped) for(var j=1;j<path.length;j++) {
      fire(path[j],'click',event,false,3);
      if(event.__stopped) break;
    }
    event.currentTarget=null; event.eventPhase=0;
    return event.defaultPrevented;
  }
  var window = this;
  // In strict IIFEs `this` is undefined, so obtain only the JavaScript global, never a host object.
  window = Function('return this')();
  Object.defineProperty(window,'window',{value:window});
  Object.defineProperty(window,'self',{value:window});
  Object.defineProperty(window,'document',{value:document});
  eventMethods(window,'window');
  var console={log:function(){},info:function(){},debug:function(){},warn:function(){call('warn',[]);},error:function(){call('warn',[]);}};
  Object.defineProperty(window,'console',{value:console});
  Object.defineProperty(window,'location',{value:Object.freeze({href:document.URL})});
  Object.defineProperty(window,'navigator',{value:Object.freeze({userAgent:'Yhchat Native HTML (Rhino interpreter)',language:'zh-CN'})});
  Object.defineProperty(window,'alert',{value:function(){call('warn',[]);}});
  return {
    click:click,
    ready:function(type) {
      var event=makeEvent(type,document);
      if (type === 'DOMContentLoaded') {
        fire('window',type,event,true,1);
        if(!event.__stopped) { fire('0',type,event,true,2); if(!event.__immediate) fire('0',type,event,false,2); }
        if(!event.__stopped) fire('window',type,event,false,3);
      } else {
        fire('window',type,event,true,2);
        if(!event.__immediate) fire('window',type,event,false,2);
        // A body's onload property aliases window.onload in browsers; support authored body onload.
        if(document.body && document.body.getAttribute('onload')) {
          var bodyEvent=makeEvent(type,document.body);
          fire(keyOf(document.body),type,bodyEvent,false,2);
        }
      }
      event.currentTarget=null; event.eventPhase=0;
    }
  };
})(__nativeDom)
""".trimIndent()
