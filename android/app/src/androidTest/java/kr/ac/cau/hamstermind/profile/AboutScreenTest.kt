package kr.ac.cau.hamstermind.profile

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.test.ext.junit.runners.AndroidJUnit4
import kr.ac.cau.hamstermind.ui.theme.HamstermindTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * The credits are the one screen whose content *is* the deliverable: #58 is a
 * promise made to the person whose drawings the game is built on. So these
 * tests assert the words, not only that the screen draws.
 */
@RunWith(AndroidJUnit4::class)
class AboutScreenTest {

    @get:Rule
    val compose = createComposeRule()

    private var back = 0
    private var instagram = 0

    private fun show(noBrowser: Boolean = false) = compose.setContent {
        HamstermindTheme {
            AboutScreen(
                onBack = { back++ },
                onOpenInstagram = { instagram++ },
                noBrowser = noBrowser,
                version = "0.1.0",
            )
        }
    }

    @Test
    fun theArtistIsNamedWithoutScrolling() {
        show()

        compose.onNodeWithTag(AboutTags.ARTIST)
            .assertIsDisplayed()
            .assertTextContains("@almarts27", substring = true)
        compose.onNodeWithTag(AboutTags.ARTIST)
            .assertTextContains("Instagram", substring = true)
    }

    @Test
    fun theGameNamesItselfAndItsVersion() {
        show()

        compose.onNodeWithTag(AboutTags.APP).assertTextContains("Hamstermind")
        compose.onNodeWithTag(AboutTags.VERSION).assertTextContains("0.1.0", substring = true)
    }

    @Test
    fun theAcademicContextIsNamed() {
        show()

        compose.onNodeWithTag(AboutTags.CONTENT)
            .performScrollToNode(hasTestTag(AboutTags.COURSE))
        compose.onNodeWithTag(AboutTags.COURSE)
            .assertTextContains("Chung-Ang", substring = true)
        compose.onNodeWithTag(AboutTags.COURSE)
            .assertTextContains("ADMD", substring = true)
    }

    @Test
    fun theAbsenceOfCommercialUseIsStated() {
        show()

        compose.onNodeWithTag(AboutTags.CONTENT)
            .performScrollToNode(hasTestTag(AboutTags.NON_COMMERCIAL))
        compose.onNodeWithTag(AboutTags.NON_COMMERCIAL)
            .assertTextContains("No commercial use", substring = true)
    }

    @Test
    fun theArtistsAccountCanBeOpened() {
        show()

        compose.onNodeWithTag(AboutTags.INSTAGRAM).performClick()

        assertEquals(1, instagram)
    }

    /**
     * A device with no browser is a demo on a bare emulator. The message is
     * only here once the attempt has failed, which is also why it is asserted
     * absent first: shown up front it would read as "this link is broken".
     */
    @Test
    fun aDeviceWithNoBrowserIsToldSoRatherThanCrashing() {
        show(noBrowser = true)

        compose.onNodeWithTag(AboutTags.NO_BROWSER).assertIsDisplayed()
    }

    @Test
    fun noBrowserMessageIsAbsentUntilALinkFails() {
        show()

        compose.onNodeWithTag(AboutTags.NO_BROWSER).assertDoesNotExist()
    }

    @Test
    fun backLeavesTheScreen() {
        show()

        compose.onNodeWithTag(AboutTags.BACK).performClick()

        assertEquals(1, back)
    }
}
