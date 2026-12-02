package com.v2ray.ang.account

import com.v2ray.ang.util.JsonUtil
import java.io.IOException
import java.net.Proxy
import java.net.URI
import java.security.MessageDigest
import java.util.UUID
import javax.net.ssl.HttpsURLConnection

internal class HttpsAccountBackend(url: String, private val store: AccountStore) : AccountBackend {
    private val origin = runCatching { URI(url.trim().trimEnd('/')) }.getOrNull()
        ?.takeIf { it.scheme == "https" && it.host != null && it.userInfo == null &&
            it.rawQuery == null && it.rawFragment == null && it.path.orEmpty().isEmpty() }
    override val configured = origin != null
    override val demo = false

    override fun status(): TimedGrant {
        val status = authorize("GET", "/v1/subscription/status").reply
        return status.timedGrant() ?: throw IOException("Subscription response unavailable")
    }

    override fun plans(): List<SubscriptionPlan> =
        authorize("GET", "/v1/plans").reply.plans?.filter { it.id.isNotBlank() && it.durationSeconds > 0 && it.maxDevices > 0 }
            ?: throw IOException("Plan response unavailable")

    override fun validate(code: String, kind: RedemptionKind, planId: String?): ValidateReply {
        val response = authorize("POST", "/v1/${kind.route}/validate", Payload(code, planId))
        val status = response.codeStatus()
        if (status == CodeStatus.VALID && (response.http !in 200..299 || response.reply.eligibleForActivation != true)) {
            return ValidateReply(CodeStatus.NETWORK_ERROR)
        }
        return ValidateReply(status, response.reply.plan, response.reply.remainingDeviceSlots)
    }

    override fun activate(code: String, kind: RedemptionKind, planId: String?, requestId: String): ActivateReply {
        val response = authorize("POST", "/v1/${kind.route}/activate", Payload(code, planId), requestId)
        val status = response.codeStatus()
        return if (status == CodeStatus.ACTIVATED && response.http !in 200..299) ActivateReply(CodeStatus.NETWORK_ERROR)
        else ActivateReply(status, response.reply.timedGrant())
    }

    private fun authorize(method: String, path: String, body: Payload? = null, requestId: String? = null): Response {
        val json = body?.let(JsonUtil::toJson).orEmpty()
        val credential = store.session() ?: register()
        val first = exchange(method, path, json, credential, requestId)
        if (first.http != 401) return first
        store.clearSession(credential)
        return exchange(method, path, json, store.session() ?: register(), requestId)
    }

    private fun register(): String {
        val challengePath = "/v1/installations/challenge"
        val sessionPath = "/v1/installations/session"
        val installationId = store.installationId()
        val challenge = exchange("POST", challengePath, JsonUtil.toJson(Bootstrap(installationId))).reply.challenge
            ?.takeIf { it.length in 16..256 } ?: throw IOException("Installation challenge unavailable")
        val credential = exchange("POST", sessionPath, JsonUtil.toJson(
            Bootstrap(installationId, store.publicKey(), challenge)
        )).reply.token?.takeIf { it.length in 16..2048 && it.none(Char::isWhitespace) }
            ?: throw IOException("Installation session unavailable")
        store.saveSession(credential)
        return credential
    }

    private fun exchange(
        method: String, path: String, body: String, token: String? = null, requestId: String? = null,
    ): Response {
        val url = (origin ?: throw IOException("Subscription service has no HTTPS origin")).resolve(path).toURL()
        val conn = url.openConnection(Proxy.NO_PROXY) as HttpsURLConnection
        try {
            val bytes = body.toByteArray()
            val nonce = UUID.randomUUID().toString()
            val digest = MessageDigest.getInstance("SHA-256").digest(bytes).base64()
            val proof = listOf(method, path, nonce, digest, requestId.orEmpty()).joinToString("\n")
            conn.instanceFollowRedirects = false
            conn.connectTimeout = 5_000
            conn.readTimeout = 7_000
            conn.requestMethod = method
            conn.setRequestProperty("Accept", "application/json")
            conn.setRequestProperty("Cache-Control", "no-store")
            conn.setRequestProperty("X-Installation-Id", store.installationId())
            conn.setRequestProperty("X-Request-Nonce", nonce)
            conn.setRequestProperty("X-Request-Signature", store.sign(proof.toByteArray()))
            token?.let { conn.setRequestProperty("Authorization", "Bearer $it") }
            requestId?.let { conn.setRequestProperty("Idempotency-Key", it) }
            if (method == "POST") {
                conn.doOutput = true
                conn.setRequestProperty("Content-Type", "application/json; charset=utf-8")
                conn.setFixedLengthStreamingMode(bytes.size)
                conn.outputStream.use { it.write(bytes) }
            }
            val http = conn.responseCode
            if (http == 401 || http == 429) return Response(http, Reply())
            if (http !in 200..299 && http !in setOf(403, 409, 422)) throw IOException("Subscription service unavailable")
            val stream = (if (http in 200..299) conn.inputStream else conn.errorStream)
                ?: throw IOException("Empty subscription response")
            val json = stream.bufferedReader(Charsets.UTF_8).use { reader ->
                val buffer = CharArray(4096)
                val output = StringBuilder()
                var size = reader.read(buffer)
                while (size != -1) {
                    require(output.length + size <= 262_144)
                    output.append(buffer, 0, size)
                    size = reader.read(buffer)
                }
                output.toString()
            }
            return Response(http, JsonUtil.fromJson(json, Reply::class.java) ?: throw IOException("Empty subscription response"))
        } finally {
            conn.disconnect()
        }
    }

    private data class Payload(val code: String, val planId: String?)
    private data class Bootstrap(val installationId: String, val publicKey: String? = null, val challenge: String? = null)
    private data class Response(val http: Int, val reply: Reply) {
        fun codeStatus(): CodeStatus = when (http) {
            429 -> CodeStatus.RATE_LIMITED
            401 -> CodeStatus.NETWORK_ERROR
            else -> reply.status?.let { status -> CodeStatus.entries.firstOrNull { it.name == status && it in serverStatuses } }
                ?: CodeStatus.NETWORK_ERROR
        }
    }
    private data class Reply(
        val status: String? = null,
        val challenge: String? = null,
        val token: String? = null,
        val plan: SubscriptionPlan? = null,
        val plans: List<SubscriptionPlan>? = null,
        val remainingDeviceSlots: Int? = null,
        val eligibleForActivation: Boolean? = null,
        val grant: AccessGrant? = null,
        val serverTime: Long? = null,
    ) {
        fun timedGrant(): TimedGrant? = grant?.let { value ->
            serverTime?.takeIf { it > 0 }?.let { now ->
                // Cap offline authorization even when the service mistakenly issues too long a lease.
                if (value.active && (value.plan == null || value.plan.id.isBlank() ||
                        value.activatedAt <= 0 || value.expiresAt <= value.activatedAt)) null
                else TimedGrant(value.copy(leaseUntil = minOf(value.leaseUntil, now + 900_000L, value.expiresAt)), now)
            }
        }
    }

    private companion object {
        val serverStatuses = setOf(
            CodeStatus.VALID, CodeStatus.INVALID_CODE, CodeStatus.EXPIRED_CODE, CodeStatus.ALREADY_REDEEMED,
            CodeStatus.DEVICE_LIMIT_REACHED, CodeStatus.ACTIVE_ON_ANOTHER_DEVICE, CodeStatus.REVOKED_CODE,
            CodeStatus.TRIAL_ALREADY_USED, CodeStatus.PLAN_MISMATCH, CodeStatus.RATE_LIMITED, CodeStatus.ACTIVATED,
        )
    }
}
