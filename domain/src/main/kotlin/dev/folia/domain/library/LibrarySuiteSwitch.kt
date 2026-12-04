package dev.folia.domain.library

import dev.folia.domain.model.LibrarySuiteId
import dev.folia.domain.model.LibrarySuiteIndex
import dev.folia.domain.repository.LibrarySuiteRepository
import kotlinx.coroutines.flow.first

/**
 * 切换资料库界面（唯一入口，对应 sonnet `switchLibrarySuite`）。
 *
 * ## 这里是一处【允许的交互耦合】
 * 切 suite 时旧 suite 的转场计划必须清掉、当前浏览会话的焦点要写回，否则切换后画面残留
 * 或焦点错乱。这两个动作通过注入的 lambda 协作，**不 import 任何具体 suite**，
 * 因此是「编排层耦合」而非「suite 间耦合」（契约 11 号 §7.1）。
 *
 * @param flushSession 把当前会话（[sessionKey]）的临时状态写回持久层。
 * @param resetTransitions 各 suite 注册的转场清理（丢弃未用的转场计划）。
 */
class SwitchLibrarySuite(
    private val index: LibrarySuiteIndex,
    private val repository: LibrarySuiteRepository,
    private val flushSession: (sessionKey: String) -> Unit = {},
    private val resetTransitions: List<() -> Unit> = emptyList(),
) {
    suspend fun switch(sessionKey: String, target: LibrarySuiteId) {
        // 目标不在本构建里：什么都不做。
        if (!index.has(target)) return
        // 比较的是「实际生效」的 suite：画面不变不算一次选择。
        val active = index.resolveId(repository.selection.first())
        if (active == target) return

        flushSession(sessionKey)
        resetTransitions.forEach { it() }
        repository.select(target)
    }
}
