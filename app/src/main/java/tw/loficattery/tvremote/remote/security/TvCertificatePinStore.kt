package tw.loficattery.tvremote.remote.security

import android.content.Context
import java.security.MessageDigest
import java.security.cert.X509Certificate

/** Stores the SHA-256 fingerprint of a TV certificate after successful PIN pairing. */
class TvCertificatePinStore(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("tvremote_tv_pins", Context.MODE_PRIVATE)

    fun getFingerprint(deviceKey: String): String? = prefs.getString(key(deviceKey), null)

    fun save(deviceKey: String, certificate: X509Certificate) {
        prefs.edit().putString(key(deviceKey), fingerprint(certificate)).apply()
    }

    fun matches(deviceKey: String, certificate: X509Certificate): Boolean {
        val expected = getFingerprint(deviceKey) ?: return false
        val actual = fingerprint(certificate)
        return MessageDigest.isEqual(expected.toByteArray(Charsets.US_ASCII), actual.toByteArray(Charsets.US_ASCII))
    }

    fun remove(deviceKey: String) { prefs.edit().remove(key(deviceKey)).apply() }

    private fun key(deviceKey: String): String {
        val digest = MessageDigest.getInstance("SHA-256")
            .digest(deviceKey.trim().lowercase().toByteArray(Charsets.UTF_8))
        return "tv." + digest.take(16).joinToString("") { "%02x".format(it) }
    }

    companion object {
        fun fingerprint(certificate: X509Certificate): String =
            MessageDigest.getInstance("SHA-256").digest(certificate.encoded)
                .joinToString("") { "%02X".format(it) }
    }
}
