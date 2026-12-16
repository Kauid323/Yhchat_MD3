package com.yhchat.canary.htmltext.javascript

internal val URL_SEARCH_PARAMS_BOOTSTRAP = """
(function (global) {
  var states = new WeakMap();
  var iteratorKey = typeof Symbol === "function" ? Symbol.iterator : null;

  function usv(value) {
    if (typeof value === "symbol") throw new TypeError("Cannot convert a Symbol to a string");
    var s = String(value), out = "";
    for (var i = 0; i < s.length; i++) {
      var c = s.charCodeAt(i);
      if (c >= 0xD800 && c <= 0xDBFF) {
        if (i + 1 < s.length) {
          var d = s.charCodeAt(i + 1);
          if (d >= 0xDC00 && d <= 0xDFFF) { out += s.charAt(i++) + s.charAt(i); continue; }
        }
        out += "\uFFFD";
      } else if (c >= 0xDC00 && c <= 0xDFFF) out += "\uFFFD";
      else out += s.charAt(i);
    }
    return out;
  }

  function utf8Bytes(s) {
    var encoded = encodeURIComponent(usv(s)), bytes = [];
    for (var i = 0; i < encoded.length;) {
      if (encoded.charAt(i) === "%") { bytes.push(parseInt(encoded.substr(i + 1, 2), 16)); i += 3; }
      else { bytes.push(encoded.charCodeAt(i++)); }
    }
    return bytes;
  }

  function decodeBytes(bytes) {
    var out = "";
    for (var i = 0; i < bytes.length;) {
      var a = bytes[i++], cp, need, lower = 0x80, upper = 0xBF;
      if (a < 0x80) { out += String.fromCharCode(a); continue; }
      if (a >= 0xC2 && a <= 0xDF) { cp = a & 31; need = 1; }
      else if (a >= 0xE0 && a <= 0xEF) {
        cp = a & 15; need = 2;
        if (a === 0xE0) lower = 0xA0;
        if (a === 0xED) upper = 0x9F;
      } else if (a >= 0xF0 && a <= 0xF4) {
        cp = a & 7; need = 3;
        if (a === 0xF0) lower = 0x90;
        if (a === 0xF4) upper = 0x8F;
      }
      else { out += "\uFFFD"; continue; }
      var valid = true;
      for (var j = 0; j < need; j++) {
        if (i >= bytes.length || bytes[i] < lower || bytes[i] > upper) { valid = false; break; }
        cp = cp * 64 + (bytes[i++] & 63);
        lower = 0x80; upper = 0xBF;
      }
      if (!valid) out += "\uFFFD";
      else if (cp <= 0xFFFF) out += String.fromCharCode(cp);
      else { cp -= 0x10000; out += String.fromCharCode(0xD800 + (cp >> 10), 0xDC00 + (cp & 1023)); }
    }
    return out;
  }

  function decodePart(part) {
    part = part.replace(/\+/g, " ");
    var bytes = [];
    for (var i = 0; i < part.length;) {
      if (part.charAt(i) === "%" && /^[0-9a-fA-F]{2}$/.test(part.substr(i + 1, 2))) {
        bytes.push(parseInt(part.substr(i + 1, 2), 16)); i += 3;
      } else {
        var ch = part.charAt(i);
        if (ch >= "\uD800" && ch <= "\uDBFF" && i + 1 < part.length && part.charAt(i + 1) >= "\uDC00" && part.charAt(i + 1) <= "\uDFFF") { ch += part.charAt(i + 1); i++; }
        var encoded = utf8Bytes(ch);
        for (var j = 0; j < encoded.length; j++) bytes.push(encoded[j]);
        i++;
      }
    }
    return decodeBytes(bytes);
  }

  function parse(query) {
    var result = [], s = usv(query);
    if (s.charAt(0) === "?") s = s.slice(1);
    if (!s) return result;
    var fields = s.split("&");
    for (var i = 0; i < fields.length; i++) {
      if (!fields[i]) continue;
      var at = fields[i].indexOf("="), key = at < 0 ? fields[i] : fields[i].slice(0, at);
      result.push([decodePart(key), decodePart(at < 0 ? "" : fields[i].slice(at + 1))]);
    }
    return result;
  }

  function encode(s) {
    return encodeURIComponent(usv(s)).replace(/[!'()~]/g, function (c) {
      return "%" + c.charCodeAt(0).toString(16).toUpperCase();
    }).replace(/%20/g, "+");
  }

  function serialize(list) {
    var out = [];
    for (var i = 0; i < list.length; i++) out.push(encode(list[i][0]) + "=" + encode(list[i][1]));
    return out.join("&");
  }

  function state(params) {
    var value = states.get(params);
    if (!value) throw new TypeError("Illegal invocation");
    return value;
  }
  function changed(s) { if (s.callback) s.callback(serialize(s.list)); }
  function required(args, count) { if (args.length < count) throw new TypeError("Not enough arguments"); }
  function object(value) { return value !== null && (typeof value === "object" || typeof value === "function"); }
  function close(iterator) { if (typeof iterator.return === "function") iterator.return(); }
  function pairValues(pair) {
    if (!object(pair)) throw new TypeError("Each query pair must be iterable");
    var method = iteratorKey && pair[iteratorKey];
    if (typeof method !== "function") throw new TypeError("Each query pair must be iterable");
    var it = method.call(pair), values = [], step;
    if (!object(it)) throw new TypeError("Invalid pair iterator");
    try {
      while (true) {
        step = it.next();
        if (!object(step)) throw new TypeError("Invalid iterator result");
        if (step.done) break;
        values.push(usv(step.value));
        if (values.length > 2) throw new TypeError("Each query pair must contain exactly two items");
      }
      if (values.length !== 2) throw new TypeError("Each query pair must contain exactly two items");
    } catch (error) { try { close(it); } catch (ignored) {} throw error; }
    return values;
  }
  function URLSearchParams(init) {
    if (!(this instanceof URLSearchParams)) throw new TypeError("Constructor requires new");
    var list = [];
    if (init !== undefined && init !== null) {
      if (!object(init)) list = parse(init);
      else {
        var source = init, iter = iteratorKey && source[iteratorKey];
        if (iter != null && typeof iter !== "function") throw new TypeError("Initializer is not iterable");
        if (typeof iter === "function") {
          var iterator = iter.call(source), step;
          if (!object(iterator)) throw new TypeError("Invalid initializer iterator");
          try {
            while (true) {
              step = iterator.next();
              if (!object(step)) throw new TypeError("Invalid iterator result");
              if (step.done) break;
              list.push(pairValues(step.value));
            }
          } catch (error) { try { close(iterator); } catch (ignored) {} throw error; }
        } else {
          var keys = Object.keys(source);
          for (var i = 0; i < keys.length; i++) list.push([usv(keys[i]), usv(source[keys[i]])]);
        }
      }
    }
    states.set(this, { list: list, callback: null });
  }

  URLSearchParams.prototype.append = function (name, value) {
    required(arguments, 2);
    var s = state(this); s.list.push([usv(name), usv(value)]); changed(s);
  };
  URLSearchParams.prototype.delete = function (name, value) {
    required(arguments, 1);
    var s = state(this), key = usv(name), matchValue = value !== undefined ? usv(value) : null, next = [];
    for (var i = 0; i < s.list.length; i++) if (s.list[i][0] !== key || (matchValue !== null && s.list[i][1] !== matchValue)) next.push(s.list[i]);
    s.list = next; changed(s);
  };
  URLSearchParams.prototype.get = function (name) {
    required(arguments, 1);
    var list = state(this).list, key = usv(name);
    for (var i = 0; i < list.length; i++) if (list[i][0] === key) return list[i][1];
    return null;
  };
  URLSearchParams.prototype.getAll = function (name) {
    required(arguments, 1);
    var list = state(this).list, key = usv(name), out = [];
    for (var i = 0; i < list.length; i++) if (list[i][0] === key) out.push(list[i][1]);
    return out;
  };
  URLSearchParams.prototype.has = function (name, value) {
    required(arguments, 1);
    var list = state(this).list, key = usv(name), check = value !== undefined, val = check ? usv(value) : "";
    for (var i = 0; i < list.length; i++) if (list[i][0] === key && (!check || list[i][1] === val)) return true;
    return false;
  };
  URLSearchParams.prototype.set = function (name, value) {
    required(arguments, 2);
    var s = state(this), key = usv(name), val = usv(value), first = -1, next = [];
    for (var i = 0; i < s.list.length; i++) {
      if (s.list[i][0] !== key) next.push(s.list[i]);
      else if (first < 0) { first = next.length; next.push([key, val]); }
    }
    if (first < 0) next.push([key, val]);
    s.list = next; changed(s);
  };
  URLSearchParams.prototype.sort = function () {
    var s = state(this), decorated = [];
    for (var i = 0; i < s.list.length; i++) decorated.push({ pair: s.list[i], index: i });
    decorated.sort(function (a, b) { return a.pair[0] < b.pair[0] ? -1 : a.pair[0] > b.pair[0] ? 1 : a.index - b.index; });
    s.list = []; for (var j = 0; j < decorated.length; j++) s.list.push(decorated[j].pair);
    changed(s);
  };
  URLSearchParams.prototype.toString = function () {
    return serialize(state(this).list);
  };
  URLSearchParams.prototype.forEach = function (callback, thisArg) {
    var s = state(this), i = 0;
    if (typeof callback !== "function") throw new TypeError("Callback must be callable");
    while (i < s.list.length) { var pair = s.list[i++]; callback.call(thisArg, pair[1], pair[0], this); }
  };

  function makeIterator(params, kind) {
    var i = 0, finished = false, iterator = { next: function () {
      var list = state(params).list;
      if (finished || i >= list.length) { finished = true; return { value: undefined, done: true }; }
      var pair = list[i++];
      return { value: kind === "keys" ? pair[0] : kind === "values" ? pair[1] : [pair[0], pair[1]], done: false };
    } };
    if (iteratorKey) iterator[iteratorKey] = function () { return this; };
    return iterator;
  }
  URLSearchParams.prototype.keys = function () { state(this); return makeIterator(this, "keys"); };
  URLSearchParams.prototype.values = function () { state(this); return makeIterator(this, "values"); };
  URLSearchParams.prototype.entries = function () { state(this); return makeIterator(this, "entries"); };
  if (iteratorKey) URLSearchParams.prototype[iteratorKey] = URLSearchParams.prototype.entries;
  if (typeof Symbol === "function" && Symbol.toStringTag) Object.defineProperty(URLSearchParams.prototype, Symbol.toStringTag, { value: "URLSearchParams", configurable: true });
  Object.defineProperty(URLSearchParams.prototype, "size", { get: function () { return state(this).list.length; }, enumerable: true, configurable: true });

  var descriptor = Object.getOwnPropertyDescriptor(global, "URLSearchParams");
  if (!descriptor || descriptor.configurable) Object.defineProperty(global, "URLSearchParams", { value: URLSearchParams, writable: true, configurable: true });
  else global.URLSearchParams = URLSearchParams;
  return {
    bind: function (params, callback) { state(params).callback = callback; return params; },
    replace: function (params, query) { state(params).list = parse(query); return params; }
  };
})(this)
"""
