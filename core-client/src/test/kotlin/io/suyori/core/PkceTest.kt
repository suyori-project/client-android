package io.suyori.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

class PkceTest {
    @Test
    fun matchesRfc7636AppendixBVector() {
        // RFC 7636 Appendix B:
        // verifier: dBjftJeZ4CVP-mB92K27uhbUJU1p1r_wW1gFWFOEjXk
        // S256 challenge: E9Melhoa2OwvFrEMTJguCHaoeK1t8URWbuGJSstw-cM
        val pair = PkcePair.fromVerifier("dBjftJeZ4CVP-mB92K27uhbUJU1p1r_wW1gFWFOEjXk")
        assertEquals("S256", pair.method)
        assertEquals("E9Melhoa2OwvFrEMTJguCHaoeK1t8URWbuGJSstw-cM", pair.codeChallenge)
    }

    @Test
    fun generateProducesUniquePairsAndRedactsVerifierInToString() {
        val a = PkcePair.generate()
        val b = PkcePair.generate()
        assertEquals(43, a.codeVerifier.length)
        assertEquals(43, a.codeChallenge.length)
        assertNotEquals(a.codeVerifier, b.codeVerifier)
        assertNotEquals(a.codeChallenge, b.codeChallenge)

        val repr = a.toString()
        assertTrue(repr.contains("[REDACTED]"))
        assertFalse(repr.contains(a.codeVerifier))
        assertTrue(repr.contains(a.codeChallenge))
    }

    @Test
    fun rejectsOutOfBoundsAndInvalidCharacters() {
        assertFailsWith<IllegalArgumentException> { PkcePair.fromVerifier("too-short") }
        assertFailsWith<IllegalArgumentException> { PkcePair.fromVerifier("a".repeat(129)) }
        assertFailsWith<IllegalArgumentException> { PkcePair.fromVerifier("a".repeat(42) + "!") }
    }
}
