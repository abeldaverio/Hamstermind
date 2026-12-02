package kr.ac.cau.hamstermind.nav

import kotlinx.serialization.Serializable

// Type-safe Navigation Compose destinations: objects rather than strings, so a
// typo is a compile error instead of a crash on navigate().

@Serializable
data object LoginRoute

@Serializable
data object RegisterRoute

/** The logged-in landing screen. The booster screen (#38) takes this slot. */
@Serializable
data object HomeRoute
