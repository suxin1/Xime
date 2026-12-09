package com.kingzcheung.xime.settings

import com.kingzcheung.xime.keyboard.GestureAction
import com.kingzcheung.xime.ui.keyboard.t9DigitTapRebinds
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test
import java.io.File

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

    /** 微信预设的 1 键：键面显示「分词」，点按保持内置分词/数字 1（只改 label 不算改绑）。 */
    @Test
    fun `微信预设的 1 键显示分词且不改绑点按`() {
        val builtIn = File("src/main/assets/xime.yaml")
        val preset = File("src/main/assets/layout_presets/wetype.yaml")
        if (!builtIn.exists() || !preset.exists()) return // 非 app 模块工作目录时跳过
        val base = KeysConfigHelper.parseKeyboardYamlSection(builtIn.readText(), "t9")!!
        val override = KeysConfigHelper.parseKeyboardYamlSection(preset.readText(), "t9")!!
        val merged = mergeGestureMaps(base, override)["1"]!!
        assertEquals("分词", merged.tap?.label)
        assertEquals("", merged.tap?.icon)
        assertFalse(t9DigitTapRebinds(merged.tap))
        // 下滑仍是直接上屏数字 1
        assertEquals(GestureAction.COMMIT, merged.swipeDown?.action)
        assertEquals("1", merged.swipeDown?.value)
    }
}
