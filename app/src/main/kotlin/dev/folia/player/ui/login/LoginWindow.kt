package dev.folia.player.ui.login

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.folia.domain.login.LoginField
import dev.folia.domain.login.LoginKind
import dev.folia.domain.login.LoginPhase
import dev.folia.domain.login.LoginProvider
import dev.folia.domain.login.LoginSession
import dev.folia.domain.login.LoginUser
import dev.folia.domain.login.ProviderAccount
import dev.folia.domain.login.RowStatus
import dev.folia.player.ui.theme.FoliaTheme
import dev.folia.player.ui.theme.FoliaType

/**
 * 登录窗口（sonnet `src/components/login/window/LoginWindow.tsx` 的原生版）。
 *
 * 结构逐块对应：
 * - 深遮罩 + 772×452 的窗体，左 212dp 平台列（`--st-side` 底 + 右侧 1px 线）；
 * - 右侧 200×200 的码卡（44dp 圆角），旁边是标题、说明、登录方式和表单；
 * - 码卡四种样子：等扫（平台记号 + 转圈弧）、已扫（提示 + 呼吸）、读账号（点）、失败（叉）。
 *
 * **动画**照 `login.css` 与 `loginDoneFrame.ts` 的时间轴：
 * - 窗体开：0.96 → 1 缩放 + 淡入，220ms；
 * - 等扫时码卡外两圈印记，1.6s 一轮向外扩散并淡出（`login-rings`）；
 * - 扫了以后弧线收成实心圆并把整窗染成平台色（`login-fill`），头像从码卡中心飞到左上角；
 * - 全程遵守「减少动态效果」：关掉扩散与飞行，只留淡入淡出。
 */
@Composable
fun LoginWindow(
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
    initialProviderId: String? = null,
    viewModel: LoginViewModel = hiltViewModel(),
) {
    val accounts by viewModel.accounts.collectAsStateWithLifecycle()
    val session by viewModel.session.collectAsStateWithLifecycle()
    val activeId by viewModel.activeProviderId.collectAsStateWithLifecycle()
    val providers = remember { viewModel.providers() }

    val colors = FoliaTheme.colors
    var chosenId by remember { mutableStateOf(initialProviderId ?: activeId ?: providers.firstOrNull()?.id) }
    val chosen = providers.firstOrNull { it.id == chosenId } ?: providers.firstOrNull()
    val chosenAccount = accounts.firstOrNull { it.providerId == chosen?.id }

    // 登录成功就把表单收掉，改成 sonnet 那套「成功动画」：颜色铺满整窗、头像落下、对勾弹出，
    // 放完（1.8 秒）窗口自己关掉。动画只在这一次会话里播一次。
    var doneProvider by remember { mutableStateOf<LoginProvider?>(null) }
    LaunchedEffect(chosenAccount?.status, session?.providerId) {
        if (doneProvider == null && session != null && chosenAccount?.status == RowStatus.SIGNED_IN) {
            doneProvider = chosen
        }
    }

    // 从控件里选平台才开始登录；有会话时以会话的平台为准（失败后切回来也能看清是哪家）。
    LaunchedEffect(session?.providerId) {
        session?.providerId?.let { chosenId = it }
    }

    // 点的是哪一行就开哪一家：不再沿用上一次残留的会话。
    LaunchedEffect(initialProviderId) {
        val id = initialProviderId ?: return@LaunchedEffect
        val target = providers.firstOrNull { it.id == id } ?: return@LaunchedEffect
        chosenId = id
        if (target.kind != LoginKind.NONE) viewModel.start(id) else viewModel.switchTo(id)
    }

    val entrance = remember { Animatable(0f) }
    LaunchedEffect(Unit) { entrance.animateTo(1f, tween(220, easing = FastOutSlowInEasing)) }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .imePadding()
            .background(Color.Black.copy(alpha = if (colors.isDark) 0.5f else 0.32f))
            .pointerInput(Unit) { detectTapGestures { viewModel.close(); onClose() } },
    ) {
        val narrow = maxWidth < 620.dp
        Box(
            modifier = Modifier
                .align(Alignment.Center)
                .padding(horizontal = 12.dp, vertical = 16.dp)
                .widthIn(max = 772.dp)
                .fillMaxWidth()
                .graphicsLayer {
                    alpha = entrance.value
                    val s = 0.96f + 0.04f * entrance.value
                    scaleX = s
                    scaleY = s
                }
                .clip(RoundedCornerShape(20.dp))
                .background(colors.window)
                .border(1.dp, colors.line2, RoundedCornerShape(20.dp))
                .pointerInput(Unit) { detectTapGestures { } },
        ) {
            Column(
                modifier = Modifier
                    .then(if (narrow) Modifier.verticalScroll(rememberScrollState()).imePadding() else Modifier)
                    .heightIn(min = if (narrow) 0.dp else 452.dp),
            ) {
                if (narrow) {
                    LoginHeader(chosen?.displayName ?: "账号与登录", onClose)
                    PlatformColumn(
                        providers = providers,
                        accounts = accounts,
                        chosenId = chosenId,
                        horizontal = true,
                        onChoose = { provider ->
                            chosenId = provider.id
                            if (provider.kind != LoginKind.NONE) viewModel.start(provider.id)
                        },
                        onUse = { provider ->
                            chosenId = provider.id
                            viewModel.switchTo(provider.id)
                        },
                    )
                    LoginBody(
                        modifier = Modifier.padding(16.dp),
                        provider = chosen,
                        account = chosenAccount,
                        session = session,
                        stacked = true,
                        tileSize = 148.dp,
                        providerOf = viewModel::providerOf,
                        onSubmitForm = { values -> chosen?.let { viewModel.submit(it.id, values) } },
                        onRestart = { chosen?.let { viewModel.start(it.id) } },
                        onLogout = { chosen?.let { viewModel.logout(it.id) } },
                    )
                } else {
                    Row(modifier = Modifier.height(452.dp)) {
                        Column(
                            modifier = Modifier
                                .width(212.dp)
                                .fillMaxSize()
                                .background(colors.side),
                        ) {
                            LoginHeader(chosen?.displayName ?: "账号与登录", onClose)
                            PlatformColumn(
                                providers = providers,
                                accounts = accounts,
                                chosenId = chosenId,
                                horizontal = false,
                                onChoose = { provider ->
                                    chosenId = provider.id
                                    if (provider.kind != LoginKind.NONE) viewModel.start(provider.id)
                                },
                                onUse = { provider ->
                                    chosenId = provider.id
                                    viewModel.switchTo(provider.id)
                                },
                            )
                        }
                        Box(modifier = Modifier.width(1.dp).fillMaxSize().background(colors.line))
                        LoginBody(
                            modifier = Modifier
                                .weight(1f)
                                .padding(start = 24.dp, end = 24.dp, top = 8.dp, bottom = 16.dp),
                            provider = chosen,
                            account = chosenAccount,
                            session = session,
                            providerOf = viewModel::providerOf,
                            onSubmitForm = { values -> chosen?.let { viewModel.submit(it.id, values) } },
                            onRestart = { chosen?.let { viewModel.start(it.id) } },
                            onLogout = { chosen?.let { viewModel.logout(it.id) } },
                        )
                    }
                }
            }

            doneProvider?.let { provider ->
                // 先盖住表单（动画开始那几十毫秒还在中间那块画里），再放成功动画。
                Box(Modifier.matchParentSize().background(colors.window))
                LoginDoneOverlay(
                    provider = provider,
                    user = chosenAccount?.user,
                    onFinished = {
                        doneProvider = null
                        viewModel.close()
                        onClose()
                    },
                    modifier = Modifier.matchParentSize(),
                )
            }
        }
    }
}

@Composable
private fun LoginHeader(title: String, onClose: () -> Unit) {
    val colors = FoliaTheme.colors
    Row(
        modifier = Modifier.fillMaxWidth().padding(start = 14.dp, top = 10.dp, end = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = title,
            color = colors.textSecondary,
            fontSize = 12.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        Box(
            modifier = Modifier
                .size(28.dp)
                .clip(CircleShape)
                .pointerInput(Unit) { detectTapGestures { onClose() } },
            contentAlignment = Alignment.Center,
        ) {
            Icon(Icons.Filled.Close, contentDescription = "关闭", tint = colors.textTertiary, modifier = Modifier.size(15.dp))
        }
    }
}

@Composable
private fun PlatformColumn(
    providers: List<LoginProvider>,
    accounts: List<ProviderAccount>,
    chosenId: String?,
    horizontal: Boolean,
    onChoose: (LoginProvider) -> Unit,
    onUse: (LoginProvider) -> Unit,
) {
    val colors = FoliaTheme.colors
    val rows = providers.sortedBy { provider ->
        when (accounts.firstOrNull { it.providerId == provider.id }?.status) {
            RowStatus.SIGNED_IN -> 0
            RowStatus.RAN_OUT -> 1
            else -> 2
        }
    }
    if (horizontal) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            rows.forEach { provider ->
                val account = accounts.firstOrNull { it.providerId == provider.id }
                val mark = provider.markColor.toColor()
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .clip(CircleShape)
                        .background(if (chosenId == provider.id) mark else mark.copy(alpha = 0.18f))
                        .pointerInput(provider.id) {
                            detectTapGestures {
                                if (account?.status == RowStatus.SIGNED_IN) onUse(provider) else onChoose(provider)
                            }
                        },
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
                        if (chosenId != provider.id) {
                            Box(Modifier.matchParentSize().background(Color.Black.copy(alpha = 0.35f)))
                        }
                    } else {
                        Text(
                            provider.letter,
                            color = if (chosenId == provider.id) Color.White else mark,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                }
            }
        }
        return
    }
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(6.dp)
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        rows.forEach { provider ->
            val account = accounts.firstOrNull { it.providerId == provider.id }
            PlatformRow(
                provider = provider,
                account = account,
                chosen = chosenId == provider.id,
                onClick = {
                    if (account?.status == RowStatus.SIGNED_IN) onUse(provider) else onChoose(provider)
                },
            )
        }
    }
}

@Composable
private fun PlatformRow(
    provider: LoginProvider,
    account: ProviderAccount?,
    chosen: Boolean,
    onClick: () -> Unit,
) {
    val colors = FoliaTheme.colors
    val mark = provider.markColor.toColor()
    val off = account?.status == RowStatus.OFF
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 46.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(if (chosen) colors.fill else Color.Transparent)
            .pointerInput(provider.id) { detectTapGestures { if (!off) onClick() } }
            .padding(horizontal = 8.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier.size(30.dp).clip(CircleShape).background(mark.copy(alpha = if (off) 0.25f else 1f)),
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
        Spacer(Modifier.width(8.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                provider.shortName,
                color = if (off) colors.textTertiary else colors.onSurface,
                fontSize = 13.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            val note = when (account?.status) {
                RowStatus.SIGNED_IN -> account.user?.nickname ?: "已登录"
                RowStatus.RAN_OUT -> "需要重新登录"
                RowStatus.ACCOUNTLESS -> "免登录"
                RowStatus.OFF -> "这个版本用不了"
                else -> "未登录"
            }
            Text(
                note,
                color = if (account?.status == RowStatus.RAN_OUT) colors.warn else colors.textTertiary,
                fontSize = 11.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (chosen) {
            Box(modifier = Modifier.width(3.dp).height(22.dp).clip(CircleShape).background(mark))
        }
    }
}

/** 右半边：码卡 + 文案 + 方式 + 表单。 */
@Composable
private fun LoginBody(
    modifier: Modifier,
    provider: LoginProvider?,
    account: ProviderAccount?,
    session: LoginSession?,
    stacked: Boolean = false,
    tileSize: Dp = 200.dp,
    providerOf: (String) -> LoginProvider?,
    onSubmitForm: (Map<String, String>) -> Unit,
    onRestart: () -> Unit,
    onLogout: () -> Unit,
) {
    if (provider == null) return
    val colors = FoliaTheme.colors
    val active = session?.takeIf { it.providerId == provider.id }
    val accountless = provider.kind == LoginKind.NONE
    val signedIn = account?.status == RowStatus.SIGNED_IN
    val mark = provider.markColor.toColor()

    val scenes: @Composable (Modifier) -> Unit = { columnModifier ->
        Column(modifier = columnModifier) {
            AnimatedContent(
                targetState = sceneKey(provider, account, active),
                transitionSpec = { fadeIn(tween(180)) togetherWith fadeOut(tween(120)) },
                label = "login-scene",
            ) { key ->
                when (key) {
                    "signed" -> SignedScene(provider, account?.user, mark, onLogout)
                    "accountless" -> AccountlessScene(provider)
                    "failure" -> FailureScene(active?.failure, onRestart)
                    "form" -> FormScene(provider, onSubmitForm)
                    else -> WaitingScene(provider, active, signedIn, onRestart)
                }
            }
        }
    }
    if (stacked) {
        Column(
            modifier = modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            LoginTile(provider, active, signedIn, account?.user, mark, tileSize)
            scenes(Modifier.fillMaxWidth())
        }
    } else {
        Row(modifier = modifier, horizontalArrangement = Arrangement.spacedBy(20.dp)) {
            LoginTile(provider, active, signedIn, account?.user, mark, tileSize)
            scenes(Modifier.weight(1f).verticalScroll(rememberScrollState()))
        }
    }
}

private fun sceneKey(provider: LoginProvider, account: ProviderAccount?, session: LoginSession?): String = when {
    session?.failure != null -> "failure"
    session != null && provider.kind == LoginKind.PASSWORD && session.phase == LoginPhase.CHOOSING_METHOD -> "form"
    account?.status == RowStatus.SIGNED_IN -> "signed"
    provider.kind == LoginKind.NONE -> "accountless"
    else -> "wait"
}

@Composable
private fun WaitingScene(
    provider: LoginProvider,
    session: LoginSession?,
    signedIn: Boolean,
    onRestart: () -> Unit,
) {
    val colors = FoliaTheme.colors
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            provider.displayName,
            color = colors.onSurface,
            fontSize = 19.sp,
            fontWeight = FontWeight.SemiBold,
        )
        Text(
            when (session?.phase) {
                LoginPhase.SCANNED -> "已扫码，请在手机上确认"
                LoginPhase.CONFIRMED -> "确认成功，正在读账号"
                LoginPhase.CHECKING -> "正在完成登录"
                else -> when (provider.kind) {
                    LoginKind.QR -> "用手机扫右边的码"
                    LoginKind.PASSWORD -> "点下面的按钮填账号"
                    LoginKind.NONE -> provider.note
                }
            },
            color = colors.textSecondary,
            fontSize = 13.sp,
            lineHeight = 20.sp,
        )
        Text(provider.note, color = colors.textTertiary, fontSize = 12.sp, lineHeight = 18.sp)
        if (provider.kind == LoginKind.PASSWORD && !signedIn) {
            Spacer(Modifier.height(4.dp))
            LoginChip(
                label = "填写账号",
                emphasized = true,
                mark = provider.markColor.toColor(),
                onClick = onRestart,
            )
        }
        if (session?.phase == LoginPhase.SCANNED) {
            Text("没收到确认？点这里换一张码", color = colors.textTertiary, fontSize = 11.sp,
                modifier = Modifier.pointerInput(provider.id) { detectTapGestures { onRestart() } })
        }
    }
}

@Composable
private fun AccountlessScene(provider: LoginProvider) {
    val colors = FoliaTheme.colors
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(provider.displayName, color = colors.onSurface, fontSize = 19.sp, fontWeight = FontWeight.SemiBold)
        Text("不用登录", color = colors.ok, fontSize = 13.sp)
        Text(provider.note, color = colors.textSecondary, fontSize = 13.sp, lineHeight = 20.sp)
        Text("在「音源」里配好洛雪的服务地址，搜索和播放会直接走它。", color = colors.textTertiary, fontSize = 12.sp, lineHeight = 18.sp)
    }
}

@Composable
private fun SignedScene(provider: LoginProvider, user: LoginUser?, mark: Color, onLogout: () -> Unit) {
    val colors = FoliaTheme.colors
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Avatar(user, 44.dp, mark)
            Spacer(Modifier.width(10.dp))
            Column {
                Text(user?.nickname ?: "已登录", color = colors.onSurface, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                Text("${provider.displayName} · 已连接", color = colors.textTertiary, fontSize = 12.sp)
            }
        }
        Text("这台设备上的搜索与播放会用这个账号。", color = colors.textSecondary, fontSize = 12.sp, lineHeight = 18.sp)
        LoginChip(label = "退出登录", emphasized = false, mark = mark, onClick = onLogout)
    }
}

@Composable
private fun FailureScene(failure: dev.folia.domain.login.LoginFailure?, onRetry: () -> Unit) {
    val colors = FoliaTheme.colors
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(failure?.title ?: "登录没有完成", color = colors.onSurface, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
        failure?.note?.let { Text(it, color = colors.textSecondary, fontSize = 12.sp, lineHeight = 18.sp) }
        failure?.message?.let { Text(it, color = colors.textTertiary, fontSize = 11.sp, lineHeight = 17.sp) }
        Spacer(Modifier.height(2.dp))
        LoginChip(label = "再试一次", emphasized = true, mark = colors.accent, onClick = onRetry)
    }
}

@Composable
private fun FormScene(provider: LoginProvider, onSubmit: (Map<String, String>) -> Unit) {
    val colors = FoliaTheme.colors
    val values = remember(provider.id) {
        mutableStateMapOf<String, String>().apply {
            provider.formFields.forEach { put(it.key, it.defaultValue) }
        }
    }
    var submitted by remember(provider.id) { mutableStateOf(false) }
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(provider.displayName, color = colors.onSurface, fontSize = 19.sp, fontWeight = FontWeight.SemiBold)
        Text(provider.note, color = colors.textTertiary, fontSize = 12.sp, lineHeight = 18.sp)
        provider.formFields.forEach { field ->
            FormField(field, values[field.key].orEmpty()) { values[field.key] = it }
        }
        if (submitted) {
            Text("正在登录…", color = colors.textSecondary, fontSize = 12.sp)
        }
        LoginChip(
            label = if (submitted) "登录中" else "登录",
            emphasized = true,
            mark = provider.markColor.toColor(),
            enabled = !submitted && values.values.all { it.isNotBlank() },
            onClick = {
                submitted = true
                onSubmit(values.toMap())
            },
        )
    }
}

@Composable
private fun FormField(field: LoginField, value: String, onValueChange: (String) -> Unit) {
    val colors = FoliaTheme.colors
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(field.label, color = colors.textTertiary, fontSize = 11.sp)
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(36.dp)
                .clip(RoundedCornerShape(9.dp))
                .background(colors.fill)
                .padding(horizontal = 10.dp),
            contentAlignment = Alignment.CenterStart,
        ) {
            BasicTextField(
                value = value,
                onValueChange = onValueChange,
                singleLine = true,
                textStyle = TextStyle(color = colors.onSurface, fontSize = 13.sp),
                cursorBrush = SolidColor(colors.accent),
                visualTransformation = if (field.secret) {
                    androidx.compose.ui.text.input.PasswordVisualTransformation()
                } else {
                    androidx.compose.ui.text.input.VisualTransformation.None
                },
                keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(
                    keyboardType = if (field.secret) {
                        androidx.compose.ui.text.input.KeyboardType.Password
                    } else {
                        androidx.compose.ui.text.input.KeyboardType.Text
                    },
                ),
                modifier = Modifier.fillMaxWidth(),
                decorationBox = { inner ->
                    Box(contentAlignment = Alignment.CenterStart) {
                        if (value.isEmpty()) {
                            Text(field.placeholder, color = colors.textTertiary, fontSize = 13.sp)
                        }
                        inner()
                    }
                },
            )
        }
    }
}

@Composable
private fun LoginChip(
    label: String,
    emphasized: Boolean,
    mark: Color,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    val colors = FoliaTheme.colors
    Box(
        modifier = Modifier
            .height(32.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(if (emphasized) mark else colors.fill)
            .then(if (emphasized) Modifier else Modifier.border(1.dp, colors.line2, RoundedCornerShape(16.dp)))
            .pointerInput(label, enabled) { detectTapGestures { if (enabled) onClick() } }
            .padding(horizontal = 16.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            label,
            color = if (emphasized) Color.White.copy(alpha = if (enabled) 1f else 0.6f) else colors.textSecondary,
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium,
        )
    }
}

/** 200×200 的码卡：等扫、已扫、成功、失败四种样子。 */
@Composable
private fun LoginTile(
    provider: LoginProvider,
    session: LoginSession?,
    signedIn: Boolean,
    user: LoginUser?,
    mark: Color,
    tile: Dp = 200.dp,
) {
    val colors = FoliaTheme.colors
    val shape = RoundedCornerShape(18.dp)
    val phase = session?.phase
    val failure = session?.failure
    val code = session?.codePayload
    val codeImage = session?.codeImage
    val hasCode = code != null || codeImage != null
    val waiting = (phase == null || phase == LoginPhase.WAITING) && !hasCode
    val signed = signedIn || phase == LoginPhase.CONFIRMED || phase == LoginPhase.CHECKING

    val rings = rememberInfiniteTransition(label = "login-rings")
    val ringPhase by rings.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(1600, easing = LinearEasing)),
        label = "ring",
    )

    Box(
        modifier = Modifier
            .size(tile)
            .clip(shape)
            .background(
                if (signed) mark.copy(alpha = 0.14f)
                else if (hasCode) Color.White
                else colors.card,
            )
            .border(1.dp, if (signed) mark.copy(alpha = 0.45f) else colors.line, shape),
        contentAlignment = Alignment.Center,
    ) {
        if (waiting && failure == null && provider.kind == LoginKind.QR) {
            // 等码：平台记号 + 转圈弧
            ArcSpinner(mark, provider.letter)
        }
        if (codeImage != null) {
            val bitmap = remember(codeImage) {
                runCatching {
                    android.graphics.BitmapFactory.decodeByteArray(codeImage, 0, codeImage.size)
                        ?.asImageBitmap()
                }.getOrNull()
            }
            if (bitmap != null) {
                androidx.compose.foundation.Image(
                    bitmap = bitmap,
                    contentDescription = "登录二维码",
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.size(tile * 0.88f),
                )
            }
        }
        code?.let { payload ->
            val bitmap = remember(payload) { LoginQr.encode(payload, 512) }
            if (bitmap != null) {
                androidx.compose.foundation.Image(
                    bitmap = bitmap,
                    contentDescription = "登录二维码",
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.size(tile * 0.88f),
                )
            } else {
                Text("二维码生成失败", color = colors.textTertiary, fontSize = 12.sp)
            }
        }
        if (!hasCode && !waiting && failure == null && !signed && provider.kind != LoginKind.QR) {
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Box(
                    modifier = Modifier.size(tile * 0.3f).clip(CircleShape).background(mark),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(provider.letter, color = Color.White, fontSize = (tile.value * 0.12f).sp, fontWeight = FontWeight.Bold)
                }
                Text(
                    if (provider.kind == LoginKind.PASSWORD) "账号登录" else "免登录",
                    color = FoliaTheme.colors.textTertiary,
                    fontSize = 12.sp,
                )
            }
        }
        if (phase == LoginPhase.SCANNED && failure == null) {
            // 已扫：白色遮罩 + 提示，二维码降透明度（`login-scan-veil`）
            Box(modifier = Modifier.matchParentSize().background(Color.White.copy(alpha = 0.92f)), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Filled.Check, contentDescription = null, tint = mark, modifier = Modifier.size(30.dp))
                    Text("已扫码", color = colors.onSurface, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                    Text("请在手机上确认", color = colors.textTertiary, fontSize = 11.sp)
                }
            }
        }
        if (signed && failure == null) {
            SuccessTile(mark, user, provider)
        }
        if (failure != null) {
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Icon(Icons.Filled.Close, contentDescription = null, tint = colors.warn, modifier = Modifier.size(26.dp))
                Text("没有完成", color = colors.textSecondary, fontSize = 12.sp)
            }
        }
        // 等扫时码外两圈慢慢扩散的印记（`login-rings`）
        if (waiting && failure == null && provider.kind == LoginKind.QR) {
            Canvas(modifier = Modifier.matchParentSize()) {
                val center = Offset(size.width / 2f, size.height / 2f)
                repeat(2) { index ->
                    val progress = (ringPhase + index * 0.5f) % 1f
                    val radius = size.minDimension * (0.5f + 0.18f * progress)
                    drawCircle(
                        color = mark.copy(alpha = (1f - progress) * 0.28f),
                        radius = radius,
                        center = center,
                        style = Stroke(width = 1.5.dp.toPx()),
                    )
                }
            }
        }
    }
}

@Composable
private fun SuccessTile(mark: Color, user: LoginUser?, provider: LoginProvider) {
    val scale = remember { Animatable(0.85f) }
    LaunchedEffect(Unit) { scale.animateTo(1f, tween(260, easing = FastOutSlowInEasing)) }
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp),
        modifier = Modifier.scale(scale.value),
    ) {
        Box(
            modifier = Modifier.size(64.dp).clip(CircleShape).background(mark),
            contentAlignment = Alignment.Center,
        ) {
            if (user?.avatarUrl != null) {
                // 头像先只画昵称首字：离线时头像地址常常取不回来，不拿空图占位。
                Text(user.nickname.take(1), color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Bold)
            } else {
                Icon(Icons.Filled.Check, contentDescription = null, tint = Color.White, modifier = Modifier.size(28.dp))
            }
        }
        Text("登录成功", color = mark, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
        Text(provider.displayName, color = FoliaTheme.colors.textTertiary, fontSize = 11.sp)
    }
}

@Composable
private fun ArcSpinner(mark: Color, letter: String) {
    val transition = rememberInfiniteTransition(label = "login-arc")
    val angle by transition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(tween(1100, easing = LinearEasing)),
        label = "arc-angle",
    )
    Box(contentAlignment = Alignment.Center) {
        Canvas(modifier = Modifier.size(88.dp)) {
            drawArc(
                color = mark.copy(alpha = 0.22f),
                startAngle = 0f,
                sweepAngle = 360f,
                useCenter = false,
                topLeft = Offset(2f, 2f),
                size = Size(size.width - 4f, size.height - 4f),
                style = Stroke(width = 2.dp.toPx()),
            )
            drawArc(
                color = mark,
                startAngle = angle,
                sweepAngle = 80f,
                useCenter = false,
                topLeft = Offset(2f, 2f),
                size = Size(size.width - 4f, size.height - 4f),
                style = Stroke(width = 2.4.dp.toPx(), cap = StrokeCap.Round),
            )
        }
        Text(letter, color = mark, fontSize = 22.sp, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun Avatar(user: LoginUser?, size: Dp, mark: Color) {
    Box(
        modifier = Modifier.size(size).clip(CircleShape).background(mark.copy(alpha = 0.18f)),
        contentAlignment = Alignment.Center,
    ) {
        Text(user?.nickname?.take(1) ?: "?", color = mark, fontSize = (size.value * 0.4f).sp, fontWeight = FontWeight.SemiBold)
    }
}

private fun Long.toColor(): Color = Color(this.toInt())