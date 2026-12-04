package com.infinitum.core.designsystem

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

/**
 * Infinitum palette: WHITE background, BLACK lettering (William, 4 Dec 2026), with the #2454dd blue accent.
 * Commercial apps use this theme; no navy anywhere (brand rule: white, black, red/blue accents).
 */
object InfinitumColors {
    val Paper = Color(0xFFFFFFFF)
    val PaperRaised = Color(0xFFFFFFFF)
    val Ink = Color(0xFF000000)
    val InkSoft = Color(0xFF2A2D33)
    val Slate = Color(0xFF5B6270)
    val SlateLine = Color(0xFFD9D6CE)
    val Accent = Color(0xFF2454DD)
    val AccentInk = Color(0xFFFFFFFF)
    val Danger = Color(0xFFB3261E)
}

private val InfinitumLightScheme: ColorScheme = lightColorScheme(
    primary = InfinitumColors.Accent,
    onPrimary = InfinitumColors.AccentInk,
    primaryContainer = Color(0xFFDCE5FB),
    onPrimaryContainer = InfinitumColors.Ink,
    secondary = InfinitumColors.Slate,
    onSecondary = InfinitumColors.PaperRaised,
    background = InfinitumColors.Paper,
    onBackground = InfinitumColors.Ink,
    surface = InfinitumColors.PaperRaised,
    onSurface = InfinitumColors.Ink,
    surfaceVariant = Color(0xFFF2F2F2),
    onSurfaceVariant = InfinitumColors.Slate,
    outline = InfinitumColors.SlateLine,
    error = InfinitumColors.Danger,
    onError = InfinitumColors.PaperRaised,
)

/** Wraps content in the Infinitum editorial light theme. */
@Composable
fun InfinitumTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = InfinitumLightScheme, content = content)
}

@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
/** Editorial top bar: flat paper background, ink title, no elevation. */
@Composable
fun InfinitumTopBar(title: String) {
    TopAppBar(
        title = { Text(text = title, color = InfinitumColors.Ink) },
        colors = TopAppBarDefaults.topAppBarColors(
            containerColor = InfinitumColors.Paper,
            titleContentColor = InfinitumColors.Ink,
        ),
    )
}

/** Primary call to action in the accent blue. */
@Composable
fun InfinitumPrimaryButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Button(
        onClick = onClick,
        modifier = modifier.fillMaxWidth().height(52.dp),
        colors = ButtonDefaults.buttonColors(containerColor = InfinitumColors.Accent),
        shape = androidx.compose.foundation.shape.RoundedCornerShape(10.dp),
    ) {
        Text(text = text, color = InfinitumColors.AccentInk)
    }
}

/** Secondary action: ink outline on paper. */
@Composable
fun InfinitumSecondaryButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    OutlinedButton(
        onClick = onClick,
        modifier = modifier.fillMaxWidth().height(52.dp),
        shape = androidx.compose.foundation.shape.RoundedCornerShape(10.dp),
    ) {
        Text(text = text, color = InfinitumColors.Ink)
    }
}

/** Metric tile used by dashboards: small label, large value, optional caption. */
@Composable
fun InfinitumMetricCard(label: String, value: String, caption: String? = null, modifier: Modifier = Modifier) {
    Card(
        modifier = modifier,
        colors = CardDefaults.cardColors(containerColor = InfinitumColors.PaperRaised),
        shape = androidx.compose.foundation.shape.RoundedCornerShape(14.dp),
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(text = label.uppercase(), color = InfinitumColors.Slate, style = MaterialTheme.typography.labelSmall)
            Text(text = value, color = InfinitumColors.Ink, style = MaterialTheme.typography.headlineSmall)
            if (caption != null) {
                Text(text = caption, color = InfinitumColors.Slate, style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}

/** A list row with a title, subtitle and trailing status text. */
@Composable
fun InfinitumListRow(title: String, subtitle: String, trailing: String? = null, modifier: Modifier = Modifier) {
    Row(
        modifier = modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(text = title, color = InfinitumColors.Ink, style = MaterialTheme.typography.titleMedium)
            Text(text = subtitle, color = InfinitumColors.Slate, style = MaterialTheme.typography.bodyMedium)
        }
        if (trailing != null) {
            Text(text = trailing, color = InfinitumColors.Accent, style = MaterialTheme.typography.labelLarge)
        }
    }
}

/** Thin ink-red-free divider in the slate line colour. */
@Composable
fun InfinitumDivider(modifier: Modifier = Modifier) {
    Surface(modifier = modifier.fillMaxWidth().height(1.dp), color = InfinitumColors.SlateLine) {}
}

/** Spacer helper so screens stay on the 4/8/16 grid. */
@Composable
fun VerticalGap(size: Int) {
    Spacer(modifier = Modifier.height(size.dp))
}

/** Square placeholder mark used when a product has no logo asset yet. */
@Composable
fun InfinitumMark(size: Int = 40, modifier: Modifier = Modifier) {
    Surface(
        modifier = modifier.size(size.dp),
        color = InfinitumColors.Accent,
        shape = androidx.compose.foundation.shape.RoundedCornerShape(8.dp),
    ) {}
}
