package com.s3arch.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class EpisodeTest {

    @Test
    fun `reconnait la forme SxxEyy`() {
        val episode = Episode.parse("Kaamelott.S01E03.1080p.WEB.x264")
        assertEquals("Kaamelott", episode?.show)
        assertEquals(1, episode?.season)
        assertEquals(3, episode?.number)
        assertEquals("S01E03", episode?.tag)
    }

    @Test
    fun `garde le titre complet de la serie`() {
        val episode = Episode.parse("The.Office.US.S02E01.720p")
        assertEquals("The Office US", episode?.show)
        assertEquals(2, episode?.season)
        assertEquals(1, episode?.number)
    }

    @Test
    fun `reconnait la forme 2x05`() {
        val episode = Episode.parse("Une Serie 2x05 FRENCH")
        assertEquals(2, episode?.season)
        assertEquals(5, episode?.number)
    }

    @Test
    fun `ignore un film avec une annee`() {
        assertNull(Episode.parse("Un.Film.2020.1080p"))
    }

    @Test
    fun `ignore un nombre isole`() {
        assertNull(Episode.parse("Concert.Live.2019"))
    }
}
