package tw.loficattery.tvremote.remote.security

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import org.bouncycastle.asn1.x500.X500Name
import org.bouncycastle.cert.jcajce.JcaX509v3CertificateBuilder
import org.bouncycastle.operator.jcajce.JcaContentSignerBuilder
import org.bouncycastle.cert.jcajce.JcaX509CertificateConverter
import org.bouncycastle.jce.provider.BouncyCastleProvider
import java.math.BigInteger
import java.security.KeyPair
import java.security.KeyPairGenerator
import java.security.KeyStore
import java.security.PrivateKey
import java.security.SecureRandom
import java.security.Signature
import java.security.cert.X509Certificate
import java.util.Date
import java.util.UUID
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Creates a persistent RSA client identity.
 *
 * The private key never leaves Android Keystore. The self-signed public
 * certificate is encrypted with a Keystore-backed AES-GCM key before it
 * is persisted. This is identity groundwork, not the complete TV pairing
 * protocol implementation.
 */
class ClientIdentityStore(context: Context) {
    private val appContext = context.applicationContext
    private val prefs = appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    data class Identity(
        val privateKey: PrivateKey,
        val certificate: X509Certificate
    )

    @Synchronized
    fun getOrCreate(): Identity {
        val keyStore = loadKeyStore()
        val privateKey = keyStore.getKey(RSA_ALIAS, null) as? PrivateKey
            ?: createRsaKeyPair().private
        val certificate = loadCertificate() ?: createCertificate(privateKey).also {
            saveCertificate(it)
        }
        return Identity(privateKey, certificate)
    }

    private fun loadKeyStore(): KeyStore =
        KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }

    private fun createRsaKeyPair(): KeyPair {
        val generator = KeyPairGenerator.getInstance("RSA", ANDROID_KEYSTORE)
        val spec = KeyGenParameterSpec.Builder(
            RSA_ALIAS,
            KeyProperties.PURPOSE_SIGN or KeyProperties.PURPOSE_VERIFY
        )
            .setKeySize(2048)
            .setDigests(KeyProperties.DIGEST_SHA256)
            .setSignaturePaddings(KeyProperties.SIGNATURE_PADDING_RSA_PKCS1)
            .setUserAuthenticationRequired(false)
            .build()
        generator.initialize(spec)
        return generator.generateKeyPair()
    }

    private fun createCertificate(privateKey: PrivateKey): X509Certificate {
        val publicKey = loadKeyStore().getCertificate(RSA_ALIAS).publicKey
        val now = System.currentTimeMillis()
        val notBefore = Date(now - 60_000L)
        val notAfter = Date(now + CERT_VALIDITY_MILLIS)
        val serial = BigInteger(159, SecureRandom()).abs().add(BigInteger.ONE)
        // The TV replaces a trusted certificate when another certificate has the same subject DN.
        // A stable, per-install unique subject prevents one installation from invalidating another.
        val subject = X500Name("CN=TV Remote Client-${UUID.randomUUID()},O=loficattery-creator")
        val builder = JcaX509v3CertificateBuilder(
            subject, serial, notBefore, notAfter, subject, publicKey
        )
        // Let Android select its Keystore Signature provider; the private key is non-exportable.
        val signer = JcaContentSignerBuilder("SHA256withRSA").build(privateKey)
        return JcaX509CertificateConverter()
            .setProvider(BouncyCastleProvider())
            .getCertificate(builder.build(signer))
            .also { it.verify(publicKey) }
    }

    private fun loadCertificate(): X509Certificate? {
        val encoded = prefs.getString(CERT_DATA, null) ?: return null
        val ivEncoded = prefs.getString(CERT_IV, null) ?: return null
        return try {
            val iv = Base64.decode(ivEncoded, Base64.NO_WRAP)
            val ciphertext = Base64.decode(encoded, Base64.NO_WRAP)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, getOrCreateAesKey(), GCMParameterSpec(128, iv))
            val der = cipher.doFinal(ciphertext)
            java.security.cert.CertificateFactory.getInstance("X.509")
                .generateCertificate(der.inputStream()) as X509Certificate
        } catch (_: Exception) {
            null
        }
    }

    private fun saveCertificate(certificate: X509Certificate) {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, getOrCreateAesKey())
        val ciphertext = cipher.doFinal(certificate.encoded)
        prefs.edit()
            .putString(CERT_DATA, Base64.encodeToString(ciphertext, Base64.NO_WRAP))
            .putString(CERT_IV, Base64.encodeToString(cipher.iv, Base64.NO_WRAP))
            .apply()
    }

    private fun getOrCreateAesKey(): SecretKey {
        val keyStore = loadKeyStore()
        val existing = keyStore.getKey(AES_ALIAS, null) as? SecretKey
        if (existing != null) return existing

        val generator = KeyGenerator.getInstance("AES", ANDROID_KEYSTORE)
        generator.init(
            KeyGenParameterSpec.Builder(
                AES_ALIAS,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
            )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setRandomizedEncryptionRequired(true)
                .setKeySize(256)
                .build()
        )
        return generator.generateKey()
    }

    companion object {
        private const val ANDROID_KEYSTORE = "AndroidKeyStore"
        private const val RSA_ALIAS = "tvremote.client.identity.rsa"
        private const val AES_ALIAS = "tvremote.client.certificate.aes"
        private const val PREFS_NAME = "tvremote_identity"
        private const val CERT_DATA = "client_certificate_encrypted"
        private const val CERT_IV = "client_certificate_iv"
        private const val CERT_VALIDITY_MILLIS = 10L * 365 * 24 * 60 * 60 * 1000
    }
}
