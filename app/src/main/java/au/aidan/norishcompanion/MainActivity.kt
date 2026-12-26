package au.aidan.norishcompanion

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import au.aidan.norishcompanion.ui.CompanionScreen
import au.aidan.norishcompanion.ui.ConnectionViewModel
import au.aidan.norishcompanion.ui.theme.NorishTheme

class MainActivity : ComponentActivity() {
    private val model by viewModels<ConnectionViewModel>()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val permission =
                rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
                    if (it) model.test() else model.denied()
                }
            NorishTheme {
                val form = model.form.collectAsStateWithLifecycle().value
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
