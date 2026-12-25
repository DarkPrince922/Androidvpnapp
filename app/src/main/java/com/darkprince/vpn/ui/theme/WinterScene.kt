package com.darkprince.vpn.ui.theme

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.repeatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import com.darkprince.vpn.R

@Composable
internal fun WinterScene(modifier: Modifier = Modifier) {
    val snow = painterResource(R.drawable.winter_snow)
    val phase = remember { Animatable(0f) }
    LaunchedEffect(phase) {
        phase.animateTo(
            1f,
            repeatable(iterations = 2, animation = tween(12_000, easing = LinearEasing)),
        )
    }

    Box(modifier.widthIn(max = 480.dp).fillMaxWidth().aspectRatio(5f).clipToBounds()) {
        // Два одинаковых слоя снега движутся друг за другом за ёлкой.
        // Меняем только сдвиг слоёв без повторной компоновки экрана.
        repeat(2) { index ->
            Image(
                painter = snow,
                contentDescription = null,
                contentScale = ContentScale.FillBounds,
                modifier = Modifier.matchParentSize().graphicsLayer {
                    translationY = (phase.value - index) * size.height
                },
            )
        }
        Image(
            painter = painterResource(R.drawable.winter_scene),
            contentDescription = null,
            contentScale = ContentScale.FillBounds,
            modifier = Modifier.matchParentSize(),
        )
    }
}
