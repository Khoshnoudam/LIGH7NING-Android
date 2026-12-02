package com.v2ray.ang.ui.mobile.main.component

import android.content.res.Resources
import android.graphics.BitmapFactory
import androidx.annotation.DrawableRes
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
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.State
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.painterResource
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.v2ray.ang.AppConfig
import com.v2ray.ang.R
import com.v2ray.ang.ui.designsystem.StormColors
import com.v2ray.ang.ui.designsystem.StormMotion
import com.v2ray.ang.util.LogUtil
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.PI
import kotlin.math.sin
import kotlin.random.Random

internal enum class StormPhase { OFF, CONNECTING, CONNECTED, DISCONNECTING }

// The existing metallic rim occupies this fraction of the dial art's outer illumination.
internal const val STORM_RIM_FRACTION = .87f

internal class StormHeroArtwork(
    val halo: ImageBitmap?,
    private val disconnected: ImageBitmap?,
    private val connecting: ImageBitmap?,
    private val connected: ImageBitmap?,
) {
    fun bolt(phase: StormPhase): ImageBitmap? = when (phase) {
        StormPhase.OFF, StormPhase.DISCONNECTING -> disconnected
        StormPhase.CONNECTING -> connecting
        StormPhase.CONNECTED -> connected
    }
}

@Composable
internal fun rememberStormHeroArtwork(): StormHeroArtwork? {
    val resources = LocalResources.current
    if (LocalInspectionMode.current) {
        return remember(resources) { resources.loadStormHeroArtwork() }
    }
    val artwork by produceState<StormHeroArtwork?>(null, resources) {
        value = withContext(Dispatchers.IO) { resources.loadStormHeroArtwork() }
    }
    return artwork
}

private fun Resources.loadStormHeroArtwork() = StormHeroArtwork(
    halo = loadStormBitmap(R.drawable.reference_lightning_halo),
    disconnected = loadStormBitmap(R.drawable.bolt_disconnected_3d),
    connecting = loadStormBitmap(R.drawable.bolt_connecting_3d),
    connected = loadStormBitmap(R.drawable.bolt_connected_3d),
)

private fun Resources.loadStormBitmap(@DrawableRes id: Int): ImageBitmap? {
    return try {
        BitmapFactory.decodeResource(this, id)?.asImageBitmap()
    } catch (error: Resources.NotFoundException) {
        LogUtil.e(AppConfig.TAG, "Missing Storm connection artwork (resource $id)", error)
        null
    }
}

internal val StormCyan = StormColors.Cyan
internal val StormGold = StormColors.Gold
internal val StormWhite = StormColors.Text

@Composable
internal fun stormClock(animated: Boolean): State<Float> {
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val current by lifecycle.currentStateFlow.collectAsState()
    if (!animated || !current.isAtLeast(Lifecycle.State.RESUMED)) {
        return remember { mutableFloatStateOf(.12f) }
    }

    val transition = rememberInfiniteTransition(label = "Storm")
    return transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(StormMotion.AtmosphereMillis, easing = LinearEasing), RepeatMode.Restart),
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
        List(46) {
            RainStreak(random.nextFloat(), random.nextFloat(), random.nextInt(2, 5),
                .014f + random.nextFloat() * .068f, .035f + random.nextFloat() * .17f)
        }
    }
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
            rain.forEach { streak ->
                val y = ((streak.y + time * streak.speed) % 1f) * (size.height * 1.14f) - size.height * .12f
                val x = ((streak.x + .32f * (1f - y / size.height)) % 1f) * (size.width * 1.10f)
                val start = Offset(x, y)
                val end = Offset(x - size.width * streak.length * .44f, y + size.height * streak.length)
                drawLine(Color(0xFFA8DAFA).copy(alpha = streak.alpha * (1f - .23f * heat)),
                    start, end, strokeWidth = (.75f + streak.alpha) * density)
            }
        }
    }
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
        val outer = r * STORM_RIM_FRACTION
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
