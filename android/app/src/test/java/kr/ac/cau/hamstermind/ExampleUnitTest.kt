package kr.ac.cau.hamstermind

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Local JVM test — runs with `./gradlew test`, no device or emulator needed.
 * This one asserts nothing about the app; it is here so the test source set
 * exists and is wired up before anyone writes a real test into it.
 */
class ExampleUnitTest {
    @Test
    fun arithmetic_isCorrect() {
        assertEquals(4, 2 + 2)
    }
}
