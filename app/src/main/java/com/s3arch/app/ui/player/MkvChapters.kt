package com.s3arch.app.ui.player

import com.s3arch.app.util.AppLog
import java.io.RandomAccessFile

/**
 * Chapitres d'un fichier Matroska (`.mkv`), sans dependance supplementaire.
 *
 * Media3 1.5 n'expose pas les chapitres du conteneur : on relit donc l'entete EBML
 * nous-memes. Le bloc `Chapters` se trouve avant les premieres donnees video, donc le
 * lire dans les premiers mega-octets suffit et reste instantane, meme sur un fichier
 * de plusieurs gigaoctets.
 *
 * Toute erreur renvoie une liste vide : un fichier sans chapitres (ou illisible) ne
 * doit jamais empecher la lecture.
 */
object MkvChapters {

    data class Chapter(val title: String, val startMs: Long)

    private const val ID_CHAPTERS = 0x1043A770L
    private const val ID_EDITION_ENTRY = 0x45B9L
    private const val ID_CHAPTER_ATOM = 0xB6L
    private const val ID_CHAPTER_TIME_START = 0x91L
    private const val ID_CHAPTER_DISPLAY = 0x80L
    private const val ID_CHAPTER_STRING = 0x85L

    private const val SCAN_BYTES = 8 * 1024 * 1024

    fun read(path: String?): List<Chapter> {
        if (path.isNullOrBlank()) return emptyList()
        return runCatching { parse(path) }.getOrElse { error ->
            AppLog.warn("Chapitres", "Lecture impossible : ${error.javaClass.simpleName}")
            emptyList()
        }
    }

    private fun parse(path: String): List<Chapter> {
        RandomAccessFile(path, "r").use { file ->
            val length = minOf(file.length(), SCAN_BYTES.toLong()).toInt()
            if (length <= 0) return emptyList()
            val buffer = ByteArray(length)
            file.seek(0)
            file.readFully(buffer)

            // Recherche de l'identifiant du bloc Chapters (0x10 0x43 0xA7 0x70).
            var index = 0
            while (index + 4 < buffer.size) {
                if (buffer[index] == 0x10.toByte() &&
                    buffer[index + 1] == 0x43.toByte() &&
                    buffer[index + 2] == 0xA7.toByte() &&
                    buffer[index + 3] == 0x70.toByte()
                ) {
                    val body = elementBody(buffer, index + 4, buffer.size)
                    return if (body == null) emptyList() else chaptersIn(body)
                }
                index++
            }
            return emptyList()
        }
    }

    private fun chaptersIn(chaptersElement: Slice): List<Chapter> {
        val result = mutableListOf<Chapter>()
        elements(chaptersElement) { id, body ->
            if (id != ID_EDITION_ENTRY) return@elements
            elements(body) { childId, childBody ->
                if (childId != ID_CHAPTER_ATOM) return@elements
                var startMs = -1L
                var displayTitle = ""
                elements(childBody) { atomId, atomBody ->
                    when (atomId) {
                        ID_CHAPTER_TIME_START -> startMs = readUint(atomBody)
                        ID_CHAPTER_DISPLAY -> elements(atomBody) { displayId, displayBody ->
                            if (displayId == ID_CHAPTER_STRING) {
                                displayTitle = String(displayBody.bytes, 0, displayBody.length)
                            }
                        }
                    }
                }
                if (startMs >= 0L) {
                    result += Chapter(
                        title = displayTitle.ifBlank { "Chapitre ${result.size + 1}" },
                        startMs = startMs / 1_000_000L,
                    )
                }
            }
        }
        return result
    }

    /** Sous-ensemble contigu du tampon. */
    private class Slice(val bytes: ByteArray, val offset: Int, val length: Int)

    private fun elements(slice: Slice, action: (Long, Slice) -> Unit) {
        var cursor = slice.offset
        val end = slice.offset + slice.length
        while (cursor < end) {
            val id = readId(slice.bytes, cursor) ?: return
            cursor += id.second
            val size = readVint(slice.bytes, cursor) ?: return
            cursor += size.second
            if (size.first < 0L) return
            val bodyLength = size.first.coerceAtMost((end - cursor).toLong()).toInt()
            if (bodyLength < 0) return
            action(id.first, Slice(slice.bytes, cursor, bodyLength))
            cursor += bodyLength
        }
    }

    /** Identifiant EBML : longueur dans les bits de poids fort du premier octet. */
    private fun readId(buffer: ByteArray, position: Int): Pair<Long, Int>? {
        if (position >= buffer.size) return null
        val first = buffer[position].toInt() and 0xFF
        val length = when {
            first and 0x80 != 0 -> 1
            first and 0x40 != 0 -> 2
            first and 0x20 != 0 -> 3
            first and 0x10 != 0 -> 4
            else -> return null
        }
        if (position + length > buffer.size) return null
        var value = 0L
        for (i in 0 until length) {
            value = (value shl 8) or (buffer[position + i].toLong() and 0xFF)
        }
        return value to length
    }

    /** Taille : `-1` quand la taille est inconnue (tous les bits de donnees a 1). */
    private fun readVint(buffer: ByteArray, position: Int): Pair<Long, Int>? {
        if (position >= buffer.size) return null
        val first = buffer[position].toInt() and 0xFF
        if (first == 0) return null
        var mask = 0x80
        var length = 1
        while (first and mask == 0) {
            mask = mask shr 1
            length++
        }
        if (position + length > buffer.size) return null
        var value = (first and (mask - 1)).toLong()
        var allOnes = value == (mask - 1).toLong()
        for (i in 1 until length) {
            val byte = buffer[position + i].toLong() and 0xFF
            value = (value shl 8) or byte
            if (byte != 0xFFL) allOnes = false
        }
        return (if (allOnes) -1L else value) to length
    }

    private fun readUint(slice: Slice): Long {
        var value = 0L
        for (i in 0 until slice.length) {
            value = (value shl 8) or (slice.bytes[slice.offset + i].toLong() and 0xFF)
        }
        return value
    }

    private fun elementBody(buffer: ByteArray, sizePosition: Int, end: Int): Slice? {
        val size = readVint(buffer, sizePosition) ?: return null
        val start = sizePosition + size.second
        val length = if (size.first < 0L) end - start else size.first.coerceAtMost((end - start).toLong()).toInt()
        if (length <= 0) return null
        return Slice(buffer, start, length)
    }
}
