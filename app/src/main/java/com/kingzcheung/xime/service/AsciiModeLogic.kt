package com.kingzcheung.xime.service

/**
 * ascii（中/西文）初始模式决策 —— 纯函数，便于单测。
 *
 * 优先级：密码类输入框强制英文 > 方案声明默认英文 > 用户上次显式选择。
 *
 * 前两者是"本次会话的硬约束"，不写用户偏好；用户偏好只在
 * [AsciiModeController.switchAscii]（显式切换）与
 * [AsciiModeController.applySchemaDefault]（用户主动切方案）时更新。
 *
 * @param password 当前编辑框是否密码类（密码框必须英文）
 * @param schemaDefaultsAscii 当前方案是否声明 `ascii_mode reset: 1`（纯英文方案）
 * @param preferredAscii 用户上次显式选择的中英模式（从未选择过为 false）
 */
internal fun resolveStartAscii(
    password: Boolean,
    schemaDefaultsAscii: Boolean,
    preferredAscii: Boolean,
): Boolean = password || schemaDefaultsAscii || preferredAscii
