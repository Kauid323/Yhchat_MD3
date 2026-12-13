package com.yhchat.oldchat.api

import com.yhchat.oldchat.Rpc
import com.yhchat.oldchat.RpcException
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class OldChatApiTest {
    private val session = Session("test-session", 7, "A")

    @Test fun loginAndLogoutUseSeparateAuthContexts() {
        val api = OldChatApi { method, params, token ->
            when (method) {
                "auth.login" -> {
                    assertNull(token)
                    assertEquals("foo", params.getString("username"))
                    assertEquals(" abc ", params.getString("password"))
                    JSONObject("""{"access_token":"test-session","user":{"user_id":7,"nickname":"A"}}""")
                }
                "auth.logout" -> { assertEquals(session.token, token); JSONObject() }
                else -> error(method)
            }
        }
        val account = api.login(" foo ", " abc ", "test", "Android")
        assertEquals(7L, account.userId)
        api.logout(account)
    }

    @Test fun rejectsIncompleteLogin() {
        val api = OldChatApi { _, _, _ -> JSONObject("""{"user_id":1,"token":null}""") }
        assertThrows(RpcException::class.java) { api.login("user", "pass", "test", "Android") }
    }

    @Test fun parsesDialogsAndOpensFriendByUserId() {
        val api = OldChatApi { method, params, token ->
            assertEquals(session.token, token)
            when (method) {
                "dialogs.get" -> JSONObject("""{"dialogs":[{"chat_id":10,"type":1,"activity_ms":2},
                    {"chat_id":11,"type":2,"title":"群","pinned":true,"unread":42,"activity_ms":1}]}""")
                "friends.list" -> JSONObject("""{"friends":[{"remark":"朋友","user":{"user_id":100}}]}""")
                "chats.openDirect" -> {
                    assertEquals(100L, params.getLong("peer_user_id"))
                    JSONObject("""{"chat":{"chat_id":10}}""")
                }
                else -> error(method)
            }
        }
        val first = api.dialogs(session).first()
        assertTrue(first.group && first.pinned)
        assertEquals(42, first.unread)
        assertEquals(10L, api.openDirect(session, api.friends(session).single()).id)
    }

    @Test fun ordersHistoryAndExcludesOtherChatsAndRecalledText() {
        val api = OldChatApi { method, params, token ->
            assertEquals("messages.getHistory", method)
            assertEquals(session.token, token)
            assertEquals(99L, params.getLong("anchor_seq"))
            assertEquals("before", params.getString("dir"))
            JSONObject("""{"users":[{"user_id":7,"nickname":"A"}],"messages":[
                {"seq":3,"chat_id":10,"body":"hello","created_at":1700000000,"sender_id":7},
                {"seq":4,"chat_id":10,"body":"private","deleted":true,"created_at":1700000000010},
                {"seq":5,"chat_id":20},{"seq":3}]}""")
        }
        val rows = api.history(session, 10, 99)
        assertEquals(listOf(4L, 3L), rows.map { it.seq })
        assertEquals("", rows.first().body)
        assertEquals("A", rows.last().name)
        assertEquals(1700000000000L, rows.last().createdMs)
        assertEquals(1700000000010L, rows.first().createdMs)
    }

    @Test fun sendAndReadPreserveChatAndSequence() {
        val api = OldChatApi(Rpc { method, params, token ->
            assertEquals(session.token, token)
            assertEquals(17L, params.getLong("chat_id"))
            when (method) {
                "messages.send" -> {
                    assertEquals(1, params.getInt("type"))
                    assertEquals(" text ", params.getString("body"))
                    assertTrue(params.getLong("random_id") > 0)
                }
                "messages.read" -> assertEquals(80L, params.getLong("max_seq"))
                else -> error(method)
            }
            JSONObject()
        })
        api.send(session, 17, " text ")
        api.read(session, 17, 80)
    }
}
