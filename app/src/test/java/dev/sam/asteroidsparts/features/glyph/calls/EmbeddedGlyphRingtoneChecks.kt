package dev.sam.asteroidsparts.features.glyph.calls

import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.util.Base64
import java.util.zip.DeflaterOutputStream

internal object EmbeddedGlyphRingtoneChecks {
    private val row = (0 until 36).joinToString(",", postfix = ",\n")
    private fun encode(csv: String): String {
        val out = ByteArrayOutputStream()
        DeflaterOutputStream(out).use { it.write(csv.toByteArray()) }
        return Base64.getEncoder().encodeToString(out.toByteArray())
    }
    private fun comments(opus: Boolean, vararg tags: String): ByteArray {
        val out = ByteArrayOutputStream()
        DataOutputStream(out).use { data ->
            data.write(if (opus) "OpusTags".toByteArray() else byteArrayOf(3) + "vorbis".toByteArray())
            data.writeInt(Integer.reverseBytes(0))
            data.writeInt(Integer.reverseBytes(tags.size))
            tags.forEach {
                val bytes = it.toByteArray()
                data.writeInt(Integer.reverseBytes(bytes.size)); data.write(bytes)
            }
        }
        return out.toByteArray()
    }
    // Structural test pages; CRC/audio decoding are outside this metadata reader's contract.
    private fun page(seq: Int, flags: Int, laces: IntArray, body: ByteArray): ByteArray {
        check(laces.sum() == body.size)
        val header = ByteArray(27)
        "OggS".toByteArray().copyInto(header)
        header[5] = flags.toByte(); header[14] = 42
        for (i in 0..3) header[18 + i] = (seq ushr (8 * i)).toByte()
        header[26] = laces.size.toByte()
        return header + laces.map { it.toByte() }.toByteArray() + body
    }
    private fun ogg(opus: Boolean, vararg tags: String): ByteArray {
        val id = if (opus) "OpusHead".toByteArray() else byteArrayOf(1) + "vorbis".toByteArray()
        val packet = comments(opus, *tags)
        val first = page(0, 2, intArrayOf(id.size), id)
        val split = if (packet.size >= 255) 255 else 0
        val rest = packet.copyOfRange(split, packet.size)
        val laces = IntArray(rest.size / 255 + 1) { if (it < rest.size / 255) 255 else rest.size % 255 }
        return if (split == 0) first + page(1, 0, laces, rest)
            else first + page(1, 0, intArrayOf(255), packet.copyOfRange(0, 255)) + page(2, 1, laces, rest)
    }
    fun compatibleMetadata() {
        for (opus in listOf(true, false)) {
            val file = ogg(opus, "COMPOSER=" + "x".repeat(400), "author=" + encode(row + row))
            val animation = checkNotNull(EmbeddedGlyphRingtone.read(file.inputStream()))
            check(animation.frameCount == 2)
            check(animation[0].copyChannels().contentEquals(IntArray(36) { it }))
        }
    }
    fun unsupportedAndInvalid() {
        check(EmbeddedGlyphRingtone.read(ogg(true, "TITLE=No Glyph").inputStream()) == null)
        for (file in listOf(
            "not an ogg".toByteArray(),
            ogg(true, "AUTHOR=not base64!"),
            ogg(true, "AUTHOR=" + encode("1,2,3")),
            ogg(true, "AUTHOR=" + encode(row), "AUTHOR=" + encode(row)),
            ogg(true, "AUTHOR=" + encode(row)).let { it.copyOf(it.size - 1) },
            ogg(false, "AUTHOR=" + encode(" ".repeat(1024 * 1024 + 1)))
        )) check(runCatching { EmbeddedGlyphRingtone.read(file.inputStream()) }.isFailure)
    }
}
