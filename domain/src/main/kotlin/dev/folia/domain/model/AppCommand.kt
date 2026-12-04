package dev.folia.domain.model

/**
 * 命令面板（契约 01 号「弹层体系 · command-palette」）的纯数据部分。
 *
 * sonnet 有 150 条命令，其中大量依赖桌面菜单、在线音源、AI、OBS 等本构建没有的能力。
 * 这里只登记**真的有 handler**的命令：声明了却做不到，等于对用户说谎（sonnet 自己在
 * 文档里也强调这一点）。命令目录由 UI 组装，本文件只管"长什么样、怎么搜"。
 */
data class AppCommand(
    /** 稳定 id：命令面板的 key、将来做快捷键绑定也用它。 */
    val id: String,
    /** 主标题（列表第一行）。 */
    val title: String,
    /** 分组（列表小标题）。 */
    val section: String,
    /** 第二行说明：写清楚"会发生什么"，不放广告词。 */
    val detail: String = "",
    /** 额外的搜索词：同义词、英文名、设置键名。 */
    val keywords: List<String> = emptyList(),
)

/**
 * 命令搜索：按空格拆词，每个词都必须在标题 / 说明 / 分组 / 关键词里出现过。
 *
 * 打分只用于排序，不用于过滤——排序错了顶多是"没那么顺手"，过滤错了会让人以为命令不存在。
 */
object CommandSearch {

    private const val SCORE_TITLE_PREFIX = 120
    private const val SCORE_TITLE_CONTAINS = 80
    private const val SCORE_KEYWORD_PREFIX = 60
    private const val SCORE_KEYWORD_CONTAINS = 45
    private const val SCORE_SECTION = 30
    private const val SCORE_DETAIL = 20

    /** 过滤 + 排序；空查询按原顺序返回全部。 */
    fun filter(commands: List<AppCommand>, query: String): List<AppCommand> {
        val tokens = query.trim().lowercase().split(Regex("\\s+")).filter { it.isNotEmpty() }
        if (tokens.isEmpty()) return commands
        return commands
            .mapNotNull { command ->
                val score = score(command, tokens)
                if (score > 0) command to score else null
            }
            .sortedByDescending { it.second }
            .map { it.first }
    }

    /** 每个词都要命中；返回总分，0 表示不匹配。 */
    fun score(command: AppCommand, tokens: List<String>): Int {
        if (tokens.isEmpty()) return 1
        var total = 0
        for (token in tokens) {
            val s = scoreToken(command, token)
            if (s <= 0) return 0
            total += s
        }
        return total
    }

    private fun scoreToken(command: AppCommand, token: String): Int {
        val title = command.title.lowercase()
        if (title.startsWith(token)) return SCORE_TITLE_PREFIX
        if (title.contains(token)) return SCORE_TITLE_CONTAINS
        var best = 0
        for (keyword in command.keywords) {
            val k = keyword.lowercase()
            if (k.startsWith(token)) best = maxOf(best, SCORE_KEYWORD_PREFIX)
            else if (k.contains(token)) best = maxOf(best, SCORE_KEYWORD_CONTAINS)
        }
        if (best > 0) return best
        if (command.section.lowercase().contains(token)) return SCORE_SECTION
        if (command.detail.lowercase().contains(token)) return SCORE_DETAIL
        return 0
    }
}
