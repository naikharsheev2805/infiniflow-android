package app.infiniflow.dictation.ui.compose

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.TouchApp
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import app.infiniflow.dictation.Permissions

/** One permission: what it is for, what stops working without it, and where to grant it. */
private class PermissionInfo(
    val name: String,
    val icon: ImageVector,
    val granted: Boolean,
    val purpose: String,
    val without: String,
    val open: () -> Unit
)

/** Every permission InfiniFlow asks for, why, and what you lose without it. Shown from Settings. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PermissionsScreen(onBack: () -> Unit) {
    val ctx = LocalContext.current
    // Read the live state each time this page opens, so a grant shows up at once.
    val refresh = Tick.count.intValue
    val appSettings = {
        ctx.startActivity(
            Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${ctx.packageName}"))
        )
    }
    val permissions = remember(refresh) {
        listOf(
            PermissionInfo(
                name = "Microphone",
                icon = Icons.Filled.Mic,
                granted = Permissions.microphone(ctx),
                purpose = "Hears you while you dictate. Each phrase is sent for recognition as you speak.",
                without = "Nothing works. InfiniFlow cannot listen, so there is no dictation, no live words and no dot animation.",
                open = appSettings
            ),
            PermissionInfo(
                name = "Notifications",
                icon = Icons.Filled.Notifications,
                granted = Permissions.notifications(ctx),
                purpose = "Shows that FlowDot is running, with a Stop button in the notification shade.",
                without = "The dot still works, but you cannot see or stop it from the shade. Android 13 and later hide the status.",
                open = appSettings
            ),
            PermissionInfo(
                name = "Display over other apps",
                icon = Icons.Filled.Layers,
                granted = Permissions.overlay(ctx),
                purpose = "Lets the floating FlowDot sit above other apps, so you can dictate anywhere.",
                without = "No floating dot in other apps. You can still dictate inside InfiniFlow itself.",
                open = { ctx.startActivity(Permissions.overlayScreen(ctx)) }
            ),
            PermissionInfo(
                name = "Accessibility",
                icon = Icons.Filled.TouchApp,
                granted = Permissions.accessibility(ctx),
                purpose = "Types your words straight into the box you are in. It reads only the focused text box, never passwords, and never records keystrokes. It also learns from edits you make to a dictation.",
                without = "Words go to the clipboard instead of into the box. The dot does not react to text fields, and edits are not learned.",
                open = { ctx.startActivity(Permissions.accessibilityScreen()) }
            )
        )
    }

    Scaffold(
        containerColor = Color.Transparent,
        topBar = {
            TopAppBar(
                title = { Text("Permissions") },
                colors = androidx.compose.material3.TopAppBarDefaults.topAppBarColors(containerColor = Color.Transparent),
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                }
            )
        }
    ) { padding ->
        LazyColumn(Modifier.padding(padding).fillMaxSize()) {
            item {
                Text(
                    "InfiniFlow asks for four things. Each one is listed here with why it is needed and what you lose without it. With the cloud engine, your voice is sent to Groq. With cloud cleanup on, your transcript is sent to Groq too. Choose the offline engine and on-device cleanup to keep both on your phone. Sign-in and feature flags go to InfiniFlow's Supabase project, and never include your audio or text. Updates and model downloads come from GitHub.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                )
            }
            items(permissions) { p -> PermissionCard(p) }
            item { Spacer(Modifier.height(24.dp)) }
        }
    }
}

@Composable
private fun PermissionCard(p: PermissionInfo) {
    val accent = if (p.granted) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error
    Card(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
        shape = RoundedCornerShape(24.dp),
        border = androidx.compose.foundation.BorderStroke(1.dp, accent.copy(alpha = 0.4f)),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh)
    ) {
        Column(Modifier.padding(18.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                // An icon in a glowing disc, so each permission reads at a glance.
                Box(
                    Modifier
                        .size(44.dp)
                        .clip(CircleShape)
                        .background(Brush.radialGradient(listOf(accent.copy(alpha = 0.35f), Color.Transparent))),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(p.icon, contentDescription = null, tint = accent)
                }
                Spacer(Modifier.size(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(p.name, style = MaterialTheme.typography.titleMedium)
                    Text(
                        if (p.granted) "On" else "Off",
                        style = MaterialTheme.typography.labelLarge,
                        color = accent
                    )
                }
                TextButton(onClick = p.open) { Text(if (p.granted) "Change" else "Turn on") }
            }
            Spacer(Modifier.height(12.dp))
            Text("Why it is needed", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(p.purpose, style = MaterialTheme.typography.bodyMedium)
            Spacer(Modifier.height(10.dp))
            Text("If it is off", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(p.without, style = MaterialTheme.typography.bodyMedium)
        }
    }
}
