package ovh.verbois.shokzfiller.queue

import android.util.Log
import ovh.verbois.shokzfiller.safeScope
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import ovh.verbois.shokzfiller.R
import ovh.verbois.shokzfiller.ShokzApp

/** Keeps the process alive while the queue works, with the screen off or the app hidden. */
class DownloadService : Service() {
    private val scope = safeScope { this }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        getSystemService(NotificationManager::class.java)
            .createNotificationChannel(
                NotificationChannel(CHANNEL, getString(R.string.notification_downloads), NotificationManager.IMPORTANCE_LOW))
        // Android refuses it to an application it considers hidden, or out of its daily allowance.
        runCatching {
            ServiceCompat.startForeground(this, 1, notification(), ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        }.onFailure {
            Log.w("DownloadService", "Not allowed in the foreground", it)
            stopSelf()
        }
        scope.launch {
            (application as ShokzApp).queue.items
                .map { list -> list.any { it.stage.active } }
                .collect { active ->
                    if (!active) {
                        ServiceCompat.stopForeground(this@DownloadService, ServiceCompat.STOP_FOREGROUND_REMOVE)
                        stopSelf()
                    }
                }
        }
    }

    private fun notification() =
        NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_download)
            .setContentTitle(getString(R.string.notification_filling_shokz))
            .setOngoing(true)
            .build()

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int) = START_NOT_STICKY

    override fun onTimeout(startId: Int, fgsType: Int) = stopSelf()

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    private companion object {
        const val CHANNEL = "downloads"
    }
}
