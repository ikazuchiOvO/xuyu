package com.xuyu.chat.core

import com.xuyu.chat.model.CardParseException
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.nio.charset.StandardCharsets
import java.util.Base64
import java.util.zip.DeflaterOutputStream
import java.util.zip.GZIPOutputStream

class CardParserTest {

    private fun sampleV2Data(): JSONObject = JSONObject(
        """
        {
          "name": "测试角色",
          "description": "一位住在灯塔旁的守夜人。",
          "personality": "安静、可靠",
          "scenario": "暴风雨夜，灯塔的灯忽然灭了。",
          "first_mes": "“你来得正好，帮我扶一下梯子。”",
          "alternate_greetings": ["备选开场白 A", "备选开场白 B"],
          "mes_example": "<START>\n{{user}}: 你好\n{{char}}: 欢迎。",
          "system_prompt": "保持简短。",
          "post_history_instructions": "不要替{{user}}行动。",
          "creator_notes": "一个测试角色",
          "creator": "tester",
          "character_version": "1.2",
          "tags": ["测试", "灯塔"],
          "character_book": {
            "entries": [
              {
                "keys": ["灯塔", "灯"],
                "content": "灯塔每十二秒转一圈。",
                "enabled": true,
                "insertion_order": 50,
                "comment": "灯塔设定",
                "extensions": {"position": 1, "depth": 4}
              },
              {
                "keys": ["钥匙"],
                "secondary_keys": ["抽屉"],
                "content": "备用钥匙在抽屉里。",
                "selective": true,
                "constant": false,
                "position": "after_char"
              },
              {
                "keys": [],
                "content": "海风很大。",
                "constant": true,
                "extensions": {"position": 4, "depth": 2}
              }
            ]
          }
        }
        """.trimIndent()
    )

    private fun v2CardJson(): String = JSONObject().apply {
        put("spec", "chara_card_v2")
        put("spec_version", "2.0")
        put("data", sampleV2Data())
    }.toString()

    private fun pngChunk(type: String, data: ByteArray): ByteArray {
        val out = ByteArrayOutputStream()
        val len = data.size
        out.write(byteArrayOf((len ushr 24).toByte(), (len ushr 16).toByte(), (len ushr 8).toByte(), len.toByte()))
        out.write(type.toByteArray(StandardCharsets.US_ASCII))
        out.write(data)
        out.write(byteArrayOf(0, 0, 0, 0)) // CRC is not validated by the parser
        return out.toByteArray()
    }

    private fun buildPng(vararg chunks: Pair<String, ByteArray>): ByteArray {
        val out = ByteArrayOutputStream()
        out.write(byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A))
        out.write(pngChunk("IHDR", ByteArray(13)))
        chunks.forEach { out.write(pngChunk(it.first, it.second)) }
        out.write(pngChunk("IEND", ByteArray(0)))
        return out.toByteArray()
    }

    private fun textChunk(keyword: String, text: String): ByteArray {
        val out = ByteArrayOutputStream()
        out.write(keyword.toByteArray(StandardCharsets.ISO_8859_1))
        out.write(0)
        out.write(text.toByteArray(StandardCharsets.ISO_8859_1))
        return out.toByteArray()
    }

    private fun ztxtChunk(keyword: String, text: String): ByteArray {
        val out = ByteArrayOutputStream()
        out.write(keyword.toByteArray(StandardCharsets.ISO_8859_1))
        out.write(0)
        out.write(0) // compression method: deflate
        val def = DeflaterOutputStream(out)
        def.write(text.toByteArray(StandardCharsets.UTF_8))
        def.close()
        return out.toByteArray()
    }

    private fun itxtChunk(keyword: String, text: String, compress: Boolean): ByteArray {
        val out = ByteArrayOutputStream()
        out.write(keyword.toByteArray(StandardCharsets.ISO_8859_1))
        out.write(0)
        out.write(if (compress) 1 else 0) // compression flag
        out.write(0) // compression method
        out.write(0) // empty language tag + terminator
        out.write(0) // empty translated keyword + terminator
        val bytes = text.toByteArray(StandardCharsets.UTF_8)
        if (compress) {
            val gz = GZIPOutputStream(out)
            gz.write(bytes)
            gz.close()
        } else {
            out.write(bytes)
        }
        return out.toByteArray()
    }

    @Test
    fun parsesV2CardFromPngTextChunk() {
        val b64 = Base64.getEncoder().encodeToString(v2CardJson().toByteArray(StandardCharsets.UTF_8))
        val png = buildPng("tEXt" to textChunk("chara", b64))
        val parsed = CardParser.parse("lighthouse.png", png)
        val c = parsed.character
        assertEquals("测试角色", c.name)
        assertEquals("一位住在灯塔旁的守夜人。", c.description)
        assertEquals("安静、可靠", c.personality)
        assertEquals(listOf("备选开场白 A", "备选开场白 B"), c.alternateGreetings)
        assertEquals(listOf("测试", "灯塔"), c.tags)
        assertEquals("tester", c.creator)
        assertEquals("chara_card_v2", c.spec)
        assertEquals(3, c.book.size)
        assertNotNull(parsed.avatarBytes)
        assertTrue(CardParser.isPng(parsed.avatarBytes!!))
        val book = c.book.sortedBy { it.order }
        assertEquals("灯塔设定", book[0].comment)
        assertEquals(50, book[0].order)
        assertEquals(1, book[0].position)
        val selective = c.book.first { it.content.contains("备用钥匙") }
        assertTrue(selective.selective)
        assertEquals(listOf("钥匙"), selective.keys)
        assertEquals(listOf("抽屉"), selective.secondaryKeys)
        val constant = c.book.first { it.constant }
        assertEquals(4, constant.position)
        assertEquals(2, constant.depth)
    }

    @Test
    fun parsesPngWithItxtCompressedAndZtxt() {
        val b64 = Base64.getEncoder().encodeToString(v2CardJson().toByteArray(StandardCharsets.UTF_8))
        val png1 = buildPng("iTXt" to itxtChunk("chara", b64, compress = false))
        assertEquals("测试角色", CardParser.parse("a.png", png1).character.name)
        val png2 = buildPng("iTXt" to itxtChunk("chara", b64, compress = true))
        assertEquals("测试角色", CardParser.parse("b.png", png2).character.name)
        val png3 = buildPng("zTXt" to ztxtChunk("chara", b64))
        assertEquals("测试角色", CardParser.parse("c.png", png3).character.name)
    }

    @Test
    fun prefersCcv3OverChara() {
        val v2 = Base64.getEncoder().encodeToString(v2CardJson().toByteArray(StandardCharsets.UTF_8))
        val v3Json = JSONObject().apply {
            put("spec", "chara_card_v3")
            put("spec_version", "3.0")
            put("data", sampleV2Data().put("name", "V3 角色").put("nickname", "小V"))
        }.toString()
        val v3 = Base64.getEncoder().encodeToString(v3Json.toByteArray(StandardCharsets.UTF_8))
        val png = buildPng("tEXt" to textChunk("chara", v2), "tEXt" to textChunk("ccv3", v3))
        val parsed = CardParser.parse("v3.png", png)
        assertEquals("V3 角色", parsed.character.name)
        assertEquals("chara_card_v3", parsed.character.spec)
    }

    @Test
    fun parsesPlainJsonAndV1Card() {
        val v1 = JSONObject().apply {
            put("name", "旧版角色")
            put("description", "来自 V1 的设定")
            put("first_mes", "你好")
        }.toString()
        val c = CardParser.parse("old.json", v1.toByteArray()).character
        assertEquals("旧版角色", c.name)
        assertEquals("来自 V1 的设定", c.description)
        assertEquals("chara_card_v1", c.spec)
    }

    @Test
    fun parsesDataUriAvatarFromJson() {
        val tinyPng = buildPng()
        val dataUri = "data:image/png;base64," + Base64.getEncoder().encodeToString(tinyPng)
        val json = sampleV2Data().put("avatar", dataUri).toString()
        val parsed = CardParser.parse("avatar.json", json.toByteArray())
        assertNotNull(parsed.avatarBytes)
        assertTrue(CardParser.isPng(parsed.avatarBytes!!))
    }

    @Test
    fun rejectsPngWithoutCardAndInvalidJson() {
        try {
            CardParser.parse("plain.png", buildPng())
            fail("expected CardParseException")
        } catch (e: CardParseException) {
            assertTrue(e.message!!.contains("角色卡"))
        }
        try {
            CardParser.parse("bad.json", "{not json".toByteArray())
            fail("expected CardParseException")
        } catch (_: CardParseException) {
        }
        try {
            CardParser.parse("empty.json", "{}".toByteArray())
            fail("expected CardParseException")
        } catch (_: CardParseException) {
        }
    }

    @Test
    fun exportJsonRoundTrips() {
        val b64 = Base64.getEncoder().encodeToString(v2CardJson().toByteArray(StandardCharsets.UTF_8))
        val original = CardParser.parse("lighthouse.png", buildPng("tEXt" to textChunk("chara", b64))).character
        val exported = CardParser.exportJson(original)
        val reimported = CardParser.parseJson(exported, "export.json").character
        assertEquals(original.name, reimported.name)
        assertEquals(original.description, reimported.description)
        assertEquals(original.alternateGreetings, reimported.alternateGreetings)
        assertEquals(original.tags, reimported.tags)
        assertEquals(original.book.size, reimported.book.size)
        assertEquals(original.book.map { it.content }.toSet(), reimported.book.map { it.content }.toSet())
        assertEquals(original.postHistoryInstructions, reimported.postHistoryInstructions)
    }

    @Test
    fun parsesGeneratedSampleCards() {
        val dir = java.io.File("../../samples")
        org.junit.Assume.assumeTrue(dir.isDirectory)
        val suwan = CardParser.parse("苏晚.png", java.io.File(dir, "苏晚.png").readBytes()).character
        assertEquals("苏晚", suwan.name)
        assertEquals(3, 1 + suwan.alternateGreetings.size)
        assertEquals(4, suwan.book.size)
        val powerCut = suwan.book.first { it.comment == "停电夜" }
        assertEquals(2, powerCut.depth)
        assertTrue(powerCut.selective && powerCut.secondaryKeys.contains("保险丝") && powerCut.position >= 2)
        val nova = CardParser.parse("NOVA.png", java.io.File(dir, "NOVA.png").readBytes()).character
        assertEquals("NOVA", nova.name)
        assertEquals(2, 1 + nova.alternateGreetings.size)
        assertEquals(4, nova.book.size)
        assertTrue(nova.book.any { it.selective && it.secondaryKeys.contains("授权") })
    }
}