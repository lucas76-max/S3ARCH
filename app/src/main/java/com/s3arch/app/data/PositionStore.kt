package com.s3arch.app.data

import android.content.Context
import com.s3arch.app.util.AppLog
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File
import java.util.concurrent.ConcurrentHashMap

/**
 * Position de lecture memorisee, par media (identifiant de telechargement).
 *
 * Ecrite sur le disque a chaque sauvegarde : elle survit donc a la fermeture de
 * l'application, ce qui est le but (« reprendre la ou on s'etait arrete »). Le fichier
 * reste petit (une entree par media, purge apres 60 jours).
 */
class PositionStore(context: Context) {

    @Serializable
    data class Position(
        val positionMs: Long = 0L,
        val durationMs: Long = 0L,
        val updatedAt: Long = 0L,
    ) {
        /** Fraction vue, entre 0 et 1 (0 quand la duree est inconnue). */
        val fraction: Float
            get() = if (durationMs > 0L) (positionMs.toFloat() / durationMs).coerceIn(0f, 1f) else 0f

        /** Une lecture quasi terminee repart du debut. */
        val isFinished: Boolean get() = durationMs > 0L && positionMs > durationMs * 0.95

        /** Quelle que soit la duree, une position de moins de 5 s ne merite pas d'etre gardee. */
        val isWorthKeeping: Boolean get() = positionMs > 5_000L && !isFinished
    }

    @Serializable
    private data class Stored(val entries: Map<String, Position> = emptyMap())

    private val file = File(context.filesDir, "playback_positions.json")
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private val cache = ConcurrentHashMap<String, Position>()

    init {
        load()
    }

    /** Position memorisee, ou `null` si le media n'a jamais ete lu. */
    fun get(id: String): Position? {
        if (id.isBlank()) return null
        val position = cache[id] ?: return null
        return position.takeIf { it.isWorthKeeping }
    }

    fun save(id: String, positionMs: Long, durationMs: Long) {
        if (id.isBlank()) return
        val position = Position(
            positionMs = positionMs.coerceAtLeast(0L),
            durationMs = durationMs.coerceAtLeast(0L),
            updatedAt = System.currentTimeMillis(),
        )
        if (position.isWorthKeeping) cache[id] = position else cache.remove(id)
        persist()
    }

    /** Toutes les positions gardees, pour la sauvegarde de configuration. */
    fun all(): Map<String, Long> =
        cache.entries.associate { (id, position) -> id to position.positionMs }

    /** Restaure des positions importees (une duree inconnue vaut 0). */
    fun importAll(positions: Map<String, Long>) {
        if (positions.isEmpty()) return
        positions.forEach { (id, positionMs) ->
            if (id.isBlank() || positionMs <= 0L) return@forEach
            cache[id] = Position(
                positionMs = positionMs,
                durationMs = 0L,
                updatedAt = System.currentTimeMillis(),
            )
        }
        persist()
    }

    fun clear(id: String) {
        if (id.isBlank()) return
        if (cache.remove(id) != null) persist()
    }

    private fun load() {
        val text = runCatching { file.takeIf { it.exists() }?.readText() }.getOrNull() ?: return
        val stored = runCatching { json.decodeFromString(Stored.serializer(), text) }
            .getOrElse { error ->
                AppLog.warn("Lecture", "Positions illisibles : ${error.javaClass.simpleName}")
                return
            }
        val cutoff = System.currentTimeMillis() - MAX_AGE_MS
        stored.entries
            .filterValues { it.updatedAt >= cutoff && it.isWorthKeeping }
            .forEach { (id, position) -> cache[id] = position }
    }

    private fun persist() {
        runCatching {
            // Le fichier est minuscule : l'ecriture directe evite un ordonnanceur de plus.
            val stored = Stored(
                cache.entries
                    .sortedByDescending { it.value.updatedAt }
                    .take(MAX_ENTRIES)
                    .associate { it.key to it.value },
            )
            file.writeText(json.encodeToString(Stored.serializer(), stored))
        }.onFailure { AppLog.warn("Lecture", "Position non enregistree : ${it.message}") }
    }

    private companion object {
        const val MAX_ENTRIES = 200
        const val MAX_AGE_MS = 60L * 24 * 60 * 60 * 1000
    }
}
