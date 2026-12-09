package com.kingzcheung.xime.settings

import com.kingzcheung.xime.keyboard.GestureAction
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Test
import java.io.File

/**
 * 九键数字键下滑兜底：custom 键级覆盖只写 tap 时会把内置 swipe_down 整体替换掉，
 * 该键就只剩点击（微信预设的 1 键即此情形），下滑应仍按「上屏键面数字」生效。
 */
class KeyboardT9SwipeDownTest {

    private fun binding(vararg actions: Pair<String, KeyAction?>): KeyBinding {
        val map = actions.toMap()
        return KeyBinding(
            tap = map["tap"],
            swipeDown = map["down"],
        )
    }

    @Test
    fun `未配置下滑时数字键兜底为上屏键面数字`() {
        val down = t9DigitSwipeDown("1", binding("tap" to KeyAction(action = GestureAction.COMMAND, value = "x")))
        assertEquals(GestureAction.COMMIT, down?.action)
        assertEquals("1", down?.value)
    }

    @Test
    fun `没有任何绑定配置时数字键仍可下滑`() {
        val down = t9DigitSwipeDown("8", null)
        assertEquals(GestureAction.COMMIT, down?.action)
        assertEquals("8", down?.value)
    }

    @Test
    fun `已配置下滑动作时原样使用`() {
        val configured = KeyAction(action = GestureAction.COMMIT, value = "9", label = "九")
        assertSame(configured, t9DigitSwipeDown("9", binding("down" to configured)))
    }

    @Test
    fun `显式 action none 不被兜底覆盖`() {
        val disabled = KeyAction(action = GestureAction.NONE)
        assertSame(disabled, t9DigitSwipeDown("3", binding("down" to disabled)))
    }

    @Test
    fun `非数字键不兜底`() {
        assertNull(t9DigitSwipeDown("space", null))
    }

    /** 微信预设给 1 键只写了 tap，合并后仍应能下滑上屏 1。 */
    @Test
    fun `微信预设的 1 键合并后保留下滑`() {
        val builtIn = File("src/main/assets/xime.yaml")
        val preset = File("src/main/assets/layout_presets/wetype.yaml")
        if (!builtIn.exists() || !preset.exists()) return // 非 app 模块工作目录时跳过
        val base = KeysConfigHelper.parseKeyboardYamlSection(builtIn.readText(), "t9")!!
        val override = KeysConfigHelper.parseKeyboardYamlSection(preset.readText(), "t9")!!
        val merged = mergeGestureMaps(base, override)
        val down = t9DigitSwipeDown("1", merged["1"])
        assertEquals(GestureAction.COMMIT, down?.action)
        assertEquals("1", down?.value)
    }
}
