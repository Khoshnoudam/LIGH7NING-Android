package com.v2ray.ang.account

import android.util.Base64
import com.v2ray.ang.util.JsonUtil
import java.math.BigInteger
import java.security.KeyFactory
import java.security.MessageDigest
import java.security.Signature
import java.security.spec.X509EncodedKeySpec

internal class HubLeaseVerifier(encoded: String) {
    private val keys = encoded.split(';').mapNotNull { item ->
        val pair = item.split(':', limit = 2)
        if (pair.size != 2 || !pair[0].matches(Regex("[A-Za-z0-9_-]{1,32}"))) null
        else runCatching {
            pair[0] to KeyFactory.getInstance("EC").generatePublic(X509EncodedKeySpec(hubDecode(pair[1])))
        }.getOrNull()
    }.toMap()
    val configured: Boolean get() = keys.isNotEmpty()

    fun verify(token: String?, subscription: String, installation: String, publicKey: String, now: Long, end: Long): Long {
        val parts = requireNotNull(token).split('.')
        require(parts.size == 3 && token.length <= 4096)
        val header = requireNotNull(JsonUtil.fromJson(hubDecode(parts[0]).decodeToString(), Header::class.java))
        require(header.alg == "ES256" && header.typ == "JWT")
        val signature = Signature.getInstance("SHA256withECDSA")
        signature.initVerify(requireNotNull(keys[header.kid]))
        signature.update((parts[0] + "." + parts[1]).toByteArray())
        require(signature.verify(derSignature(hubDecode(parts[2]))))
        val claims = requireNotNull(JsonUtil.fromJson(hubDecode(parts[1]).decodeToString(), Claims::class.java))
        val keyHash = MessageDigest.getInstance("SHA-256").digest(publicKey.toByteArray()).hubBase64()
        val issued = Math.multiplyExact(claims.iat, 1000)
        val expires = Math.multiplyExact(claims.exp, 1000)
        require(claims.v == 1 && claims.sub == subscription && claims.device == installation && claims.key == keyHash)
        require(issued == now && expires in (now + 1)..minOf(end, now + 10_800_000))
        require(claims.generation > 0 && claims.deviceVersion > 0 && "vpn" in claims.actions)
        return expires
    }

    private data class Header(val alg: String, val kid: String, val typ: String)
    private data class Claims(val v: Int, val sub: String, val device: String, val key: String, val iat: Long,
        val exp: Long, val actions: List<String>, val generation: Int, val deviceVersion: Int)

    companion object {
        fun rawSignature(der: ByteArray): ByteArray {
            require(der.size in 8..72 && der[0] == 0x30.toByte() && der[1].toInt() == der.size - 2)
            var cursor = 2
            return Array(2) {
                require(cursor + 2 <= der.size && der[cursor++] == 2.toByte())
                val length = der[cursor++].toInt()
                require(length in 1..33 && cursor + length <= der.size)
                val value = der.copyOfRange(cursor, cursor + length)
                cursor += length
                require(length < 33 || value[0] == 0.toByte())
                value.takeLast(32).toByteArray().let { bytes -> ByteArray(32 - bytes.size) + bytes }
            }.fold(ByteArray(0), ByteArray::plus).also { require(cursor == der.size) }
        }

        fun derSignature(raw: ByteArray): ByteArray {
            require(raw.size == 64)
            fun integer(value: ByteArray): ByteArray {
                val encoded = BigInteger(1, value).toByteArray()
                return byteArrayOf(2, encoded.size.toByte()) + encoded
            }
            val sequence = integer(raw.copyOfRange(0, 32)) + integer(raw.copyOfRange(32, 64))
            return byteArrayOf(0x30, sequence.size.toByte()) + sequence
        }
    }
}

internal fun ByteArray.hubBase64(): String =
    Base64.encodeToString(this, Base64.URL_SAFE or Base64.NO_PADDING or Base64.NO_WRAP)

private fun hubDecode(value: String): ByteArray = Base64.decode(value, Base64.URL_SAFE or Base64.NO_WRAP)
