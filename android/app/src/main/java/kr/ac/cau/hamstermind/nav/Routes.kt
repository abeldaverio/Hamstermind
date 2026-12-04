package kr.ac.cau.hamstermind.nav

import kotlinx.serialization.Serializable

// Type-safe Navigation Compose destinations: objects rather than strings, so a
// typo is a compile error instead of a crash on navigate().

@Serializable
data object LoginRoute

@Serializable
data object RegisterRoute

/** The logged-in landing screen: the booster screen (#38). */
@Serializable
data object HomeRoute

/**
 * Account settings (#67). Reached from the booster screen until C's profile
 * screen (#55) exists; the ticket wants it under the profile, so the profile
 * only has to `navigate(SettingsRoute)` too.
 */
@Serializable
data object SettingsRoute

/**
 * The inventory (#47): the collection and the catalogue. Reached from the
 * booster screen for now, the same way [SettingsRoute] is, because the profile
 * (#55) that is meant to hold both entry points does not exist yet.
 */
@Serializable
data object InventoryRoute

/**
 * One card's page (#49). The id is the only argument: the screen re-reads the
 * card and the collection itself, so it behaves the same whether it was opened
 * from the collection grid, the catalogue, a pack reveal or a deep link.
 */
@Serializable
data class HamsterDetailRoute(val hamsterId: String)

/**
 * The 3x3 showcase editor (#56). Reached from the booster screen for the same
 * reason as [InventoryRoute]: the profile (#55) that is meant to hold this
 * entry point is not written yet. It takes no argument — the editor reads the
 * current showcase itself.
 */
@Serializable
data object ShowcaseEditorRoute
