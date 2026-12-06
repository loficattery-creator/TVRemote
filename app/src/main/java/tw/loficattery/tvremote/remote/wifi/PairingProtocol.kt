package tw.loficattery.tvremote.remote.wifi

import java.io.ByteArrayOutputStream
import java.io.EOFException
import java.security.MessageDigest
import java.security.cert.X509Certificate
import java.security.interfaces.RSAPublicKey

/** Android TV Remote v2 (Polo) pairing message codec. */
object PairingProtocol {
    const val PROTOCOL_VERSION = 2
    const val STATUS_OK = 200
    const val STATUS_ERROR = 400
    const val STATUS_BAD_CONFIGURATION = 401
    const val STATUS_BAD_SECRET = 402
    const val PAIRING_PORT = 6467
    const val REMOTE_PORT = 6466
    const val SERVICE_NAME = "atvremote"
    const val ENCODING_HEXADECIMAL = 3
    const val PIN_LENGTH = 6
    const val ROLE_INPUT = 1

    enum class Payload(val fieldNumber: Int) {
        REQUEST(10), REQUEST_ACK(11), OPTIONS(20), CONFIGURATION(30),
        CONFIGURATION_ACK(31), SECRET(40), SECRET_ACK(41), UNKNOWN(-1)
    }

    data class Envelope(val version: Int, val status: Int, val payload: Payload, val payloadBytes: ByteArray? = null)

    fun pairingRequest(clientName: String): ByteArray {
        val body = ProtoWriter().string(1, SERVICE_NAME).string(2, clientName).toByteArray()
        return envelope(10, body)
    }

    fun pairingOptions(): ByteArray {
        val encoding = encodingMessage()
        val body = ProtoWriter().bytes(1, encoding).varint(3, ROLE_INPUT).toByteArray()
        return envelope(20, body)
    }

    fun pairingConfiguration(): ByteArray {
        val body = ProtoWriter().bytes(1, encodingMessage()).varint(2, ROLE_INPUT).toByteArray()
        return envelope(30, body)
    }

    fun pairingSecret(secret: ByteArray): ByteArray {
        require(secret.size == 32) { "Pairing secret must be a SHA-256 digest" }
        val body = ProtoWriter().bytes(1, secret).toByteArray()
        return envelope(40, body)
    }

    fun parseEnvelope(bytes: ByteArray): Envelope {
        val reader = ProtoReader(bytes)
        var version = 0
        var status = 0
        var payload = Payload.UNKNOWN
        var payloadBytes: ByteArray? = null
        while (!reader.exhausted()) {
            val tag = reader.varint().toInt()
            if (tag == 0) throw IllegalArgumentException("Invalid protobuf tag")
            val field = tag ushr 3
            val wire = tag and 7
            when {
                field == 1 && wire == 0 -> version = reader.varint().toInt()
                field == 2 && wire == 0 -> status = reader.varint().toInt()
                field in 10..41 && wire == 2 -> {
                    payloadBytes = reader.bytes()
                    payload = Payload.values().firstOrNull { it.fieldNumber == field } ?: Payload.UNKNOWN
                }
                else -> reader.skip(wire)
            }
        }
        return Envelope(version, status, payload, payloadBytes)
    }

    private fun encodingMessage(): ByteArray =
        ProtoWriter().varint(1, ENCODING_HEXADECIMAL).varint(2, PIN_LENGTH).toByteArray()

    private fun envelope(payloadField: Int, payload: ByteArray): ByteArray =
        ProtoWriter()
            .varint(1, PROTOCOL_VERSION)
            .varint(2, STATUS_OK)
            .bytes(payloadField, payload)
            .toByteArray()

    private class ProtoWriter {
        private val out = ByteArrayOutputStream()
        fun varint(field: Int, value: Int): ProtoWriter {
            writeVarint((field shl 3).toLong())
            writeVarint(value.toLong() and 0xffffffffL)
            return this
        }
        fun string(field: Int, value: String) = bytes(field, value.toByteArray(Charsets.UTF_8))
        fun bytes(field: Int, value: ByteArray): ProtoWriter {
            writeVarint(((field shl 3) or 2).toLong())
            writeVarint(value.size.toLong())
            out.write(value)
            return this
        }
        private fun writeVarint(input: Long) {
            var value = input
            while (value and -128L != 0L) {
                out.write(((value and 0x7f) or 0x80).toInt())
                value = value ushr 7
            }
            out.write(value.toInt())
        }
        fun toByteArray() = out.toByteArray()
    }

    private class ProtoReader(private val data: ByteArray) {
        private var position = 0
        fun exhausted() = position >= data.size
        fun varint(): Long {
            var result = 0L
            var shift = 0
            while (shift < 64) {
                if (position >= data.size) throw EOFException("Truncated protobuf varint")
                val b = data[position++].toInt() and 0xff
                result = result or ((b and 0x7f).toLong() shl shift)
                if (b and 0x80 == 0) return result
                shift += 7
            }
            throw IllegalArgumentException("Malformed protobuf varint")
        }
        fun bytes(): ByteArray {
            val size = varint().toInt()
            require(size >= 0 && size <= data.size - position) { "Invalid protobuf byte field" }
            return data.copyOfRange(position, position + size).also { position += size }
        }
        fun skip(wire: Int) {
            when (wire) {
                0 -> varint()
                1 -> advance(8)
                2 -> advance(varint().toInt())
                5 -> advance(4)
                else -> throw IllegalArgumentException("Unsupported protobuf wire type: $wire")
            }
        }
        private fun advance(count: Int) {
            require(count >= 0 && count <= data.size - position) { "Truncated protobuf field" }
            position += count
        }
    }
}

/** Calculates and locally validates the six-hex-character TV pairing code. */
object PairingSecretCalculator {
    data class Result(val digest: ByteArray, val nonce: ByteArray)

    fun calculate(
        pin: String,
        clientCertificate: X509Certificate,
        serverCertificate: X509Certificate
    ): Result = calculate(pin, clientCertificate.publicKey, serverCertificate.publicKey)

    fun calculate(pin: String, clientPublicKey: java.security.PublicKey, serverPublicKey: java.security.PublicKey): Result {
        require(pin.matches(Regex("^[0-9A-Fa-f]{6}$"))) {
            "請輸入電視畫面顯示的 6 位十六進位配對碼"
        }
        val client = clientPublicKey as? RSAPublicKey
            ?: throw IllegalArgumentException("用戶端憑證必須使用 RSA 公鑰")
        val server = serverPublicKey as? RSAPublicKey
            ?: throw IllegalArgumentException("電視憑證必須使用 RSA 公鑰")
        val code = pin.uppercase()
        val nonce = byteArrayOf(code.substring(2, 4).toInt(16).toByte(), code.substring(4, 6).toInt(16).toByte())
        val digest = MessageDigest.getInstance("SHA-256").apply {
            update(unsigned(client.modulus))
            update(unsigned(client.publicExponent))
            update(unsigned(server.modulus))
            update(unsigned(server.publicExponent))
            update(nonce)
        }.digest()
        require((digest[0].toInt() and 0xff) == code.substring(0, 2).toInt(16)) {
            "配對碼檢查失敗，請確認電視顯示的代碼"
        }
        return Result(digest, nonce)
    }

    /** Big-endian unsigned integer bytes, with BigInteger's sign byte removed. */
    internal fun unsigned(value: java.math.BigInteger): ByteArray {
        val encoded = value.toByteArray()
        return if (encoded.size > 1 && encoded[0] == 0.toByte()) encoded.copyOfRange(1, encoded.size) else encoded
    }
}
