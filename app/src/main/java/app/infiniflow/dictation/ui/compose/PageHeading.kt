package app.infiniflow.dictation.ui.compose

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Kicker labels in the ink-and-iron style, one per page. */
private val kickers = mapOf(
    "home" to "DICTATION / 01",
    "dictionary" to "VOCABULARY / 02",
    "snippets" to "SHORTCUTS / 03",
    "insights" to "STATS / 04",
    "settings" to "PREFERENCES / 05",
)

/** The page heading: a small monospace kicker over a heavy title. No bar or banner behind it. */
@Composable
fun PageHeading(title: String) {
    Column {
        HeadingBase(title)
        UpdatePill()
    }
}

@Composable
private fun HeadingBase(title: String) {
    if (LocalStyle.current == Style.HOLO) {
        // Holographic: a large title over a short cyan bar, like a HUD readout.
        Column(Modifier.padding(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 8.dp)) {
            Text(title.uppercase(), style = MaterialTheme.typography.headlineMedium, color = MaterialTheme.colorScheme.onSurface)
            Box(Modifier.padding(top = 8.dp).height(3.dp).width(56.dp).background(MaterialTheme.colorScheme.primary))
        }
        return
    }
    if (LocalStyle.current == Style.EDITORIAL) {
        // Editorial: a serif title over a hairline rule, like a section head in print.
        Column(Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 8.dp)) {
            Text(title, style = MaterialTheme.typography.displaySmall, color = MaterialTheme.colorScheme.onSurface)
            Box(Modifier.fillMaxWidth().padding(top = 10.dp).height(1.dp).background(MaterialTheme.colorScheme.outlineVariant))
        }
        return
    }
    if (LocalStyle.current == Style.CONTROL_ROOM) {
        // Control Room: a command prompt for the page. The command strip above handles the status bar.
        Column(Modifier.padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 8.dp)) {
            Text(
                "> ${title.lowercase()}_",
                style = MaterialTheme.typography.headlineSmall,
                color = MaterialTheme.colorScheme.tertiary
            )
            Box(Modifier.fillMaxWidth().padding(top = 8.dp).height(1.dp).background(MaterialTheme.colorScheme.outlineVariant))
        }
        return
    }
    Column(Modifier.statusBarsPadding().padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 8.dp)) {
        Text(
            kickers[title.lowercase()] ?: title.uppercase(),
            fontFamily = FontFamily.Monospace,
            fontSize = 11.sp,
            letterSpacing = 2.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            title.uppercase(),
            style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Black),
            color = MaterialTheme.colorScheme.onSurface
        )
    }
}
