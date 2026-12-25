package app.infiniflow.dictation.ui.compose

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.infiniflow.dictation.Appearance
import app.infiniflow.dictation.Settings

/**
 * One style choice in Settings: a small picture of that style, in its own palette and shapes, with
 * its name under it. The selected one has a ring in the accent colour.
 */
@Composable
fun StyleCard(style: Style, selected: Boolean, onClick: () -> Unit) {
    val dark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val primary = Color(Appearance.primary(dark, Settings.accent))
    val scheme = tonal(dark, primary, style)
    val ring = if (selected) MaterialTheme.colorScheme.primary else Color.Transparent
    Column(
        Modifier.clickable(onClick = onClick),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        CompositionLocalProvider(LocalStyle provides style) {
            MaterialTheme(colorScheme = scheme, shapes = shapesFor(style)) {
                Column(
                    Modifier
                        .width(132.dp)
                        .height(168.dp)
                        .clip(RoundedCornerShape(18.dp))
                        .border(2.dp, ring, RoundedCornerShape(18.dp))
                        .background(scheme.background)
                        .padding(10.dp)
                ) {
                    Text(
                        "InfiniFlow",
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        color = scheme.onSurface
                    )
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(6.dp)) {
                        Box(
                            Modifier.weight(1f).height(34.dp)
                                .brutal(fill = scheme.surfaceContainerHigh, radius = 10.dp, offset = 2.dp)
                        )
                        Box(
                            Modifier.weight(1f).height(34.dp)
                                .brutal(fill = scheme.surfaceContainerHigh, radius = 10.dp, offset = 2.dp)
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                    Box(
                        Modifier.fillMaxWidth().height(52.dp)
                            .brutal(fill = scheme.surfaceContainer, radius = 10.dp, offset = 2.dp)
                            .padding(8.dp)
                    ) {
                        Column {
                            Box(Modifier.fillMaxWidth(0.8f).height(5.dp).background(scheme.onSurfaceVariant, RoundedCornerShape(3.dp)))
                            Spacer(Modifier.height(6.dp))
                            Box(Modifier.fillMaxWidth(0.55f).height(5.dp).background(scheme.onSurfaceVariant, RoundedCornerShape(3.dp)))
                        }
                    }
                    Spacer(Modifier.weight(1f))
                    if (style == Style.CONTROL_ROOM) {
                        // The Control Room key sits at the bottom right, as in the app.
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = androidx.compose.foundation.layout.Arrangement.End) {
                            Box(
                                Modifier.height(18.dp).brutal(fill = scheme.primary, radius = 0.dp).padding(horizontal = 6.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text("[ \u25CF DICTATE ]", fontSize = 8.sp, fontWeight = FontWeight.Bold, color = scheme.onPrimary)
                            }
                        }
                    } else {
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Box(Modifier.size(8.dp).background(scheme.onSurfaceVariant, CircleShape))
                            Spacer(Modifier.weight(1f))
                            // The real mic button for this style, drawn by the same code as the app.
                            RoundControl(30, micBrush(), onClick = {}) {
                                Icon(Icons.Rounded.Mic, contentDescription = null, tint = scheme.onPrimary, modifier = Modifier.size(16.dp))
                            }
                            Spacer(Modifier.weight(1f))
                            Box(Modifier.size(8.dp).background(scheme.onSurfaceVariant, CircleShape))
                        }
                    }
                }
            }
        }
        Spacer(Modifier.height(6.dp))
        Text(
            style.label,
            fontSize = 13.sp,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
            color = MaterialTheme.colorScheme.onSurface
        )
    }
}
