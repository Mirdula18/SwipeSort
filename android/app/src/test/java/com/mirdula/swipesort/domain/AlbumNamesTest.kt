package com.mirdula.swipesort.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class AlbumNamesTest {

    @Test
    fun `normal names are accepted`() {
        assertNull(AlbumNames.validate("Trips"))
        assertNull(AlbumNames.validate("Goa 2026 - beach & food"))
        assertNull(AlbumNames.validate("குடும்பம்")) // other alphabets are fine
        assertNull(AlbumNames.validate("a"))
        assertNull(AlbumNames.validate("x".repeat(40)))
    }

    @Test
    fun `spaces around the name are removed before checking`() {
        assertEquals("Trips", AlbumNames.clean("  Trips  "))
        assertNull(AlbumNames.validate("  " + "x".repeat(40) + "  "))
        assertEquals("Pictures/Trips/", AlbumNames.pathForNew(" Trips "))
    }

    @Test
    fun `empty and too long names are rejected`() {
        assertNotNull(AlbumNames.validate(""))
        assertNotNull(AlbumNames.validate("    "))
        assertNotNull(AlbumNames.validate("x".repeat(41)))
    }

    @Test
    fun `forbidden characters are rejected`() {
        for (c in "/\\:*?\"<>|") {
            assertNotNull("'$c' should be rejected", AlbumNames.validate("my${c}album"))
        }
        assertNotNull(AlbumNames.validate("line\nbreak"))
    }

    @Test
    fun `a leading dot is rejected but dots elsewhere are fine`() {
        assertNotNull(AlbumNames.validate(".hidden"))
        assertNotNull(AlbumNames.validate("  .hidden"))
        assertNull(AlbumNames.validate("v1.2 photos"))
    }
}
