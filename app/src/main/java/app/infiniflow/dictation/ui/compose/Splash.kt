package app.infiniflow.dictation.ui.compose

import android.provider.Settings as AndroidSettings
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import app.infiniflow.dictation.R
import kotlinx.coroutines.delay

/** A rounded, friendly face for the name. Poppins, under the SIL Open Font License. */
internal val FriendlyFont = FontFamily(Font(R.font.poppins_bold, FontWeight.Bold))

/** The opening: the name fades in, holds for a moment, then the app takes over. */
@Composable
fun SplashScreen(onFinished: () -> Unit) {
    val ctx = LocalContext.current
    val reduced = remember {
        AndroidSettings.Global.getFloat(ctx.contentResolver, AndroidSettings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f
    }
    val fade = remember { Animatable(0f) }

    LaunchedEffect(Unit) {
        if (reduced) {
            fade.snapTo(1f)
            delay(300)
        } else {
            fade.animateTo(1f, tween(900))
            delay(700)
        }
        onFinished()
    }

    Box(
        Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background),
        contentAlignment = Alignment.Center
    ) {
        Text(
            "InfiniFlow",
            fontFamily = FriendlyFont,
            fontWeight = FontWeight.Bold,
            fontSize = 60.sp,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.graphicsLayer { this.alpha = fade.value }
        )
    }
}
