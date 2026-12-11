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

    /** Client court pour le ping de demarrage. */
    private val probeClient = Network.http.newBuilder()
        .connectTimeout(4, java.util.concurrent.TimeUnit.SECONDS)
        .readTimeout(6, java.util.concurrent.TimeUnit.SECONDS)
        .callTimeout(8, java.util.concurrent.TimeUnit.SECONDS)
        .build()

    /** Verifie que l'API Archive.org repond, sans demander de resultat. */
    suspend fun probe(): Boolean = withContext(Dispatchers.IO) {
        val url = "https://archive.org/advancedsearch.php".toHttpUrlOrNull()?.newBuilder()
            ?.addQueryParameter("q", "S3ARCH")
            ?.addQueryParameter("fl[]", "identifier")
            ?.addQueryParameter("rows", "0")
            ?.addQueryParameter("output", "json")
            ?.build() ?: return@withContext false
        val reachable = runCatching {
            probeClient.newCall(Request.Builder().url(url).get().build())
                .execute()
                .use { it.isSuccessful }
        }.getOrDefault(false)
        AppLog.info(
            "Archive.org",
            if (reachable) "L'API répond" else "L'API ne répond pas",
        )
        reachable
    }

    private data class ArchiveDoc(
        val identifier: String,
        val title: String,
        val mediatype: String,
        /** Taille annoncee par la recherche, plus fiable que la somme des fichiers. */
        val sizeBytes: Long,
    )

    private data class ArchiveItem(
        val torrentUrl: String,
        val magnet: String?,
        val sizeBytes: Long,
    )

    suspend fun search(query: String, limit: Int = 20): List<TorrentResult> = withContext(Dispatchers.IO) {
        val docs = runCatching { searchIdentifiers(query, limit) }.getOrElse { error ->
            AppLog.warn("Archive.org", "Recherche impossible : ${error.message ?: error.javaClass.simpleName}")
            emptyList()
        }
        if (docs.isEmpty()) return@withContext emptyList()

        // Chaque item demande un appel metadata : on limite la concurrence pour rester
        // dans le fair use de l'API.
        val gate = Semaphore(6)
        val found = coroutineScope {
            docs.map { doc ->
                async { doc to gate.withPermit { item(doc.identifier) } }
            }.awaitAll()
        }

        val results = found.mapNotNull { (doc, media) ->
            val item = media ?: return@mapNotNull null
            TorrentResult(
                id = doc.identifier,
                title = doc.title,
                sizeBytes = if (doc.sizeBytes > 0L) doc.sizeBytes else item.sizeBytes,
                seeders = 0,
                leechers = 0,
                trackerId = ARCHIVE_ID,
                trackerLabel = ARCHIVE_LABEL,
                downloadUrl = item.torrentUrl,
                magnet = item.magnet,
                category = doc.mediatype,
                mediaType = mediaTypeOf(doc.mediatype),
            )
        }
        AppLog.info("Archive.org", "${results.size} torrent(s) sur ${docs.size} item(s)")
        results
    }

    /** Etape 1 : la liste des items qui possedent un torrent. */
    private fun searchIdentifiers(query: String, limit: Int): List<ArchiveDoc> {
        // La syntaxe Lucene casse sur les caracteres de structure : on les neutralise
        // pour qu'une requete comme « Star Wars: A New Hope » ne renvoie pas d'erreur.
        val clean = query
            .replace(Regex("[\\\\:()\\[\\]{}\"~^/!+&|]"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
            .take(100)
        if (clean.isBlank()) return emptyList()

        val url = "https://archive.org/advancedsearch.php".toHttpUrlOrNull()?.newBuilder()
            ?.addQueryParameter("q", "title:($clean) AND format:\"Archive BitTorrent\"")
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
            // Une collection n'a pas de torrent exploitable : inutile d'insister.
            if (type == "collection") return@mapNotNull null
            ArchiveDoc(
                identifier = identifier,
                title = doc.string("title") ?: identifier,
                mediatype = type,
                sizeBytes = (doc["item_size"] as? JsonPrimitive)?.content?.toLongOrNull() ?: 0L,
            )
        }
    }

    /** Etape 2 : le fichier torrent exact de l'item. */
    private fun item(identifier: String): ArchiveItem? {
        metadataCache[identifier]?.let { return it }
        val body = runCatching { GET("https://archive.org/metadata/$identifier") }.getOrNull() ?: return null
        val root = runCatching { json.parseToJsonElement(body).jsonObject }.getOrNull() ?: return null
        val files = root["files"] as? JsonArray ?: return null
        val objects = files.mapNotNull { it as? JsonObject }

        val torrent = objects.firstOrNull { it.string("format") == "Archive BitTorrent" }
            ?: return null
        val name = torrent.string("name") ?: return null
        val btih = torrent.string("btih")?.takeIf { it.isNotBlank() }
        val size = objects.sumOf { it.string("size")?.toLongOrNull() ?: 0L }

        val item = ArchiveItem(
            torrentUrl = "https://archive.org/download/$identifier/$name",
            magnet = btih?.let { "magnet:?xt=urn:btih:$it" },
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
            else -> MediaType.OTHER
        }
    }
}
