package app.infiniflow.dictation.ui.compose

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.FilterChip
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ScrollableTabRow
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * The shape of a card in the current UI style: square in Control Room, rounded in Classic.
 * Every new card should use this so it follows the chosen style.
 */
@Composable
@ReadOnlyComposable
fun styledCardShape(): Shape =
    if (LocalStyle.current == Style.CONTROL_ROOM) RectangleShape else MaterialTheme.shapes.medium

/**
 * A row of tabs. Classic shows Material tabs. Control Room shows monospace labels with the
 * selected one marked and underlined.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FlowTabRow(labels: List<String>, selected: Int, onSelect: (Int) -> Unit) {
    if (LocalStyle.current == Style.BAUHAUS) {
        // Bauhaus: square blocks. The selected tab is a solid red block; each tab carries a circle, square or triangle.
        val scheme = MaterialTheme.colorScheme
        Row(
            Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            labels.forEachIndexed { i, label ->
                val on = i == selected
                Row(
                    Modifier
                        .background(if (on) scheme.primary else Color.Transparent)
                        .border(1.dp, if (on) scheme.primary else scheme.outline)
                        .clickable { onSelect(i) }
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    BauhausGlyph(index = i, diameter = 10.dp, tint = if (on) scheme.onPrimary else null)
                    Spacer(Modifier.width(8.dp))
                    Text(
                        label.uppercase(),
                        fontWeight = FontWeight.Bold,
                        fontSize = 13.sp,
                        color = if (on) scheme.onPrimary else scheme.onSurface
                    )
                }
            }
        }
        return
    }
    if (LocalStyle.current == Style.CONTROL_ROOM) {
        Row(
            Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            labels.forEachIndexed { i, label ->
                val on = i == selected
                Text(
                    label.uppercase(),
                    fontFamily = FontFamily.Monospace,
                    color = if (on) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                    textDecoration = if (on) TextDecoration.Underline else TextDecoration.None,
                    modifier = Modifier.clickable { onSelect(i) }.padding(vertical = 6.dp)
                )
            }
        }
        return
    }
    ScrollableTabRow(selectedTabIndex = selected, edgePadding = 16.dp) {
        labels.forEachIndexed { i, label ->
            Tab(selected = selected == i, onClick = { onSelect(i) }, text = { Text(label) })
        }
    }
}

/** A text button. Control Room shows it as a bracketed monospace label, such as [ translate ]. */
@Composable
fun FlowTextButton(label: String, onClick: () -> Unit, modifier: Modifier = Modifier, danger: Boolean = false) {
    if (LocalStyle.current == Style.CONTROL_ROOM) {
        Text(
            "[ ${label.lowercase()} ]",
            fontFamily = FontFamily.Monospace,
            color = if (danger) LocalSemantic.current.danger else MaterialTheme.colorScheme.primary,
            modifier = modifier.clickable(onClick = onClick).padding(horizontal = 6.dp, vertical = 8.dp)
        )
        return
    }
    if (LocalStyle.current == Style.BAUHAUS) {
        Text(
            label.uppercase(),
            fontWeight = FontWeight.Bold,
            color = if (danger) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
            modifier = modifier.clickable(onClick = onClick).padding(horizontal = 8.dp, vertical = 10.dp)
        )
        return
    }
    TextButton(onClick = onClick, modifier = modifier) {
        Text(label, color = if (danger) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary)
    }
}

/**
 * A selectable chip. Classic shows a Material filter chip. Control Room shows a bracketed monospace label:
 * [*] selected, [ ] not selected. A swatch, when given, shows the colour the chip stands for.
 */
@Composable
fun FlowChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    swatch: Color? = null,
    enabled: Boolean = true
) {
    if (LocalStyle.current == Style.BAUHAUS) {
        // Bauhaus: a square outlined block. Selected, it is a solid red block with white capitals.
        val scheme = MaterialTheme.colorScheme
        Row(
            modifier
                .background(if (selected) scheme.primary else Color.Transparent)
                .border(1.dp, if (selected) scheme.primary else if (enabled) scheme.outline else scheme.outlineVariant)
                .clickable(enabled = enabled, onClick = onClick)
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (swatch != null) {
                Box(Modifier.size(12.dp).background(swatch))
                Spacer(Modifier.width(8.dp))
            }
            Text(
                label.uppercase(),
                fontWeight = FontWeight.Bold,
                fontSize = 13.sp,
                color = when {
                    !enabled -> scheme.outlineVariant
                    selected -> scheme.onPrimary
                    else -> scheme.onSurface
                }
            )
        }
        return
    }
    if (LocalStyle.current == Style.CONTROL_ROOM) {
        Row(
            modifier
                .clickable(enabled = enabled, onClick = onClick)
                .padding(horizontal = 6.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (swatch != null) {
                Box(Modifier.size(10.dp).background(swatch, RectangleShape))
                Spacer(Modifier.width(6.dp))
            }
            Text(
                (if (selected) "[*] " else "[ ] ") + label.lowercase(),
                fontFamily = FontFamily.Monospace,
                color = when {
                    !enabled -> MaterialTheme.colorScheme.outlineVariant
                    selected -> MaterialTheme.colorScheme.primary
                    else -> MaterialTheme.colorScheme.onSurfaceVariant
                }
            )
        }
        return
    }
    FilterChip(
        selected = selected,
        onClick = onClick,
        enabled = enabled,
        label = { Text(label) },
        modifier = modifier,
        leadingIcon = if (swatch != null) ({ Box(Modifier.size(12.dp).background(swatch, CircleShape)) }) else null
    )
}
