package com.darkprince.vpn.ui.theme

import androidx.compose.animation.core.animateFloat
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.util.concurrent.ConcurrentHashMap

/**
 * «Аква»: общие кирпичики — стекло, тонкие линейные значки и нижняя панель.
 */

/**
 * Цвет текста и линий поверх стекла с заданной прозрачностью. На тёмных темах
 * это почти белый, на светлых — тёмно-синий: белый на светлом не читается.
 */
@Composable
@androidx.compose.runtime.ReadOnlyComposable
fun ink(alpha: Float): Color = MaterialTheme.colorScheme.onBackground.copy(alpha = alpha)

/**
 * Матовое стекло: заливка и контур из темы. Настоящего размытия того, что
 * лежит под карточкой, нет — и не нужно: под ней мягкие пятна фона, а размыть
 * размытое незачем.
 */
@Composable
fun Modifier.glass(shape: Shape = RoundedCornerShape(28.dp)): Modifier {
    val palette = LocalPalette.current
    return this
        .clip(shape)
        .background(palette.glassFill)
        .border(1.dp, palette.glassBorder, shape)
}

/**
 * Тонкие линейные значки. Все нарисованы в сетке 24×24 одним контуром и
 * красятся цветом текста; толщину линии задаёт место: на нижней панели она
 * 1,5, на крупном диске подключения — 1,2.
 */
enum class AquaIcon(val d: String) {
    Home("M3 10 12 2l9 8v9a2 2 0 0 1-2 2h-4v-8H9v8H5a2 2 0 0 1-2-2Z"),
    Servers(
        "M6 4H18a2 2 0 0 1 2 2V8a2 2 0 0 1-2 2H6a2 2 0 0 1-2-2V6a2 2 0 0 1 2-2Z" +
            "M6 14H18a2 2 0 0 1 2 2V18a2 2 0 0 1-2 2H6a2 2 0 0 1-2-2V16a2 2 0 0 1 2-2Z" +
            "M8 7h.01M8 17h.01"
    ),
    Plans("M2 7l10-5 10 5-10 5zM2 12l10 5 10-5M2 17l10 5 10-5"),
    Tune("M3 5h4m4 0h10M3 12h10m4 0h4M3 19h5m4 0h9M7 5a2 2 0 1 1 4 0a2 2 0 1 1-4 0M13 12a2 2 0 1 1 4 0a2 2 0 1 1-4 0M8 19a2 2 0 1 1 4 0a2 2 0 1 1-4 0"),
    Date("M5 5h14a2 2 0 0 1 2 2v12a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2V7a2 2 0 0 1 2-2M3 10h18M8 3v4M16 3v4"),
    Star("M12 2l3 6.6 7 .9-5.2 5 .9 7-5.7-3.3-6 3.3 1-7-5-5 7-.9Z"),
    Cart("M4 5h2l2 11h10l2-8H7M8.5 19.5a1 1 0 1 0 2 0a1 1 0 1 0-2 0M16 19.5a1 1 0 1 0 2 0a1 1 0 1 0-2 0"),
    Wallet("M6 6H18a3 3 0 0 1 3 3V16a3 3 0 0 1-3 3H6a3 3 0 0 1-3-3V9a3 3 0 0 1 3-3ZM16 12.5h2M3 10h18"),
    Gear(
        "M10 2h4l.6 2.4 2 .9 2.2-1.1 2.6 3.7-1.6 1.8.2 2.3 2 1.6-1.4 4.1-2.6-.1-1.6 1.4-.2 2.5-4.2.9-1.4-2.1-2.2-.5-2.1 1.2-3-3.1.9-2.4-.9-2-2.4-.8.5-4.3 2.4-.4L5 6.3l-.2-2.1L8 3l1.2 1z" +
            "M8.5 12a3.5 3.5 0 1 0 7 0a3.5 3.5 0 1 0-7 0"
    ),
    Shield("M12 3l7 3v5c0 5-3 8-7 10-4-2-7-5-7-10V6z"),
    ShieldCheck("M12 3l7 3v5c0 5-3 8-7 10-4-2-7-5-7-10V6zM9 12l2.2 2.2L15.5 10"),
    Power("M18.36 6.64a9 9 0 1 1-12.73 0M12 2v10"),
    Check("M5 12.5l4.5 4.5L19 7.5"),
    Chevron("M9 5l7 7-7 7"),
    Down("M12 4v16M5 13l7 7 7-7"),
    Up("M12 20V4M5 11l7-7 7 7"),
    Bolt("M13 3L5 13.5h6L10 21l8-10.5h-6z"),
    Collapse("M4 3l8 6 8-6M4 21l8-6 8 6"),
    Expand("M4 9l8-6 8 6M4 15l8 6 8-6"),
    Sort("M4 6h16M4 12h11M4 18h6"),
    Close("M6 6l12 12M6 18 18 6"),
    Search("M4.5 11a6.5 6.5 0 1 0 13 0a6.5 6.5 0 1 0-13 0M16 16l4.5 4.5"),
    Refresh("M20 12a8 8 0 1 1-2.3-5.6M20 4v5h-5"),
    Clock("M21 12a9 9 0 1 1-18 0 9 9 0 1 1 18 0M12 7v5l3 2"),
    Speed("M4 16a8 8 0 1 1 16 0M12 16l4-5"),
    More("M5 12h.01M12 12h.01M19 12h.01"),
    Alert("M12 6v7M12 17.5h.01"),
    Phone("M8 3h8a1.5 1.5 0 0 1 1.5 1.5v15A1.5 1.5 0 0 1 16 21H8a1.5 1.5 0 0 1-1.5-1.5v-15A1.5 1.5 0 0 1 8 3ZM11 18h2"),
    Backspace("M20 6H9l-6 6 6 6h11a1 1 0 0 0 1-1V7a1 1 0 0 0-1-1ZM15 10l-4 4M11 10l4 4");

    fun vector(stroke: Float): ImageVector =
        cache.getOrPut(this to stroke) {
            ImageVector.Builder(
                name = name,
                defaultWidth = 24.dp,
                defaultHeight = 24.dp,
                viewportWidth = 24f,
                viewportHeight = 24f,
            ).addPath(
                pathData = addPathNodes(d),
                stroke = SolidColor(Color.Black),
                strokeLineWidth = stroke,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            ).build()
        }

    private companion object {
        val cache = ConcurrentHashMap<Pair<AquaIcon, Float>, ImageVector>()
    }
}

@Composable
fun AquaIconView(
    icon: AquaIcon,
    tint: Color,
    modifier: Modifier = Modifier,
    size: Dp = 22.dp,
    stroke: Float = 1.5f,
) {
    Icon(
        imageVector = icon.vector(stroke),
        contentDescription = null,
        tint = tint,
        modifier = modifier.size(size),
    )
}

/** Сколько места внизу экрана занимает плавающая панель: списки оставляют его пустым в конце. */
val LocalBottomInset = androidx.compose.runtime.compositionLocalOf { 0.dp }

/** Экран может спрятать панель (своя клавиатура и т. п.), выставив значение в true. */
val LocalNavHidden = androidx.compose.runtime.compositionLocalOf<androidx.compose.runtime.MutableState<Boolean>?> { null }

data class AquaNavItem(val route: String, val label: String, val icon: AquaIcon)

val BottomBarHeight = 62.dp

@Composable
fun AquaNavBar(
    items: List<AquaNavItem>,
    selectedIndex: Int,
    connected: Boolean,
    onSelect: (AquaNavItem) -> Unit,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    val panel = LocalPalette.current.panel
    Row(modifier.fillMaxWidth().background(panel).drawBehind {
        drawLine(scheme.onSurface.copy(alpha = .09f), Offset.Zero, Offset(size.width, 0f), 1.dp.toPx())
    }
        .navigationBarsPadding().height(BottomBarHeight)) {
        items.forEachIndexed { index, item ->
            val selected = index == selectedIndex
            val color = if (selected) scheme.primary else scheme.onSurfaceVariant
            Column(
                Modifier.weight(1f).fillMaxSize()
                    .selectable(selected, role = Role.Tab, onClick = { onSelect(item) }),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                val icon = when {
                    item.icon == AquaIcon.Cart -> AquaIcon.Plans
                    connected && item.icon == AquaIcon.Home && LocalPalette.current != PulsePalette -> AquaIcon.ShieldCheck
                    else -> item.icon
                }
                AquaIconView(icon, color, size = 22.dp, stroke = if (selected) 2f else 1.65f)
                Spacer(Modifier.height(3.dp))
                Text(item.label, color = color, fontSize = 11.sp, lineHeight = 14.sp,
                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

/** Стеклянное поле поиска: значок слева, подсказка, клавиша «Поиск» на клавиатуре. */
@Composable
fun GlassSearchField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier,
    onSearch: () -> Unit = {},
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(46.dp)
            .glass(RoundedCornerShape(23.dp))
            .padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        AquaIconView(AquaIcon.Search, ink(0.6f), size = 19.dp, stroke = 1.6f)
        Spacer(Modifier.width(10.dp))
        Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
            if (value.isEmpty()) Text(placeholder, fontSize = 14.sp, color = ink(0.5f))
            androidx.compose.foundation.text.BasicTextField(
                value = value,
                onValueChange = onValueChange,
                singleLine = true,
                textStyle = androidx.compose.ui.text.TextStyle(
                    color = MaterialTheme.colorScheme.onBackground,
                    fontSize = 14.sp,
                ),
                cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(
                    imeAction = androidx.compose.ui.text.input.ImeAction.Search,
                ),
                keyboardActions = androidx.compose.foundation.text.KeyboardActions(onSearch = { onSearch() }),
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}


/**
 * Загрузка: стеклянная капсула по центру с тремя пульсирующими точками и
 * подписью, что именно грузится. Заменяет голый крутящийся круг.
 */
@Composable
fun LoadingCapsule(text: String, modifier: Modifier = Modifier, fullScreen: Boolean = false) {
    val transition = androidx.compose.animation.core.rememberInfiniteTransition(label = "loading")
    val phase by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = androidx.compose.animation.core.infiniteRepeatable(
            androidx.compose.animation.core.tween(1000, easing = androidx.compose.animation.core.LinearEasing),
        ),
        label = "loadingPhase",
    )
    val accent = MaterialTheme.colorScheme.primary
    Box(
        if (fullScreen) modifier.fillMaxSize() else modifier.fillMaxWidth().padding(top = 36.dp),
        contentAlignment = if (fullScreen) Alignment.Center else Alignment.TopCenter,
    ) {
        Row(
            modifier = Modifier
                // мягкое свечение вокруг капсулы
                .drawBehind {
                    val grow = 7.dp.toPx()
                    drawRoundRect(
                        color = accent.copy(alpha = 0.06f),
                        topLeft = Offset(-grow, -grow),
                        size = Size(size.width + grow * 2, size.height + grow * 2),
                        cornerRadius = CornerRadius(size.height / 2 + grow),
                    )
                }
                .glass(RoundedCornerShape(50))
                .padding(start = 20.dp, end = 22.dp, top = 13.dp, bottom = 13.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.CenterVertically) {
                repeat(3) { i ->
                    val x = (phase + i / 3f) % 1f
                    val a = 0.3f + 0.7f * (if (x < 0.5f) x * 2f else (1f - x) * 2f)
                    Box(Modifier.size(9.dp).clip(CircleShape).background(accent.copy(alpha = a)))
                }
            }
            Spacer(Modifier.width(14.dp))
            Text(text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
        }
    }
}


/**
 * Фильтр одной капсулой: части равной ширины (до четырёх) или, если их
 * больше, по размеру подписи с прокруткой вбок. Выбранная — акцентом.
 */
@Composable
fun <T> GlassSegments(
    items: List<Pair<T, String>>,
    selected: T,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    val scrolls = items.size > 4
    Row(
        modifier = modifier
            .fillMaxWidth()
            .glass(RoundedCornerShape(20.dp))
            .then(if (scrolls) Modifier.horizontalScroll(androidx.compose.foundation.rememberScrollState()) else Modifier)
            .padding(4.dp),
    ) {
        items.forEach { (key, label) ->
            val isSelected = key == selected
            Box(
                modifier = Modifier
                    .then(if (scrolls) Modifier else Modifier.weight(1f))
                    .clip(RoundedCornerShape(16.dp))
                    .background(if (isSelected) scheme.primary.copy(alpha = 0.14f) else Color.Transparent)
                    .border(
                        1.dp,
                        if (isSelected) scheme.primary.copy(alpha = 0.4f) else Color.Transparent,
                        RoundedCornerShape(16.dp),
                    )
                    .clickable { onSelect(key) }
                    .padding(vertical = 8.dp, horizontal = if (scrolls) 14.dp else 2.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    label,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    softWrap = false,
                    color = if (isSelected) scheme.primary else ink(0.6f),
                )
            }
        }
    }
}


/**
 * Маленький индикатор из трёх пульсирующих точек — для кнопок, чипов и
 * значков, где капсула с подписью не поместится. Парный к [LoadingCapsule].
 */
@Composable
fun LoadingDots(
    modifier: Modifier = Modifier,
    color: Color = MaterialTheme.colorScheme.primary,
    dotSize: Dp = 5.dp,
) {
    val transition = androidx.compose.animation.core.rememberInfiniteTransition(label = "dots")
    val phase by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = androidx.compose.animation.core.infiniteRepeatable(
            androidx.compose.animation.core.tween(1000, easing = androidx.compose.animation.core.LinearEasing),
        ),
        label = "dotsPhase",
    )
    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(dotSize * 0.7f),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        repeat(3) { i ->
            val x = (phase + i / 3f) % 1f
            val a = 0.3f + 0.7f * (if (x < 0.5f) x * 2f else (1f - x) * 2f)
            Box(Modifier.size(dotSize).clip(CircleShape).background(color.copy(alpha = a)))
        }
    }
}
