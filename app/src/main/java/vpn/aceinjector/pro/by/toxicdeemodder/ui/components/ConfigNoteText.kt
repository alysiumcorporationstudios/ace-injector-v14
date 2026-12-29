package vpn.aceinjector.pro.by.toxicdeemodder.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import vpn.aceinjector.pro.by.toxicdeemodder.util.NoteLimits

@Composable
fun ConfigNoteText(
    note: String,
    modifier: Modifier = Modifier,
    style: TextStyle = MaterialTheme.typography.bodySmall,
    color: Color = MaterialTheme.colorScheme.primary,
    fadeColor: Color = MaterialTheme.colorScheme.surface
) {
    if (note.isBlank()) return
    val linkColor = MaterialTheme.colorScheme.primary
    val formatted = remember(note, linkColor) {
        RichTextFormatter.parseSafeHtml(note, linkColor = linkColor)
    }
    val needsToggle = formatted.text.length > NoteLimits.COLLAPSED_VISIBLE_CHARS ||
        formatted.text.lines().size > NoteLimits.COLLAPSED_MAX_LINES
    var expanded by remember(note) { mutableStateOf(false) }

    Column(modifier = modifier.fillMaxWidth()) {
        Box(modifier = Modifier.fillMaxWidth()) {
            Text(
                text = formatted,
                style = style,
                color = color,
                maxLines = if (!needsToggle || expanded) Int.MAX_VALUE else NoteLimits.COLLAPSED_MAX_LINES,
                overflow = if (!needsToggle || expanded) TextOverflow.Clip else TextOverflow.Ellipsis
            )
            if (needsToggle && !expanded) {
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .height(28.dp)
                        .background(
                            Brush.verticalGradient(
                                colors = listOf(Color.Transparent, fadeColor)
                            )
                        )
                )
            }
        }
        if (needsToggle) {
            Text(
                text = if (expanded) "Show less" else "Read more",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier
                    .clickable { expanded = !expanded }
                    .align(Alignment.Start)
            )
        }
    }
}
