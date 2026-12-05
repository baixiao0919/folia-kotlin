package dev.folia.player.ui.login

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.folia.domain.login.RowStatus
import dev.folia.player.ui.theme.FoliaTheme
import dev.folia.player.ui.theme.FoliaType

/**
 * 设置里的「账号与登录」页：六个平台各一行，点「管理」打开登录窗口。
 *
 * 和 sonnet 一样，这一页只读账号状态：登录动作全部在窗口里完成，
 * 这样返回键、遮罩点击、动画都只有一个入口。
 */
@Composable
fun AccountSection(
    onOpenLogin: (String) -> Unit,
    modifier: Modifier = Modifier,
    viewModel: LoginViewModel = hiltViewModel(),
) {
    val accounts by viewModel.accounts.collectAsStateWithLifecycle()
    val providers = viewModel.providers()
    val colors = FoliaTheme.colors

    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            "登录后，搜索与播放会用各平台自己的账号；洛雪不需要登录。",
            color = colors.textTertiary,
            fontSize = FoliaType.hint,
            lineHeight = FoliaType.hintLineHeight,
        )
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(colors.card),
        ) {
            Column {
                providers.forEachIndexed { index, provider ->
                    val account = accounts.firstOrNull { it.providerId == provider.id }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(56.dp)
                            .pointerInput(provider.id) { detectTapGestures { onOpenLogin(provider.id) } }
                            .padding(horizontal = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(
                            modifier = Modifier.size(30.dp).clip(CircleShape).background(Color(provider.markColor.toInt())),
                            contentAlignment = Alignment.Center,
                        ) {
                            val icon = providerIconRes(provider.id)
                            if (icon != null) {
                                androidx.compose.foundation.Image(
                                    painter = androidx.compose.ui.res.painterResource(icon),
                                    contentDescription = provider.displayName,
                                    contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                                    modifier = Modifier.matchParentSize().clip(CircleShape),
                                )
                            } else {
                                Text(provider.letter, color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                        Spacer(Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(provider.displayName, color = colors.onSurface, fontSize = FoliaType.row)
                            Text(
                                when (account?.status) {
                                    RowStatus.SIGNED_IN -> account.user?.nickname ?: "已登录"
                                    RowStatus.RAN_OUT -> "登录失效，需要重新登录"
                                    RowStatus.ACCOUNTLESS -> "不用登录"
                                    else -> "未登录"
                                },
                                color = if (account?.status == RowStatus.RAN_OUT) colors.warn else colors.textTertiary,
                                fontSize = FoliaType.hint,
                            )
                        }
                        Text("管理", color = colors.accent, fontSize = 12.sp)
                    }
                    if (index != providers.lastIndex) {
                        Box(modifier = Modifier.fillMaxWidth().padding(start = 52.dp).height(1.dp).background(colors.line))
                    }
                }
            }
        }
        Text(
            "点任意一行打开登录窗口。扫码登录都是官方的码，扫完在手机上确认即可。",
            color = colors.textTertiary,
            fontSize = 11.sp,
        )
    }
}