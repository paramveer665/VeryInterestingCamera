package com.veryinterestingcam.app.hotswap

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.security.KeyPairGenerator
import java.security.spec.ECGenParameterSpec
import java.util.Base64

class HotBundleCryptoTest {

    private fun generateTestKeyPair() = KeyPairGenerator.getInstance("EC").apply {
        initialize(ECGenParameterSpec("secp256r1"))
    }.generateKeyPair()

    @Test
    fun verifyManifestAndDex_acceptsValidSignatureAndRejectsTampering() {
        val kp = generateTestKeyPair()
        val pubB64 = Base64.getEncoder().encodeToString(kp.public.encoded)
        val dexBytes = "dex\n039\u0000synthetic-vicam-payload-bytes".toByteArray(Charsets.UTF_8)
        val sha = HotBundleCrypto.computeSha256Hex(dexBytes)

        val unsigned = HotPayloadManifest(
            channel = "debug",
            branch = "feat/test",
            commitSha = "abc1234",
            versionName = "1.3.0",
            buildNumber = 42L,
            minShellAbiVersion = 1,
            dexUrl = "https://raw.githubusercontent.com/example/payload.dex",
            sha256 = sha,
            sizeBytes = dexBytes.size.toLong(),
            signature = "placeholder"
        )
        val canonical = HotBundleManifestParser.canonicalSigningPayload(unsigned).toByteArray(Charsets.UTF_8)
        val sig = HotBundleCrypto.signForTest(canonical, kp.private)
        val signed = unsigned.copy(signature = sig)

        assertTrue(HotBundleCrypto.verifyManifestAndDex(signed, dexBytes, pubB64))

        // Reject tampered DEX bytes
        val tamperedDex = dexBytes.copyOf().also { it[it.lastIndex] = (it.last().toInt() xor 1).toByte() }
        assertFalse(HotBundleCrypto.verifyManifestAndDex(signed, tamperedDex, pubB64))

        // Reject channel/branch replay with same signature
        assertFalse(HotBundleCrypto.verifyManifestAndDex(signed.copy(channel = "release"), dexBytes, pubB64))
        assertFalse(HotBundleCrypto.verifyManifestAndDex(signed.copy(branch = "feat/other"), dexBytes, pubB64))
        assertFalse(HotBundleCrypto.verifyManifestAndDex(signed.copy(minShellAbiVersion = 2), dexBytes, pubB64))

        // Reject wrong public key
        val otherPub = Base64.getEncoder().encodeToString(generateTestKeyPair().public.encoded)
        assertFalse(HotBundleCrypto.verifyManifestAndDex(signed, dexBytes, otherPub))
    }

    @Test
    fun embeddedPublicKey_isValidEcSpkiKey() {
        val decoded = Base64.getDecoder().decode(HotBundleCrypto.PUBLIC_KEY_SPKI_BASE64)
        assertTrue(decoded.size > 60)
        // Verify parsing does not throw and rejects garbage signatures
        assertFalse(HotBundleCrypto.verifySignature("hello".toByteArray(), "AAAA"))
        assertEquals(64, HotBundleCrypto.computeSha256Hex("abc".toByteArray()).length)
    }
}
