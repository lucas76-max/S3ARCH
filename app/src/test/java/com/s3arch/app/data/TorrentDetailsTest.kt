package com.s3arch.app.data

import kotlinx.serialization.json.Json
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Panneau « Pairs et trackers » : lecture des reponses Freebox et masquage des cles. */
class TorrentDetailsTest {

    private val json = Json { isLenient = true }

    @Test
    fun `lit les pairs renvoyes par la Freebox`() {
        val previous = Locale.getDefault()
        Locale.setDefault(Locale.FRANCE)
        try {
            val raw = """
            [
              {"host":"186.213.200.201","port":6881,"country_code":"BR","client":"Azureus 4.7.2.0",
               "state":"ready","origin":"tracker","progress":91},
              {"host":"208.127.4.60","port":0,"country_code":"??","state":"connecting","progress":11},
              {"port":1234}
            ]
        """.trimIndent()
            val peers = parseFreeboxPeers(json.parseToJsonElement(raw))

            assertEquals(2, peers.size)
            assertEquals("186.213.200.201", peers[0].host)
            assertEquals(6881, peers[0].port)
            assertEquals("BR", peers[0].countryCode)
            assertEquals("Brésil", peers[0].country)
            assertEquals("Azureus 4.7.2.0", peers[0].client)
            assertEquals("ready", peers[0].state)
            assertEquals("tracker", peers[0].origin)
            assertEquals(91, peers[0].progress)
            // « ?? » signifie pays inconnu cote Freebox : on le garde a null.
            assertNull(peers[1].countryCode)
            assertNull(peers[1].country)
        } finally {
            Locale.setDefault(previous)
        }
    }

    @Test
    fun `lit les trackers et masque la passkey`() {
        val raw = """
            [
              {"announce":"https://tracker.example.org/announce?passkey=secret","status":"announced",
               "nseeders":12,"nleechers":3,"is_backup":false,"is_enabled":true},
              {"announce":"udp://tracker.example.net:80/announce","status":"announce_failed",
               "is_backup":true}
            ]
        """.trimIndent()
        val trackers = parseFreeboxTrackers(json.parseToJsonElement(raw))

        assertEquals(2, trackers.size)
        assertEquals("https://tracker.example.org/announce?…", trackers[0].announce)
        assertFalse(trackers[0].announce.contains("secret"))
        assertEquals("announced", trackers[0].status)
        assertEquals(12, trackers[0].seeders)
        assertEquals(3, trackers[0].leechers)
        assertFalse(trackers[0].backup)
        assertTrue(trackers[0].enabled)
        assertEquals("udp://tracker.example.net:80/announce", trackers[1].announce)
        assertTrue(trackers[1].backup)
        assertTrue(trackers[1].enabled)
        assertNull(trackers[1].seeders)
    }

    @Test
    fun `une reponse absente ou invalide donne une liste vide`() {
        assertTrue(parseFreeboxPeers(null).isEmpty())
        assertTrue(parseFreeboxPeers(json.parseToJsonElement("{}")).isEmpty())
        assertTrue(parseFreeboxTrackers(null).isEmpty())
        assertTrue(parseFreeboxTrackers(json.parseToJsonElement("\"erreur\"")).isEmpty())
    }

    @Test
    fun `nom et drapeau d'un pays`() {
        val previous = Locale.getDefault()
        Locale.setDefault(Locale.FRANCE)
        try {
            assertEquals("Brésil", countryName("BR"))
            assertEquals("Brésil", countryName(" br "))
            assertNull(countryName("??"))
            assertNull(countryName(""))
            assertNull(countryName(null))
            assertNull(countryName("France"))
            assertEquals("🇧🇷", countryFlag("BR"))
            assertEquals("", countryFlag("??"))
            assertEquals("", countryFlag(null))
        } finally {
            Locale.setDefault(previous)
        }
    }

    @Test
    fun `une adresse privee n'est pas geolocalisee`() {
        assertFalse(GeoIp.isPublicAddress("192.168.1.10"))
        assertFalse(GeoIp.isPublicAddress("10.0.0.5"))
        assertFalse(GeoIp.isPublicAddress("127.0.0.1"))
        assertFalse(GeoIp.isPublicAddress("fd00:1234::1"))
        assertTrue(GeoIp.isPublicAddress("8.8.8.8"))
    }
}
