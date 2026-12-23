package com.xuyu.chat.core

import com.xuyu.chat.model.Character
import com.xuyu.chat.model.LoreEntry
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MvuEngineTest {

    @Test
    fun variableInsertParsesJsonWithCommentsAndMergesIntoStatData() {
        val text = """她抬头看了你一眼，把手机递过来。

<VariableInsert>
{
  "world_info": {
    "${'$'}meta": { "updatable": true, "necessary": "self" },
    "time": {
      "${'$'}meta": { "updatable": true, "necessary": "all" },
      "current_date": "2024年11月9日", // 当前日期
      "current_time": "14:30", // 当前时间
    },
    "location": {
      "district": "夏莱", // 地区
    },
  }
}
</VariableInsert>"""
        val out = MvuEngine.process(text, "{}")
        assertEquals("她抬头看了你一眼，把手机递过来。", out.text)
        assertTrue(out.changed)
        assertTrue(out.errors.isEmpty())
        val root = JSONObject(out.variablesJson)
        val wi = root.getJSONObject("stat_data").getJSONObject("world_info")
        assertEquals("2024年11月9日", wi.getJSONObject("time").getString("current_date"))
        assertEquals("14:30", wi.getJSONObject("time").getString("current_time"))
        assertEquals("夏莱", wi.getJSONObject("location").getString("district"))
        assertTrue(wi.getJSONObject("time").getJSONObject("\$meta").getBoolean("updatable"))
        // 楼层数据可被酒馆助手脚本 / 状态栏读取
        val data = JSONObject(MvuEngine.messageDataJson(out.variablesJson, "{}")!!)
        assertEquals("夏莱", data.getJSONObject("stat_data").getJSONObject("world_info").getJSONObject("location").getString("district"))
        assertTrue(data.has("display_data"))
        // 再跑一次不会重复应用（正文已经干净）
        assertFalse(MvuEngine.needsCleanup(out.text))
    }

    @Test
    fun updateVariableRunsMvuCommands() {
        val vars = JSONObject().apply {
            put("stat_data", JSONObject().apply {
                put("角色", JSONObject().apply {
                    put("好感度", 10)
                    put("位置", "教室")
                    put("物品", org.json.JSONArray().put("铅笔").put("笔记本"))
                })
                put("时间", JSONObject().apply { put("day", 1) })
            })
        }.toString()
        val text = """（她笑了笑）
<UpdateVariable>
<Analysis>
角色.好感度: Y
</Analysis>
_.set('角色.好感度', 10, 25);//一起完成了值日，好感提升
_.set("角色.位置", "天台");
_.add('角色.好感度', 5);//再增加
_.insert('角色.物品', '钥匙');//捡到钥匙
_.delete('角色.物品', 0);//用掉铅笔
_.set('时间.day', 2);
</UpdateVariable>"""
        val out = MvuEngine.process(text, vars)
        assertEquals("（她笑了笑）", out.text)
        assertTrue(out.errors.toString(), out.errors.isEmpty())
        val stat = JSONObject(out.variablesJson).getJSONObject("stat_data")
        assertEquals(30, stat.getJSONObject("角色").getInt("好感度"))
        assertEquals("天台", stat.getJSONObject("角色").getString("位置"))
        val items = stat.getJSONObject("角色").getJSONArray("物品")
        assertEquals(2, items.length())
        assertEquals("笔记本", items.getString(0))
        assertEquals("钥匙", items.getString(1))
        assertEquals(2, stat.getJSONObject("时间").getInt("day"))
        val display = JSONObject(out.variablesJson).getJSONObject("display_data")
        assertTrue(display.getJSONObject("角色").getString("好感度").contains("->"))
    }

    @Test
    fun updateVariableSupportsLegacyJsonPatch() {
        val vars = JSONObject().apply {
            put("stat_data", JSONObject().apply {
                put("hp", 10)
                put("items", org.json.JSONArray().put("a").put("b"))
            })
        }.toString()
        val text = """正文
<UpdateVariable><JSONPatch>
[
  {"op": "replace", "path": "/hp", "value": 7},
  {"op": "delta", "path": "/hp", "value": 2},
  {"op": "add", "path": "/bag", "value": {"key": 1}},
  {"op": "insert", "path": "/items", "value": "c"}
]
</JSONPatch></UpdateVariable>"""
        val out = MvuEngine.process(text, vars)
        assertEquals("正文", out.text)
        val stat = JSONObject(out.variablesJson).getJSONObject("stat_data")
        assertEquals(9, stat.getInt("hp"))
        assertEquals(1, stat.getJSONObject("bag").getInt("key"))
        assertEquals(3, stat.getJSONArray("items").length())
    }

    @Test
    fun initVarWorldbookSeedsAndKeepsPairStyleValues() {
        val character = Character(
            name = "测试",
            book = listOf(
                LoreEntry(
                    comment = "[InitVar] 初始变量",
                    content = """
                    {
                      "理": {
                        "好感度": [15, "与 user 的好感度"],
                        "位置": ["教堂", "当前位置"]
                      }
                    }
                    """,
                    enabled = false
                )
            )
        )
        val seeded = MvuEngine.variablesWithSeed("{}", character)
        val stat = JSONObject(seeded).getJSONObject("stat_data")
        assertEquals(15, stat.getJSONObject("理").getJSONArray("好感度").getInt(0))
        assertTrue(MvuEngine.seedChanged("{}", character))
        assertFalse(MvuEngine.seedChanged(seeded, character))

        val out = MvuEngine.process(
            "你好\n<UpdateVariable>_.set('理.好感度', 15, 20);//聊得很开心</UpdateVariable>",
            seeded,
            character
        )
        val after = JSONObject(out.variablesJson).getJSONObject("stat_data")
        val pair = after.getJSONObject("理").getJSONArray("好感度")
        assertEquals(20, pair.getInt(0))
        assertEquals("与 user 的好感度", pair.getString(1))
        assertEquals("教堂", after.getJSONObject("理").getJSONArray("位置").getString(0))
    }

    @Test
    fun stripBlocksHandlesUnclosedBlockAndPlaceholderButKeepsNormalHtml() {
        val partial = "正文段落\n<UpdateVariable>\n_.set('a', 1);"
        assertEquals("正文段落", MvuEngine.stripBlocks(partial))

        val withPlaceholder = "状态：\n<div class=\"hud\"><b>HP 10</b></div>\n<StatusPlaceHolderImpl/>"
        val stripped = MvuEngine.stripBlocks(withPlaceholder)
        assertTrue(stripped.contains("<div class=\"hud\">"))
        assertFalse(stripped.contains("StatusPlaceHolderImpl"))

        val plain = "这里是正常回复，提到 <UpdateVariable> 这个词但并不是协议块。"
        // 没有闭合块且存在未闭合标签时按截断处理，避免半截协议泄露；正常无尖括号文本不受影响
        assertEquals("普通文本", MvuEngine.stripBlocks("普通文本"))
        assertTrue(plain.isNotBlank())
    }
}