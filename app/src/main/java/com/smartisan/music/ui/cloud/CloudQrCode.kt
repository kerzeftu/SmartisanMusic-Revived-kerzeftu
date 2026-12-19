package com.smartisan.music.ui.cloud

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/** Minimal immutable QR matrix used by the login screen. */
internal class CloudQrMatrix(
    val size: Int,
    private val modules: Array<BooleanArray>,
) {
    fun isDark(x: Int, y: Int): Boolean = modules[y][x]
}

/**
 * Small pure-Kotlin QR encoder for byte-mode content at error-correction level M, versions 1-9.
 *
 * The NetEase QR login URL is short (`https://music.163.com/login?codekey=...`), so versions up to 9 are more
 * than enough. The encoder implements standard QR Code Model 2 block interleaving, Reed-Solomon coding and
 * mask selection; it does not depend on any third-party QR library because the app has none.
 */
internal object CloudQrEncoder {
    private const val MaxVersion = 9

    private val EcCodewordsPerBlockM =
        intArrayOf(10, 16, 26, 18, 24, 16, 18, 22, 22, 26)

    private val NumBlocksM = intArrayOf(1, 1, 1, 2, 2, 4, 4, 4, 5, 5)

    fun encode(text: String): CloudQrMatrix? {
        val payload = text.toByteArray(Charsets.UTF_8)
        var version = 1
        while (version <= MaxVersion) {
            val capacityBits = dataCapacityBits(version)
            if (payload.size <= 255 && 4 + 8 + payload.size * 8 <= capacityBits) {
                break
            }
            version++
        }
        if (version > MaxVersion) {
            return null
        }

        val dataCodewords = buildDataCodewords(version, payload)
        val allCodewords = interleaveBlocks(version, dataCodewords)

        val matrix = MatrixBuilder(version)
        matrix.drawFunctionPatterns()
        matrix.drawCodewords(allCodewords)

        var bestMask = 0
        var bestPenalty = Int.MAX_VALUE
        for (mask in 0 until 8) {
            matrix.applyMask(mask)
            matrix.drawFormatBits(mask)
            val penalty = matrix.penaltyScore()
            if (penalty < bestPenalty) {
                bestPenalty = penalty
                bestMask = mask
            }
            matrix.applyMask(mask)
        }
        matrix.applyMask(bestMask)
        matrix.drawFormatBits(bestMask)
        return matrix.toMatrix()
    }

    private fun dataCapacityBits(version: Int): Int {
        val totalCodewords = getNumRawDataModules(version) / 8
        val ecCodewords = EcCodewordsPerBlockM[version] * NumBlocksM[version]
        return (totalCodewords - ecCodewords) * 8
    }

    private fun getNumRawDataModules(version: Int): Int {
        var result = (16 * version + 128) * version + 64
        if (version >= 2) {
            val numAlign = version / 7 + 2
            result -= (25 * numAlign - 10) * numAlign - 55
            if (version >= 7) {
                result -= 36
            }
        }
        return result
    }

    private fun buildDataCodewords(version: Int, payload: ByteArray): ByteArray {
        val capacityBits = dataCapacityBits(version)
        val capacityBytes = capacityBits / 8
        val codewords = ByteArray(capacityBytes)
        var bitPosition = 0

        fun appendBits(value: Int, length: Int) {
            for (i in length - 1 downTo 0) {
                if (bitPosition < capacityBits && ((value ushr i) and 1) != 0) {
                    val index = bitPosition ushr 3
                    codewords[index] =
                        (codewords[index].toInt() or (1 shl (7 - (bitPosition and 7)))).toByte()
                }
                bitPosition++
            }
        }

        appendBits(0x4, 4)
        appendBits(payload.size, 8)
        payload.forEach { appendBits(it.toInt() and 0xFF, 8) }

        appendBits(0, min(4, capacityBits - bitPosition))
        while (bitPosition % 8 != 0) {
            appendBits(0, 1)
        }
        var padByte = 0xEC
        while (bitPosition < capacityBits) {
            appendBits(padByte, 8)
            padByte = padByte xor 0xFD
        }
        check(bitPosition == capacityBits)
        return codewords
    }

    private fun interleaveBlocks(version: Int, dataCodewords: ByteArray): ByteArray {
        val numBlocks = NumBlocksM[version]
        val ecLength = EcCodewordsPerBlockM[version]
        val rawCodewords = getNumRawDataModules(version) / 8
        val numShortBlocks = numBlocks - rawCodewords % numBlocks
        val shortBlockLength = rawCodewords / numBlocks
        val divisor = reedSolomonComputeDivisor(ecLength)

        val dataBlocks = mutableListOf<ByteArray>()
        val ecBlocks = mutableListOf<ByteArray>()
        var dataOffset = 0
        for (block in 0 until numBlocks) {
            val dataLength =
                shortBlockLength - ecLength + (if (block >= numShortBlocks) 1 else 0)
            val blockData = dataCodewords.copyOfRange(dataOffset, dataOffset + dataLength)
            dataOffset += dataLength
            dataBlocks += blockData
            ecBlocks += reedSolomonComputeRemainder(blockData, divisor)
        }
        check(dataOffset == dataCodewords.size)

        val result = ByteArray(rawCodewords)
        var resultOffset = 0
        val maxDataLength = shortBlockLength - ecLength + 1
        for (index in 0 until maxDataLength) {
            dataBlocks.forEach { block ->
                if (index < block.size) {
                    result[resultOffset++] = block[index]
                }
            }
        }
        for (index in 0 until ecLength) {
            ecBlocks.forEach { block -> result[resultOffset++] = block[index] }
        }
        check(resultOffset == rawCodewords)
        return result
    }

    private fun reedSolomonComputeDivisor(degree: Int): ByteArray {
        val result = ByteArray(degree)
        result[degree - 1] = 1
        var root = 1
        for (i in 0 until degree) {
            for (j in 0 until degree) {
                result[j] = gfMultiply(result[j].toInt() and 0xFF, root).toByte()
                if (j + 1 < degree) {
                    result[j] = (result[j].toInt() xor result[j + 1].toInt()).toByte()
                }
            }
            root = gfMultiply(root, 0x02)
        }
        return result
    }

    private fun reedSolomonComputeRemainder(data: ByteArray, divisor: ByteArray): ByteArray {
        val result = ByteArray(divisor.size)
        for (byte in data) {
            val factor = (byte.toInt() and 0xFF) xor (result[0].toInt() and 0xFF)
            result.copyInto(result, destinationOffset = 0, startIndex = 1, endIndex = result.size)
            result[result.size - 1] = 0
            for (i in result.indices) {
                result[i] =
                    (result[i].toInt() xor
                            gfMultiply(divisor[i].toInt() and 0xFF, factor))
                        .toByte()
            }
        }
        return result
    }

    private fun gfMultiply(x: Int, y: Int): Int {
        var z = 0
        for (i in 7 downTo 0) {
            z = (z shl 1) xor ((z ushr 7) * 0x11D)
            z = z xor (((y ushr i) and 1) * x)
        }
        return z
    }

    private class MatrixBuilder(val version: Int) {
        val size = version * 4 + 17
        private val modules = Array(size) { BooleanArray(size) }
        private val isFunction = Array(size) { BooleanArray(size) }

        fun drawFunctionPatterns() {
            for (i in 0 until size) {
                setFunction(6, i, i % 2 == 0)
                setFunction(i, 6, i % 2 == 0)
            }
            drawFinderPattern(3, 3)
            drawFinderPattern(size - 4, 3)
            drawFinderPattern(3, size - 4)
            val alignPositions = alignmentPatternPositions()
            val numAlign = alignPositions.size
            for (i in 0 until numAlign) {
                for (j in 0 until numAlign) {
                    if (
                        !((i == 0 && j == 0) ||
                            (i == 0 && j == numAlign - 1) ||
                            (i == numAlign - 1 && j == 0))
                    ) {
                        drawAlignmentPattern(alignPositions[i], alignPositions[j])
                    }
                }
            }
            drawFormatBits(0)
            drawVersion()
        }

        private fun alignmentPatternPositions(): List<Int> {
            if (version == 1) {
                return emptyList()
            }
            val numAlign = version / 7 + 2
            val step =
                if (version == 32) {
                    26
                } else {
                    (version * 4 + numAlign * 2 + 1) / (numAlign * 2 - 2) * 2
                }
            val result = MutableList(numAlign) { 0 }
            result[0] = 6
            var position = version * 4 + 10
            for (i in numAlign - 1 downTo 1) {
                result[i] = position
                position -= step
            }
            return result
        }

        private fun drawFinderPattern(x: Int, y: Int) {
            for (dy in -4..4) {
                for (dx in -4..4) {
                    val distance = max(abs(dx), abs(dy))
                    setFunction(x + dx, y + dy, distance != 2 && distance != 4)
                }
            }
        }

        private fun drawAlignmentPattern(x: Int, y: Int) {
            for (dy in -2..2) {
                for (dx in -2..2) {
                    setFunction(x + dx, y + dy, max(abs(dx), abs(dy)) != 1)
                }
            }
        }

        fun drawFormatBits(mask: Int) {
            // Error correction level M has format bits 00; mask is 0..7.
            val data = mask
            var remainder = data
            for (i in 0 until 10) {
                remainder = (remainder shl 1) xor ((remainder ushr 9) * 0x537)
            }
            val bits = ((data shl 10) or remainder) xor 0x5412
            for (i in 0..5) {
                setFunction(8, i, getBit(bits, i))
            }
            setFunction(8, 7, getBit(bits, 6))
            setFunction(8, 8, getBit(bits, 7))
            setFunction(7, 8, getBit(bits, 8))
            for (i in 9..14) {
                setFunction(14 - i, 8, getBit(bits, i))
            }
            for (i in 0..7) {
                setFunction(size - 1 - i, 8, getBit(bits, i))
            }
            for (i in 8..14) {
                setFunction(8, size - 15 + i, getBit(bits, i))
            }
            setFunction(8, size - 8, true)
        }

        private fun drawVersion() {
            if (version < 7) {
                return
            }
            var remainder = version
            for (i in 0 until 12) {
                remainder = (remainder shl 1) xor ((remainder ushr 11) * 0x1F25)
            }
            val bits = (version shl 12) or remainder
            for (i in 0 until 18) {
                val bit = getBit(bits, i)
                val a = size - 11 + i % 3
                val b = i / 3
                setFunction(a, b, bit)
                setFunction(b, a, bit)
            }
        }

        fun drawCodewords(data: ByteArray) {
            var bitIndex = 0
            var right = size - 1
            while (right >= 1) {
                if (right == 6) {
                    right = 5
                }
                for (vertical in 0 until size) {
                    for (j in 0 until 2) {
                        val x = right - j
                        val upward = ((right + 1) and 2) == 0
                        val y = if (upward) size - 1 - vertical else vertical
                        if (!isFunction[y][x] && bitIndex < data.size * 8) {
                            modules[y][x] =
                                getBit(data[bitIndex ushr 3].toInt() and 0xFF, 7 - (bitIndex and 7))
                            bitIndex++
                        }
                    }
                }
                right -= 2
            }
            check(bitIndex == data.size * 8)
        }

        fun applyMask(mask: Int) {
            for (y in 0 until size) {
                for (x in 0 until size) {
                    if (isFunction[y][x]) {
                        continue
                    }
                    val invert =
                        when (mask) {
                            0 -> (x + y) % 2 == 0
                            1 -> y % 2 == 0
                            2 -> x % 3 == 0
                            3 -> (x + y) % 3 == 0
                            4 -> (x / 3 + y / 2) % 2 == 0
                            5 -> (x * y) % 2 + (x * y) % 3 == 0
                            6 -> ((x * y) % 2 + (x * y) % 3) % 2 == 0
                            7 -> ((x + y) % 2 + (x * y) % 3) % 2 == 0
                            else -> error("Invalid mask $mask")
                        }
                    if (invert) {
                        modules[y][x] = !modules[y][x]
                    }
                }
            }
        }

        fun penaltyScore(): Int {
            var result = 0
            for (y in 0 until size) {
                var runColor = modules[y][0]
                var runLength = 1
                for (x in 1 until size) {
                    if (modules[y][x] == runColor) {
                        runLength++
                    } else {
                        if (runLength >= 5) {
                            result += 3 + (runLength - 5)
                        }
                        runColor = modules[y][x]
                        runLength = 1
                    }
                }
                if (runLength >= 5) {
                    result += 3 + (runLength - 5)
                }
            }
            for (x in 0 until size) {
                var runColor = modules[0][x]
                var runLength = 1
                for (y in 1 until size) {
                    if (modules[y][x] == runColor) {
                        runLength++
                    } else {
                        if (runLength >= 5) {
                            result += 3 + (runLength - 5)
                        }
                        runColor = modules[y][x]
                        runLength = 1
                    }
                }
                if (runLength >= 5) {
                    result += 3 + (runLength - 5)
                }
            }
            for (y in 0 until size - 1) {
                for (x in 0 until size - 1) {
                    val color = modules[y][x]
                    if (
                        modules[y][x + 1] == color &&
                            modules[y + 1][x] == color &&
                            modules[y + 1][x + 1] == color
                    ) {
                        result += 3
                    }
                }
            }
            val patternA = booleanArrayOf(true, false, true, true, true, false, true, false, false, false, false)
            val patternB = booleanArrayOf(false, false, false, false, true, false, true, true, true, false, true)
            for (y in 0 until size) {
                for (x in 0..size - 11) {
                    if (matchesRow(y, x, patternA) || matchesRow(y, x, patternB)) {
                        result += 40
                    }
                }
            }
            for (x in 0 until size) {
                for (y in 0..size - 11) {
                    if (matchesColumn(x, y, patternA) || matchesColumn(x, y, patternB)) {
                        result += 40
                    }
                }
            }
            var darkModules = 0
            for (row in modules) {
                for (module in row) {
                    if (module) {
                        darkModules++
                    }
                }
            }
            val totalModules = size * size
            val deviation = abs(darkModules * 20 - totalModules * 10) / totalModules
            result += deviation * 10
            return result
        }

        private fun matchesRow(y: Int, startX: Int, pattern: BooleanArray): Boolean {
            for (i in pattern.indices) {
                if (modules[y][startX + i] != pattern[i]) {
                    return false
                }
            }
            return true
        }

        private fun matchesColumn(x: Int, startY: Int, pattern: BooleanArray): Boolean {
            for (i in pattern.indices) {
                if (modules[startY + i][x] != pattern[i]) {
                    return false
                }
            }
            return true
        }

        private fun setFunction(x: Int, y: Int, dark: Boolean) {
            if (x in 0 until size && y in 0 until size) {
                modules[y][x] = dark
                isFunction[y][x] = true
            }
        }

        fun toMatrix(): CloudQrMatrix = CloudQrMatrix(size, modules)

        private fun getBit(value: Int, index: Int): Boolean = ((value ushr index) and 1) != 0
    }
}

/** Draws [matrix] with the standard four-module quiet zone. */
@Composable
internal fun CloudQrCode(
    matrix: CloudQrMatrix,
    contentDescription: String,
    modifier: Modifier = Modifier,
) {
    Canvas(
        modifier =
            modifier
                .semantics { this.contentDescription = contentDescription }
    ) {
        drawRect(Color.White)
        val quietZone = 4
        val totalModules = matrix.size + quietZone * 2
        val cell = min(size.width, size.height) / totalModules
        val originX = (size.width - cell * totalModules) / 2f
        val originY = (size.height - cell * totalModules) / 2f
        for (y in 0 until matrix.size) {
            for (x in 0 until matrix.size) {
                if (matrix.isDark(x, y)) {
                    drawRect(
                        color = Color.Black,
                        topLeft =
                            Offset(
                                originX + (x + quietZone) * cell,
                                originY + (y + quietZone) * cell,
                            ),
                        size = Size(cell, cell),
                    )
                }
            }
        }
    }
}
