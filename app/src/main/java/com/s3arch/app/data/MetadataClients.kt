package com.s3arch.app.data

import com.s3arch.app.util.AppLog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.Request
import java.util.concurrent.ConcurrentHashMap

/**
 * Sources de metadonnees autres que TMDB.
 *
 * Chacune renvoie un [TmdbInfo] (meme forme d'affichage : titre, resume, annee, note,
 * affiche) pour que l'interface n'ait qu'un seul type a connaitre. Aucune exception ne
 * remonte : une fiche absente ne doit jamais interrompre une recherche.
 */
private val json = Json { ignoreUnknownKeys = true; isLenient = true; coerceInputValues = true }

/** Retire les balises HTML renvoyees par TVMaze et iTunes. */
private fun String.stripHtml(): String =
    replace(Regex("<br\\s*/?>", RegexOption.IGNORE_CASE), " ")
        .replace(Regex("<[^>]+>"), " ")
        .replace(Regex("\\s+"), " ")
        .trim()

private fun fetch(url: okhttp3.HttpUrl, accept: String = "application/json"): String? {
    val request = Request.Builder().url(url).header("Accept", accept).get().build()
    Network.http.newCall(request).execute().use { response ->
        if (!response.isSuccessful) {
            AppLog.warn("Métadonnées", "HTTP ${response.code} sur ${url.host}")
            return null
        }
        return response.body?.string()
    }
}

// ------------------------------------------------------------------------ TVMaze

@Serializable
private data class TvmazeShow(
    val name: String? = null,
    val premiered: String? = null,
    val summary: String? = null,
    val rating: TvmazeRating? = null,
    val image: TvmazeImage? = null,
)

@Serializable
private data class TvmazeRating(val average: Double? = null)

@Serializable
private data class TvmazeImage(val medium: String? = null, val original: String? = null)

@Serializable
private data class TvmazeHit(val show: TvmazeShow = TvmazeShow())

/** TVMaze : emissions et series TV, sans cle API. */
class TvmazeClient {

    private val cache = ConcurrentHashMap<String, TmdbInfo?>()

    suspend fun lookup(title: String): TmdbInfo? = withContext(Dispatchers.IO) {
        if (title.isBlank()) return@withContext null
        val key = title.lowercase()
        if (cache.containsKey(key)) return@withContext cache[key]
        val url = "https://api.tvmaze.com/search/shows".toHttpUrlOrNull()
            ?.newBuilder()
            ?.addQueryParameter("q", title.take(120))
            ?.build() ?: return@withContext null
        val payload = runCatching { fetch(url) }.getOrElse { error ->
            AppLog.warn("TVMaze", "Recherche impossible : ${error.message ?: error.javaClass.simpleName}")
            null
        }
        val info = payload?.let { parse(it) }
        cache[key] = info
        info
    }

    /**
     * Fiche d'un **episode** precis : TVMaze la renvoie par numero de saison/episode.
     *
     * L'affiche et le resume de l'episode valent mieux que ceux de la serie quand on
     * vient de telecharger un seul episode.
     */
    suspend fun episode(showTitle: String, season: Int, number: Int): TmdbInfo? =
        withContext(Dispatchers.IO) {
            if (showTitle.isBlank() || number <= 0) return@withContext null
            val key = "ep:${showTitle.lowercase()}|$season|$number"
            if (cache.containsKey(key)) return@withContext cache[key]

            val showUrl = "https://api.tvmaze.com/singlesearch/shows".toHttpUrlOrNull()
                ?.newBuilder()
                ?.addQueryParameter("q", showTitle.take(120))
                ?.build() ?: return@withContext null
            val show = runCatching { fetch(showUrl) }.getOrNull()
                ?.let { runCatching { json.parseToJsonElement(it).jsonObject }.getOrNull() }
                ?: return@withContext null
            val showId = (show["id"] as? JsonPrimitive)?.content ?: return@withContext null

            val episodeUrl = "https://api.tvmaze.com/shows/$showId/episodebynumber".toHttpUrlOrNull()
                ?.newBuilder()
                ?.addQueryParameter("season", season.toString())
                ?.addQueryParameter("number", number.toString())
                ?.build() ?: return@withContext null
            val body = runCatching { fetch(episodeUrl) }.getOrNull()
            val info = body?.let { parseEpisode(it, show, season, number) }
            cache[key] = info
            info
        }

    private fun parseEpisode(body: String, show: JsonObject, season: Int, number: Int): TmdbInfo? =
        runCatching {
            val episode = json.parseToJsonElement(body).jsonObject
            val showName = (show["name"] as? JsonPrimitive)?.content
            val episodeName = (episode["name"] as? JsonPrimitive)?.content.orEmpty()
            val summary = (episode["summary"] as? JsonPrimitive)?.content?.stripHtml().orEmpty()
            val tag = "S%02dE%02d".format(season, number)
            val overview = buildString {
                append(tag)
                if (episodeName.isNotBlank()) append(" · ").append(episodeName)
                if (summary.isNotBlank()) append(" — ").append(summary)
            }
            TmdbInfo(
                title = showName,
                overview = overview,
                firstAirDate = (episode["airdate"] as? JsonPrimitive)?.content,
                poster = imageOf(episode["image"] as? JsonObject)
                    ?: imageOf(show["image"] as? JsonObject),
                provider = "TVMaze · $tag",
            )
        }.getOrElse { error ->
            AppLog.warn("TVMaze", "Épisode illisible : ${error.javaClass.simpleName}")
            null
        }

    private fun imageOf(image: JsonObject?): String? =
        (image?.get("original") as? JsonPrimitive)?.content?.takeIf { it.isNotBlank() }
            ?: (image?.get("medium") as? JsonPrimitive)?.content?.takeIf { it.isNotBlank() }

    internal fun parse(body: String): TmdbInfo? = runCatching {
        val hits = json.decodeFromString(kotlinx.serialization.builtins.ListSerializer(TvmazeHit.serializer()), body)
        val show = hits.firstOrNull { !it.show.image?.medium.isNullOrBlank() }?.show
            ?: hits.firstOrNull()?.show ?: return null
        TmdbInfo(
            title = show.name,
            overview = show.summary?.stripHtml(),
            firstAirDate = show.premiered,
            voteAverage = show.rating?.average,
            poster = show.image?.original ?: show.image?.medium,
            provider = "TVMaze",
        )
    }.getOrElse { error ->
        AppLog.warn("TVMaze", "Réponse illisible : ${error.javaClass.simpleName}")
        null
    }
}

// ------------------------------------------------------------------------ iTunes

@Serializable
private data class ItunesItem(
    val trackName: String? = null,
    val collectionName: String? = null,
    val artworkUrl100: String? = null,
    val releaseDate: String? = null,
    val longDescription: String? = null,
    val shortDescription: String? = null,
    val primaryGenreName: String? = null,
    val averageUserRating: Double? = null,
)

@Serializable
private data class ItunesResponse(val results: List<ItunesItem> = emptyList())

/** iTunes Search API : films, musique, applications, livres et podcasts, sans cle. */
class ItunesClient {

    private val cache = ConcurrentHashMap<String, TmdbInfo?>()

    suspend fun lookup(title: String, type: MediaType): TmdbInfo? = withContext(Dispatchers.IO) {
        if (title.isBlank()) return@withContext null
        val media = when (type) {
            MediaType.MOVIE -> "movie"
            MediaType.SERIES -> "tvShow"
            MediaType.MUSIC -> "music"
            MediaType.APP -> "software"
            MediaType.BOOK -> "ebook"
            MediaType.GAME -> "software"
            else -> null
        }
        val key = "${title.lowercase()}|${media ?: "all"}"
        if (cache.containsKey(key)) return@withContext cache[key]
        val builder = "https://itunes.apple.com/search".toHttpUrlOrNull()?.newBuilder()
            ?.addQueryParameter("term", title.take(120))
            ?.addQueryParameter("limit", "1")
            ?.addQueryParameter("country", "FR")
            ?.addQueryParameter("lang", "fr_fr")
        if (media != null) builder?.addQueryParameter("media", media)
        // Les livres numeriques ne repondent que sur ce couple media/entity precis.
        if (type == MediaType.BOOK) builder?.addQueryParameter("entity", "ebook")
        val url = builder?.build() ?: return@withContext null
        val payload = runCatching { fetch(url) }.getOrElse { error ->
            AppLog.warn("iTunes", "Recherche impossible : ${error.message ?: error.javaClass.simpleName}")
            null
        }
        val info = payload?.let { parse(it) }
        cache[key] = info
        info
    }

    internal fun parse(body: String): TmdbInfo? = runCatching {
        val item = json.decodeFromString(ItunesResponse.serializer(), body).results.firstOrNull()
            ?: return null
        val name = listOfNotNull(item.trackName, item.collectionName)
            .firstOrNull { it.isNotBlank() } ?: return null
        TmdbInfo(
            title = name,
            overview = (item.longDescription ?: item.shortDescription)?.stripHtml(),
            releaseDate = item.releaseDate?.take(10),
            voteAverage = item.averageUserRating?.let { it * 2 } ?: item.averageUserRating,
            poster = item.artworkUrl100
                ?.replace("100x100bb", "600x600bb")
                ?.takeIf { it.isNotBlank() },
            provider = "iTunes",
        )
    }.getOrElse { error ->
        AppLog.warn("iTunes", "Réponse illisible : ${error.javaClass.simpleName}")
        null
    }
}

// ------------------------------------------------------------------------ RAWG.io

@Serializable
private data class RawgGame(
    val name: String? = null,
    val released: String? = null,
    val rating: Double? = null,
    @SerialName("background_image") val backgroundImage: String? = null,
)

@Serializable
private data class RawgResponse(val results: List<RawgGame> = emptyList())

/** RAWG.io : jeux video, necessite une cle API. */
class RawgClient {

    private val cache = ConcurrentHashMap<String, TmdbInfo?>()

    suspend fun lookup(apiKey: String, title: String): TmdbInfo? = withContext(Dispatchers.IO) {
        if (apiKey.isBlank() || title.isBlank()) return@withContext null
        val key = title.lowercase()
        if (cache.containsKey(key)) return@withContext cache[key]
        val url = "https://api.rawg.io/api/games".toHttpUrlOrNull()?.newBuilder()
            ?.addQueryParameter("key", apiKey.trim())
            ?.addQueryParameter("search", title.take(120))
            ?.addQueryParameter("page_size", "1")
            ?.addQueryParameter("search_precise", "true")
            ?.build() ?: return@withContext null
        val payload = runCatching { fetch(url) }.getOrElse { error ->
            AppLog.warn("RAWG", "Recherche impossible : ${error.message ?: error.javaClass.simpleName}")
            null
        }
        val info = payload?.let { parse(it) }
        cache[key] = info
        info
    }

    internal fun parse(body: String): TmdbInfo? = runCatching {
        val game = json.decodeFromString(RawgResponse.serializer(), body).results.firstOrNull()
            ?: return null
        TmdbInfo(
            title = game.name,
            releaseDate = game.released,
            // RAWG note sur 5 : ramenee sur 10 pour rester comparable aux autres sources.
            voteAverage = game.rating?.let { it * 2 },
            poster = game.backgroundImage,
            provider = "RAWG.io",
        )
    }.getOrElse { error ->
        AppLog.warn("RAWG", "Réponse illisible : ${error.javaClass.simpleName}")
        null
    }
}
