package com.yhchat.oldchat.wire

import com.yhchat.oldchat.RpcException
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class TransportTest {
    @Test fun rejectsMalformedHandshake() {
        assertThrows(RpcException::class.java) {
            NoiseSession.connect { request ->
                assertEquals(1, request[0].toInt())
                assertEquals(65, request[1].toInt())
                assertFalse(request.decodeToString().contains("ocnext-android"))
                ByteArray(30)
            }
        }
    }

    @Test fun correlatesResponsesAndReportsExpiredLogin() {
        val response = JSONObject("""{"results":[{"id":2,"ok":true,"r":{"n":7}},
            {"id":1,"ok":false,"err":"UNAUTHORIZED"}]}""")
        assertEquals(7, decodeResult(2, response).getInt("n"))
        assertEquals("UNAUTHORIZED", assertThrows(RpcException::class.java) { decodeResult(1, response) }.code)
        assertThrows(RpcException::class.java) { decodeResult(3, response) }
    }
}
