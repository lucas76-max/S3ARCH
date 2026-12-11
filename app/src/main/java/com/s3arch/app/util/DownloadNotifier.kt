package com.s3arch.app.util

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.s3arch.app.MainActivity
import com.s3arch.app.R
import com.s3arch.app.torrent.PhoneDownload

/**
 * Notification « telechargement termine » avec un bouton « Lire ».
 *
 * Le bouton ouvre directement le fichier dans le lecteur de l'application : sans lui,
 * il fallait revenir dans la bibliotheque et retrouver le torrent a la main.
 */
object DownloadNotifier {

    /** Identifiant du telechargement a lire, transmis a `MainActivity`. */
    const val EXTRA_PLAY_PHONE = "com.s3arch.app.PLAY_PHONE"

    /** Onglet a ouvrir (0 recherche, 1 bibliotheque, 2 reglages). */
    const val EXTRA_TAB = "com.s3arch.app.OPEN_TAB"

    private const val CHANNEL_ID = "s3arch_download_done"

    fun notifyDone(context: Context, download: PhoneDownload) {
        val manager = NotificationManagerCompat.from(context)
        if (!manager.areNotificationsEnabled()) return
        createChannel(context)

        val play = PendingIntent.getActivity(
            context,
            download.id.hashCode(),
            Intent(context, MainActivity::class.java).apply {
                putExtra(EXTRA_PLAY_PHONE, download.id)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_download)
            .setContentTitle("Téléchargement terminé")
            .setContentText(download.name)
            .setStyle(NotificationCompat.BigTextStyle().bigText(download.name))
            .setAutoCancel(true)
            .setContentIntent(play)
            .addAction(R.drawable.ic_stat_download, "Lire", play)
            .build()

        runCatching { manager.notify(download.id.hashCode(), notification) }
    }

    private fun createChannel(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        if (manager.getNotificationChannel(CHANNEL_ID) != null) return
        manager.createNotificationChannel(
            NotificationChannel(
                CHANNEL_ID,
                "Téléchargements terminés",
                NotificationManager.IMPORTANCE_DEFAULT,
            ).apply { description = "Un torrent est prêt à être regardé" },
        )
    }
}
