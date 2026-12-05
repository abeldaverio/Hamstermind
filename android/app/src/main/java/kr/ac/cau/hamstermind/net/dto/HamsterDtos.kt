package kr.ac.cau.hamstermind.net.dto

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
enum class Rarity(private val wire: String) {
    @SerialName("common") COMMON("common"),
    @SerialName("rare") RARE("rare"),
    @SerialName("ultra-rare") ULTRA_RARE("ultra-rare"),
    @SerialName("legendary") LEGENDARY("legendary");

    /**
     * Retrofit writes a @Query value with toString(), not with the JSON
     * serializer: without this override `?rarity=ULTRA_RARE` goes out and the
     * server answers 422.
     */
    override fun toString(): String = wire
}

/** A card, as every endpoint returns it. */
@Serializable
data class HamsterDto(
    val id: String,
    val name: String,
    val description: String,
    val artist: String,
    /** Load it directly (Coil). Never through the API's OkHttpClient: see AuthInterceptor. */
    @SerialName("image_url") val imageUrl: String,
    /**
     * The original Instagram post. Non-null on all 280 cards (the column is
     * NOT NULL and the contract requires the field); nullable here so that a
     * gap in the dataset hides one action on the card sheet instead of
     * failing to parse the card at all — see `postLink`.
     */
    @SerialName("source_url") val sourceUrl: String?,
    val rarity: Rarity,
    /** Null until the dataset's like counts are fetched (issue #4): null on every card today. */
    val likes: Int?,
    /** Tags are out of scope: always empty, kept for the frozen contract. */
    val tags: List<String>,
)

/** GET /hamsters. */
@Serializable
data class HamsterListDto(
    val items: List<HamsterDto>,
    val page: Int,
    @SerialName("page_size") val pageSize: Int,
    val total: Int,
)
