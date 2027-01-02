package com.amuseic.app.crash

/**
 * Minimal ISO/IEC 18004 QR Code encoder (Byte mode, ECC Level L, Versions 1..5).
 * Covers URLs up to 106 UTF-8 bytes without external dependencies.
 */
internal object QrCodeEncoder {
    class Matrix(val size: Int, val modules: BooleanArray) {
        operator fun get(x: Int, y: Int): Boolean = modules[y * size + x]
    }

    private data class VersionSpec(
        val version: Int,
        val size: Int,
        val dataCodewords: Int,
        val ecCodewords: Int,
        val alignmentCenter: Int, // -1 for Version 1
    )

    // Single-block ECC-L specifications for Versions 1..5.
    private val SPECS = arrayOf(
        VersionSpec(version = 1, size = 21, dataCodewords = 19, ecCodewords = 7, alignmentCenter = -1),
        VersionSpec(version = 2, size = 25, dataCodewords = 34, ecCodewords = 10, alignmentCenter = 18),
        VersionSpec(version = 3, size = 29, dataCodewords = 55, ecCodewords = 15, alignmentCenter = 22),
        VersionSpec(version = 4, size = 33, dataCodewords = 80, ecCodewords = 20, alignmentCenter = 26),
        VersionSpec(version = 5, size = 37, dataCodewords = 108, ecCodewords = 26, alignmentCenter = 30),
    )

    fun encode(text: String): Matrix? {
        val bytes = text.toByteArray(Charsets.UTF_8)
        // Byte mode header: 4-bit mode (0100) + 8-bit length + payload + up to 4-bit terminator.
        val spec = SPECS.firstOrNull { bytes.size <= it.dataCodewords - 2 } ?: return null

        val data = buildDataCodewords(bytes, spec.dataCodewords)
        val ec = reedSolomon(data, spec.ecCodewords)
        val codewords = ByteArray(data.size + ec.size)
        data.copyInto(codewords, 0)
        ec.copyInto(codewords, data.size)

        val size = spec.size
        val isFunction = BooleanArray(size * size)
        val baseModules = BooleanArray(size * size)
        drawFunctionPatterns(spec, baseModules, isFunction)
        placeCodewords(size, codewords, baseModules, isFunction)

        var bestMask = 0
        var bestPenalty = Int.MAX_VALUE
        var bestModules = baseModules
        for (mask in 0..7) {
            val candidate = baseModules.copyOf()
            applyMask(size, mask, candidate, isFunction)
            drawFormatBits(size, mask, candidate)
            val penalty = computePenalty(size, candidate)
            if (penalty < bestPenalty) {
                bestPenalty = penalty
                bestMask = mask
                bestModules = candidate
            }
        }
        drawFormatBits(size, bestMask, bestModules)
        return Matrix(size, bestModules)
    }

    private fun buildDataCodewords(payload: ByteArray, capacity: Int): ByteArray {
        val bits = ArrayList<Int>(capacity * 8)
        fun appendBits(value: Int, count: Int) {
            for (i in count - 1 downTo 0) {
                bits.add((value ushr i) and 1)
            }
        }
        appendBits(0b0100, 4) // Byte mode
        appendBits(payload.size, 8)
        for (b in payload) {
            appendBits(b.toInt() and 0xFF, 8)
        }
        val maxBits = capacity * 8
        val terminator = minOf(4, maxBits - bits.size)
        repeat(terminator) { bits.add(0) }
        while (bits.size % 8 != 0) bits.add(0)

        val out = ByteArray(capacity)
        val byteCount = bits.size / 8
        for (i in 0 until byteCount) {
            var v = 0
            for (b in 0 until 8) {
                v = (v shl 1) or bits[i * 8 + b]
            }
            out[i] = v.toByte()
        }
        var padIndex = 0
        for (i in byteCount until capacity) {
            out[i] = if (padIndex++ % 2 == 0) 0xEC.toByte() else 0x11.toByte()
        }
        return out
    }

    private fun reedSolomon(data: ByteArray, ecCount: Int): ByteArray {
        val gen = ByteArray(ecCount)
        gen[ecCount - 1] = 1
        var root = 1
        for (i in 0 until ecCount) {
            for (j in 0 until ecCount) {
                var v = gfMul(gen[j].toInt() and 0xFF, root)
                if (j + 1 < ecCount) {
                    v = v xor (gen[j + 1].toInt() and 0xFF)
                }
                gen[j] = v.toByte()
            }
            root = gfMul(root, 0x02)
        }
        val rem = ByteArray(ecCount)
        for (b in data) {
            val factor = (b.toInt() and 0xFF) xor (rem[0].toInt() and 0xFF)
            System.arraycopy(rem, 1, rem, 0, ecCount - 1)
            rem[ecCount - 1] = 0
            for (j in 0 until ecCount) {
                rem[j] = ((rem[j].toInt() and 0xFF) xor gfMul(gen[j].toInt() and 0xFF, factor)).toByte()
            }
        }
        return rem
    }

    private fun gfMul(a: Int, b: Int): Int {
        var x = a
        var y = b
        var res = 0
        repeat(8) {
            if ((y and 1) != 0) res = res xor x
            val carry = (x and 0x80) != 0
            x = (x shl 1) and 0xFF
            if (carry) x = x xor 0x1D // Primitive polynomial x^8 + x^4 + x^3 + x^2 + 1 (0x11D)
            y = y ushr 1
        }
        return res
    }

    private fun drawFunctionPatterns(spec: VersionSpec, modules: BooleanArray, isFunction: BooleanArray) {
        val size = spec.size
        fun setFunc(x: Int, y: Int, dark: Boolean) {
            if (x in 0 until size && y in 0 until size) {
                val idx = y * size + x
                modules[idx] = dark
                isFunction[idx] = true
            }
        }

        // Timing patterns
        for (i in 0 until size) {
            setFunc(6, i, i % 2 == 0)
            setFunc(i, 6, i % 2 == 0)
        }

        // Finder patterns + 1-module white separator
        fun drawFinder(cx: Int, cy: Int) {
            for (dy in -4..4) {
                for (dx in -4..4) {
                    val dist = maxOf(kotlin.math.abs(dx), kotlin.math.abs(dy))
                    setFunc(cx + dx, cy + dy, dist != 2 && dist != 4)
                }
            }
        }
        drawFinder(3, 3)
        drawFinder(size - 4, 3)
        drawFinder(3, size - 4)

        // Alignment pattern (Versions 2..5 have a single alignment pattern at (c, c))
        if (spec.alignmentCenter > 0) {
            val c = spec.alignmentCenter
            for (dy in -2..2) {
                for (dx in -2..2) {
                    val dist = maxOf(kotlin.math.abs(dx), kotlin.math.abs(dy))
                    setFunc(c + dx, c + dy, dist != 1)
                }
            }
        }

        // Reserve format info areas and fixed dark module
        for (i in 0..8) {
            if (i != 6) {
                setFunc(8, i, false)
                setFunc(i, 8, false)
            }
        }
        for (i in 0 until 8) {
            setFunc(size - 1 - i, 8, false)
        }
        for (i in 0 until 7) {
            setFunc(8, size - 1 - i, false)
        }
        setFunc(8, size - 8, true)
    }

    private fun placeCodewords(size: Int, codewords: ByteArray, modules: BooleanArray, isFunction: BooleanArray) {
        var bitIdx = 0
        val totalBits = codewords.size * 8
        var right = size - 1
        while (right >= 1) {
            if (right == 6) right = 5
            for (vert in 0 until size) {
                val upward = ((right + 1) and 2) == 0
                val y = if (upward) size - 1 - vert else vert
                for (j in 0..1) {
                    val x = right - j
                    val idx = y * size + x
                    if (!isFunction[idx]) {
                        val dark = if (bitIdx < totalBits) {
                            ((codewords[bitIdx ushr 3].toInt() ushr (7 - (bitIdx and 7))) and 1) != 0
                        } else {
                            false
                        }
                        modules[idx] = dark
                        bitIdx++
                    }
                }
            }
            right -= 2
        }
    }

    private fun applyMask(size: Int, mask: Int, modules: BooleanArray, isFunction: BooleanArray) {
        for (y in 0 until size) {
            for (x in 0 until size) {
                val idx = y * size + x
                if (isFunction[idx]) continue
                val invert = when (mask) {
                    0 -> (x + y) % 2 == 0
                    1 -> y % 2 == 0
                    2 -> x % 3 == 0
                    3 -> (x + y) % 3 == 0
                    4 -> (y / 2 + x / 3) % 2 == 0
                    5 -> (x * y) % 2 + (x * y) % 3 == 0
                    6 -> ((x * y) % 2 + (x * y) % 3) % 2 == 0
                    7 -> ((x + y) % 2 + (x * y) % 3) % 2 == 0
                    else -> false
                }
                if (invert) modules[idx] = !modules[idx]
            }
        }
    }

    private fun drawFormatBits(size: Int, mask: Int, modules: BooleanArray) {
        // ECC Level L format indicator is 0b01.
        val data = (0b01 shl 3) or mask
        var rem = data
        repeat(10) {
            rem = (rem shl 1) xor ((rem ushr 9) * 0x537)
        }
        val bits = ((data shl 10) or rem) xor 0x5412

        fun bit(i: Int): Boolean = ((bits ushr i) and 1) != 0

        for (i in 0..5) modules[i * size + 8] = bit(i)
        modules[7 * size + 8] = bit(6)
        modules[8 * size + 8] = bit(7)
        modules[8 * size + 7] = bit(8)
        for (i in 9..14) modules[8 * size + (14 - i)] = bit(i)

        for (i in 0..7) modules[8 * size + (size - 1 - i)] = bit(i)
        for (i in 8..14) modules[(size - 15 + i) * size + 8] = bit(i)
        modules[(size - 8) * size + 8] = true
    }

    private fun computePenalty(size: Int, modules: BooleanArray): Int {
        var penalty = 0
        // Rule 1: 5+ consecutive same-color modules in row/col
        for (y in 0 until size) {
            var runColor = modules[y * size]
            var runLen = 1
            for (x in 1 until size) {
                val c = modules[y * size + x]
                if (c == runColor) {
                    runLen++
                } else {
                    if (runLen >= 5) penalty += 3 + (runLen - 5)
                    runColor = c
                    runLen = 1
                }
            }
            if (runLen >= 5) penalty += 3 + (runLen - 5)
        }
        for (x in 0 until size) {
            var runColor = modules[x]
            var runLen = 1
            for (y in 1 until size) {
                val c = modules[y * size + x]
                if (c == runColor) {
                    runLen++
                } else {
                    if (runLen >= 5) penalty += 3 + (runLen - 5)
                    runColor = c
                    runLen = 1
                }
            }
            if (runLen >= 5) penalty += 3 + (runLen - 5)
        }
        // Rule 2: 2x2 same-color blocks
        for (y in 0 until size - 1) {
            for (x in 0 until size - 1) {
                val c = modules[y * size + x]
                if (c == modules[y * size + x + 1] &&
                    c == modules[(y + 1) * size + x] &&
                    c == modules[(y + 1) * size + x + 1]
                ) {
                    penalty += 3
                }
            }
        }
        return penalty
    }
}
