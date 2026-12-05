package kr.ac.cau.hamstermind.inventory

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * #58 asks that a card with no usable `source_url` hide the action rather than
 * crash or open a blank page. The decision is one pure function, so it is
 * checked here rather than on a device.
 */
class PostLinkTest {

    @Test
    fun `an instagram post is a link`() {
        assertEquals(
            "https://www.instagram.com/p/C9xYz/",
            postLink("https://www.instagram.com/p/C9xYz/"),
        )
    }

    @Test
    fun `plain http is still a link`() {
        assertEquals("http://example.test/p/1", postLink("http://example.test/p/1"))
    }

    @Test
    fun `a missing source_url is no link`() {
        assertNull(postLink(null))
    }

    @Test
    fun `an empty or blank source_url is no link`() {
        assertNull(postLink(""))
        assertNull(postLink("   "))
    }

    /**
     * A value that is not a URL would hand ACTION_VIEW something no app can
     * take: the button would exist only to show the no-browser message.
     */
    @Test
    fun `a value that is not a url is no link`() {
        assertNull(postLink("null"))
        assertNull(postLink("n/a"))
        assertNull(postLink("instagram.com/p/C9xYz/"))
    }

    @Test
    fun `surrounding whitespace is trimmed rather than opened`() {
        assertEquals(
            "https://www.instagram.com/p/C9xYz/",
            postLink("  https://www.instagram.com/p/C9xYz/  "),
        )
    }
}
