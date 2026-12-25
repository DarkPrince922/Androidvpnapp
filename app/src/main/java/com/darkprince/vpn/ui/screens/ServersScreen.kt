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
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.darkprince.vpn.core.model.ProxyProfile
import com.darkprince.vpn.ui.theme.AquaIcon
import com.darkprince.vpn.ui.theme.AquaIconView
import com.darkprince.vpn.ui.theme.BackgroundScroll
import com.darkprince.vpn.ui.theme.LocalPalette
import com.darkprince.vpn.ui.theme.LoadingDots
import com.darkprince.vpn.ui.theme.ink
import com.darkprince.vpn.ui.theme.leadingEmoji
import com.darkprince.vpn.ui.theme.nameWithoutEmoji
import com.darkprince.vpn.ui.vm.HomeUiState
import kotlinx.coroutines.launch

/** Номера из исходного списка: поиск и сортировка не должны менять выбранный сервер. */
internal fun serverIndices(
    servers: List<ProxyProfile>, pings: Map<String, Long>, query: String, byPing: Boolean,
): List<Int> {
    val words = query.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
    val indices = servers.indices.filter { index ->
        val server = servers[index]
        words.all { word ->
            server.name.contains(word, ignoreCase = true) ||
                server.serverDescription?.contains(word, ignoreCase = true) == true ||
                server.transportParts.any { it.contains(word, ignoreCase = true) }
        }
    }
    if (!byPing) return indices
    return indices.sortedBy { index ->
        when (val ping = pings[servers[index].key]) {
            null -> Long.MAX_VALUE - 1
            else -> if (ping < 0) Long.MAX_VALUE else ping
        }
    }
}

@Composable
internal fun ServerList(
    state: HomeUiState, query: String, onQuery: (String) -> Unit,
    byPing: Boolean, onSort: () -> Unit, onSelectServer: (Int) -> Unit,
    onPing: () -> Unit, onRefresh: () -> Unit, summary: (@Composable () -> Unit)?,
    compact: Boolean, modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    val progress = state.pingProgress
    val indices = remember(state.servers, state.pings, query, byPing) {
        serverIndices(state.servers, state.pings, query, byPing)
    }
    val list = rememberLazyListState()
    val focus = LocalFocusManager.current
    val scope = rememberCoroutineScope()
    val first = if (summary == null) 0 else 1
    LaunchedEffect(compact, first, state.serversSubId) { list.scrollToItem(0) }

    if (summary != null && LocalPalette.current.glowAlpha > 0f) {
        LaunchedEffect(list) {
            snapshotFlow {
                if (list.firstVisibleItemIndex == 0) list.firstVisibleItemScrollOffset
                else list.layoutInfo.viewportSize.height
            }.collect { BackgroundScroll.offset.floatValue = it.toFloat() }
        }
        DisposableEffect(list) {
            onDispose { BackgroundScroll.offset.floatValue = 0f }
        }
    }

    LazyColumn(
        state = list, modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 12.dp, end = 12.dp, bottom = 16.dp),
    ) {
        if (summary != null) {
            item(key = "overview") { Box(Modifier.padding(horizontal = 4.dp)) { summary() } }
        }
        item(key = "tools") {
            Row(Modifier.fillMaxWidth().padding(start = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("Серверы", fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
                Text(progress?.let { "${it.results.size}/${it.total}" } ?: indices.size.toString(),
                    fontSize = 13.sp, maxLines = 1,
                    color = if (progress != null) scheme.primary else scheme.onSurfaceVariant,
                    modifier = Modifier.padding(start = 7.dp).weight(1f))
                ToolIcon(AquaIcon.Sort, if (byPing) "Вернуть порядок подписки" else "По задержке",
                    active = byPing) {
                    onSort()
                }
                ToolIcon(AquaIcon.Speed, "Проверить задержку", busy = progress != null, onClick = onPing)
                ToolIcon(AquaIcon.Refresh, "Обновить подписку", busy = state.loading, onClick = onRefresh)
            }
            ServerSearch(query, onQuery) { scope.launch { list.scrollToItem(first) } }
            Spacer(Modifier.height(6.dp))
        }
        if (indices.isEmpty()) {
            item(key = "empty") {
                val text = when {
                    state.servers.isNotEmpty() -> "Серверы не найдены"
                    state.loading -> "Загружаем серверы…"
                    else -> "Список серверов пуст. Проверьте подписку."
                }
                Text(text, color = scheme.onSurfaceVariant, fontSize = 14.sp,
                    modifier = Modifier.padding(12.dp))
            }
        }
        itemsIndexed(indices, key = { _, index -> index }) { position, index ->
            val server = state.servers[index]
            if (position > 0) {
                HorizontalDivider(
                    Modifier.padding(horizontal = 10.dp), thickness = 1.dp, color = ink(.13f),
                )
            }
            ServerRow(
                server = server,
                selected = index == state.selectedServer,
                ping = (progress?.results ?: state.pings)[server.key],
                checking = progress?.active?.contains(server.key) == true,
                measuring = progress != null,
                compact = compact,
            ) {
                focus.clearFocus()
                onSelectServer(index)
                if (query.isNotEmpty()) onQuery("")
                scope.launch { list.animateScrollToItem(0) }
            }
        }
    }
}

@Composable
private fun ToolIcon(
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
private fun ServerSearch(query: String, onQuery: (String) -> Unit, onFocus: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val focus = LocalFocusManager.current
    val label = "Поиск страны или города"
    val shape = RoundedCornerShape(10.dp)
    BasicTextField(
        value = query, onValueChange = onQuery, singleLine = true,
        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
            .onFocusChanged { if (it.isFocused) onFocus() }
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
                if (query.isNotEmpty()) ToolIcon(AquaIcon.Close, "Очистить поиск") { onQuery("") }
            }
        },
    )
}

/** Дуга постоянной длины видна даже при очень быстром ответе. */
@Composable
private fun MeasuringPing() {
    val transition = rememberInfiniteTransition(label = "ping")
    val angle by transition.animateFloat(
        initialValue = 0f, targetValue = 360f,
        animationSpec = infiniteRepeatable(tween(840, easing = LinearEasing)), label = "rotation",
    )
    val tint = MaterialTheme.colorScheme.primary
    Canvas(Modifier.size(18.dp).semantics {
        contentDescription = "Измеряем пинг"
        progressBarRangeInfo = ProgressBarRangeInfo.Indeterminate
    }.graphicsLayer { rotationZ = angle }) {
        val width = 2.dp.toPx()
        val radius = size.minDimension / 2f - width / 2f
        drawCircle(tint.copy(alpha = .21f), radius, style = Stroke(width))
        drawArc(
            tint, startAngle = -90f, sweepAngle = 226f, useCenter = false,
            topLeft = Offset(width / 2, width / 2), size = Size(radius * 2, radius * 2),
            style = Stroke(width, cap = StrokeCap.Round),
        )
    }
}

private val separator = Regex("\\s+[·•|]\\s+")

@Composable
private fun ServerRow(
    server: ProxyProfile, selected: Boolean, ping: Long?,
    checking: Boolean, measuring: Boolean, compact: Boolean, onClick: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val name = nameWithoutEmoji(server.name)
    val parts = name.split(separator, limit = 2)
    val description = server.serverDescription?.takeIf { it.isNotBlank() }
    val subtitle = listOfNotNull(parts.getOrNull(1), description).distinct().joinToString(" · ")
        .ifBlank { server.transportParts.joinToString(" · ") }
    val tint = if (selected) scheme.primary else scheme.onSurfaceVariant
    Row(
        Modifier.fillMaxWidth().heightIn(min = if (compact) 48.dp else 54.dp)
            .clip(RoundedCornerShape(9.dp))
            .background(if (selected) scheme.primary.copy(alpha = .13f) else Color.Transparent)
            .selectable(selected, role = Role.RadioButton, onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(leadingEmoji(server.name) ?: "🌐", fontSize = 22.sp)
        Spacer(Modifier.width(11.dp))
        Column(Modifier.weight(1f)) {
            Text(if (compact) name else parts.first(), fontSize = 15.sp, fontWeight = FontWeight.Medium,
                color = if (selected) scheme.primary else scheme.onSurface, maxLines = 2,
                overflow = TextOverflow.Ellipsis)
            if (!compact && subtitle.isNotEmpty()) {
                Text(subtitle, color = scheme.onSurfaceVariant, fontSize = 12.sp,
                    maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
        }
        Spacer(Modifier.width(6.dp))
        if (selected) {
            AquaIconView(AquaIcon.Check, scheme.primary, size = 17.dp, stroke = 1.8f)
            Spacer(Modifier.width(7.dp))
        }
        Box(Modifier.widthIn(min = 45.dp), contentAlignment = Alignment.CenterEnd) {
            when {
                ping != null -> Text(
                    if (ping < 0L) "нет" else "$ping мс",
                    fontSize = 13.sp, color = if (ping < 0L) scheme.error else tint,
                )
                checking -> MeasuringPing()
                measuring -> AquaIconView(
                    AquaIcon.Clock, scheme.onSurfaceVariant, size = 17.dp,
                    modifier = Modifier.semantics { contentDescription = "В очереди на замер" },
                )
            }
        }
    }
}
