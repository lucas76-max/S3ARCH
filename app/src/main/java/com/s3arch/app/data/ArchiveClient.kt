package com.s3arch.app.data

import com.s3arch.app.util.AppLog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.Request
import java.util.concurrent.ConcurrentHashMap

/**
 * Archive.org comme tracker, sans cle API ni compte.
 *
 * Deux appels suffisent, conformement a la documentation :
 * 1. `advancedsearch.php` avec `format:"Archive BitTorrent"` pour ne garder que les
 *    items qui exposent reellement un torrent.
 * 2. `metadata/<identifier>` pour lire le **nom exact** du `.torrent` (jamais devine :
 *    il s'appelle souvent `<id>_archive.torrent`) et son `btih` pour le magnet.
 *
 * Le torrent n'est pas toujours present et l'API limite le debit : les appels sont
 * espaces (6 en parallele), et un item sans torrent est simplement ignore.
 */
class ArchiveClient {

    private val json = Json { ignoreUnknownKeys = true; isLenient = true }
    private val metadataCache = ConcurrentHashMap<String, ArchiveItem?>()

    private data class ArchiveItem(
        val torrentUrl: String,
        val magnet: String?,
        val thumb: String?,
        val sizeBytes: Long,
    )

    suspend fun search(query: String, limit: Int = 20): List<TorrentResult> = withContext(Dispatchers.IO) {
        val identifiers = runCatching { searchIdentifiers(query, limit) }.getOrElse { error ->
            AppLog.warn("Archive.org", "Recherche impossible : ${error.message ?: error.javaClass.simpleName}")
            emptyList()
        }
        if (identifiers.isEmpty()) return@withContext emptyList()

        val gate = Semaphore(6)
        val items = coroutineScope {
            identifiers.map { identifier ->
                async {
                    gate.withPermit { identifier to item(identifier) }
                }
            }.awaitAll()
        }

        items.mapNotNull { (identifier, found) ->
            val media = found ?: return@mapNotNull null
            TorrentResult(
                id = identifier,
                title = docTitle[identifier] ?: identifier,
                sizeBytes = media.sizeBytes,
                seeders = 0,
                leechers = 0,
                trackerId = ARCHIVE_ID,
                trackerLabel = ARCHIVE_LABEL,
                downloadUrl = media.torrentUrl,
                magnet = media.magnet,
                category = docType[identifier],
                mediaType = mediaTypeOf(docType[identifier]),
            )
        }
    }

    // Les documents sont relus apres la phase parallele : indexes par identifiant.
    private val docTitle = ConcurrentHashMap<String, String>()
    private val docType = ConcurrentHashMap<String, String>()

    /** Etape 1 : la liste des items qui possedent un torrent. */
    private fun searchIdentifiers(query: String, limit: Int): List<String> {
        docTitle.clear()
        docType.clear()
        val url = "https://archive.org/advancedsearch.php".toHttpUrlOrNull()?.newBuilder()
            ?.addQueryParameter("q", "title:(${query.take(100)}) AND format:\"Archive BitTorrent\"")
            ?.addQueryParameter("fl[]", "identifier")
            ?.addQueryParameter("fl[]", "title")
            ?.addQueryParameter("fl[]", "mediatype")
            ?.addQueryParameter("fl[]", "item_size")
            ?.addQueryParameter("rows", limit.coerceIn(1, 50).toString())
            ?.addQueryParameter("page", "1")
            ?.addQueryParameter("output", "json")
            ?.build() ?: return emptyList()

        val body = runCatching { GET(url.toString()) }.getOrNull() ?: return emptyList()
        val root = runCatching { json.parseToJsonElement(body).jsonObject }.getOrNull() ?: return emptyList()
        val docs = (root["response"] as? JsonObject)?.get("docs") as? JsonArray ?: return emptyList()

        return docs.mapNotNull { element ->
            val doc = element as? JsonObject ?: return@mapNotNull null
            val identifier = doc.string("identifier") ?: return@mapNotNull null
            val type = doc.string("mediatype").orEmpty()
            // Les collections n'ont pas de fichier lisible : inutile d'insister.
            if (type == "collection") return@mapNotNull null
            docTitle[identifier] = doc.string("title") ?: identifier
            docType[identifier] = type
            identifier
        }
    }

    /** Etape 2 : le fichier torrent exact et la vignette de l'item. */
    private fun item(identifier: String): ArchiveItem? {
        metadataCache[identifier]?.let { return it }
        val url = "https://archive.org/metadata/$identifier"
        val body = runCatching { GET(url) }.getOrNull() ?: return null
        val root = runCatching { json.parseToJsonElement(body).jsonObject }.getOrNull() ?: return null
        val files = root["files"] as? JsonArray ?: return null
        val objects = files.mapNotNull { it as? JsonObject }

        val torrent = objects.firstOrNull { it.string("format") == "Archive BitTorrent" }
            ?: return null
        val name = torrent.string("name") ?: return null
        val btih = torrent.string("btih")
        val thumb = objects.firstOrNull { it.string("name") == "__ia_thumb.jpg" }?.string("name")
        val size = (root["item_size"] as? JsonPrimitive)?.content?.toLongOrNull()
            ?: objects.sumOf { it.string("size")?.toLongOrNull() ?: 0L }

        val base = "https://archive.org/download/$identifier"
        val item = ArchiveItem(
            torrentUrl = "$base/$name",
            magnet = btih?.takeIf { it.isNotBlank() }?.let { "magnet:?xt=urn:btih:$it" },
            thumb = thumb?.let { "$base/$it" },
            sizeBytes = size,
        )
        metadataCache[identifier] = item
        return item
    }

    private fun GET(url: String): String? {
        val request = Request.Builder()
            .url(url)
            .header("Accept", "application/json")
            .get()
            .build()
        Network.http.newCall(request).execute().use { response ->
            if (!response.isSuccessful) {
                AppLog.warn("Archive.org", "HTTP ${response.code} sur $url")
                return null
            }
            return response.body?.string()
        }
    }

    private fun JsonObject.string(key: String): String? =
        (this[key] as? JsonPrimitive)?.content?.takeIf { it.isNotBlank() }

    companion object {
        const val ARCHIVE_ID = "archive"
        const val ARCHIVE_LABEL = "Archive.org"

        private fun mediaTypeOf(mediatype: String?): MediaType = when (mediatype) {
            "movies", "video" -> MediaType.MOVIE
            "audio" -> MediaType.MUSIC
            "texts" -> MediaType.BOOK
            "software" -> MediaType.APP
            "image" -> MediaType.MOVIE
            else -> MediaType.OTHER
        }
    }
}
