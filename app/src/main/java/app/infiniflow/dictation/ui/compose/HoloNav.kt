package app.infiniflow.dictation.ui.compose

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.weight
import androidx.compose.foundation.shape.CutCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

/**
 * Holographic's section strip: four cut-corner tabs in a row. The current tab is lit with a cyan edge.
 * It replaces the bottom tabs for this style.
 */
@Composable
fun HoloNav(tab: Int, onSelect: (Int) -> Unit) {
    val names = listOf("HOME", "DICT", "SNIP", "INSIGHTS")
    val lit = MaterialTheme.colorScheme.primary
    val dim = MaterialTheme.colorScheme.outlineVariant
    Row(
        Modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = 12.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        names.forEachIndexed { i, name ->
            val on = tab == i
            val shape = CutCornerShape(6.dp)
            Box(
                Modifier.weight(1f)
                    .clickable { onSelect(i) }
                    .background(if (on) lit.copy(alpha = 0.16f) else MaterialTheme.colorScheme.surface, shape)
                    .border(1.dp, if (on) lit else dim, shape)
                    .padding(vertical = 10.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    name,
                    style = MaterialTheme.typography.labelMedium,
                    color = if (on) lit else MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}
