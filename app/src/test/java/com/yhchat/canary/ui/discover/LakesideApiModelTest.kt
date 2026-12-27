package com.yhchat.canary.ui.discover

import com.google.gson.Gson
import com.yhchat.canary.data.api.LakesideListRequest
import com.yhchat.canary.data.api.LakesideListResponse
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LakesideApiModelTest {
    @Test
    fun listRequestMatchesTheLakesideCursorApiShape() {
        val json = Gson().toJson(LakesideListRequest(tab = 1, cursor = "next", size = 20))
        val decoded = Gson().fromJson(json, Map::class.java)

        assertEquals(1.0, decoded["tab"])
        assertEquals("next", decoded["cursor"])
        assertEquals(20.0, decoded["size"])
        assertEquals(false, decoded["excludeCommunity"])
    }

    @Test
    fun parsesMixedFeedCardsAndOptionalGroupAndBoardFields() {
        val json = """
            {
              "code": 1,
              "msg": "success",
              "data": {
                "hasMore": false,
                "nextCursor": "",
                "list": [{
                  "id": "42",
                  "type": 4,
                  "mine": false,
                  "publishTime": 1798384513,
                  "sourceId": null,
                  "publisher": {"userId":"5197892","nickname":"作者","avatarUrl":"https://example.test/user.png"},
                  "content": {
                    "name":"ErisPulse",
                    "introduction":"异步优先框架",
                    "groupId":"635409929",
                    "icon":"https://example.test/icon.png",
                    "banner":"https://example.test/banner.png",
                    "screenshots":[]
                  },
                  "group": {"chatId":"635409929","nickname":"开发群","headcount":140},
                  "board": {"id":841,"name":"ErisPulse","memberNum":17,"postNum":15}
                }]
              }
            }
        """.trimIndent()

        val response = Gson().fromJson(json, LakesideListResponse::class.java)
        val page = requireNotNull(response.data)
        val card = page.list.single()

        assertEquals(1, response.code)
        assertFalse(page.hasMore)
        assertEquals("42", card.id)
        assertEquals(4, card.type)
        assertNull(card.sourceId)
        assertEquals("ErisPulse", card.content?.name)
        assertEquals("635409929", card.content?.groupId)
        assertEquals(140, card.group?.headcount)
        assertEquals(841L, card.board?.id)
        assertEquals("作者", card.publisher?.nickname)
        assertTrue(card.content?.screenshots?.isEmpty() == true)
    }
}
