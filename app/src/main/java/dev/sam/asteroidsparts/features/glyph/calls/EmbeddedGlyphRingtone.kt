package dev.sam.asteroidsparts.features.glyph.calls

import dev.sam.asteroidsparts.features.glyph.engine.GlyphAnimation
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.InputStream
import java.util.Base64
import java.util.zip.InflaterInputStream

/** Reads the Nothing AUTHOR metadata contract, not the audio samples. Single logical Ogg stream. */
internal object EmbeddedGlyphRingtone {
    private const val MAX_HEADER_BYTES = 2 * 1024 * 1024
    private const val MAX_CSV_BYTES = 1024 * 1024
    private const val MAX_COMMENTS = 4096

    /** Unsupported or malformed metadata throws; callers choose the fallback pattern. */
    fun read(input: InputStream): GlyphAnimation? {
        val source = DataInputStream(input.buffered())
        val packet = ByteArrayOutputStream()
        var serial: Int? = null
        var sequence: Int? = null
        var opus: Boolean? = null
        var consumed = 0
        while (consumed < MAX_HEADER_BYTES) {
            val header = ByteArray(27)
            source.readFully(header)
            require(header.copyOfRange(0, 4).contentEquals("OggS".toByteArray()) && header[4] == 0.toByte())
            val flags = header[5].toInt() and 255
            val pageSerial = littleEndian(header, 14)
            val pageSequence = littleEndian(header, 18)
            if (serial == null) {
                require(flags and 2 != 0)
                serial = pageSerial
            } else {
                require(serial == pageSerial && pageSequence == sequence!! + 1)
                require(flags and 2 == 0)
            }
            sequence = pageSequence
            require((flags and 1 != 0) == (packet.size() != 0))
            val lacing = ByteArray(header[26].toInt() and 255)
            source.readFully(lacing)
            consumed += header.size + lacing.size
            for (entry in lacing) {
                val size = entry.toInt() and 255
                consumed += size
                require(consumed <= MAX_HEADER_BYTES)
                val segment = ByteArray(size)
                source.readFully(segment)
                packet.write(segment)
                if (size == 255) continue
                val bytes = packet.toByteArray()
                packet.reset()
                if (opus == null) {
                    opus = when {
                        bytes.startsWith("OpusHead".toByteArray()) -> true
                        bytes.startsWith(byteArrayOf(1) + "vorbis".toByteArray()) -> false
                        else -> return null
                    }
                } else {
                    val prefix = if (opus) "OpusTags".toByteArray() else byteArrayOf(3) + "vorbis".toByteArray()
                    if (!bytes.startsWith(prefix)) return null
                    return parseComments(bytes, prefix.size)
                }
            }
        }
        return null
    }

    private fun parseComments(packet: ByteArray, offset: Int): GlyphAnimation? {
        val reader = DataInputStream(ByteArrayInputStream(packet, offset, packet.size - offset))
        fun length(): Int = Integer.reverseBytes(reader.readInt()).also { require(it in 0..reader.available()) }
        val vendor = ByteArray(length())
        reader.readFully(vendor)
        val count = Integer.reverseBytes(reader.readInt())
        require(count in 0..MAX_COMMENTS)
        var author: String? = null
        repeat(count) {
            val bytes = ByteArray(length())
            reader.readFully(bytes)
            val comment = bytes.toString(Charsets.UTF_8)
            if (comment.substringBefore('=').equals("AUTHOR", ignoreCase = true)) {
                require(author == null) { "Duplicate AUTHOR tags" }
                author = comment.substringAfter('=', "")
            }
        }
        val payload = author?.filterNot { it.isWhitespace() }?.takeIf { it.isNotEmpty() } ?: return null
        val compressed = Base64.getDecoder().decode(payload)
        val csv = InflaterInputStream(ByteArrayInputStream(compressed)).use { stream ->
            val out = ByteArrayOutputStream()
            val buffer = ByteArray(8192)
            while (true) {
                val n = stream.read(buffer)
                if (n < 0) break
                require(out.size() + n <= MAX_CSV_BYTES) { "Embedded animation exceeds size limit" }
                out.write(buffer, 0, n)
            }
            out.toString(Charsets.UTF_8.name())
        }
        return GlyphAnimation.parseCsv(csv.reader())
    }

    private fun littleEndian(bytes: ByteArray, offset: Int): Int =
        (0..3).fold(0) { result, i -> result or ((bytes[offset + i].toInt() and 255) shl (8 * i)) }

    private fun ByteArray.startsWith(prefix: ByteArray): Boolean =
        size >= prefix.size && prefix.indices.all { this[it] == prefix[it] }
}
