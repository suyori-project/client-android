package io.suyori.core

import java.nio.ByteBuffer
import java.security.SecureRandom
import java.time.Instant
import java.util.UUID

/** RFC 9562 UUIDv7 generator for monotonic client idempotency keys. */
object UuidV7 {
    private val random = SecureRandom()

    fun generate(now: Instant = Instant.now()): String {
        val millis = now.toEpochMilli()
        val randBytes = ByteArray(10)
        random.nextBytes(randBytes)

        val buf = ByteBuffer.allocate(16)
        buf.put(((millis ushr 40) and 0xFF).toByte())
        buf.put(((millis ushr 32) and 0xFF).toByte())
        buf.put(((millis ushr 24) and 0xFF).toByte())
        buf.put(((millis ushr 16) and 0xFF).toByte())
        buf.put(((millis ushr 8) and 0xFF).toByte())
        buf.put((millis and 0xFF).toByte())

        // Version 7 (0111xxxx)
        buf.put(((randBytes[0].toInt() and 0x0F) or 0x70).toByte())
        buf.put(randBytes[1])
        // Variant 2 (10xxxxxx)
        buf.put(((randBytes[2].toInt() and 0x3F) or 0x80).toByte())
        for (i in 3 until 10) {
            buf.put(randBytes[i])
        }

        buf.flip()
        val msb = buf.long
        val lsb = buf.long
        return UUID(msb, lsb).toString()
    }
}
