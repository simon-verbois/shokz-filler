package ovh.verbois.shokzfiller.ui

import android.widget.Toast
import ovh.verbois.shokzfiller.R
import android.Manifest
import android.content.Intent
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import ovh.verbois.shokzfiller.ShokzApp
import ovh.verbois.shokzfiller.queue.DownloadService

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(SystemBarStyle.dark(0), SystemBarStyle.dark(0))
        val app = application as ShokzApp
        if (savedInstanceState == null) {
            app.refreshEngine()
            if (app.settings.config.value.checkUpdates) app.updates.check(quiet = true)
        }
        setContent {
            var destination by rememberSaveable { mutableStateOf<String?>(null) }
            val folderPicker =
                rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) {
                    if (it != null) app.chooseFolder(it)
                }
            val notifications = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}
            val filePicker =
                rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
                    if (uris.isNotEmpty()) app.import(uris, destination)
                }
            fun askNotifications() {
                if (Build.VERSION.SDK_INT >= 33) notifications.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
            // Keeps the process alive while the queue works, whoever filled it.
            LaunchedEffect(Unit) {
                app.queue.items.map { list -> list.any { it.stage.active } }.distinctUntilChanged().collect { active ->
                    if (active) {
                        askNotifications()
                        runCatching { startForegroundService(Intent(this@MainActivity, DownloadService::class.java)) }
                    }
                }
            }
            MainScreen(app) { settings, tour, sent ->
                Actions(
                    chooseFolder = { open { folderPicker.launch(app.folderUri.value) } },
                    importFiles = {
                        destination = it
                        open { filePicker.launch(arrayOf("audio/*")) }
                    },
                    signIn = { open { startActivity(Intent(this, SignInActivity::class.java)) } },
                    settings = settings,
                    tour = tour,
                    sent = sent,
                    install = {
                        // So that "tap to reopen" can be shown once Android has replaced the application.
                        askNotifications()
                        app.updates.install()
                    },
                )
            }
        }
    }

    /** Some devices lack a file picker, or have it disabled. */
    private fun open(screen: () -> Unit) {
        runCatching(screen).onFailure { Toast.makeText(this, R.string.the_operation_failed, Toast.LENGTH_LONG).show() }
    }
}
