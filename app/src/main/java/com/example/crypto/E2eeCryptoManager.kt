package com.example.crypto

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.nio.charset.StandardCharsets
import java.security.KeyFactory
import java.security.KeyPair
import java.security.KeyPairGenerator
import java.security.KeyStore
import java.security.MessageDigest
import java.security.PrivateKey
import java.security.PublicKey
import java.security.SecureRandom
import java.security.spec.ECGenParameterSpec
import java.security.spec.PKCS8EncodedKeySpec
import java.security.spec.X509EncodedKeySpec
import javax.crypto.Cipher
import javax.crypto.KeyAgreement
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

data class EncryptedPayload(
  val ciphertext: String,
  val iv: String,
)

class E2eeCryptoManager(context: Context) {
  private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
  private val random = SecureRandom()

  fun getOrCreatePublicKeyBase64(uid: String): String {
    val existing = prefs.getString(publicKeyPref(uid), null)
    val existingPriv = prefs.getString(privateKeyPref(uid), null)
    if (!existing.isNullOrBlank() && !existingPriv.isNullOrBlank()) {
      return existing
    }
    val keyPair = generateEcKeyPair()
    val pubBase64 = Base64.encodeToString(keyPair.public.encoded, Base64.NO_WRAP)
    val wrappedPrivate = wrapWithKeystore(uid, keyPair.private.encoded)
    prefs.edit()
      .putString(publicKeyPref(uid), pubBase64)
      .putString(privateKeyPref(uid), wrappedPrivate)
      .apply()
    return pubBase64
  }

  fun computeFingerprint(publicKeyBase64: String): String {
    val bytes = Base64.decode(publicKeyBase64, Base64.NO_WRAP)
    val digest = MessageDigest.getInstance("SHA-256").digest(bytes)
    return digest.take(12).joinToString(":") { "%02X".format(it) }
  }

  fun encryptMessage(
    myUid: String,
    peerPublicKeyBase64: String,
    plaintext: String,
    associatedData: String,
  ): EncryptedPayload {
    val privateKey = loadPrivateKey(myUid)
    val peerPublicKey = decodePublicKey(peerPublicKeyBase64)
    val aesKey = deriveSharedAesKey(privateKey, peerPublicKey)
    val iv = ByteArray(GCM_IV_LENGTH).also(random::nextBytes)
    val cipher = Cipher.getInstance(AES_GCM_TRANSFORMATION)
    cipher.init(Cipher.ENCRYPT_MODE, aesKey, GCMParameterSpec(GCM_TAG_BITS, iv))
    cipher.updateAAD(associatedData.toByteArray(StandardCharsets.UTF_8))
    val ciphertext = cipher.doFinal(plaintext.toByteArray(StandardCharsets.UTF_8))
    return EncryptedPayload(
      ciphertext = Base64.encodeToString(ciphertext, Base64.NO_WRAP),
      iv = Base64.encodeToString(iv, Base64.NO_WRAP),
    )
  }

  fun decryptMessage(
    myUid: String,
    peerPublicKeyBase64: String,
    ciphertextBase64: String,
    ivBase64: String,
    associatedData: String,
  ): Result<String> = runCatching {
    val privateKey = loadPrivateKey(myUid)
    val peerPublicKey = decodePublicKey(peerPublicKeyBase64)
    val aesKey = deriveSharedAesKey(privateKey, peerPublicKey)
    val iv = Base64.decode(ivBase64, Base64.NO_WRAP)
    val ciphertext = Base64.decode(ciphertextBase64, Base64.NO_WRAP)
    val cipher = Cipher.getInstance(AES_GCM_TRANSFORMATION)
    cipher.init(Cipher.DECRYPT_MODE, aesKey, GCMParameterSpec(GCM_TAG_BITS, iv))
    cipher.updateAAD(associatedData.toByteArray(StandardCharsets.UTF_8))
    val plaintextBytes = cipher.doFinal(ciphertext)
    String(plaintextBytes, StandardCharsets.UTF_8)
  }

  private fun generateEcKeyPair(): KeyPair {
    val generator = KeyPairGenerator.getInstance(EC_ALGORITHM)
    generator.initialize(ECGenParameterSpec(EC_CURVE), random)
    return generator.generateKeyPair()
  }

  private fun loadPrivateKey(uid: String): PrivateKey {
    val wrapped = prefs.getString(privateKeyPref(uid), null)
      ?: error("Local private key missing for user")
    val pkcs8Bytes = unwrapWithKeystore(uid, wrapped)
    return KeyFactory.getInstance(EC_ALGORITHM).generatePrivate(PKCS8EncodedKeySpec(pkcs8Bytes))
  }

  private fun decodePublicKey(base64: String): PublicKey {
    val bytes = Base64.decode(base64, Base64.NO_WRAP)
    return KeyFactory.getInstance(EC_ALGORITHM).generatePublic(X509EncodedKeySpec(bytes))
  }

  private fun deriveSharedAesKey(privateKey: PrivateKey, peerPublicKey: PublicKey): SecretKeySpec {
    val agreement = KeyAgreement.getInstance(ECDH_ALGORITHM)
    agreement.init(privateKey)
    agreement.doPhase(peerPublicKey, true)
    val sharedSecret = agreement.generateSecret()
    val derived = MessageDigest.getInstance("SHA-256").digest(sharedSecret)
    return SecretKeySpec(derived, AES_ALGORITHM)
  }

  private fun getOrCreateWrapperKey(uid: String): SecretKey {
    val alias = "$KEYSTORE_ALIAS_PREFIX$uid"
    val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
    val existing = keyStore.getKey(alias, null)
    if (existing is SecretKey) return existing
    val keyGenerator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
    val spec = KeyGenParameterSpec.Builder(
      alias,
      KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
    )
      .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
      .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
      .setKeySize(256)
      .build()
    keyGenerator.init(spec)
    return keyGenerator.generateKey()
  }

  private fun wrapWithKeystore(uid: String, raw: ByteArray): String {
    val cipher = Cipher.getInstance(AES_GCM_TRANSFORMATION)
    cipher.init(Cipher.ENCRYPT_MODE, getOrCreateWrapperKey(uid))
    val iv = cipher.iv
    val encrypted = cipher.doFinal(raw)
    val combined = ByteArray(1 + iv.size + encrypted.size)
    combined[0] = iv.size.toByte()
    System.arraycopy(iv, 0, combined, 1, iv.size)
    System.arraycopy(encrypted, 0, combined, 1 + iv.size, encrypted.size)
    return Base64.encodeToString(combined, Base64.NO_WRAP)
  }

  private fun unwrapWithKeystore(uid: String, wrappedBase64: String): ByteArray {
    val combined = Base64.decode(wrappedBase64, Base64.NO_WRAP)
    val ivLen = combined[0].toInt() and 0xFF
    val iv = combined.copyOfRange(1, 1 + ivLen)
    val encrypted = combined.copyOfRange(1 + ivLen, combined.size)
    val cipher = Cipher.getInstance(AES_GCM_TRANSFORMATION)
    cipher.init(Cipher.DECRYPT_MODE, getOrCreateWrapperKey(uid), GCMParameterSpec(GCM_TAG_BITS, iv))
    return cipher.doFinal(encrypted)
  }

  private fun publicKeyPref(uid: String) = "pub_$uid"
  private fun privateKeyPref(uid: String) = "priv_$uid"

  private companion object {
    const val PREFS_NAME = "chitchat_e2ee_keys"
    const val ANDROID_KEYSTORE = "AndroidKeyStore"
    const val KEYSTORE_ALIAS_PREFIX = "chitchat_wrap_"
    const val EC_ALGORITHM = "EC"
    const val EC_CURVE = "secp256r1"
    const val ECDH_ALGORITHM = "ECDH"
    const val AES_ALGORITHM = "AES"
    const val AES_GCM_TRANSFORMATION = "AES/GCM/NoPadding"
    const val GCM_IV_LENGTH = 12
    const val GCM_TAG_BITS = 128
  }
}
