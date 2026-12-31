package com.darkprince.vpn.ui.screens

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.darkprince.vpn.core.model.ProxyProfile
import com.darkprince.vpn.ui.theme.AquaIcon
import com.darkprince.vpn.ui.theme.AquaIconView
import com.darkprince.vpn.ui.theme.BackgroundScroll
import com.darkprince.vpn.ui.theme.LoadingDots
import com.darkprince.vpn.ui.theme.LocalPalette
import com.darkprince.vpn.ui.theme.ink
import com.darkprince.vpn.ui.theme.leadingEmoji
import com.darkprince.vpn.ui.theme.nameWithoutEmoji
import com.darkprince.vpn.ui.vm.HomeUiState
import kotlinx.coroutines.launch

private enum class ServerMenu { OPTIONS, METHOD, NODE }

@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
internal fun ServerList(
    state: HomeUiState, query: String, onQuery: (String) -> Unit,
    tools: ServerTools, selectedIndex: Int, onSelectServer: (Int) -> Unit,
    onPing: () -> Unit, onRefresh: () -> Unit, summary: (@Composable () -> Unit)?,
    compact: Boolean, modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    val progress = state.pingProgress
    var searching by rememberSaveable(state.serversSubId) { mutableStateOf(false) }
    var order by rememberSaveable { mutableStateOf(ServerOrder.ORIGINAL) }
    var filter by rememberSaveable(state.serversSubId) { mutableStateOf(ServerFilter.ALL) }
    var menu by remember(state.serversSubId) { mutableStateOf<ServerMenu?>(null) }
    var nodeKey by remember { mutableStateOf<String?>(null) }
    val indices = remember(state.servers, state.pings, query, order, filter, tools.favorites) {
        serverIndices(state.servers, state.pings, query, filter, tools.favorites, order)
    }
    val list = rememberLazyListState()
    val focus = LocalFocusManager.current
    val scope = rememberCoroutineScope()
    val closeSearch = {
        focus.clearFocus()
        onQuery("")
        searching = false
    }
    androidx.activity.compose.BackHandler(enabled = searching) { closeSearch() }
    LaunchedEffect(compact, summary == null, state.serversSubId, searching, query, order, filter) {
        list.scrollToItem(0)
    }
    if (summary != null && LocalPalette.current.glowAlpha > 0f) {
        LaunchedEffect(list) {
            snapshotFlow {
                if (list.firstVisibleItemIndex == 0) list.firstVisibleItemScrollOffset
                else list.layoutInfo.viewportSize.height
            }.collect { BackgroundScroll.offset.floatValue = it.toFloat() }
        }
        DisposableEffect(list) { onDispose { BackgroundScroll.offset.floatValue = 0f } }
    }

    when (menu) {
        null -> Unit
        ServerMenu.OPTIONS -> PulseSheet("Серверы", { menu = null }) {
            Text("Показывать", color = scheme.onSurfaceVariant, style = MaterialTheme.typography.labelLarge)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                ServerFilter.entries.forEach { option ->
                    androidx.compose.material3.FilterChip(
                        selected = filter == option, label = { Text(option.title) },
                        onClick = { filter = option; menu = null },
                    )
                }
            }
            Text("Порядок", color = scheme.onSurfaceVariant, modifier = Modifier.padding(vertical = 8.dp),
                style = MaterialTheme.typography.labelLarge)
            ServerOrder.entries.forEach { option ->
                MenuRow(option.title, marked = order == option) { order = option; menu = null }
            }
            HorizontalDivider(Modifier.padding(vertical = 6.dp), color = ink(.1f))
            MenuRow("Проверка · ${tools.method.title}", AquaIcon.Speed) { menu = ServerMenu.METHOD }
            MenuRow(if (state.loading) "Обновление…" else "Обновить подписку", AquaIcon.Refresh,
                enabled = !state.loading) { menu = null; onRefresh() }
        }
        ServerMenu.METHOD -> PulseSheet("Способ проверки", { menu = null }) {
            com.darkprince.vpn.core.model.PingMethod.entries.forEach { method ->
                MenuRow(method.title, subtitle = method.hint, marked = method == tools.method) {
                    menu = null
                    tools.setMethod(method)
                }
            }
        }
        ServerMenu.NODE -> {
            val node = state.servers.firstOrNull { it.key == nodeKey }
            if (node == null) {
                LaunchedEffect(nodeKey) { menu = null }
            } else {
                val favorite = node.key in tools.favorites
                PulseSheet(nameWithoutEmoji(node.name), { menu = null }) {
                    node.serverDescription?.takeIf { it.isNotBlank() }?.let {
                        Text(it, color = scheme.onSurfaceVariant)
                    }
                    Text(node.transportLabel, color = scheme.onSurfaceVariant,
                        style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(vertical = 10.dp))
                    MenuRow(if (favorite) "Убрать из избранного" else "В избранное", AquaIcon.Star) {
                        menu = null
                        tools.toggleFavorite(node.key)
                    }
                    MenuRow("Проверить · ${tools.method.title}", AquaIcon.Speed,
                        subtitle = pingLabel(state.pings[node.key]), enabled = progress == null) {
                        menu = null
                        tools.pingOne(node.key)
                    }
                }
            }
        }
    }

    LazyColumn(
        state = list, modifier = modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 16.dp),
    ) {
        if (summary != null && !searching) item(key = "overview") { summary() }
        stickyHeader(key = "tools") {
            val panel = LocalPalette.current
            val pinned by remember(list) { derivedStateOf { list.firstVisibleItemIndex > 0 } }
            val fill = when {
                summary == null -> panel.panel
                pinned || searching -> panel.background
                else -> Color.Transparent
            }
            if (searching) {
                Box(Modifier.fillMaxWidth().background(fill).padding(horizontal = 16.dp, vertical = 6.dp)) {
                    ServerSearch(query, onQuery, closeSearch)
                }
            } else {
                Row(Modifier.fillMaxWidth().background(fill).padding(start = 20.dp, end = 7.dp)
                    .heightIn(min = 55.dp), verticalAlignment = Alignment.CenterVertically) {
                    Row(Modifier.weight(1f).heightIn(min = 48.dp)
                        .clickable(role = Role.Button, onClickLabel = "Фильтры") { menu = ServerMenu.OPTIONS },
                        verticalAlignment = Alignment.CenterVertically) {
                        Text(if (filter == ServerFilter.ALL) "Серверы" else filter.title,
                            fontWeight = FontWeight.SemiBold, fontSize = 21.sp, letterSpacing = (-.8).sp,
                            maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                        Text(progress?.let { "${it.results.size}/${it.total}" } ?: indices.size.toString(),
                            fontSize = 13.sp, maxLines = 1,
                            color = if (progress != null) scheme.primary else scheme.onSurfaceVariant,
                            modifier = Modifier.padding(start = 7.dp))
                    }
                    ToolIcon(AquaIcon.Search, "Поиск сервера") { searching = true }
                    if (progress == null) {
                        ToolIcon(AquaIcon.Speed, "Проверить серверы · ${tools.method.title}", onClick = onPing)
                    } else {
                        ToolIcon(AquaIcon.Close, "Остановить проверку", active = true, onClick = tools.cancel)
                    }
                    ToolIcon(AquaIcon.Tune, "Фильтры, порядок и обновление",
                        active = order != ServerOrder.ORIGINAL || filter != ServerFilter.ALL,
                        busy = state.loading, onClick = { menu = ServerMenu.OPTIONS })
                }
            }
        }
        if (indices.isEmpty()) {
            item(key = "empty") {
                val text = when {
                    state.servers.isEmpty() && state.loading -> "Загружаем серверы…"
                    state.servers.isEmpty() -> "Список серверов пуст. Проверьте подписку."
                    filter == ServerFilter.FAVORITES && query.isBlank() ->
                        "Удерживайте сервер в списке, чтобы добавить в избранное."
                    else -> "Серверы не найдены"
                }
                Column(Modifier.fillMaxWidth().padding(20.dp)) {
                    Text(text, color = scheme.onSurfaceVariant, fontSize = 14.sp)
                    if (state.servers.isNotEmpty()) {
                        androidx.compose.material3.TextButton(onClick = {
                            filter = ServerFilter.ALL
                            closeSearch()
                        }) { Text("Показать все серверы") }
                    } else if (!state.loading) {
                        androidx.compose.material3.TextButton(onClick = onRefresh) { Text("Обновить подписку") }
                    }
                }
            }
        }
        itemsIndexed(indices, key = { _, index -> index }) { position, index ->
            val server = state.servers[index]
            val checking = progress?.active?.contains(server.key) == true
            val measuring = progress?.targets?.contains(server.key) == true
            if (position > 0) HorizontalDivider(Modifier.padding(horizontal = 20.dp),
                thickness = 1.dp, color = ink(.09f))
            ServerRow(
                server = server,
                selected = index == selectedIndex,
                favorite = server.key in tools.favorites,
                ping = if (checking || measuring) progress?.results?.get(server.key)
                    else progress?.results?.get(server.key) ?: state.pings[server.key],
                checking = checking, measuring = measuring, compact = compact,
                onHold = { focus.clearFocus(); nodeKey = server.key; menu = ServerMenu.NODE },
            ) {
                closeSearch()
                onSelectServer(index)
                scope.launch { list.animateScrollToItem(0) }
            }
        }
    }
}

@Composable
private fun MenuRow(
    title: String, icon: AquaIcon? = null, marked: Boolean = false,
    subtitle: String? = null, enabled: Boolean = true, onClick: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val color = when {
        !enabled -> scheme.onSurfaceVariant
        marked -> scheme.primary
        else -> scheme.onSurface
    }
    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).clip(RoundedCornerShape(12.dp))
        .semantics { if (icon == null) selected = marked }
        .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
        .padding(horizontal = 4.dp, vertical = 9.dp), verticalAlignment = Alignment.CenterVertically) {
        if (icon != null) {
            AquaIconView(icon, color, size = 20.dp)
            Spacer(Modifier.width(10.dp))
        }
        Column(Modifier.weight(1f)) {
            Text(title, color = color, fontWeight = FontWeight.Medium, fontSize = 15.sp)
            if (subtitle != null) Text(subtitle, style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant)
        }
        if (marked) AquaIconView(AquaIcon.Check, scheme.primary, size = 20.dp)
    }
}

@Composable
internal fun ToolIcon(
    icon: AquaIcon, label: String, active: Boolean = false, busy: Boolean = false,
    onClick: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    Box(
        Modifier.size(48.dp).clip(RoundedCornerShape(10.dp))
            .semantics { contentDescription = label }
            .clickable(enabled = !busy, role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        if (busy) LoadingDots(color = scheme.primary)
        else AquaIconView(icon, if (active) scheme.primary else scheme.onSurfaceVariant,
            size = 21.dp, stroke = if (active) 2.2f else 1.65f)
    }
}

@Composable
private fun ServerSearch(query: String, onQuery: (String) -> Unit, onClose: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val focus = LocalFocusManager.current
    val label = "Поиск страны или города"
    val shape = RoundedCornerShape(10.dp)
    val focusRequester = remember { FocusRequester() }
    LaunchedEffect(Unit) { focusRequester.requestFocus() }
    BasicTextField(
        value = query, onValueChange = onQuery, singleLine = true,
        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
            .focusRequester(focusRequester)
            .semantics { contentDescription = label },
        textStyle = MaterialTheme.typography.bodyMedium.copy(color = scheme.onSurface, fontSize = 14.sp),
        cursorBrush = SolidColor(scheme.primary),
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        keyboardActions = KeyboardActions(onSearch = { focus.clearFocus() }),
        decorationBox = { field ->
            Row(
                Modifier.fillMaxWidth().clip(shape).background(ink(.035f))
                    .border(1.dp, ink(.12f), shape).padding(start = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                AquaIconView(AquaIcon.Search, scheme.onSurfaceVariant, size = 19.dp, stroke = 1.6f)
                Spacer(Modifier.width(8.dp))
                Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                    if (query.isEmpty()) Text(label, fontSize = 14.sp, color = scheme.onSurfaceVariant)
                    field()
                }
                ToolIcon(AquaIcon.Close, "Закрыть поиск", onClick = onClose)
            }
        },
    )
}

/** Дуга постоянной длины видна даже при очень быстром ответе. */
@Composable
internal fun Spinner(diameter: Dp, tint: Color) {
    val transition = rememberInfiniteTransition(label = "ping")
    val angle by transition.animateFloat(
        initialValue = 0f, targetValue = 360f,
        animationSpec = infiniteRepeatable(tween(840, easing = LinearEasing)), label = "rotation",
    )
    Canvas(Modifier.size(diameter).semantics {
        progressBarRangeInfo = ProgressBarRangeInfo.Indeterminate
    }.graphicsLayer { rotationZ = angle }) {
        val width = (if (diameter > 20.dp) 2.5.dp else 2.dp).toPx()
        val radius = size.minDimension / 2f - width / 2f
        drawCircle(tint.copy(alpha = .21f), radius, style = Stroke(width))
        drawArc(
            tint, startAngle = -90f, sweepAngle = 226f, useCenter = false,
            topLeft = Offset(width / 2, width / 2), size = Size(radius * 2, radius * 2),
            style = Stroke(width, cap = StrokeCap.Round),
        )
    }
}

@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
private fun ServerRow(
    server: ProxyProfile, selected: Boolean, favorite: Boolean, ping: Long?,
    checking: Boolean, measuring: Boolean, compact: Boolean, onHold: () -> Unit, onClick: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val label = remember(server.name, server.serverDescription) { serverLabel(server.name, server.serverDescription) }
    val tint = if (selected) scheme.primary else scheme.onSurfaceVariant
    val extra = label.subtitle.ifBlank { if (label.network == null) server.transportLabel else "" }
    val tag = label.network?.takeUnless { label.title.contains(it, true) || extra.contains(it, true) }
    val scaled = androidx.compose.ui.platform.LocalDensity.current.fontScale > 1.2f
    Row(Modifier.fillMaxWidth().heightIn(min = if (compact) 48.dp else 57.dp)
        .semantics { this.selected = selected }
        .combinedClickable(role = Role.RadioButton, onClick = onClick,
            onLongClick = onHold, onLongClickLabel = "Действия с сервером")
        .padding(horizontal = 20.dp, vertical = if (compact) 6.dp else 7.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Box {
            ServerFlag(leadingEmoji(server.name), compact)
            if (selected) {
                Box(Modifier.align(Alignment.BottomEnd).offset(3.dp, 2.dp)
                    .size(16.dp).background(LocalPalette.current.background, CircleShape)
                    .padding(1.6.dp).background(scheme.primary, CircleShape),
                    contentAlignment = Alignment.Center) {
                    AquaIconView(AquaIcon.Check, scheme.onPrimary, size = 10.dp, stroke = 3f)
                }
            }
        }
        Spacer(Modifier.width(if (compact) 12.dp else 15.dp))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(if (compact) nameWithoutEmoji(server.name) else label.title,
                    fontSize = if (compact) 14.sp else 16.sp, fontWeight = FontWeight.Medium,
                    letterSpacing = (-.4).sp, lineHeight = 20.sp,
                    color = if (selected) scheme.primary else scheme.onSurface, maxLines = 2,
                    overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                if (favorite) AquaIconView(AquaIcon.Star, scheme.primary, size = 15.dp,
                    modifier = Modifier.padding(start = 4.dp).semantics { contentDescription = "В избранном" })
            }
            if (!compact && (extra.isNotEmpty() || tag != null)) {
                Row(Modifier.padding(top = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (extra.isNotEmpty()) Text(extra, color = scheme.onSurfaceVariant, fontSize = 12.sp,
                        lineHeight = 15.sp, letterSpacing = (-.1).sp, maxLines = 2,
                        style = MaterialTheme.typography.bodySmall.copy(lineBreak = androidx.compose.ui.text.style.LineBreak.Heading),
                        modifier = Modifier.weight(1f, fill = false), overflow = TextOverflow.Ellipsis)
                    if (tag != null) {
                        if (extra.isNotEmpty()) Spacer(Modifier.width(6.dp))
                        Text(tag, fontSize = 10.sp, lineHeight = 13.sp, fontWeight = FontWeight.Medium,
                            color = scheme.onSurfaceVariant, maxLines = 1,
                            modifier = Modifier.background(ink(.09f), RoundedCornerShape(4.dp))
                                .padding(horizontal = 4.dp, vertical = 1.dp))
                    }
                }
            }
        }
        Spacer(Modifier.width(7.dp))
        Row(Modifier.widthIn(min = 60.dp), horizontalArrangement = Arrangement.End,
            verticalAlignment = Alignment.CenterVertically) {
            when {
                checking -> Box(Modifier.semantics { contentDescription = "Измеряем пинг" }) { Spinner(18.dp, scheme.primary) }
                ping != null && ping >= 0 -> {
                    Text(pingLabel(ping), fontSize = 13.sp, fontWeight = FontWeight.Medium,
                        color = tint, letterSpacing = (-.23).sp)
                    if (!scaled) {
                        Spacer(Modifier.width(7.dp))
                        SignalBars(ping, tint)
                    }
                }
                ping != null -> Text(if (ping == -1L) "Тайм-аут" else "н/д",
                    modifier = Modifier.semantics { contentDescription = pingLabel(ping) },
                    color = if (ping == -1L) scheme.error else scheme.onSurfaceVariant, fontSize = 12.sp)
                measuring -> AquaIconView(AquaIcon.Clock, scheme.onSurfaceVariant, size = 17.dp,
                    modifier = Modifier.semantics { contentDescription = "В очереди на замер" })
                else -> Text("—", color = ink(.42f), fontSize = 14.sp,
                    modifier = Modifier.semantics { contentDescription = "Ещё не проверен" })
            }
        }
    }
}

@Composable
private fun SignalBars(ping: Long, tint: Color) {
    val lit = when { ping < 65 -> 4; ping < 130 -> 3; ping < 240 -> 2; else -> 1 }
    Canvas(Modifier.size(16.dp, 13.dp)) {
        repeat(4) { i ->
            val w = size.width / 7
            val h = size.height * (.28f + i * .24f)
            drawRoundRect(tint.copy(alpha = if (i < lit) 1f else .24f),
                topLeft = Offset(i * w * 2, size.height - h), size = Size(w, h),
                cornerRadius = androidx.compose.ui.geometry.CornerRadius(w / 3))
        }
    }
}

@Composable
private fun ServerFlag(emoji: String?, compact: Boolean) {
    val code = remember(emoji) {
        emoji?.codePoints()?.toArray()?.takeIf { it.size == 2 && it.all { c -> c in 0x1F1E6..0x1F1FF } }
            ?.map { ('A'.code + it - 0x1F1E6).toChar() }?.joinToString("")
    }
    val sizeDp = if (compact) 28.dp else 33.dp
    val flag = remember(code) { flagColors[code] }
    val line = ink(.14f)
    Box(Modifier.size(sizeDp).clip(CircleShape).background(ink(.06f)).border(0.7.dp, line, CircleShape),
        contentAlignment = Alignment.Center) {
        if (flag == null) {
            Text(emoji ?: "🌐", fontSize = 21.sp, lineHeight = 25.sp, maxLines = 1)
        } else Canvas(Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            when (code) {
                "TW" -> {
                    drawRect(flag.last())
                    drawRect(flag.first(), size = Size(.55f * w, .5f * h))
                    val center = Offset(.32f * w, .29f * h)
                    repeat(6) { n ->
                        val a = Math.PI * n / 6
                        val d = Offset(kotlin.math.cos(a).toFloat(), kotlin.math.sin(a).toFloat()) * (w * .13f)
                        drawLine(Color.White, center - d, center + d, .75.dp.toPx())
                    }
                    drawCircle(Color.White, .079f * w, center)
                }
                "FI", "SE", "DK" -> {
                    drawRect(flag.first())
                    drawRect(flag.last(), Offset(0f, .405f*h), Size(w, .19f*h))
                    drawRect(flag.last(), Offset(.325f*w, 0f), Size(.19f*w, h))
                }
                "FR", "IT", "BE", "IE" -> flag.forEachIndexed { i, color ->
                    drawRect(color, Offset(i * w/flag.size, 0f), Size(w/flag.size + 1f, h))
                }
                else -> flag.forEachIndexed { i, color ->
                    drawRect(color, Offset(0f, i * h/flag.size), Size(w, h/flag.size + 1f))
                }
            }
        }
    }
}

private val flagColors = mapOf(
    "DE" to listOf(Color(0xFF17171A), Color(0xFFE63332), Color(0xFFFFC42E)),
    "NL" to listOf(Color(0xFFCB2D3F), Color.White, Color(0xFF1748AD)),
    "AT" to listOf(Color(0xFFED2847), Color.White, Color(0xFFED2847)),
    "PL" to listOf(Color.White, Color(0xFFEC2D51)),
    "FI" to listOf(Color.White, Color(0xFF16449F)),
    "SE" to listOf(Color(0xFF08649F), Color(0xFFFFCE02)),
    "DK" to listOf(Color(0xFFCA1935), Color.White),
    "RU" to listOf(Color.White, Color(0xFF1E50BB), Color(0xFFE53736)),
    "FR" to listOf(Color(0xFF113FB1), Color.White, Color(0xFFEF3646)),
    "IT" to listOf(Color(0xFF008C48), Color.White, Color(0xFFCE2B37)),
    "BE" to listOf(Color(0xFF111112), Color(0xFFFFDC32), Color(0xFFEF3340)),
    "IE" to listOf(Color(0xFF169B62), Color.White, Color(0xFFFF883E)),
    "TW" to listOf(Color(0xFF112593), Color(0xFFEA2334)),
    "UA" to listOf(Color(0xFF1263C1), Color(0xFFFFD734)),
)
