package tw.loficattery.tvremote.remote.security

import java.net.InetSocketAddress
import java.net.Socket
import java.security.MessageDigest
import java.security.PrivateKey
import java.security.cert.CertificateException
import java.security.cert.X509Certificate
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLSocket
import javax.net.ssl.TrustManager
import javax.net.ssl.X509ExtendedKeyManager
import javax.net.ssl.X509TrustManager
import java.net.Socket as PlainSocket
import javax.net.ssl.SSLEngine

/** TLS 1.2 transport for Android TV Remote v2. The pairing port intentionally accepts
 * the TV's self-signed certificate; the PIN-derived secret authenticates the pairing.
 * After pairing, callers must supply the stored TV certificate fingerprint. */
object PairingTlsTransport {
    data class Connected(
        val socket: SSLSocket,
        val serverCertificate: X509Certificate,
        val serverFingerprint: String
    ) : AutoCloseable {
        override fun close() = socket.close()
    }

    /** Opens the command channel only when a previously paired TV fingerprint exists. */
    fun connectPairedRemote(
        host: String,
        deviceKey: String,
        identity: ClientIdentityStore.Identity,
        pinStore: TvCertificatePinStore,
        connectTimeoutMs: Int = 8_000,
        readTimeoutMs: Int = 15_000
    ): Connected {
        val pinned = pinStore.getFingerprint(deviceKey)
            ?: throw SecurityException("此電視尚未配對，請先完成 PIN 配對")
        return connect(
            host = host,
            port = 6466,
            identity = identity,
            expectedServerFingerprint = pinned,
            connectTimeoutMs = connectTimeoutMs,
            readTimeoutMs = readTimeoutMs
        )
    }

    fun connect(
        host: String,
        port: Int,
        identity: ClientIdentityStore.Identity,
        expectedServerFingerprint: String? = null,
        connectTimeoutMs: Int = 8_000,
        readTimeoutMs: Int = 15_000
    ): Connected {
        val captured = arrayOfNulls<X509Certificate>(1)
        val trustManager = object : X509TrustManager {
            override fun getAcceptedIssuers(): Array<X509Certificate> = emptyArray()
            override fun checkClientTrusted(chain: Array<X509Certificate>, authType: String) = Unit
            override fun checkServerTrusted(chain: Array<X509Certificate>, authType: String) {
                val leaf = chain.firstOrNull() ?: throw CertificateException("電視未提供憑證")
                val actual = fingerprint(leaf)
                if (expectedServerFingerprint != null && !constantTimeEquals(expectedServerFingerprint, actual)) {
                    throw CertificateException("電視憑證已變更，為保護連線已中止")
                }
                captured[0] = leaf
            }
        }
        val context = SSLContext.getInstance("TLS")
        context.init(arrayOf(ClientIdentityKeyManager(identity)), arrayOf(trustManager), null)

        val tcp = Socket()
        tcp.connect(InetSocketAddress(host, port), connectTimeoutMs)
        tcp.soTimeout = readTimeoutMs
        try {
            val ssl = context.socketFactory.createSocket(tcp, host, port, true) as SSLSocket
            ssl.enabledProtocols = ssl.supportedProtocols.filter { it == "TLSv1.2" || it == "TLSv1.3" }.toTypedArray()
            ssl.enabledCipherSuites = ssl.enabledCipherSuites.filterNot { it.contains("_CBC_") || it.startsWith("TLS_RSA_") }.toTypedArray()
            ssl.useClientMode = true
            ssl.startHandshake()
            val peer = captured[0] ?: (ssl.session.peerCertificates.firstOrNull() as? X509Certificate)
                ?: throw CertificateException("無法取得電視憑證")
            return Connected(ssl, peer, fingerprint(peer))
        } catch (error: Exception) {
            runCatching { tcp.close() }
            throw error
        }
    }

    private fun fingerprint(certificate: X509Certificate): String =
        MessageDigest.getInstance("SHA-256").digest(certificate.encoded)
            .joinToString("") { "%02X".format(it) }

    private fun constantTimeEquals(a: String, b: String): Boolean =
        MessageDigest.isEqual(a.toByteArray(Charsets.US_ASCII), b.toByteArray(Charsets.US_ASCII))

    private class ClientIdentityKeyManager(private val identity: ClientIdentityStore.Identity) : X509ExtendedKeyManager() {
        override fun getClientAliases(keyType: String?, issuers: Array<out java.security.Principal>?): Array<String> =
            if (keyType == null || keyType.contains("RSA", ignoreCase = true)) arrayOf(CLIENT_ALIAS) else emptyArray()
        override fun chooseClientAlias(keyType: Array<out String>?, issuers: Array<out java.security.Principal>?, socket: PlainSocket?): String? =
            if (keyType?.any { it.contains("RSA", ignoreCase = true) } == true) CLIENT_ALIAS else null
        override fun chooseEngineClientAlias(keyType: Array<out String>?, issuers: Array<out java.security.Principal>?, engine: SSLEngine?): String? =
            if (keyType?.any { it.contains("RSA", ignoreCase = true) } == true) CLIENT_ALIAS else null
        override fun getCertificateChain(alias: String?): Array<X509Certificate>? =
            if (alias == CLIENT_ALIAS) arrayOf(identity.certificate) else null
        override fun getPrivateKey(alias: String?): PrivateKey? = if (alias == CLIENT_ALIAS) identity.privateKey else null
        override fun getServerAliases(keyType: String?, issuers: Array<out java.security.Principal>?): Array<String>? = null
        override fun chooseServerAlias(keyType: String?, issuers: Array<out java.security.Principal>?, socket: PlainSocket?): String? = null
        override fun chooseEngineServerAlias(keyType: String?, issuers: Array<out java.security.Principal>?, engine: SSLEngine?): String? = null

        companion object { private const val CLIENT_ALIAS = "tvremote-client" }
    }
}
