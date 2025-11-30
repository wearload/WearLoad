package com.serhio.wearload

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import java.math.BigInteger
import java.security.KeyPairGenerator
import java.security.KeyStore
import java.security.PrivateKey
import java.security.cert.Certificate
import java.util.Calendar
import javax.security.auth.x500.X500Principal

object KeyStoreManager {

    private const val ANDROID_KEYSTORE = "AndroidKeyStore"
    private const val KEY_ALIAS = "adblib"

    fun getKey(context: Context): Pair<PrivateKey, Certificate>? {
        val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE)
        keyStore.load(null)

        if (!keyStore.containsAlias(KEY_ALIAS)) {
            generateKeyPair()
        }

        val entry = keyStore.getEntry(KEY_ALIAS, null) as? KeyStore.PrivateKeyEntry
        return entry?.let { it.privateKey to it.certificate }
    }

    private fun generateKeyPair() {
        val kpg = KeyPairGenerator.getInstance(
            KeyProperties.KEY_ALGORITHM_RSA, ANDROID_KEYSTORE)

        val start = Calendar.getInstance()
        val end = Calendar.getInstance()
        end.add(Calendar.YEAR, 30)

        val parameterSpec = KeyGenParameterSpec.Builder(
            KEY_ALIAS,
            KeyProperties.PURPOSE_SIGN or KeyProperties.PURPOSE_DECRYPT
        ).run {
            setCertificateSubject(X500Principal("CN=WearLoad"))
            setCertificateSerialNumber(BigInteger.valueOf(System.currentTimeMillis()))
            setCertificateNotBefore(start.time)
            setCertificateNotAfter(end.time)
            setDigests(
                // Allow "NONE" for raw RSA operations used by ADB pairing
                KeyProperties.DIGEST_NONE,
                KeyProperties.DIGEST_SHA256
            )
            setSignaturePaddings(KeyProperties.SIGNATURE_PADDING_RSA_PKCS1)
            setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            build()
        }

        kpg.initialize(parameterSpec)
        kpg.generateKeyPair()
    }
}
