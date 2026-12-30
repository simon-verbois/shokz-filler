package ovh.verbois.shokzfiller.player

import android.content.Context
import android.content.BroadcastReceiver
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.PowerManager
import androidx.core.content.ContextCompat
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
    val artist: String = "",
    /** Whether Android shows it among its media controls; not worth it for a few spoken words. */
    val inSystem: Boolean = true,
    val source: suspend (progress: (Float) -> Unit) -> Source,
)

sealed interface Source {
    data class Local(val file: File) : Source

    data class Content(val uri: Uri, val headers: Map<String, String> = emptyMap()) : Source
}

data class PlayerState(
    val id: String? = null,
    val title: String = "",
    val artist: String = "",
    val inSystem: Boolean = false,
    /** 0..1 while the audio is being fetched, null once it can play. */
    val loading: Float? = null,
    val playing: Boolean = false,
    val position: Int = 0,
    val duration: Int = 0,
    val error: String = "",
)

data class RowPlayback(val id: String, val loading: Float?, val playing: Boolean)

/**
 * One track at a time, so that the user can listen before sending or keeping it. [showInSystem] is
 * called when one starts that belongs in Android's media controls.
 */
class Player(private val context: Context, private val scope: CoroutineScope, private val showInSystem: () -> Unit) {
    private val mutable = MutableStateFlow(PlayerState())
    val state = mutable.asStateFlow()
    // Rows only need changes to the active button, never the player's elapsed time.
    val rowPlayback = state.map { current ->
        current.id?.takeIf { current.error.isEmpty() }?.let { RowPlayback(it, current.loading, current.playing) }
    }.stateIn(scope, SharingStarted.WhileSubscribed(5_000), null)
    private var media: MediaPlayer? = null
    private var job: Job? = null
    private val audio = context.getSystemService(AudioManager::class.java)
    private val attributes =
        AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA)
            .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build()
    // Paused by a call or another application, which gives the sound back afterwards.
    private var interrupted = false
    private val focus =
        AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
            .setAudioAttributes(attributes)
            .setOnAudioFocusChangeListener { change ->
                when (change) {
                    AudioManager.AUDIOFOCUS_LOSS -> pause()
                    AudioManager.AUDIOFOCUS_LOSS_TRANSIENT ->
                        if (mutable.value.playing) {
                            pause()
                            interrupted = true
                        }
                    AudioManager.AUDIOFOCUS_GAIN -> if (interrupted) resume()
                }
            }
            .build()
    // Headphones unplugged: the music must not carry on aloud.
    private val unplugged =
        object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) = pause()
        }
    private var listening = false

    /** Play [item], or pause and resume it when it is the current one. */
    fun toggle(item: Playable) {
        val current = mutable.value
        if (current.id == item.id && current.error.isEmpty()) {
            pauseOrResume()
            return
        }
        stop()
        mutable.value = PlayerState(item.id, item.title, item.artist, item.inSystem, loading = 0f)
        if (item.inSystem) showInSystem()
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
        player.setAudioAttributes(attributes)
        player.setWakeMode(context, PowerManager.PARTIAL_WAKE_LOCK)
        when (source) {
            is Source.Local -> player.setDataSource(source.file.path)
            is Source.Content -> player.setDataSource(context, source.uri, source.headers)
        }
        player.setOnPreparedListener {
            mutable.update { s -> s.copy(loading = null, duration = it.duration.coerceAtLeast(0)) }
            resume()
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

    fun pauseOrResume() = if (mutable.value.playing) pause() else resume()

    fun pause() {
        interrupted = false
        if (!mutable.value.playing) return
        media?.pause()
        mutable.update { it.copy(playing = false) }
    }

    fun resume() {
        interrupted = false
        val player = media ?: return
        if (mutable.value.loading != null || mutable.value.playing) return
        // A call in progress keeps the sound.
        if (audio.requestAudioFocus(focus) != AudioManager.AUDIOFOCUS_REQUEST_GRANTED) return
        if (!listening) {
            ContextCompat.registerReceiver(
                context, unplugged, IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY), ContextCompat.RECEIVER_NOT_EXPORTED)
            listening = true
        }
        player.start()
        mutable.update { it.copy(playing = true) }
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
        interrupted = false
        audio.abandonAudioFocusRequest(focus)
        if (listening) context.unregisterReceiver(unplugged)
        listening = false
    }
}
