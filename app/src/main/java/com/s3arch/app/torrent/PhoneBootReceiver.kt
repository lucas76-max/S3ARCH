package com.s3arch.app.torrent

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import com.s3arch.app.data.SettingsRepository
import com.s3arch.app.util.AppLog
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * Relance les telechargements du telephone apres un redemarrage.
 *
 * Sans ce reveil, Android ferme le service et rien ne repart tant que l'application
 * n'est pas rouverte. Le moteur relit les fichiers deja ecrits puis reprend le reste.
 * Sur un reseau facture, les transferts sont remis en place mais restent en pause.
 */
class PhoneBootReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_BOOT_COMPLETED) return
        val pending = goAsync()
        val app = context.applicationContext
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                val repo = SettingsRepository(app)
                val settings = repo.settings.first()
                if (!settings.hasPhoneTarget) return@launch
                val records = repo.phoneDownloads.first()
                if (records.none { it.isActive }) return@launch
                val engine = PhoneEngine.get(app)
                engine.updateStorage(settings.phoneTreeUri.takeIf { it.isNotBlank() })
                val metered = if (settings.wifiOnlyDownloads) isMetered(app) else false
                engine.restore(records = records, autoResume = !metered)
                AppLog.info(
                    "Téléphone",
                    if (metered) {
                        "Redémarrage : ${records.count { it.isActive }} téléchargement(s) en pause (Wi-Fi uniquement)"
                    } else {
                        "Redémarrage : reprise de ${records.count { it.isActive }} téléchargement(s)"
                    },
                )
                if (engine.downloads.value.any { it.isActive }) {
                    PhoneDownloadsService.start(app)
                }
            } catch (e: Exception) {
                AppLog.warn("Téléphone", "Reprise après redémarrage impossible : ${e.message}")
            } finally {
                pending.finish()
            }
        }
    }

    private fun isMetered(context: Context): Boolean {
        val manager = context.getSystemService(ConnectivityManager::class.java) ?: return false
        val caps = manager.getNetworkCapabilities(manager.activeNetwork) ?: return false
        return !caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED)
    }
}
