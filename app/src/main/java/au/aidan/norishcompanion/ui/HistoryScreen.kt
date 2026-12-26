package au.aidan.norishcompanion.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import au.aidan.norishcompanion.data.Attempt
import au.aidan.norishcompanion.data.Entry
import au.aidan.norishcompanion.data.Stage
import java.text.DateFormat
import java.util.Date
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

private fun timestamp(time: Long) = DateFormat.getDateTimeInstance(
    DateFormat.MEDIUM,
    DateFormat.SHORT
).format(Date(time))

@Composable
fun AttemptStatus(attempt: Attempt) {
    val issue = attempt.stage in setOf(Stage.Failed, Stage.Unknown, Stage.Stopped)
    val colors = MaterialTheme.colorScheme
    Text(
        attempt.stage.label,
        color = if (issue) colors.error else colors.primary,
        fontWeight = FontWeight.SemiBold
    )
    attempt.note?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
}

class HistoryActions(
    val settings: () -> Unit,
    val delete: (String?) -> Unit,
    val refresh: (Attempt) -> Unit,
    val retry: (Attempt) -> Unit
)

@Composable
fun HistoryScreen(
    history: List<Entry>,
    connectionId: String?,
    actions: HistoryActions,
    initialSelection: String? = null
) {
    var selected by rememberSaveable { mutableStateOf(initialSelection) }
    var confirm by rememberSaveable { mutableStateOf(false) }
    val entry = history.find { it.share.id == selected }
    BackHandler(entry != null) { selected = null }
    val height = if (history.isEmpty()) Modifier else Modifier.fillMaxHeight()
    Column(Modifier.widthIn(max = 600.dp).fillMaxWidth().then(height).padding(18.dp)) {
        Text(
            if (entry == null) "Import history" else "Import details",
            style = MaterialTheme.typography.headlineMedium,
            fontFamily = FontFamily.Serif,
            fontWeight = FontWeight.Bold
        )
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            if (entry == null) {
                TextButton(onClick = actions.settings) { Text("Connection settings") }
            } else {
                TextButton(onClick = { selected = null }) { Text("Back") }
            }
            if (history.isNotEmpty()) {
                TextButton(onClick = { confirm = true }) {
                    Text(if (entry == null) "Clear history" else "Delete entry")
                }
            }
        }
        if (entry != null) {
            Details(entry, connectionId, actions)
        } else if (history.isEmpty()) {
            Text("Share a recipe", style = MaterialTheme.typography.titleMedium)
            Text("Choose Share in your browser or chat app, then select Norish Companion.")
        } else {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                items(history, key = { it.share.id }) { item ->
                    Surface(onClick = {
                        selected = item.share.id
                    }, shape = RoundedCornerShape(20.dp)) {
                        Column(
                            Modifier.fillMaxWidth().padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                timestamp(item.share.created),
                                style = MaterialTheme.typography.labelMedium
                            )
                            item.attempts.groupBy { it.url }.forEach { (url, attempts) ->
                                val last = attempts.maxBy { it.created }
                                val host = url.toHttpUrlOrNull()?.host ?: url
                                Text(last.name ?: host, fontWeight = FontWeight.SemiBold)
                                Text(if (last.name == null) url else host, maxLines = 1)
                                AttemptStatus(last)
                            }
                        }
                    }
                }
            }
        }
    }
    if (confirm) {
        AlertDialog(
            onDismissRequest = { confirm = false },
            title = { Text(if (entry == null) "Clear all history?" else "Delete this entry?") },
            text = {
                Text(
                    "Removes local records and stops pending work. Recipes already sent to Norish are kept."
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    actions.delete(entry?.share?.id)
                    selected = null
                    confirm = false
                }) { Text("Delete") }
            },
            dismissButton = { TextButton(onClick = { confirm = false }) { Text("Cancel") } }
        )
    }
}

@Composable
private fun Details(entry: Entry, connectionId: String?, actions: HistoryActions) {
    val attempts = entry.attempts.sortedByDescending { it.created }
    val current = entry.share.connectionId == connectionId
    LazyColumn(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            Text("Original shared text", fontWeight = FontWeight.Bold)
            SelectionContainer { Text(entry.share.text) }
        }
        item {
            Text("Detected links", fontWeight = FontWeight.Bold)
            SelectionContainer { Text(entry.share.detected) }
        }
        items(attempts, key = { it.id }) { attempt ->
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                HorizontalDivider()
                Text(timestamp(attempt.created), style = MaterialTheme.typography.labelMedium)
                attempt.name?.let { Text(it, style = MaterialTheme.typography.titleMedium) }
                Text(
                    if (attempt.stage ==
                        Stage.Pending
                    ) {
                        "Selected URL"
                    } else {
                        "Sent URL"
                    },
                    fontWeight = FontWeight.Bold
                )
                SelectionContainer { Text(attempt.url) }
                AttemptStatus(attempt)
                if (current && attempt.paused) {
                    TextButton(onClick = { actions.refresh(attempt) }) { Text("Refresh status") }
                }
                if (current &&
                    attempt.stage == Stage.Failed &&
                    attempts.first { it.url == attempt.url } == attempt
                ) {
                    TextButton(onClick = { actions.retry(attempt) }) { Text("Retry") }
                }
            }
        }
    }
}
