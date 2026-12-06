package tw.loficattery.tvremote.remote.wifi

import tw.loficattery.tvremote.remote.security.ClientIdentityStore
import tw.loficattery.tvremote.remote.security.PairingTlsTransport
import tw.loficattery.tvremote.remote.security.TvCertificatePinStore
import java.io.Closeable
import java.security.cert.X509Certificate

/** Blocking Android TV Remote v2 pairing client. Call from Dispatchers.IO, never the UI thread. */
class TvPairingClient(
    private val identityStore: ClientIdentityStore,
    private val pinStore: TvCertificatePinStore
) {
    enum class Stage { CONNECTING, WAITING_FOR_PIN, VERIFYING_PIN, PAIRED, FAILED, CLOSED }

    data class Result(val stage: Stage, val message: String, val tvFingerprint: String? = null)

    fun begin(host: String, deviceKey: String, clientName: String = "TV Remote"): PendingPairing {
        val identity = identityStore.getOrCreate()
        val connected = PairingTlsTransport.connect(
            host = host,
            port = PairingProtocol.PAIRING_PORT,
            identity = identity
        )
        try {
            val input = connected.socket.inputStream
            val output = connected.socket.outputStream

            write(output, PairingProtocol.pairingRequest(clientName))
            expect(input, PairingProtocol.Payload.REQUEST_ACK, "電視未回應配對請求")

            write(output, PairingProtocol.pairingOptions())
            expect(input, PairingProtocol.Payload.OPTIONS, "電視未回應可用配對格式")
            write(output, PairingProtocol.pairingConfiguration())
            expect(input, PairingProtocol.Payload.CONFIGURATION_ACK, "電視未確認配對設定")

            return PendingPairing(deviceKey, identity.certificate, connected, input, output, pinStore)
        } catch (error: Exception) {
            connected.close()
            throw error
        }
    }

    class PendingPairing internal constructor(
        private val deviceKey: String,
        private val clientCertificate: X509Certificate,
        private val connection: PairingTlsTransport.Connected,
        private val input: java.io.InputStream,
        private val output: java.io.OutputStream,
        private val pinStore: TvCertificatePinStore
    ) : Closeable {
        var stage: Stage = Stage.WAITING_FOR_PIN
            private set

        @Synchronized
        fun submitPin(pin: String): Result {
            check(stage == Stage.WAITING_FOR_PIN) { "目前不是等待輸入配對碼的狀態" }
            stage = Stage.VERIFYING_PIN
            return try {
                val secret = PairingSecretCalculator.calculate(
                    pin, clientCertificate.publicKey, connection.serverCertificate.publicKey
                )
                write(output, PairingProtocol.pairingSecret(secret.digest))
                expect(input, PairingProtocol.Payload.SECRET_ACK, "電視未接受配對驗證")
                pinStore.save(deviceKey, connection.serverCertificate)
                stage = Stage.PAIRED
                Result(stage, "已成功與電視配對", connection.serverFingerprint)
            } catch (error: Exception) {
                stage = if (error.message?.contains("配對碼檢查失敗") == true) Stage.WAITING_FOR_PIN else Stage.FAILED
                if (stage == Stage.FAILED) close()
                Result(stage, error.message ?: "配對失敗")
            }
        }

        override fun close() {
            if (stage != Stage.PAIRED) stage = Stage.CLOSED
            runCatching { connection.close() }
        }
    }

    companion object {
        private fun write(output: java.io.OutputStream, message: ByteArray) = VarintFrameCodec.write(output, message)

        private fun expect(input: java.io.InputStream, expected: PairingProtocol.Payload, failure: String) {
            val envelope = PairingProtocol.parseEnvelope(VarintFrameCodec.read(input))
            if (envelope.status != PairingProtocol.STATUS_OK || envelope.payload != expected) {
                throw IllegalStateException("$failure（狀態 ${envelope.status}，訊息 ${envelope.payload}）")
            }
        }
    }
}
