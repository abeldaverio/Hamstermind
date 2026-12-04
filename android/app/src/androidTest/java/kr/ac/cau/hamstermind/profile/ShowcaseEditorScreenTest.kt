package kr.ac.cau.hamstermind.profile

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import androidx.test.ext.junit.runners.AndroidJUnit4
import kr.ac.cau.hamstermind.net.dto.HamsterDto
import kr.ac.cau.hamstermind.net.dto.Rarity
import kr.ac.cau.hamstermind.ui.theme.HamstermindTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ShowcaseEditorScreenTest {

    @get:Rule
    val compose = createComposeRule()

    private var pickerOpenedFor: Int? = null
    private var clearedPosition: Int? = null
    private var picked: String? = null
    private var saves = 0
    private var title: String? = null

    private fun card(i: Int, rarity: Rarity = Rarity.COMMON, name: String = "Hamster $i") = HamsterDto(
        id = "card-$i",
        name = name,
        description = "d",
        artist = "@almarts27",
        imageUrl = "",
        sourceUrl = "https://www.instagram.com/p/$i/",
        rarity = rarity,
        likes = null,
        tags = emptyList(),
    )

    private val owned = listOf(
        card(1, name = "Sleepy hamster"),
        card(2, Rarity.RARE, name = "Angry hamster"),
        card(3, Rarity.LEGENDARY, name = "Golden hamster"),
    )

    private fun show(state: ShowcaseEditorUiState) = compose.setContent {
        HamstermindTheme {
            ShowcaseEditorScreen(
                state = state,
                onBack = {},
                onTitleChange = { title = it },
                onOpenPicker = { pickerOpenedFor = it },
                onClearSlot = { clearedPosition = it },
                onClosePicker = {},
                onPickerQuery = {},
                onPickerRarity = {},
                onPick = { picked = it.id },
                onSave = { saves++ },
                onRetryLoad = {},
                onDismissSaveError = {},
            )
        }
    }

    private fun editing(
        slots: Map<Int, HamsterDto> = emptyMap(),
        title: String = "",
        saving: Boolean = false,
        saveError: SaveError? = null,
        savedScore: Int? = null,
        picking: Int? = null,
        filters: PickerFilters = PickerFilters(),
    ) = ShowcaseEditorUiState(
        loading = false,
        title = title,
        slots = slots,
        owned = owned,
        picking = picking,
        pickerFilters = filters,
        saving = saving,
        saveError = saveError,
        savedScore = savedScore,
    )

    // ── the grid ────────────────────────────────────────────────────────────

    @Test
    fun thereAreNineCellsNumberedOneToNine() {
        show(editing())
        (1..9).forEach { compose.onNodeWithTag(ShowcaseTags.slot(it)).assertExists() }
        compose.onNodeWithTag(ShowcaseTags.slot(10)).assertDoesNotExist()
    }

    @Test
    fun anEmptyCellInvitesAPick() {
        show(editing())
        compose.onNodeWithTag(ShowcaseTags.slot(3)).assertTextEquals("+")
    }

    @Test
    fun tappingACellOpensThePickerForThatPosition() {
        show(editing())
        compose.onNodeWithTag(ShowcaseTags.slot(8)).performClick()
        assertEquals(8, pickerOpenedFor)
    }

    @Test
    fun aFilledCellOffersToEmptyItself() {
        show(editing(slots = mapOf(4 to card(1))))

        compose.onNodeWithTag(ShowcaseTags.clear(4)).performClick()
        assertEquals(4, clearedPosition)
        // An empty cell has nothing to remove.
        compose.onNodeWithTag(ShowcaseTags.clear(5)).assertDoesNotExist()
    }

    // ── title and score ─────────────────────────────────────────────────────

    @Test
    fun theTitleCounterShowsTheContractsLimit() {
        show(editing(title = "My best"))
        compose.onNodeWithTag(ShowcaseTags.TITLE_COUNTER).assertTextEquals("7 / 128")
    }

    @Test
    fun typingATitleIsReported() {
        show(editing())
        compose.onNodeWithTag(ShowcaseTags.TITLE_FIELD).performTextReplacement("Legendaries only")
        assertEquals("Legendaries only", title)
    }

    @Test
    fun theScoreLineShowsWhatTheSaveWouldProduce() {
        // one legendary (30) and one rare (3)
        show(editing(slots = mapOf(1 to card(3, Rarity.LEGENDARY), 2 to card(2, Rarity.RARE))))

        compose.onNodeWithTag(ShowcaseTags.SCORE).assertTextContains("33", substring = true)
        compose.onNodeWithTag(ShowcaseTags.SCORE).assertTextContains("270", substring = true)
        compose.onNodeWithTag(ShowcaseTags.SCORE).assertTextContains("2", substring = true)
    }

    @Test
    fun anEmptyGridScoresZero() {
        show(editing())
        compose.onNodeWithTag(ShowcaseTags.SCORE).assertTextContains("0 / 270", substring = true)
    }

    // ── saving ──────────────────────────────────────────────────────────────

    @Test
    fun saveIsDisabledWhileTheRequestIsInFlight() {
        show(editing(saving = true))
        compose.onNodeWithTag(ShowcaseTags.SAVE).assertIsNotEnabled()
    }

    @Test
    fun saveIsOfferedWhenNothingIsInFlight() {
        show(editing())
        compose.onNodeWithTag(ShowcaseTags.SAVE).assertIsEnabled()
        compose.onNodeWithTag(ShowcaseTags.SAVE).performClick()
        assertEquals(1, saves)
    }

    @Test
    fun theServersScoreIsReportedAfterASave() {
        show(editing(savedScore = 94))
        compose.onNodeWithTag(ShowcaseTags.SAVED).assertTextContains("94", substring = true)
    }

    /**
     * "Saved." and "Could not reach the server." must never share the page:
     * the first would be describing the save before last.
     */
    @Test
    fun aFailedSaveTakesDownTheEarlierSuccessLine() {
        show(editing(savedScore = 94, saveError = SaveError.ServerUnreachable))

        compose.onNodeWithTag(ShowcaseTags.ERROR).assertIsDisplayed()
        compose.onNodeWithTag(ShowcaseTags.SAVED).assertDoesNotExist()
    }

    /** Likewise once the player has moved a card: that score is about a grid that is gone. */
    @Test
    fun editingAfterASaveTakesDownTheScoreLine() {
        val saved = mapOf(1 to card(1))
        show(
            ShowcaseEditorUiState(
                loading = false, owned = owned, savedScore = 1,
                slots = saved + (2 to card(2, Rarity.RARE)),
                baselineSlots = saved,
            ),
        )

        compose.onNodeWithTag(ShowcaseTags.SAVED).assertDoesNotExist()
    }

    /** The failure the ticket calls out: nine cards must survive a lost network. */
    @Test
    fun aFailedSaveShowsAMessageAndLeavesEveryCardInPlace() {
        show(
            editing(
                slots = (1..9).associateWith { card(it % 3 + 1) },
                saveError = SaveError.ServerUnreachable,
            ),
        )

        compose.onNodeWithTag(ShowcaseTags.ERROR).assertIsDisplayed()
        (1..9).forEach { compose.onNodeWithTag(ShowcaseTags.clear(it)).assertExists() }
    }

    @Test
    fun aRefusedCardHasItsOwnWording() {
        show(editing(saveError = SaveError.CardNotOwned))
        compose.onNodeWithText("One of these cards is not in your collection any more.").assertIsDisplayed()
    }

    // ── the picker ──────────────────────────────────────────────────────────

    @Test
    fun thePickerOffersTheOwnedCardsAndNamesTheSlot() {
        show(editing(picking = 6))

        compose.onNodeWithTag(PickerTags.DIALOG).assertIsDisplayed()
        compose.onNodeWithText("Pick a card for slot 6").assertIsDisplayed()
        owned.forEach { compose.onNodeWithText(it.name).assertExists() }
        compose.onNodeWithTag(PickerTags.COUNT).assertTextEquals("3 cards")
    }

    @Test
    fun thePickerIsAbsentUntilACellIsTapped() {
        show(editing())
        compose.onNodeWithTag(PickerTags.DIALOG).assertDoesNotExist()
    }

    @Test
    fun pickingACardReportsIt() {
        show(editing(picking = 2))
        compose.onNodeWithText("Angry hamster").performClick()
        assertEquals("card-2", picked)
    }

    /** Moving a placed card is only fair if the player can see where it is. */
    @Test
    fun aCardAlreadyPlacedSaysWhichSlotItIsOn() {
        show(editing(slots = mapOf(5 to owned[2]), picking = 1))

        compose.onNodeWithTag(PickerTags.placed("card-3")).assertTextEquals("On slot 5")
        compose.onNodeWithTag(PickerTags.placed("card-1")).assertDoesNotExist()
    }

    @Test
    fun searchNarrowsToTheMatchingNames() {
        show(editing(picking = 1, filters = PickerFilters(query = "golden")))

        compose.onNodeWithText("Golden hamster").assertExists()
        compose.onNodeWithText("Sleepy hamster").assertDoesNotExist()
        compose.onNodeWithTag(PickerTags.COUNT).assertTextEquals("1 cards")
    }

    @Test
    fun theRarityChipNarrowsTheSameWay() {
        show(editing(picking = 1, filters = PickerFilters(rarity = Rarity.LEGENDARY)))

        compose.onNodeWithText("Golden hamster").assertExists()
        compose.onNodeWithText("Angry hamster").assertDoesNotExist()
    }

    @Test
    fun aSearchThatMatchesNothingSaysSo() {
        show(editing(picking = 1, filters = PickerFilters(query = "capybara")))
        compose.onNodeWithTag(PickerTags.EMPTY).assertTextEquals("No card of yours matches this search")
    }

    @Test
    fun aPlayerWhoOwnsNothingIsToldThatRatherThanShownAnEmptySearch() {
        show(
            ShowcaseEditorUiState(loading = false, owned = emptyList(), picking = 1),
        )
        compose.onNodeWithTag(PickerTags.EMPTY).assertTextEquals("You do not own any card yet")
    }
}
