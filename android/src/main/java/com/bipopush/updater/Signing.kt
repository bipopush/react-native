package com.bipopush.updater

import java.security.KeyFactory
import java.security.PublicKey
import java.security.Signature
import java.security.interfaces.RSAPublicKey
import java.security.spec.X509EncodedKeySpec

/**
 * Release signing key embedded in the app. BipoPush keys are ed25519 (checked by the native core); RSA keys
 * (SHA-256, PKCS#1 v1.5) come from CodePush / RevoPush (`CodePushPublicKey`) and Expo projects, so they keep
 * the key they already ship.
 */
internal sealed class SigningKey {
  class Ed25519(val raw: ByteArray) : SigningKey()

  class Rsa(val key: PublicKey) : SigningKey()

  /** `message` is the raw 32-byte digest the CLI signed (bundle, or manifest with assets). */
  fun isValid(signature: ByteArray, message: ByteArray): Boolean =
    try {
      when (this) {
        is Ed25519 -> Core.verify(raw, message, signature)
        is Rsa ->
          Signature.getInstance("SHA256withRSA").run {
            initVerify(key)
            update(message)
            verify(signature)
          }
      }
    } catch (_: Exception) {
      false
    }

  companion object {
    /**
     * PEM headers and whitespace removed, ready for base64 decoding. Headers are cut by pattern, not by line: aapt2
     * folds a multi-line strings.xml value (CodePushPublicKey) into one line, header included.
     */
    fun body(text: String): String = text.replace(Regex("-----[A-Z ]+-----"), "").replace(Regex("\\s"), "")

    /** Raw ed25519 (32 bytes), or an RSA public key of 2048 bits or more as DER (SubjectPublicKeyInfo or PKCS#1). */
    fun fromDer(der: ByteArray): SigningKey? {
      if (der.size == 32) return Ed25519(der)
      val factory = KeyFactory.getInstance("RSA")
      val key =
        try {
          factory.generatePublic(X509EncodedKeySpec(der))
        } catch (_: Exception) {
          try {
            factory.generatePublic(X509EncodedKeySpec(spkiFromPkcs1(der)))
          } catch (_: Exception) {
            return null
          }
        }
      return if (key is RSAPublicKey && key.modulus.bitLength() >= 2048) Rsa(key) else null
    }

    /** Wraps a PKCS#1 RSAPublicKey ("BEGIN RSA PUBLIC KEY") in a SubjectPublicKeyInfo. */
    private fun spkiFromPkcs1(pkcs1: ByteArray): ByteArray {
      val rsaEncryption = byteArrayOf(0x30, 0x0d, 0x06, 0x09, 0x2a, 0x86.toByte(), 0x48, 0x86.toByte(), 0xf7.toByte(), 0x0d, 0x01, 0x01, 0x01, 0x05, 0x00)
      val bitString = der(0x03, byteArrayOf(0) + pkcs1)
      return der(0x30, rsaEncryption + bitString)
    }

    private fun der(tag: Int, content: ByteArray): ByteArray {
      val n = content.size
      val length =
        when {
          n < 0x80 -> byteArrayOf(n.toByte())
          n < 0x100 -> byteArrayOf(0x81.toByte(), n.toByte())
          else -> byteArrayOf(0x82.toByte(), (n shr 8).toByte(), n.toByte())
        }
      return byteArrayOf(tag.toByte()) + length + content
    }
  }
}
