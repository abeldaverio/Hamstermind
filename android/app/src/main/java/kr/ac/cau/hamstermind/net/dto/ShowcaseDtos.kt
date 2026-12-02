package kr.ac.cau.hamstermind.net.dto

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** PUT /me/showcase response, and part of the public profile. */
@Serializable
data class ShowcaseDto(
    val title: String?,
    /** At most 9, sorted by ascending position. A missing position is an empty slot. */
    val slots: List<ShowcaseSlotDto>,
    val score: Int,
)

@Serializable
data class ShowcaseSlotDto(
    /** 1..9. */
    val position: Int,
    val hamster: HamsterDto,
)

/**
 * PUT /me/showcase: the WHOLE showcase, replacing the previous one. A position
 * absent from [slots] becomes empty. [title] has no default on purpose: the
 * server requires the key, `null` included.
 */
@Serializable
data class ShowcasePutRequest(
    val title: String?,
    val slots: List<ShowcaseSlotInput>,
)

@Serializable
data class ShowcaseSlotInput(
    val position: Int,
    @SerialName("hamster_id") val hamsterId: String,
)

/** GET /users/{pseudo}. Public, no token. */
@Serializable
data class PublicProfileDto(
    val pseudo: String,
    /** ISO 8601 UTC. */
    @SerialName("created_at") val createdAt: String,
    @SerialName("completion_percent") val completionPercent: Double,
    val showcase: ShowcaseDto,
)
