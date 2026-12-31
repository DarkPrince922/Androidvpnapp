package com.darkprince.vpn.ui.screens

import android.os.SystemClock
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.darkprince.vpn.core.model.PingMethod
import com.darkprince.vpn.ui.theme.AlpineScene
import com.darkprince.vpn.ui.theme.AquaIcon
import com.darkprince.vpn.ui.theme.AquaIconView
import com.darkprince.vpn.ui.theme.BrandColors
import com.darkprince.vpn.ui.theme.FestiveMark
import com.darkprince.vpn.ui.theme.GroupCard
import com.darkprince.vpn.ui.theme.LocalBottomInset
import com.darkprince.vpn.ui.theme.LocalPalette
import com.darkprince.vpn.ui.theme.PrinceMark
import com.darkprince.vpn.ui.theme.PulseScene
import com.darkprince.vpn.ui.theme.ServiceDownBanner
import com.darkprince.vpn.ui.theme.bleedHorizontally
import com.darkprince.vpn.ui.theme.ink
import com.darkprince.vpn.ui.theme.nameWithoutEmoji
import com.darkprince.vpn.ui.vm.HomeUiState
import com.darkprince.vpn.ui.vm.HomeViewModel
import com.darkprince.vpn.ui.vm.Notice
import com.darkprince.vpn.vpn.TrafficStats
import com.darkprince.vpn.vpn.VpnState
import com.darkprince.vpn.vpn.VpnStateStore
import java.util.Locale
import kotlinx.coroutines.delay

fun formatBytes(bytes: Long): String {
    if (bytes < 1024) return "$bytes Б"
    val kb = bytes / 1024.0
    if (kb < 1024) return String.format(Locale.getDefault(), "%.1f КБ", kb)
    val mb = kb / 1024.0
    if (mb < 1024) return String.format(Locale.getDefault(), "%.1f МБ", mb)
    return String.format(Locale.getDefault(), "%.2f ГБ", mb / 1024.0)
}

@Composable
fun HomeScreen(
    viewModel: HomeViewModel,
    onConnectClick: () -> Unit,
    onDisconnectClick: () -> Unit,
    onReminderButton: (com.darkprince.vpn.data.api.dto.ReminderButtonDto) -> Unit = {},
    /** Открыть «Тарифы»; null — раздела нет (гостевой доступ), ссылку не показываем. */
    onOpenPlans: (() -> Unit)? = null,
) {
    val compact by viewModel.compactHome.collectAsStateWithLifecycle()
    val state by viewModel.state.collectAsStateWithLifecycle()
    val vpnState by viewModel.vpnState.collectAsStateWithLifecycle()
    val stats by viewModel.vpnStats.collectAsStateWithLifecycle()
    val vpnError by viewModel.vpnError.collectAsStateWithLifecycle()
    val update by viewModel.update.collectAsStateWithLifecycle()
    val updateBusy by viewModel.updateBusy.collectAsStateWithLifecycle()
    val updateError by viewModel.updateError.collectAsStateWithLifecycle()
    val updateProgress by viewModel.updateProgress.collectAsStateWithLifecycle()
    val notice by viewModel.notice.collectAsStateWithLifecycle()
    val switchedFrom by viewModel.switchedFrom.collectAsStateWithLifecycle()
    val winter by viewModel.winter.collectAsStateWithLifecycle(initialValue = viewModel.initialWinter)
    val favorites by viewModel.favorites.collectAsStateWithLifecycle(initialValue = emptySet())
    val method by viewModel.pingMethod.collectAsStateWithLifecycle(initialValue = PingMethod.GET)
    val activeProfile by VpnStateStore.activeProfileName.collectAsStateWithLifecycle()
    val connectedSince by VpnStateStore.connectedSince.collectAsStateWithLifecycle()

    LaunchedEffect(notice) {
        val shown = notice ?: return@LaunchedEffect
        // ошибку читать дольше, чем «обновлено»
        delay(if (shown.ok) 2500 else 4500)
        viewModel.consumeNotice()
    }

    // Приложения нет в Google Play, и кроме нас сказать о новой версии
    // некому — поэтому спрашиваем окном, а не строкой где-то внизу.
    update?.let {
        UpdateDialog(
            versionName = it.versionName,
            notes = it.notes,
            busy = updateBusy,
            error = updateError,
            progress = updateProgress,
            onInstall = viewModel::installUpdate,
            onDismiss = viewModel::hideUpdate,
        )
    }

    HomeContent(
        compact = compact,
        onCompactChange = viewModel::setCompactHome,
        state = state,
        vpnState = vpnState,
        stats = stats,
        vpnError = vpnError,
        notice = notice,
        switchedFrom = switchedFrom,
        connectedSince = connectedSince,
        onPowerClick = { if (vpnState == VpnState.CONNECTED) onDisconnectClick() else onConnectClick() },
        onReminderButton = onReminderButton,
        onDismissReminder = viewModel::dismissReminder,
        onSelectSubscription = viewModel::selectSubscription,
        onOpenPlans = onOpenPlans,
        onSelectServer = viewModel::selectServer,
        onPing = viewModel::pingAll,
        winter = winter,
        activeProfile = activeProfile,
        tools = ServerTools(
            favorites, viewModel::toggleFavorite, method, viewModel::setPingMethod,
            viewModel::cancelPing, viewModel::pingOne,
        ),
        onRefresh = { viewModel.refresh(forceServers = true, notify = true) },
    )
}

/** На телефоне одна лента, на широком экране список и подключение видны рядом. */
@Composable
fun HomeContent(
    state: HomeUiState,
    vpnState: VpnState,
    stats: TrafficStats,
    vpnError: String?,
    notice: Notice?,
    switchedFrom: String?,
    connectedSince: Long?,
    onPowerClick: () -> Unit,
    onReminderButton: (com.darkprince.vpn.data.api.dto.ReminderButtonDto) -> Unit = {},
    onDismissReminder: (Long) -> Unit = {},
    onSelectSubscription: (Long) -> Unit = {},
    onOpenPlans: (() -> Unit)? = null,
    onSelectServer: (Int) -> Unit = {},
    onPing: () -> Unit = {},
    onRefresh: () -> Unit = {},
    compact: Boolean = false,
    onCompactChange: (Boolean) -> Unit = {},
    winter: Boolean = true,
    activeProfile: String? = null,
    tools: ServerTools = ServerTools(),
) {
    val scheme = MaterialTheme.colorScheme
    val palette = LocalPalette.current
    val sub = remember(state.subscription, state.subUserInfo, state.subscriptions, state.selectedSubscriptionId) {
        summarizeSubscription(state)
    }
    val server = state.servers.getOrNull(state.selectedServer)
    val connected = vpnState == VpnState.CONNECTED
    val connecting = vpnState == VpnState.CONNECTING
    val density = LocalDensity.current
    val bottom = maxOf(LocalBottomInset.current, with(density) { WindowInsets.ime.getBottom(this).toDp() })
    var query by rememberSaveable(state.serversSubId) { mutableStateOf("") }
    var showDetails by rememberSaveable(state.serversSubId) { mutableStateOf(false) }
    val displayName = activeProfile?.takeIf { connected && it.isNotBlank() } ?: server?.name
    val current = if (server?.name == displayName) server else state.servers.firstOrNull { it.name == displayName }
    if (showDetails) {
        PulseSheet("Подключение", { showDetails = false }) {
            Text(displayName?.let(::nameWithoutEmoji) ?: "Сервер не выбран",
                style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(vertical = 10.dp))
            SessionLine("Статус") { Text(vpnState.label) }
            if (connected) {
                SessionLine("Время") { SessionTimer(connectedSince) }
                SessionLine("Получено") { Text(formatBytes(stats.downlinkBytes)) }
                SessionLine("Отправлено") { Text(formatBytes(stats.uplinkBytes)) }
            }
            current?.let { profile ->
                SessionLine(tools.method.title) { Text(pingLabel(state.pings[profile.key])) }
            }
            SubscriptionCard(state, sub, connected || connecting, {
                showDetails = false
                onSelectSubscription(it)
            }, onOpenPlans?.let { open -> { showDetails = false; open() } }, Modifier.padding(top = 12.dp))
            if (!connecting && (connected || server != null)) {
                androidx.compose.material3.Button(
                    onClick = { showDetails = false; onPowerClick() },
                    modifier = Modifier.fillMaxWidth().padding(top = 18.dp).heightIn(min = 48.dp),
                ) { Text(if (connected) "Отключить" else "Подключить") }
            }
        }
    }
    val focus = LocalFocusManager.current
    val summary: @Composable () -> Unit = {
        Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp)) {
            ConnectionControls(
                vpnState, displayName, connectedSince, stats, sub, compact, winter, server != null,
                onPowerClick = onPowerClick, onDetails = { showDetails = true },
                onDate = {
                    if (state.subscriptions.size > 1 || onOpenPlans == null) showDetails = true
                    else onOpenPlans()
                },
            )
            if (vpnState == VpnState.ERROR) {
                Text(vpnError ?: "Не удалось подключиться", color = scheme.error,
                    fontSize = 13.sp, modifier = Modifier.padding(top = 8.dp))
            }
            if (state.subscriptions.size > 1 || (sub.limitGb ?: 0.0) > 0) SubscriptionCard(
                state = state, sub = sub, locked = connected || connecting,
                onSelectSubscription = onSelectSubscription, onOpenPlans = onOpenPlans,
                modifier = Modifier.padding(top = 12.dp),
            )

            // --- то, о чём нужно сказать сейчас ---
            ServiceDownBanner(
                unavailable = "Обновить подписку, оплатить и продлить можно будет, когда сервис вернётся.",
                modifier = Modifier.padding(top = 12.dp),
            )

            // напоминания из кабинета: то, что админ просит сделать сейчас
            state.reminders.forEach { card ->
                key(card.id) {
                    ReminderCard(
                        card = card,
                        onButton = onReminderButton,
                        onDismiss = { onDismissReminder(card.id) },
                        modifier = Modifier.padding(top = 12.dp),
                    )
                }
            }

            // Подмена узла держится, пока человек не переподключится сам: от неё
            // зависят и скорость, и то, какие сайты откроются.
            switchedFrom?.let { asked ->
                Spacer(Modifier.height(8.dp))
                NoticeBar(Notice("«$asked» не ответил — подключились к другому серверу", ok = false))
            }

            state.error?.let {
                Text(
                    it,
                    color = scheme.error,
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
                )
            }

            sub.current?.graceUntil?.let { until ->
                SubscriptionWarning(
                    "Временный доступ до ${cabinetDate(until)} — продлите подписку, чтобы VPN не отключился",
                    BrandColors.Warning,
                )
            }
            if (sub.current?.isDailyPaused == true) {
                SubscriptionWarning(
                    "Суточный тариф на паузе — VPN не работает. Возобновить можно в «Тарифах».",
                    BrandColors.Warning,
                )
            }
            if (sub.current?.requiresTariffSelection == true) {
                SubscriptionWarning(
                    "Подписка оформлена до появления тарифов. Чтобы продлить её, выберите тариф в «Тарифах».",
                    scheme.onSurfaceVariant,
                )
            }

        }
    }

    Box(Modifier.fillMaxSize().padding(bottom = bottom)
        .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))) {
        Column(Modifier.fillMaxSize()) {
            HomeHeader(compact, winter) {
                focus.clearFocus()
                onCompactChange(!compact)
            }
            BoxWithConstraints(Modifier.fillMaxSize()) {
                val split = !compact && maxWidth >= 660.dp
                Row(Modifier.fillMaxSize()) {
                    ServerList(
                        state = state, query = query, onQuery = { query = it },
                        tools = tools,
                        selectedIndex = if (current == server) state.selectedServer else state.servers.indexOf(current),
                        onSelectServer = onSelectServer, onPing = onPing, onRefresh = onRefresh,
                        summary = if (split) null else summary,
                        compact = compact,
                        modifier = Modifier.weight(if (split) .42f else 1f)
                            .background(if (split) palette.panel else Color.Transparent),
                    )
                    if (split) {
                        Column(Modifier.weight(.58f).verticalScroll(rememberScrollState()).padding(bottom = 16.dp)) {
                            summary()
                        }
                    }
                }
            }
        }
        NoticeToast(notice, Modifier.align(Alignment.TopCenter).padding(top = 8.dp))
    }
}

@Composable
private fun HomeHeader(compact: Boolean, winter: Boolean, onToggle: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val scale = LocalDensity.current.fontScale
    Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp).heightIn(min = 52.dp),
        verticalAlignment = Alignment.CenterVertically) {
        PrinceMark(Modifier.size(22.dp, 26.dp))
        Spacer(Modifier.width(10.dp))
        Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
            Text("DarkPrince", fontSize = 18.sp, fontWeight = FontWeight.SemiBold,
                letterSpacing = (-.65).sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (scale < 1.4f) Text(" VPN", fontSize = 17.sp, color = scheme.onSurfaceVariant, maxLines = 1)
            if (winter && scale < 1.3f) {
                Spacer(Modifier.width(9.dp))
                FestiveMark(Modifier.size(15.dp, 19.dp))
            }
        }
        val label = if (compact) "Развернуть" else "Компактный вид"
        Box(
            Modifier.size(48.dp).clip(CircleShape)
                .semantics { contentDescription = label }
                .clickable(role = Role.Button, onClick = onToggle),
            contentAlignment = Alignment.Center,
        ) {
            AquaIconView(if (compact) AquaIcon.Expand else AquaIcon.Collapse,
                if (compact) scheme.primary else scheme.onSurfaceVariant, size = 21.dp)
        }
    }
}

private val VpnState.label: String get() = when (this) {
    VpnState.CONNECTED -> "Подключено"
    VpnState.CONNECTING -> "Подключение…"
    VpnState.DISCONNECTED -> "Отключено"
    VpnState.ERROR -> "Ошибка"
}

@Composable
private fun ConnectionControls(
    state: VpnState, serverName: String?, since: Long?, stats: TrafficStats, sub: SubSummary,
    compact: Boolean, winter: Boolean, enabled: Boolean, onPowerClick: () -> Unit,
    onDetails: () -> Unit, onDate: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val connected = state == VpnState.CONNECTED
    val connecting = state == VpnState.CONNECTING
    val dot = when (state) {
        VpnState.CONNECTED -> scheme.primary
        VpnState.CONNECTING -> BrandColors.Warning
        VpnState.DISCONNECTED -> scheme.onSurfaceVariant
        VpnState.ERROR -> scheme.error
    }
    val city = remember(serverName) { serverName?.let { serverLabel(it).headline } }
    val scale = LocalDensity.current.fontScale
    Row(Modifier.fillMaxWidth().padding(top = if (compact) 2.dp else 10.dp, bottom = 5.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f).clip(RoundedCornerShape(8.dp))
            .clickable(role = Role.Button, onClickLabel = "Данные сеанса", onClick = onDetails)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(7.dp).background(dot, CircleShape))
                Spacer(Modifier.width(7.dp))
                Text(state.label, fontSize = 13.sp, lineHeight = 18.sp, letterSpacing = (-.15).sp)
                if (connected && scale <= 1.15f) {
                    Box(Modifier.padding(horizontal = 10.dp).size(1.dp, 11.dp).background(ink(.22f)))
                    SessionTimer(since)
                }
            }
            if (connected && scale > 1.15f) SessionTimer(since)
            Spacer(Modifier.height(if (compact) 1.dp else 5.dp))
            LocationTitle(city ?: "Выберите сервер", compact)
        }
        Spacer(Modifier.width(9.dp))
        val active = !connecting && (connected || enabled)
        val label = when {
            connecting -> "Подключение"
            connected -> "Отключить VPN"
            else -> "Подключить VPN"
        }
        val solid = connected && active
        val tint = when {
            connecting -> scheme.primary
            !active -> scheme.onSurfaceVariant
            solid -> scheme.onPrimary
            else -> scheme.primary
        }
        Box(
            Modifier.size(if (compact) 48.dp else 60.dp).clip(CircleShape)
                .background(when {
                    solid -> scheme.primary
                    active || connecting -> scheme.primary.copy(alpha = .15f)
                    else -> ink(.08f)
                })
                .semantics { contentDescription = label }
                .clickable(enabled = active, role = Role.Button, onClick = onPowerClick),
            contentAlignment = Alignment.Center,
        ) {
            if (connecting) Spinner(25.dp, tint)
            else AquaIconView(AquaIcon.Power, tint, size = if (compact) 22.dp else 28.dp, stroke = 2.1f)
        }
    }
    if (!compact) {
        val art = Modifier.fillMaxWidth().clickable(role = Role.Button,
            onClickLabel = "Открыть", onClick = onDetails)
            .semantics { contentDescription = "Сведения о подключении" }
        if (LocalPalette.current.id == "alpine") {
            AlpineScene(art.aspectRatio(2.8f).clip(RoundedCornerShape(13.dp)), winter)
        } else {
            // От края до края экрана, независимо от отступов у текста.
            PulseScene(state, winter, art.bleedHorizontally(20.dp)
                .heightIn(min = 86.dp, max = 145.dp).aspectRatio(3.333f))
        }
    }
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val narrow = maxWidth < 266.dp || scale > 1.15f || (scale > 1f && maxWidth < 310.dp)
        val shortDate = maxWidth < 320.dp && scale <= 1f
        val details: @Composable () -> Unit = {
            Row(Modifier.heightIn(min = 48.dp).clickable(role = Role.Button,
                onClickLabel = "Данные сеанса", onClick = onDetails),
                verticalAlignment = Alignment.CenterVertically) {
                if (connected && !compact) {
                    Traffic(AquaIcon.Down, "Получено", stats.downlinkBytes, scheme.primary)
                    Spacer(Modifier.width(10.dp))
                    Traffic(AquaIcon.Up, "Отправлено", stats.uplinkBytes, scheme.onSurfaceVariant)
                } else {
                    Text(if (sub.title == "Подписка") "Подробнее" else sub.title, fontSize = 13.sp, color = scheme.onSurfaceVariant,
                        maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
        val date: @Composable () -> Unit = {
            val color = when {
                sub.expired -> scheme.error
                (sub.daysLeft ?: 99) <= 7 && !LocalPalette.current.isLight -> BrandColors.Warning
                else -> scheme.onSurfaceVariant
            }
            Row(Modifier.heightIn(min = 48.dp).clickable(role = Role.Button, onClick = onDate),
                verticalAlignment = Alignment.CenterVertically) {
                AquaIconView(AquaIcon.Date, color, size = 16.dp, stroke = 1.7f)
                Spacer(Modifier.width(5.dp))
                Text(remember(sub, shortDate) { sub.badge(shortDate) }, fontSize = 12.sp, color = color, lineHeight = 16.sp,
                    maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                AquaIconView(AquaIcon.Chevron, color, size = 14.dp)
            }
        }
        if (narrow && connected && !compact) {
            Column { details(); date() }
        } else {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.weight(1f).padding(end = 4.dp)) { details() }
                date()
            }
        }
    }
    HorizontalDivider(color = ink(.11f))
}

/**
 * Подбираем размер по ширине глифов, а не количеству букв.
 * Для длинных названий оставляем две сбалансированные строки.
 */
@Composable
private fun LocationTitle(title: String, compact: Boolean) {
    val measurer = rememberTextMeasurer()
    val base = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.SemiBold)
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val width = constraints.maxWidth
        val style = remember(title, compact, width, measurer, base) {
            fun font(size: Int) = base.copy(
                fontSize = size.sp, letterSpacing = (-size * .043f).sp,
                lineHeight = (size + if (size >= 30) 5 else 3).sp,
                lineBreak = LineBreak.Heading,
            )
            val sizes = if (compact) listOf(21, 19, 17) else listOf(38, 35, 32, 29, 26, 24, 22)
            val chosen = sizes.firstOrNull { size ->
                measurer.measure(title, font(size), softWrap = false, maxLines = 1).size.width <= width
            }
            font(chosen ?: if (compact) 18 else 22)
        }
        val shown = remember(title, width, style, measurer) {
            val hyphen = title.indexOf('-')
            if (hyphen > 0 && !title.contains(' ') &&
                measurer.measure(title, style, softWrap = false, maxLines = 1).size.width > width
            ) title.substring(0, hyphen + 1) + "\n" + title.substring(hyphen + 1) else title
        }
        Text(shown, style = style, maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun Traffic(icon: AquaIcon, label: String, bytes: Long, tint: Color) {
    val formatted = formatBytes(bytes)
    Row(Modifier.semantics(mergeDescendants = true) { contentDescription = label },
        verticalAlignment = Alignment.CenterVertically) {
        AquaIconView(icon, tint, Modifier.rotate(45f), size = 15.dp, stroke = 2.15f)
        Spacer(Modifier.width(3.dp))
        Text(formatted, fontSize = 12.sp, fontWeight = FontWeight.Medium, letterSpacing = (-.35).sp)
    }
}

@Composable
private fun SessionTimer(since: Long?) {
    var now by remember(since) { mutableLongStateOf(SystemClock.elapsedRealtime()) }
    LaunchedEffect(since) {
        while (since != null) {
            now = SystemClock.elapsedRealtime()
            delay(1000)
        }
    }
    Text(formatDuration(((now - (since ?: now)) / 1000).coerceAtLeast(0)),
        fontSize = 13.sp, lineHeight = 18.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
internal fun PulseSheet(title: String, onClose: () -> Unit, content: @Composable () -> Unit) {
    androidx.compose.material3.ModalBottomSheet(
        onDismissRequest = onClose,
        containerColor = MaterialTheme.colorScheme.surfaceContainer,
        contentColor = MaterialTheme.colorScheme.onSurface,
        sheetState = androidx.compose.material3.rememberModalBottomSheetState(skipPartiallyExpanded = true),
    ) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState())
            .padding(start = 20.dp, end = 20.dp, bottom = 24.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(title, Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
                ToolIcon(AquaIcon.Close, "Закрыть", onClick = onClose)
            }
            content()
        }
    }
}

@Composable
private fun SessionLine(label: String, value: @Composable () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(vertical = 9.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f), color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 14.sp)
        value()
    }
}

@Composable
private fun SubscriptionWarning(text: String, color: Color) {
    Text(
        text,
        style = MaterialTheme.typography.bodySmall,
        color = color,
        modifier = Modifier.padding(start = 6.dp, end = 6.dp, top = 10.dp),
    )
}

// ------------------------------------------------------------------
// Подписка
// ------------------------------------------------------------------

private data class SubSummary(
    val current: com.darkprince.vpn.data.api.dto.SubscriptionListItem?,
    val title: String,
    val daysLeft: Int?,
    val date: SubscriptionDate?,
    val usedGb: Double?,
    val limitGb: Double?,
    val expired: Boolean,
) {
    fun badge(short: Boolean): String = when {
        expired -> "Истекла"
        daysLeft == 0 -> "Сегодня"
        daysLeft == 1 -> "До завтра"
        date != null -> "до ${date.label(short)}"
        daysLeft != null -> "$daysLeft ${daysWord(daysLeft)}"
        else -> "Подписка"
    }
}

private fun summarizeSubscription(state: HomeUiState): SubSummary {
    val current = state.selectedSubscription
    val userInfo = state.subUserInfo

    // Общий статус кабинета — только когда конкретной подписки нет вовсе
    // (гость, список не пришёл). Иначе при нескольких подписках на карточке
    // смешивались бы две: срок от одной, остаток трафика от другой.
    val account = state.subscription.takeIf { current == null }

    val title = current?.displayName ?: account?.tariffName ?: "Подписка"

    val date = subscriptionDate(current?.endDate ?: account?.endDate, userInfo?.expireUnix)
    val daysLeft = date?.daysFrom(java.time.LocalDate.now()) ?: account?.daysLeft

    val usedGb = current?.trafficUsedGb
        ?: account?.trafficUsedGb
        ?: userInfo?.let { info ->
            val total = (info.uploadBytes ?: 0) + (info.downloadBytes ?: 0)
            if (total > 0 || info.totalBytes != null) total / 1_073_741_824.0 else null
        }
    val limitGb = current?.trafficLimitGb
        ?: account?.trafficLimitGb
        ?: userInfo?.totalBytes?.takeIf { it > 0 }?.let { it / 1_073_741_824.0 }

    return SubSummary(
        current = current,
        title = title,
        daysLeft = daysLeft,
        date = date,
        expired = current?.status?.equals("expired", true) == true ||
            account?.status?.equals("expired", true) == true || (daysLeft ?: 0) < 0 ||
            date?.instant?.isAfter(java.time.Instant.now()) == false,
        usedGb = usedGb,
        limitGb = limitGb,
    )
}

/**
 * Карточка подписки: тариф, срок и остаток дней крупно. Подписок несколько —
 * нажимается и открывает выбор; пока VPN поднят, менять подписку нельзя
 * (туннель идёт по серверу текущей, и смена на ходу его рвала), поэтому
 * нажатие объясняет это. Одна подписка — нажатие ведёт в «Тарифы».
 */
@Composable
private fun SubscriptionCard(
    state: HomeUiState,
    sub: SubSummary,
    locked: Boolean,
    onSelectSubscription: (Long) -> Unit,
    onOpenPlans: (() -> Unit)?,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    var menuOpen by remember { mutableStateOf(false) }
    var lockHint by remember { mutableStateOf(false) }
    LaunchedEffect(lockHint) {
        if (lockHint) {
            delay(3000)
            lockHint = false
        }
    }
    val multi = state.subscriptions.size > 1
    val expired = sub.expired
    val limited = sub.limitGb != null && sub.limitGb > 0

    Box(modifier) {
        Column(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(10.dp))
                .background(ink(.05f))
                .animateContentSize()
                .clickable {
                    when {
                        multi -> if (locked) lockHint = true else menuOpen = !menuOpen
                        else -> onOpenPlans?.invoke()
                    }
                }
                .padding(horizontal = 12.dp, vertical = 9.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier.size(28.dp).clip(RoundedCornerShape(8.dp)).background(ink(0.08f)),
                    contentAlignment = Alignment.Center,
                ) { AquaIconView(AquaIcon.Shield, ink(0.8f), size = 18.dp, stroke = 1.5f) }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        sub.title,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = (-0.3).sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        when {
                            lockHint -> "Отключите VPN, чтобы сменить"
                            sub.date != null -> "до ${sub.date.full}"
                            else -> "Срок неизвестен"
                        },
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                        color = if (lockHint) BrandColors.Warning else scheme.onSurfaceVariant,
                        maxLines = 1,
                    )
                }
                Spacer(Modifier.width(10.dp))
                // остаток — компактной меткой: зелёная, на исходе (до недели) жёлтая,
                // истекла — красная
                if (sub.daysLeft != null) {
                    val tint = when {
                        expired -> scheme.error
                        sub.daysLeft <= 7 -> BrandColors.Warning
                        else -> scheme.primary
                    }
                    Text(
                        if (expired) "Истекла" else if (sub.daysLeft == 0) "Сегодня" else "${sub.daysLeft} ${daysWord(sub.daysLeft)}",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = tint,
                        maxLines = 1,
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .background(tint.copy(alpha = 0.14f))
                            .border(1.dp, tint.copy(alpha = 0.32f), RoundedCornerShape(6.dp))
                            .padding(horizontal = 8.dp, vertical = 4.dp),
                    )
                }
                if (multi) {
                    Spacer(Modifier.width(8.dp))
                    AquaIconView(
                        AquaIcon.Chevron,
                        scheme.onSurfaceVariant.copy(alpha = 0.7f),
                        size = 18.dp,
                        stroke = 1.6f,
                        modifier = Modifier.rotate(if (menuOpen && !locked) -90f else 90f),
                    )
                }
            }
            // другие подписки раскрываются здесь же, под текущей
            if (multi && menuOpen && !locked) {
                Spacer(Modifier.height(12.dp))
                androidx.compose.material3.HorizontalDivider(color = ink(0.08f))
                state.subscriptions.forEach { item ->
                    SubscriptionOption(
                        item = item,
                        current = item.id == state.selectedSubscription?.id,
                        onClick = {
                            menuOpen = false
                            onSelectSubscription(item.id)
                        },
                    )
                }
            }
            if (limited) {
                Spacer(Modifier.height(12.dp))
                Row {
                    Text("Трафик", fontSize = 12.sp, color = scheme.onSurfaceVariant)
                    Spacer(Modifier.weight(1f))
                    Text(
                        String.format(Locale.getDefault(), "%.1f / %.0f ГБ", sub.usedGb ?: 0.0, sub.limitGb),
                        fontSize = 12.sp,
                    )
                }
                Spacer(Modifier.height(6.dp))
                LinearProgressIndicator(
                    progress = { ((sub.usedGb ?: 0.0) / (sub.limitGb ?: 1.0)).coerceIn(0.0, 1.0).toFloat() },
                    modifier = Modifier.fillMaxWidth().height(4.dp).clip(RoundedCornerShape(2.dp)),
                    color = scheme.primary,
                    trackColor = ink(0.10f),
                )
            }
        }
    }
}

/** Строка в раскрытой карточке: название, срок и остаток цветом; галочка у текущей. */
@Composable
private fun SubscriptionOption(
    item: com.darkprince.vpn.data.api.dto.SubscriptionListItem,
    current: Boolean,
    onClick: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val date = subscriptionDate(item.endDate)
    val days = date?.daysFrom(java.time.LocalDate.now())
    val (status, tint) = when {
        !item.isActive -> "Неактивна" to scheme.error
        days == null -> "" to scheme.onSurfaceVariant
        days < 0 -> "Истекла" to scheme.error
        days == 0 -> "Сегодня" to BrandColors.Warning
        days <= 7 -> "$days ${daysWord(days)}" to BrandColors.Warning
        else -> "$days ${daysWord(days)}" to scheme.primary
    }
    val until = date?.full
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 8.dp)
            .clip(RoundedCornerShape(18.dp))
            .background(if (current) scheme.primary.copy(alpha = 0.10f) else Color.Transparent)
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                item.displayName,
                fontSize = 16.sp,
                fontWeight = FontWeight.Bold,
                color = if (item.isActive) scheme.onBackground else ink(0.6f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (until != null) {
                Text(
                    if (days != null && days < 0) "закончилась $until" else "до $until",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium,
                    color = scheme.onSurfaceVariant,
                )
            }
        }
        if (status.isNotEmpty()) {
            Text(status, fontSize = 12.5.sp, fontWeight = FontWeight.Bold, color = tint, maxLines = 1)
        }
        Box(Modifier.width(26.dp), contentAlignment = Alignment.CenterEnd) {
            if (current) AquaIconView(AquaIcon.Check, scheme.primary, size = 17.dp, stroke = 2.2f)
        }
    }
}

/** «день», «дня», «дней» — подпись под числом. */
private fun daysWord(days: Int): String {
    val last2 = days % 100
    val last = days % 10
    return when {
        last2 in 11..14 -> "дней"
        last == 1 -> "день"
        last in 2..4 -> "дня"
        else -> "дней"
    }
}

/** Секунды как «00:42:17». */
private fun formatDuration(seconds: Long): String =
    String.format(Locale.US, "%02d:%02d:%02d", seconds / 3600, seconds % 3600 / 60, seconds % 60)

@Composable
private fun UpdateDialog(
    versionName: String,
    notes: String?,
    busy: Boolean,
    error: String?,
    progress: Pair<Long, Long>,
    onInstall: () -> Unit,
    onDismiss: () -> Unit,
) {
    val accent = MaterialTheme.colorScheme.primary
    val (downloaded, total) = progress

    AlertDialog(
        // во время закачки закрывать нечему: файл всё равно докачается
        onDismissRequest = { if (!busy) onDismiss() },
        icon = {
            Box(
                modifier = Modifier
                    .size(46.dp)
                    .clip(CircleShape)
                    .background(accent.copy(alpha = 0.14f))
                    .border(1.dp, accent.copy(alpha = 0.4f), CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Icon(Icons.Default.ArrowUpward, contentDescription = null, tint = accent)
            }
        },
        title = { Text("Вышла версия $versionName") },
        text = {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    text = error
                        ?: notes
                        ?: "Приложение скачает обновление само и передаст его установщику.",
                    style = MaterialTheme.typography.bodySmall,
                    color = if (error != null) MaterialTheme.colorScheme.error
                        else MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (busy) {
                    Spacer(Modifier.height(12.dp))
                    // размер известен не всегда — тогда крутим бесконечную
                    if (total > 0) {
                        LinearProgressIndicator(
                            progress = { downloaded.toFloat() / total },
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = "${formatBytes(downloaded)} из ${formatBytes(total)}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    } else {
                        LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onInstall, enabled = !busy) {
                Text(if (busy) "Качаю…" else if (error != null) "Повторить" else "Обновить")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, enabled = !busy) { Text("Не сейчас") }
        },
    )
}

/**
 * Всплывающее уведомление: компактная таблетка по центру сверху. Появляется
 * поверх экрана и уходит само — вызывающий убирает [notice] через пару
 * секунд. Текст переживает саму таблетку: пока она уезжает, ей нужно что-то
 * рисовать.
 */
@Composable
internal fun NoticeToast(notice: Notice?, modifier: Modifier = Modifier) {
    var last by remember { mutableStateOf<Notice?>(null) }
    if (notice != null) last = notice
    AnimatedVisibility(
        visible = notice != null,
        modifier = modifier,
        enter = slideInVertically(tween(260)) { -it } + fadeIn(tween(200)),
        exit = slideOutVertically(tween(220)) { -it } + fadeOut(tween(160)),
    ) {
        val shown = last ?: return@AnimatedVisibility
        val palette = com.darkprince.vpn.ui.theme.LocalPalette.current
        val tint = if (shown.ok) MaterialTheme.colorScheme.primary else Color(0xFFFF8A80)
        val base = if (palette.isLight) Color.White.copy(alpha = 0.96f) else palette.panel.copy(alpha = 0.92f)
        val shape = RoundedCornerShape(50)
        Row(
            modifier = Modifier
                .padding(horizontal = 24.dp)
                .widthIn(max = 340.dp)
                .drawBehind {
                    // мягкое свечение вокруг таблетки
                    val grow = 6.dp.toPx()
                    drawRoundRect(
                        color = tint.copy(alpha = 0.06f),
                        topLeft = Offset(-grow, -grow),
                        size = Size(size.width + grow * 2, size.height + grow * 2),
                        cornerRadius = androidx.compose.ui.geometry.CornerRadius(size.height / 2 + grow),
                    )
                }
                .shadow(10.dp, shape, ambientColor = Color.Black.copy(alpha = 0.4f), spotColor = Color.Black.copy(alpha = 0.4f))
                .clip(shape)
                .background(base)
                .border(1.dp, tint.copy(alpha = 0.32f), shape)
                .padding(start = 12.dp, end = 18.dp, top = 9.dp, bottom = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                Modifier.size(24.dp).clip(CircleShape).background(tint.copy(alpha = 0.18f)),
                contentAlignment = Alignment.Center,
            ) {
                AquaIconView(
                    if (shown.ok) AquaIcon.Check else AquaIcon.Alert,
                    tint,
                    size = 15.dp,
                    stroke = 2.4f,
                )
            }
            Spacer(Modifier.width(9.dp))
            Text(
                shown.text,
                fontSize = 14.sp,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onBackground,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/**
 * Итог обновления подписки одной строкой.
 *
 * Обновление чаще всего ничего не меняет на экране, и без такой строки
 * нажатие на кнопку выглядит как «ничего не произошло» — что при ошибке
 * сети неотличимо от успеха.
 */
@Composable
internal fun NoticeBar(notice: Notice) {
    val tint = if (notice.ok) MaterialTheme.colorScheme.primary
        else MaterialTheme.colorScheme.error

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 10.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(tint.copy(alpha = 0.12f))
            .padding(horizontal = 12.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            if (notice.ok) Icons.Default.CheckCircle else Icons.Default.ErrorOutline,
            contentDescription = null,
            tint = tint,
            modifier = Modifier.size(16.dp),
        )
        Spacer(Modifier.width(8.dp))
        Text(
            notice.text,
            style = MaterialTheme.typography.bodySmall,
            color = tint,
        )
    }
}

@Composable
private fun ReminderCard(
    card: com.darkprince.vpn.data.api.dto.ReminderCardDto,
    onButton: (com.darkprince.vpn.data.api.dto.ReminderButtonDto) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    GroupCard(modifier) {
        Row(
            modifier = Modifier.padding(start = 16.dp, top = 12.dp, end = 4.dp),
            verticalAlignment = Alignment.Top,
        ) {
            Column(Modifier.weight(1f).padding(top = 4.dp)) {
                Text(card.title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                if (card.body.isNotBlank()) {
                    Spacer(Modifier.height(4.dp))
                    Text(
                        card.body,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            androidx.compose.material3.IconButton(onClick = onDismiss) {
                Icon(
                    androidx.compose.material.icons.Icons.Default.Close,
                    contentDescription = "Закрыть",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp),
                )
            }
        }
        val button = card.button?.takeIf { it.text.isNotBlank() && it.target.isNotBlank() }
        if (button != null) {
            androidx.compose.material3.TextButton(
                onClick = { onButton(button) },
                modifier = Modifier.padding(start = 6.dp, bottom = 4.dp),
            ) { Text(button.text) }
        } else {
            Spacer(Modifier.height(12.dp))
        }
    }
}
