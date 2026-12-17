package com.yhchat.canary.htmltext.javascript

/** Small browser facade. DOM data crosses as JSON; compileHandler returns a Rhino function. */
internal val NATIVE_DOM_BOOTSTRAP = TEXT_ENCODER_BOOTSTRAP + "\n" + """
(function (host) {
  'use strict';
  var cache = Object.create(null), listeners = Object.create(null), handlers = Object.create(null);
  var styleNames = 'display visibility color background backgroundColor backgroundImage width height minWidth maxWidth minHeight maxHeight margin marginTop marginRight marginBottom marginLeft padding paddingTop paddingRight paddingBottom paddingLeft border borderColor borderWidth borderRadius fontSize fontWeight fontFamily lineHeight textAlign textDecoration opacity position top right bottom left overflow transform flex flexDirection alignItems justifyContent gap gridTemplateColumns'.split(' ');
  // Capture intrinsics before page scripts can replace them. Preview never serializes user objects.
  var jsonParse=JSON.parse, jsonStringify=JSON.stringify, DiagnosticError=Error;
  var ownDescriptor=Object.getOwnPropertyDescriptor, ownNames=Object.getOwnPropertyNames, prototypeOf=Object.getPrototypeOf;
  var functionSource=Function.prototype.call.bind(Function.prototype.toString);
  var invokeFunction=Function.prototype.call.bind(Function.prototype.apply);
  var primitiveString=String, stringSlice=Function.prototype.call.bind(String.prototype.slice);
  function rawCall(op, args) { return jsonParse(host(op, jsonStringify(args))); }
  function bounded(text, limit) { return text.length > limit ? stringSlice(text,0,limit) + '…' : text; }
  function preview(value) {
    var seen=[], remaining=32;
    function visit(item, depth) {
      try {
        if (--remaining < 0) return '[preview limit]';
        if (item === null) return 'null';
        var type=typeof item;
        if (type === 'string') return '"' + bounded(item,512) + '"';
        if (type !== 'object' && type !== 'function') return bounded(primitiveString(item),512);
        if (type === 'function') {
          var name=ownDescriptor(item,'name');
          return '[Function ' + (name && typeof name.value === 'string' ? bounded(name.value,80) : '<anonymous>') +
            ': ' + bounded(functionSource(item),160) + ']';
        }
        if (seen.indexOf(item)>=0) return '[Circular]';
        if (depth>=3) return '[Object]';
        seen.push(item);
        var keys=ownNames(item), parts=[];
        for (var i=0;i<keys.length && i<8 && remaining>0;i++) {
          var descriptor=ownDescriptor(item,keys[i]);
          parts.push(bounded(keys[i],80) + ': ' + (descriptor && 'value' in descriptor ? visit(descriptor.value,depth+1) : '[Accessor]'));
        }
        if (keys.length>parts.length) parts.push('…');
        seen.pop();
        return bounded('{' + parts.join(', ') + '}',1024);
      } catch (_) { return '[Uninspectable]'; }
    }
    try { return bounded(visit(value,0),1024); } catch (_) { return '[Preview unavailable]'; }
  }
  function errorField(error, name) {
    // Error.name is normally inherited. Do not invoke page-defined accessors for details.
    try {
      for (var item=error, depth=0; item && depth<8; item=prototypeOf(item),depth++) {
        var descriptor=ownDescriptor(item,name);
        if (descriptor) return 'value' in descriptor ? descriptor.value : '[Accessor]';
      }
    } catch (_) {}
    return undefined;
  }
  function stackOf(error) {
    // Rhino materializes Error.stack lazily; this one intentional read is independently guarded.
    try { var stack=error && error.stack; return typeof stack === 'string' ? bounded(stack,4096) : ''; }
    catch (_) { return ''; }
  }
  function diagnostic(kind, api, args, error) {
    // Reporting must not replace an original callback error or abort delivery to later listeners.
    try {
      var details='', stack='';
      if (arguments.length>3) {
        details='name=' + preview(errorField(error,'name')) + '; message=' + preview(errorField(error,'message')) + '; thrown=' + preview(error);
        stack=stackOf(error);
        if (!stack) stack='[Original stack unavailable; reporting stack]\n' + stackOf(new DiagnosticError());
      } else stack=stackOf(new DiagnosticError());
      rawCall('diagnostic',[kind,bounded(api,1024),preview(args),bounded(details,2048),bounded(stack,4096)]);
    } catch (_) { /* A failed diagnostic must not change the facade's callback/control flow. */ }
  }
  function eventApi(id, method) { return (id==='window' ? 'window' : id==='0' ? 'document' : 'node(' + id + ')') + '.' + method; }
  function callbackError(api, callback, args, error) {
    diagnostic('callback-error',api + ' callback=' + preview(callback),args,error);
  }
  var observers = [], activeObservers = [], nextObserverPriority = 0, deliveryPending = false;
  var enqueueMicrotask = typeof queueMicrotask === 'function' ? queueMicrotask : function(fn) { Promise.resolve().then(fn); };
  // Blink snapshots only active observers, then delivers in construction order. An observer
  // first activated by a callback belongs to the next microtask, after already queued jobs.
  function activateObserver(observer) {
    if (activeObservers.indexOf(observer)<0) activeObservers.push(observer);
    if (deliveryPending) return;
    deliveryPending=true;
    enqueueMicrotask(function() {
      deliveryPending=false;
      var batch=activeObservers; activeObservers=[];
      batch.sort(function(a,b) { return a.priority-b.priority; });
      batch.forEach(function(item) {
        var records=item.takeRecords();
        item.transient=[];
        if (!records.length) return;
        var callback;
        try { callback=item.callback; invokeFunction(callback,item,[records,item]); }
        catch(error) { callbackError('MutationObserver',callback,[records,item],error); }
      });
    });
  }
  function ancestry(id) {
    var result = [], current = id;
    while (current !== null && current !== undefined && result.length < 128) {
      result.push(String(current)); current = rawCall('get', [String(current), 'parentNode']);
    }
    return result;
  }
  function mutation(type, target, fields, ancestors) {
    observers.slice().forEach(function(observer) {
      var matched = false, oldValue = false;
      observer.registrations.forEach(function(registration) {
        var options = registration.options;
        var inSubtree=options.subtree && (ancestors.indexOf(registration.id)>=0 ||
          observer.transient.some(function(item) { return item.registration===registration && ancestors.indexOf(item.id)>=0; }));
        if (registration.id !== target && !inSubtree) return;
        if (options.subtree && type==='childList' && fields.removedNodes) fields.removedNodes.forEach(function(id) {
          if (observer.transient.length>=2048) throw new RangeError('MutationObserver detached subtree limit');
          observer.transient.push({id:String(id),registration:registration});
          activateObserver(observer);
        });
        if (!options[type]) return;
        if (type === 'attributes' && options.attributeFilter && options.attributeFilter.indexOf(fields.attributeName) < 0) return;
        matched = true;
        oldValue = oldValue || (type === 'attributes' ? options.attributeOldValue : options.characterDataOldValue);
      });
      if (!matched) return;
      if (observer.records.length >= 2048) throw new RangeError('MutationObserver record limit');
      observer.records.push({type:type,target:wrap(target),addedNodes:list(fields.addedNodes || []),removedNodes:list(fields.removedNodes || []),
        previousSibling:wrap(fields.previousSibling),nextSibling:wrap(fields.nextSibling),attributeName:fields.attributeName || null,
        attributeNamespace:null,oldValue:oldValue ? fields.oldValue : null});
      activateObserver(observer);
    });
  }
  function call(op, args) {
    if (!observers.length || ['attribute','class','style','set','insert','remove','write'].indexOf(op)<0 ||
        (op==='attribute' && args[2]!=='set' && args[2]!=='remove') ||
        (op==='class' && args[1]==='contains') || (op==='style' && (args[1]==='get' || args[1]==='all'))) return rawCall(op, args);
    var id = String(args[0]), attribute = null, character = false, children = false;
    if (op === 'insert' && String(args[1]) === String(args[2])) return rawCall(op,args);
    if (op === 'write') { id=String(rawCall('get',['0','body'])); children=true; }
    if (op === 'attribute' && (args[2] === 'set' || args[2] === 'remove')) attribute = String(args[1]).toLowerCase();
    if (op === 'class' && args[1] !== 'contains') attribute = 'class';
    if (op === 'style' && args[1] !== 'all' && args[1] !== 'get') attribute = 'style';
    if (op === 'set') {
      if (['textContent','innerText','innerHTML','nodeValue','data'].indexOf(args[1]) >= 0) {
        character = rawCall('get', [id,'nodeType']) === 3 || rawCall('get', [id,'nodeType']) === 8;
        children = !character && ['nodeValue','data'].indexOf(args[1])<0 && rawCall('get', [id,'nodeType']) !== 9;
      } else attribute = args[1] === 'className' ? 'class' : args[1];
    }
    if (attribute && rawCall('get',[id,'nodeType']) !== 1) attribute=null;
    var oldValue = attribute ? rawCall('attribute', [id,attribute,'get']) : character ? rawCall('get',[id,'textContent']) : null;
    var parents = ancestry(id), before = children ? rawCall('get',[id,'childNodes']) : [];
    var moving = op === 'insert' || op === 'remove', child = op === 'insert' ? String(args[1]) : id;
    var oldParent = moving ? rawCall('get',[child,'parentNode']) : null;
    var oldAncestors = oldParent === null ? [] : ancestry(String(oldParent));
    var previous = moving ? rawCall('get',[child,'previousSibling']) : null;
    var next = moving ? rawCall('get',[child,'nextSibling']) : null;
    var result = rawCall(op, args);
    if (attribute) mutation('attributes', id, {attributeName:attribute,oldValue:oldValue}, parents);
    if (character) mutation('characterData', id, {oldValue:oldValue}, parents);
    if (children) {
      var after=rawCall('get',[id,'childNodes']);
      var added=op==='write' ? after.filter(function(child) { return before.indexOf(child)<0; }) : after;
      var removed=op==='write' ? [] : before;
      // Replacing an already empty container with empty text produces no child-list record.
      if (added.length || removed.length) mutation('childList', id, {removedNodes:removed,addedNodes:added,
        previousSibling:op==='write' && before.length ? before[before.length-1] : null}, parents);
    }
    if (moving && oldParent !== null) mutation('childList', String(oldParent), {removedNodes:[child],previousSibling:previous,nextSibling:next}, oldAncestors);
    if (op === 'insert') mutation('childList', id, {addedNodes:[child],previousSibling:rawCall('get',[child,'previousSibling']),nextSibling:rawCall('get',[child,'nextSibling'])}, parents);
    return result;
  }
  function MutationObserver(callback) {
    if (typeof callback !== 'function') throw new TypeError('MutationObserver callback must be a function');
    if (observers.length >= 64) throw new RangeError('MutationObserver limit');
    this.callback=callback; this.registrations=[]; this.records=[]; this.transient=[];
    Object.defineProperty(this,'priority',{value:nextObserverPriority++});
  }
  MutationObserver.prototype.observe = function(target, options) {
    var id=keyOf(target), source=options || {}, normalized={childList:!!source.childList,subtree:!!source.subtree,
      attributes:source.attributes === undefined ? source.attributeOldValue !== undefined || source.attributeFilter !== undefined : !!source.attributes,
      characterData:source.characterData === undefined ? source.characterDataOldValue !== undefined : !!source.characterData,
      attributeOldValue:!!source.attributeOldValue,characterDataOldValue:!!source.characterDataOldValue};
    if ((!normalized.attributes && (normalized.attributeOldValue || source.attributeFilter !== undefined)) ||
        (!normalized.characterData && normalized.characterDataOldValue) ||
        !(normalized.childList || normalized.attributes || normalized.characterData)) throw new TypeError('Invalid MutationObserver options');
    if (source.attributeFilter !== undefined) normalized.attributeFilter=Array.from(source.attributeFilter, String);
    this.transient=this.transient.filter(function(item) { return item.registration.id !== id; });
    this.registrations=this.registrations.filter(function(item) { return item.id !== id; });
    if (this.registrations.length >= 128) throw new RangeError('MutationObserver target limit');
    this.registrations.push({id:id,options:normalized});
    if (observers.indexOf(this)<0) { if(observers.length>=64) throw new RangeError('MutationObserver limit'); observers.push(this); }
  };
  MutationObserver.prototype.takeRecords = function() { var records=this.records; this.records=[]; return records; };
  MutationObserver.prototype.disconnect = function() { this.registrations=[]; this.records=[]; this.transient=[]; var index=observers.indexOf(this); if(index>=0) observers.splice(index,1); };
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
    // EventTarget accepts arbitrary event names. Native input still emits only
    // implemented events; other names can be delivered explicitly by dispatchEvent.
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
    target.dispatchEvent = function(event) { return dispatch(id,event); };
    propertyHandler(target, id, 'click'); propertyHandler(target, id, 'load'); propertyHandler(target, id, 'scroll');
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
    function tokens() { return String(call('get',[id,'className']) || '').trim().split(/\s+/).filter(function(token,index,all) { return token && all.indexOf(token) === index; }); }
    var classes = {
      add:function() { for (var i=0; i<arguments.length; i++) call('class', [id,'add',String(arguments[i])]); },
      remove:function() { for (var i=0; i<arguments.length; i++) call('class', [id,'remove',String(arguments[i])]); },
      contains:function(name) { return call('class', [id,'contains',String(name)]); },
      toggle:function(name, force) { return call('class', [id,'toggle',String(name),arguments.length > 1 ? String(!!force) : '']); },
      item:function(index) { return tokens()[index] || null; },
      forEach:function(callback, receiver) { tokens().forEach(function(token,index) { callback.call(receiver,token,index,classes); }); },
      entries:function() { return tokens().entries(); },
      keys:function() { return tokens().keys(); },
      values:function() { return tokens().values(); },
      toString:function() { return call('get', [id,'className']); }
    };
    define(classes,'length',function() { return tokens().length; });
    define(classes,'value',classes.toString,function(value) { call('set',[id,'className',String(value)]); });
    classes[Symbol.iterator] = classes.values;
    return classes;
  }
  function makeDataset(id) {
    function attribute(key) {
      if (/-[a-z]/.test(key)) throw new SyntaxError('Invalid dataset key');
      return 'data-' + key.replace(/[A-Z]/g,function(c) { return '-' + c.toLowerCase(); });
    }
    return new Proxy(Object.create(null), {
      get:function(_,key) { if(typeof key !== 'string') return undefined; var value=call('attribute',[id,attribute(key),'get']); return value===null ? undefined : value; },
      set:function(_,key,value) { call('attribute',[id,attribute(String(key)),'set',String(value)]); return true; },
      deleteProperty:function(_,key) { call('attribute',[id,attribute(String(key)),'remove']); return true; },
      ownKeys:function() { return Object.keys(call('get',[id,'attributes'])).filter(function(key) { return key.indexOf('data-')===0; }).map(function(key) { return key.slice(5).replace(/-([a-z])/g,function(_,c) { return c.toUpperCase(); }); }); },
      has:function(_,key) { return typeof key==='string' && call('attribute',[id,attribute(key),'has']); },
      getOwnPropertyDescriptor:function(_,key) { if(typeof key==='string' && call('attribute',[id,attribute(key),'has'])) return {enumerable:true,configurable:true,writable:true,value:call('attribute',[id,attribute(key),'get'])}; }
    });
  }
  function wrap(id) {
    if (id === null || id === undefined) return null;
    id = String(id);
    if (cache[id]) return cache[id];
    // Select by native node identity, not mutable JS properties or the query/create path.
    // In particular Next.js checks currentScript instanceof HTMLScriptElement.
    var prototype=nodePrototype;
    if (rawCall('get',[id,'nodeType']) === 1) {
      prototype=rawCall('get',[id,'tagName']) === 'SCRIPT' ? HTMLScriptElement.prototype : HTMLElement.prototype;
    }
    var node = Object.create(prototype);
    Object.defineProperty(node, '__nodeId', {value:id});
    cache[id] = node;
    ['nodeType','nodeName','tagName','outerHTML','readyState','URL','baseURI','isConnected'].forEach(function(name) {
      define(node, name, function() { return call('get', [id,name]); });
    });
    ['id','className','textContent','innerText','innerHTML','nodeValue','data','title','value','checked','disabled','hidden','href','src','name','type','alt','role'].forEach(function(name) {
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
    Object.defineProperty(node, 'dataset', {value:makeDataset(id)});
    define(node,'ownerDocument',function() { return id === '0' ? null : document; });
    define(node,'offsetTop',function() {
      diagnostic('unsupported','Element.offsetTop',[id]);
      throw new TypeError('offsetTop requires native offset-parent layout measurements');
    });
    eventMethods(node, id);
    return node;
  }
  // Blink's html_script_element.idl inherits HTMLElement; its constructor is illegal.
  // Keep real prototype inheritance so ordinary elements, documents and text nodes do
  // not pass a script-element check. DOM creation remains through document methods.
  function Node() { throw new TypeError('Illegal constructor'); }
  function Element() { throw new TypeError('Illegal constructor'); }
  function HTMLElement() { throw new TypeError('Illegal constructor'); }
  function HTMLScriptElement() { throw new TypeError('Illegal constructor'); }
  function interfacePrototype(constructor, parent, name) {
    var prototype=Object.create(parent);
    Object.defineProperty(prototype,'constructor',{value:constructor,writable:true,configurable:true});
    Object.defineProperty(prototype,Symbol.toStringTag,{value:name,configurable:true});
    constructor.prototype=prototype;
    return prototype;
  }
  var nodePrototype = interfacePrototype(Node,Object.prototype,'Node');
  interfacePrototype(Element,nodePrototype,'Element');
  interfacePrototype(HTMLElement,Element.prototype,'HTMLElement');
  interfacePrototype(HTMLScriptElement,HTMLElement.prototype,'HTMLScriptElement');
  Object.setPrototypeOf(Element,Node);
  Object.setPrototypeOf(HTMLElement,Element);
  Object.setPrototypeOf(HTMLScriptElement,HTMLElement);
  // supports() is a capability query. Unlike Chromium, this runtime only executes
  // classic scripts: module/importmap/speculationrules must not be advertised.
  Object.defineProperty(HTMLScriptElement,'supports',{value:function supports(type) {
    if (!arguments.length) throw new TypeError('HTMLScriptElement.supports requires a type');
    if (typeof type === 'symbol') throw new TypeError('Cannot convert a Symbol to a string');
    return String(type) === 'classic';
  },writable:true,configurable:true});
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
  nodePrototype.replaceChild = function(child,old) {
    keyOf(child); keyOf(old);
    if (old.parentNode !== this) throw new Error('Not a child');
    if (child === old) return old;
    this.insertBefore(child,old); return this.removeChild(old);
  };
  nodePrototype.remove = function() { call('remove',[keyOf(this)]); };
  nodePrototype.cloneNode = function(deep) { return wrap(call('clone',[keyOf(this),String(!!deep)])); };
  nodePrototype.append = function() {
    for (var i=0;i<arguments.length;i++) this.appendChild(typeof arguments[i] === 'string' ? document.createTextNode(arguments[i]) : arguments[i]);
  };
  nodePrototype.prepend = function() {
    for (var i=arguments.length-1;i>=0;i--) this.insertBefore(typeof arguments[i] === 'string' ? document.createTextNode(arguments[i]) : arguments[i], this.firstChild);
  };
  nodePrototype.after = function() {
    var parent=this.parentNode, reference=this.nextSibling;
    if (!parent) return;
    for(var i=0;i<arguments.length;i++) parent.insertBefore(typeof arguments[i]==='string' ? document.createTextNode(arguments[i]) : arguments[i],reference);
  };
  nodePrototype.before = function() {
    var parent=this.parentNode;
    if (!parent) return;
    for(var i=0;i<arguments.length;i++) parent.insertBefore(typeof arguments[i]==='string' ? document.createTextNode(arguments[i]) : arguments[i],this);
  };
  nodePrototype.contains = function(other) { return !!other && ancestry(keyOf(other)).indexOf(keyOf(this))>=0; };
  nodePrototype.matches = function(selector) { return call('matches',[keyOf(this),String(selector)]); };
  nodePrototype.closest = function(selector) {
    selector=String(selector);
    // Match the receiver first, including detached elements, as SelectorQuery::Closest does.
    for (var element=this; element; element=element.parentElement) {
      if (element.matches(selector)) return element;
    }
    return null;
  };
  var viewportWidth=0, viewportHeight=0, viewportX=0, viewportY=0;
  nodePrototype.getBoundingClientRect = function() {
    var bounds=call('geometry',[keyOf(this)]);
    var left=bounds[0]-viewportX, top=bounds[1]-viewportY, width=bounds[2], height=bounds[3];
    // A disconnected element has no layout box, regardless of the document's scroll.
    if (!this.isConnected) left=top=0;
    return {x:left,y:top,left:left,top:top,width:width,height:height,right:left+width,bottom:top+height,
      toJSON:function() { return {x:left,y:top,left:left,top:top,width:width,height:height,right:left+width,bottom:top+height}; }};
  };
  nodePrototype.scrollIntoView = function(options) {
    var block='start', inline='nearest', behavior='auto';
    if (options === false) block='end';
    else if (options && typeof options === 'object') {
      if (options.block !== undefined) block=String(options.block);
      if (options.inline !== undefined) inline=String(options.inline);
      if (options.behavior !== undefined) behavior=String(options.behavior);
    }
    call('scrollIntoView',[keyOf(this),block,inline,behavior]);
  };
  nodePrototype.click = function() { click(keyOf(this)); };
  var document = wrap('0');
  document.getElementById = function(id) { return wrap(call('byId',[String(id)])); };
  document.createElement = function(tag) { return wrap(call('create',[String(tag)])); };
  document.createTextNode = function(text) { return wrap(call('text',[String(text)])); };
  document.write = function(text) { call('write',[String(text)]); };
  document.writeln = function(text) { document.write(String(text) + '\n'); };
  var eventStates=new WeakMap(), eventGet=Function.prototype.call.bind(WeakMap.prototype.get),
      eventSet=Function.prototype.call.bind(WeakMap.prototype.set);
  function eventState(event) {
    var state=eventGet(eventStates,event);
    if(!state) throw new TypeError('Expected Event');
    return state;
  }
  function eventString(value) {
    if(typeof value==='symbol') throw new TypeError('Cannot convert a Symbol to a string');
    return String(value);
  }
  function initializeEvent(event,type,options) {
    options=options==null ? {} : Object(options);
    eventSet(eventStates,event,{type:eventString(type),bubbles:!!options.bubbles,cancelable:!!options.cancelable,
      composed:!!options.composed,defaultPrevented:false,target:null,currentTarget:null,eventPhase:0,
      stopped:false,immediate:false,passive:false,dispatching:false,path:[],timeStamp:Date.now()});
    Object.defineProperty(event,'isTrusted',{enumerable:true,get:function(){return false;}});
  }
  function Event(type) {
    if(!new.target) throw new TypeError("Event requires 'new'");
    if(!arguments.length) throw new TypeError('Event requires a type');
    initializeEvent(this,type,arguments[1]);
  }
  ['type','target','currentTarget','eventPhase','bubbles','cancelable','composed','defaultPrevented','timeStamp'].forEach(function(name) {
    define(Event.prototype,name,function(){return eventState(this)[name];});
  });
  define(Event.prototype,'srcElement',function(){return eventState(this).target;});
  define(Event.prototype,'cancelBubble',function(){return eventState(this).stopped;},function(value){if(value)eventState(this).stopped=true;});
  define(Event.prototype,'returnValue',function(){return !eventState(this).defaultPrevented;},function(value){if(!value)this.preventDefault();});
  Event.prototype.preventDefault=function(){var state=eventState(this);if(state.cancelable&&!state.passive)state.defaultPrevented=true;};
  Event.prototype.stopPropagation=function(){eventState(this).stopped=true;};
  Event.prototype.stopImmediatePropagation=function(){var state=eventState(this);state.stopped=state.immediate=true;};
  Event.prototype.composedPath=function(){return eventState(this).path.slice();};
  [['NONE',0],['CAPTURING_PHASE',1],['AT_TARGET',2],['BUBBLING_PHASE',3]].forEach(function(item){
    Object.defineProperty(Event,item[0],{value:item[1],enumerable:true});
    Object.defineProperty(Event.prototype,item[0],{value:item[1],enumerable:true});
  });
  function CustomEvent(type) {
    if(!new.target) throw new TypeError("CustomEvent requires 'new'");
    if(!arguments.length) throw new TypeError('CustomEvent requires a type');
    var options=arguments[1];initializeEvent(this,type,options);
    eventState(this).detail=options==null||options.detail===undefined ? null : options.detail;
  }
  CustomEvent.prototype=Object.create(Event.prototype,{constructor:{value:CustomEvent,writable:true,configurable:true}});
  Object.setPrototypeOf(CustomEvent,Event);
  define(CustomEvent.prototype,'detail',function(){return eventState(this).detail;});
  function eventLong(value,bits,signed) {
    var number=Number(value);
    if(!isFinite(number)||number===0)return 0;
    number=number<0 ? Math.ceil(number) : Math.floor(number);
    var modulus=Math.pow(2,bits);number=((number%modulus)+modulus)%modulus;
    return signed&&number>=modulus/2 ? number-modulus : number;
  }
  function initializeUIEvent(event,type,options) {
    initializeEvent(event,type,options);options=options==null ? {} : Object(options);
    var state=eventState(event),view=options.view;
    if(view!=null&&view!==window)throw new TypeError('Expected Window');
    state.view=view==null ? null : view;state.detail=eventLong(options.detail,32,true);
  }
  function UIEvent(type) {
    if(!new.target)throw new TypeError("UIEvent requires 'new'");
    if(!arguments.length)throw new TypeError('UIEvent requires a type');
    initializeUIEvent(this,type,arguments[1]);
  }
  UIEvent.prototype=Object.create(Event.prototype,{constructor:{value:UIEvent,writable:true,configurable:true}});
  Object.setPrototypeOf(UIEvent,Event);
  ['view','detail'].forEach(function(name){define(UIEvent.prototype,name,function(){return eventState(this)[name];});});
  function MouseEvent(type) {
    if(!new.target)throw new TypeError("MouseEvent requires 'new'");
    if(!arguments.length)throw new TypeError('MouseEvent requires a type');
    var options=arguments[1];initializeUIEvent(this,type,options);options=options==null ? {} : Object(options);
    var state=eventState(this);
    ['screenX','screenY','clientX','clientY','button'].forEach(function(name){state[name]=eventLong(options[name],name==='button'?16:32,true);});
    state.buttons=eventLong(options.buttons,16,false);
    ['ctrlKey','shiftKey','altKey','metaKey'].forEach(function(name){state[name]=!!options[name];});
    var related=options.relatedTarget;
    if(related!=null&&related!==window&&!(typeof related==='object'&&own(related,'__nodeId')))throw new TypeError('Expected EventTarget');
    state.relatedTarget=related==null ? null : related;
  }
  MouseEvent.prototype=Object.create(UIEvent.prototype,{constructor:{value:MouseEvent,writable:true,configurable:true}});
  Object.setPrototypeOf(MouseEvent,UIEvent);
  ['screenX','screenY','clientX','clientY','button','buttons','ctrlKey','shiftKey','altKey','metaKey','relatedTarget'].forEach(function(name){
    define(MouseEvent.prototype,name,function(){return eventState(this)[name];});
  });
  define(MouseEvent.prototype,'x',function(){return eventState(this).clientX;});
  define(MouseEvent.prototype,'y',function(){return eventState(this).clientY;});
  MouseEvent.prototype.getModifierState=function(key){
    var state=eventState(this),property={Alt:'altKey',Control:'ctrlKey',Meta:'metaKey',Shift:'shiftKey'}[eventString(key)];
    return property ? state[property] : false;
  };
  [Event,CustomEvent,UIEvent,MouseEvent].forEach(function(constructor){
    Object.defineProperty(constructor.prototype,Symbol.toStringTag,{value:constructor.name,configurable:true});
    Object.defineProperty(constructor,'prototype',{writable:false});
  });
  function makeEvent(type,target) {
    var event=type==='click' ? new MouseEvent(type,{bubbles:true,cancelable:true,composed:true,view:window,detail:1}) : new Event(type);
    eventState(event).target=target;
    return event;
  }
  function protectedCallback(callback,target,event,api) {
    try { return callback.call(target,event); }
    catch (error) { callbackError(api,callback,[event],error); }
  }
  function fire(id,type,event,capture,phase) {
    var target = id === 'window' ? window : wrap(id);
    var state=eventState(event);
    state.currentTarget=target; state.eventPhase=phase;
    var queue=listeners[id] && listeners[id][type];
    if (queue) queue.slice().forEach(function(item) {
      if(state.immediate || item.capture !== capture || queue.indexOf(item)<0) return;
      if(item.once) remove(id,type,item.fn,{capture:item.capture});
      state.passive=item.passive;
      if(typeof item.fn === 'function') protectedCallback(item.fn,target,event,eventApi(id,'addEventListener') + '(' + type + ')');
      else protectedCallback(item.fn.handleEvent,item.fn,event,eventApi(id,'handleEvent') + '(' + type + ')');
      state.passive=false;
    });
    if(!capture && !state.immediate) {
      var fn=handlers[id] && handlers[id][type];
      if(!fn && target && target.getAttribute) {
        var code=target.getAttribute('on'+type);
        if(code) {
          try { fn=host('compileHandler',jsonStringify([id,'on'+type,code])); }
          catch(error) { diagnostic('handler-compile-error',eventApi(id,'on'+type),[code],error); }
        }
      }
      if(fn && protectedCallback(fn,target,event,eventApi(id,'on'+type)) === false) event.preventDefault();
    }
  }
  function dispatch(id,event) {
    var state=eventState(event);
    if(state.dispatching) {
      var invalid=new Error('Event is already dispatching');invalid.name='InvalidStateError';throw invalid;
    }
    var target=id==='window' ? window : wrap(id),current=target,path=[],depth=0;
    state.target=target;state.dispatching=true;
    if(id==='window') path.push('window');
    else {
      while(current&&depth++<128){path.push(keyOf(current));current=current.parentNode;}
      // Detached subtrees do not propagate to document or window.
      if(path[path.length-1]==='0')path.push('window');
    }
    state.path=path.map(function(key){return key==='window' ? window : wrap(key);});
    try {
      if(state.stopped)return !state.defaultPrevented;
      for(var i=path.length-1;i>0;i--){
        fire(path[i],state.type,event,true,1);if(state.stopped)return !state.defaultPrevented;
      }
      fire(id,state.type,event,true,2);
      if(!state.immediate)fire(id,state.type,event,false,2);
      if(state.bubbles&&!state.stopped)for(var j=1;j<path.length;j++){
        fire(path[j],state.type,event,false,3);if(state.stopped)break;
      }
      return !state.defaultPrevented;
    } finally {
      state.currentTarget=null;state.eventPhase=0;state.path=[];
      state.stopped=state.immediate=state.passive=state.dispatching=false;
    }
  }
  function click(id) {
    var target=wrap(id);
    if(target.disabled)return true;
    return !dispatch(id,makeEvent('click',target));
  }
  var window = this;
  // In strict IIFEs `this` is undefined, so obtain only the JavaScript global, never a host object.
  window = Function('return this')();
  Object.defineProperty(window,'window',{value:window});
  Object.defineProperty(window,'self',{value:window});
  if (typeof globalThis === 'undefined') Object.defineProperty(window,'globalThis',{value:window});
  if (typeof window.queueMicrotask !== 'function') Object.defineProperty(window,'queueMicrotask',{value:enqueueMicrotask});
  Object.defineProperty(window,'MutationObserver',{value:MutationObserver});
  [Node,Element,HTMLElement,HTMLScriptElement,Event,CustomEvent,UIEvent,MouseEvent].forEach(function(constructor) {
    Object.defineProperty(window,constructor.name,{value:constructor,writable:true,configurable:true});
  });
  Object.defineProperty(window,'document',{value:document});
  define(window,'innerWidth',function() { return viewportWidth; });
  define(window,'innerHeight',function() { return viewportHeight; });
  define(window,'scrollX',function() { return viewportX; });
  define(window,'scrollY',function() { return viewportY; });
  define(window,'pageXOffset',function() { return viewportX; });
  define(window,'pageYOffset',function() { return viewportY; });
  eventMethods(window,'window');
  function scrollTo(x,y) {
    var behavior='auto';
    if (x === undefined || x === null || typeof x === 'object') {
      var options=x || {};
      x=options.left === undefined ? viewportX : Number(options.left);
      y=options.top === undefined ? viewportY : Number(options.top);
      if (options.behavior !== undefined) behavior=String(options.behavior);
    } else { x=Number(x); y=Number(y); }
    call('scrollTo',[isFinite(x) ? x : 0,isFinite(y) ? y : 0,behavior]);
  }
  Object.defineProperty(window,'scrollTo',{value:scrollTo});
  Object.defineProperty(window,'scroll',{value:scrollTo});
  Object.defineProperty(window,'open',{value:function(url,target) {
    call('open',[url === undefined ? '' : String(url),target === undefined ? '_blank' : String(target)]);
    // Navigation is delegated to native UI; there is no scriptable child browsing context.
    return null;
  }});
  var console={};
  ['log','info','debug','warn','error'].forEach(function(level) {
    console[level]=function() { diagnostic('console','console.'+level,arguments); };
  });
  Object.defineProperty(window,'console',{value:console});
  Object.defineProperty(window,'location',{value:Object.freeze({href:document.URL}),configurable:true});
  Object.defineProperty(window,'navigator',{value:Object.freeze({userAgent:'Yhchat Native HTML (Rhino interpreter)',language:'zh-CN'})});
  Object.defineProperty(window,'alert',{value:function(){diagnostic('unsupported','window.alert',arguments);}});
  return {
    click:click,
    viewport:function(width,height,x,y) {
      width=Number(width); height=Number(height); x=Number(x); y=Number(y);
      if (!isFinite(width) || !isFinite(height) || !isFinite(x) || !isFinite(y) || width<0 || height<0) throw new TypeError('Invalid viewport measurements');
      var scrolled=x!==viewportX || y!==viewportY;
      viewportWidth=width; viewportHeight=height; viewportX=x; viewportY=y;
      if (!scrolled) return;
      // CSSOM View queues a noncancelable document scroll event, which bubbles to Window.
      dispatch('0',new Event('scroll',{bubbles:true}));
    },
    rejection:function(reason) { diagnostic('promise-rejection','Promise rejection',[reason],reason); },
    ready:function(type) {
      if (type === 'DOMContentLoaded') {
        dispatch('0',new Event(type,{bubbles:true}));
      } else {
        var event=new Event(type);eventState(event).target=document;
        // Window load uses the document as its legacy target.
        var state=eventState(event);state.path=[window];state.dispatching=true;
        try {fire('window',type,event,true,2);if(!state.immediate)fire('window',type,event,false,2);}
        finally {state.currentTarget=null;state.eventPhase=0;state.path=[];state.dispatching=false;}
        // A body's onload property aliases window.onload in browsers; support authored body onload.
        if(document.body && document.body.getAttribute('onload')) {
          dispatch(keyOf(document.body),new Event(type));
        }
      }
    }
  };
})(__nativeDom)
""".trimIndent()
