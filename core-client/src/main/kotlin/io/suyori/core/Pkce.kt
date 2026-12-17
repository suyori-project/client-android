package io.suyori.core

import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64

/**
 * RFC 7636 PKCE S256 verifier and derived challenge pair.
 *
 * [toString] permanently redacts [codeVerifier] to avoid accidental secret leakage in logs.
 */
@ConsistentCopyVisibility
data class PkcePair private constructor(
    val codeVerifier: String,
    val codeChallenge: String,
    val method: String = "S256",
) {
    override fun toString(): String =
        "PkcePair(method=$method, codeVerifier=[REDACTED], codeChallenge=$codeChallenge)"

    companion object {
        private const val MIN_VERIFIER_LEN = 43
        private const val MAX_VERIFIER_LEN = 128
        private const val RANDOM_BYTES = 32

        private val secureRandom = SecureRandom()
        private val base64UrlEncoder: Base64.Encoder = Base64.getUrlEncoder().withoutPadding()

        /** Generate a fresh RFC 7636 PKCE S256 pair using 256 bits of CSPRNG entropy. */
        fun generate(): PkcePair {
            val bytes = ByteArray(RANDOM_BYTES)
            secureRandom.nextBytes(bytes)
            val verifier = base64UrlEncoder.encodeToString(bytes)
            return fromVerifier(verifier)
        }

        /** Derive an RFC 7636 S256 challenge from an explicit validated verifier string. */
        fun fromVerifier(verifier: String): PkcePair {
            require(verifier.length in MIN_VERIFIER_LEN..MAX_VERIFIER_LEN) {
                "PKCE code verifier length ${verifier.length} outside RFC 7636 bounds ($MIN_VERIFIER_LEN..$MAX_VERIFIER_LEN)"
            }
            require(verifier.all(::isRfc7636Unreserved)) {
                "PKCE code verifier contains characters outside RFC 7636 unreserved set"
            }

            val digest = MessageDigest.getInstance("SHA-256")
                .digest(verifier.toByteArray(StandardCharsets.US_ASCII))
            val challenge = base64UrlEncoder.encodeToString(digest)
            return PkcePair(
                codeVerifier = verifier,
                codeChallenge = challenge,
            )
        }

        private fun isRfc7636Unreserved(ch: Char): Boolean =
            (ch in 'A'..'Z') || (ch in 'a'..'z') || (ch in '0'..'9') || ch == '-' || ch == '.' || ch == '_' || ch == '~'
    }
}
