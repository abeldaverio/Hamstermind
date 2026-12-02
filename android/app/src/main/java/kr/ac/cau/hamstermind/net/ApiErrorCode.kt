package kr.ac.cau.hamstermind.net

/**
 * The frozen error codes of `api/src/errors.ts`, one for one, plus [UNKNOWN].
 * The table in `api/README.md` is the reference if the two ever disagree.
 *
 * Adding a code on the server is a contract change: add it here in the same
 * breath, or it arrives as [UNKNOWN].
 */
enum class ApiErrorCode {
    /** 409 — register or PATCH /me. */
    EMAIL_TAKEN,

    /** 409 — register or PATCH /me. */
    PSEUDO_TAKEN,

    /**
     * 401 — wrong login, wrong password on PATCH/DELETE /me, **or a missing,
     * expired or orphaned token** on any protected route. The server uses the
     * same code for both, so "is this a session problem" is decided by the
     * route, not by the code.
     */
    INVALID_CREDENTIALS,

    /** 409 — POST /me/packs/open with no credit. */
    NO_PACK_AVAILABLE,

    /** 422 — PUT /me/showcase. */
    CARD_NOT_OWNED,

    /** 422 — PUT /me/showcase. */
    DUPLICATE_POSITION,

    /** 422 — PUT /me/showcase: the same card in two positions. */
    DUPLICATE_CARD,

    /** 422 — the body or a parameter broke a rule of the spec. */
    VALIDATION_ERROR,

    /** 404. */
    NOT_FOUND,

    /** 500. Never thrown on purpose; the server's catch-all answers with it. */
    INTERNAL_ERROR,

    /** Not one of the above, or no readable error body at all. Never sent by the server. */
    UNKNOWN;

    companion object {
        /** Never throws: a code this build does not know becomes [UNKNOWN]. */
        fun fromWire(code: String?): ApiErrorCode =
            entries.firstOrNull { it != UNKNOWN && it.name == code } ?: UNKNOWN
    }
}
