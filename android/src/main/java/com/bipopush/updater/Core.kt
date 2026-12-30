package com.bipopush.updater

/** BipoPush's native core (libbipopushcore.so, built from core/ by core/build.sh): decompression, patches and signatures. */
internal object Core {
  init {
    System.loadLibrary("bipopushcore")
  }

  /** Compressed stream → bytes, at most `maxSize`. Throws IllegalStateException when the stream is corrupt or bigger. */
  @JvmStatic external fun decompress(data: ByteArray, maxSize: Long): ByteArray

  /**
   * Rebuilds the new bundle from the running one and a raw patch, refusing one that would build more than
   * `maxSize` bytes. Throws IllegalStateException when it does not apply.
   */
  @JvmStatic external fun patch(old: ByteArray, patch: ByteArray, maxSize: Long): ByteArray

  /** Ed25519 check of `message` against a 32-byte public key and a 64-byte signature. */
  @JvmStatic external fun verify(publicKey: ByteArray, message: ByteArray, signature: ByteArray): Boolean
}
