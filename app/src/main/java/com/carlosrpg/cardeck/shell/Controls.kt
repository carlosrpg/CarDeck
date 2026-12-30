package com.carlosrpg.cardeck.shell

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

// Plain looks for the diagnostics and the first deck; the skins come with the `theme` package.
internal val Back = Color(0xFF04090F)
internal val Card = Color(0xFF101A24)
internal val Raised = Color(0xFF22303D)
internal val Accent = Color(0xFF5DF2B0)
internal val Ink = Color(0xFFEEF2F7)

/** Text in the prototype's units. */
@Composable
internal fun Words(text: String, modifier: Modifier = Modifier, size: Int = 20, bold: Boolean = false, color: Color = Ink, align: TextAlign? = null) =
    Text(
        text, modifier, color, fontSize = size.sp, lineHeight = (size * 1.25f).sp,
        fontWeight = if (bold) FontWeight.Bold else FontWeight.Normal, textAlign = align,
    )

@Composable
internal fun BigButton(text: String, modifier: Modifier = Modifier, main: Boolean = false, size: Int = 20, onClick: () -> Unit) = Box(
    modifier.sizeIn(minWidth = 64.dp, minHeight = 64.dp).clip(RoundedCornerShape(18.dp)).background(if (main) Accent else Raised)
        .clickable(role = Role.Button, onClick = onClick).padding(horizontal = 12.dp, vertical = 8.dp),
    contentAlignment = Alignment.Center,
) { Words(text, size = size, bold = true, color = if (main) Back else Ink, align = TextAlign.Center) }

/** The same units for a page: the short side of the screen is 900. Panes get them from PaneHost. */
@Composable
internal fun DeckUnits(content: @Composable () -> Unit) {
    val metrics = LocalContext.current.resources.displayMetrics
    CompositionLocalProvider(LocalDensity provides Density(minOf(metrics.widthPixels, metrics.heightPixels) / 900f, 1f), content = content)
}
