package tw.loficattery.tvremote.remote.wifi

import java.io.ByteArrayOutputStream
import java.io.EOFException
import java.io.InputStream
import java.io.OutputStream

/**
 * Length-delimited protobuf framing used by Android TV Remote v2.
 * The prefix is an unsigned base-128 varint, not a fixed-width integer.
 */
object VarintFrameCodec {
    private const val MAX_PREFIX_BYTES = 5
    private const val MAX_FRAME_SIZE = 4 * 1024 * 1024

    fun encode(payload: ByteArray): ByteArray {
        require(payload.size <= MAX_FRAME_SIZE) { "Frame exceeds maximum size" }
        val out = ByteArrayOutputStream(payload.size + 5)
        var remaining = payload.size
        while (remaining >= 0x80) {
            out.write((remaining and 0x7f) or 0x80)
            remaining = remaining ushr 7
        }
        out.write(remaining)
        out.write(payload)
        return out.toByteArray()
    }

    /** Reads exactly one frame; throws EOFException for a truncated stream. */
    fun read(input: InputStream): ByteArray {
        var length = 0
        var shift = 0
        var prefixBytes = 0

        while (true) {
            val next = input.read()
            if (next < 0) throw EOFException("Unexpected end of stream in frame length")
            prefixBytes++
            if (prefixBytes > MAX_PREFIX_BYTES) {
                throw IllegalArgumentException("Malformed varint frame length")
            }

            length = length or ((next and 0x7f) shl shift)
            if ((next and 0x80) == 0) break
            shift += 7
        }

        if (length < 0 || length > MAX_FRAME_SIZE) {
            throw IllegalArgumentException("Invalid frame size: $length")
        }

        val payload = ByteArray(length)
        var offset = 0
        while (offset < length) {
            val count = input.read(payload, offset, length - offset)
            if (count < 0) throw EOFException("Unexpected end of stream in frame body")
            offset += count
        }
        return payload
    }

    fun write(output: OutputStream, payload: ByteArray) {
        output.write(encode(payload))
        output.flush()
    }
}
