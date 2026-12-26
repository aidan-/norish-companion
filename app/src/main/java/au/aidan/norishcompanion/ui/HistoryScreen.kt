package au.aidan.norishcompanion.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.PullToRefreshDefaults
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import au.aidan.norishcompanion.data.Attempt
import au.aidan.norishcompanion.data.Entry
import au.aidan.norishcompanion.data.Stage
import java.text.DateFormat
import java.util.Date
import kotlinx.coroutines.launch
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

private fun timestamp(time: Long) = DateFormat.getDateTimeInstance(
    DateFormat.MEDIUM,
    DateFormat.SHORT
).format(Date(time))

@Composable
fun AttemptStatus(attempt: Attempt) {
    val issue = attempt.stage in setOf(Stage.Failed, Stage.Unknown, Stage.Stopped, Stage.Auth)
    val colors = MaterialTheme.colorScheme
    Text(
        attempt.stage.label,
        color = if (issue) colors.error else colors.primary,
        fontWeight = FontWeight.SemiBold
    )
    attempt.note?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
    RetryTime(attempt)
}

@Composable
private fun RetryTime(attempt: Attempt?) {
    if (attempt != null &&
        attempt.retryAt > 0 &&
        attempt.stage in
        setOf(Stage.Retrying, Stage.Queued, Stage.Active)
    ) {
        Text(
            "Next retry: ${timestamp(attempt.retryAt)}",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

class HistoryActions(
    val settings: () -> Unit,
    val delete: (String?) -> Unit,
    val refresh: (Attempt) -> Unit,
    val retry: (Attempt) -> Unit,
    val sendSkipped: (String, String) -> Unit
)

@Composable
fun HistoryScreen(
    history: List<Entry>,
    connectionId: String?,
    actions: HistoryActions,
    initialSelection: String? = null,
    refreshHistory: suspend () -> Boolean = { true }
) {
    var selected by rememberSaveable { mutableStateOf(initialSelection) }
    var deleteTarget by rememberSaveable { mutableStateOf<String?>(null) }
    val entry = history.find { it.share.id == selected }
    val needsAuth = history.any { item ->
        item.share.connectionId == connectionId && item.attempts.any { it.stage == Stage.Auth }
    }
    BackHandler(entry != null) { selected = null }
    Column(Modifier.widthIn(max = 600.dp).fillMaxWidth().fillMaxHeight().padding(18.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(
                if (entry == null) "Import history" else "Import details",
                modifier = Modifier.weight(1f),
                style = MaterialTheme.typography.headlineMedium,
                fontFamily = FontFamily.Serif,
                fontWeight = FontWeight.Bold
            )
            if (entry == null) {
                IconButton(onClick = actions.settings) {
                    Icon(
                        Icons.Default.Settings,
                        "Connection settings",
                        tint = MaterialTheme.colorScheme.primary
                    )
                }
            }
        }
        if (needsAuth) {
            Surface(
                onClick = actions.settings,
                color = MaterialTheme.colorScheme.errorContainer,
                shape = RoundedCornerShape(16.dp)
            ) {
                Text(
                    "Imports paused. Tap to verify your API key and permissions.",
                    modifier = Modifier.fillMaxWidth().padding(12.dp)
                )
            }
        }
        if (history.isNotEmpty()) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                if (entry != null) {
                    TextButton(onClick = { selected = null }) { Text("Back") }
                    Spacer(Modifier.weight(1f))
                }
                TextButton(onClick = { deleteTarget = entry?.share?.id.orEmpty() }) {
                    Text(if (entry == null) "Clear history" else "Delete entry")
                }
            }
        }
        if (entry != null) {
            Details(entry, connectionId, actions)
        } else if (history.isEmpty()) {
            Column(
                Modifier.fillMaxWidth().weight(1f),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterVertically)
            ) {
                Text("Share a recipe", style = MaterialTheme.typography.titleMedium)
                Text(
                    "Choose Share in your browser or chat app, then select Norish Companion.",
                    textAlign = TextAlign.Center
                )
            }
        } else {
            val scope = rememberCoroutineScope()
            val snackbar = remember { SnackbarHostState() }
            var refreshing by remember { mutableStateOf(false) }
            val pull = rememberPullToRefreshState()
            // Follow the indicator during the drag, then settle independently of the spinner.
            val released = refreshing || pull.isAnimating || pull.distanceFraction == 0f
            val offsetFraction by animateFloatAsState(
                targetValue = if (released) 0f else pull.distanceFraction,
                animationSpec = if (released) {
                    spring(dampingRatio = 0.85f, stiffness = Spring.StiffnessMediumLow)
                } else {
                    snap()
                },
                label = "History pull offset"
            )
            PullToRefreshBox(
                state = pull,
                isRefreshing = refreshing,
                onRefresh = {
                    if (!refreshing) {
                        refreshing = true
                        scope.launch {
                            val success = try {
                                refreshHistory()
                            } finally {
                                refreshing = false
                            }
                            if (!success) {
                                snackbar.showSnackbar(
                                    "Couldn’t refresh all imports. Try again later."
                                )
                            }
                        }
                    }
                },
                modifier = Modifier.fillMaxSize()
            ) {
                LazyColumn(
                    Modifier.fillMaxSize().graphicsLayer {
                        val threshold = PullToRefreshDefaults.PositionalThreshold.toPx()
                        val gap = 12.dp.toPx() * offsetFraction.coerceIn(0f, 1f)
                        translationY = threshold * offsetFraction + gap
                    },
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    items(history, key = { it.share.id }) { item ->
                        HistoryCard(item) { selected = item.share.id }
                    }
                }
                SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter))
            }
        }
    }
    deleteTarget?.let { target ->
        // Keep the exact scope the user picked, even if Room reloads during recreation.
        AlertDialog(
            onDismissRequest = { deleteTarget = null },
            title = { Text(if (target.isEmpty()) "Clear all history?" else "Delete this entry?") },
            text = {
                Text(
                    "Removes local records and stops pending work. Recipes already sent to Norish are kept."
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    actions.delete(target.ifEmpty { null })
                    selected = null
                    deleteTarget = null
                }) { Text("Delete") }
            },
            dismissButton = { TextButton(onClick = { deleteTarget = null }) { Text("Cancel") } }
        )
    }
}

private fun Entry.detectedLinks() = share.detected.lines().filter { it.isNotBlank() }.distinct()

@Composable
private fun ShareSummary(entry: Entry, selected: Int, total: Int) {
    Text(
        "${timestamp(entry.share.created)} · $selected of $total selected",
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant
    )
}

@Composable
private fun HistoryCard(entry: Entry, onClick: () -> Unit) {
    val links = entry.detectedLinks()
    val attempts = entry.attempts.groupBy { it.url }
    Surface(onClick = onClick, shape = RoundedCornerShape(20.dp)) {
        Column(
            Modifier.fillMaxWidth().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            links.forEachIndexed { index, url ->
                if (index >
                    0
                ) {
                    HorizontalDivider(
                        color = MaterialTheme.colorScheme.outline.copy(alpha = 0.2f)
                    )
                }
                val latest = attempts[url]?.maxByOrNull { it.created }
                val host = url.toHttpUrlOrNull()?.host ?: url
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    StatusBadge(latest?.stage)
                    RetryTime(latest)
                    Text(
                        latest?.name ?: host,
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        if (latest?.name == null) url else host,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            ShareSummary(entry, attempts.size, links.size)
        }
    }
}

@Composable
private fun Details(entry: Entry, connectionId: String?, actions: HistoryActions) {
    val attempts = entry.attempts.sortedByDescending { it.created }.groupBy { it.url }
    val links = entry.detectedLinks()
    val current = entry.share.connectionId == connectionId
    LazyColumn(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            Surface(shape = RoundedCornerShape(20.dp)) {
                Column(
                    Modifier.fillMaxWidth().padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text("Original shared text", style = MaterialTheme.typography.titleMedium)
                    SelectionContainer {
                        Text(entry.share.text, style = MaterialTheme.typography.bodyMedium)
                    }
                    ShareSummary(entry, attempts.size, links.size)
                }
            }
        }
        items(links, key = { it }) { url ->
            LinkCard(entry.share.id, url, attempts[url].orEmpty(), current, actions)
        }
    }
}

@Composable
private fun LinkCard(
    shareId: String,
    url: String,
    attempts: List<Attempt>,
    current: Boolean,
    actions: HistoryActions
) {
    val latest = attempts.firstOrNull()
    var expanded by rememberSaveable { mutableStateOf(false) }
    Surface(shape = RoundedCornerShape(20.dp)) {
        Row(
            Modifier.fillMaxWidth().padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                StatusBadge(latest?.stage)
                latest?.name?.let { Text(it, style = MaterialTheme.typography.titleMedium) }
                RecipeLink(url)
                latest?.note?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
                RetryTime(latest)
                if (attempts.size > 1) {
                    TextButton(onClick = { expanded = !expanded }) {
                        Text(if (expanded) "Hide attempts" else "Show ${attempts.size} attempts")
                    }
                    if (expanded) {
                        attempts.forEach { attempt ->
                            HorizontalDivider()
                            Text(
                                timestamp(attempt.created),
                                style = MaterialTheme.typography.labelMedium
                            )
                            AttemptStatus(attempt)
                        }
                    }
                }
            }
            if (current && latest == null) {
                FilledIconButton(onClick = { actions.sendSkipped(shareId, url) }) {
                    Icon(Icons.AutoMirrored.Filled.Send, "Send skipped link")
                }
            } else if (current &&
                latest != null &&
                (latest.stage == Stage.Failed || latest.paused)
            ) {
                FilledIconButton(onClick = {
                    if (latest.paused) actions.refresh(latest) else actions.retry(latest)
                }) {
                    Icon(Icons.Default.Refresh, if (latest.paused) "Refresh status" else "Retry")
                }
            }
        }
    }
}

@Composable
private fun RecipeLink(url: String) {
    val context = LocalContext.current
    val uriHandler = LocalUriHandler.current
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
            url,
            modifier = Modifier.weight(1f).clickable(onClickLabel = "Open link in browser") {
                try {
                    uriHandler.openUri(url)
                } catch (_: IllegalArgumentException) {
                    Toast.makeText(
                        context,
                        "No app available to open this link",
                        Toast.LENGTH_SHORT
                    ).show()
                }
            },
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.primary,
            textDecoration = TextDecoration.Underline
        )
        IconButton(onClick = {
            val clipboard = context.getSystemService(ClipboardManager::class.java)
            clipboard.setPrimaryClip(ClipData.newPlainText("Recipe URL", url))
            if (Build.VERSION.SDK_INT < 33) {
                Toast.makeText(context, "URL copied", Toast.LENGTH_SHORT).show()
            }
        }) {
            Icon(
                imageVector = copyIcon,
                contentDescription = "Copy URL",
                tint = MaterialTheme.colorScheme.primary
            )
        }
    }
}

private val copyIcon = ImageVector.Builder("Copy", 20.dp, 20.dp, 24f, 24f).apply {
    path(
        stroke = SolidColor(Color.Black),
        strokeLineWidth = 2f,
        strokeLineCap = StrokeCap.Round,
        strokeLineJoin = StrokeJoin.Round
    ) {
        moveTo(9f, 8f)
        horizontalLineTo(19f)
        quadTo(21f, 8f, 21f, 10f)
        verticalLineTo(20f)
        quadTo(21f, 22f, 19f, 22f)
        horizontalLineTo(9f)
        quadTo(7f, 22f, 7f, 20f)
        verticalLineTo(10f)
        quadTo(7f, 8f, 9f, 8f)
        close()
        moveTo(16f, 4f)
        quadTo(16f, 2f, 14f, 2f)
        horizontalLineTo(5f)
        quadTo(3f, 2f, 3f, 4f)
        verticalLineTo(15f)
        quadTo(3f, 16f, 4f, 16f)
    }
}.build()

@Composable
private fun StatusBadge(stage: Stage?) {
    val colors = MaterialTheme.colorScheme
    val (icon, tint) = when (stage) {
        Stage.Imported, Stage.Exists -> Icons.Default.CheckCircle to colors.primary
        Stage.Failed, Stage.Unknown, Stage.Stopped, Stage.Auth ->
            Icons.Default.Warning to
                colors.error
        null -> Icons.Default.Close to colors.onSurfaceVariant
        else -> Icons.Default.Info to colors.primary
    }
    Surface(shape = RoundedCornerShape(50), color = tint.copy(alpha = 0.1f), contentColor = tint) {
        Row(
            Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Icon(icon, null, Modifier.size(16.dp))
            Text(stage?.label ?: "Skipped", style = MaterialTheme.typography.labelMedium)
        }
    }
}
