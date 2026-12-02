package kr.ac.cau.hamstermind.net.dto

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** GET /me/collection. */
@Serializable
data class CollectionDto(
    val items: List<CollectionItemDto>,
    @SerialName("total_owned") val totalOwned: Int,
    @SerialName("total_cards") val totalCards: Int,
)

@Serializable
data class CollectionItemDto(
    val hamster: HamsterDto,
    /** Copies owned, always >= 1. Duplicates have no use in the game. */
    val amount: Int,
    /** ISO 8601 UTC, e.g. `2026-11-26T08:00:00Z`. `java.time.Instant.parse()` reads it. */
    @SerialName("first_obtained_at") val firstObtainedAt: String,
)

/** The `sort` query parameter of GET /me/collection. */
enum class CollectionSort(private val wire: String) {
    NAME("name"),
    RARITY("rarity"),
    OBTAINED("obtained");

    /** Retrofit writes @Query values with toString(). */
    override fun toString(): String = wire
}
