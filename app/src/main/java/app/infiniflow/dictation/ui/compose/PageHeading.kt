package app.infiniflow.dictation.ui.compose

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

/** The page heading: the title inside a rounded pill that is only as wide as the text. */
@Composable
fun PageHeading(title: String) {
    Box(
        Modifier.statusBarsPadding().padding(start = 14.dp, top = 10.dp, bottom = 4.dp).wrapContentWidth(Alignment.Start)
    ) {
        Box(
            Modifier
                .hardShadow(RoundedCornerShape(50), offset = 3.dp)
                .border(2.dp, MaterialTheme.colorScheme.onSurface, RoundedCornerShape(50))
                .background(MaterialTheme.colorScheme.surfaceContainerHigh, RoundedCornerShape(50))
                .padding(horizontal = 16.dp, vertical = 6.dp)
        ) {
            Text(title, style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.onSurface)
        }
    }
}
