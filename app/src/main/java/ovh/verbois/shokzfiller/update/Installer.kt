package ovh.verbois.shokzfiller.update

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import androidx.core.app.NotificationCompat
import androidx.core.net.toUri
import java.io.File
import java.io.IOException
import ovh.verbois.shokzfiller.R
import ovh.verbois.shokzfiller.ShokzApp
import ovh.verbois.shokzfiller.ui.MainActivity

/**
 * Hands a downloaded and verified APK to the system package installer. From Android 12, once the
 * application has installed one of its own updates, the next ones need no system confirmation.
 */
object Installer {
    fun install(context: Context, apk: File) {
        @Suppress("DEPRECATION")
        val archive = context.packageManager.getPackageArchiveInfo(apk.path, 0)
        if (archive?.packageName != context.packageName) throw IOException(context.getString(R.string.the_update_is_not_a_shokz_filler))
        if (!context.packageManager.canRequestPackageInstalls()) {
            // Android asks the user once; the download is kept for the next try.
            context.startActivity(
                Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, "package:${context.packageName}".toUri())
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            throw IOException(context.getString(R.string.allow_shokz_filler_to_install_updates_then))
        }
        val installer = context.packageManager.packageInstaller
        val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL)
        params.setAppPackageName(context.packageName)
        if (Build.VERSION.SDK_INT >= 31) {
            params.setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED)
        }
        val id = installer.createSession(params)
        try {
            installer.openSession(id).use { session ->
                session.openWrite("update.apk", 0, apk.length()).use { output ->
                    apk.inputStream().use { it.copyTo(output) }
                    session.fsync(output)
                }
                val intent = Intent(context, InstallReceiver::class.java)
                val flags =
                    PendingIntent.FLAG_UPDATE_CURRENT or
                        (if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0)
                session.commit(PendingIntent.getBroadcast(context, id, intent, flags).intentSender)
            }
        } catch (e: Exception) {
            runCatching { installer.abandonSession(id) }
            throw e
        }
    }
}

/** Receives the installer's answer. */
class InstallReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val updates = (context.applicationContext as ShokzApp).updates
        when (val status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, -999)) {
            PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                @Suppress("DEPRECATION")
                val confirm = intent.getParcelableExtra<Intent>(Intent.EXTRA_INTENT) ?: return
                context.startActivity(confirm.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                // Dismissing the system dialog sends nothing: offer the button again.
                updates.installCancelled()
            }
            PackageInstaller.STATUS_SUCCESS -> Unit
            PackageInstaller.STATUS_FAILURE_ABORTED -> updates.installCancelled()
            else ->
                updates.installFailed(
                    intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE) ?: context.getString(R.string.installation_failed, status))
        }
    }
}

/** Android closes the application to replace it: say it is done, and reopen on a tap. */
class UpdatedReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_MY_PACKAGE_REPLACED) return
        File(context.cacheDir, "updates").deleteRecursively()
        val manager = context.getSystemService(NotificationManager::class.java)
        if (context.checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED &&
            Build.VERSION.SDK_INT >= 33) {
            return
        }
        manager.createNotificationChannel(
            NotificationChannel("updates", context.getString(R.string.updates), NotificationManager.IMPORTANCE_DEFAULT))
        val version = context.packageManager.getPackageInfo(context.packageName, 0).versionName
        val open =
            PendingIntent.getActivity(context, 0, Intent(context, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        manager.notify(
            2,
            NotificationCompat.Builder(context, "updates")
                .setSmallIcon(R.drawable.ic_download)
                .setContentTitle(context.getString(R.string.shokz_filler_updated_to, version))
                .setContentText(context.getString(R.string.tap_to_reopen))
                .setContentIntent(open)
                .setAutoCancel(true)
                .build())
    }
}
