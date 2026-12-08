package com.kingzcheung.xime.service

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * ascii 初始模式决策。
 *
 * 背景：用户切英文后关闭应用，下次唤醒会退回中文（键盘是九键），
 * 根因是 [AsciiModeController.applyStartDecision] 原来恒按「默认中文」决策，
 * 不读用户上次的选择。修复后用户显式切换的英文态跨会话保持。
 */
class AsciiModeLogicTest {

    @Test
    fun `用户上次切到英文 下次会话仍是英文`() {
        assertTrue(
            resolveStartAscii(
                password = false,
                schemaDefaultsAscii = false,
                preferredAscii = true,
            )
        )
    }

    @Test
    fun `用户上次切到中文 下次会话仍是中文`() {
        assertFalse(
            resolveStartAscii(
                password = false,
                schemaDefaultsAscii = false,
                preferredAscii = false,
            )
        )
    }

    @Test
    fun `密码框强制英文 即使用户偏好中文`() {
        assertTrue(
            resolveStartAscii(
                password = true,
                schemaDefaultsAscii = false,
                preferredAscii = false,
            )
        )
    }

    @Test
    fun `纯英文方案保持英文 即使用户偏好中文`() {
        assertTrue(
            resolveStartAscii(
                password = false,
                schemaDefaultsAscii = true,
                preferredAscii = false,
            )
        )
    }

    @Test
    fun `无任何约束时默认中文`() {
        assertFalse(
            resolveStartAscii(
                password = false,
                schemaDefaultsAscii = false,
                preferredAscii = false,
            )
        )
    }
}
