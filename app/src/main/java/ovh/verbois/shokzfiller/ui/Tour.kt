package ovh.verbois.shokzfiller.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.unit.dp

/** Where the widgets the guided tour points at are on screen. */
class TourTargets {
    val bounds = mutableStateMapOf<String, Rect>()
}

val LocalTourTargets = compositionLocalOf { TourTargets() }

fun Modifier.tourTarget(key: String): Modifier =
    composed {
        val targets = LocalTourTargets.current
        onGloballyPositioned { targets.bounds[key] = it.boundsInRoot() }
    }

enum class Page { Music, Books, Headset, Transfers, Settings }

data class TourStep(val page: Page, val target: String, val title: String, val text: String)

val tourSteps =
    listOf(
        TourStep(Page.Music, "navigation", "Welcome to Shokz Filler",
            "Fill your Shokz headphones with music and audiobooks, straight from your phone. The navigation " +
                "bar leads to music, audiobooks, the headset's files and transfers."),
        TourStep(Page.Headset, "device", "Choose your Shokz",
            "Plug your headphones into your phone or tablet in USB mode, tap Choose headset and select its root in the " +
                "file picker. This page then shows the free space."),
        TourStep(Page.Settings, "accounts", "Connect your accounts",
            "Connect YouTube Music to access My playlists and pick the chart region. For Audiobookshelf, " +
                "enter your server address and credentials. Save keeps your changes, Discard undoes them."),
        TourStep(Page.Music, "search", "Find your music",
            "Swipe between the Top 100 of your country, the Top 100 of the world and My playlists. Tap the " +
                "magnifier to search songs or playlists; tap an artist's name to see more of their songs."),
        TourStep(Page.Music, "tabs", "Build your send list",
            "Tap the play icon to listen first. Tap + to add a song to your send list, then Send to " +
                "Shokz to review, reorder and choose a folder. Tap the current tab again to refresh it."),
        TourStep(Page.Books, "books", "Take audiobooks with you",
            "After connecting in Settings, choose a library and select books. Send exports one numbered MP3 " +
                "per chapter in playback order, after showing you the chapter announcements."),
        TourStep(Page.Headset, "device", "Manage files and import MP3s",
            "Browse the headset, listen to a file, or use Add MP3 to import audio from your phone, converted " +
                "when needed. Select files to rename, move or delete them; deletion asks for confirmation."),
        TourStep(Page.Transfers, "navigation", "Follow your transfers",
            "Watch downloads, conversions and copies here. Cancel, retry or clear them. The badge keeps you " +
                "informed on other pages. Existing files are preserved."),
        TourStep(Page.Music, "settings", "Ready when you are",
            "Open Settings, then Guided tour, whenever you need a reminder. You will return to the page you " +
                "were using when you close the tour."),
    )

@Composable
fun TourOverlay(index: Int, onIndex: (Int) -> Unit, onClose: () -> Unit) {
    val step = tourSteps[index]
    val targets = LocalTourTargets.current
    var origin by remember { mutableStateOf(Offset.Zero) }
    var height by remember { mutableStateOf(0f) }
    BackHandler { if (index == 0) onClose() else onIndex(index - 1) }
    val target = targets.bounds[step.target]?.translate(-origin)
    val accent = MaterialTheme.colorScheme.primary
    Box(
        Modifier.fillMaxSize()
            .onGloballyPositioned {
                origin = it.boundsInRoot().topLeft
                height = it.size.height.toFloat()
            }
            // Nothing under the tour can be tapped, so it can never start anything.
            .pointerInput(Unit) { detectTapGestures {} }
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val hole = Path()
            target?.let { hole.addRoundRect(RoundRect(it, CornerRadius(16.dp.toPx()))) }
            clipPath(hole, ClipOp.Difference) { drawRect(Color.Black.copy(alpha = 0.72f)) }
            target?.let {
                drawRoundRect(accent, it.topLeft, Size(it.width, it.height), CornerRadius(16.dp.toPx()),
                    style = Stroke(2.dp.toPx()))
            }
        }
        val below = target == null || target.center.y < height / 2
        Card(
            Modifier.align(if (below) Alignment.BottomCenter else Alignment.TopCenter)
                .safeDrawingPadding()
                .padding(16.dp)
                .padding(bottom = if (below) 80.dp else 0.dp)
                .widthIn(max = 560.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHighest),
        ) {
            Column(Modifier.padding(16.dp)) {
                Text("QUICK START  ·  ${index + 1} / ${tourSteps.size}", color = accent,
                    style = MaterialTheme.typography.labelSmall)
                Text(step.title, style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(vertical = 4.dp))
                Text(step.text, style = MaterialTheme.typography.bodyMedium)
                Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    TextButton(onClose) { Text("Skip") }
                    Box(Modifier.weight(1f))
                    TextButton({ onIndex(index - 1) }, enabled = index > 0) { Text("Back") }
                    Button({ if (index == tourSteps.lastIndex) onClose() else onIndex(index + 1) }) {
                        Text(if (index == tourSteps.lastIndex) "Done" else "Next")
                    }
                }
            }
        }
    }
}
