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
import androidx.compose.ui.graphics.graphicsLayer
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

internal const val REFERENCE_RIM_RATIO = 270f / 508f
internal const val TEXTURE_OVERSCAN = 288f / 270f

@Composable
internal fun rememberStormTexture(phase: StormPhase): ImageBitmap? =
    if (!signatureAppearance.isOriginal) null else rememberStormBitmap(when (phase) {
        StormPhase.OFF, StormPhase.DISCONNECTING -> R.drawable.button_disconnected
        StormPhase.CONNECTING -> R.drawable.button_connecting
        StormPhase.CONNECTED -> R.drawable.button_connected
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
internal fun rememberStormClock(animated: Boolean): State<Float> {
    if (!animated || LocalInspectionMode.current) return remember { mutableStateOf(.12f) }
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
                animations.value = Settings.Global.getFloat(
                    context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f
                ) > 0f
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
        var lastDraw = 0L
        var lastFrame = 0L
        var fastFrames = 0
        var slowFrames = 0
        var stride = if (lowMemory) 31_000_000L else 15_000_000L
        while (isActive) {
            withFrameNanos { frame ->
                if (started == 0L) started = frame
                val spacing = frame - lastFrame
                lastFrame = frame
                if (!lowMemory) {
                    slowFrames = if (spacing > 24_000_000L) slowFrames + 1 else 0
                    fastFrames = if (spacing <= 19_000_000L) fastFrames + 1 else 0
                    if (slowFrames >= 4) stride = 31_000_000L
                    if (fastFrames >= 180) stride = 15_000_000L
                }
                if (frame - lastDraw >= stride) {
                    value = ((frame - started) % 18_000_000_000L).toFloat() / 18_000_000_000f
                    lastDraw = frame
                }
            }
        }
    }
}

private data class RainStreak(val x: Float, val y: Float, val speed: Int, val length: Float, val color: Color)

@Composable
internal fun StormWeather(
    phase: StormPhase,
    clock: State<Float>,
    centerY: Dp,
    rimDiameter: Dp,
    scroll: ScrollState,
    modifier: Modifier = Modifier,
) {
    val appearance = signatureAppearance
    val artWidth = with(LocalDensity.current) { rimDiameter.toPx() } / REFERENCE_RIM_RATIO
    val downsample = if (artWidth <= 254) 2 else 1
    val art = if (appearance.isOriginal) rememberStormBitmap(when (phase) {
        StormPhase.OFF, StormPhase.DISCONNECTING -> R.drawable.storm_disconnected
        StormPhase.CONNECTING -> R.drawable.storm_connecting
        StormPhase.CONNECTED -> R.drawable.storm_connected
    }, downsample) else null
    Box(modifier.drawWithCache {
        val width = artWidth.roundToInt()
        val height = if (art == null) 0 else (width.toFloat() * art.height / art.width).roundToInt()
        val dimensions = IntSize(width, height)
        val left = ((size.width - width) / 2).roundToInt()
        val anchor = centerY.toPx()
        val gradient = Brush.verticalGradient(appearance.gradient)
        onDrawBehind {
            drawRect(gradient)
            if (art != null && width > 0) {
                val top = (anchor - scroll.value - height / 2f).roundToInt()
                drawImage(art, dstOffset = IntOffset(left, top), dstSize = dimensions)
            }
        }
    }) {
        if (appearance.isOriginal) StormRain(phase, clock, centerY, rimDiameter, scroll, Modifier.matchParentSize())
    }
}

@Composable
private fun StormRain(
    phase: StormPhase,
    clock: State<Float>,
    anchorY: Dp,
    rimDiameter: Dp,
    scroll: ScrollState,
    modifier: Modifier,
) {
    val tint = when (phase) {
        StormPhase.OFF, StormPhase.DISCONNECTING -> Color(0xFFC1D0E1)
        StormPhase.CONNECTING -> StormColors.Ice
        StormPhase.CONNECTED -> StormColors.GoldHighlight
    }
    val streaks = remember(tint) {
        val random = Random(71)
        Array(22) {
            RainStreak(random.nextFloat(), random.nextFloat(), random.nextInt(3, 8),
                .018f + random.nextFloat() * .068f, tint.copy(alpha = .05f + random.nextFloat() * .17f))
        }
    }
    // Isolate moving strokes from the static background, texture and native controls.
    Box(modifier.graphicsLayer().drawWithCache {
        val diameter = rimDiameter.toPx()
        val anchor = anchorY.toPx()
        val centerX = size.width / 2
        val laneWidth = minOf((centerX - diameter * .55f).coerceAtLeast(0f), diameter * .52f)
        val stroke = .65.dp.toPx()
        onDrawBehind {
            val time = clock.value
            val eye = anchor - scroll.value
            val pulse = .78f + .19f * sin(time * 2 * PI.toFloat() * 6)
            for (index in streaks.indices) {
                val streak = streaks[index]
                val progress = (streak.y + time * streak.speed) % 1f
                val y = eye + (progress - .55f) * diameter
                val spread = ((streak.x + progress * .15f) % 1f) * laneWidth
                val x = centerX + (diameter * .55f + spread) * if (index % 2 == 0) -1 else 1
                val length = diameter * streak.length
                drawLine(streak.color.copy(alpha = streak.color.alpha * pulse), Offset(x, y),
                    Offset(x - length * .36f, y + length), strokeWidth = stroke)
            }
        }
    })
}

@Composable
internal fun StormConnectingArc(clock: State<Float>, modifier: Modifier) {
    val appearance = signatureAppearance
    val original = appearance.isOriginal
    val color = if (original) Color(0xFF00D9FF) else appearance.text
    val core = if (original) Color(0xFFD4FFFF) else appearance.text
    Box(modifier.graphicsLayer().drawWithCache {
        val radius = size.minDimension / 2 * (122f / 135f)
        val topLeft = Offset(size.width / 2 - radius, size.height / 2 - radius)
        val dimensions = Size(radius * 2, radius * 2)
        val halo = Stroke(8.dp.toPx(), cap = StrokeCap.Round)
        val rim = Stroke(4.dp.toPx(), cap = StrokeCap.Round)
        val edge = Stroke(1.65.dp.toPx(), cap = StrokeCap.Round)
        onDrawBehind {
            val start = clock.value * 2160 - 80
            if (original) {
                drawArc(color.copy(alpha = .38f), start, 105f, false, topLeft, dimensions, style = halo)
                drawArc(color, start, 105f, false, topLeft, dimensions, style = rim)
            }
            drawArc(core, start, 105f, false, topLeft, dimensions, style = edge)
        }
    })
}
