package kr.ac.cau.hamstermind.ui.theme

import androidx.compose.ui.graphics.Color

// THE colour file of the app (#63). Every Color(0x...) of the UI lives here, B's
// screens and C's alike, so the two halves of the app cannot drift apart: a
// screen that needs a colour takes a Material role from
// `MaterialTheme.colorScheme`, or a rarity from `rarityColor()` (Rarity.kt).
//
// Material3 names are role-based, not hue-based: `primary` is not "the brand
// colour", it is the role the component library asks for. The hamster palette
// is warm on purpose — caramel, cream, cocoa — so the cards, which are the
// artwork, are framed by something neutral-warm rather than competing with it.

// ---- Light scheme -----------------------------------------------------------
internal val CaramelLight = Color(0xFF8B5000)
internal val OnCaramelLight = Color(0xFFFFFFFF)
internal val CaramelContainerLight = Color(0xFFFFDCBE)
internal val OnCaramelContainerLight = Color(0xFF2C1600)
internal val CocoaLight = Color(0xFF725A42)
internal val OnCocoaLight = Color(0xFFFFFFFF)
internal val CocoaContainerLight = Color(0xFFFFDCBE)
internal val OnCocoaContainerLight = Color(0xFF291806)
internal val SeedLight = Color(0xFF56633A)
internal val OnSeedLight = Color(0xFFFFFFFF)
internal val SeedContainerLight = Color(0xFFDAE9B4)
internal val OnSeedContainerLight = Color(0xFF151F00)
internal val CreamBackground = Color(0xFFFFF8F4)
internal val OnCreamBackground = Color(0xFF211A14)
internal val CreamSurfaceVariant = Color(0xFFF2DFD1)
internal val OnCreamSurfaceVariant = Color(0xFF51443A)
internal val CreamOutline = Color(0xFF837469)
internal val CreamOutlineVariant = Color(0xFFD5C3B5)
internal val CreamContainerLowest = Color(0xFFFFFFFF)
internal val CreamContainerLow = Color(0xFFFFF1E7)
internal val CreamContainer = Color(0xFFFAEBE0)
internal val CreamContainerHigh = Color(0xFFF4E5DB)
internal val CreamContainerHighest = Color(0xFFEEE0D5)

// ---- Dark scheme ------------------------------------------------------------
internal val CaramelDark = Color(0xFFFFB870)
internal val OnCaramelDark = Color(0xFF4A2800)
internal val CaramelContainerDark = Color(0xFF6A3C00)
internal val OnCaramelContainerDark = Color(0xFFFFDCBE)
internal val CocoaDark = Color(0xFFE1C1A4)
internal val OnCocoaDark = Color(0xFF402C18)
internal val CocoaContainerDark = Color(0xFF59422C)
internal val OnCocoaContainerDark = Color(0xFFFFDCBE)
internal val SeedDark = Color(0xFFBECD9A)
internal val OnSeedDark = Color(0xFF293410)
internal val SeedContainerDark = Color(0xFF3F4B24)
internal val OnSeedContainerDark = Color(0xFFDAE9B4)
internal val BurrowBackground = Color(0xFF19120C)
internal val OnBurrowBackground = Color(0xFFEFE0D5)
internal val BurrowSurfaceVariant = Color(0xFF51443A)
internal val OnBurrowSurfaceVariant = Color(0xFFD5C3B5)
internal val BurrowOutline = Color(0xFF9E8E81)
internal val BurrowOutlineVariant = Color(0xFF51443A)
internal val BurrowContainerLowest = Color(0xFF130D07)
internal val BurrowContainerLow = Color(0xFF211A14)
internal val BurrowContainer = Color(0xFF261E18)
internal val BurrowContainerHigh = Color(0xFF312822)
internal val BurrowContainerHighest = Color(0xFF3C332C)

// ---- Rarities ---------------------------------------------------------------
// Fixed across light and dark: a legendary must be the same gold on every
// screen and in every screenshot, so these do NOT follow the scheme. Read them
// through `rarityColor()` / `onRarityColor()`, never directly.
//
// Four well-separated hues — grey, blue, purple, gold — with the two top
// tiers, the pair a screenshot must never confuse, also far apart in
// lightness (purple against gold, about 3:1). Greyscale is covered by the
// frame itself: border width and glow grow with the tier (RarityVisual).
//
// Contrast (WCAG, measured): text on the badge, on-colour over colour:
//   common    #9AA3AD / #1C1B1F  6.7:1
//   rare      #2F6FE0 / #FFFFFF  4.7:1
//   ultra     #9333EA / #FFFFFF  5.4:1
//   legendary #F2B705 / #2B1D00  9.0:1
// The colours themselves are NOT legible as text on the cream background
// (gold on cream is 1.7:1), which is why a rarity is always shown as a filled
// badge and never as coloured text.
internal val RarityCommon = Color(0xFF9AA3AD)
internal val OnRarityCommon = Color(0xFF1C1B1F)
internal val RarityRare = Color(0xFF2F6FE0)
internal val OnRarityRare = Color(0xFFFFFFFF)
internal val RarityUltraRare = Color(0xFF9333EA)
internal val OnRarityUltraRare = Color(0xFFFFFFFF)
internal val RarityLegendary = Color(0xFFF2B705)
internal val OnRarityLegendary = Color(0xFF2B1D00)

// ---- Accents ----------------------------------------------------------------
/** The NEW badge of the booster reveal: loud on purpose. White on it is 5.6:1. */
internal val NewBadge = Color(0xFFC62828)
internal val OnNewBadge = Color(0xFFFFFFFF)
