package com.v2ray.ang.ui.designsystem

import androidx.annotation.DrawableRes
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.unit.dp
import com.v2ray.ang.R

private data class FlagArt(@param:DrawableRes val default: Int, @param:DrawableRes val selected: Int)

private val artwork = mapOf(
    "AU" to FlagArt(R.drawable.storm_flag_au_default, R.drawable.storm_flag_au_selected),
    "AT" to FlagArt(R.drawable.storm_flag_at_default, R.drawable.storm_flag_at_selected),
    "BE" to FlagArt(R.drawable.storm_flag_be_default, R.drawable.storm_flag_be_selected),
    "BR" to FlagArt(R.drawable.storm_flag_br_default, R.drawable.storm_flag_br_selected),
    "CA" to FlagArt(R.drawable.storm_flag_ca_default, R.drawable.storm_flag_ca_selected),
    "CZ" to FlagArt(R.drawable.storm_flag_cz_default, R.drawable.storm_flag_cz_selected),
    "DK" to FlagArt(R.drawable.storm_flag_dk_default, R.drawable.storm_flag_dk_selected),
    "FI" to FlagArt(R.drawable.storm_flag_fi_default, R.drawable.storm_flag_fi_selected),
    "FR" to FlagArt(R.drawable.storm_flag_fr_default, R.drawable.storm_flag_fr_selected),
    "DE" to FlagArt(R.drawable.storm_flag_de_default, R.drawable.storm_flag_de_selected),
    "IN" to FlagArt(R.drawable.storm_flag_in_default, R.drawable.storm_flag_in_selected),
    "ID" to FlagArt(R.drawable.storm_flag_id_default, R.drawable.storm_flag_id_selected),
    "IE" to FlagArt(R.drawable.storm_flag_ie_default, R.drawable.storm_flag_ie_selected),
    "IT" to FlagArt(R.drawable.storm_flag_it_default, R.drawable.storm_flag_it_selected),
    "JP" to FlagArt(R.drawable.storm_flag_jp_default, R.drawable.storm_flag_jp_selected),
    "LT" to FlagArt(R.drawable.storm_flag_lt_default, R.drawable.storm_flag_lt_selected),
    "NL" to FlagArt(R.drawable.storm_flag_nl_default, R.drawable.storm_flag_nl_selected),
    "NO" to FlagArt(R.drawable.storm_flag_no_default, R.drawable.storm_flag_no_selected),
    "PL" to FlagArt(R.drawable.storm_flag_pl_default, R.drawable.storm_flag_pl_selected),
    "RO" to FlagArt(R.drawable.storm_flag_ro_default, R.drawable.storm_flag_ro_selected),
    "RS" to FlagArt(R.drawable.storm_flag_rs_default, R.drawable.storm_flag_rs_selected),
    "SG" to FlagArt(R.drawable.storm_flag_sg_default, R.drawable.storm_flag_sg_selected),
    "ES" to FlagArt(R.drawable.storm_flag_es_default, R.drawable.storm_flag_es_selected),
    "SE" to FlagArt(R.drawable.storm_flag_se_default, R.drawable.storm_flag_se_selected),
    "CH" to FlagArt(R.drawable.storm_flag_ch_default, R.drawable.storm_flag_ch_selected),
    "GB" to FlagArt(R.drawable.storm_flag_gb_default, R.drawable.storm_flag_gb_selected),
    "US" to FlagArt(R.drawable.storm_flag_us_default, R.drawable.storm_flag_us_selected),
)

internal val StormCountryCodes: Set<String> get() = artwork.keys

@Composable
internal fun FlagBadge(code: String, selected: Boolean, modifier: Modifier = Modifier, enabled: Boolean = true) {
    val art = artwork[code]
    Box(modifier.aspectRatio(1f).alpha(if (enabled) 1f else .46f), contentAlignment = Alignment.Center) {
        if (art == null) StormAsset(R.drawable.signature_locations, Modifier.size(24.dp), tint = StormColors.Cyan)
        else Image(painterResource(if (selected && enabled && signatureAppearance.isOriginal) art.selected else art.default),
            contentDescription = null, Modifier.fillMaxSize(), contentScale = ContentScale.Fit)
    }
}
