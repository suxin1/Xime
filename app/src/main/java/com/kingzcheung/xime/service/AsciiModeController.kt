package com.kingzcheung.xime.service

import com.kingzcheung.xime.R

import com.kingzcheung.xime.i18n.tr

import android.view.inputmethod.EditorInfo
import com.kingzcheung.xime.rime.RimeEngine
import com.kingzcheung.xime.settings.SchemaManager
import com.kingzcheung.xime.settings.SettingsPreferences
import com.kingzcheung.xime.util.FileLogger
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * ascii（中/西文）模式唯一控制入口。
 *
 * 状态权威：rime 引擎的 ascii_mode option，语义为**会话级状态**——
 * 打开键盘默认沿用用户上次显式选择的模式（[SettingsPreferences.getLastAsciiMode]，
 * 从未选择过则为中文）；密码类输入框临时强制英文；纯英文方案保持英文。
 * 用户显式切换（[Reason.USER_TOGGLE]）成功后才写入偏好，是"下次弹出还是上次
 * 输入结束时那个模式"的唯一记录。
 *
 * 引擎 ascii 的三个写入场景（均收敛到本类）：
 * - [switchAscii]：切换（用户显式 / 面板同步，只有 USER_TOGGLE 持久化）
 * - [applyStartDecision]：新输入会话的确定性决策（用户偏好 / 密码框 / 方案默认）
 * - [restoreDefaultChoice]：会话结束归位（引擎回落中文，临时态不残留）
 */
internal class AsciiModeController(private val service: XimeInputMethodService) {

    /** 切换原因：USER_TOGGLE 会持久化用户选择，PANEL_SYNC 不持久化 */
    enum class Reason {
        /** 用户显式中英切换（主键盘切换键、菜单中西开关） */
        USER_TOGGLE,

        /** 面板上下文同步（进/出数字·符号面板、面板内中英键） */
        PANEL_SYNC,
    }

    /**
     * 切换引擎 ascii 模式（toggle 语义），完成后权威同步 uiState 与键盘布局。
     * 由 ImeKeyRouter 在 key-processing 线程调用：toggleAsciiMode 阻塞等待 rimeLock
     * （部署/维护持锁时排队，完成后自动切换），不静默失败、不阻塞主线程。
     * 返回 false 仅表示引擎不可用（session 创建失败）。
     */
    internal suspend fun switchAscii(reason: Reason): Boolean {
        val candState = service.candidateState.value
        val pendingEnglish = candState.pendingEnglishText
        FileLogger.i(
            XimeInputMethodService.TAG,
            "switchAscii[$reason]: start, pendingEnglish='${if (pendingEnglish.isEmpty()) "-" else pendingEnglish}', " +
                "isComposing=${candState.isComposing}, candidates=${candState.candidates.size}"
        )
        if (pendingEnglish.isNotEmpty()) {
            // 英文直接上屏模式：编码字符已逐字落盘，切模式只需结束本轮输入（清状态），
            // 不可再 commitText 否则会重复输出整个词。
            withContext(Dispatchers.Main) {
                service.candidateState.value = service.candidateState.value.copy(
                    pendingEnglishText = "",
                    associationCandidates = emptyList()
                )
            }
        } else if (candState.isComposing) {
            if (candState.candidates.isNotEmpty()) {
                service.keyRouter.selectCandidateAsync(0)
            } else {
                val input = candState.inputText
                if (input.isNotEmpty()) {
                    withContext(Dispatchers.Main) {
                        service.commitText(input)
                    }
                    service.rimeEngine.clearComposition()
                }
            }
        }
        val t0 = System.nanoTime()
        if (!service.rimeEngine.toggleAsciiMode()) {
            FileLogger.e(XimeInputMethodService.TAG, "switchAscii[$reason]: toggleAsciiMode FAILED (engine unavailable)")
            withContext(Dispatchers.Main) {
                android.widget.Toast.makeText(service, tr(R.string.s_shurufayinqingbukeyong_qingsha_73e8c), android.widget.Toast.LENGTH_SHORT).show()
            }
            return false
        }
        val ascii = service.rimeEngine.isAsciiMode()
        FileLogger.i(
            XimeInputMethodService.TAG,
            "switchAscii[$reason]: toggleAsciiMode ok, took ${(System.nanoTime() - t0) / 1_000_000}ms, rime ascii=$ascii"
        )
        // 只有用户显式切换才记偏好：面板同步（进/出数字·符号面板）不代表用户
        // 想要的中英模式，写进去会把「进面板时的临时英文」误当成用户选择。
        if (reason == Reason.USER_TOGGLE) {
            SettingsPreferences.setLastAsciiMode(service, ascii)
        }
        withContext(Dispatchers.Main) {
            // 显式同步 uiState.isAsciiMode（权威源 = rime 引擎状态），
            // 不依赖 updateUI 链路异步回写，避免键盘 UI 与 rime 状态脱钩。
            FileLogger.i(XimeInputMethodService.TAG, "switchAscii[$reason]: rime ascii=$ascii, ui before=${service.uiState.value.isAsciiMode}")
            service.uiState.value = service.uiState.value.copy(isAsciiMode = ascii)
            service.updateUI()
            // 主线程直接权威下发键盘布局切换（与 rime 状态一致），
            // 不依赖 Compose LaunchedEffect 侦测 uiState 后再异步 dispatch（部分机型调度延迟导致 UI 不更新）。
            val schemaId = service.rimeEngine.getCurrentSchema()
            service.keyboardViewModel.dispatch(
                com.kingzcheung.xime.ui.keyboard.KeyboardDispatchAction.AsciiModeChanged(ascii, schemaId)
            )
        }
        return true
    }

    /**
     * 当前方案是否声明默认英文（`ascii_mode reset: 1`，如内置纯英文方案）。
     * 这类方案在会话开始/结束时都必须保持英文，不能套用「默认中文」策略。
     */
    private fun schemaDefaultsToAscii(): Boolean {
        val schemaId = service.rimeEngine.getCurrentSchema()
        return schemaId.isNotEmpty() && SchemaManager.isAsciiDefaultSchema(service, schemaId)
    }

    /**
     * 切换方案后立即套用该方案的 ascii 默认值。
     *
     * 新会话由 [applyStartDecision] 处理；但用户在当前会话里从中文方案切到 english
     * 时也必须立刻进入英文键盘，不能等下一次 onStartInput。
     *
     * @param persist 用户主动切方案时传 true：方案的默认中英模式成为新的"用户选择"，
     *   否则下次会话会被上次遗留的偏好拉回原模式。部署后恢复方案（非用户操作）传 false。
     */
    internal fun applySchemaDefault(schemaId: String, persist: Boolean = false): Boolean {
        if (!RimeEngine.isInitialized()) return service.uiState.value.isAsciiMode
        val target = schemaId.isNotEmpty() &&
            SchemaManager.isAsciiDefaultSchema(service, schemaId)
        if (service.rimeEngine.isAsciiMode() != target) {
            service.rimeEngine.setOption("ascii_mode", target)
            FileLogger.i(
                XimeInputMethodService.TAG,
                "applySchemaDefault: schema=$schemaId, ascii ${!target} -> $target"
            )
        }
        if (persist) {
            SettingsPreferences.setLastAsciiMode(service, target)
        }
        return target
    }

    /**
     * 新输入会话的 ascii 决策。
     *
     * 优先级：密码类输入框强制英文 > 方案声明默认英文 > 用户上次显式选择
     * （[SettingsPreferences.getLastAsciiMode]，从未选择过为中文）。
     *
     * 前两者是"本次会话的硬约束"，只写引擎 option、不改用户偏好：从密码框
     * 出来或离开纯英文方案后，仍按用户自己选的模式走。
     */
    internal fun applyStartDecision(attribute: EditorInfo?): Boolean {
        if (!RimeEngine.isInitialized()) return service.uiState.value.isAsciiMode
        val password = EditorInfoClassifier.isPasswordEditor(attribute)
        val schemaAscii = schemaDefaultsToAscii()
        val preferred = SettingsPreferences.getLastAsciiMode(service)
        val target = resolveStartAscii(password, schemaAscii, preferred)
        if (service.rimeEngine.isAsciiMode() != target) {
            service.rimeEngine.setOption("ascii_mode", target)
            FileLogger.i(
                XimeInputMethodService.TAG,
                "applyStartDecision: ascii ${!target} -> $target " +
                    "(password=$password, schemaAscii=$schemaAscii, preferred=$preferred)"
            )
        }
        return target
    }

    /**
     * 会话结束归位：引擎 ascii 回落到方案默认值（普通方案为中文，纯英文方案为英文）。
     * 面板同步/密码框/用户显式切换产生的英文态均为会话级，不跨会话残留。
     */
    internal fun restoreDefaultChoice() {
        if (!RimeEngine.isInitialized()) return
        val target = schemaDefaultsToAscii()
        if (service.rimeEngine.isAsciiMode() != target) {
            service.rimeEngine.setOption("ascii_mode", target)
            FileLogger.i(XimeInputMethodService.TAG, "restoreDefaultChoice: ascii ${!target} -> $target")
        }
    }
}
