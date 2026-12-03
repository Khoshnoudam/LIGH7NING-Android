package com.v2ray.ang.account

import android.content.Context
import android.os.SystemClock
import android.provider.Settings
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import com.tencent.mmkv.MMKV
import com.v2ray.ang.BuildConfig
import com.v2ray.ang.handler.MmkvManager
import com.v2ray.ang.util.JsonUtil
import java.security.KeyPairGenerator
import java.security.KeyStore
import java.security.MessageDigest
import java.security.SecureRandom
import java.security.Signature
import java.util.UUID
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

internal class AccountStore(private val context: Context) {
    // Keep the established HTTPS scope for upgrades; old demonstration leases were isolated.
    private val scope = MessageDigest.getInstance("SHA-256").digest(BuildConfig.ACCOUNT_API.toByteArray()).base64()
    private val storageScope = if (BuildConfig.LIGHTNING_ENTITLEMENT_KEYS.isBlank()) scope else "$scope:hub-v1"
    private val catalogKey = "$storageScope:catalog"
    private val locationsKey = "$storageScope:location-ids"
    private val releaseEpochKey = "$storageScope:release-epoch"
    private val releaseKey = "$storageScope:pending-release"
    private val leaseKey = "$storageScope:lease"
    private val sessionKey = "$scope:session"
    val boot: Int get() = Settings.Global.getInt(context.contentResolver, Settings.Global.BOOT_COUNT, -1)

    fun snapshot(): VerifiedLease? = MmkvManager.withAccountStorage { storage ->
        storage.secret(leaseKey)?.let { JsonUtil.fromJson(it, VerifiedLease::class.java) }
    }

    fun cacheCatalog(value: String, ids: List<String>) = MmkvManager.withAccountStorage { storage ->
        check(storage.encode(locationsKey, ids.toSet()))
        storage.putSecret(catalogKey, value)
    }

    fun managedLocation(id: String): Boolean = MmkvManager.withAccountStorage {
        it.decodeStringSet(locationsKey).orEmpty().contains(id)
    }

    fun catalog(): String? = MmkvManager.withAccountStorage { storage ->
        val lease = storage.secret(leaseKey)?.let { JsonUtil.fromJson(it, VerifiedLease::class.java) }
        if (lease?.read(elapsedNow(), boot)?.allowed == true) storage.secret(catalogKey) else null
    }

    fun clearCatalog() = MmkvManager.withAccountStorage { it.removeValueForKey(catalogKey) }

    fun beginLogout(subscription: String) = MmkvManager.withAccountStorage {
        it.putSecret(releaseKey, subscription)
        check(it.encode(releaseEpochKey, UUID.randomUUID().toString()))
        it.removeValueForKey(catalogKey)
        it.removeValueForKey(leaseKey)
        it.removeValueForKey(sessionKey)
    }

    fun pendingLogout(): String? = MmkvManager.withAccountStorage { it.secret(releaseKey) }

    fun acknowledgeLogout() = MmkvManager.withAccountStorage { it.removeValueForKey(releaseKey) }

    fun releaseEpoch(): String? = MmkvManager.withAccountStorage { it.decodeString(releaseEpochKey) }

    fun save(access: TimedGrant, elapsed: Long, releaseEpoch: String?): VerifiedLease? {
        val bootCount = boot.takeIf { it >= 0 } ?: return null
        val incoming = VerifiedLease(access.grant, access.serverTime, elapsed, bootCount)
        return MmkvManager.withAccountStorage { storage ->
            if (storage.decodeString(releaseEpochKey) != releaseEpoch || storage.containsKey(releaseKey)) return@withAccountStorage null
            val old = storage.secret(leaseKey)?.let { JsonUtil.fromJson(it, VerifiedLease::class.java) }
            // A slower, older HTTP response must not restore access after revocation.
            if (old != null && old.serverTime > incoming.serverTime) old else {
                storage.putSecret(leaseKey, JsonUtil.toJson(incoming))
                incoming
            }
        }
    }

    fun profile(defaultName: (Int) -> String): AccountProfile = MmkvManager.withAccountStorage { storage ->
        storage.decodeString("profile")?.let { JsonUtil.fromJson(it, AccountProfile::class.java) } ?: run {
            val number = 100_000 + SecureRandom().nextInt(900_000)
            AccountProfile(defaultName(number % 10_000), "ligh7ning_$number").also {
                check(storage.encode("profile", JsonUtil.toJson(it)))
            }
        }
    }

    fun saveProfile(value: AccountProfile) {
        MmkvManager.withAccountStorage { check(it.encode("profile", JsonUtil.toJson(value))) }
    }

    fun installationId(): String = MmkvManager.withAccountStorage { storage ->
        storage.decodeString("install") ?: UUID.randomUUID().toString().also {
            check(storage.encode("install", it))
        }
    }

    fun session(): String? = MmkvManager.withAccountStorage { it.secret(sessionKey) }

    fun saveSession(token: String) {
        MmkvManager.withAccountStorage { it.putSecret(sessionKey, token) }
    }

    fun clearSession(token: String) {
        MmkvManager.withAccountStorage { if (it.secret(sessionKey) == token) it.removeValueForKey(sessionKey) }
    }

    fun publicKey(): String = MmkvManager.withAccountStorage {
        installKey().certificate.publicKey.encoded.base64()
    }

    fun sign(message: ByteArray): String = MmkvManager.withAccountStorage {
        Signature.getInstance("SHA256withECDSA").apply {
            initSign(installKey().privateKey)
            update(message)
        }.sign().base64()
    }

    private fun installKey(): KeyStore.PrivateKeyEntry {
        val store = keystore()
        if (!store.containsAlias(SIGNING_KEY)) {
            KeyPairGenerator.getInstance(KeyProperties.KEY_ALGORITHM_EC, "AndroidKeyStore").apply {
                initialize(KeyGenParameterSpec.Builder(SIGNING_KEY, KeyProperties.PURPOSE_SIGN)
                    .setDigests(KeyProperties.DIGEST_SHA256).build())
                generateKeyPair()
            }
        }
        return keystore().getEntry(SIGNING_KEY, null) as KeyStore.PrivateKeyEntry
    }

    private fun encryptionKey(): SecretKey {
        val store = keystore()
        val existing = store.getKey(STORAGE_KEY, null) as? SecretKey
        if (existing != null) return existing
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").apply {
            init(KeyGenParameterSpec.Builder(STORAGE_KEY, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256).build())
        }.generateKey()
    }

    private fun MMKV.secret(name: String): String? {
        val value = decodeBytes(name) ?: return null
        return runCatching {
            require(value.size > 12)
            Cipher.getInstance("AES/GCM/NoPadding").apply {
                init(Cipher.DECRYPT_MODE, encryptionKey(), GCMParameterSpec(128, value.copyOfRange(0, 12)))
                updateAAD(name.toByteArray())
            }.doFinal(value, 12, value.size - 12).decodeToString()
        }.getOrNull()
    }

    private fun MMKV.putSecret(name: String, value: String) {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding").apply {
            init(Cipher.ENCRYPT_MODE, encryptionKey())
            updateAAD(name.toByteArray())
        }
        check(cipher.iv.size == 12)
        check(encode(name, cipher.iv + cipher.doFinal(value.toByteArray())))
    }

    private fun keystore(): KeyStore = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }

    companion object {
        private const val SIGNING_KEY = "ligh7ning.account.install.v1"
        private const val STORAGE_KEY = "ligh7ning.account.storage.v1"
    }
}

internal fun ByteArray.base64(): String = Base64.encodeToString(this, Base64.NO_WRAP)
internal fun elapsedNow(): Long = SystemClock.elapsedRealtime()
