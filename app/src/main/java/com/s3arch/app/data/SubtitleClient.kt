package com.s3arch.app.data

import com.s3arch.app.BuildConfig
import com.s3arch.app.util.AppLog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.ByteBuffer
import java.nio.charset.CodingErrorAction
import java.util.zip.GZIPInputStream
import java.util.zip.ZipInputStream

/**
 * Sous-titres : recherche sur OpenSubtitles.com et recuperation d'un `.srt` lisible
 * par le lecteur integre.
 *
 * L'API officielle exige une cle (gratuite, creee sur opensubtitles.com) et un
 * User-Agent descriptif : les deux sont envoyes a chaque appel. Sans cle, la
 * recherche est simplement videe et l'interface propose les fichiers deja presents
 * dans le dossier du telechargement.
 */
class SubtitleClient(
    private val cacheDir: File,
    private val apiKey: () -> String,
) {

    data class Subtitle(
        val fileId: String,
        val language: String,
        val release: String?,
        val downloads: Int,
        val movieTitle: String?,
    ) {
        val languageLabel: String
            get() = when (language.lowercase()) {
                "fr" -> "Français"
                "en" -> "Anglais"
                "es" -> "Espagnol"
                "de" -> "Allemand"
                "it" -> "Italien"
                else -> language.uppercase()
            }
    }

    val keyRequired: Boolean get() = apiKey().isBlank()

    /** Recherche des sous-titres pour un titre, francais puis anglais. */
    suspend fun search(title: String, languages: String = "fr,en"): List<Subtitle> =
        withContext(Dispatchers.IO) {
            val key = apiKey().trim()
            if (key.isBlank() || title.isBlank()) return@withContext emptyList()
            val url = "https://api.opensubtitles.com/api/v1/subtitles".toHttpUrlOrNull()
                ?.newBuilder()
                ?.addQueryParameter("query", title.take(120))
                ?.addQueryParameter("languages", languages)
                ?.addQueryParameter("order_by", "download_count")
                ?.addQueryParameter("order_direction", "desc")
                ?.build() ?: return@withContext emptyList()
            val body = call(Request.Builder().url(url).get().build(), key) ?: return@withContext emptyList()
            parse(body)
        }

    /** Telecharge le fichier et l'ecrit en `.srt` dans le cache. */
    suspend fun download(subtitle: Subtitle, baseName: String): File? = withContext(Dispatchers.IO) {
        val key = apiKey().trim()
        if (key.isBlank() || subtitle.fileId.isBlank()) return@withContext null
        val payload = buildJsonObject {
            subtitle.fileId.toIntOrNull()?.let { put("file_id", it) }
            put("sub_format", "srt")
        }.toString()
        val answer = call(
            Request.Builder()
                .url("https://api.opensubtitles.com/api/v1/download")
                .post(payload.toRequestBody(JSON_MEDIA))
                .build(),
            key,
        ) ?: return@withContext null
        val link = runCatching {
            (json.parseToJsonElement(answer).jsonObject["link"] as? JsonPrimitive)?.content
        }.getOrNull() ?: return@withContext null

        val bytes = raw(link) ?: return@withContext null
        val text = extractSrt(bytes)
        if (text == null) {
            AppLog.warn("Sous-titres", "Fichier reçu illisible")
            return@withContext null
        }
        cacheDir.mkdirs()
        val file = File(cacheDir, "${baseName.take(40).ifBlank { "subtitle" }}.${subtitle.language}.srt")
        val written = runCatching {
            file.writeText(text)
            true
        }.getOrDefault(false)
        return@withContext if (written) file else null
    }

    private fun call(request: Request, key: String): String? {
        val prepared = request.newBuilder()
            .header("Api-Key", key)
            .header("User-Agent", USER_AGENT)
            .header("Accept", "application/json")
            .build()
        return Network.http.newCall(prepared).execute().use { response ->
            if (!response.isSuccessful) {
                AppLog.warn("Sous-titres", "HTTP ${response.code} sur ${request.url.host}")
                return null
            }
            response.body?.string()
        }
    }

    private fun raw(link: String): ByteArray? {
        val request = Request.Builder()
            .url(link)
            .header("User-Agent", USER_AGENT)
            .get()
            .build()
        return Network.http.newCall(request).execute().use { response ->
            if (!response.isSuccessful) {
                AppLog.warn("Sous-titres", "Téléchargement HTTP ${response.code}")
                return null
            }
            response.body?.bytes()
        }
    }

    private fun parse(body: String): List<Subtitle> = runCatching {
        val root = json.parseToJsonElement(body).jsonObject
        val data = root["data"] as? JsonArray ?: return emptyList()
        data.mapNotNull { element ->
            val attributes = (element as? JsonObject)?.get("attributes") as? JsonObject
                ?: return@mapNotNull null
            val file = (attributes["files"] as? JsonArray)
                ?.firstOrNull() as? JsonObject ?: return@mapNotNull null
            val fileId = (file["file_id"] as? JsonPrimitive)?.content?.takeIf { it.isNotBlank() }
                ?: return@mapNotNull null
            val feature = attributes["feature_details"] as? JsonObject
            Subtitle(
                fileId = fileId,
                language = (attributes["language"] as? JsonPrimitive)?.content.orEmpty(),
                release = (attributes["release"] as? JsonPrimitive)?.content
                    ?.takeIf { it.isNotBlank() },
                downloads = (attributes["download_count"] as? JsonPrimitive)?.content
                    ?.toIntOrNull() ?: 0,
                movieTitle = (feature?.get("title") as? JsonPrimitive)?.content,
            )
        }
    }.getOrElse { error ->
        AppLog.warn("Sous-titres", "Réponse illisible : ${error.javaClass.simpleName}")
        emptyList()
    }

    /** Le serveur renvoie tantot un `.srt` brut, tantot un `.gz`, tantot un `.zip`. */
    private fun extractSrt(bytes: ByteArray): String? {
        if (bytes.size < 4) return null
        // GZIP
        if (bytes[0] == 0x1f.toByte() && bytes[1] == 0x8b.toByte()) {
            val inflated = runCatching {
                GZIPInputStream(ByteArrayInputStream(bytes)).use { it.readBytes() }
            }.getOrNull() ?: return null
            return decode(inflated)
        }
        // ZIP
        if (bytes[0] == 'P'.code.toByte() && bytes[1] == 'K'.code.toByte()) {
            ZipInputStream(ByteArrayInputStream(bytes)).use { zip ->
                var entry = zip.nextEntry
                while (entry != null) {
                    if (entry.name.lowercase().endsWith(".srt")) {
                        val buffer = ByteArrayOutputStream()
                        zip.copyTo(buffer)
                        return decode(buffer.toByteArray())
                    }
                    entry = zip.nextEntry
                }
            }
            return null
        }
        return decode(bytes)
    }

    /**
     * Decode en UTF-8 quand c'est valide, sinon en Windows-1252 : beaucoup de
     * sous-titres francais anciens sont dans cet encodage.
     */
    private fun decode(bytes: ByteArray): String? {
        val decoder = Charsets.UTF_8.newDecoder()
            .onMalformedInput(CodingErrorAction.REPORT)
            .onUnmappableCharacter(CodingErrorAction.REPORT)
        return runCatching { decoder.decode(ByteBuffer.wrap(bytes)).toString() }
            .getOrElse { String(bytes, charset("windows-1252")) }
            .trim()
            .takeIf { it.isNotBlank() }
    }

    private companion object {
        private val json = Json { ignoreUnknownKeys = true; isLenient = true }
        private val JSON_MEDIA = "application/json".toMediaType()
        private val USER_AGENT = "S3ARCH v${BuildConfig.VERSION_NAME} (Android)"
    }
}

/** Fichiers de sous-titres reconnus dans un dossier de telechargement. */
object SubtitleFiles {

    private val EXTENSIONS = listOf("srt", "ass", "ssa", "vtt", "sub")

    fun isSubtitle(name: String): Boolean =
        EXTENSIONS.any { name.lowercase().endsWith(".$it") }

    /** Type MIME attendu par Media3 pour un fichier de sous-titres. */
    fun mimeTypeOf(name: String): String = when {
        name.lowercase().endsWith(".ass") || name.lowercase().endsWith(".ssa") ->
            "text/x-ssa"
        name.lowercase().endsWith(".vtt") -> "text/vtt"
        name.lowercase().endsWith(".sub") -> "application/x-subrip"
        else -> "application/x-subrip"
    }

    /** Nom lisible : « film.fr.srt » devient « fr ». */
    fun languageOf(name: String): String? {
        val base = name.substringBeforeLast('.')
        val candidate = base.substringAfterLast('.').lowercase()
        return candidate.takeIf { it.length in 2..3 && it.all { c -> c in 'a'..'z' } }
    }
}
