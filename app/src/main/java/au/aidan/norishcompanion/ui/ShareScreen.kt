package au.aidan.norishcompanion.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import au.aidan.norishcompanion.data.Entry

@Composable
fun ShareScreen(
    review: ShareReview,
    entry: Entry?,
    select: (Set<String>) -> Unit,
    submit: () -> Unit,
    dismiss: () -> Unit
) {
    BackHandler { if (!review.saving) dismiss() }
    val many = review.links.size > 1
    val choosing = many && !review.submitted
    val selected = review.selected
    val links = if (review.submitted) review.links.filter { it in selected } else review.links
    Surface(color = MaterialTheme.colorScheme.background) {
        Box(Modifier.fillMaxSize().safeDrawingPadding(), contentAlignment = Alignment.Center) {
            Column(
                Modifier.widthIn(max = 520.dp).fillMaxWidth().padding(22.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                LazyColumn(
                    Modifier.weight(1f, fill = false),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    item {
                        Text(
                            when {
                                review.submitted -> "Import requests"
                                links.isEmpty() -> "No web link found"
                                many -> "Which links are recipes?"
                                else -> "Import this recipe?"
                            },
                            style = MaterialTheme.typography.headlineMedium,
                            fontFamily = FontFamily.Serif,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    if (links.isEmpty()) {
                        item { Text("Share text containing an HTTP or HTTPS link.") }
                        item { Text(review.text) }
                    }
                    if (choosing) {
                        item { Text("Each selected link will be sent to Norish separately.") }
                        item {
                            val all = selected.size == links.size
                            TextButton(onClick = {
                                select(if (all) emptySet() else links.toSet())
                            }) {
                                Text(if (all) "Clear selection" else "Select all")
                            }
                        }
                    }
                    items(links, key = { it }) { url ->
                        val checked = url in selected
                        val toggle = if (choosing) {
                            Modifier.toggleable(checked, role = Role.Checkbox) {
                                select(if (it) selected + url else selected - url)
                            }
                        } else {
                            Modifier
                        }
                        Surface(shape = RoundedCornerShape(18.dp)) {
                            Row(
                                Modifier.fillMaxWidth().then(toggle).padding(18.dp),
                                horizontalArrangement = Arrangement.spacedBy(14.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                if (choosing) Checkbox(checked, onCheckedChange = null)
                                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Text(url)
                                    if (review.submitted) {
                                        val result = entry?.attempts?.find { it.url == url }
                                        if (result ==
                                            null
                                        ) {
                                            Text("Pending")
                                        } else {
                                            AttemptStatus(result)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
                review.error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                if (review.saving) {
                    LinearProgressIndicator(Modifier.fillMaxWidth())
                } else if (review.submitted || links.isEmpty()) {
                    if (review.submitted) Text("Follow progress in Import history.")
                    Button(onClick = dismiss, modifier = Modifier.fillMaxWidth()) { Text("Done") }
                } else {
                    Text(
                        "The original shared text and links will be saved on this device.",
                        style = MaterialTheme.typography.bodySmall
                    )
                    Button(
                        onClick = submit,
                        enabled = selected.isNotEmpty(),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(if (many) "Import selected (${selected.size})" else "Import")
                    }
                    TextButton(onClick = dismiss, modifier = Modifier.fillMaxWidth()) {
                        Text("Cancel")
                    }
                }
            }
        }
    }
}
