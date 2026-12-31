package com.darkprince.vpn.ui.theme

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.repeatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.vector.PathParser

// Та же векторная иллюстрация, что в настольном клиенте. Разбираем контуры один раз.
private fun path(data: String) = PathParser().parsePathString(data).toPath()

@Composable
internal fun PrinceMark(modifier: Modifier) {
    val tint = MaterialTheme.colorScheme.primary
    Spacer(modifier.drawWithCache {
        val mark = path("M7 0 33 16v10L5 41l-4-3V15L8 10l10 6v7l-6 4v-8l-5-3v17l20-11v-3L7 7zM19 35l6-3.4v6L19 41z")
        onDrawBehind {
            withTransform({ scale(size.width / 35f, size.height / 41f, Offset.Zero) }) {
                drawPath(mark, tint)
            }
        }
    })
}

private object Landscape {
    val pine = path("M0 0-3 10-1 9-5 17-2 16-7 25-3 23-8 32-4 30-10 41-1 39-1 44H1V39L10 41 4 30 8 32 3 23 7 25 2 16 5 17 1 9 3 10Z")
    val clouds = path("M0 52l58-4 66 5-49 1ZM91 62l118 1-78 2ZM288 76l94-4 91 2-59 2ZM367 42l79-4 34 3Z")
    val far = path("M0 95 59 58 100 79 124 72 176 98 264 65 299 83 332 86 374 56 407 67 453 43 480 60V196H0Z")
    val rock = path("M0 93 98 54 144 87 160 80 175 67 189 61 214 35 227 50 235 48 262 82 275 81 302 101 334 117 360 94 418 53 480 77V196H0Z")
    val snow = path("M214 35 189 61 175 67 160 80 146 99 178 79 171 91 204 62 201 74 214 54 222 62 230 74 239 70 256 87 235 48 227 50ZM98 54 63 77 91 66 87 73 97 63 117 77 110 64ZM418 53 375 84 407 68 403 77 417 63 437 74Z")
    val shade = path("M214 35 227 50 235 48 262 82 275 81 302 101 342 118 278 118 256 101 273 105 250 83 232 58 228 66ZM199 84l11-12-6 28-45 18Z")
    val ridge = path("M0 80 41 65 114 108 142 101 182 117 213 99 222 101 267 128 310 117 333 97 377 111 449 66 480 74V196H0Z")
    val mid = path("M0 83 74 109 118 115 207 145 252 137 316 144 426 92 481 80V196H0Z")
    val lake = path("M61 151 359 149 480 146V196H0Z")
    val reflection = path("m227 152 114-1 22 2Zm27 5 76-1 29 1Zm24 5 47-2 23 2Zm-13 6 69-2 7 2Zm8 9 43-3 21 3Z")
    val shore = path("M0 125 82 133 137 154 209 162 55 172 0 177ZM480 117 395 141 357 156 305 161 480 164Z")
    val bank = path("M0 137 112 173 224 192 286 196H0ZM480 133 412 159 373 177 287 196H480Z")

    private fun woods(seed: Int, vararg points: Pair<Int, Int>): Path {
        val random = kotlin.random.Random(seed)
        val forest = Path()
        for (i in 1 until points.size) {
            val (x0, y0) = points[i - 1]
            val (x1, y1) = points[i]
            var x = x0
            while (x < x1) {
                val y = y0 + (y1 - y0) * (x - x0).toFloat() / (x1 - x0)
                val edge = kotlin.math.abs(x - 240) / 240f
                val k = (0.12f + edge * edge * 1.3f) * random.nextDouble(.44, 1.0).toFloat()
                val tree = Path().apply {
                    addPath(pine)
                    transform(androidx.compose.ui.graphics.Matrix().apply { scale(k, k) })
                }
                forest.addPath(tree, Offset(x.toFloat(), y - 41f * k + 1))
                x += (7 * k).toInt().coerceAtLeast(2)
            }
        }
        return forest
    }

    val pines = woods(12, 0 to 125, 82 to 133, 137 to 154, 197 to 161)
    val rightPines = woods(31, 310 to 161, 357 to 156, 395 to 141, 480 to 117)
    val trees = woods(15, 0 to 137, 112 to 173, 202 to 189)
    val rightTrees = woods(62, 338 to 185, 373 to 177, 412 to 159, 480 to 133)
}

@Composable
internal fun AlpineScene(modifier: Modifier, winter: Boolean = true) {
    Box(modifier.clipToBounds()) {
        AlpineView(Modifier.matchParentSize(), winter)
        if (winter) Snowfall()
    }
}

// Два одинаковых слоя снега. Движение останавливается после двух циклов,
// и каждый кадр сдвигает только снег, не перерисовывая горы и список.
@Composable
private fun BoxScope.Snowfall() {
    val phase = remember { Animatable(0f) }
    LaunchedEffect(phase) {
        phase.animateTo(1f, repeatable(2, tween(12_000, easing = LinearEasing)))
    }
    repeat(2) { layer ->
        Spacer(Modifier.matchParentSize().graphicsLayer {
            translationY = size.height * (phase.value - layer)
        }.drawWithCache {
            val rng = kotlin.random.Random(2027)
            val points = List(87) { Offset(rng.nextFloat() * size.width, rng.nextFloat() * size.height) }
            val scale = size.width / 480f
            onDrawBehind {
                points.forEachIndexed { index, p ->
                    val r = if (index % 5 == 0) 1.8f else 1.1f
                    drawCircle(Color.White, r * scale, p, alpha = if (index % 3 == 0) .85f else .56f)
                }
            }
        })
    }
}

@Composable
private fun AlpineView(modifier: Modifier, winter: Boolean) {
    val palette = LocalPalette.current
    Spacer(modifier.drawWithCache {
        val sunset = palette.id == "sunset"
        val day = palette.isLight
        fun tone(night: Long, warm: Long, light: Long) = Color(when {
            sunset -> warm
            day -> light
            else -> night
        })
        val sky = Brush.verticalGradient(listOf(
            tone(0xFF122143, 0xFF532D57, 0xFF80B8E5),
            tone(0xFF96B1C7, 0xFFFFB26D, 0xFFE9F6FF)
        ), endY = 152f)
        val moon = tone(0xFFFFF3CC, 0xFFFFDE97, 0xFFFFF9CC)
        val ridgeColor = tone(0xFF3C5974, 0xFF744661, 0xFF7895B1)
        val water = Brush.verticalGradient(listOf(tone(0xFF97BEC7, 0xFFFFB37B, 0xFF9CDADB), ridgeColor),
            startY = 148f, endY = 196f)
        val near = tone(0xFF152E37, 0xFF462942, 0xFF346664)
        val forest = tone(0xFF0C2028, 0xFF281D35, 0xFF1F4647)
        val stars = kotlin.random.Random(42).let { rng ->
            List(73) { Offset(rng.nextFloat() * 480f, rng.nextFloat() * 95f) }
        }
        val zoom = maxOf(size.width / 480f, size.height / 196f)
        val left = (size.width - 480f * zoom) / 2
        val top = (size.height - 196f * zoom) / 2
        onDrawBehind {
            withTransform({
                translate(left, top)
                scale(zoom, zoom, Offset.Zero)
            }) {
                drawRect(sky, size = Size(480f, 196f))
                if (!day) stars.forEachIndexed { i, point ->
                    drawCircle(Color(0xFFD3E6F5), if (i % 7 == 0) 1.3f else 0.75f, point, alpha = .8f)
                }
                drawCircle(moon, 44f, Offset(318f, 61f), alpha = .08f)
                drawCircle(moon, 32f, Offset(318f, 61f))
                with(Landscape) {
                    drawPath(clouds, Color.White, alpha = .4f)
                    drawPath(far, tone(0xFF718DA8, 0xFFBE7283, 0xFFADCAD5))
                    drawPath(rock, tone(0xFF6483A0, 0xFFAF647F, 0xFF91ADCC))
                    drawPath(snow, tone(0xFFE6EDEE, 0xFFFFDFBA, 0xFFF9FDFF))
                    drawPath(shade, tone(0xFF3A5374, 0xFF854D73, 0xFF6283A7))
                    drawPath(ridge, ridgeColor)
                    drawPath(mid, tone(0xFF274756, 0xFF593857, 0xFF537E8D))
                    drawPath(lake, water)
                    drawPath(reflection, moon, alpha = .55f)
                    drawPath(shore, near)
                    drawPath(pines, near)
                    drawPath(rightPines, near)
                    drawPath(bank, forest)
                    drawPath(trees, forest)
                    drawPath(rightTrees, forest)
                }
                if (winter) drawNewYear(day, sunset)
            }
        }
    })
}

// Координаты той же сцены 480 × 196. Контуры и гирлянду строим один раз.
private object NewYear {
    val drifts = path("M0 148Q37 157 74 156Q106 155 158 178L215 196H0ZM480 143Q455 149 427 151Q383 149 349 170Q323 179 289 196H480Z")
    val snowcaps = path("M0 147Q45 156 74 154Q109 155 155 177Q81 153 0 165ZM480 140Q461 148 427 149Q383 148 349 170Q379 160 426 157L480 152Z")
    val shadows = path("M0 174Q52 164 129 174L39 182ZM480 164Q407 158 358 175Q403 165 480 178Z")
    val tree = path("M64 40L46 77 54 74 37 101 49 97 26 128 41 125 15 158 43 154 38 160 65 155 91 161 88 154 113 158 86 122 101 128 78 96 91 101 73 73 82 77Z")
    val boughs = path("M64 40L46 77 64 66 82 77ZM54 75L37 101 59 92 65 81 72 92 91 101 73 74 64 80ZM47 100L26 128 53 119 62 105 53 109ZM79 97L101 128 77 118 68 103 81 110ZM40 125L15 158 35 149 53 128 37 140ZM86 124L113 158 92 147 76 129 92 140Z")
    val frosting = path("M64 40L46 77 55 72 60 73 64 66 73 73 82 77ZM54 74L37 101 50 95 54 96 61 85 51 90ZM73 74L91 101 79 95 74 87 81 91ZM47 99L26 128 39 123 48 110 40 114ZM79 97L101 128 88 122 79 109 88 115ZM39 126L15 158 28 151 43 134 34 139ZM88 127L113 158 99 151 87 136 96 141Z")
    val star = path("M64 22L67.6 31.7 78 32.2 69.8 39 72.6 49 64 43.4 55.4 49 58.2 39 50 32.2 60.4 31.7Z")
    val garland = path("M50 72Q64 82 78 72M42 96Q64 108 86 96M34 121Q63 136 94 121M24 148Q64 161 104 148")
    val bulbs = listOf(
        Offset(52f, 73f), Offset(64f, 77f), Offset(76f, 73f),
        Offset(44f, 97f), Offset(57f, 101f), Offset(71f, 101f), Offset(84f, 97f),
        Offset(36f, 122f), Offset(50f, 127f), Offset(64f, 128f), Offset(78f, 127f), Offset(92f, 122f),
        Offset(28f, 149f), Offset(42f, 152f), Offset(57f, 154f), Offset(71f, 154f), Offset(86f, 152f), Offset(100f, 149f),
    )
    val baubles = listOf(Offset(65f, 60f), Offset(57f, 88f), Offset(74f, 114f),
        Offset(51f, 117f), Offset(59f, 142f), Offset(84f, 140f))

    // Домик на дальнем берегу.
    val house = path("M365 130L387 106 409 130V158H365Z")
    val roof = path("M359 129L386 101H427L455 129V134H406L387 114 367 134H359Z")
    val roofSnow = path("M358 129L385 100H429L455 129H407L387 109 366 129Z")
    val smoke = path("M422 108C437 92 402 95 418 76C413 93 449 90 427 108Z")
    val pathToLake = path("M381 158Q400 163 380 171Q362 178 384 196H408Q377 180 393 171Q407 163 395 158Z")
    val windows = listOf(Offset(372f, 140f), Offset(402f, 140f), Offset(420f, 140f), Offset(437f, 140f))
}

private fun DrawScope.drawNewYear(day: Boolean, sunset: Boolean) = with(NewYear) {
    val gold = Color(0xFFFFCE68)
    val warm = Color(0xFFFFEDAD)
    val ice = when {
        day -> Color(0xFFD9EDF9)
        sunset -> Color(0xFFD6B3C5)
        else -> Color(0xFF92B2CE)
    }
    drawPath(drifts, ice)
    drawPath(snowcaps, Color.White, alpha = .78f)
    drawPath(shadows, Color(0xFF2C567E), alpha = .26f)
    drawPath(pathToLake, Color(0xFF3B6181), alpha = .35f)
    drawPath(smoke, Color.White, alpha = .58f)
    drawRect(Color(0xFF603C38), Offset(413f, 95f), Size(10f, 25f))
    drawRect(Color(0xFFF9F2ED), Offset(411f, 93f), Size(14f, 4f))
    drawRect(Color(0xFF513335), Offset(406f, 129f), Size(43f, 26f))
    drawPath(house, Color(0xFF88473A))
    drawPath(roof, Color(0xFF402C38))
    drawPath(roofSnow, Color(0xFFF7F5E9))
    drawCircle(gold, 4f, Offset(387f, 124f))
    drawRect(Color(0xFF492B2B), Offset(380f, 134f), Size(14f, 24f))
    drawRect(gold, Offset(383f, 137f), Size(8f, 20f))
    windows.forEach { p ->
        drawCircle(gold, 12f, p, alpha = .12f)
        drawRect(warm, p - Offset(4f, 5f), Size(8f, 10f))
        drawLine(Color(0xFFAC5B2C), p - Offset(4f, 0f), p + Offset(4f, 0f), 1.3f)
        drawLine(Color(0xFFAC5B2C), p - Offset(0f, 5f), p + Offset(0f, 5f), 1.3f)
    }
    drawCircle(gold, 14f, Offset(387f, 154f), alpha = .16f)
    drawOval(Color(0xFF143552), Offset(14f, 157f), Size(101f, 11f), alpha = .34f)
    drawRect(Color(0xFF503737), Offset(59f, 149f), Size(10f, 14f))
    drawPath(tree, Color(0xFF0B383B))
    drawPath(boughs, Color(0xFF136062))
    drawPath(frosting, Color(0xFFDCEFF4))
    drawPath(garland, gold, style = Stroke(width = 1.35f))
    bulbs.forEach { p ->
        drawCircle(gold, 6f, p, alpha = .25f)
        drawCircle(warm, 2.5f, p)
    }
    baubles.forEach { p ->
        drawCircle(Color(0xFFEE5548), 3.8f, p)
        drawCircle(Color(0xFFFFD6B2), 1.2f, p - Offset(1f, 1f))
    }
    drawCircle(gold, 23f, Offset(64f, 36f), alpha = .12f)
    drawCircle(gold, 17f, Offset(64f, 36f), alpha = .25f)
    drawPath(star, gold)
    drawPath(star, warm, style = Stroke(width = 1.8f))
}
