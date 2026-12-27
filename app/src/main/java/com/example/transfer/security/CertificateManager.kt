package com.example.transfer.security

import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.math.BigInteger
import java.net.InetAddress
import java.security.KeyPairGenerator
import java.security.KeyStore
import java.security.SecureRandom
import java.security.cert.X509Certificate
import java.util.Date
import javax.net.ssl.KeyManagerFactory
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLSocketFactory
import javax.net.ssl.TrustManager
import javax.net.ssl.X509TrustManager
import org.bouncycastle.asn1.x500.X500Name
import org.bouncycastle.asn1.x509.BasicConstraints
import org.bouncycastle.asn1.x509.ExtendedKeyUsage
import org.bouncycastle.asn1.x509.Extension
import org.bouncycastle.asn1.x509.GeneralName
import org.bouncycastle.asn1.x509.GeneralNames
import org.bouncycastle.asn1.x509.KeyPurposeId
import org.bouncycastle.asn1.x509.KeyUsage
import org.bouncycastle.cert.jcajce.JcaX509CertificateConverter
import org.bouncycastle.cert.jcajce.JcaX509v3CertificateBuilder
import org.bouncycastle.jce.provider.BouncyCastleProvider
import org.bouncycastle.operator.jcajce.JcaContentSignerBuilder

data class LocalTlsIdentity(
  val keyStore: KeyStore,
  val keyAlias: String,
  val storePassword: CharArray,
  val certificate: X509Certificate,
  val sha256Fingerprint: String,
  val sha256FingerprintBytes: ByteArray,
)

/**
 * Generates and manages a device-local self-signed X.509 v3 TLS identity using BouncyCastle
 * (compatible with Android minSdk 24+). Persists the keystore inside private `noBackupFilesDir`.
 */
class CertificateManager(
  private val storageDir: File,
) {
  private val keyStoreFile = File(storageDir, "locus_transfer_identity.p12")
  private val passwordFile = File(storageDir, "locus_transfer_identity.pw")

  private val lock = Any()

  fun loadOrCreateIdentity(sanIpAddresses: Set<String> = emptySet()): LocalTlsIdentity = synchronized(lock) {
    if (!storageDir.exists()) {
      storageDir.mkdirs()
    }
    val password = loadOrCreateStorePassword()
    if (keyStoreFile.exists()) {
      val loaded = runCatching { loadExisting(password) }.getOrNull()
      if (loaded != null && !isExpiringSoon(loaded.certificate)) {
        return loaded
      }
    }
    return generateAndPersist(password, sanIpAddresses)
  }

  /**
   * Generates an ephemeral in-memory identity (used for unit tests or temporary browser sessions
   * when binding to a newly assigned LAN IP).
   */
  fun generateEphemeralIdentity(sanIpAddresses: Set<String>): LocalTlsIdentity {
    val password = CryptoRandom.generateUrlSafeToken(24).toCharArray()
    return buildIdentity(password, sanIpAddresses)
  }

  fun createServerSslContext(identity: LocalTlsIdentity): SSLContext {
    val kmf = KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm())
    kmf.init(identity.keyStore, identity.storePassword)
    return SSLContext.getInstance("TLS").apply {
      init(kmf.keyManagers, null, SecureRandom())
    }
  }

  /**
   * Builds a pinned [SSLSocketFactory] and [X509TrustManager] that ONLY accepts a server certificate
   * matching [expectedSha256Fingerprint] (case-insensitive hex with or without colons).
   */
  fun createPinnedClientTls(expectedSha256Fingerprint: String): Pair<SSLSocketFactory, X509TrustManager> {
    val expectedNormalized = expectedSha256Fingerprint.replace(":", "").lowercase()
    val trustManager = object : X509TrustManager {
      override fun checkClientTrusted(chain: Array<out X509Certificate>?, authType: String?) {
        throw java.security.cert.CertificateException("Client certificates not supported")
      }

      override fun checkServerTrusted(chain: Array<out X509Certificate>?, authType: String?) {
        val leaf = chain?.firstOrNull()
          ?: throw java.security.cert.CertificateException("サーバー証明書が存在しません")
        val actual = CryptoRandom.sha256Hex(leaf.encoded).lowercase()
        if (!CryptoRandom.constantTimeEquals(expectedNormalized, actual)) {
          throw java.security.cert.CertificateException("サーバー証明書がピン留め情報と一致しません")
        }
      }

      override fun getAcceptedIssuers(): Array<X509Certificate> = emptyArray()
    }
    val sslContext = SSLContext.getInstance("TLS").apply {
      init(null, arrayOf<TrustManager>(trustManager), SecureRandom())
    }
    return sslContext.socketFactory to trustManager
  }

  private fun loadExisting(password: CharArray): LocalTlsIdentity {
    val ks = KeyStore.getInstance("PKCS12")
    FileInputStream(keyStoreFile).use { ks.load(it, password) }
    val cert = ks.getCertificate(KEY_ALIAS) as? X509Certificate
      ?: error("Missing identity certificate")
    val fpBytes = CryptoRandom.sha256(cert.encoded)
    return LocalTlsIdentity(
      keyStore = ks,
      keyAlias = KEY_ALIAS,
      storePassword = password,
      certificate = cert,
      sha256Fingerprint = CryptoRandom.formatColonFingerprint(fpBytes),
      sha256FingerprintBytes = fpBytes,
    )
  }

  private fun generateAndPersist(password: CharArray, sanIpAddresses: Set<String>): LocalTlsIdentity {
    val identity = buildIdentity(password, sanIpAddresses)
    val tmp = File(storageDir, "${keyStoreFile.name}.tmp")
    FileOutputStream(tmp).use { out ->
      identity.keyStore.store(out, password)
      out.fd.sync()
    }
    if (keyStoreFile.exists() && !keyStoreFile.delete()) {
      tmp.delete()
      throw java.io.IOException("Failed to replace existing TLS keystore")
    }
    if (!tmp.renameTo(keyStoreFile)) {
      tmp.delete()
      throw java.io.IOException("Failed to persist TLS keystore")
    }
    keyStoreFile.setReadable(false, false)
    keyStoreFile.setReadable(true, true)
    return identity
  }

  private fun buildIdentity(password: CharArray, sanIpAddresses: Set<String>): LocalTlsIdentity {
    val keyPairGen = KeyPairGenerator.getInstance("RSA")
    keyPairGen.initialize(2048, SecureRandom())
    val keyPair = keyPairGen.generateKeyPair()

    val now = System.currentTimeMillis()
    val notBefore = Date(now - 24L * 60L * 60L * 1000L)
    val notAfter = Date(now + VALIDITY_DAYS * 24L * 60L * 60L * 1000L)
    val serial = BigInteger(128, SecureRandom()).abs().add(BigInteger.ONE)
    val subject = X500Name("CN=Locus Local Transfer, O=Locus")

    val builder = JcaX509v3CertificateBuilder(
      subject,
      serial,
      notBefore,
      notAfter,
      subject,
      keyPair.public,
    )

    val generalNames = mutableListOf(
      GeneralName(GeneralName.dNSName, "localhost"),
      GeneralName(GeneralName.iPAddress, "127.0.0.1"),
    )
    for (ip in sanIpAddresses) {
      val parsed = runCatching { InetAddress.getByName(ip).hostAddress }.getOrNull() ?: continue
      generalNames.add(GeneralName(GeneralName.iPAddress, parsed))
    }
    builder.addExtension(
      Extension.basicConstraints,
      true,
      BasicConstraints(false),
    )
    builder.addExtension(
      Extension.keyUsage,
      true,
      KeyUsage(KeyUsage.digitalSignature or KeyUsage.keyEncipherment),
    )
    builder.addExtension(
      Extension.extendedKeyUsage,
      false,
      ExtendedKeyUsage(KeyPurposeId.id_kp_serverAuth),
    )
    builder.addExtension(
      Extension.subjectAlternativeName,
      false,
      GeneralNames(generalNames.toTypedArray()),
    )

    val signer = JcaContentSignerBuilder("SHA256WithRSA")
      .build(keyPair.private)
    val holder = builder.build(signer)
    val cert = JcaX509CertificateConverter()
      .setProvider(bcProvider)
      .getCertificate(holder)

    val ks = KeyStore.getInstance("PKCS12")
    ks.load(null, password)
    ks.setKeyEntry(KEY_ALIAS, keyPair.private, password, arrayOf(cert))

    val fpBytes = CryptoRandom.sha256(cert.encoded)
    return LocalTlsIdentity(
      keyStore = ks,
      keyAlias = KEY_ALIAS,
      storePassword = password,
      certificate = cert,
      sha256Fingerprint = CryptoRandom.formatColonFingerprint(fpBytes),
      sha256FingerprintBytes = fpBytes,
    )
  }

  private fun isExpiringSoon(cert: X509Certificate): Boolean {
    val thirtyDaysMs = 30L * 24L * 60L * 60L * 1000L
    return cert.notAfter.time - System.currentTimeMillis() < thirtyDaysMs
  }

  private fun loadOrCreateStorePassword(): CharArray {
    if (passwordFile.exists()) {
      val existing = runCatching { passwordFile.readText(Charsets.UTF_8).trim() }.getOrNull()
      if (!existing.isNullOrEmpty()) return existing.toCharArray()
    }
    val generated = CryptoRandom.generateUrlSafeToken(32)
    passwordFile.writeText(generated, Charsets.UTF_8)
    passwordFile.setReadable(false, false)
    passwordFile.setReadable(true, true)
    return generated.toCharArray()
  }

  companion object {
    const val KEY_ALIAS = "locus_transfer"
    private const val VALIDITY_DAYS = 825L
    private val bcProvider = BouncyCastleProvider()
  }
}
