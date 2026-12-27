package com.s3arch.app.data

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonPrimitive
import java.util.Locale

/**
 * Un pair d'un torrent, tel que le voit le moteur du telephone ou la Freebox.
 *
 * Le pays n'est pas une donnee du protocole BitTorrent : il vient de la Freebox
 * (`country_code`) ou, pour le telephone, d'une geolocalisation IP ([GeoIp]).
 * Quand il n'est pas connu, [countryCode] reste null et l'interface affiche
 * « Pays inconnu ».
 */
data class TorrentPeerInfo(
    val host: String,
    val port: Int,
    val countryCode: String? = null,
    val client: String? = null,
    val state: String? = null,
    val origin: String? = null,
    val progress: Int? = null,
) {
    /** Nom lisible du pays, ou null s'il n'est pas connu. */
    val country: String? get() = countryName(countryCode)
}

/** Un tracker du torrent. L'adresse affichee ne contient jamais la cle (passkey). */
data class TorrentTrackerInfo(
    val announce: String,
    val status: String? = null,
    val seeders: Int? = null,
    val leechers: Int? = null,
    val backup: Boolean = false,
    val enabled: Boolean = true,
)

/** Contenu du panneau « Pairs et trackers » d'un torrent. */
data class TorrentDetailsState(
    val title: String = "",
    /** Destination du transfert : « Téléphone » ou « Freebox ». */
    val source: String = "",
    val loading: Boolean = true,
    val peers: List<TorrentPeerInfo> = emptyList(),
    val trackers: List<TorrentTrackerInfo> = emptyList(),
    /** Explication affichee a la place des listes quand il n'y a rien a montrer. */
    val note: String? = null,
)

/** Nom lisible d'un pays a partir de son code ISO 3166 (`"BR"` → « Brésil »). */
fun countryName(code: String?): String? {
    val value = code?.trim()?.uppercase(Locale.ROOT) ?: return null
    if (value.length != 2 || value.any { it !in 'A'..'Z' }) return null
    return runCatching {
        Locale.Builder().setRegion(value).build().getDisplayCountry(Locale.getDefault())
    }.getOrNull()?.takeIf { it.isNotBlank() && !it.equals(value, ignoreCase = true) }
}

/** Drapeau emoji d'un code pays (`"BR"` → 🇧🇷), ou chaine vide si le code est inconnu. */
fun countryFlag(code: String?): String {
    val value = code?.trim()?.uppercase(Locale.ROOT) ?: return ""
    if (value.length != 2 || value.any { it !in 'A'..'Z' }) return ""
    return buildString {
        value.forEach { letter -> appendCodePoint(0x1F1E6 + (letter - 'A')) }
    }
}

/**
 * Retire la cle d'un lien d'annonce avant affichage.
 *
 * Les trackers prives placent la passkey dans la requete (`?passkey=…`) ou dans un
 * parametre libre : tout ce qui suit le `?` est masque, le debut de l'adresse suffit
 * a reconnaitre le tracker.
 */
fun redactTrackerUrl(url: String): String {
    val clean = url.trim()
    if (clean.isEmpty()) return clean
    val base = clean.substringBefore('?')
    return if (clean.contains('?')) "$base?…" else base
}

/** Pairs renvoyes par la Freebox (`GET /downloads/{id}/peers`). */
fun parseFreeboxPeers(element: JsonElement?): List<TorrentPeerInfo> {
    val array = element as? JsonArray ?: return emptyList()
    return array.mapNotNull { entry ->
        val obj = entry as? JsonObject ?: return@mapNotNull null
        val host = obj.text("host") ?: return@mapNotNull null
        TorrentPeerInfo(
            host = host,
            port = obj["port"]?.primitive()?.intOrNull ?: 0,
            countryCode = obj.text("country_code")?.takeIf { it != "??" },
            client = obj.text("client"),
            state = obj.text("state"),
            origin = obj.text("origin"),
            progress = obj["progress"]?.primitive()?.intOrNull,
        )
    }
}

/** Trackers renvoyes par la Freebox (`GET /downloads/{id}/trackers`). */
fun parseFreeboxTrackers(element: JsonElement?): List<TorrentTrackerInfo> {
    val array = element as? JsonArray ?: return emptyList()
    return array.mapNotNull { entry ->
        val obj = entry as? JsonObject ?: return@mapNotNull null
        val announce = obj.text("announce") ?: return@mapNotNull null
        TorrentTrackerInfo(
            announce = redactTrackerUrl(announce),
            status = obj.text("status"),
            seeders = obj["nseeders"]?.primitive()?.intOrNull,
            leechers = obj["nleechers"]?.primitive()?.intOrNull,
            backup = obj.text("is_backup")?.toBoolean() ?: false,
            enabled = obj.text("is_enabled")?.toBoolean() ?: true,
        )
    }
}

private fun JsonObject.text(key: String): String? =
    get(key)?.primitive()?.contentOrNull?.takeIf { it.isNotBlank() }

private fun JsonElement.primitive(): JsonPrimitive? =
    if (this is JsonPrimitive && this !is JsonNull) this else null
