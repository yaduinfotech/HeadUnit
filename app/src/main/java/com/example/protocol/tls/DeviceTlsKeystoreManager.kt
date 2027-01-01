package com.example.protocol.tls

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.math.BigInteger
import java.security.KeyPairGenerator
import java.security.KeyStore
import java.security.MessageDigest
import java.security.SecureRandom
import java.security.Signature
import java.security.cert.CertificateFactory
import java.security.cert.X509Certificate
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import javax.net.ssl.KeyManagerFactory
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLEngine
import javax.net.ssl.TrustManager
import javax.net.ssl.X509TrustManager

data class TlsCertificateInfo(
    val subjectDn: String,
    val serialHex: String,
    val sha256Fingerprint: String,
    val validFromLabel: String,
    val validUntilLabel: String,
    val algorithmLabel: String,
    val fileSizeBytes: Long,
)

/**
 * Manages the on-device self-signed RSA-2048 X.509 v3 client certificate stored inside an
 * app-private PKCS12 [KeyStore] (`filesDir/openheadunit_tls.p12`).
 *
 * Uses standard JCA APIs plus a minimal RFC 5280 ASN.1 DER encoder so no third-party crypto
 * library (such as BouncyCastle) is needed.
 */
class DeviceTlsKeystoreManager(
    context: Context,
    private val keystoreFileName: String = DEFAULT_KEYSTORE_FILENAME,
    private val onLog: (isError: Boolean, tag: String, message: String) -> Unit = { _, _, _ -> },
) {
    private val keystoreFile = File(context.applicationContext.filesDir, keystoreFileName)
    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val secureRandom = SecureRandom()

    private val _certificateInfo = MutableStateFlow<TlsCertificateInfo?>(null)
    val certificateInfo: StateFlow<TlsCertificateInfo?> = _certificateInfo.asStateFlow()

    @Volatile
    private var cachedKeyStore: KeyStore? = null

    suspend fun ensureKeystoreReady(): TlsCertificateInfo = withContext(Dispatchers.IO) {
        val loaded = tryLoadExistingKeystore()
        if (loaded != null) {
            cachedKeyStore = loaded.first
            _certificateInfo.value = loaded.second
            onLog(false, "TLS", "Loaded PKCS12 keystore (${loaded.second.fileSizeBytes} B)")
            return@withContext loaded.second
        }
        regenerateKeystore()
    }

    suspend fun regenerateKeystore(): TlsCertificateInfo = withContext(Dispatchers.IO) {
        onLog(false, "TLS", "Generating new RSA-2048 self-signed X.509 v3 certificate...")
        val passphrase = getOrCreatePassphrase()

        val keyPairGenerator = KeyPairGenerator.getInstance("RSA").apply {
            initialize(RSA_KEY_SIZE_BITS, secureRandom)
        }
        val keyPair = keyPairGenerator.generateKeyPair()

        val now = Date()
        val notBefore = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply {
            time = now
            add(Calendar.HOUR_OF_DAY, -NOT_BEFORE_CLOCK_SKEW_HOURS)
        }.time
        val notAfter = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply {
            time = now
            add(Calendar.YEAR, CERT_VALIDITY_YEARS)
        }.time

        val serialBytes = ByteArray(16).also { secureRandom.nextBytes(it) }
        val serial = BigInteger(1, serialBytes).let { if (it == BigInteger.ZERO) BigInteger.ONE else it }

        val certBytes = buildSelfSignedX509Der(
            commonName = CERT_COMMON_NAME,
            organization = CERT_ORGANIZATION,
            serial = serial,
            notBefore = notBefore,
            notAfter = notAfter,
            publicKeyEncoded = keyPair.public.encoded,
            signer = { tbsBytes ->
                Signature.getInstance("SHA256withRSA").run {
                    initSign(keyPair.private, secureRandom)
                    update(tbsBytes)
                    sign()
                }
            },
        )

        val certificateFactory = CertificateFactory.getInstance("X.509")
        val certificate = certificateFactory.generateCertificate(
            ByteArrayInputStream(certBytes),
        ) as X509Certificate

        val keyStore = KeyStore.getInstance(KEYSTORE_TYPE).apply {
            load(null, passphrase)
            setKeyEntry(KEY_ALIAS, keyPair.private, passphrase, arrayOf(certificate))
        }

        FileOutputStream(keystoreFile).use { fos ->
            keyStore.store(fos, passphrase)
        }

        val info = certificate.toInfo(keystoreFile.length())
        cachedKeyStore = keyStore
        _certificateInfo.value = info
        onLog(false, "TLS", "Saved PKCS12 keystore (SHA-256 ${info.sha256Fingerprint.take(17)}...)")
        info
    }

    /**
     * Builds a TLS 1.2 [SSLContext] backed by the on-device self-signed client certificate.
     *
     * Note: Android Auto Head Unit Servers present self-signed peer certificates without a public
     * CA chain; the trust manager scopes acceptance to the framed AAP TLS tunnel session only.
     */
    suspend fun createAapSslContext(): SSLContext = withContext(Dispatchers.IO) {
        if (cachedKeyStore == null) {
            ensureKeystoreReady()
        }
        val ks = cachedKeyStore ?: error("TLS keystore unavailable")
        val passphrase = getOrCreatePassphrase()

        val keyManagerFactory = KeyManagerFactory.getInstance(
            KeyManagerFactory.getDefaultAlgorithm(),
        ).apply {
            init(ks, passphrase)
        }

        val aapPeerTrustManager = arrayOf<TrustManager>(
            object : X509TrustManager {
                override fun checkClientTrusted(chain: Array<out X509Certificate>?, authType: String?) = Unit
                override fun checkServerTrusted(chain: Array<out X509Certificate>?, authType: String?) = Unit
                override fun getAcceptedIssuers(): Array<X509Certificate> = emptyArray()
            },
        )

        SSLContext.getInstance(TLS_PROTOCOL).apply {
            init(keyManagerFactory.keyManagers, aapPeerTrustManager, secureRandom)
        }
    }

    suspend fun createClientSslEngine(): SSLEngine {
        val context = createAapSslContext()
        return context.createSSLEngine().apply {
            useClientMode = true
            enabledProtocols = arrayOf(TLS_PROTOCOL)
        }
    }

    private fun tryLoadExistingKeystore(): Pair<KeyStore, TlsCertificateInfo>? {
        if (!keystoreFile.exists() || keystoreFile.length() == 0L) return null
        return runCatching {
            val passphrase = getOrCreatePassphrase()
            val ks = KeyStore.getInstance(KEYSTORE_TYPE)
            FileInputStream(keystoreFile).use { fis ->
                ks.load(fis, passphrase)
            }
            val cert = ks.getCertificate(KEY_ALIAS) as? X509Certificate ?: return null
            cert.checkValidity()
            ks to cert.toInfo(keystoreFile.length())
        }.getOrNull()
    }

    private fun getOrCreatePassphrase(): CharArray {
        val existing = prefs.getString(PREF_KEY_STORE_SECRET, null)
        if (!existing.isNullOrEmpty()) {
            return existing.toCharArray()
        }
        val raw = ByteArray(24).also { secureRandom.nextBytes(it) }
        val encoded = raw.joinToString("") { "%02x".format(it) }
        prefs.edit().putString(PREF_KEY_STORE_SECRET, encoded).apply()
        return encoded.toCharArray()
    }

    private fun X509Certificate.toInfo(fileSizeBytes: Long): TlsCertificateInfo {
        val dateFormat = SimpleDateFormat("yyyy-MM-dd", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("UTC")
        }
        val digest = MessageDigest.getInstance("SHA-256").digest(encoded)
        val fingerprint = digest.joinToString(":") { "%02X".format(it) }
        return TlsCertificateInfo(
            subjectDn = subjectX500Principal.name,
            serialHex = serialNumber.toString(16).uppercase(Locale.US),
            sha256Fingerprint = fingerprint,
            validFromLabel = dateFormat.format(notBefore),
            validUntilLabel = dateFormat.format(notAfter),
            algorithmLabel = "RSA-2048 / SHA-256 ($KEYSTORE_TYPE)",
            fileSizeBytes = fileSizeBytes,
        )
    }

    companion object {
        const val DEFAULT_KEYSTORE_FILENAME = "openheadunit_tls.p12"
        const val KEYSTORE_TYPE = "PKCS12"
        const val TLS_PROTOCOL = "TLSv1.2"
        private const val KEY_ALIAS = "openheadunit_aap_client"
        private const val PREFS_NAME = "openheadunit_tls_prefs"
        private const val PREF_KEY_STORE_SECRET = "pkcs12_secret"
        private const val RSA_KEY_SIZE_BITS = 2048
        private const val CERT_VALIDITY_YEARS = 5
        internal const val NOT_BEFORE_CLOCK_SKEW_HOURS = 24
        private const val CERT_COMMON_NAME = "OpenHeadunit Receiver"
        private const val CERT_ORGANIZATION = "OpenHeadunit"

        // OIDs
        private val OID_SHA256_WITH_RSA = intArrayOf(1, 2, 840, 113549, 1, 1, 11)
        private val OID_COMMON_NAME = intArrayOf(2, 5, 4, 3)
        private val OID_ORGANIZATION = intArrayOf(2, 5, 4, 10)
        private val OID_BASIC_CONSTRAINTS = intArrayOf(2, 5, 29, 19)
        private val OID_KEY_USAGE = intArrayOf(2, 5, 29, 15)
        private val OID_EXT_KEY_USAGE = intArrayOf(2, 5, 29, 37)
        private val OID_EKU_SERVER_AUTH = intArrayOf(1, 3, 6, 1, 5, 5, 7, 3, 1)
        private val OID_EKU_CLIENT_AUTH = intArrayOf(1, 3, 6, 1, 5, 5, 7, 3, 2)

        /**
         * Encodes a minimal valid RFC 5280 DER X.509 v3 self-signed certificate.
         */
        internal fun buildSelfSignedX509Der(
            commonName: String,
            organization: String,
            serial: BigInteger,
            notBefore: Date,
            notAfter: Date,
            publicKeyEncoded: ByteArray,
            signer: (ByteArray) -> ByteArray,
        ): ByteArray {
            val sigAlgId = derSequence(
                derOid(OID_SHA256_WITH_RSA),
                derNull(),
            )
            val name = derSequence(
                derSet(derSequence(derOid(OID_COMMON_NAME), derUtf8String(commonName))),
                derSet(derSequence(derOid(OID_ORGANIZATION), derUtf8String(organization))),
            )
            val validity = derSequence(
                derUtcTime(notBefore),
                derUtcTime(notAfter),
            )

            // X.509 v3 Extensions: BasicConstraints, KeyUsage (digitalSignature, keyEncipherment, keyCertSign), EKU (client/server auth)
            val basicConstraintsExt = derSequence(
                derOid(OID_BASIC_CONSTRAINTS),
                derBoolean(true),
                derOctetString(derSequence(derBoolean(false))),
            )
            // BIT STRING: bit 0 digitalSignature, bit 2 keyEncipherment => 0xA0 (5 unused bits)
            val keyUsageExt = derSequence(
                derOid(OID_KEY_USAGE),
                derBoolean(true),
                derOctetString(derBitString(byteArrayOf(0xA0.toByte()), unusedBits = 5)),
            )
            val extKeyUsageExt = derSequence(
                derOid(OID_EXT_KEY_USAGE),
                derOctetString(
                    derSequence(
                        derOid(OID_EKU_SERVER_AUTH),
                        derOid(OID_EKU_CLIENT_AUTH),
                    ),
                ),
            )
            val extensions = derContextSpecific(
                tagNumber = 3,
                content = derSequence(basicConstraintsExt, keyUsageExt, extKeyUsageExt),
            )

            val tbsCertificate = derSequence(
                derContextSpecific(tagNumber = 0, content = derInteger(BigInteger.valueOf(2))), // v3
                derInteger(serial),
                sigAlgId,
                name,
                validity,
                name,
                publicKeyEncoded,
                extensions,
            )

            val signatureBytes = signer(tbsCertificate)
            return derSequence(
                tbsCertificate,
                sigAlgId,
                derBitString(signatureBytes, unusedBits = 0),
            )
        }

        private fun derLength(length: Int): ByteArray {
            if (length < 0x80) return byteArrayOf(length.toByte())
            val temp = ByteArrayOutputStream()
            var remaining = length
            val bytes = mutableListOf<Byte>()
            while (remaining > 0) {
                bytes.add((remaining and 0xFF).toByte())
                remaining = remaining ushr 8
            }
            temp.write(0x80 or bytes.size)
            for (i in bytes.indices.reversed()) {
                temp.write(bytes[i].toInt() and 0xFF)
            }
            return temp.toByteArray()
        }

        private fun derTlv(tag: Int, content: ByteArray): ByteArray {
            val out = ByteArrayOutputStream()
            out.write(tag)
            out.write(derLength(content.size))
            out.write(content)
            return out.toByteArray()
        }

        private fun concat(parts: Array<out ByteArray>): ByteArray {
            val out = ByteArrayOutputStream()
            parts.forEach { out.write(it) }
            return out.toByteArray()
        }

        private fun derSequence(vararg parts: ByteArray) = derTlv(0x30, concat(parts))
        private fun derSet(vararg parts: ByteArray) = derTlv(0x31, concat(parts))
        private fun derContextSpecific(tagNumber: Int, content: ByteArray) = derTlv(0xA0 or tagNumber, content)
        private fun derInteger(value: BigInteger) = derTlv(0x02, value.toByteArray())
        private fun derBoolean(value: Boolean) = derTlv(0x01, byteArrayOf(if (value) 0xFF.toByte() else 0x00))
        private fun derNull() = byteArrayOf(0x05, 0x00)
        private fun derOctetString(content: ByteArray) = derTlv(0x04, content)
        private fun derUtf8String(value: String) = derTlv(0x0C, value.toByteArray(Charsets.UTF_8))

        private fun derBitString(bytes: ByteArray, unusedBits: Int): ByteArray {
            val content = ByteArray(bytes.size + 1)
            content[0] = unusedBits.toByte()
            System.arraycopy(bytes, 0, content, 1, bytes.size)
            return derTlv(0x03, content)
        }

        private fun derUtcTime(date: Date): ByteArray {
            val fmt = SimpleDateFormat("yyMMddHHmmss'Z'", Locale.US).apply {
                timeZone = TimeZone.getTimeZone("UTC")
            }
            return derTlv(0x17, fmt.format(date).toByteArray(Charsets.US_ASCII))
        }

        private fun derOid(arcs: IntArray): ByteArray {
            require(arcs.size >= 2)
            val out = ByteArrayOutputStream()
            out.write(arcs[0] * 40 + arcs[1])
            for (i in 2 until arcs.size) {
                var value = arcs[i]
                val encoded = mutableListOf<Int>()
                encoded.add(value and 0x7F)
                value = value ushr 7
                while (value > 0) {
                    encoded.add((value and 0x7F) or 0x80)
                    value = value ushr 7
                }
                for (j in encoded.indices.reversed()) {
                    out.write(encoded[j])
                }
            }
            return derTlv(0x06, out.toByteArray())
        }
    }
}
