package com.v2ray.ang.ui.mobile.main.component

import android.animation.ValueAnimator
import android.app.ActivityManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.PowerManager
import android.database.ContentObserver
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import androidx.compose.foundation.ScrollState
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.v2ray.ang.ui.designsystem.signatureAppearance
import kotlin.math.roundToInt
import kotlinx.coroutines.isActive
import android.content.res.Resources
import android.graphics.BitmapFactory
import androidx.annotation.DrawableRes
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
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
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.LocalResources
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.v2ray.ang.AppConfig
import com.v2ray.ang.R
import com.v2ray.ang.ui.designsystem.StormColors
import com.v2ray.ang.util.LogUtil
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.PI
import kotlin.math.sin
import kotlin.random.Random

internal enum class StormPhase { OFF, CONNECTING, CONNECTED, DISCONNECTING }

// The existing metallic rim occupies this fraction of the dial art's outer illumination.
internal const val STORM_RIM_FRACTION = .87f

internal const val REFERENCE_RIM_RATIO = .52f
private const val REFERENCE_EYE_Y = .525f

@Composable
internal fun rememberStormBolt(phase: StormPhase): ImageBitmap? = rememberStormBitmap(when (phase) {
    StormPhase.OFF, StormPhase.DISCONNECTING -> R.drawable.bolt_disconnected_3d
    StormPhase.CONNECTING -> R.drawable.bolt_connecting_3d
    StormPhase.CONNECTED -> R.drawable.bolt_connected_3d
})

@Composable
private fun rememberStormBitmap(@DrawableRes id: Int, sample: Int = 1): ImageBitmap? {
    val resources = LocalResources.current
    return key(id, sample) {
        if (LocalInspectionMode.current) remember(resources) { resources.loadStormBitmap(id, sample) }
        else produceState<ImageBitmap?>(null, resources) {
            value = withContext(Dispatchers.IO) { resources.loadStormBitmap(id, sample) }
        }.value
    }
}

private fun Resources.loadStormBitmap(@DrawableRes id: Int, sample: Int): ImageBitmap? = try {
    BitmapFactory.decodeResource(this, id, BitmapFactory.Options().apply { inSampleSize = sample })?.asImageBitmap()
} catch (error: Resources.NotFoundException) {
    LogUtil.e(AppConfig.TAG, "Missing Storm connection artwork (resource $id)", error)
    null
}

@Composable
internal fun stormClock(): State<Float> {
    if (LocalInspectionMode.current) return remember { mutableStateOf(.12f) }
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val state by lifecycle.currentStateFlow.collectAsState()
    val power = remember(context) { context.getSystemService(PowerManager::class.java) }
    val lowMemory = remember(context) { context.getSystemService(ActivityManager::class.java).isLowRamDevice }
    val lowPower = remember(power) { mutableStateOf(power.isPowerSaveMode) }
    val animations = remember { mutableStateOf(ValueAnimator.areAnimatorsEnabled()) }
    DisposableEffect(context, power) {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                lowPower.value = power.isPowerSaveMode
            }
        }
        ContextCompat.registerReceiver(context, receiver, IntentFilter(PowerManager.ACTION_POWER_SAVE_MODE_CHANGED),
            ContextCompat.RECEIVER_NOT_EXPORTED)
        lowPower.value = power.isPowerSaveMode
        val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean) {
                animations.value = ValueAnimator.areAnimatorsEnabled()
            }
        }
        val resolver = context.contentResolver
        resolver.registerContentObserver(Settings.Global.getUriFor(Settings.Global.ANIMATOR_DURATION_SCALE), false, observer)
        onDispose {
            context.unregisterReceiver(receiver)
            resolver.unregisterContentObserver(observer)
        }
    }
    val running = !lowPower.value && animations.value && state.isAtLeast(Lifecycle.State.RESUMED)
    return produceState(.12f, running, lowMemory) {
        if (!running) return@produceState
        var started = 0L
        var last = 0L
        val stride = if (lowMemory) 30_000_000L else 15_000_000L
        while (isActive) {
            withFrameNanos { frame ->
                if (started == 0L) started = frame
                if (frame - last >= stride) {
                    value = ((frame - started) % 18_000_000_000L).toFloat() / 18_000_000_000f
                    last = frame
                }
            }
        }
    }
}

private data class RainStreak(val x: Float, val y: Float, val speed: Int, val length: Float, val alpha: Float)

@Composable
internal fun StormWeather(
    phase: StormPhase,
    clock: State<Float>,
    centerY: Dp,
    rimDiameter: Dp,
    reflectionY: Dp,
    scroll: ScrollState,
    modifier: Modifier = Modifier,
) {
    val appearance = signatureAppearance
    val original = appearance.isOriginal
    val sample = if (with(LocalDensity.current) { rimDiameter.toPx() } / REFERENCE_RIM_RATIO <= 470) 2 else 1
    val art = if (original) rememberStormBitmap(when (phase) {
        StormPhase.OFF, StormPhase.DISCONNECTING -> R.drawable.storm_disconnected
        StormPhase.CONNECTING -> R.drawable.storm_connecting
        StormPhase.CONNECTED -> R.drawable.storm_connected_reference_composite
    }, sample) else null
    val lowMemory = LocalContext.current.getSystemService(ActivityManager::class.java).isLowRamDevice
    val streaks = remember(original, lowMemory) {
        val random = Random(71)
        List(if (!original) 12 else if (lowMemory) 22 else 36) {
            RainStreak(random.nextFloat(), random.nextFloat(), random.nextInt(3, 7),
                .012f + random.nextFloat() * .044f, .035f + random.nextFloat() * .15f)
        }.toTypedArray()
    }
    Box(modifier.drawWithCache {
        val artWidth = (rimDiameter.toPx() / REFERENCE_RIM_RATIO).roundToInt()
        val artHeight = if (art != null) (artWidth.toFloat() * art.height / art.width).roundToInt() else 0
        val artSize = IntSize(artWidth, artHeight)
        val artLeft = (size.width - artWidth).toInt() / 2
        val anchor = centerY.toPx()
        val foreground = if (original) StormColors.Ice else appearance.text
        val gradient = Brush.verticalGradient(appearance.gradient)
        val ambient = Brush.radialGradient(listOf(foreground.copy(alpha = if (original) .06f else .025f), Color.Transparent),
            radius = size.width * .75f, center = Offset(size.width * .5f, anchor))
        val reflectionColor = if (phase == StormPhase.CONNECTED) StormColors.GoldHighlight else StormColors.Ice
        val reflection = Brush.radialGradient(listOf(reflectionColor.copy(alpha = .09f), Color.Transparent),
            center = Offset(size.width * .5f, reflectionY.toPx()), radius = 33.dp.toPx())
        val seamHeight = 30.dp.toPx()
        val band = rimDiameter.toPx()
        val topEdge = Brush.verticalGradient(listOf(appearance.gradient.first(), Color.Transparent), endY = seamHeight)
        val bottomEdge = Brush.verticalGradient(listOf(Color.Transparent, appearance.gradient.last()), endY = seamHeight)
        onDrawBehind {
            val time = clock.value
            val eye = anchor - scroll.value
            drawRect(gradient)
            if (art != null && artWidth > 0) {
                val top = (eye - artHeight * REFERENCE_EYE_Y).roundToInt()
                drawImage(art, dstOffset = IntOffset(artLeft, top), dstSize = artSize)
                if (top > 0) translate(artLeft.toFloat(), top.toFloat()) {
                    drawRect(topEdge, size = Size(artWidth.toFloat(), seamHeight))
                }
                if (top + artHeight < size.height) translate(artLeft.toFloat(), top + artHeight - seamHeight) {
                    drawRect(bottomEdge, size = Size(artWidth.toFloat(), seamHeight))
                }
            }
            val pulse = .48f + .33f * sin(time * 2 * PI.toFloat())
            // Keep breathing light around the hero; the reference background has no global tint.
            if (phase != StormPhase.CONNECTED || !original) {
                translate(0f, -scroll.value.toFloat()) { drawRect(ambient, alpha = pulse) }
            }
            if (original) translate((pulse - .5f) * 11.dp.toPx(), -scroll.value.toFloat()) {
                drawRect(reflection, alpha = pulse)
            }
            // Rain stays in the two exposed lanes beside the button, away from labels and controls.
            val startBand = eye - band * .5f
            for (streak in streaks) {
                val progress = (streak.y + time * streak.speed) % 1f
                val y = startBand + progress * band
                val x = ((streak.x + .13f * (1f - progress)) % 1f) * size.width
                if (kotlin.math.abs(x - center.x) < band * .58f) continue
                val length = streak.length * band * 1.8f
                drawLine(foreground.copy(alpha = streak.alpha * if (original) 1f else .18f),
                    Offset(x, y), Offset(x - length * .37f, y + length), strokeWidth = (.62f + streak.alpha) * density)
            }
        }
    })
}

@Composable
internal fun StormDialArt(clock: State<Float>, warmth: State<Float>, phase: StormPhase, modifier: Modifier) {
    val appearance = signatureAppearance
    Box(modifier.drawWithCache {
        val radius = size.minDimension / 2
        val dialCenter = Offset(size.width / 2, size.height / 2)
        val outer = radius * STORM_RIM_FRACTION
        val face = outer * .872f
        val ring = outer * .944f
        val ringTopLeft = dialCenter - Offset(ring, ring)
        val ringSize = Size(ring * 2, ring * 2)
        if (!appearance.isOriginal) {
            val edge = Stroke(density)
            val outline = Stroke(2 * density, cap = StrokeCap.Round)
            onDrawBehind {
                drawCircle(appearance.surface, outer)
                drawCircle(appearance.border, outer, style = edge)
                when (phase) {
                    StormPhase.CONNECTING -> drawArc(appearance.text, clock.value * 2160f - 90f,
                        135f, false, ringTopLeft, ringSize, style = outline)
                    StormPhase.CONNECTED -> drawCircle(appearance.text, ring, style = outline)
                    else -> Unit
                }
            }
        } else {
            fun illumination(color: Color) = Brush.radialGradient(
                listOf(Color.Transparent, Color.Transparent, color, Color.Transparent), dialCenter, radius)
            val ice = illumination(StormColors.Cyan)
            val gold = illumination(StormColors.Gold)
            val rim = Brush.verticalGradient(listOf(Color(0xFFD6E9FA), Color(0xFF182B3A),
                Color(0xFF050C12), Color(0xFF567A95)), dialCenter.y - outer, dialCenter.y + outer)
            val coolFace = Brush.verticalGradient(listOf(Color(0xFF2A3842), Color(0xFF070D12), Color(0xFF0A1218),
                Color(0xFF263441)), dialCenter.y - face, dialCenter.y + face)
            val edgeShade = Brush.radialGradient(listOf(Color.Transparent, Color.Transparent,
                Color(0xFF070A0D).copy(alpha = .78f)), dialCenter, face)
            val warmFace = Brush.verticalGradient(listOf(Color(0xFFFFDA76), Color(0xFFA24B00),
                Color(0xFF633400), Color(0xFFC16A04), Color(0xFFFFD349)), dialCenter.y - face, dialCenter.y + face)
            val innerRim = Stroke(1.3f * density)
            val coolEdge = Stroke(.7f * density)
            val warmEdge = Stroke(1.35f * density)
            val goldEdge = Stroke(2f * density)
            val outerEdge = Stroke(.8f * density)
            val broadArc = Stroke(14f * density, cap = StrokeCap.Round)
            val primaryArc = Stroke(5f * density, cap = StrokeCap.Round)
            val brightArc = Stroke(1.65f * density, cap = StrokeCap.Round)
            val coolArc = Stroke(1.2f * density, cap = StrokeCap.Round)
            val orbit = outer * 1.048f
            onDrawBehind {
                val heat = warmth.value
                val t = clock.value
                val wave = sin(t * 2f * PI.toFloat())
                drawCircle(ice, radius, alpha = (.49f + .18f * wave) * (1f - heat))
                drawCircle(rim, outer)
                drawCircle(Color(0xFF04090D), outer * .974f)
                drawCircle(Color(0xFF294151), outer * .956f, style = innerRim)
                drawCircle(Color(0xFF101A20), outer * .914f)
                drawCircle(coolFace, face)
                drawCircle(edgeShade, face)
                drawCircle(Color(0xFF587285), face, style = coolEdge)
                if (heat > .01f) {
                    drawCircle(gold, radius, alpha = heat * (.78f + .10f * wave))
                    drawCircle(warmFace, face, alpha = heat)
                    drawCircle(Color(0xFFFFF1BA).copy(alpha = heat), face, style = warmEdge)
                    drawCircle(StormColors.Gold.copy(alpha = heat), outer * .966f, style = goldEdge)
                    drawCircle(Color(0xFFFFF5C4).copy(alpha = heat * .38f), outer, style = outerEdge)
                }
                if (phase == StormPhase.CONNECTING) {
                    val start = t * 2160f - 90f
                    drawArc(StormColors.Cyan.copy(alpha = .23f), start, 154f, false, ringTopLeft, ringSize, style = broadArc)
                    drawArc(Color(0xFF25C9FF), start, 154f, false, ringTopLeft, ringSize, style = primaryArc)
                    drawArc(Color(0xFFC8F8FF), start + 36f, 118f, false, ringTopLeft, ringSize, style = brightArc)
                } else if (phase == StormPhase.OFF) {
                    drawArc(StormColors.Cyan.copy(alpha = .19f), t * 360f, 48f, false,
                        dialCenter - Offset(orbit, orbit), Size(orbit * 2f, orbit * 2f), style = coolArc)
                }
            }
        }
    })
}
