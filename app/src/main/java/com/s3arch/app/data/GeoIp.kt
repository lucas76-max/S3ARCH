package com.s3arch.app.data

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.Request
import java.net.InetAddress
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

/**
 * Pays d'une adresse IP, pour les pairs des torrents du telephone.
 *
 * Le protocole BitTorrent ne transmet pas le pays d'un pair : il faut le demander
 * a un service de geolocalisation IP. Le service retenu (`api.country.is`) est
 * gratuit, sans cle et en HTTPS. Chaque resultat est garde en memoire pour la
 * session ; un echec ou une adresse privee laisse le pays inconnu, sans bloquer
 * l'affichage. Les torrents de la Freebox n'utilisent pas ce service : la box
 * fournit elle-meme le code pays de ses pairs.
 */
object GeoIp {

    private val http = Network.http.newBuilder()
        .connectTimeout(6, TimeUnit.SECONDS)
        .readTimeout(8, TimeUnit.SECONDS)
        .callTimeout(10, TimeUnit.SECONDS)
        .build()

    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    /** Code pays (ISO 3166) par IP ; une chaine vide retient une adresse non publique. */
    private val cache = ConcurrentHashMap<String, String>()

    /** Code pays deja connu pour cette IP, ou null. */
    fun cached(host: String): String? = cache[host]?.takeIf { it.isNotBlank() }

    /**
     * Code pays de l'adresse, ou null si elle est privee, si le service ne repond pas
     * ou si le reseau est coupe. Bloquant : a appeler hors du fil principal.
     */
    fun lookup(host: String): String? {
        cache[host]?.let { return it.takeIf { code -> code.isNotBlank() } }
        if (!isPublicAddress(host)) {
            cache[host] = ""
            return null
        }
        val code = runCatching {
            val request = Request.Builder().url("https://api.country.is/$host").get().build()
            http.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return@use null
                val body = response.body?.string().orEmpty()
                json.parseToJsonElement(body).jsonObject["country"]?.jsonPrimitive?.contentOrNull
            }
        }.getOrNull()
            ?.trim()
            ?.uppercase(Locale.ROOT)
            ?.takeIf { it.length == 2 && it.all { letter -> letter in 'A'..'Z' } }
        if (code != null) cache[host] = code
        return code
    }

    /** Adresse publique : ni boucle locale, ni reseau local, ni lien-local, ni multicast. */
    internal fun isPublicAddress(host: String): Boolean {
        val clean = host.trim().removePrefix("[").removeSuffix("]")
        if (clean.isEmpty()) return false
        // Plages IPv6 privees que Java ne classe pas en site-local (fc00::/7).
        val lower = clean.lowercase(Locale.ROOT)
        if (lower.startsWith("fc") || lower.startsWith("fd") || lower.startsWith("fe80")) return false
        return runCatching {
            val address = InetAddress.getByName(clean)
            !(address.isLoopbackAddress || address.isSiteLocalAddress ||
                address.isLinkLocalAddress || address.isMulticastAddress ||
                address.isAnyLocalAddress)
        }.getOrDefault(false)
    }
}
