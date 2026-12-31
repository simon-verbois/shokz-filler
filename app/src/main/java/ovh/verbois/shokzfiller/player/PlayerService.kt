package ovh.verbois.shokzfiller.player

import ovh.verbois.shokzfiller.safeScope
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Bitmap
import android.graphics.drawable.Icon
import android.media.MediaMetadata
import android.media.session.MediaSession
import android.media.session.PlaybackState
import android.os.Bundle
import android.os.IBinder
import android.os.SystemClock
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import kotlin.math.abs
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import ovh.verbois.shokzfiller.R
import ovh.verbois.shokzfiller.ShokzApp
import ovh.verbois.shokzfiller.ui.MainActivity
import ovh.verbois.shokzfiller.ui.largeCover
import ovh.verbois.shokzfiller.ui.loadArtwork
import ovh.verbois.shokzfiller.ui.playerCover

/**
 * Shows what is playing in Android's media controls (notification, lock screen, headphone buttons)
 * and keeps the process alive meanwhile. The [Player] stays the only place that knows the state.
 */
class PlayerService : Service() {
    private val scope = safeScope { this }
    private val app get() = application as ShokzApp
    private val notifications by lazy { getSystemService(NotificationManager::class.java) }
    private lateinit var session: MediaSession
    private var shown = PlayerState()
    private var shownAt = 0L
    private var lastStart = 0
    private var art: Bitmap? = null
    private var artJob: Job? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        notifications.createNotificationChannel(
            NotificationChannel(CHANNEL, getString(R.string.notification_playback), NotificationManager.IMPORTANCE_LOW))
        session = MediaSession(this, "player")
        session.setSessionActivity(open())
        session.setCallback(
            object : MediaSession.Callback() {
                override fun onPlay() = app.player.resume()

                override fun onPause() = app.player.pause()

                override fun onStop() = app.player.stop()

                override fun onSeekTo(position: Long) = app.player.seek(position.toInt())

                override fun onCustomAction(action: String, extras: Bundle?) {
                    if (action == STOP) app.player.stop()
                }
            })
        // Without a previous track, Android would put Stop in its place, before Pause: the app shows it after.
        session.setExtras(Bundle().apply { putBoolean("android.media.playback.ALWAYS_RESERVE_SPACE_FOR.ACTION_SKIP_TO_PREVIOUS", true) })
        session.isActive = true
        scope.launch { app.player.state.collect(::update) }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        lastStart = startId
        when (intent?.action) {
            PLAY -> app.player.resume()
            PAUSE -> app.player.pause()
            STOP -> app.player.stop()
            // Android expects it after every start, even when the service was already running.
            else -> foreground()
        }
        if (!app.player.state.value.shownInSystem) close()
        return START_NOT_STICKY
    }

    private fun update(state: PlayerState) {
        when {
            !state.shownInSystem -> if (lastStart > 0) close()
            needsUpdate(shown, state, SystemClock.elapsedRealtime() - shownAt) -> show(state)
        }
    }

    private fun close() {
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        notifications.cancel(ID)
        // Another track may have asked for the service in the meantime: it then stays.
        stopSelf(lastStart)
    }

    private fun show(state: PlayerState) {
        val changed = state.id != shown.id
        val before = shown
        shown = state
        shownAt = SystemClock.elapsedRealtime()
        if (changed) loadArt(state.id)
        if (changed || state.duration != before.duration) describe()
        session.setPlaybackState(
            PlaybackState.Builder()
                .setActions(
                    PlaybackState.ACTION_PLAY or PlaybackState.ACTION_PAUSE or PlaybackState.ACTION_PLAY_PAUSE or
                        PlaybackState.ACTION_STOP or PlaybackState.ACTION_SEEK_TO)
                .addCustomAction(STOP, getString(R.string.stop), R.drawable.ic_stop)
                .setState(
                    when {
                        state.loading != null -> PlaybackState.STATE_BUFFERING
                        state.playing -> PlaybackState.STATE_PLAYING
                        else -> PlaybackState.STATE_PAUSED
                    },
                    state.position.toLong(),
                    if (state.playing) 1f else 0f,
                )
                .build())
        if (state.playing || state.loading != null) {
            foreground()
        } else {
            // Paused, the notification can be swiped away.
            notifications.notify(ID, notification())
            ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_DETACH)
        }
    }

    private fun describe() =
        session.setMetadata(
            MediaMetadata.Builder()
                .putString(MediaMetadata.METADATA_KEY_TITLE, shown.title)
                .putString(MediaMetadata.METADATA_KEY_ARTIST, shown.artist)
                .putLong(MediaMetadata.METADATA_KEY_DURATION, if (shown.duration > 0) shown.duration.toLong() else -1)
                .apply { art?.let { putBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART, it) } }
                .build())

    private fun loadArt(id: String?) {
        artJob?.cancel()
        art = null
        val covers = id?.let { listOfNotNull(largeCover(it), playerCover(app, it)) }.orEmpty()
        artJob =
            scope.launch {
                art = loadArtwork(app, covers, ART_PIXELS) ?: return@launch
                describe()
                notifications.notify(ID, notification())
            }
    }

    /** Refused when Android considers the application hidden: the sound goes on without it. */
    private fun foreground() {
        runCatching {
            ServiceCompat.startForeground(this, ID, notification(), ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK)
        }
    }

    private fun notification(): Notification {
        val toggle =
            if (shown.playing) action(R.drawable.ic_pause, R.string.pause, PAUSE) else action(R.drawable.ic_play, R.string.play, PLAY)
        return Notification.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_music)
            .setContentTitle(shown.title)
            .setContentText(shown.artist)
            .setLargeIcon(art)
            .setContentIntent(open())
            .setDeleteIntent(command(STOP))
            .setVisibility(Notification.VISIBILITY_PUBLIC)
            .setShowWhen(false)
            .setOngoing(shown.playing)
            .addAction(toggle)
            .addAction(action(R.drawable.ic_stop, R.string.stop, STOP))
            .setStyle(Notification.MediaStyle().setMediaSession(session.sessionToken).setShowActionsInCompactView(0, 1))
            .build()
    }

    private fun action(icon: Int, label: Int, command: String) =
        Notification.Action.Builder(Icon.createWithResource(this, icon), getString(label), command(command)).build()

    private fun command(action: String): PendingIntent =
        PendingIntent.getService(
            this, 0, Intent(this, PlayerService::class.java).setAction(action), PendingIntent.FLAG_IMMUTABLE)

    private fun open(): PendingIntent =
        PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP), PendingIntent.FLAG_IMMUTABLE)

    /** Swiped out of the recent applications: what plays goes on, a paused track goes away. */
    override fun onTaskRemoved(rootIntent: Intent?) {
        if (!app.player.state.value.playing) app.player.stop()
    }

    override fun onDestroy() {
        scope.cancel()
        session.release()
        super.onDestroy()
    }

    companion object {
        private const val CHANNEL = "player"
        private const val ID = 2
        private const val ART_PIXELS = 512
        private const val PLAY = "play"
        private const val PAUSE = "pause"
        private const val STOP = "stop"

        fun start(context: Context) {
            runCatching { ContextCompat.startForegroundService(context, Intent(context, PlayerService::class.java)) }
        }
    }
}

private val PlayerState.shownInSystem get() = id != null && inSystem && error.isEmpty()

/**
 * Android moves the elapsed time forward on its own: tell it only about real changes, and about
 * jumps, [elapsed] milliseconds after [shown] was given to it.
 */
internal fun needsUpdate(shown: PlayerState, state: PlayerState, elapsed: Long): Boolean {
    val expected = shown.position + if (shown.playing) elapsed else 0
    return shown.id != state.id || shown.playing != state.playing || shown.duration != state.duration ||
        (shown.loading == null) != (state.loading == null) || abs(state.position - expected) > 1500
}
