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
 * The player's own profile (#55): identity, completion and showcase. The entry
 * point to [ShowcaseEditorRoute] and, as [SettingsRoute]'s own note asks, a
 * second way into the settings.
 */
@Serializable
data object ProfileRoute

/**
 * About / credits (#58): who drew the cards, the course, and the absence of
 * any commercial use. One tap from [ProfileRoute], which is what the ticket's
 * "at most two taps" asks for — and the shallowest place it could sit without
 * taking a line from the booster screen.
 */
@Serializable
data object AboutRoute

/**
 * Another player's public showcase (#57), looked up by pseudo. Reached from
 * [ProfileRoute]. It takes no argument on purpose: the pseudo is typed on the
 * screen itself, and carrying it in the route would mean a back stack entry
 * per lookup — three players compared during the presentation would be three
 * taps of Back to leave.
 */
@Serializable
data object PublicProfileRoute

/**
 * The 3x3 showcase editor (#56). Reached from [ProfileRoute], which is where
 * the showcase is displayed — editing it from anywhere else would leave the
 * player with no before-and-after. It takes no argument: the editor reads the
 * current showcase itself.
 */
@Serializable
data object ShowcaseEditorRoute
