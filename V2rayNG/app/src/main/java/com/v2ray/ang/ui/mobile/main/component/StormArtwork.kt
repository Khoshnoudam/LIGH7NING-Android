package com.v2ray.ang.ui.mobile.main.component

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import com.v2ray.ang.R
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

internal enum class StormPhase { OFF, CONNECTING, CONNECTED }

internal val StormCyan = Color(0xFF63DFFF)
internal val StormGold = Color(0xFFFFB928)
internal val StormWhite = Color(0xFFF1F7FC)

@Composable
internal fun stormClock(): State<Float> {
    val transition = rememberInfiniteTransition(label = "Storm")
    return transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(5200, easing = LinearEasing), RepeatMode.Restart),
        label = "Storm time"
    )
}

private data class RainStreak(val x: Float, val y: Float, val speed: Int, val length: Float, val alpha: Float)

@Composable
internal fun StormWeather(
    clock: State<Float>,
    warmth: State<Float>,
    eyeCenterFraction: Float,
    modifier: Modifier = Modifier,
) {
    val rain = remember {
        val random = Random(71)
        List(108) {
            RainStreak(random.nextFloat(), random.nextFloat(), random.nextInt(2, 5),
                .014f + random.nextFloat() * .068f, .035f + random.nextFloat() * .17f)
        }
    }
    val bolts = remember { buildBolts() }
    Box(modifier) {
        Image(
            painterResource(R.drawable.ligh7ning_storm),
            contentDescription = null,
            modifier = Modifier.fillMaxSize(),
            contentScale = ContentScale.Crop
        )
        Canvas(Modifier.fillMaxSize()) {
            val time = clock.value
            val heat = warmth.value
            val eye = Offset(center.x, size.height * eyeCenterFraction)
            drawRect(Brush.verticalGradient(listOf(
                Color(0xB500070D), Color(0x2600070D), Color.Transparent, Color.Transparent, Color(0xD6000408)
            ), endY = size.height))

            val ambient = size.width * .54f
            drawCircle(Brush.radialGradient(listOf(
                Color.Transparent, Color.Transparent,
                StormCyan.copy(alpha = .14f * (1 - heat)), Color.Transparent
            ), center = eye, radius = ambient), radius = ambient, center = eye)
            if (heat > .01f) {
                drawCircle(Brush.radialGradient(listOf(
                    Color(0xFFA54802).copy(alpha = .22f * heat),
                    StormGold.copy(alpha = .19f * heat),
                    Color.Transparent
                ), center = eye, radius = ambient * 1.2f), radius = ambient * 1.2f, center = eye)
            }

            rain.forEach { streak ->
                val y = ((streak.y + time * streak.speed) % 1f) * (size.height * 1.14f) - size.height * .12f
                val x = ((streak.x + .32f * (1f - y / size.height)) % 1f) * (size.width * 1.10f)
                val start = Offset(x, y)
                val end = Offset(x - size.width * streak.length * .44f, y + size.height * streak.length)
                drawLine(Color(0xFFA8DAFA).copy(alpha = streak.alpha * (1f - .23f * heat)),
                    start, end, strokeWidth = (.75f + streak.alpha) * density)
            }

            // The discharge stays local to the ring and never flashes the full screen.
            if (heat > .015f) {
                val pulse = (.48f + .34f * sin(time * 2f * PI.toFloat())).coerceIn(0f, 1f)
                val width = size.width
                withTransform({
                    translate(eye.x, eye.y)
                    scale(width, width, pivot = Offset.Zero)
                }) {
                    bolts.forEachIndexed { index, bolt ->
                        val wave = .55f + .45f * sin(2f * PI.toFloat() * (time + index * .173f))
                        drawBolt(bolt, density / width, heat * pulse * wave)
                    }
                }
            }
        }
    }
}

private fun buildBolts(): List<Path> {
    val random = Random(775)
    fun line(points: List<Offset>) = Path().apply {
        moveTo(points.first().x, points.first().y)
        for (i in 1 until points.size) lineTo(points[i].x, points[i].y)
    }
    return buildList {
        repeat(11) { index ->
            val angle = (index / 11f) * PI.toFloat() * 2f + (random.nextFloat() - .5f) * .27f
            val length = .12f + random.nextFloat() * .21f
            val branch = List(11) { step ->
                val radius = .265f + length * step / 10f
                val direction = angle + (random.nextFloat() - .5f) * .32f
                Offset(cos(direction) * radius, sin(direction) * radius)
            }
            add(line(branch))
            listOf(3, 6).forEach { join ->
                val start = branch[join]
                val fork = angle + if (join == 3) .87f else -.74f
                add(line(listOf(start) + List(5) { step ->
                    val radius = (step + 1) * .024f
                    val shifted = fork + (random.nextFloat() - .5f) * .6f
                    start + Offset(cos(shifted) * radius, sin(shifted) * radius)
                }))
            }
        }
    }
}

private fun DrawScope.drawBolt(path: Path, strokeScale: Float, strength: Float) {
    drawPath(path, StormGold.copy(alpha = strength * .18f), style = Stroke(7f * strokeScale, cap = StrokeCap.Round))
    drawPath(path, Color(0xFFFF9400).copy(alpha = strength * .63f), style = Stroke(2.4f * strokeScale))
    drawPath(path, Color(0xFFFFE39A).copy(alpha = strength), style = Stroke(.95f * strokeScale))
}

@Composable
internal fun StormDialArt(clock: State<Float>, warmth: State<Float>, phase: StormPhase, modifier: Modifier) {
    Canvas(modifier) {
        val heat = warmth.value
        val t = clock.value
        val r = size.minDimension * .5f
        fun radial(color: Color, outer: Float) = Brush.radialGradient(
            listOf(Color.Transparent, Color.Transparent, color, Color.Transparent), center, outer)
        val coldPulse = .49f + .18f * sin(t * 2f * PI.toFloat())
        drawCircle(radial(StormCyan.copy(alpha = coldPulse * (1f - heat)), r), r)
        if (heat > .01f) drawCircle(radial(StormGold.copy(alpha = .9f * heat), r), r)
        val outer = r * .87f
        val rim = Brush.verticalGradient(listOf(Color(0xFFD6E9FA), Color(0xFF182B3A),
            Color(0xFF050C12), Color(0xFF567A95)), center.y - outer, center.y + outer)
        drawCircle(rim, outer)
        drawCircle(Color(0xFF04090D), outer * .974f)
        drawCircle(Color(0xFF294151), outer * .956f, style = Stroke(1.3f * density))
        drawCircle(Color(0xFF101A20), outer * .914f)
        val face = outer * .872f
        drawCircle(Brush.verticalGradient(listOf(Color(0xFF2A3842), Color(0xFF070D12), Color(0xFF0A1218),
            Color(0xFF263441)), center.y - face, center.y + face), face)
        drawCircle(Brush.radialGradient(listOf(Color.Transparent, Color.Transparent,
            Color(0xFF070A0D).copy(alpha = .78f)), center, face), face)
        drawCircle(Color(0xFF587285), face, style = Stroke(.7f * density))

        if (heat > .01f) {
            drawCircle(Brush.verticalGradient(listOf(
                Color(0xFFFFDA76).copy(alpha = heat),
                Color(0xFFA24B00).copy(alpha = heat), Color(0xFF633400).copy(alpha = heat),
                Color(0xFFC16A04).copy(alpha = heat), Color(0xFFFFD349).copy(alpha = heat)
            ), center.y - face, center.y + face), face)
            drawCircle(Color(0xFFFFF1BA).copy(alpha = heat), face, style = Stroke(1.35f * density))
            drawCircle(StormGold.copy(alpha = heat), outer * .966f, style = Stroke(2f * density))
            drawCircle(Color(0xFFFFF5C4).copy(alpha = heat * .38f), outer, style = Stroke(.8f * density))
        }

        // Two rotations inside the shared weather loop keep the reconnect arc seamless.
        if (phase == StormPhase.CONNECTING) {
            val ring = outer * .944f
            val start = t * 720f - 90f
            val topLeft = center - Offset(ring, ring)
            val diameter = Size(ring * 2, ring * 2)
            drawArc(StormCyan.copy(alpha = .23f), start, 154f, false, topLeft, diameter,
                style = Stroke(14f * density, cap = StrokeCap.Round))
            drawArc(Color(0xFF25C9FF), start, 154f, false, topLeft, diameter,
                style = Stroke(5f * density, cap = StrokeCap.Round))
            drawArc(Color(0xFFC8F8FF), start + 36f, 118f, false, topLeft, diameter,
                style = Stroke(1.65f * density, cap = StrokeCap.Round))
        } else if (phase == StormPhase.OFF) {
            val orbit = outer * 1.048f
            drawArc(StormCyan.copy(alpha = .19f), t * 360f, 48f, false, center - Offset(orbit, orbit),
                Size(orbit * 2f, orbit * 2f), style = Stroke(1.2f * density, cap = StrokeCap.Round))
        }
    }
}

@Composable
internal fun StormInsignia(modifier: Modifier = Modifier) {
    Canvas(modifier) {
        fun Path.point(x: Float, y: Float) {
            if (isEmpty) moveTo(size.width * x, size.height * y) else lineTo(size.width * x, size.height * y)
        }
        val mark = Path().apply {
            point(.24f, .08f); point(.95f, .08f); point(.56f, .48f); point(.76f, .46f)
            point(.25f, .98f); point(.46f, .60f); point(.32f, .62f); point(.68f, .18f)
            point(.24f, .18f); point(.07f, .29f); close()
        }
        drawPath(mark, Color(0xFF472003), style = Stroke(5f * density, cap = StrokeCap.Round))
        drawPath(mark, Brush.verticalGradient(listOf(Color.White, Color(0xFFFFD766), Color(0xFFB56B06),
            Color(0xFFFFE784), Color(0xFFFFA600), Color(0xFFFFF0AC))))
        drawPath(mark, Color(0xFFFFEEB6), style = Stroke(.8f * density))
        val edge = Path().apply {
            point(.24f, .087f); point(.935f, .087f); point(.555f, .486f); point(.747f, .466f)
        }
        drawPath(edge, Color(0xFFFFFBDB), style = Stroke(1.45f * density))
    }
}
