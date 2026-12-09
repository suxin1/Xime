package com.kingzcheung.xime.settings

import com.kingzcheung.xime.keyboard.GestureAction
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * `@` 前缀只在图标名登记表内才表示图标。
 *
 * 历史行为把所有 `@xxx` 都当图标并把 label 清空，导致微信预设的 `label: "@#"` 变成空字符串、
 * 键面回落成「分词」；未登记的写法必须按字面文本显示。
 */
class KeyIconLabelTest {

    private fun t9Keys(body: String): Map<String, KeyBinding> {
        val keysBlock = body.trimIndent().lines()
            .joinToString("\n") { if (it.isEmpty()) it else "      $it" }
        return KeysConfigHelper.parseKeyboardYamlSection(
            "keyboard:\n  t9:\n    keys:\n$keysBlock\n",
            "t9",
        )!!
    }

    @Test
    fun `未登记的图标名按字面文本显示`() {
        val keys = t9Keys(
            """
                    "1":
                      tap: { label: "@#", action: command, value: mode_change_common_symbol }
            """.trimIndent()
        )
        val tap = keys["1"]?.tap
        assertEquals("@#", tap?.label)
        assertEquals("", tap?.icon)
        assertEquals(GestureAction.COMMAND, tap?.action)
    }

    @Test
    fun `登记的图标名仍按图标处理`() {
        val keys = t9Keys(
            """
                    earth:
                      tap: { label: "@language" }
            """.trimIndent()
        )
        val tap = keys["earth"]?.tap
        assertEquals("", tap?.label)
        assertEquals("language", tap?.icon)
    }

    @Test
    fun `icon 字段只接受登记过的名字`() {
        val keys = t9Keys(
            """
                    a:
                      tap: { icon: "@mic" }
                    b:
                      tap: { icon: "@#" }
            """.trimIndent()
        )
        assertEquals("mic", keys["a"]?.tap?.icon)
        assertEquals("", keys["b"]?.tap?.icon)
    }

    @Test
    fun `字符串简写里未登记的 @ 值保持字面`() {
        val keys = t9Keys(
            """
                    x:
                      swipe_down: "@"
            """.trimIndent()
        )
        assertEquals("@", keys["x"]?.swipeDown?.label)
        assertEquals("", keys["x"]?.swipeDown?.icon)
    }
}
