package kr.ac.cau.hamstermind.auth

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** The boundaries of the server's rules (api/src/schemas/identity.ts, auth.ts), one by one. */
class AuthValidationTest {

    @Test
    fun `emails zod accepts`() {
        listOf(
            "a@b.co",
            "first.last@example.com",
            "o'brien+tag@sub.example.org",
            "x_y-z@a-b.example",
            "UPPER@EXAMPLE.COM",
        ).forEach { assertNull(it, AuthValidation.email(it)) }
    }

    @Test
    fun `emails zod rejects`() {
        listOf(
            "plain",
            "a@b",            // no TLD
            "a@b.c",          // one-letter TLD
            ".a@b.com",       // leading dot
            "a..b@c.com",     // double dot
            "a.@b.com",       // dot right before @
            "a@-b.com",       // label starting with -
            "a b@c.com",
            "\"q\"@c.com",
            "a@b.com ",       // trailing space: trimmed by the ViewModel, not here
        ).forEach { assertEquals(it, FieldError.EMAIL_INVALID, AuthValidation.email(it)) }
    }

    @Test
    fun `email length`() {
        val local = "a".repeat(64)
        val domain = "b".repeat(255 - 64 - 1 - 4) + ".com" // total exactly 255
        val exactly255 = "$local@$domain"
        assertEquals(255, exactly255.length)
        assertNull(AuthValidation.email(exactly255))
        assertEquals(FieldError.EMAIL_TOO_LONG, AuthValidation.email("a$exactly255"))
        assertEquals(FieldError.REQUIRED, AuthValidation.email(""))
    }

    @Test
    fun `pseudo length is 3 to 24`() {
        assertEquals(FieldError.REQUIRED, AuthValidation.pseudo(""))
        assertEquals(FieldError.PSEUDO_LENGTH, AuthValidation.pseudo("ab"))
        assertNull(AuthValidation.pseudo("abc"))
        assertNull(AuthValidation.pseudo("a".repeat(24)))
        assertEquals(FieldError.PSEUDO_LENGTH, AuthValidation.pseudo("a".repeat(25)))
    }

    @Test
    fun `pseudo character set`() {
        assertNull(AuthValidation.pseudo("Gauthier_42-x"))
        listOf("with space", "dot.ted", "sla/sh", "accént", "emoji🙂x").forEach {
            assertEquals(it, FieldError.PSEUDO_CHARACTERS, AuthValidation.pseudo(it))
        }
    }

    @Test
    fun `password is 8 to 200`() {
        assertEquals(FieldError.REQUIRED, AuthValidation.newPassword(""))
        assertEquals(FieldError.PASSWORD_TOO_SHORT, AuthValidation.newPassword("abc"))
        assertEquals(FieldError.PASSWORD_TOO_SHORT, AuthValidation.newPassword("1234567"))
        assertNull(AuthValidation.newPassword("12345678"))
        assertNull(AuthValidation.newPassword("        ")) // spaces count, no complexity rule
        assertNull(AuthValidation.newPassword("p".repeat(200)))
        assertEquals(FieldError.PASSWORD_TOO_LONG, AuthValidation.newPassword("p".repeat(201)))
    }

    @Test
    fun `login only requires the fields to be filled in`() {
        assertEquals(FieldError.REQUIRED, AuthValidation.loginField(""))
        // What Register would refuse, login lets through: old accounts must stay reachable.
        assertNull(AuthValidation.loginField("not-an-email"))
        assertNull(AuthValidation.loginField("abc"))
    }
}
