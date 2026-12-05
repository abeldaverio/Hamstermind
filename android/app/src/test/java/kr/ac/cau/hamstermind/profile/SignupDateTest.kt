package kr.ac.cau.hamstermind.profile

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SignupDateTest {

    @Test
    fun anIsoInstantBecomesAReadableDate() {
        val shown = formatSignupDate("2026-11-18T09:12:00.000Z")

        // The locale decides the wording, so the assertion is on the parts
        // that any locale must contain rather than on one language's phrasing.
        assertTrue(shown, shown.contains("2026"))
        assertTrue(shown, shown.contains("18"))
        assertTrue(shown, !shown.contains("T"))
    }

    /**
     * A date is decoration on this screen; the completion figures beside it
     * are not. So an unreadable value degrades to itself instead of taking
     * the profile down with it.
     */
    @Test
    fun anUnparseableValueIsShownAsIs() {
        assertEquals("tomorrow", formatSignupDate("tomorrow"))
        assertEquals("", formatSignupDate(""))
    }

    @Test
    fun anInstantWithoutMillisecondsStillParses() {
        assertTrue(formatSignupDate("2026-01-05T00:00:00Z").contains("2026"))
    }
}
