package kr.ac.cau.hamstermind.auth

import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import kr.ac.cau.hamstermind.HamstermindApp
import org.junit.Assert.assertEquals
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * The token across a REAL process death, in two separate runs, since every
 * `am instrument` starts a new process. Skipped in a normal test run.
 *
 * ```
 * ./gradlew installDebug installDebugAndroidTest
 * RUN=kr.ac.cau.hamstermind.test/androidx.test.runner.AndroidJUnitRunner
 * T=kr.ac.cau.hamstermind.auth.ProcessDeathTokenTest
 * adb shell am instrument -w -e processDeath write -e class $T#write $RUN
 * adb shell am force-stop kr.ac.cau.hamstermind
 * adb shell am instrument -w -e processDeath read -e class $T#read $RUN
 * ```
 *
 * Not through `connectedDebugAndroidTest`: it uninstalls the app when it
 * finishes, which wipes the data this test is about.
 */
@RunWith(AndroidJUnit4::class)
class ProcessDeathTokenTest {

    private val app = ApplicationProvider.getApplicationContext<HamstermindApp>()
    private val phase = androidx.test.platform.app.InstrumentationRegistry.getArguments()
        .getString("processDeath")

    @Test
    fun write() {
        assumeTrue(phase == "write")
        app.tokens.save(TOKEN)
    }

    @Test
    fun read() {
        assumeTrue(phase == "read")
        assertEquals(TOKEN, app.tokens.get())
        app.tokens.clear()
    }

    private companion object {
        const val TOKEN = "survives-process-death"
    }
}
