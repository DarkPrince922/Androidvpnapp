package com.darkprince.vpn.ui.theme

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Неподвижная миниатюра волны для заголовков и выбора темы. */
@Composable
internal fun PulseRibbon(modifier: Modifier, palette: AppPalette = LocalPalette.current) {
    val ink = palette.scheme.primary
    val flare = if (palette == PulsePalette) Color(0xFFFFB079) else palette.scheme.secondary
    Spacer(modifier.drawWithCache {
        val brush = Brush.horizontalGradient(
            0f to ink.copy(alpha = 0f), .22f to ink, .42f to flare, .58f to ink,
            .76f to flare, 1f to ink.copy(alpha = 0f), endX = 120f,
        )
        val threads = Path()
        repeat(17) {
            val t = it / 16f
            threads.moveTo(0f, 20f + 6*t)
            threads.cubicTo(27f, 18f - 19*t, 29f, 4f + 40*t, 56f, 21f)
            threads.cubicTo(83f, 38f - 40*t, 84f, 6f + 9*t, 120f, 20f + 4*t)
        }
        val stroke = Stroke(width = .64f)
        val glow = Stroke(width = 5f)
        onDrawBehind {
            withTransform({ scale(size.width / 120f, size.height / 42f, Offset.Zero) }) {
                drawPath(threads, brush, style = glow, alpha = .09f)
                drawPath(threads, brush, style = stroke, alpha = .92f)
            }
        }
    })
}

@Composable
internal fun PulseTitle(text: String) {
    Row(
        Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 4.dp).heightIn(min = 52.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(text, modifier = Modifier.semantics { heading() }, fontSize = 34.sp,
            fontWeight = FontWeight.SemiBold, letterSpacing = (-1.35).sp, lineHeight = 40.sp)
        Spacer(Modifier.weight(1f))
        if (LocalDensity.current.fontScale < 1.4f) {
            PulseRibbon(Modifier.width(90.dp).height(40.dp))
        }
    }
}

@Composable
internal fun PulseSection(text: String, modifier: Modifier = Modifier) {
    Text(text, modifier = modifier.semantics { heading() },
        fontSize = 20.sp, lineHeight = 26.sp, fontWeight = FontWeight.SemiBold,
        letterSpacing = (-.65).sp)
}

@Composable
internal fun PulseGroup(
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp))
        .background(LocalPalette.current.glassFill), content = content)
}

@Composable
internal fun PulseAction(
    text: String,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Button(onClick = onClick, enabled = enabled, shape = RoundedCornerShape(16.dp),
        modifier = modifier.fillMaxWidth().heightIn(min = 52.dp),
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 13.dp)) {
        Text(text, fontSize = 16.sp, fontWeight = FontWeight.SemiBold,
            letterSpacing = (-.3).sp, textAlign = TextAlign.Center)
    }
}


/** Светлые фоны требуют более тёмного текста статусов. */
internal object PulseStatus {
    val Success: Color
        @Composable get() = if (LocalPalette.current.isLight) Color(0xFF00674B) else BrandColors.Success
    val Warning: Color
        @Composable get() = if (LocalPalette.current.isLight) Color(0xFF844800) else BrandColors.Warning
    val Danger: Color
        @Composable get() = MaterialTheme.colorScheme.error
}
