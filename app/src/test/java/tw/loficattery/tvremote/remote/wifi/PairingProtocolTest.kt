package tw.loficattery.tvremote.remote.wifi

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigInteger
import java.security.KeyPairGenerator
import java.security.MessageDigest
import java.security.interfaces.RSAPublicKey

class PairingProtocolTest {
    @Test fun pairingRequestUsesProtocolV2AndField10() {
        val parsed = PairingProtocol.parseEnvelope(PairingProtocol.pairingRequest("TV Remote"))
        assertEquals(2, parsed.version)
        assertEquals(200, parsed.status)
        assertEquals(PairingProtocol.Payload.REQUEST, parsed.payload)
    }

    @Test fun optionsAndConfigurationUseExpectedPayloadFields() {
        assertEquals(PairingProtocol.Payload.OPTIONS,
            PairingProtocol.parseEnvelope(PairingProtocol.pairingOptions()).payload)
        assertEquals(PairingProtocol.Payload.CONFIGURATION,
            PairingProtocol.parseEnvelope(PairingProtocol.pairingConfiguration()).payload)
    }

    @Test fun envelopeRetainsPayloadBytesForAcknowledgementInspection() {
        val message = PairingProtocol.pairingRequest("TV Remote")
        val parsed = PairingProtocol.parseEnvelope(message)
        assertTrue(parsed.payloadBytes != null)
        assertTrue(parsed.payloadBytes!!.isNotEmpty())
    }

    @Test fun secretMessageRejectsNonSha256Length() {
        var rejected = false
        try { PairingProtocol.pairingSecret(ByteArray(31)) } catch (_: IllegalArgumentException) { rejected = true }
        assertTrue(rejected)
    }

    @Test fun rsaIntegersAreEncodedAsUnsignedBigEndian() {
        assertTrue(PairingSecretCalculator.unsigned(BigInteger("128")).contentEquals(byteArrayOf(0x80.toByte())))
        assertFalse(PairingSecretCalculator.unsigned(BigInteger("128")).contentEquals(BigInteger("128").toByteArray()))
    }

    @Test fun pinChecksumMatchesDigestAndWrongChecksumIsRejected() {
        val generator = KeyPairGenerator.getInstance("RSA").apply { initialize(2048) }
        val client = generator.generateKeyPair().public as RSAPublicKey
        val server = generator.generateKeyPair().public as RSAPublicKey
        val nonce = byteArrayOf(0x12, 0x34)
        val digest = MessageDigest.getInstance("SHA-256").apply {
            update(PairingSecretCalculator.unsigned(client.modulus))
            update(PairingSecretCalculator.unsigned(client.publicExponent))
            update(PairingSecretCalculator.unsigned(server.modulus))
            update(PairingSecretCalculator.unsigned(server.publicExponent))
            update(nonce)
        }.digest()
        val pin = "%02X1234".format(digest[0].toInt() and 0xff)
        val result = PairingSecretCalculator.calculate(pin, client, server)
        assertTrue(result.digest.contentEquals(digest))
        assertTrue(result.nonce.contentEquals(nonce))
        var rejected = false
        try { PairingSecretCalculator.calculate("FF1234", client, server) }
        catch (_: IllegalArgumentException) { rejected = true }
        assertTrue(rejected)
    }
}
