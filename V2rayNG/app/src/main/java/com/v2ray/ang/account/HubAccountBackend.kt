package com.v2ray.ang.account

import android.util.Base64
import com.v2ray.ang.util.JsonUtil
import java.io.IOException
import java.net.Proxy
import java.net.URI
import java.security.MessageDigest
import java.time.Instant
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.suspendCancellableCoroutine
import okhttp3.Call
import okhttp3.Callback
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody

internal class HubAccountBackend(url: String, publicKeys: String, private val store: AccountStore) : AccountBackend {
    private val origin = runCatching { URI(url.trimEnd('/')) }.getOrNull()?.takeIf {
        it.scheme == "https" && it.host != null && it.userInfo == null && it.rawQuery == null &&
            it.rawFragment == null && it.path.orEmpty().isEmpty()
    }
    private val verifier = HubLeaseVerifier(publicKeys)
    override val configured = origin != null && verifier.configured
    private val mediaType = "application/json; charset=utf-8".toMediaType()
    private val client by lazy {
        OkHttpClient.Builder().proxy(Proxy.NO_PROXY).callTimeout(12, TimeUnit.SECONDS)
            .connectTimeout(5, TimeUnit.SECONDS).readTimeout(7, TimeUnit.SECONDS)
            .followRedirects(false).followSslRedirects(false).retryOnConnectionFailure(false).build()
    }

    override suspend fun status(): TimedGrant = proof("GET", "/v1/subscription/status", "status").grant()

    suspend fun refresh(subscriptionId: String, trustedTime: Long): TimedGrant {
        val body = JsonUtil.toJson(mapOf("subscriptionId" to subscriptionId))
        val endpoint = "/v1/entitlement/refresh"
        val reply = signedRequest("POST", endpoint, body, trustedTime.toString())
        if (reply.error?.code in setOf("AUTH_REQUIRED", "CLOCK_REVALIDATION_REQUIRED", "REFRESH_REPLAY")) return status()
        return reply.grant()
    }

    override suspend fun validate(code: String, kind: RedemptionKind, planId: String?): ValidateReply {
        val reply = proof("POST", "/v1/redeem/validate", "validate", redeemBody(code, kind, planId))
        val data = reply.data
        val status = if (data?.eligibleForActivation == true) CodeStatus.VALID else reply.codeStatus()
        return ValidateReply(status, data?.maxDevices?.let { slots ->
            plan(data.planId, data.kind == "trial", slots, data.durationSeconds ?: 0)
        }, data?.remainingDeviceSlots)
    }

    override suspend fun activate(code: String, kind: RedemptionKind, planId: String?, requestId: String): ActivateReply {
        val reply = proof("POST", "/v1/redeem/activate", "activate", redeemBody(code, kind, planId), requestId)
        return if (reply.data?.status == "ACTIVATED") ActivateReply(CodeStatus.ACTIVATED, reply.grant())
        else ActivateReply(reply.codeStatus())
    }

    suspend fun logout(subscriptionId: String): Boolean = proof("POST", "/v1/device/logout", "logout",
        JsonUtil.toJson(mapOf("subscriptionId" to subscriptionId))).data?.released == true

    suspend fun catalog(): String? = proof("GET", "/v1/config/selected-profile", "config").data?.profile?.catalog

    suspend fun updateAlias(alias: String) {
        val result = proof("PATCH", "/v1/profile", "profile", JsonUtil.toJson(mapOf("alias" to alias)))
        if (result.data?.updated != true) throw IOException("Profile update unavailable")
    }

    private fun redeemBody(code: String, kind: RedemptionKind, plan: String?) = JsonUtil.toJson(
        mapOf("code" to code, "kind" to if (kind == RedemptionKind.TRIAL) "trial" else "paid",
            "planId" to plan?.replace(Regex("^monthly_([1-5])$"), "lightning_30d_$1"))
    )

    private suspend fun proof(method: String, path: String, action: String, body: String = "", requestId: String? = null): Envelope {
        val attempted = signed(method, path, action, body, requestId)
        if (attempted.error?.code != "AUTH_REQUIRED") return attempted
        val register = signed("POST", "/v1/device/register", "register",
            JsonUtil.toJson(mapOf("publicKey" to publicKey())))
        if (register.data?.installationId != store.installationId()) throw IOException("Device registration unavailable")
        return signed(method, path, action, body, requestId)
    }

    private fun publicKey() = Base64.decode(store.publicKey(), Base64.NO_WRAP).hubBase64()

    private suspend fun signed(method: String, path: String, action: String, body: String, requestId: String? = null): Envelope {
        val installation = store.installationId()
        val challenge = send("POST", "/v1/device/challenge", JsonUtil.toJson(mapOf(
            "installationId" to installation, "action" to action,
        ))).data?.nonce ?: throw IOException("Device challenge unavailable")
        return signedRequest(method, path, body, challenge, requestId)
    }

    private suspend fun signedRequest(method: String, path: String, body: String, nonce: String, requestId: String? = null): Envelope {
        val installation = store.installationId()
        val hash = MessageDigest.getInstance("SHA-256").digest(body.toByteArray()).hubBase64()
        val proof = listOf(method, path, installation, nonce, hash, requestId.orEmpty()).joinToString("\n")
        val signed = HubLeaseVerifier.rawSignature(Base64.decode(store.sign(proof.toByteArray()), Base64.NO_WRAP))
        return send(method, path, body) {
            header("X-Installation-Id", installation)
            header("X-Device-Nonce", nonce)
            header("X-Device-Signature", signed.hubBase64())
            requestId?.let { header("Idempotency-Key", it) }
        }
    }

    private suspend fun send(method: String, path: String, body: String, headers: Request.Builder.() -> Unit = {}): Envelope {
        if (!configured) throw IOException("Lightning HTTPS and verification key required")
        val endpoint = requireNotNull(origin).resolve(path)
        val request = Request.Builder().url(endpoint.toString())
            .method(method, if (method == "GET") null else body.toRequestBody(mediaType))
            .header("Accept","application/json").header("Cache-Control","no-store").apply(headers).build()
        return suspendCancellableCoroutine { continuation ->
            val call = client.newCall(request)
            continuation.invokeOnCancellation { call.cancel() }
            call.enqueue(object : Callback {
                override fun onFailure(call: Call, e: IOException) = continuation.resumeWithException(e)
                override fun onResponse(call: Call, response: okhttp3.Response) {
                    continuation.resumeWith(runCatching {
                        response.use {
                            val source = it.body.source()
                            if (source.request(524_289L)) throw IOException("Lightning response too large")
                            JsonUtil.fromJson(source.readUtf8(), Envelope::class.java)
                                ?.takeIf { envelope -> envelope.version == 1 }
                                ?: throw IOException("Unsupported Lightning response")
                        }
                    })
                }
            })
        }
    }

    private fun Envelope.grant(): TimedGrant {
        val payload = data ?: throw IOException("Subscription unavailable")
        val now = Instant.parse(payload.serverTime).toEpochMilli()
        val sub = payload.subscription ?: return TimedGrant(AccessGrant(AccessStatus.NO_SUBSCRIPTION), now)
        val trial = sub.kind == "trial"
        val status = when {
            sub.deviceState != "authorized" || sub.state == "REVOKED" -> AccessStatus.DEVICE_REVOKED
            sub.state == "SUSPENDED" -> AccessStatus.SUSPENDED
            sub.state == "EXPIRED" -> if (trial) AccessStatus.EXPIRED_FREE_TRIAL else AccessStatus.EXPIRED_SUBSCRIPTION
            sub.state != "ACTIVE" -> AccessStatus.NO_SUBSCRIPTION
            trial -> AccessStatus.ACTIVE_FREE_TRIAL
            else -> AccessStatus.ACTIVE_SUBSCRIPTION
        }
        val start = sub.activatedAt?.let { Instant.parse(it).toEpochMilli() } ?: 0
        val end = sub.expiresAt?.let { Instant.parse(it).toEpochMilli() } ?: 0
        val access = status == AccessStatus.ACTIVE_SUBSCRIPTION || status == AccessStatus.ACTIVE_FREE_TRIAL
        val lease = if (access) verifier.verify(payload.lease, sub.id, store.installationId(), publicKey(), now, end) else 0
        val subscriptionPlan = plan(sub.planId, trial, sub.maxDevices, if (trial) 3600 else 2592000)
        return TimedGrant(AccessGrant(status, subscriptionPlan, start, end, lease, access,
            subscriptionId = sub.id, usedDevices = sub.usedDevices), now)
    }

    private fun plan(id: String?, trial: Boolean, slots: Int, duration: Long) =
        SubscriptionPlan(id ?: "free_trial", "", "", duration, slots, trial = trial)

    private data class Failure(val code: String?)
    private data class Catalog(val catalog: String?)
    private data class Sub(val id: String, val kind: String, val state: String, val deviceState: String,
        val planId: String?, val activatedAt: String?, val expiresAt: String?, val maxDevices: Int, val usedDevices: Int)
    private data class Data(val serverTime: String?, val subscription: Sub?, val lease: String?, val nonce: String?,
        val installationId: String?, val eligibleForActivation: Boolean?, val status: String?, val planId: String?,
        val kind: String?, val maxDevices: Int?, val durationSeconds: Long?, val remainingDeviceSlots: Int?,
        val released: Boolean?, val updated: Boolean?, val profile: Catalog?)
    private data class Envelope(val version: Int, val data: Data?, val error: Failure?) {
        fun codeStatus() = when (error?.code) {
            "INVALID_FORMAT" -> CodeStatus.INVALID_FORMAT
            "INVALID_CODE" -> CodeStatus.INVALID_CODE
            "REVOKED" -> CodeStatus.REVOKED_CODE
            "FIRST_ACTIVATION_EXPIRED", "SUBSCRIPTION_EXPIRED" -> CodeStatus.EXPIRED_CODE
            "TRIAL_ALREADY_CLAIMED" -> CodeStatus.TRIAL_ALREADY_USED
            "INCORRECT_CODE_TYPE", "PLAN_MISMATCH" -> CodeStatus.PLAN_MISMATCH
            "DEVICE_LIMIT_REACHED" -> CodeStatus.DEVICE_LIMIT_REACHED
            "RATE_LIMITED" -> CodeStatus.RATE_LIMITED
            else -> CodeStatus.NETWORK_ERROR
        }
    }
}
