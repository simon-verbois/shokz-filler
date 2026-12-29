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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import ovh.verbois.shokzfiller.R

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

data class TourStep(val page: Page, val target: String, val title: Int, val text: Int)

val tourSteps =
    listOf(
        TourStep(Page.Music, "navigation", R.string.welcome_to_shokz_filler,
            R.string.fill_your_shokz_headphones_with_music_and),
        TourStep(Page.Headset, "device", R.string.choose_your_shokz,
            R.string.plug_your_headphones_into_your_phone_or),
        TourStep(Page.Settings, "accounts", R.string.connect_your_accounts,
            R.string.connect_youtube_music_to_access_my_playlists),
        TourStep(Page.Music, "search", R.string.find_your_music,
            R.string.swipe_between_the_top_100_of_your),
        TourStep(Page.Music, "tabs", R.string.build_your_send_list,
            R.string.tap_the_play_icon_to_listen_first),
        TourStep(Page.Books, "books", R.string.take_audiobooks_with_you,
            R.string.after_connecting_in_settings_choose_a_library),
        TourStep(Page.Headset, "device", R.string.manage_files_and_import_mp3s,
            R.string.browse_the_headset_listen_to_a_file),
        TourStep(Page.Transfers, "navigation", R.string.follow_your_transfers,
            R.string.watch_downloads_conversions_and_copies_here_the),
        TourStep(Page.Music, "settings", R.string.ready_when_you_are,
            R.string.open_settings_then_guided_tour_whenever_you),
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
                Text(stringResource(R.string.quick_start, index + 1, tourSteps.size), color = accent,
                    style = MaterialTheme.typography.labelSmall)
                Text(stringResource(step.title), style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(vertical = 4.dp))
                Text(stringResource(step.text), style = MaterialTheme.typography.bodyMedium)
                Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    TextButton(onClose) { Text(stringResource(R.string.skip)) }
                    Box(Modifier.weight(1f))
                    TextButton({ onIndex(index - 1) }, enabled = index > 0) { Text(stringResource(R.string.back)) }
                    Button({ if (index == tourSteps.lastIndex) onClose() else onIndex(index + 1) }) {
                        Text(if (index == tourSteps.lastIndex) stringResource(R.string.done) else stringResource(R.string.next))
                    }
                }
            }
        }
    }
}
