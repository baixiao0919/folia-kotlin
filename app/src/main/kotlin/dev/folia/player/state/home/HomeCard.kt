package dev.folia.player.state.home

/**
 * 首页卡片视图模型 —— 对齐 PC `Grid3DSliderItem`（Grid3DSlider.tsx:14-22）。
 *
 * 卡片是「集合」的入口：一张卡代表一组歌（歌单 / 文件夹 / 专辑 / 歌手），
 * [trackIds] 指向曲库里的曲目，点开集合页按它还原真实曲目列表。
 */
data class HomeCard(
    val id: String,
    val name: String,
    val type: HomeCardType,
    val trackIds: List<String>,
    val trackCount: Int,
    /** 卡片第二行（PC getGrid3DSliderSecondaryText）：专辑卡=歌手、文件夹卡=路径、歌单卡=摘要。 */
    val description: String = "",
    /** 封面来源专辑（-1 = 无封面，显示占位唱片图标，对齐 PC 无 coverUrl 分支）。 */
    val coverAlbumId: Long = -1,
    /** 虚拟卡（PC isVirtual）：「全部歌曲」不是真实文件夹，批量操作不按它删。 */
    val isVirtual: Boolean = false,
    /**
     * 线上歌单卡：登录哪家就挂哪家的卡，`trackIds` 在这类卡上是空的（曲目要去平台读）。
     * 平台 id（kugou / netease / qq / bodian / feiniu）。
     */
    val onlineProvider: String? = null,
    /** 线上歌单在该平台的 id。 */
    val onlinePlaylistId: String? = null,
    /** 线上卡片的封面地址（本地卡为 null，仍按 [coverAlbumId] 取）。 */
    val coverUrl: String? = null,
)

enum class HomeCardType { ALL_SONGS, FOLDER, ALBUM, ARTIST, PLAYLIST }

/** 首页一级页签（对齐 PC homeGroups：在线音源判定不适用，本地库保留 Folia + 本地）。 */
enum class HomeTab(val label: String) {
    FOLIA("Folia"),
    LOCAL("本地"),
}

/**
 * 本地页签的三个 section（PC localHomeModel.ts:232-234）：
 * 文件夹（含虚拟「全部歌曲」卡）/ 专辑 / 歌手。
 */
enum class LocalSection(val key: String, val label: String, val emptyMessage: String) {
    FOLDERS("folders", "文件夹", "未找到文件夹"),
    ALBUMS("albums", "专辑", "未找到专辑"),
    ARTISTS("artists", "歌手", "未找到艺术家"),
}

/** 首页内容快照（03 号文档：状态可穷尽，禁止 boolean 拼状态）。 */
sealed interface HomeContent {
    data object Loading : HomeContent
    data object Empty : HomeContent
    data class Ready(
        val foliaCards: List<HomeCard>,
        val folders: List<HomeCard>,
        val albums: List<HomeCard>,
        val artists: List<HomeCard>,
    ) : HomeContent
}
