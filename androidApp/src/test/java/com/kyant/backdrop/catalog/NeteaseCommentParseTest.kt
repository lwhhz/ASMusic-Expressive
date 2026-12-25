package com.kyant.backdrop.catalog

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class NeteaseCommentParseTest {
    @Test
    fun parsesFloorReplyPayloadWithTotalCount() {
        val body =
            JSONObject(
                """
                {
                  "code": 200,
                  "data": {
                    "totalCount": 2,
                    "comments": [
                      {
                        "commentId": 11,
                        "content": "第一条回复",
                        "time": 1700000000000,
                        "likedCount": 3,
                        "liked": true,
                        "user": {"nickname": "甲", "userId": 101}
                      },
                      {
                        "commentId": 12,
                        "content": "第二条回复",
                        "time": 1700000100000,
                        "likedCount": 0,
                        "user": {"nickname": "乙", "userId": 102},
                        "beReplied": [
                          {"content": "原评论", "user": {"nickname": "甲"}}
                        ]
                      }
                    ]
                  }
                }
                """.trimIndent(),
            )
        val page = parseCommentPage(body)
        assertNotNull(page)
        page!!
        assertEquals(2, page.total)
        assertEquals(2, page.comments.size)
        assertEquals("第一条回复", page.comments[0].content)
        assertTrue(page.comments[0].likedByMe)
        assertEquals(3, page.comments[0].liked)
        assertEquals("甲", page.comments[1].replyToUser)
        assertEquals("原评论", page.comments[1].replyToContent)
    }

    @Test
    fun emptyFloorSuccessIsAnEmptyPageNotAnError() {
        val body = JSONObject("""{"code":200,"data":{"totalCount":0,"comments":[]}}""")
        val page = parseCommentPage(body)
        assertNotNull(page)
        assertEquals(0, page!!.total)
        assertTrue(page.comments.isEmpty())
    }

    @Test
    fun removedEndpointReturnsNull() {
        val body = JSONObject("""{"code":404,"message":"接口未找到！"}""")
        assertNull(parseCommentPage(body))
    }

    @Test
    fun parsesShowFloorReplyCountFallback() {
        val body =
            JSONObject(
                """
                {
                  "code": 200,
                  "comments": [
                    {
                      "commentId": 21,
                      "content": "有楼中楼",
                      "user": {"nickname": "丙", "userId": 201},
                      "showFloorComment": {"replyCount": 5, "showReplyCount": true}
                    }
                  ],
                  "total": 1
                }
                """.trimIndent(),
            )
        val page = parseCommentPage(body)
        assertNotNull(page)
        assertEquals(5, page!!.comments.single().replyCount)
    }
}
