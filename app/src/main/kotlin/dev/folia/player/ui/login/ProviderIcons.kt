package dev.folia.player.ui.login

import androidx.annotation.DrawableRes
import dev.folia.player.R

/** 平台本尊图标（与 sonnet `src/assets/providers` 同一套图）；没有图的平台返回 null，退回字 + 色块。 */
@DrawableRes
fun providerIconRes(providerId: String): Int? = when (providerId) {
    "kugou" -> R.drawable.ic_provider_kugou
    "netease" -> R.drawable.ic_provider_netease
    "qq" -> R.drawable.ic_provider_qqmusic
    "bodian" -> R.drawable.ic_provider_bodian
    "feiniu" -> R.drawable.ic_provider_feiniu
    "lx", "lxmusic" -> R.drawable.ic_provider_lxmusic
    else -> null
}