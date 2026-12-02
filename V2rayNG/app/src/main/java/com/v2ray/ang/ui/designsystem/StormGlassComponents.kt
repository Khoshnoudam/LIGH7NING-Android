package com.v2ray.ang.ui.designsystem

import androidx.annotation.DrawableRes
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.v2ray.ang.R

internal enum class StormGlassState { Default, Focused, Selected }

@Composable
internal fun Modifier.stormGlass(
    shape: Shape,
    state: StormGlassState = StormGlassState.Default,
): Modifier {
    val appearance = signatureAppearance
    if (!appearance.isOriginal) {
        val selected = state != StormGlassState.Default
        return clip(shape).background(appearance.surface)
            .border(if (selected) 1.25.dp else .85.dp, if (selected) appearance.accent else appearance.border, shape)
    }
    val fill = when (state) {
        StormGlassState.Default -> StormGradients.Glass
        StormGlassState.Focused -> StormGradients.CoolGlass
        StormGlassState.Selected -> StormGradients.WarmGlass
    }
    val rim = when (state) {
        StormGlassState.Default -> StormGradients.SteelRim
        StormGlassState.Focused -> StormGradients.CyanRim
        StormGlassState.Selected -> StormGradients.GoldRim
    }
    return clip(shape).background(fill).border(if (state == StormGlassState.Selected) 1.25.dp else .85.dp, rim, shape)
        .drawWithCache {
            val highlightHeight = size.height * .32f
            onDrawWithContent {
                drawRect(StormGradients.Reflection, size = Size(size.width, highlightHeight))
                drawContent()
            }
        }
}

@Composable
internal fun StormAsset(
    @DrawableRes id: Int,
    modifier: Modifier = Modifier,
    description: String? = null,
    tint: Color? = null,
) {
    val appearance = signatureAppearance
    val iconTint = if (appearance.isOriginal || id == R.drawable.signature_success || id == R.drawable.signature_error) tint
        else appearance.text
    Image(
        painterResource(id), description, modifier, contentScale = ContentScale.Fit,
        colorFilter = iconTint?.let { ColorFilter.tint(it) }
    )
}

@Composable
internal fun rememberStormPressScale(interaction: MutableInteractionSource) =
    animateFloatAsState(if (interaction.collectIsPressedAsState().value) .96f else 1f,
        tween(StormMotion.PressMillis), label = "Storm Glass press")

@Composable
internal fun StormGlassCard(
    modifier: Modifier = Modifier,
    state: StormGlassState = StormGlassState.Default,
    corner: Shape = RoundedCornerShape(StormDimensions.CardRadius),
    content: @Composable BoxScope.() -> Unit,
) {
    Box(modifier.stormGlass(corner, state)) { content() }
}

@Composable
internal fun StormGlassButton(
    label: String,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    busy: Boolean = false,
    primary: Boolean = true,
    @DrawableRes icon: Int? = R.drawable.signature_mark_gold,
    onClick: () -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    val scale by rememberStormPressScale(interaction)
    val state = if (primary && enabled) StormGlassState.Selected else StormGlassState.Default
    Box(
        modifier.heightIn(min = StormDimensions.Touch)
            .graphicsLayer { scaleX = scale; scaleY = scale }
            .alpha(if (enabled || busy) 1f else .50f).stormGlass(CircleShape, state)
            .clickable(interactionSource = interaction, indication = null, enabled = enabled && !busy,
                role = Role.Button, onClick = onClick).padding(horizontal = 13.dp, vertical = 7.dp),
        contentAlignment = Alignment.Center,
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(StormDimensions.Gap), verticalAlignment = Alignment.CenterVertically) {
            if (busy) CircularProgressIndicator(Modifier.size(18.dp), color = signatureAppearance.accent, strokeWidth = 2.dp)
            else if (icon != null) StormAsset(icon, Modifier.size(24.dp))
            Text(label, color = signatureAppearance.text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
        }
    }
}

@Composable
internal fun StormGlassIconButton(
    @DrawableRes icon: Int,
    description: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    busy: Boolean = false,
    enabled: Boolean = true,
    premium: Boolean = false,
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by rememberStormPressScale(interaction)
    Box(
        modifier.sizeIn(minWidth = StormDimensions.Touch, minHeight = StormDimensions.Touch).clip(CircleShape)
            .clickable(interactionSource = interaction, indication = null, enabled = enabled && !busy,
                role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        val art = Modifier.size(42.dp).graphicsLayer { scaleX = scale; scaleY = scale }
            .alpha(if (enabled || busy) 1f else .50f)
        val surface = if (premium && pressed) StormGlassState.Selected else StormGlassState.Default
        Box(art.stormGlass(CircleShape, surface), contentAlignment = Alignment.Center) {
            if (busy) CircularProgressIndicator(Modifier.size(16.dp), color = signatureAppearance.secondary, strokeWidth = 2.dp)
            else StormAsset(if (premium && pressed) R.drawable.signature_crown_active else icon,
                Modifier.size(StormDimensions.HeaderIcon), description)
        }
    }
}

@Composable
internal fun StormGlassPill(
    label: String,
    selected: Boolean,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    leading: (@Composable () -> Unit)? = null,
    onClick: () -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    val scale by rememberStormPressScale(interaction)
    Box(
        modifier.heightIn(min = StormDimensions.Touch)
            .selectable(selected, interactionSource = interaction, indication = null,
                enabled = enabled, role = Role.Tab, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Row(
            Modifier.fillMaxWidth().heightIn(min = 34.dp).graphicsLayer { scaleX = scale; scaleY = scale }
                .alpha(if (enabled) 1f else .50f).stormGlass(CircleShape,
                    if (selected) StormGlassState.Selected else StormGlassState.Default)
                .padding(horizontal = 6.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterHorizontally),
        ) {
            leading?.invoke()
            Text(label, color = signatureAppearance.text, fontSize = 11.sp, fontWeight = FontWeight.Medium,
                maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
internal fun StormGlassSearchBar(
    state: TextFieldState,
    placeholder: String,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    BasicTextField(
        state = state, enabled = enabled, lineLimits = TextFieldLineLimits.SingleLine,
        interactionSource = interaction, modifier = modifier.fillMaxWidth().heightIn(min = StormDimensions.Search),
        textStyle = MaterialTheme.typography.bodyMedium.copy(color = signatureAppearance.text, fontSize = 14.sp),
        cursorBrush = SolidColor(signatureAppearance.secondary),
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        decorator = { input ->
            Row(
                Modifier.fillMaxWidth().heightIn(min = StormDimensions.Search).alpha(if (enabled) 1f else .50f)
                    .stormGlass(CircleShape, if (focused) StormGlassState.Focused else StormGlassState.Default)
                    .padding(start = 16.dp, end = if (state.text.isEmpty()) 16.dp else 2.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                StormAsset(R.drawable.signature_search, Modifier.size(22.dp))
                Box(Modifier.weight(1f)) {
                    if (state.text.isEmpty()) Text(placeholder, color = signatureAppearance.muted, fontSize = 14.sp)
                    input()
                }
                if (state.text.isNotEmpty()) StormGlassIconButton(
                    R.drawable.signature_close, stringResource(R.string.action_clear),
                    onClick = { state.edit { replace(0, length, "") } }, enabled = enabled,
                )
            }
        },
    )
}

@Composable
internal fun StormGlassServerRow(
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable RowScope.() -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    val scale by rememberStormPressScale(interaction)
    Row(
        modifier.fillMaxWidth().heightIn(min = 54.dp)
            .graphicsLayer { scaleX = scale; scaleY = scale }.stormGlass(
                RoundedCornerShape(StormDimensions.Radius),
                if (selected) StormGlassState.Selected else StormGlassState.Default
            )
            .clickable(interactionSource = interaction, indication = null, role = Role.Button, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        content = content,
    )
}
