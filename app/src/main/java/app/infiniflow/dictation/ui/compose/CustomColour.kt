package app.infiniflow.dictation.ui.compose

import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AlertDialogDefaults
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import app.infiniflow.dictation.Appearance
import app.infiniflow.dictation.Settings
import kotlin.random.Random

/** The colour being edited: the preset it belongs to (null for a new colour), its colour and its name. */
class CustomEdit(val presetId: String?, val argb: Int, val name: String)

/** The palette offered by the Swatches method. Chosen to read on both the light and the dark theme. */
private val swatchColours: List<Int> = listOf(
    0xFFF0A080, 0xFFB4502C, 0xFFE8C547, 0xFF9FD8A8, 0xFF2E6B3F, 0xFF4FB3BF, 0xFFA8C8FF, 0xFF2F5FB0,
    0xFFD0BCFF, 0xFF6750A4, 0xFFFFB0CC, 0xFF9E2F5C, 0xFFFFFFFF, 0xFFB0B0B0, 0xFF555555, 0xFF141414,
).map { it.toInt() }

/** The Android 12+ wallpaper accent shades, when the phone has them. */
private val wallpaperIds: List<Int> = listOf(
    android.R.color.system_accent1_100, android.R.color.system_accent1_200, android.R.color.system_accent1_300,
    android.R.color.system_accent1_400, android.R.color.system_accent1_500, android.R.color.system_accent1_600,
)

private fun hsvOf(argb: Int): FloatArray = FloatArray(3).also { android.graphics.Color.colorToHSV(argb, it) }

private fun argbOf(hue: Float, sat: Float, value: Float): Int =
    android.graphics.Color.HSVToColor(floatArrayOf(hue, sat, value))

private fun hexOf(argb: Int): String = "#%06X".format(argb and 0xFFFFFF)

/** Reads "#RRGGBB" (the # is optional). Returns null for anything else. */
private fun parseHex(text: String): Int? {
    val t = text.trim().removePrefix("#")
    if (!Regex("[0-9a-fA-F]{6}").matches(t)) return null
    return (0xFF000000L or t.toLong(16)).toInt()
}

/**
 * Makes a colour: by sliders, a hex code, a swatch (including the wallpaper shades), or a surprise.
 * "Save and use" saves it as a preset and uses it for the app. "Save preset" saves it without using it.
 * [onDone] gets the accent id to use, or null when nothing should change.
 */
@Composable
fun CustomColourDialog(edit: CustomEdit, onDone: (String?) -> Unit) {
    val ctx = LocalContext.current
    val controlRoom = LocalStyle.current == Style.CONTROL_ROOM
    val mono = if (controlRoom) FontFamily.Monospace else null
    val start = remember(edit) { hsvOf(edit.argb) }
    var hue by remember { mutableFloatStateOf(start[0]) }
    var sat by remember { mutableFloatStateOf(start[1]) }
    var brightness by remember { mutableFloatStateOf(start[2]) }
    var name by remember { mutableStateOf(edit.name) }
    var method by rememberSaveable { mutableIntStateOf(0) }
    val colour = argbOf(hue, sat, brightness)
    var hexText by remember { mutableStateOf(hexOf(colour)) }
    var hexOk by remember { mutableStateOf(true) }
    // Any change of colour updates the hex field, except while an incomplete code is being typed.
    LaunchedEffect(colour) { if (hexOk) hexText = hexOf(colour) }

    fun setFrom(argb: Int) {
        val h = hsvOf(argb)
        hue = h[0]
        sat = h[1]
        brightness = h[2]
    }

    fun save(use: Boolean) {
        val chosen = name.trim()
        if (edit.presetId == null) {
            val p = Appearance.addPreset(chosen, colour)
            onDone(if (use) "custom:${p.id}" else null)
        } else {
            Appearance.updatePreset(edit.presetId, chosen, colour)
            onDone(if (use) "custom:${edit.presetId}" else null)
        }
    }

    AlertDialog(
        onDismissRequest = { onDone(null) },
        shape = if (controlRoom) RectangleShape else AlertDialogDefaults.shape,
        title = {
            Text(
                if (controlRoom) "> ${if (edit.presetId == null) "NEW COLOUR" else "EDIT COLOUR"}" else if (edit.presetId == null) "New colour" else "Edit colour",
                fontFamily = mono,
                color = MaterialTheme.colorScheme.primary
            )
        },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(56.dp).background(Color(colour), if (controlRoom) RectangleShape else CircleShape))
                    Spacer(Modifier.width(12.dp))
                    Column {
                        Text(name.ifBlank { "My colour" }, fontFamily = mono, fontWeight = FontWeight.Bold)
                        Text(hexText, fontFamily = mono, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                Spacer(Modifier.height(12.dp))
                FlowTabRow(listOf("Sliders", "Hex", "Swatches", "Surprise"), method) { method = it }
                Spacer(Modifier.height(8.dp))
                when (method) {
                    0 -> {
                        ColourSlider("Hue", hue, 0f..360f, "${hue.toInt()}°") { hue = it }
                        ColourSlider("Saturation", sat, 0f..1f, "${(sat * 100).toInt()}%") { sat = it }
                        ColourSlider("Brightness", brightness, 0f..1f, "${(brightness * 100).toInt()}%") { brightness = it }
                    }
                    1 -> {
                        OutlinedTextField(
                            value = hexText,
                            onValueChange = { typed ->
                                hexText = typed
                                val parsed = parseHex(typed)
                                hexOk = parsed != null
                                if (parsed != null) setFrom(parsed)
                            },
                            label = { Text("Hex code, such as #FF8A3D") },
                            singleLine = true,
                            isError = !hexOk,
                            textStyle = if (controlRoom) LocalTextStyle.current.copy(fontFamily = FontFamily.Monospace) else LocalTextStyle.current,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                    2 -> {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            swatchColours.chunked(8).forEach { line ->
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    line.forEach { c -> SwatchBox(c, controlRoom) { setFrom(c) } }
                                }
                            }
                            if (Build.VERSION.SDK_INT >= 31) {
                                Text("From your wallpaper", style = MaterialTheme.typography.labelLarge, fontFamily = mono)
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    wallpaperIds.forEach { id -> SwatchBox(ContextCompat.getColor(ctx, id), controlRoom) { setFrom(ContextCompat.getColor(ctx, id)) } }
                                }
                            }
                        }
                    }
                    else -> {
                        Text(
                            "A random colour that reads well on both themes. Tap again for another.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(Modifier.height(8.dp))
                        FlowTextButton("another colour", onClick = {
                            hue = Random.nextFloat() * 360f
                            sat = 0.55f + Random.nextFloat() * 0.35f
                            brightness = 0.6f + Random.nextFloat() * 0.35f
                            hexOk = true
                        })
                    }
                }
                Spacer(Modifier.height(12.dp))
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it.take(24) },
                    label = { Text("Name") },
                    singleLine = true,
                    textStyle = if (controlRoom) LocalTextStyle.current.copy(fontFamily = FontFamily.Monospace) else LocalTextStyle.current,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    FlowTextButton("save preset", onClick = { save(use = false) })
                    if (edit.presetId != null) {
                        FlowTextButton("delete", danger = true, onClick = {
                            Appearance.deletePreset(edit.presetId)
                            if (Settings.accent == "custom:${edit.presetId}") Settings.accent = "orange"
                            onDone(null)
                        })
                    }
                }
            }
        },
        confirmButton = { FlowTextButton("save and use", onClick = { save(use = true) }) },
        dismissButton = { FlowTextButton("cancel", onClick = { onDone(null) }) }
    )
}

@Composable
private fun ColourSlider(label: String, value: Float, range: ClosedFloatingPointRange<Float>, shown: String, onChange: (Float) -> Unit) {
    Column(Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(label, style = MaterialTheme.typography.bodyMedium)
            Text(shown, style = MaterialTheme.typography.bodyMedium, fontFamily = if (LocalStyle.current == Style.CONTROL_ROOM) FontFamily.Monospace else null)
        }
        FlowSlider(value = value, onValueChange = onChange, valueRange = range)
    }
}

@Composable
private fun SwatchBox(argb: Int, controlRoom: Boolean, onPick: () -> Unit) {
    Box(
        Modifier
            .size(34.dp)
            .background(Color(argb), if (controlRoom) RectangleShape else CircleShape)
            .clickable(onClick = onPick)
    )
}
