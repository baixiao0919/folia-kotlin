package dev.folia.domain.repository

import dev.folia.domain.model.LibrarySuiteId
import kotlinx.coroutines.flow.Flow

/**
 * 资料库界面选择的持久化契约（对应 sonnet `useLibrarySuiteStore` + `library_suite` 键）。
 *
 * UI 只认这个接口，不关心存储实现；换存储只改 DI 组装点（03 号文档）。
 * 读到的值可能在本构建里不可用，**必须**经 `LibrarySuiteIndex.resolveId` 解析后再展示。
 */
interface LibrarySuiteRepository {
    /** 用户的选择（可能不可用）。 */
    val selection: Flow<LibrarySuiteId>

    /** 用户主动选择：写入持久化。只由切换入口 [dev.folia.domain.library.SwitchLibrarySuite] 调用。 */
    suspend fun select(id: LibrarySuiteId)
}
