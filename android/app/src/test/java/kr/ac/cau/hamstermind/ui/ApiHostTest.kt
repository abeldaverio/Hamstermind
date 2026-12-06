package kr.ac.cau.hamstermind.ui

import kr.ac.cau.hamstermind.ui.components.apiHost
import org.junit.Assert.assertEquals
import org.junit.Test

/** The address the "server unreachable" message names (#64): what a person would type to check it. */
class ApiHostTest {

    @Test
    fun dropsTheSchemeAndTheTrailingSlash() {
        assertEquals("10.0.2.2:3000", apiHost("http://10.0.2.2:3000/"))
    }

    @Test
    fun keepsAPathPrefix() {
        assertEquals("api.example.org/v1", apiHost("https://api.example.org/v1/"))
    }
}
