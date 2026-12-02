package kr.ac.cau.hamstermind.net.dto

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** POST /me/packs/open. */
@Serializable
data class PackOpeningDto(
    @SerialName("pack_opening_id") val packOpeningId: String,
    /** ISO 8601 UTC. */
    @SerialName("opened_at") val openedAt: String,
    /** Always exactly 5. Duplicates are possible within one pack. */
    val cards: List<PackCardDto>,
    @SerialName("pack_credit_left") val packCreditLeft: Int,
    @SerialName("next_pack_in_seconds") val nextPackInSeconds: Int,
)

@Serializable
data class PackCardDto(
    val hamster: HamsterDto,
    /** The player did not own this card before this draw. */
    @SerialName("was_new") val wasNew: Boolean,
)
