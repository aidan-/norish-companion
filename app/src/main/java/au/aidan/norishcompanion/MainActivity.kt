package au.aidan.norishcompanion

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import au.aidan.norishcompanion.ui.CompanionScreen
import au.aidan.norishcompanion.ui.ConnectionViewModel
import au.aidan.norishcompanion.ui.Screen
import au.aidan.norishcompanion.ui.ShareScreen
import au.aidan.norishcompanion.ui.theme.NorishTheme

class MainActivity : ComponentActivity() {
    private val model by viewModels<ConnectionViewModel>()

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        receive(intent)
    }

    private fun receive(source: Intent) {
        if (source.action != Intent.ACTION_SEND || source.type != "text/plain") return
        val clip = source.clipData
        val text = source.getCharSequenceExtra(Intent.EXTRA_TEXT)?.toString()
            ?.takeIf { it.isNotBlank() } ?: clip?.let {
            (0 until it.itemCount).mapNotNull { index -> it.getItemAt(index).text }
                .joinToString("\n")
        }.orEmpty()
        model.receive(text)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        val splash = installSplashScreen()
        super.onCreate(savedInstanceState)
        splash.setKeepOnScreenCondition { model.form.value.screen == Screen.Loading }
        splash.setOnExitAnimationListener { provider ->
            provider.view.animate().alpha(0f).setDuration(150L).withEndAction { provider.remove() }
                .start()
        }
        if (savedInstanceState == null) receive(intent)
        enableEdgeToEdge()
        setContent {
            val permission =
                rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
                    if (it) model.test() else model.denied()
                }
            NorishTheme {
                val form = model.form.collectAsStateWithLifecycle().value
                val share = model.share.collectAsStateWithLifecycle().value
                if (share != null && form.screen == Screen.History) {
                    val entries = model.history.collectAsStateWithLifecycle().value
                    val entry = entries.find { it.share.id == share.recordId }
                    ShareScreen(share, entry, model::select, model::submit) {
                        model.dismissShare()
                        if (model.share.value == null &&
                            intent.action == Intent.ACTION_SEND
                        ) {
                            finish()
                        }
                    }
                    return@NorishTheme
                }
                CompanionScreen(form, model) {
                    val host = form.server?.host.orEmpty()
                    val local =
                        !host.contains('.') ||
                            host.endsWith(".local") ||
                            host.endsWith(".lan") ||
                            host.endsWith(".home.arpa") ||
                            host.matches(
                                Regex("(10|192\\.168|169\\.254|172\\.(1[6-9]|2[0-9]|3[01]))\\..*")
                            )
                    if (Build.VERSION.SDK_INT >= 37 &&
                        local &&
                        checkSelfPermission(Manifest.permission.ACCESS_LOCAL_NETWORK) !=
                        PackageManager.PERMISSION_GRANTED
                    ) {
                        permission.launch(Manifest.permission.ACCESS_LOCAL_NETWORK)
                    } else {
                        model.test()
                    }
                }
            }
        }
    }
}
