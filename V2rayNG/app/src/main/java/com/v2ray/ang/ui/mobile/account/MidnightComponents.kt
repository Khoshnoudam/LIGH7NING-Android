package com.v2ray.ang.ui.mobile.account

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.InputTransformation
import androidx.compose.foundation.text.input.OutputTransformation
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.v2ray.ang.R
import com.v2ray.ang.account.AccessStatus
import com.v2ray.ang.account.CodeStatus
import com.v2ray.ang.account.Entitlement
import com.v2ray.ang.account.RedeemFormat
import com.v2ray.ang.ui.designsystem.StormAsset
import com.v2ray.ang.ui.designsystem.StormColors
import com.v2ray.ang.ui.designsystem.StormDimensions
import com.v2ray.ang.ui.designsystem.StormGlassIconButton
import com.v2ray.ang.ui.designsystem.StormMotion
import com.v2ray.ang.ui.designsystem.rememberStormPressScale
import kotlinx.coroutines.channels.Channel

internal fun Modifier.midnightGlass(
    shape: Shape = RoundedCornerShape(StormDimensions.Radius),
    accent: Color = StormColors.Border,
): Modifier =
    clip(shape)
        .background(Brush.verticalGradient(listOf(
            StormColors.GlassHighlight.copy(alpha = .52f), StormColors.MidnightGlass, StormColors.Midnight,
        )))
        .border(1.dp, Brush.verticalGradient(listOf(accent, accent.copy(alpha = .45f), accent)), shape)

@Composable
internal fun MidnightButton(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    busy: Boolean = false,
    primary: Boolean = false,
) {
    val interaction = remember { MutableInteractionSource() }
    val scale by rememberStormPressScale(interaction)
    val tint = if (primary && enabled) StormColors.Champagne else StormColors.Border
    Row(
        modifier.fillMaxWidth().heightIn(min = StormDimensions.Touch)
            .graphicsLayer { scaleX = scale; scaleY = scale }
            .alpha(if (enabled || busy) 1f else .58f)
            .midnightGlass(CircleShape, tint)
            .clickable(interaction, indication = null, enabled = enabled && !busy, role = Role.Button, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
    ) {
        if (busy) CircularProgressIndicator(Modifier.size(18.dp), color = StormColors.Champagne, strokeWidth = 2.dp)
        Text(label, style = MaterialTheme.typography.labelLarge,
            color = StormColors.FrostWhite, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
internal fun AccountNotice(
    entitlement: Entitlement,
    onDismiss: () -> Unit,
    onPlans: () -> Unit,
) {
    val expired = entitlement.status in setOf(AccessStatus.EXPIRED_SUBSCRIPTION, AccessStatus.EXPIRED_FREE_TRIAL)
    val title = if (expired) R.string.account_ended_title else R.string.account_unlock
    MidnightDialog(
        title = stringResource(title), message = stringResource(if (expired) R.string.account_ended_body else R.string.account_unlock_body),
        icon = R.drawable.storm_ic_lock, accent = StormColors.Champagne, onDismiss = onDismiss,
    ) {
        MidnightButton(stringResource(if (expired) R.string.account_renew else R.string.account_upgrade), onPlans, primary = true)
        MidnightButton(stringResource(R.string.account_dismiss), onDismiss)
    }
}

@Composable
internal fun MidnightDialog(
    title: String,
    message: String,
    icon: Int,
    accent: Color,
    onDismiss: () -> Unit,
    actions: @Composable () -> Unit,
) {
    Dialog(onDismissRequest = onDismiss) {
        Column(
            Modifier.fillMaxWidth().background(StormColors.Midnight, RoundedCornerShape(StormDimensions.CardRadius))
                .midnightGlass(RoundedCornerShape(StormDimensions.CardRadius), accent).padding(19.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(Modifier.size(42.dp).midnightGlass(CircleShape, accent), contentAlignment = Alignment.Center) {
                StormAsset(icon, Modifier.size(24.dp), tint = accent)
            }
            Text(title, style = MaterialTheme.typography.titleLarge, color = StormColors.FrostWhite)
            Text(message, style = MaterialTheme.typography.bodyMedium, color = StormColors.Secondary)
            actions()
        }
    }
}

@Composable
internal fun RedeemCodeField(
    text: TextFieldState,
    status: CodeStatus,
    enabled: Boolean,
    onEdit: (String) -> Unit,
    onReject: () -> Unit,
) {
    val mistakes = remember { Channel<Unit>(Channel.CONFLATED) }
    LaunchedEffect(text) {
        snapshotFlow { text.text.toString() }.collect { onEdit(it) }
    }
    LaunchedEffect(mistakes) {
        for (ignored in mistakes) onReject()
    }
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val presentation = statusPresentation(status)
    val accent by animateColorAsState(
        presentation.color ?: if (focused) StormColors.ElectricIce else StormColors.Border,
        tween(StormMotion.ValidationMillis), label = "Redemption feedback",
    )
    Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            AnimatedContent(presentation.icon, label = "Redemption status") { icon ->
                if (icon != null) Box(Modifier.size(27.dp).background(accent.copy(alpha = .35f), CircleShape),
                    contentAlignment = Alignment.Center) {
                    StormAsset(icon, Modifier.size(17.dp), tint = StormColors.FrostWhite)
                }
            }
            if (status == CodeStatus.VALIDATING) {
                CircularProgressIndicator(Modifier.size(15.dp), color = StormColors.ElectricIce, strokeWidth = 2.dp)
            }
            val label = presentation.message ?: R.string.account_redeem_label
            Text(stringResource(label), style = MaterialTheme.typography.labelLarge,
                color = presentation.color ?: StormColors.Secondary)
        }
        val description = stringResource(R.string.account_redeem_label)
        BasicTextField(
            state = text, enabled = enabled, lineLimits = TextFieldLineLimits.SingleLine,
            interactionSource = interaction,
            modifier = Modifier.fillMaxWidth().semantics { contentDescription = description },
            textStyle = MaterialTheme.typography.bodyLarge.copy(
                color = StormColors.FrostWhite, fontSize = 16.sp, fontFamily = FontFamily.Monospace,
                textDirection = TextDirection.Ltr, fontWeight = FontWeight.SemiBold,
            ),
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Characters,
                autoCorrectEnabled = false, keyboardType = KeyboardType.Ascii, imeAction = ImeAction.Done),
            cursorBrush = SolidColor(StormColors.ElectricIce),
            inputTransformation = remember(mistakes) {
                InputTransformation {
                    val typed = asCharSequence().toString()
                    val paste = (0 until changes.changeCount).any { changes.getRange(it).length > 1 }
                    val normalized = RedeemFormat.normalize(typed, selection.end, paste)
                    if (normalized == null) {
                        revertAllChanges()
                        if (paste || !RedeemFormat.exceedsLimitWhileTyping(typed)) mistakes.trySend(Unit)
                    } else if (normalized.raw != typed) {
                        val start = RedeemFormat.normalize(typed, selection.start, paste)?.cursor ?: normalized.cursor
                        replace(0, length, normalized.raw)
                        selection = TextRange(start, normalized.cursor)
                    }
                }
            },
            outputTransformation = remember {
                OutputTransformation { RedeemFormat.separators(length).asReversed().forEach { replace(it, it, "-") } }
            },
            decorator = { content ->
                val fieldShape = RoundedCornerShape(StormDimensions.Radius)
                Row(Modifier.fillMaxWidth().heightIn(min = 62.dp)
                    .shadow(if (presentation.icon == null) 0.dp else 4.dp, fieldShape,
                        clip = false, ambientColor = accent, spotColor = accent)
                    .midnightGlass(fieldShape, accent)
                    .padding(start = 14.dp, end = if (text.text.isEmpty()) 14.dp else 3.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.weight(1f)) {
                        if (text.text.isEmpty()) Text(stringResource(R.string.account_redeem_hint),
                            color = StormColors.Muted, fontFamily = FontFamily.Monospace, fontSize = 16.sp,
                            maxLines = 1)
                        content()
                    }
                    if (text.text.isNotEmpty()) StormGlassIconButton(R.drawable.storm_ic_close,
                        stringResource(R.string.action_clear), { text.edit { replace(0, length, "") } }, enabled = enabled)
                }
            },
        )
    }
}

private data class CodePresentation(val message: Int? = null, val color: Color? = null, val icon: Int? = null)

private fun statusPresentation(status: CodeStatus): CodePresentation {
    fun error(message: Int) = CodePresentation(message, StormColors.SoftRed, R.drawable.storm_ic_close)
    return when (status) {
        CodeStatus.EMPTY, CodeStatus.INCOMPLETE -> CodePresentation()
        CodeStatus.VALIDATING -> CodePresentation(R.string.account_redeem_checking, StormColors.ElectricIce)
        CodeStatus.VALID -> CodePresentation(R.string.account_redeem_valid, StormColors.Emerald, R.drawable.storm_ic_check)
        CodeStatus.ACTIVATED -> CodePresentation(R.string.account_redeem_done, StormColors.Emerald, R.drawable.storm_ic_check)
        CodeStatus.ACTIVATING -> CodePresentation(R.string.account_redeem_activating, StormColors.ElectricIce)
        CodeStatus.NETWORK_ERROR -> CodePresentation(R.string.account_redeem_network, StormColors.Champagne, R.drawable.storm_ic_warning)
        CodeStatus.RATE_LIMITED -> CodePresentation(R.string.account_redeem_rate, StormColors.Champagne, R.drawable.storm_ic_warning)
        CodeStatus.INVALID_FORMAT -> error(R.string.account_redeem_format)
        CodeStatus.INVALID_CODE -> error(R.string.account_redeem_invalid)
        CodeStatus.EXPIRED_CODE -> error(R.string.account_redeem_expired)
        CodeStatus.ALREADY_REDEEMED -> error(R.string.account_redeem_used)
        CodeStatus.DEVICE_LIMIT_REACHED -> error(R.string.account_redeem_limit)
        CodeStatus.ACTIVE_ON_ANOTHER_DEVICE -> error(R.string.account_redeem_elsewhere)
        CodeStatus.REVOKED_CODE -> error(R.string.account_redeem_revoked)
        CodeStatus.TRIAL_ALREADY_USED -> error(R.string.account_redeem_trial_used)
        CodeStatus.PLAN_MISMATCH -> error(R.string.account_redeem_plan_mismatch)
    }
}
