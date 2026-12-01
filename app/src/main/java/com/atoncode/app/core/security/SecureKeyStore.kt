package com.atoncode.app.core.security

import android.content.Context
import android.content.SharedPreferences
import android.os.Build
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyInfo
import android.security.keystore.KeyProperties
import android.util.Base64
import java.nio.charset.StandardCharsets
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec

/**
 * Hardware-backed Android Keystore AES-256-GCM encryption for API keys and credentials.
 * Supports StrongBox with seamless TEE fallback, hardware-backing verification via KeyInfo,
 * and dual-tier authentication policies for interactive vs background service execution.
 */
open class SecureKeyStore(context: Context? = null) {

    private val appContext = context?.applicationContext

    private val vaultPrefs: SharedPreferences? by lazy {
        appContext?.getSharedPreferences(VAULT_PREFS_NAME, Context.MODE_PRIVATE)
    }

    enum class KeySecurityLevel(val label: String) {
        STRONGBOX("Hardware-backed (StrongBox Keymaster)"),
        TEE("Hardware-backed (Trusted Execution Environment)"),
        SOFTWARE("Software Emulated"),
        UNKNOWN("Unverified / Simulated")
    }

    enum class AuthenticationTier(val label: String) {
        BACKGROUND_SERVICE("Background-Safe (No interactive biometric required)"),
        INTERACTIVE_BIOMETRIC("Interactive Biometric Protected")
    }

    companion object {
        private const val KEYSTORE_PROVIDER = "AndroidKeyStore"
        const val KEY_ALIAS = "aton_code_api_key_master"
        const val BIOMETRIC_KEY_ALIAS = "aton_code_biometric_vault_key"
        private const val TRANSFORMATION = "AES/GCM/NoPadding"
        private const val GCM_TAG_LENGTH_BITS = 128
        private const val VAULT_PREFS_NAME = "aton_secure_key_vault"
        private const val KEY_PREFIX = "secret_"
    }

    fun getOrCreateSecretKey(
        alias: String = KEY_ALIAS,
        requireUserAuth: Boolean = false,
        authValiditySeconds: Int = -1
    ): SecretKey {
        val keyStore = KeyStore.getInstance(KEYSTORE_PROVIDER).apply { load(null) }
        val existingKey = keyStore.getKey(alias, null) as? SecretKey
        if (existingKey != null) return existingKey

        val keyGenerator = KeyGenerator.getInstance(
            KeyProperties.KEY_ALGORITHM_AES,
            KEYSTORE_PROVIDER
        )

        fun buildSpec(strongBox: Boolean): KeyGenParameterSpec {
            val builder = KeyGenParameterSpec.Builder(
                alias,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
            )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .setRandomizedEncryptionRequired(true)

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P && strongBox) {
                builder.setIsStrongBoxBacked(true)
            }

            if (requireUserAuth) {
                builder.setUserAuthenticationRequired(true)
                if (authValiditySeconds > 0) {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                        builder.setUserAuthenticationParameters(
                            authValiditySeconds,
                            KeyProperties.AUTH_BIOMETRIC_STRONG or KeyProperties.AUTH_DEVICE_CREDENTIAL
                        )
                    } else {
                        @Suppress("DEPRECATION")
                        builder.setUserAuthenticationValidityDurationSeconds(authValiditySeconds)
                    }
                }
            }
            return builder.build()
        }

        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                keyGenerator.init(buildSpec(strongBox = true))
                keyGenerator.generateKey()
            } else {
                keyGenerator.init(buildSpec(strongBox = false))
                keyGenerator.generateKey()
            }
        } catch (_: Exception) {
            keyGenerator.init(buildSpec(strongBox = false))
            keyGenerator.generateKey()
        }
    }

    fun getKeySecurityLevel(alias: String = KEY_ALIAS): KeySecurityLevel {
        return try {
            val keyStore = KeyStore.getInstance(KEYSTORE_PROVIDER).apply { load(null) }
            val secretKey = keyStore.getKey(alias, null) as? SecretKey ?: return KeySecurityLevel.UNKNOWN
            val factory = SecretKeyFactory.getInstance(secretKey.algorithm, KEYSTORE_PROVIDER)
            val keyInfo = factory.getKeySpec(secretKey, KeyInfo::class.java) as? KeyInfo ?: return KeySecurityLevel.UNKNOWN

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                when (keyInfo.securityLevel) {
                    KeyProperties.SECURITY_LEVEL_STRONGBOX -> KeySecurityLevel.STRONGBOX
                    KeyProperties.SECURITY_LEVEL_TRUSTED_ENVIRONMENT -> KeySecurityLevel.TEE
                    else -> if (keyInfo.isInsideSecureHardware) KeySecurityLevel.TEE else KeySecurityLevel.SOFTWARE
                }
            } else {
                if (keyInfo.isInsideSecureHardware) KeySecurityLevel.TEE else KeySecurityLevel.SOFTWARE
            }
        } catch (_: Exception) {
            KeySecurityLevel.UNKNOWN
        }
    }

    fun isHardwareBacked(alias: String = KEY_ALIAS): Boolean {
        val level = getKeySecurityLevel(alias)
        return level == KeySecurityLevel.STRONGBOX || level == KeySecurityLevel.TEE
    }

    fun isStrongBoxBacked(alias: String = KEY_ALIAS): Boolean {
        return getKeySecurityLevel(alias) == KeySecurityLevel.STRONGBOX
    }

    fun encrypt(plaintext: String): String {
        if (plaintext.isEmpty()) return ""
        val chars = plaintext.toCharArray()
        return try {
            encryptChars(chars, KEY_ALIAS)
        } finally {
            java.util.Arrays.fill(chars, '\u0000')
        }
    }

    fun encryptChars(plainChars: CharArray, alias: String = KEY_ALIAS): String {
        if (plainChars.isEmpty()) return ""
        val cipher = Cipher.getInstance(TRANSFORMATION)
        val requireAuth = alias == BIOMETRIC_KEY_ALIAS
        cipher.init(Cipher.ENCRYPT_MODE, getOrCreateSecretKey(alias = alias, requireUserAuth = requireAuth))
        return encryptWithCipher(plainChars, cipher)
    }

    fun getCipherForBiometricEncryption(authValiditySeconds: Int = -1): Cipher {
        val key = getOrCreateSecretKey(
            alias = BIOMETRIC_KEY_ALIAS,
            requireUserAuth = true,
            authValiditySeconds = authValiditySeconds
        )
        return Cipher.getInstance(TRANSFORMATION).apply {
            init(Cipher.ENCRYPT_MODE, key)
        }
    }

    fun getCipherForBiometricDecryption(keyId: String, authValiditySeconds: Int = -1): Cipher? {
        val encryptedPayload = vaultPrefs?.getString("$KEY_PREFIX$keyId", null).orEmpty()
        if (encryptedPayload.isEmpty()) return null
        val parts = encryptedPayload.split(":")
        if (parts.size != 2) return null
        return try {
            val iv = Base64.decode(parts[0], Base64.NO_WRAP)
            val key = getOrCreateSecretKey(
                alias = BIOMETRIC_KEY_ALIAS,
                requireUserAuth = true,
                authValiditySeconds = authValiditySeconds
            )
            Cipher.getInstance(TRANSFORMATION).apply {
                init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(GCM_TAG_LENGTH_BITS, iv))
            }
        } catch (_: Exception) {
            null
        }
    }

    fun encryptWithCipher(plainChars: CharArray, cipher: Cipher): String {
        if (plainChars.isEmpty()) return ""
        val charBuf = java.nio.CharBuffer.wrap(plainChars)
        val byteBuf = StandardCharsets.UTF_8.encode(charBuf)
        val plainBytes = ByteArray(byteBuf.remaining())
        return try {
            byteBuf.get(plainBytes)
            val iv = Base64.encodeToString(cipher.iv, Base64.NO_WRAP)
            val encryptedBytes = cipher.doFinal(plainBytes)
            val payload = Base64.encodeToString(encryptedBytes, Base64.NO_WRAP)
            "$iv:$payload"
        } finally {
            java.util.Arrays.fill(plainBytes, 0.toByte())
            if (byteBuf.hasArray()) {
                java.util.Arrays.fill(byteBuf.array(), 0.toByte())
            }
        }
    }

    fun decrypt(encryptedPayload: String): String {
        val chars = decryptToChars(encryptedPayload, KEY_ALIAS)
        return try {
            if (chars.isEmpty()) "" else String(chars)
        } finally {
            java.util.Arrays.fill(chars, '\u0000')
        }
    }

    fun decryptToChars(encryptedPayload: String, alias: String = KEY_ALIAS): CharArray {
        if (encryptedPayload.isEmpty()) return CharArray(0)
        val parts = encryptedPayload.split(":")
        if (parts.size != 2) return CharArray(0)
        return try {
            val iv = Base64.decode(parts[0], Base64.NO_WRAP)
            val cipherBytes = Base64.decode(parts[1], Base64.NO_WRAP)
            val cipher = Cipher.getInstance(TRANSFORMATION)
            val spec = GCMParameterSpec(GCM_TAG_LENGTH_BITS, iv)
            val requireAuth = alias == BIOMETRIC_KEY_ALIAS
            cipher.init(Cipher.DECRYPT_MODE, getOrCreateSecretKey(alias = alias, requireUserAuth = requireAuth), spec)
            decryptWithCipherToChars(cipherBytes, cipher)
        } catch (_: Exception) {
            CharArray(0)
        }
    }

    fun decryptPayloadWithCipherToChars(encryptedPayload: String, cipher: Cipher): CharArray {
        if (encryptedPayload.isEmpty()) return CharArray(0)
        val parts = encryptedPayload.split(":")
        if (parts.size != 2) return CharArray(0)
        return try {
            val cipherBytes = Base64.decode(parts[1], Base64.NO_WRAP)
            decryptWithCipherToChars(cipherBytes, cipher)
        } catch (_: Exception) {
            CharArray(0)
        }
    }

    private fun decryptWithCipherToChars(cipherBytes: ByteArray, cipher: Cipher): CharArray {
        val plainBytes = cipher.doFinal(cipherBytes)
        val decodedChars = StandardCharsets.UTF_8.decode(java.nio.ByteBuffer.wrap(plainBytes))
        return try {
            val out = CharArray(decodedChars.remaining())
            decodedChars.get(out)
            out
        } finally {
            java.util.Arrays.fill(plainBytes, 0.toByte())
            if (decodedChars.hasArray()) {
                java.util.Arrays.fill(decodedChars.array(), '\u0000')
            }
        }
    }

    open fun storeSecret(
        keyId: String,
        rawSecret: String,
        tier: AuthenticationTier = AuthenticationTier.BACKGROUND_SERVICE
    ): Boolean {
        val trimmed = rawSecret.trim()
        if (trimmed.isEmpty()) return false
        val chars = trimmed.toCharArray()
        return try {
            storeSecretChars(keyId, chars, tier)
        } finally {
            java.util.Arrays.fill(chars, '\u0000')
        }
    }

    fun storeSecretChars(
        keyId: String,
        secretChars: CharArray,
        tier: AuthenticationTier = AuthenticationTier.BACKGROUND_SERVICE
    ): Boolean {
        val prefs = vaultPrefs ?: return false
        if (secretChars.isEmpty()) return false
        val alias = when (tier) {
            AuthenticationTier.BACKGROUND_SERVICE -> KEY_ALIAS
            AuthenticationTier.INTERACTIVE_BIOMETRIC -> BIOMETRIC_KEY_ALIAS
        }
        return try {
            val encrypted = encryptChars(secretChars, alias)
            if (encrypted.isEmpty()) false else prefs.edit().putString("$KEY_PREFIX$keyId", encrypted).commit()
        } catch (_: Exception) {
            false
        }
    }

    fun storeBiometricSecret(keyId: String, secretChars: CharArray, authenticatedCipher: Cipher): Boolean {
        val prefs = vaultPrefs ?: return false
        if (secretChars.isEmpty()) return false
        return try {
            val encrypted = encryptWithCipher(secretChars, authenticatedCipher)
            if (encrypted.isEmpty()) false else prefs.edit().putString("$KEY_PREFIX$keyId", encrypted).commit()
        } finally {
            java.util.Arrays.fill(secretChars, '\u0000')
        }
    }

    open fun retrieveSecret(
        keyId: String,
        tier: AuthenticationTier = AuthenticationTier.BACKGROUND_SERVICE
    ): String {
        val chars = retrieveSecretChars(keyId, tier)
        return try {
            if (chars.isEmpty()) "" else String(chars)
        } finally {
            java.util.Arrays.fill(chars, '\u0000')
        }
    }

    fun retrieveSecretChars(
        keyId: String,
        tier: AuthenticationTier = AuthenticationTier.BACKGROUND_SERVICE
    ): CharArray {
        val prefs = vaultPrefs ?: return CharArray(0)
        val encrypted = prefs.getString("$KEY_PREFIX$keyId", null).orEmpty()
        if (encrypted.isEmpty()) return CharArray(0)
        val alias = when (tier) {
            AuthenticationTier.BACKGROUND_SERVICE -> KEY_ALIAS
            AuthenticationTier.INTERACTIVE_BIOMETRIC -> BIOMETRIC_KEY_ALIAS
        }
        return decryptToChars(encrypted, alias)
    }

    fun retrieveBiometricSecretChars(keyId: String, authenticatedCipher: Cipher): CharArray {
        val prefs = vaultPrefs ?: return CharArray(0)
        val encrypted = prefs.getString("$KEY_PREFIX$keyId", null).orEmpty()
        return if (encrypted.isEmpty()) CharArray(0) else decryptPayloadWithCipherToChars(encrypted, authenticatedCipher)
    }

    inline fun <T> withDecryptedSecret(
        keyId: String,
        tier: AuthenticationTier = AuthenticationTier.BACKGROUND_SERVICE,
        block: (CharArray) -> T
    ): T {
        val chars = retrieveSecretChars(keyId, tier)
        return try {
            block(chars)
        } finally {
            java.util.Arrays.fill(chars, '\u0000')
        }
    }

    open fun deleteSecret(keyId: String) {
        vaultPrefs?.edit()?.remove("$KEY_PREFIX$keyId")?.apply()
    }

    open fun maskKey(rawKey: String): String {
        val trimmed = rawKey.trim()
        if (trimmed.length <= 8) return "••••••••"
        val prefix = trimmed.take(4)
        val suffix = trimmed.takeLast(4)
        return "$prefix••••$suffix"
    }
}
