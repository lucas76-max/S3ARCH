package com.s3arch.app.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.s3arch.app.data.TorrentDetailsState
import com.s3arch.app.data.TorrentPeerInfo
import com.s3arch.app.data.TorrentTrackerInfo
import com.s3arch.app.data.countryFlag

/**
 * Panneau « Détails » d'un torrent : liste des pairs (IP, pays si connu) et liste
 * des trackers. Ouvert depuis la fiche d'un telechargement de la bibliotheque.
 *
 * Le pays vient de la Freebox pour un torrent de la box, et d'une geolocalisation IP
 * pour un torrent du telephone : quand il n'est pas disponible, la ligne indique
 * « Pays inconnu » sans masquer le pair.
 */
@Composable
fun TorrentDetailsDialog(
    details: TorrentDetailsState,
    onDismiss: () -> Unit,
) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(
            modifier = Modifier
                .fillMaxSize()
                .padding(12.dp),
            shape = RoundedCornerShape(30.dp),
            color = MaterialTheme.colorScheme.surfaceContainerLow,
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                LazyColumn(
                    modifier = Modifier.weight(1f),
                    contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 20.dp, bottom = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    item {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Icon(
                                Icons.Rounded.Public,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    "Détails du torrent",
                                    style = MaterialTheme.typography.titleLarge,
                                    fontWeight = FontWeight.Bold,
                                )
                                if (details.title.isNotBlank()) {
                                    Text(
                                        details.title,
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                        }
                    }

                    item {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            if (details.source.isNotBlank()) {
                                Pill(details.source, tint = MaterialTheme.colorScheme.secondary)
                            }
                            Pill(
                                peerCountLabel(details.peers.size),
                                tint = MaterialTheme.colorScheme.primary,
                            )
                            Pill(
                                trackerCountLabel(details.trackers.size),
                                tint = MaterialTheme.colorScheme.tertiary,
                            )
                        }
                    }

                    if (details.loading) {
                        item {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(18.dp),
                                    strokeWidth = 2.dp,
                                )
                                Text(
                                    "Lecture des pairs et des trackers…",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    } else {
                        details.note?.let { note ->
                            item {
                                Text(
                                    note,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }

                        item {
                            DetailsSectionTitle("Pairs", details.peers.size)
                        }
                        if (details.peers.isEmpty()) {
                            item { DetailsEmptyLine("Aucun pair à afficher.") }
                        } else {
                            items(details.peers, key = { "${it.host}:${it.port}:${it.origin.orEmpty()}" }) { peer ->
                                PeerRow(peer)
                            }
                        }

                        item {
                            Spacer(Modifier.height(4.dp))
                            DetailsSectionTitle("Trackers", details.trackers.size)
                        }
                        if (details.trackers.isEmpty()) {
                            item { DetailsEmptyLine("Aucun tracker à afficher.") }
                        } else {
                            items(details.trackers, key = { it.announce }) { tracker ->
                                TrackerRow(tracker)
                            }
                        }

                        countrySourceNote(details.source)?.let { note ->
                            item {
                                Spacer(Modifier.height(2.dp))
                                Text(
                                    note,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }

                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    shape = RoundedCornerShape(topStart = 26.dp, topEnd = 26.dp),
                ) {
                    TextButton(
                        onClick = onDismiss,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 20.dp, vertical = 8.dp),
                    ) {
                        Text("Fermer")
                    }
                }
            }
        }
    }
}

private fun peerCountLabel(count: Int): String = when (count) {
    0 -> "0 pair"
    1 -> "1 pair"
    else -> "$count pairs"
}

private fun trackerCountLabel(count: Int): String = when (count) {
    0 -> "0 tracker"
    1 -> "1 tracker"
    else -> "$count trackers"
}

private fun countrySourceNote(source: String): String? = when (source) {
    "Téléphone" ->
        "Le pays des pairs du téléphone est estimé par géolocalisation IP (api.country.is). " +
            "Il reste « Pays inconnu » pour une adresse privée ou si le service ne répond pas."
    "Freebox" -> "Pairs, pays et trackers sont fournis par la Freebox."
    else -> null
}

@Composable
private fun DetailsSectionTitle(title: String, count: Int) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            title,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.weight(1f),
        )
        Text(
            "$count",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.primary,
        )
    }
}

@Composable
private fun DetailsEmptyLine(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

@Composable
private fun PeerRow(peer: TorrentPeerInfo) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            val flag = countryFlag(peer.countryCode)
            Text(
                flag.ifEmpty { "🌐" },
                style = MaterialTheme.typography.titleMedium,
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    if (peer.port > 0) "${peer.host}:${peer.port}" else peer.host,
                    style = MaterialTheme.typography.bodyMedium.copy(fontFamily = FontFamily.Monospace),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    peerLine(peer),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            peer.progress?.takeIf { it in 1..100 }?.let { progress ->
                Text(
                    "$progress %",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
        }
    }
}

private fun peerLine(peer: TorrentPeerInfo): String = listOfNotNull(
    peer.country ?: "Pays inconnu",
    peer.client,
    peer.state?.let { peerStateLabel(it) },
    peer.origin?.let { originLabel(it) },
).joinToString(" · ")

private fun peerStateLabel(state: String): String = when (state.lowercase()) {
    "ready" -> "connecté"
    "connecting" -> "connexion"
    "handshaking" -> "échange"
    "disconnected" -> "déconnecté"
    else -> state
}

private fun originLabel(origin: String): String = when (origin.lowercase()) {
    "tracker" -> "via tracker"
    "dht" -> "via DHT"
    "pex" -> "via PEX"
    "incoming" -> "entrant"
    "user" -> "ajouté à la main"
    else -> origin
}

@Composable
private fun TrackerRow(tracker: TorrentTrackerInfo) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            Text(
                tracker.announce,
                style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
            )
            val parts = buildList {
                tracker.status?.let { add(trackerStatusLabel(it)) }
                tracker.seeders?.takeIf { it >= 0 }?.let { count ->
                    add(if (count > 1) "$count sources" else "$count source")
                }
                tracker.leechers?.takeIf { it >= 0 }?.let { count ->
                    add(if (count > 1) "$count téléchargeurs" else "$count téléchargeur")
                }
                if (tracker.backup) add("secours")
                if (!tracker.enabled) add("désactivé")
            }
            if (parts.isNotEmpty()) {
                Text(
                    parts.joinToString(" · "),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

private fun trackerStatusLabel(status: String): String = when (status.lowercase()) {
    "announced" -> "annoncé"
    "announcing" -> "annonce en cours"
    "announce_failed" -> "échec de l'annonce"
    "unannounced" -> "pas encore annoncé"
    else -> status
}
