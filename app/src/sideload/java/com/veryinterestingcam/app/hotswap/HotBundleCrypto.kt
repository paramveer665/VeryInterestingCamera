package com.veryinterestingcam.app.hotswap

import java.security.KeyFactory
import java.security.MessageDigest
import java.security.PrivateKey
import java.security.Signature
import java.security.spec.X509EncodedKeySpec
import java.util.Base64

/**
 * Pure-Kotlin SHA-256 + ECDSA P-256 (`SHA256withECDSA`) verifier for hot-swap `.dex` bundles.
 * Uses only standard `java.security` and `java.util.Base64` (available on Android API 26+ and JVM 17).
 *
 * Only the public key lives here; the PKCS#8 private key lives solely in GitHub Secret
 * `OTA_SIGNING_PRIVATE_KEY`.
 */
object HotBundleCrypto {

    const val PUBLIC_KEY_SPKI_BASE64: String =
        "MFkwEwYHKoZIzj0CAQYIKoZIzj0DAQcDQgAEjddk2K1XY0qzoWXvrPwnJPQjAbk9eIy7eVlZOlsxgFpfMi5seDcGsB0e3EZawdSBMe2MsPWeEY+Ky1QtfnW6AA=="

    private const val SIGNATURE_ALGORITHM = "SHA256withECDSA"
    private const val KEY_ALGORITHM = "EC"
    private val HEX = "0123456789abcdef".toCharArray()

    fun computeSha256Hex(bytes: ByteArray): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(bytes)
        val out = CharArray(digest.size * 2)
        for (i in digest.indices) {
            val v = digest[i].toInt() and 0xFF
            out[i * 2] = HEX[v ushr 4]
            out[i * 2 + 1] = HEX[v and 0x0F]
        }
        return String(out)
    }

    fun verifySignature(
        canonicalBytes: ByteArray,
        signatureBase64: String,
        publicKeySpkiBase64: String = PUBLIC_KEY_SPKI_BASE64
    ): Boolean {
        return try {
            val spkiBytes = Base64.getDecoder().decode(publicKeySpkiBase64.trim())
            val sigBytes = Base64.getDecoder().decode(signatureBase64.trim())
            val pubKey = KeyFactory.getInstance(KEY_ALGORITHM).generatePublic(X509EncodedKeySpec(spkiBytes))
            val verifier = Signature.getInstance(SIGNATURE_ALGORITHM)
            verifier.initVerify(pubKey)
            verifier.update(canonicalBytes)
            verifier.verify(sigBytes)
        } catch (_: Throwable) {
            false
        }
    }

    fun verifyManifestAndDex(
        manifest: HotPayloadManifest,
        dexBytes: ByteArray,
        publicKeySpkiBase64: String = PUBLIC_KEY_SPKI_BASE64
    ): Boolean {
        if (dexBytes.isEmpty()) return false
        if (manifest.sizeBytes > 0L && dexBytes.size.toLong() != manifest.sizeBytes) return false
        val actualSha = computeSha256Hex(dexBytes)
        if (actualSha != manifest.sha256.trim().lowercase()) return false
        val canonical = HotBundleManifestParser.canonicalSigningPayload(manifest).toByteArray(Charsets.UTF_8)
        return verifySignature(canonical, manifest.signature, publicKeySpkiBase64)
    }

    /** Used by unit tests to sign synthetic canonical payloads with an ephemeral ECDSA keypair. */
    fun signForTest(canonicalBytes: ByteArray, privateKey: PrivateKey): String {
        val signer = Signature.getInstance(SIGNATURE_ALGORITHM)
        signer.initSign(privateKey)
        signer.update(canonicalBytes)
        return Base64.getEncoder().encodeToString(signer.sign())
    }
}
