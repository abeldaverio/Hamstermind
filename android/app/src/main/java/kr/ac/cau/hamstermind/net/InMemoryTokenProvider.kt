package kr.ac.cau.hamstermind.net

/**
 * A token kept in memory only: lost when the process dies.
 *
 * Stand-in until #28 (TokenStore on EncryptedSharedPreferences), which will
 * implement [TokenProvider] and replace this in `HamstermindApp`. Nothing
 * outside `HamstermindApp` should depend on this class.
 */
class InMemoryTokenProvider : TokenProvider {
    @Volatile
    var token: String? = null

    override fun currentToken(): String? = token
}
