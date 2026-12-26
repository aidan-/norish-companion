package au.aidan.norishcompanion

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.tooling.preview.PreviewLightDark
import au.aidan.norishcompanion.data.Attempt
import au.aidan.norishcompanion.data.Entry
import au.aidan.norishcompanion.data.ShareRecord
import au.aidan.norishcompanion.data.Stage
import au.aidan.norishcompanion.ui.ConnectionActions
import au.aidan.norishcompanion.ui.ConnectionScreen
import au.aidan.norishcompanion.ui.Form
import au.aidan.norishcompanion.ui.HistoryActions
import au.aidan.norishcompanion.ui.HistoryScreen
import au.aidan.norishcompanion.ui.Screen
import au.aidan.norishcompanion.ui.ScreenFrame
import au.aidan.norishcompanion.ui.ShareReview
import au.aidan.norishcompanion.ui.ShareScreen
import au.aidan.norishcompanion.ui.theme.NorishTheme

private val soup = "https://kitchen.example/roasted-tomato-soup"
private val bread = "https://bakery.example/recipes/overnight-focaccia?servings=6"
private val text = "Dinner this weekend? $soup and $bread"
private val date = 1798286400000L
private val dinner = Entry(
    ShareRecord("demo", text, "$soup\n$bread", "dinner", date),
    listOf(
        Attempt("dinner", soup, "a", date, Stage.Imported, name = "Roasted tomato soup"),
        Attempt(
            "dinner",
            bread,
            "b",
            date + 1,
            Stage.Failed,
            note = "Norish could not import this recipe."
        )
    )
)
private val oats = "https://breakfast.example/overnight-oats"
private val breakfast = Entry(
    ShareRecord("demo", oats, oats, "breakfast", date - 86400000),
    listOf(Attempt("breakfast", oats, "c", date - 86400000, Stage.Queued))
)

class UiPreviewActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            when (intent.getStringExtra("screen")) {
                "details" -> DetailsPreview()
                "empty" -> EmptyPreview()
                "connect" -> ConnectPreview()
                "settings" -> SettingsPreview()
                "single" -> SinglePreview()
                "multiple" -> MultiplePreview()
                "results" -> ResultsPreview()
                "invalid" -> InvalidPreview()
                else -> HistoryPreview()
            }
        }
    }
}

@Composable
private fun HistorySample(empty: Boolean = false, details: Boolean = false) {
    var entries by remember {
        val sample = if (details) {
            dinner.copy(
                share = dinner.share.copy(
                    text = "$text or $oats",
                    detected = "$soup\n$bread\n$oats"
                )
            )
        } else {
            dinner
        }
        mutableStateOf(if (empty) emptyList() else listOf(sample, breakfast))
    }
    NorishTheme {
        ScreenFrame {
            HistoryScreen(
                entries,
                "demo",
                HistoryActions({}, { id ->
                    entries =
                        entries.filter { id != null && it.share.id != id }
                }, {}, {}, { id, url ->
                    entries = entries.map { entry ->
                        if (entry.share.id == id) {
                            entry.copy(
                                attempts =
                                entry.attempts + Attempt(id, url, stage = Stage.Queued)
                            )
                        } else {
                            entry
                        }
                    }
                }),
                initialSelection = if (details) dinner.share.id else null
            )
        }
    }
}

@Composable
private fun ShareSample(message: String, submitted: Boolean = false) {
    var review by remember {
        val draft = ShareReview(message)
        mutableStateOf(
            if (submitted) {
                draft.copy(
                    selected = draft.links.toSet(),
                    recordId = "dinner"
                )
            } else {
                draft
            }
        )
    }
    NorishTheme {
        ShareScreen(
            review,
            dinner,
            select = { review = review.copy(selected = it) },
            submit = { review = review.copy(recordId = "dinner") },
            dismiss = { review = ShareReview(message) }
        )
    }
}

@Composable
private fun FormSample(initial: Form) {
    var form by remember { mutableStateOf(initial) }
    NorishTheme {
        ConnectionScreen(form, ConnectionActions({ form = it }, {}, {})) {
            form = form.copy(error = "Invalid API key. Check the key and try again.")
        }
    }
}

@PreviewLightDark
@Composable
fun HistoryPreview() = HistorySample()

@PreviewLightDark
@Composable
fun DetailsPreview() = HistorySample(details = true)

@PreviewLightDark
@Composable
fun EmptyPreview() = HistorySample(empty = true)

@PreviewLightDark
@Composable
fun ConnectPreview() = FormSample(Form())

@PreviewLightDark
@Composable
fun SettingsPreview() = FormSample(Form(Screen.Settings, "https://norish.example", "sample-key"))

@PreviewLightDark
@Composable
fun SinglePreview() = ShareSample(soup)

@PreviewLightDark
@Composable
fun MultiplePreview() = ShareSample(text)

@PreviewLightDark
@Composable
fun ResultsPreview() = ShareSample(text, submitted = true)

@PreviewLightDark
@Composable
fun InvalidPreview() = ShareSample("Any ideas for dinner?")
