package com.yhchat.canary.htmltext.javascript

import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import okhttp3.Authenticator
import okhttp3.Call
import okhttp3.Callback
import okhttp3.CookieJar
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong

/**
 * Deliberately bounded Fetch transport. Only primitive JSON crosses into Rhino.
 * GET/HEAD, cors/same-origin, omit/same-origin credentials and follow/error redirects;
 * no request bodies, custom headers, credential store, preflight, streams or service workers.
 * Each response has separate headers/body events, so fetch resolves before body consumption.
 * Contract reference: Chromium Blink core/fetch/fetch_manager.cc DidReceiveResponse,
 * response.cc ok()/redirected(), and body.cc json()/text()/RejectInvalidConsumption.
 * Unsupported Request/Headers/Response constructors, streams, clone, AbortSignal, upload,
 * credentials=include, no-cors/manual, cache/referrer/integrity options reject or are absent.
 * Same-origin credentials uses an intentionally empty isolated credential store.
 */
internal class NativeFetch(
    documentUrl: String?,
    private val deliver: (Event) -> Unit
) : AutoCloseable {
    internal data class Event(val id: Int, val json: String, val terminal: Boolean)
    private class Pending(val id: Int, val deadline: Long) {
        @Volatile var call: Call? = null
    }
    private val originUrl = documentUrl?.toHttpUrlOrNull()
    private val origin = originUrl?.let(::originOf) ?: "null"
    private val closed = AtomicBoolean(false)
    private val active = ConcurrentHashMap<Int, Pending>()
    private val totalBytes = AtomicLong()
    // Independent of the app client and Java CookieHandler/Authenticator: never forward login state.
    private val client = OkHttpClient.Builder()
        .cookieJar(CookieJar.NO_COOKIES)
        .authenticator(Authenticator.NONE)
        .proxyAuthenticator(Authenticator.NONE)
        .followRedirects(false)
        .followSslRedirects(false)
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(10, TimeUnit.SECONDS)
        .callTimeout(20, TimeUnit.SECONDS)
        .build()
    private var issued = 0 // Accessed only under the JavaScript session mutex.

    fun start(payload: String): String {
        return try {
            require(!closed.get()) { "Fetch session closed" }
            require(payload.length <= 16_384) { "Fetch options exceed limit" }
            require(active.size < MAX_ACTIVE && issued < MAX_REQUESTS) { "Fetch request limit exceeded" }
            val options = JsonParser.parseString(payload).asJsonObject
            val reference = options.get("url").asString
            val url = originUrl?.resolve(reference) ?: reference.toHttpUrlOrNull()
                ?: throw IllegalArgumentException("Fetch requires an HTTP(S) URL")
            validateUrl(url)
            val method = options.get("method").asString
            val mode = options.get("mode").asString
            val redirect = options.get("redirect").asString
            val credentials = options.get("credentials").asString
            require(method == "GET" || method == "HEAD") { "Only GET and HEAD are supported" }
            require(mode == "cors" || mode == "same-origin") { "Unsupported fetch mode" }
            require(redirect == "follow" || redirect == "error") { "Unsupported redirect mode" }
            require(credentials == "omit" || credentials == "same-origin") { "Credentials include is unsupported" }
            require(mode != "same-origin" || originOf(url) == origin) { "Cross-origin fetch is forbidden in same-origin mode" }
            val pending = Pending(++issued, System.nanoTime() + REQUEST_TIMEOUT_NS)
            active[pending.id] = pending
            try {
                enqueue(pending, url, method, mode, redirect, 0, origin)
            } catch (failure: Exception) {
                active.remove(pending.id)
                throw failure
            }
            JsonObject().apply { addProperty("id", pending.id) }.toString()
        } catch (failure: Exception) {
            JsonObject().apply { addProperty("error", failure.message ?: "Invalid fetch request") }.toString()
        }
    }

    // A slot is held until the JS task pump consumes the final event, bounding its queue as well.
    fun acknowledge(id: Int) { active.remove(id) }

    private fun enqueue(pending: Pending, url: HttpUrl, method: String, mode: String,
                        redirect: String, hops: Int, requestOrigin: String) {
        checkOpen(pending)
        validateUrl(url)
        val crossOrigin = originOf(url) != requestOrigin
        require(mode != "same-origin" || !crossOrigin) { "Cross-origin redirect is forbidden" }
        val request = Request.Builder().url(url).method(method, null)
            .header("Accept", "*/*")
            .header("User-Agent", "Yhchat-NativeHTML/1.0")
        if (crossOrigin) request.header("Origin", requestOrigin)
        val call = client.newCall(request.build())
        call.timeout().timeout((pending.deadline - System.nanoTime()).coerceAtLeast(1), TimeUnit.NANOSECONDS)
        pending.call = call
        if (closed.get()) { call.cancel(); return }
        call.enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) {
                fail(pending, "failure", "Network request failed")
            }

            override fun onResponse(call: Call, response: Response) {
                var headersDelivered = false
                try {
                    response.use {
                        checkOpen(pending)
                        if (crossOrigin) {
                            val allowed = response.headers.values("Access-Control-Allow-Origin")
                            require(allowed.size == 1 && (allowed.single() == "*" || allowed.single() == requestOrigin)) {
                                "Fetch blocked by CORS"
                            }
                        }
                        require(redirect != "error" || response.code !in REDIRECT_CODES) {
                            "Fetch redirect is forbidden"
                        }
                        if (response.code in REDIRECT_CODES && response.header("Location") != null) {
                            require(hops < MAX_REDIRECTS) { "Fetch redirect limit exceeded" }
                            require(!response.header("Location").isNullOrBlank()) { "Empty fetch redirect location" }
                            val next = url.resolve(response.header("Location")!!)
                                ?: throw IllegalArgumentException("Invalid fetch redirect")
                            validateUrl(next)
                            // Fetch's redirect-tainted origin becomes opaque after a cross-origin hop.
                            val nextOrigin = if (crossOrigin && originOf(next) != originOf(url)) "null" else requestOrigin
                            enqueue(pending, next, method, mode, redirect, hops + 1, nextOrigin)
                            return
                        }
                        val nullBody = method == "HEAD" || response.code in setOf(204, 205, 304)
                        val metadata = event(pending.id, "headers").apply {
                            addProperty("status", response.code)
                            addProperty("statusText", response.message)
                            addProperty("url", url.newBuilder().fragment(null).build().toString())
                            addProperty("redirected", hops > 0)
                            addProperty("type", if (crossOrigin) "cors" else "basic")
                            addProperty("nullBody", nullBody)
                            add("headers", exposedHeaders(response, crossOrigin))
                        }
                        send(pending, metadata, terminal = false)
                        headersDelivered = true
                        val bytes = ByteArrayOutputStream()
                        if (!nullBody) {
                            val body = response.body
                            require((body?.contentLength() ?: -1) <= MAX_BODY_BYTES) { "Fetch body exceeds limit" }
                            body?.byteStream()?.use { stream ->
                                val buffer = ByteArray(8192)
                                while (true) {
                                    checkOpen(pending)
                                    val count = stream.read(buffer)
                                    if (count < 0) break
                                    require(bytes.size() + count <= MAX_BODY_BYTES) { "Fetch body exceeds limit" }
                                    require(totalBytes.addAndGet(count.toLong()) <= MAX_TOTAL_BYTES) { "Fetch session byte limit exceeded" }
                                    bytes.write(buffer, 0, count)
                                }
                            }
                        }
                        checkOpen(pending)
                        // Fetch Body text/json always decode UTF-8, independent of Content-Type charset.
                        val text = bytes.toByteArray().toString(Charsets.UTF_8).removePrefix("\uFEFF")
                        send(pending, event(pending.id, "body").apply { addProperty("text", text) }, terminal = true)
                    }
                } catch (failure: Exception) {
                    fail(pending, if (headersDelivered) "body-error" else "failure", failure.message ?: "Fetch failed")
                }
            }
        })
    }

    private fun exposedHeaders(response: Response, cors: Boolean): JsonArray {
        val exposed = response.headers.values("Access-Control-Expose-Headers")
            .flatMap { it.split(',') }.map { it.trim().lowercase() }.toSet()
        return JsonArray().apply {
            for (name in response.headers.names()) {
                val lower = name.lowercase()
                if (lower in setOf("set-cookie", "set-cookie2")) continue
                if (cors && lower !in SAFE_RESPONSE_HEADERS && lower !in exposed && "*" !in exposed) continue
                add(JsonArray().apply { add(lower); add(response.headers.values(name).joinToString(", ")) })
            }
        }
    }

    private fun event(id: Int, kind: String) = JsonObject().apply { addProperty("id", id); addProperty("kind", kind) }
    private fun fail(pending: Pending, kind: String, message: String) {
        send(pending, event(pending.id, kind).apply { addProperty("error", message.take(512)) }, terminal = true)
    }
    private fun send(pending: Pending, json: JsonObject, terminal: Boolean) {
        if (!closed.get()) deliver(Event(pending.id, json.toString(), terminal))
    }
    private fun checkOpen(pending: Pending) {
        check(!closed.get() && System.nanoTime() < pending.deadline) { "Fetch cancelled or timed out" }
    }
    private fun validateUrl(url: HttpUrl) {
        require(url.username.isEmpty() && url.password.isEmpty()) { "Fetch URL credentials are forbidden" }
        require(originUrl?.isHttps != true || url.isHttps) { "Mixed-content fetch is forbidden" }
        require(url.port !in BLOCKED_PORTS) { "Fetch URL port is forbidden" }
    }
    override fun close() {
        closed.set(true)
        active.values.forEach { it.call?.cancel() }
        active.clear()
        client.connectionPool.evictAll()
    }

    private companion object {
        const val MAX_ACTIVE = 8
        const val MAX_REQUESTS = 64
        const val MAX_REDIRECTS = 5
        const val MAX_BODY_BYTES = 2 * 1024 * 1024
        const val MAX_TOTAL_BYTES = 8L * 1024 * 1024
        const val REQUEST_TIMEOUT_NS = 20_000_000_000L
        val REDIRECT_CODES = setOf(301, 302, 303, 307, 308)
        val SAFE_RESPONSE_HEADERS = setOf("cache-control", "content-language", "content-length", "content-type", "expires", "last-modified", "pragma")
        val BLOCKED_PORTS = setOf(1, 7, 9, 11, 13, 15, 17, 19, 20, 21, 22, 23, 25, 37, 42, 43, 53, 69, 77, 79, 87, 95, 101, 102, 103, 104, 109, 110, 111, 113, 115, 117, 119, 123, 135, 137, 139, 143, 161, 179, 389, 427, 465, 512, 513, 514, 515, 526, 530, 531, 532, 540, 548, 554, 556, 563, 587, 601, 636, 989, 990, 993, 995, 1719, 1720, 1723, 2049, 3659, 4045, 5060, 5061, 6000, 6566, 6665, 6666, 6667, 6668, 6669, 6697, 10080)
        fun originOf(url: HttpUrl): String = url.newBuilder().encodedPath("/").query(null).fragment(null).build().toString().removeSuffix("/")
    }
}

/** Captures its host closure and native intrinsics before any untrusted page code runs. */
internal val NATIVE_FETCH_BOOTSTRAP = """
(function(host) {
  'use strict';
  var P=Promise, parse=JSON.parse, stringify=JSON.stringify, define=Object.defineProperty;
  var keys=Object.keys, create=Object.create, TypeErr=TypeError, RangeErr=RangeError;
  var pending=create(null), timers=create(null), frames=create(null), nextId=0;
  var invoke=Function.prototype.call.bind(Function.prototype.apply);
  var copyArgs=Function.prototype.call.bind(Array.prototype.slice);
  function callback(fn) { if (typeof fn!=='function') throw new TypeErr('Callback must be a function'); }
  function allocate() { if (++nextId>16384) throw new RangeErr('Asynchronous callback limit exceeded'); return nextId; }
  function setTimeoutNative(fn, delay) {
    callback(fn);
    var id=allocate(), wait=Number(delay), args=copyArgs(arguments,2);
    if (!isFinite(wait) || wait<0) wait=0;
    if (wait>60000) throw new RangeErr('Timer delays above 60 seconds are unsupported');
    if (keys(timers).length>=32) throw new RangeErr('Timer limit exceeded');
    timers[id]={fn:fn,args:args};
    try { host('timer',id,wait); } catch(error) { delete timers[id]; throw error; }
    return id;
  }
  function clearTimeoutNative(id) { id=Number(id); delete timers[id]; host('clearTimer',id); }
  function requestFrame(fn) {
    callback(fn);
    if (keys(frames).length>=64) throw new RangeErr('Animation callback limit exceeded');
    var id=allocate(); frames[id]=fn; host('frame',true); return id;
  }
  function cancelFrame(id) { delete frames[Number(id)]; host('frame',keys(frames).length>0); }
  define(globalThis,'setTimeout',{value:setTimeoutNative,writable:true,configurable:true});
  define(globalThis,'clearTimeout',{value:clearTimeoutNative,writable:true,configurable:true});
  define(globalThis,'requestAnimationFrame',{value:requestFrame,writable:true,configurable:true});
  define(globalThis,'cancelAnimationFrame',{value:cancelFrame,writable:true,configurable:true});
  define(globalThis,'performance',{value:Object.freeze({now:function(){return host('now');}}),configurable:true});
  function reject(message) { return P.reject(new TypeErr(message)); }
  function response(meta, state) {
    var value={}, used=false, headerValues=create(null), headers={};
    meta.headers.forEach(function(pair) { headerValues[pair[0]]=pair[1]; });
    function headerName(name) { return String(name).toLowerCase(); }
    define(headers,'get',{value:function(name) { name=headerName(name); return name in headerValues ? headerValues[name] : null; }});
    define(headers,'has',{value:function(name) { return headerName(name) in headerValues; }});
    define(headers,'forEach',{value:function(callback, thisArg) {
      keys(headerValues).sort().forEach(function(name) { callback.call(thisArg,headerValues[name],name,headers); });
    }});
    function consume(json) {
      if (used) return reject('Response body has already been consumed');
      if (!meta.nullBody) used=true;
      var body=new P(function(resolve,rejectBody) {
        if (meta.nullBody) { resolve(''); return; }
        if (state.done) { if (state.error) rejectBody(new TypeErr(state.error)); else resolve(state.text); }
        else state.waiter={resolve:resolve,reject:rejectBody};
      });
      return json ? body.then(function(text) { return parse(text); }) : body;
    }
    ['status','statusText','url','redirected','type'].forEach(function(name) { define(value,name,{value:meta[name],enumerable:true}); });
    define(value,'ok',{value:meta.status>=200 && meta.status<=299,enumerable:true});
    define(value,'headers',{value:headers,enumerable:true});
    define(value,'bodyUsed',{get:function(){return used;},enumerable:true});
    define(value,'text',{value:function(){return consume(false);}});
    define(value,'json',{value:function(){return consume(true);}});
    return value;
  }
  function fetch(input, init) {
    return new P(function(resolve,rejectFetch) {
      try {
        if (typeof URL==='function' && input instanceof URL) input=String(input);
        if (typeof input!=='string') throw new TypeErr('Fetch requires a URL string or URL object');
        init=init===undefined ? {} : init;
        if (!init || typeof init!=='object') throw new TypeErr('Invalid fetch options');
        var supported=['method','mode','credentials','redirect'];
        keys(init).forEach(function(name) {
          if (supported.indexOf(name)<0) throw new TypeErr('Unsupported fetch option: '+name);
        });
        ['body','headers','signal','cache','referrer','referrerPolicy','integrity','keepalive','priority','duplex','window'].forEach(function(name) {
          if (name in init) throw new TypeErr('Unsupported fetch option: '+name);
        });
        var options={url:input,method:init.method===undefined?'GET':String(init.method).toUpperCase(),
          mode:init.mode===undefined?'cors':String(init.mode),
          credentials:init.credentials===undefined?'same-origin':String(init.credentials),
          redirect:init.redirect===undefined?'follow':String(init.redirect)};
        var result=parse(host('fetch',stringify(options)));
        if (result.error) { rejectFetch(new TypeErr(result.error)); return; }
        pending[result.id]={resolve:resolve,reject:rejectFetch,state:{done:false,text:'',error:null,waiter:null}};
      } catch(error) { rejectFetch(error); }
    });
  }
  define(globalThis,'fetch',{value:fetch,writable:true,configurable:true});
  return {
    timer:function(id) {
      var item=timers[id]; delete timers[id];
      if (item) invoke(item.fn,globalThis,item.args);
    },
    frame:function(timestamp) {
      // Snapshot handles, not callbacks: cancellation from an earlier callback still applies.
      var batch=keys(frames), firstError, failed=false;
      for(var i=0;i<batch.length;i++) {
        var id=batch[i], fn=frames[id]; delete frames[id];
        if(fn) { try { invoke(fn,globalThis,[timestamp]); } catch(error) { if(!failed) { failed=true; firstError=error; } } }
      }
      host('frame',keys(frames).length>0);
      if(failed) throw firstError;
    },
    complete:function(serialized) {
      var message=parse(serialized), item=pending[message.id];
      if (!item) return;
      if (message.kind==='headers') { item.resolve(response(message,item.state)); return; }
      delete pending[message.id];
      if (message.kind==='failure') { item.reject(new TypeErr(message.error)); return; }
      var state=item.state;
      state.done=true;
      state.error=message.kind==='body-error'?message.error:null;
      state.text=message.text || '';
      if (state.waiter) {
        if (state.error) state.waiter.reject(new TypeErr(state.error)); else state.waiter.resolve(state.text);
        state.waiter=null;
      }
    }
  };
})(__nativeFetch)
""".trimIndent()
