package app.infiniflow.dictation.ui.compose

import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

/** The page heading only: no bar or banner behind it. */
@Composable
fun PageHeading(title: String) {
    Text(
        title.uppercase(),
        style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Black),
        modifier = Modifier.statusBarsPadding().padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 8.dp)
    )
}
