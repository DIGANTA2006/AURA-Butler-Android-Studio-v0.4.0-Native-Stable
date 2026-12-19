package `in`.diganta.aurabutler.image

/**
 * Minimal ISO Base Media File Format validation for user-selected MP4 uploads.
 * This checks container structure, not codec compatibility or media safety.
 */
object Mp4ContainerValidator {
    private const val MAX_TOP_LEVEL_BOXES_TO_SCAN = 32

    fun isValidMp4(bytes: ByteArray): Boolean {
        if (bytes.size < 16) return false
        var offset = 0L
        var boxesScanned = 0

        while (offset + 8 <= bytes.size && boxesScanned < MAX_TOP_LEVEL_BOXES_TO_SCAN) {
            val position = offset.toInt()
            val size32 = readUInt32(bytes, position)
            val type = readType(bytes, position + 4)
            val headerSize: Long
            val boxSize: Long

            when (size32) {
                0L -> {
                    // A size-zero box extends to EOF. It can only be accepted as ftyp
                    // when its remaining payload has the mandatory ftyp fields.
                    if (type == "ftyp") return validFtyp(bytes, position, bytes.size - position, 8)
                    return false
                }
                1L -> {
                    if (offset + 16 > bytes.size) return false
                    val extended = readUInt64(bytes, position + 8) ?: return false
                    headerSize = 16L
                    boxSize = extended
                }
                else -> {
                    headerSize = 8L
                    boxSize = size32
                }
            }

            if (boxSize < headerSize || boxSize > bytes.size - offset) return false
            if (type == "ftyp") return validFtyp(bytes, position, boxSize.toInt(), headerSize.toInt())

            // Skip only structurally valid leading boxes (e.g. a `free` box).
            offset += boxSize
            boxesScanned++
        }
        return false
    }

    private fun validFtyp(bytes: ByteArray, offset: Int, size: Int, headerSize: Int): Boolean {
        // ftyp contains major_brand (4), minor_version (4), then zero or more
        // compatible_brand entries (4 bytes each).
        if (size < headerSize + 8) return false
        val brandStart = offset + headerSize
        val majorBrand = readType(bytes, brandStart)
        if (majorBrand.length != 4 || !majorBrand.all { it.code in 0x20..0x7e }) return false
        return (size - headerSize - 8) % 4 == 0
    }

    private fun readType(bytes: ByteArray, offset: Int): String = buildString(4) {
        for (index in 0 until 4) append(bytes[offset + index].toInt().toChar())
    }

    private fun readUInt32(bytes: ByteArray, offset: Int): Long =
        ((bytes[offset].toLong() and 0xff) shl 24) or
            ((bytes[offset + 1].toLong() and 0xff) shl 16) or
            ((bytes[offset + 2].toLong() and 0xff) shl 8) or
            (bytes[offset + 3].toLong() and 0xff)

    private fun readUInt64(bytes: ByteArray, offset: Int): Long? {
        val high = readUInt32(bytes, offset)
        val low = readUInt32(bytes, offset + 4)
        if (high > Int.MAX_VALUE.toLong()) return null
        return (high shl 32) or low
    }
}
