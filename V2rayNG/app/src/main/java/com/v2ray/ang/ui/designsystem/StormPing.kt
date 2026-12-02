package com.v2ray.ang.ui.designsystem

import androidx.annotation.DrawableRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.v2ray.ang.R

internal data class StormLatencyScale(val excellent: Long = 80, val good: Long = 150, val moderate: Long = 250) {
    init { require(0 < excellent && excellent < good && good < moderate) }
}

internal enum class StormPingGrade(@param:DrawableRes val bars: Int) {
    Unknown(R.drawable.signature_ping_unknown_0), Failed(R.drawable.signature_ping_failed_1),
    Excellent(R.drawable.signature_ping_excellent_4), Good(R.drawable.signature_ping_good_3),
    Moderate(R.drawable.signature_ping_fair_2), High(R.drawable.signature_ping_poor_1)
}

private val defaultLatencyScale = StormLatencyScale()

internal fun stormPingGrade(ping: Long?, scale: StormLatencyScale = defaultLatencyScale): StormPingGrade = when {
    ping == null -> StormPingGrade.Unknown
    ping <= 0 -> StormPingGrade.Failed
    ping <= scale.excellent -> StormPingGrade.Excellent
    ping <= scale.good -> StormPingGrade.Good
    ping <= scale.moderate -> StormPingGrade.Moderate
    else -> StormPingGrade.High
}

@Composable
internal fun StormPingIndicator(
    ping: Long?,
    modifier: Modifier = Modifier,
    pending: Boolean = false,
    scale: StormLatencyScale = defaultLatencyScale,
) {
    val grade = stormPingGrade(ping, scale)
    val label = when {
        pending -> "…"
        ping != null && ping > 0 -> stringResource(R.string.server_test_delay_value, ping)
        else -> stringResource(R.string.storm_ping_unknown)
    }
    val spoken = when {
        pending -> stringResource(R.string.connection_test_testing)
        grade == StormPingGrade.Failed -> stringResource(R.string.locations_ping_failed)
        else -> label
    }
    Row(
        modifier.clearAndSetSemantics { contentDescription = spoken },
        horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically,
    ) {
        StormAsset(grade.bars, Modifier.size(23.dp))
        Text(label, color = if (grade == StormPingGrade.Failed) signatureAppearance.error else signatureAppearance.text,
            fontFamily = StormNumerals, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, maxLines = 1)
    }
}
