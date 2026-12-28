package com.kinsync.android.pairing

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class DisplayNameTest {

    @Test
    fun `normal name is trimmed`() {
        assertEquals("Amma", DisplayName.normalize("  Amma "))
    }

    @Test
    fun `nothing but spaces is no name`() {
        assertNull(DisplayName.normalize(""))
        assertNull(DisplayName.normalize("   "))
    }

    @Test
    fun `control characters are left out`() {
        assertEquals("AmmaAppa", DisplayName.limitInput("Amma\n\u0000\tAppa"))
    }

    @Test
    fun `exactly the maximum length is kept`() {
        val name = "a".repeat(DisplayName.MAX_LENGTH)

        assertEquals(name, DisplayName.limitInput(name))
        assertEquals(name, DisplayName.limitInput(name + "b"))
    }

    @Test
    fun `characters outside the basic plane count once and are never cut in half`() {
        val flower = "\uD83C\uDF38"

        assertEquals(
            flower.repeat(DisplayName.MAX_LENGTH),
            DisplayName.limitInput(flower.repeat(DisplayName.MAX_LENGTH + 1)),
        )
    }
}
