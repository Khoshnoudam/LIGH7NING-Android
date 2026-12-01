package com.v2ray.ang.ui.mobile.main.component

import androidx.annotation.DrawableRes
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import com.v2ray.ang.R

private val SteelRim = Brush.verticalGradient(listOf(
    Color(0xFFE7F9FF), Color(0xFF3B7EA7), Color(0xFF071520), Color(0xFF8DA8BC), Color(0xFF172936),
))
private val AmberRim = Brush.verticalGradient(listOf(
    Color(0xFFFFFCD9), Color(0xFFFFCE48), Color(0xFF96510B), Color(0xFFFFE078), Color(0xFFFFA20A),
))
private val GlassShade = Brush.verticalGradient(
    0f to Color(0x57000513), .43f to Color.Transparent, .76f to Color(0x32000A16), 1f to Color(0xA800070F),
)

@Composable
internal fun FlagBadge(code: String, selected: Boolean, modifier: Modifier) {
    val flag = flagResource(code)
    Box(
        modifier.background(
            Brush.radialGradient(listOf(
                if (selected) Color(0xE9FFC32C) else Color(0x703DBDFF),
                if (selected) Color(0xA1FFA117) else Color(0x3640A5D5),
                Color.Transparent,
            )), CircleShape
        ).padding(3.dp).clip(CircleShape).background(Color(0xFF040C13))
            .border(if (selected) 1.65.dp else 1.1.dp, if (selected) AmberRim else SteelRim, CircleShape)
            .padding(3.dp).clip(CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        if (flag == null) {
            StormIcon(IconMark.Globe, StormCyan, Modifier.size(20.dp))
        } else {
            // Compress the full flag into the circle so symbols by the hoist remain visible.
            Image(painterResource(flag), null, Modifier.fillMaxSize(), contentScale = ContentScale.FillBounds)
            Box(Modifier.fillMaxSize().background(GlassShade))
            Canvas(Modifier.fillMaxSize()) {
                drawOval(
                    Brush.verticalGradient(listOf(Color(0xCEFFFFFF), Color(0x18C9F0FF), Color.Transparent)),
                    topLeft = Offset(size.width * .10f, size.height * .025f),
                    size = Size(size.width * .80f, size.height * .48f),
                )
            }
        }
        Box(Modifier.fillMaxSize().border(.65.dp, if (selected) Color(0xA1FFF4B1) else Color(0x9DBDDFF5), CircleShape))
    }
}

// Country flag raster images are from FlagCDN (https://flagcdn.com/).
@DrawableRes
private fun flagResource(code: String): Int? = when (code) {
    "AU" -> R.drawable.location_flag_au
    "AT" -> R.drawable.location_flag_at
    "BE" -> R.drawable.location_flag_be
    "BR" -> R.drawable.location_flag_br
    "CA" -> R.drawable.location_flag_ca
    "CZ" -> R.drawable.location_flag_cz
    "DK" -> R.drawable.location_flag_dk
    "FI" -> R.drawable.location_flag_fi
    "FR" -> R.drawable.location_flag_fr
    "DE" -> R.drawable.location_flag_de
    "IN" -> R.drawable.location_flag_in
    "ID" -> R.drawable.location_flag_id
    "IE" -> R.drawable.location_flag_ie
    "IT" -> R.drawable.location_flag_it
    "JP" -> R.drawable.location_flag_jp
    "LT" -> R.drawable.location_flag_lt
    "NL" -> R.drawable.location_flag_nl
    "NO" -> R.drawable.location_flag_no
    "PL" -> R.drawable.location_flag_pl
    "RO" -> R.drawable.location_flag_ro
    "RS" -> R.drawable.location_flag_rs
    "SG" -> R.drawable.location_flag_sg
    "ES" -> R.drawable.location_flag_es
    "SE" -> R.drawable.location_flag_se
    "CH" -> R.drawable.location_flag_ch
    "GB" -> R.drawable.location_flag_gb
    "US" -> R.drawable.location_flag_us
    else -> null
}
