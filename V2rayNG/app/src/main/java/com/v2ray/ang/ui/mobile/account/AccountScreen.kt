package com.v2ray.ang.ui.mobile.account

import android.graphics.BitmapFactory
import android.util.Base64
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.v2ray.ang.BuildConfig
import com.v2ray.ang.R
import com.v2ray.ang.account.AccessStatus
import com.v2ray.ang.account.AccountProfile
import com.v2ray.ang.account.AccountState
import com.v2ray.ang.account.AccountViewModel
import com.v2ray.ang.account.CodeStatus
import com.v2ray.ang.account.Entitlement
import com.v2ray.ang.account.RedeemFormat
import com.v2ray.ang.account.RedemptionKind
import com.v2ray.ang.account.RegisteredDevice
import com.v2ray.ang.account.SubscriptionPlan
import com.v2ray.ang.ui.designsystem.StormAsset
import com.v2ray.ang.ui.designsystem.StormColors
import com.v2ray.ang.ui.designsystem.StormGlassIconButton
import com.v2ray.ang.ui.designsystem.StormNumerals
import java.math.BigDecimal
import java.net.URI
import java.text.DateFormat
import java.text.NumberFormat
import java.util.Currency
import java.util.Date
import kotlin.math.min
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import androidx.compose.runtime.produceState
import androidx.compose.ui.graphics.ImageBitmap

internal enum class AccountPage(val title: Int) {
    OVERVIEW(R.string.account_title), EDIT(R.string.account_edit_profile), MANAGE(R.string.account_manage),
    PLANS(R.string.account_plans), REDEEM(R.string.account_redeem_title), DEVICES(R.string.account_devices),
    TRIAL(R.string.account_free_trial), SUPPORT(R.string.account_support);
}

@Composable
internal fun AccountScreen(
    model: AccountViewModel,
    page: AccountPage,
    onPage: (AccountPage) -> Unit,
    onBack: () -> Unit,
    onActivated: () -> Unit,
) {
    val state by model.account.collectAsStateWithLifecycle()
    val profile by model.profile.collectAsStateWithLifecycle()
    val form by model.form.collectAsStateWithLifecycle()
    val profileError by model.profileError.collectAsStateWithLifecycle()
    val busy = form.result.status == CodeStatus.ACTIVATING && page in setOf(AccountPage.REDEEM, AccountPage.TRIAL)

    LaunchedEffect(page) {
        if (page == AccountPage.PLANS || page == AccountPage.TRIAL) model.refreshPlans()
    }
    LaunchedEffect(form.result.status) {
        if (form.result.status == CodeStatus.ACTIVATED) onActivated()
    }

    Box(
        Modifier.fillMaxSize().background(Brush.verticalGradient(
            listOf(StormColors.MidnightGlass, StormColors.Midnight, StormColors.Background)
        )), contentAlignment = Alignment.TopCenter,
    ) {
        Column(Modifier.safeDrawingPadding().imePadding().widthIn(max = 560.dp).fillMaxSize()
            .padding(horizontal = 16.dp)) {
            Row(
                Modifier.fillMaxWidth().padding(top = 5.dp, bottom = 6.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                StormGlassIconButton(R.drawable.signature_chevron_left, stringResource(R.string.acc_back), onBack, enabled = !busy)
                Text(stringResource(page.title), color = StormColors.FrostWhite,
                    style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
                if (page in setOf(AccountPage.OVERVIEW, AccountPage.MANAGE, AccountPage.DEVICES)) {
                    StormGlassIconButton(R.drawable.signature_refresh, stringResource(R.string.account_refresh),
                        model::refreshAccess, busy = state.entitlement.status == AccessStatus.CHECKING)
                }
            }
            key(page) {
                Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(top = 6.dp, bottom = 22.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    if (model.demo) DemoLabel()
                    when (page) {
                        AccountPage.OVERVIEW -> {
                            profile?.let { ProfileCard(it) { onPage(AccountPage.EDIT) } }
                            SubscriptionCard(state.entitlement) { onPage(AccountPage.MANAGE) }
                            AccountTile(R.string.account_manage, R.drawable.signature_plan) { onPage(AccountPage.MANAGE) }
                            AccountTile(R.string.account_redeem_title, R.drawable.signature_redeem) {
                                model.begin(RedemptionKind.SUBSCRIPTION)
                                onPage(AccountPage.REDEEM)
                            }
                            AccountTile(R.string.account_devices, R.drawable.signature_devices) { onPage(AccountPage.DEVICES) }
                            AccountTile(R.string.account_free_trial, R.drawable.signature_gift) {
                                model.begin(RedemptionKind.TRIAL)
                                onPage(AccountPage.TRIAL)
                            }
                            AccountTile(R.string.account_support, R.drawable.signature_support) { onPage(AccountPage.SUPPORT) }
                        }
                        AccountPage.EDIT -> profile?.let {
                            ProfileEditor(it, profileError, model) { onPage(AccountPage.OVERVIEW) }
                        }
                        AccountPage.MANAGE -> {
                            SubscriptionCard(state.entitlement, details = true)
                            state.entitlement.grant.plan?.features.orEmpty().forEach { SupportingText(it) }
                            MidnightButton(stringResource(if (state.entitlement.allowed) R.string.account_renew
                                else R.string.account_choose_plan), { onPage(AccountPage.PLANS) }, primary = true)
                            MidnightButton(stringResource(R.string.account_devices), { onPage(AccountPage.DEVICES) })
                            MidnightButton(stringResource(R.string.account_plan_code), {
                                model.begin(RedemptionKind.SUBSCRIPTION)
                                onPage(AccountPage.REDEEM)
                            })
                        }
                        AccountPage.PLANS -> PlansPage(state, { plan ->
                            model.begin(RedemptionKind.SUBSCRIPTION, plan?.id)
                            onPage(AccountPage.REDEEM)
                        })
                        AccountPage.REDEEM, AccountPage.TRIAL -> {
                            if (page == AccountPage.TRIAL) TrialCard(state)
                            RedeemPage(model)
                        }
                        AccountPage.DEVICES -> DevicesPage(state.entitlement)
                        AccountPage.SUPPORT -> Column(Modifier.fillMaxWidth().midnightGlass().padding(16.dp)) {
                            SupportingText(stringResource(R.string.account_support_details))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DemoLabel() {
    Row(Modifier.fillMaxWidth().midnightGlass(accent = StormColors.ElectricIce).padding(10.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        StormAsset(R.drawable.signature_info, Modifier.size(19.dp), tint = StormColors.ElectricIce)
        Text(stringResource(R.string.account_demo), style = MaterialTheme.typography.labelMedium,
            color = StormColors.ElectricIce)
    }
}

@Composable
private fun ProfileCard(profile: AccountProfile, edit: () -> Unit) {
    Row(Modifier.fillMaxWidth().midnightGlass().padding(13.dp), horizontalArrangement = Arrangement.spacedBy(13.dp),
        verticalAlignment = Alignment.CenterVertically) {
        ProfileAvatar(profile, Modifier.size(66.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            SupportingText(stringResource(R.string.account_profile))
            Text(profile.displayName, color = StormColors.FrostWhite, style = MaterialTheme.typography.titleMedium)
            Text("@${profile.username}", color = StormColors.ElectricIce, style = MaterialTheme.typography.bodySmall.copy(
                textDirection = TextDirection.Ltr,
            ))
        }
        StormGlassIconButton(R.drawable.signature_edit, stringResource(R.string.account_edit_profile), edit)
    }
}

@Composable
private fun ProfileAvatar(profile: AccountProfile, modifier: Modifier) {
    val asset = when (profile.avatarStyle) {
        1 -> R.drawable.signature_mark_cyan
        2 -> R.drawable.signature_mark_gold
        else -> R.drawable.signature_account
    }
    val accent = when (profile.avatarStyle) {
        1 -> StormColors.ElectricIce
        2 -> StormColors.Champagne
        else -> StormColors.Border
    }
    val image by produceState<ImageBitmap?>(null, profile.avatarImage) {
        value = withContext(Dispatchers.IO) {
            profile.avatarImage?.let { data ->
                runCatching {
                    val bytes = Base64.decode(data, Base64.DEFAULT)
                    BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap()
                }.getOrNull()
            }
        }
    }
    Box(modifier.midnightGlass(CircleShape, accent).padding(4.dp), contentAlignment = Alignment.Center) {
        val rendered = image
        if (rendered != null) Image(rendered, stringResource(R.string.account_avatar_title),
            Modifier.fillMaxSize().midnightGlass(CircleShape), contentScale = ContentScale.Crop)
        else StormAsset(asset, Modifier.fillMaxSize(.54f), stringResource(R.string.account_avatar_title))
    }
}

@Composable
private fun ProfileEditor(profile: AccountProfile, error: Int?, model: AccountViewModel, saved: () -> Unit) {
    val name = rememberTextFieldState(profile.displayName)
    val username = rememberTextFieldState(profile.username)
    val photo = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        uri?.let(model::chooseImage)
    }
    Column(Modifier.fillMaxWidth().midnightGlass().padding(13.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            ProfileAvatar(profile, Modifier.size(76.dp))
            Text(stringResource(R.string.account_avatar_title), color = StormColors.FrostWhite,
                style = MaterialTheme.typography.titleMedium)
        }
        MidnightButton(stringResource(R.string.account_avatar_choose), {
            photo.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
        }, primary = true)
        if (profile.avatarImage != null) {
            MidnightButton(stringResource(R.string.account_avatar_remove), { model.chooseAvatar(profile.avatarStyle) })
        }
        MidnightButton(stringResource(R.string.account_avatar_default), { model.chooseAvatar(0) })
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            MidnightButton(stringResource(R.string.account_avatar_frost), { model.chooseAvatar(1) }, Modifier.weight(1f))
            MidnightButton(stringResource(R.string.account_avatar_gold), { model.chooseAvatar(2) }, Modifier.weight(1f))
        }
    }
    AccountTextField(name, R.string.account_display_name)
    AccountTextField(username, R.string.account_username, ltr = true)
    error?.let { Text(stringResource(it), color = StormColors.SoftRed, style = MaterialTheme.typography.bodyMedium) }
    MidnightButton(stringResource(R.string.account_save), {
        model.saveProfile(name.text.toString(), username.text.toString(), saved)
    }, primary = true)
}

@Composable
private fun AccountTextField(state: TextFieldState, label: Int, ltr: Boolean = false) {
    val description = stringResource(label)
    Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
        SupportingText(description)
        BasicTextField(state, modifier = Modifier.fillMaxWidth().semantics {
            contentDescription = description
        }, textStyle = MaterialTheme.typography.bodyLarge.copy(
            color = StormColors.FrostWhite, textDirection = if (ltr) TextDirection.Ltr else TextDirection.Content,
        ), cursorBrush = SolidColor(StormColors.ElectricIce),
            lineLimits = androidx.compose.foundation.text.input.TextFieldLineLimits.SingleLine,
            decorator = { input ->
                Row(Modifier.fillMaxWidth().midnightGlass().padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    if (ltr) Text("@", color = StormColors.Secondary, modifier = Modifier.padding(end = 4.dp))
                    Box(Modifier.weight(1f)) { input() }
                }
            })
    }
}

@Composable
private fun SubscriptionCard(entitlement: Entitlement, details: Boolean = false, onClick: (() -> Unit)? = null) {
    val grant = entitlement.grant
    val (tone, badge) = accessAppearance(entitlement)
    Column(Modifier.fillMaxWidth().midnightGlass(accent = tone.copy(alpha = .7f))
        .then(if (onClick == null) Modifier else Modifier.clickable(role = Role.Button, onClick = onClick))
        .padding(15.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(stringResource(R.string.account_overview), color = StormColors.FrostWhite,
            style = MaterialTheme.typography.titleMedium)
        Row(Modifier.midnightGlass(CircleShape, tone).padding(horizontal = 10.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            if (entitlement.status == AccessStatus.CHECKING) {
                CircularProgressIndicator(Modifier.size(13.dp), color = tone, strokeWidth = 2.dp)
            } else {
                val statusIcon = when {
                    tone == StormColors.SoftRed -> R.drawable.signature_error
                    entitlement.allowed -> R.drawable.signature_success
                    else -> R.drawable.signature_info
                }
                StormAsset(statusIcon, Modifier.size(16.dp), tint = tone.takeIf { statusIcon == R.drawable.signature_info })
            }
            Text(stringResource(badge), color = tone, style = MaterialTheme.typography.labelLarge)
        }
        grant.plan?.let { plan ->
            DataLine(R.string.account_current_plan, plan.name)
            if (details && grant.activatedAt > 0) DataLine(R.string.account_activated_at, calendarDate(grant.activatedAt))
            if (grant.expiresAt > 0) DataLine(R.string.account_expiry, calendarDate(grant.expiresAt))
            if (entitlement.allowed) {
                SupportingText(stringResource(R.string.account_remaining))
                Text(countdown(entitlement), fontSize = if (plan.trial) 30.sp else 24.sp,
                    fontFamily = StormNumerals, fontWeight = FontWeight.SemiBold, color = tone)
            }
            val period = grant.expiresAt - grant.activatedAt
            if (period > 0 && entitlement.trustedNow > 0) {
                val remaining = (entitlement.remainingMillis.toFloat() / period).coerceIn(0f, 1f)
                Box(Modifier.fillMaxWidth().height(6.dp).background(StormColors.Border.copy(alpha = .43f), CircleShape)
                    .semantics { progressBarRangeInfo = ProgressBarRangeInfo(remaining, 0f..1f) }) {
                    Box(Modifier.fillMaxWidth(remaining).height(6.dp).background(tone, CircleShape))
                }
            }
            DataLine(R.string.account_active_devices,
                stringResource(R.string.account_device_total, grant.devices.count { it.authorized }, plan.maxDevices))
        }
    }
}

private fun accessAppearance(value: Entitlement): Pair<Color, Int> = when (value.status) {
    AccessStatus.ACTIVE_FREE_TRIAL -> if (value.remainingMillis <= 300_000)
        StormColors.Champagne to R.string.account_ending else StormColors.ElectricIce to R.string.account_trial_status
    AccessStatus.ACTIVE_SUBSCRIPTION -> if (value.remainingMillis <= 86_400_000)
        StormColors.Champagne to R.string.account_ending else StormColors.Emerald to R.string.account_active
    AccessStatus.CHECKING, AccessStatus.UNKNOWN -> StormColors.ElectricIce to R.string.account_checking
    AccessStatus.EXPIRED_SUBSCRIPTION -> StormColors.SoftRed to R.string.account_expired
    AccessStatus.EXPIRED_FREE_TRIAL -> StormColors.SoftRed to R.string.account_trial_expired
    AccessStatus.DEVICE_LIMIT_REACHED -> StormColors.SoftRed to R.string.account_limit
    AccessStatus.DEVICE_REVOKED -> StormColors.SoftRed to R.string.account_revoked
    AccessStatus.SUSPENDED -> StormColors.SoftRed to R.string.account_suspended
    AccessStatus.VALIDATION_ERROR -> StormColors.Champagne to R.string.account_unavailable
    AccessStatus.NO_SUBSCRIPTION -> StormColors.Secondary to R.string.account_inactive
}

@Composable
private fun countdown(value: Entitlement): String {
    val seconds = (value.remainingMillis + 999L) / 1_000L
    val hours = seconds / 3_600
    val minutes = seconds / 60 % 60
    return when {
        value.grant.plan?.trial == true -> String.format(LocalConfiguration.current.locales[0],
            "%02d:%02d:%02d", hours, minutes, seconds % 60)
        hours >= 24 -> stringResource(R.string.account_days_hours, hours / 24, hours % 24)
        else -> stringResource(R.string.account_hours_minutes, hours, minutes)
    }
}

@Composable
private fun PlansPage(state: AccountState, redeem: (SubscriptionPlan?) -> Unit) {
    val plans = state.plans.filterNot { it.trial }
    when {
        state.plansLoading -> SupportingText(stringResource(R.string.account_checking))
        state.networkError && plans.isEmpty() -> SupportingText(stringResource(R.string.account_no_backend))
        plans.isEmpty() -> SupportingText(stringResource(R.string.account_plans_empty))
    }
    val uriHandler = LocalUriHandler.current
    plans.forEach { plan ->
        val purchase = if (BuildConfig.ACCOUNT_TELEGRAM_PURCHASES) telegramPurchaseUrl(plan.purchaseUrl) else null
        Column(Modifier.fillMaxWidth().midnightGlass(accent = StormColors.Champagne).padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(7.dp)) {
            Text(plan.name, color = StormColors.FrostWhite, style = MaterialTheme.typography.titleMedium)
            if (plan.description.isNotBlank()) SupportingText(plan.description)
            DataLine(R.string.account_device_limit, plan.maxDevices.toString())
            SupportingText(duration(plan.durationSeconds))
            plan.features.forEach { SupportingText(it) }
            price(plan)?.let { Text(it, color = StormColors.Champagne, style = MaterialTheme.typography.titleMedium) }
            MidnightButton(stringResource(R.string.account_plan_code), { redeem(plan) }, primary = true)
            if (purchase != null) MidnightButton(stringResource(R.string.account_purchase), {
                runCatching { uriHandler.openUri(purchase) }
            })
        }
    }
    MidnightButton(stringResource(R.string.account_redeem_title), { redeem(null) }, primary = plans.isEmpty())
}

private fun telegramPurchaseUrl(raw: String?): String? = raw?.let {
    val uri = runCatching { URI(it) }.getOrNull()
    it.takeIf { uri?.scheme == "https" && uri.host == "t.me" && uri.userInfo == null &&
        uri.port == -1 && uri.path.length > 1 }
}

@Composable
private fun RedeemPage(model: AccountViewModel) {
    val form by model.form.collectAsStateWithLifecycle()
    val text = remember(form.kind, form.planId) { TextFieldState(form.code) }
    val status = when {
        text.text.toString() == form.code -> form.result.status
        text.text.isEmpty() -> CodeStatus.EMPTY
        text.text.length == RedeemFormat.length -> CodeStatus.VALIDATING
        else -> CodeStatus.INCOMPLETE
    }
    val active = status == CodeStatus.ACTIVATING
    SupportingText(stringResource(R.string.account_redeem_intro))
    RedeemCodeField(text, status, enabled = !active, onEdit = { model.edit(it) }, onReject = model::rejectFormat)
    form.result.plan?.takeIf { status == CodeStatus.VALID }?.let { plan ->
        Column(Modifier.fillMaxWidth().midnightGlass(accent = StormColors.Emerald).padding(11.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(plan.name, color = StormColors.FrostWhite, style = MaterialTheme.typography.titleMedium)
            SupportingText(duration(plan.durationSeconds))
            DataLine(R.string.account_device_limit, plan.maxDevices.toString())
        }
    }
    MidnightButton(stringResource(R.string.account_redeem), {
        if (text.text.toString() == model.form.value.code) model.redeem()
    }, enabled = status == CodeStatus.VALID, busy = active, primary = true)
    if (status == CodeStatus.NETWORK_ERROR || status == CodeStatus.RATE_LIMITED) {
        MidnightButton(stringResource(R.string.account_redeem_retry), { model.edit(form.code, retry = true) })
    }
    if (model.demo) {
        val trial = form.kind == RedemptionKind.TRIAL
        MidnightButton(stringResource(if (trial) R.string.account_demo_trial else R.string.account_demo_subscription), {
            val code = model.demoCode(form.kind, form.planId) ?: return@MidnightButton
            text.edit { replace(0, length, code) }
        }, enabled = !active)
    }
}

@Composable
private fun TrialCard(state: AccountState) {
    val trial = state.plans.firstOrNull { it.trial }
    Column(Modifier.fillMaxWidth().midnightGlass(accent = StormColors.ElectricIce).padding(15.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)) {
        StormAsset(R.drawable.signature_clock, Modifier.size(31.dp), tint = StormColors.ElectricIce)
        Text(stringResource(R.string.account_free_trial), style = MaterialTheme.typography.titleMedium,
            color = StormColors.FrostWhite)
        SupportingText(stringResource(R.string.account_trial_intro))
        trial?.let {
            DataLine(R.string.account_trial_duration, duration(it.durationSeconds))
            it.features.forEach { feature -> SupportingText(feature) }
        }
        SupportingText(stringResource(R.string.account_trial_eligibility))
    }
}

@Composable
private fun DevicesPage(entitlement: Entitlement) {
    val grant = entitlement.grant
    val devices = grant.devices.sortedByDescending { it.current }
    grant.plan?.let {
        DataLine(R.string.account_active_devices,
            stringResource(R.string.account_device_total, devices.count { device -> device.authorized }, it.maxDevices))
    }
    if (devices.isEmpty()) SupportingText(stringResource(R.string.account_no_devices))
    devices.forEach { DeviceCard(it) }
}

@Composable
private fun DeviceCard(device: RegisteredDevice) {
    Column(Modifier.fillMaxWidth().midnightGlass(accent = if (device.current) StormColors.ElectricIce
        else StormColors.Border).padding(14.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            StormAsset(R.drawable.signature_devices, Modifier.size(25.dp), tint = StormColors.ElectricIce)
            Text(device.name, color = StormColors.FrostWhite, style = MaterialTheme.typography.titleMedium)
        }
        SupportingText(device.platform)
        if (device.current) SupportingText(stringResource(R.string.account_current_device))
        if (!device.authorized) Text(stringResource(R.string.account_device_off), color = StormColors.SoftRed)
        if (device.activatedAt > 0) DataLine(R.string.account_activated_at, calendarDate(device.activatedAt))
        if (device.lastActiveAt > 0) DataLine(R.string.account_device_last_active, calendarDate(device.lastActiveAt))
    }
}

@Composable
private fun AccountTile(label: Int, icon: Int, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().midnightGlass().clickable(role = Role.Button, onClick = onClick)
        .padding(horizontal = 12.dp, vertical = 13.dp), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(9.dp)) {
        StormAsset(icon, Modifier.size(23.dp), tint = StormColors.ElectricIce)
        Text(stringResource(label), color = StormColors.FrostWhite, style = MaterialTheme.typography.bodyLarge,
            modifier = Modifier.weight(1f))
        StormAsset(R.drawable.signature_chevron_right, Modifier.size(18.dp), tint = StormColors.Secondary)
    }
}

@Composable
private fun SupportingText(value: String) {
    Text(value, color = StormColors.Secondary, style = MaterialTheme.typography.bodyMedium)
}

@Composable
private fun DataLine(label: Int, value: String) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(stringResource(label), modifier = Modifier.weight(1f), color = StormColors.Secondary,
            style = MaterialTheme.typography.bodyMedium)
        Text(value, modifier = Modifier.weight(1f), color = StormColors.FrostWhite,
            style = MaterialTheme.typography.bodyMedium, textAlign = androidx.compose.ui.text.style.TextAlign.End)
    }
}

@Composable
private fun duration(seconds: Long): String = when {
    seconds >= 86_400 -> stringResource(R.string.account_duration_days, seconds / 86_400)
    seconds >= 60 -> stringResource(R.string.account_duration_minutes, seconds / 60)
    else -> stringResource(R.string.account_duration_seconds, seconds)
}

@Composable
private fun calendarDate(millis: Long): String =
    DateFormat.getDateInstance(DateFormat.MEDIUM, LocalConfiguration.current.locales[0]).format(Date(millis))

@Composable
private fun price(plan: SubscriptionPlan): String? {
    val amount = plan.priceMinorUnits ?: return null
    val locale = LocalConfiguration.current.locales[0]
    return runCatching {
        val currency = Currency.getInstance(requireNotNull(plan.currency))
        NumberFormat.getCurrencyInstance(locale).apply { this.currency = currency }.format(
            BigDecimal.valueOf(amount).movePointLeft(min(4, currency.defaultFractionDigits.coerceAtLeast(0)))
        )
    }.getOrNull()
}
