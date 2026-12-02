package kr.ac.cau.hamstermind.net

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Test

class ApiErrorCodeTest {

    /**
     * Reads the frozen list straight from the server source, so a code added
     * there without being added here fails this test instead of arriving on a
     * device as UNKNOWN.
     */
    @Test
    fun `matches the codes of api errors_ts exactly, plus UNKNOWN`() {
        // Gradle runs unit tests from the module directory (android/app).
        val errorsTs = File("../../api/src/errors.ts").readText()
        val list = errorsTs.substringAfter("ERROR_CODES = [").substringBefore("]")
        val serverCodes = Regex("'([A-Z_]+)'").findAll(list).map { it.groupValues[1] }.toSet()

        assertEquals(10, serverCodes.size)
        assertEquals(
            serverCodes + "UNKNOWN",
            ApiErrorCode.entries.map { it.name }.toSet(),
        )
    }

    @Test
    fun `fromWire never throws`() {
        assertEquals(ApiErrorCode.DUPLICATE_CARD, ApiErrorCode.fromWire("DUPLICATE_CARD"))
        assertEquals(ApiErrorCode.UNKNOWN, ApiErrorCode.fromWire("NOPE"))
        assertEquals(ApiErrorCode.UNKNOWN, ApiErrorCode.fromWire(null))
        assertEquals(ApiErrorCode.UNKNOWN, ApiErrorCode.fromWire("UNKNOWN"))
    }
}
