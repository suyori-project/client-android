package io.suyori.android.ui.auth

import kotlin.math.ceil

/**
 * Pure Kotlin QR Code matrix generator (Byte mode, ECC Level L, Versions 1..6, up to 134 UTF-8 bytes).
 * Zero network calls and zero extra runtime dependencies.
 */
object QrMatrix {
    private data class VersionSpec(
        val version: Int,
        val size: Int,
        val dataCodewords: Int,
        val ecCodewordsPerBlock: Int,
        val blockCount: Int,
        val alignment: IntArray,
    )

    private val specs = listOf(
        VersionSpec(1, 21, 19, 7, 1, intArrayOf()),
        VersionSpec(2, 25, 34, 10, 1, intArrayOf(6, 18)),
        VersionSpec(3, 29, 55, 15, 1, intArrayOf(6, 22)),
        VersionSpec(4, 33, 80, 20, 1, intArrayOf(6, 26)),
        VersionSpec(5, 37, 108, 26, 1, intArrayOf(6, 30)),
        VersionSpec(6, 41, 136, 18, 2, intArrayOf(6, 34)),
    )

    private val gfExp = IntArray(512)
    private val gfLog = IntArray(256)

    init {
        var x = 1
        for (i in 0 until 255) {
            gfExp[i] = x
            gfLog[x] = i
            x = x shl 1
            if (x and 0x100 != 0) x = x xor 0x11d
        }
        for (i in 255 until 512) gfExp[i] = gfExp[i - 255]
    }

    /** Encode [text] as a square boolean matrix (true = dark module). Returns null if too long. */
    fun encode(text: String): Array<BooleanArray>? {
        val bytes = text.toByteArray(Charsets.UTF_8)
        val spec = specs.firstOrNull { bytes.size + 2 <= it.dataCodewords } ?: return null
        val data = encodeDataCodewords(bytes, spec.dataCodewords)
        val interleaved = interleaveBlocks(data, spec.blockCount, spec.ecCodewordsPerBlock)
        val stream = buildBitStream(interleaved)
        return buildMatrix(spec, stream)
    }

    internal fun interleaveBlocks(data: IntArray, blockCount: Int, ecPerBlock: Int): IntArray {
        val blockSize = data.size / blockCount
        val dataBlocks = Array(blockCount) { b -> data.copyOfRange(b * blockSize, (b + 1) * blockSize) }
        val ecBlocks = Array(blockCount) { b -> reedSolomon(dataBlocks[b], ecPerBlock) }
        val out = IntArray(data.size + blockCount * ecPerBlock)
        var idx = 0
        for (i in 0 until blockSize) {
            for (b in 0 until blockCount) out[idx++] = dataBlocks[b][i]
        }
        for (i in 0 until ecPerBlock) {
            for (b in 0 until blockCount) out[idx++] = ecBlocks[b][i]
        }
        return out
    }

    private fun encodeDataCodewords(bytes: ByteArray, capacity: Int): IntArray {
        val bits = ArrayList<Boolean>(capacity * 8)
        fun append(value: Int, count: Int) {
            for (i in count - 1 downTo 0) bits.add(((value shr i) and 1) == 1)
        }
        append(0b0100, 4) // Byte mode
        append(bytes.size, 8) // Valid for versions 1..9
        bytes.forEach { append(it.toInt() and 0xFF, 8) }
        val maxBits = capacity * 8
        append(0, minOf(4, maxBits - bits.size))
        while (bits.size % 8 != 0) bits.add(false)
        val pads = intArrayOf(0xEC, 0x11)
        var padIdx = 0
        while (bits.size < maxBits) {
            append(pads[padIdx % 2], 8)
            padIdx++
        }
        val codewords = IntArray(capacity)
        for (i in 0 until capacity) {
            var v = 0
            for (b in 0 until 8) {
                v = (v shl 1) or if (bits[i * 8 + b]) 1 else 0
            }
            codewords[i] = v
        }
        return codewords
    }

    private fun gfMul(a: Int, b: Int): Int = if (a == 0 || b == 0) 0 else gfExp[gfLog[a] + gfLog[b]]

    private fun generatorPoly(degree: Int): IntArray {
        var g = intArrayOf(1)
        for (i in 0 until degree) {
            val next = IntArray(g.size + 1)
            val factor = gfExp[i]
            for (j in g.indices) {
                next[j] = next[j] xor g[j]
                next[j + 1] = next[j + 1] xor gfMul(g[j], factor)
            }
            g = next
        }
        return g
    }

    private fun reedSolomon(data: IntArray, ecCount: Int): IntArray {
        val gen = generatorPoly(ecCount)
        val rem = IntArray(ecCount)
        for (byte in data) {
            val factor = byte xor rem[0]
            System.arraycopy(rem, 1, rem, 0, ecCount - 1)
            rem[ecCount - 1] = 0
            for (j in 0 until ecCount) {
                rem[j] = rem[j] xor gfMul(gen[j + 1], factor)
            }
        }
        return rem
    }

    private fun buildBitStream(codewords: IntArray): BooleanArray {
        val out = BooleanArray(codewords.size * 8)
        for (i in codewords.indices) {
            val v = codewords[i]
            for (b in 0 until 8) out[i * 8 + b] = ((v shr (7 - b)) and 1) == 1
        }
        return out
    }

    private fun buildMatrix(spec: VersionSpec, bits: BooleanArray): Array<BooleanArray> {
        val n = spec.size
        val modules = Array(n) { BooleanArray(n) }
        val reserved = Array(n) { BooleanArray(n) }

        fun set(r: Int, c: Int, dark: Boolean, lock: Boolean = true) {
            if (r in 0 until n && c in 0 until n) {
                modules[r][c] = dark
                if (lock) reserved[r][c] = true
            }
        }

        fun drawFinder(top: Int, left: Int) {
            for (dr in -1..7) for (dc in -1..7) {
                val r = top + dr
                val c = left + dc
                if (r !in 0 until n || c !in 0 until n) continue
                val inBox = dr in 0..6 && dc in 0..6
                val border = dr == 0 || dr == 6 || dc == 0 || dc == 6
                val core = dr in 2..4 && dc in 2..4
                set(r, c, inBox && (border || core))
            }
        }

        drawFinder(0, 0)
        drawFinder(0, n - 7)
        drawFinder(n - 7, 0)

        for (i in 8 until n - 8) {
            set(6, i, i % 2 == 0)
            set(i, 6, i % 2 == 0)
        }

        for (r in spec.alignment) for (c in spec.alignment) {
            if (reserved[r][c]) continue
            for (dr in -2..2) for (dc in -2..2) {
                val dark = maxOf(kotlin.math.abs(dr), kotlin.math.abs(dc)) != 1
                set(r + dr, c + dc, dark)
            }
        }

        // Reserve format areas and dark module
        for (i in 0..8) {
            if (i != 6) {
                reserved[8][i] = true
                reserved[i][8] = true
            }
        }
        for (i in 0..7) {
            reserved[8][n - 1 - i] = true
            reserved[n - 1 - i][8] = true
        }
        set(4 * spec.version + 9, 8, true)

        // Place data bits (zigzag upward/downward right-to-left) with mask 0: (r + c) % 2 == 0
        var bitIndex = 0
        var col = n - 1
        var upward = true
        while (col > 0) {
            if (col == 6) col--
            val rows = if (upward) (n - 1 downTo 0) else (0 until n)
            for (row in rows) {
                for (offset in 0..1) {
                    val c = col - offset
                    if (!reserved[row][c]) {
                        val raw = if (bitIndex < bits.size) bits[bitIndex++] else false
                        val masked = raw xor ((row + c) % 2 == 0)
                        modules[row][c] = masked
                    }
                }
            }
            col -= 2
            upward = !upward
        }

        writeFormatBits(modules, n, formatBits(eccLevelL = 0b01, mask = 0))
        return modules
    }

    private fun formatBits(eccLevelL: Int, mask: Int): Int {
        val data = (eccLevelL shl 3) or mask
        var rem = data shl 10
        for (i in 14 downTo 10) {
            if (((rem shr i) and 1) != 0) rem = rem xor (0x537 shl (i - 10))
        }
        return ((data shl 10) or rem) xor 0x5412
    }

    private fun writeFormatBits(m: Array<BooleanArray>, n: Int, fmt: Int) {
        fun bit(i: Int) = ((fmt shr i) and 1) == 1
        for (i in 0..5) m[8][i] = bit(14 - i)
        m[8][7] = bit(8)
        m[8][8] = bit(7)
        m[7][8] = bit(6)
        for (i in 0..5) m[5 - i][8] = bit(5 - i)
        for (i in 0..7) m[8][n - 1 - i] = bit(i)
        for (i in 0..6) m[n - 1 - i][8] = bit(14 - i)
    }

    fun recommendedQuietZoneModules(): Int = ceil(2.0).toInt()
}
