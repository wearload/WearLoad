package com.serhio.wearload.adb

import android.content.Context
import android.util.Base64
import io.github.muntashirakon.adb.AbsAdbConnectionManager
import org.bouncycastle.asn1.x500.X500Name
import org.bouncycastle.cert.jcajce.JcaX509v3CertificateBuilder
import org.bouncycastle.operator.jcajce.JcaContentSignerBuilder
import java.io.ByteArrayInputStream
import java.math.BigInteger
import java.security.*
import java.security.cert.Certificate
import java.security.cert.CertificateFactory
import java.security.spec.PKCS8EncodedKeySpec
import java.util.*

class AdbManager private constructor(private val context: Context) : AbsAdbConnectionManager() {

    private var privateKey: PrivateKey? = null
    private var certificate: Certificate? = null

    init {
        // Try to load keys from persistent storage, generate new ones if not found.
        if (!loadKeys()) {
            generateAndStoreKeys()
        }
    }

    private fun loadKeys(): Boolean {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val privateKeyB64 = prefs.getString(KEY_PRIVATE, null)
        val certificateB64 = prefs.getString(KEY_CERTIFICATE, null)

        if (privateKeyB64 == null || certificateB64 == null) {
            return false
        }

        return try {
            val decodedPrivateKey = Base64.decode(privateKeyB64, Base64.DEFAULT)
            val keyFactory = KeyFactory.getInstance("RSA")
            privateKey = keyFactory.generatePrivate(PKCS8EncodedKeySpec(decodedPrivateKey))

            val decodedCertificate = Base64.decode(certificateB64, Base64.DEFAULT)
            val certFactory = CertificateFactory.getInstance("X.509")
            certificate = certFactory.generateCertificate(ByteArrayInputStream(decodedCertificate))
            true
        } catch (e: Exception) {
            e.printStackTrace()
            // If loading fails, we'll generate new keys
            false
        }
    }

    private fun saveKeys() {
        if (privateKey == null || certificate == null) return

        try {
            val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit()
            val privateKeyB64 = Base64.encodeToString(privateKey!!.encoded, Base64.DEFAULT)
            val certificateB64 = Base64.encodeToString(certificate!!.encoded, Base64.DEFAULT)
            prefs.putString(KEY_PRIVATE, privateKeyB64)
            prefs.putString(KEY_CERTIFICATE, certificateB64)
            prefs.apply()
        } catch (e: Exception) {
            // TODO: Handle key storage error
            e.printStackTrace()
        }
    }

    private fun generateAndStoreKeys() {
        try {
            // Add BouncyCastle as a security provider
            Security.addProvider(org.bouncycastle.jce.provider.BouncyCastleProvider())

            val keyPairGenerator = KeyPairGenerator.getInstance("RSA")
            keyPairGenerator.initialize(2048, SecureRandom.getInstance("SHA1PRNG"))
            val keyPair = keyPairGenerator.generateKeyPair()
            privateKey = keyPair.private
            val publicKey = keyPair.public

            // Generate self-signed certificate using BouncyCastle
            val subject = X500Name("CN=WearLoad")
            val serial = BigInteger.valueOf(System.currentTimeMillis())
            val notBefore = Date()
            val notAfter = Date(System.currentTimeMillis() + 365 * 24 * 60 * 60 * 1000L) // 1 year

            val certBuilder = JcaX509v3CertificateBuilder(subject, serial, notBefore, notAfter, subject, publicKey)
            val signer = JcaContentSignerBuilder("SHA256WithRSA").build(privateKey)

            val certHolder = certBuilder.build(signer)
            certificate = CertificateFactory.getInstance("X.509").generateCertificate(ByteArrayInputStream(certHolder.encoded))

            // Save the newly generated keys
            saveKeys()
        } catch (e: Exception) {
            // TODO: Handle key generation error
            e.printStackTrace()
        }
    }

    override fun getPrivateKey(): PrivateKey {
        return privateKey ?: throw IllegalStateException("Private key not initialized")
    }

    override fun getCertificate(): Certificate {
        return certificate ?: throw IllegalStateException("Certificate not initialized")
    }

    override fun getDeviceName(): String {
        return "WearLoad"
    }

    companion object {
        private const val PREFS_NAME = "adb_keys"
        private const val KEY_PRIVATE = "private_key"
        private const val KEY_CERTIFICATE = "certificate"

        @Volatile
        private var INSTANCE: AdbManager? = null

        fun getInstance(context: Context): AdbManager {
            return INSTANCE ?: synchronized(this) {
                val instance = AdbManager(context.applicationContext)
                INSTANCE = instance
                instance
            }
        }
    }
}
