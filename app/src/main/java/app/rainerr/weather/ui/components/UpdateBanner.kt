package app.rainerr.weather.ui.components

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.material3.TextButton
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import app.rainerr.weather.ui.UpdateState
import app.rainerr.weather.ui.theme.TextDim
import app.rainerr.weather.update.Changelog

/** Whether [UpdateBanner] draws anything for this state. */
fun UpdateState.showsBanner(): Boolean = when (this) {
    is UpdateState.Available, is UpdateState.Downloading, is UpdateState.NeedsPermission -> true
    is UpdateState.Failed -> release != null
    else -> false
}

/** Shown above the forecast when a newer Rainerr release is on GitHub. */
@Composable
fun UpdateBanner(state: UpdateState, onUpdate: () -> Unit) {
    val (title, detail) = when (state) {
        is UpdateState.Available -> "Update available" to "Rainerr ${state.release.version}"
        is UpdateState.Downloading -> "Downloading update" to "Rainerr ${state.release.version} · ${(state.progress * 100).toInt()}%"
        is UpdateState.NeedsPermission -> "Allow installing updates" to "Turn on \"Allow from this source\" for Rainerr, then come back."
        is UpdateState.Failed -> if (state.release == null) return else "Update failed" to state.message
        else -> return
    }
    GlassCard(null) {
        Column(Modifier.padding(horizontal = 16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f).padding(end = 12.dp)) {
                    Text(title, style = MaterialTheme.typography.titleMedium, color = Color.White)
                    Text(detail, style = MaterialTheme.typography.bodySmall, color = TextDim)
                }
                if (state !is UpdateState.Downloading) {
                    Button(
                        onClick = onUpdate,
                        colors = ButtonDefaults.buttonColors(containerColor = Color.White, contentColor = Color(0xFF1C3D6E)),
                    ) { Text(if (state is UpdateState.Available) "Update" else "Retry") }
                }
            }
            if (state is UpdateState.Available) {
                val changes = remember(state.release.notes) { Changelog.releaseItems(state.release.notes) }
                if (changes.isNotEmpty()) ChangeList(changes, max = 3, modifier = Modifier.padding(top = 10.dp))
            }
            if (state is UpdateState.Downloading) {
                LinearProgressIndicator(
                    progress = { state.progress }, color = Color.White, trackColor = Color.White.copy(alpha = 0.2f),
                    modifier = Modifier.fillMaxWidth().padding(top = 10.dp),
                )
            }
        }
    }
}

/** Shown once above the forecast after the app was updated: what the new version changed. */
@Composable
fun WhatsNewCard(entry: Changelog.Entry, onDismiss: () -> Unit, onOpenAbout: () -> Unit) {
    GlassCard(null) {
        Column(Modifier.padding(horizontal = 16.dp)) {
            Text("Updated to Rainerr ${entry.version}", style = MaterialTheme.typography.titleMedium, color = Color.White)
            ChangeList(entry.items, modifier = Modifier.padding(top = 8.dp))
            Row(Modifier.fillMaxWidth().padding(top = 4.dp), horizontalArrangement = androidx.compose.foundation.layout.Arrangement.End) {
                TextButton(onClick = onOpenAbout) { Text("All changes", color = TextDim) }
                TextButton(onClick = onDismiss) { Text("Got it", color = Color.White) }
            }
        }
    }
}

/**
 * Changes as a bulleted list. A line may open with a bold lead ("**About page:** …"), which is drawn
 * bold and white. With [max], the rest is summed up as "and 2 more".
 */
@Composable
fun ChangeList(items: List<String>, modifier: Modifier = Modifier, max: Int = Int.MAX_VALUE) {
    Column(modifier) {
        items.take(max).forEach { item ->
            Row(Modifier.padding(vertical = 2.dp)) {
                Text("•", style = MaterialTheme.typography.bodySmall, color = TextDim, modifier = Modifier.padding(end = 8.dp))
                Text(styledChange(item), style = MaterialTheme.typography.bodySmall, color = TextDim)
            }
        }
        val more = items.size - max
        if (more > 0) {
            Text(
                if (more == 1) "and 1 more change" else "and $more more changes",
                style = MaterialTheme.typography.bodySmall, color = TextDim, modifier = Modifier.padding(start = 16.dp, top = 2.dp),
            )
        }
    }
}

private val BOLD = Regex("""\*\*(.+?)\*\*""")

/** Markdown bold (`**text**`) becomes bold white text; everything else stays as written. */
internal fun styledChange(item: String): AnnotatedString = buildAnnotatedString {
    var at = 0
    for (m in BOLD.findAll(item)) {
        append(item.substring(at, m.range.first))
        withStyle(SpanStyle(fontWeight = FontWeight.SemiBold, color = Color.White)) { append(m.groupValues[1]) }
        at = m.range.last + 1
    }
    append(item.substring(at))
}
