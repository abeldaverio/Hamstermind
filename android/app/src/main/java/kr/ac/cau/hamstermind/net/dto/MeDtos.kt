package kr.ac.cau.hamstermind.net.dto

import kotlinx.serialization.KSerializer
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.descriptors.buildClassSerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder
import kotlinx.serialization.json.JsonEncoder
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/** GET /me, and the 200 of PATCH /me. */
@Serializable
data class MeDto(
    val id: String,
    val pseudo: String,
    val email: String,
    @SerialName("pack_credit") val packCredit: Int,
    /** 0 when the 10-credit cap is reached: there is nothing to count down to. */
    @SerialName("next_pack_in_seconds") val nextPackInSeconds: Int,
    @SerialName("showcase_title") val showcaseTitle: String?,
    val completion: CompletionDto,
)

@Serializable
data class CompletionDto(
    val owned: Int,
    val total: Int,
    /** Already rounded to one decimal by the server. */
    val percent: Double,
    @SerialName("by_rarity") val byRarity: ByRarityDto,
)

/** Always all four keys, even at zero (the server guarantees it). */
@Serializable
data class ByRarityDto(
    val common: RarityProgressDto,
    val rare: RarityProgressDto,
    @SerialName("ultra-rare") val ultraRare: RarityProgressDto,
    val legendary: RarityProgressDto,
)

@Serializable
data class RarityProgressDto(
    val owned: Int,
    val total: Int,
)

/**
 * The contract names the four rarities as object keys, so the DTO names them
 * as fields; this is the one place that turns a [Rarity] back into the
 * matching one. Every screen that breaks completion down by rarity goes
 * through it, so none of them has to spell `ultra-rare` and discover at
 * runtime that `ultraRare` reads `null`.
 */
fun ByRarityDto.progressOf(rarity: Rarity): RarityProgressDto = when (rarity) {
    Rarity.COMMON -> common
    Rarity.RARE -> rare
    Rarity.ULTRA_RARE -> ultraRare
    Rarity.LEGENDARY -> legendary
}

/** DELETE /me: the password is asked again, a token alone cannot delete the account. */
@Serializable
data class DeleteMeRequest(
    val password: String,
)

/**
 * PATCH /me. Every field is optional and a `null` one is **left out of the
 * JSON**, i.e. left unchanged on the server. At least one must be set, and
 * [newPassword] requires [currentPassword] (the server answers 422 otherwise).
 *
 * `showcase_title` needs three states — unchanged, set, cleared — which a
 * plain `String?` cannot express, hence [TitleUpdate].
 */
@Serializable(with = PatchMeRequest.Serializer::class)
data class PatchMeRequest(
    val pseudo: String? = null,
    val email: String? = null,
    val showcaseTitle: TitleUpdate? = null,
    val currentPassword: String? = null,
    val newPassword: String? = null,
) {
    sealed interface TitleUpdate {
        data class Set(val title: String) : TitleUpdate
        data object Clear : TitleUpdate
    }

    /** Hand-written because of the three-state title. Request-only: never decoded. */
    internal object Serializer : KSerializer<PatchMeRequest> {
        override val descriptor: SerialDescriptor =
            buildClassSerialDescriptor("kr.ac.cau.hamstermind.net.dto.PatchMeRequest")

        override fun serialize(encoder: Encoder, value: PatchMeRequest) {
            val json = encoder as? JsonEncoder
                ?: throw SerializationException("PatchMeRequest can only be written as JSON")
            json.encodeJsonElement(
                buildJsonObject {
                    value.pseudo?.let { put("pseudo", it) }
                    value.email?.let { put("email", it) }
                    when (val title = value.showcaseTitle) {
                        null -> Unit
                        is TitleUpdate.Set -> put("showcase_title", title.title)
                        TitleUpdate.Clear -> put("showcase_title", JsonNull)
                    }
                    value.currentPassword?.let { put("current_password", it) }
                    value.newPassword?.let { put("new_password", it) }
                },
            )
        }

        override fun deserialize(decoder: Decoder): PatchMeRequest =
            throw SerializationException("PatchMeRequest is a request body, it is never received")
    }
}
