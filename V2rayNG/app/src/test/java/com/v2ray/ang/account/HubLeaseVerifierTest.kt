package com.v2ray.ang.account

import java.security.KeyPairGenerator
import java.security.Signature
import java.security.spec.ECGenParameterSpec
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class HubLeaseVerifierTest {
    @Test
    fun convertsPlatformEcdsaSignatureToWorkerFormatAndBack() {
        val key = KeyPairGenerator.getInstance("EC").apply { initialize(ECGenParameterSpec("secp256r1")) }.generateKeyPair()
        val message = "test installation proof".toByteArray()
        val signature = Signature.getInstance("SHA256withECDSA")
        signature.initSign(key.private)
        signature.update(message)
        val raw = HubLeaseVerifier.rawSignature(signature.sign())
        assertEquals(64, raw.size)
        signature.initVerify(key.public)
        signature.update(message)
        assertTrue(signature.verify(HubLeaseVerifier.derSignature(raw)))
    }

    @Test
    fun rejectsMalformedSignatures() {
        assertThrows(IllegalArgumentException::class.java) { HubLeaseVerifier.rawSignature(ByteArray(72)) }
        assertThrows(IllegalArgumentException::class.java) { HubLeaseVerifier.derSignature(ByteArray(63)) }
    }
}
