package ovh.verbois.shokzfiller.player

import android.content.Context
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.net.Uri
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import ovh.verbois.shokzfiller.R
import ovh.verbois.shokzfiller.data.displayMessage

/** What to listen to: fetched first when it has to be downloaded. */
class Playable(
    /** Identity of the row showing the play icon. */
    val id: String,
    val title: String,
    val source: suspend (progress: (Float) -> Unit) -> Source,
)

sealed interface Source {
    data class Local(val file: File) : Source

    data class Content(val uri: Uri, val headers: Map<String, String> = emptyMap()) : Source
}

data class PlayerState(
    val id: String? = null,
    val title: String = "",
    /** 0..1 while the audio is being fetched, null once it can play. */
    val loading: Float? = null,
    val playing: Boolean = false,
    val position: Int = 0,
    val duration: Int = 0,
    val error: String = "",
)

data class RowPlayback(val id: String, val loading: Float?, val playing: Boolean)

/** One track at a time, so that the user can listen before sending or keeping it. */
class Player(private val context: Context, private val scope: CoroutineScope) {
    private val mutable = MutableStateFlow(PlayerState())
    val state = mutable.asStateFlow()
    // Rows only need changes to the active button, never the player's elapsed time.
    val rowPlayback = state.map { current ->
        current.id?.takeIf { current.error.isEmpty() }?.let { RowPlayback(it, current.loading, current.playing) }
    }.stateIn(scope, SharingStarted.WhileSubscribed(5_000), null)
    private var media: MediaPlayer? = null
    private var job: Job? = null

    /** Play [item], or pause and resume it when it is the current one. */
    fun toggle(item: Playable) {
        val current = mutable.value
        if (current.id == item.id && current.error.isEmpty()) {
            pauseOrResume()
            return
        }
        stop()
        mutable.value = PlayerState(item.id, item.title, loading = 0f)
        job =
            scope.launch {
                try {
                    val source = item.source { p -> mutable.update { it.copy(loading = p) } }
                    start(source)
                    while (true) {
                        media?.let { m ->
                            if (mutable.value.loading == null) mutable.update { it.copy(position = m.currentPosition) }
                        }
                        delay(300)
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    fail(e.displayMessage(context) ?: context.getString(R.string.could_not_play_this_audio))
                }
            }
    }

    private fun start(source: Source) {
        val player = MediaPlayer()
        media = player
        player.setAudioAttributes(
            AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA)
                .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build())
        when (source) {
            is Source.Local -> player.setDataSource(source.file.path)
            is Source.Content -> player.setDataSource(context, source.uri, source.headers)
        }
        player.setOnPreparedListener {
            it.start()
            mutable.update { s -> s.copy(loading = null, playing = true, duration = it.duration.coerceAtLeast(0)) }
        }
        player.setOnCompletionListener { mutable.update { s -> s.copy(playing = false, position = s.duration) } }
        player.setOnErrorListener { _, _, _ ->
            fail(context.getString(R.string.could_not_play_this_audio))
            true
        }
        player.prepareAsync()
    }

    private fun fail(message: String) {
        job?.cancel()
        release()
        mutable.update { it.copy(loading = null, playing = false, error = message) }
    }

    fun pauseOrResume() {
        val player = media ?: return
        if (mutable.value.loading != null) return
        if (mutable.value.playing) player.pause() else player.start()
        mutable.update { it.copy(playing = !it.playing) }
    }

    fun seek(position: Int) {
        media?.takeIf { mutable.value.loading == null }?.seekTo(position)
        mutable.update { it.copy(position = position) }
    }

    fun stop() {
        job?.cancel()
        release()
        mutable.value = PlayerState()
    }

    private fun release() {
        media?.release()
        media = null
    }
}
