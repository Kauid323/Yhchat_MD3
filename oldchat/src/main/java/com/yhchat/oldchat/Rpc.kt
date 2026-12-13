package com.yhchat.oldchat

import org.json.JSONObject
import java.io.IOException

fun interface Rpc {
    fun call(method: String, params: JSONObject, token: String?): JSONObject
}

class RpcException(val code: String, message: String) : IOException(message)
