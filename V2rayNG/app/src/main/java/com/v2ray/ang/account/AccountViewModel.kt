package com.v2ray.ang.account

import android.app.Application
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.v2ray.ang.R
import java.io.ByteArrayOutputStream
import java.util.Locale
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

internal data class RedemptionForm(
    val kind: RedemptionKind = RedemptionKind.SUBSCRIPTION,
    val planId: String? = null,
    val code: String = "",
    val result: ValidateReply = ValidateReply(CodeStatus.EMPTY),
)

internal class AccountViewModel(private val application: Application) : AndroidViewModel(application) {
    val account = AccountRuntime.state
    val backendConfigured: Boolean get() = AccountRuntime.backend.configured
    private val mutableProfile = MutableStateFlow<AccountProfile?>(null)
    val profile = mutableProfile.asStateFlow()
    private val mutableForm = MutableStateFlow(RedemptionForm())
    val form = mutableForm.asStateFlow()
    private val mutableProfileError = MutableStateFlow<Int?>(null)
    val profileError = mutableProfileError.asStateFlow()
    private var revision = 0L
    private var verification: Job? = null
    private var requestId = UUID.randomUUID().toString()
    private val profileLock = Mutex()

    init {
        viewModelScope.launch {
            mutableProfile.value = withContext(Dispatchers.IO) {
                runCatching {
                    AccountRuntime.store.profile { application.getString(R.string.account_default_name, it) }
                }.getOrNull()
            }
            if (mutableProfile.value == null) mutableProfileError.value = R.string.account_profile_error
        }
    }

    fun refreshAccess() {
        viewModelScope.launch { AccountRuntime.refresh() }
    }

    fun logout() {
        viewModelScope.launch { AccountRuntime.logout() }
    }

    fun begin(kind: RedemptionKind, planId: String? = null) {
        if (form.value.result.status == CodeStatus.ACTIVATING) return
        verification?.cancel()
        revision++
        requestId = UUID.randomUUID().toString()
        mutableForm.value = RedemptionForm(kind, planId)
    }

    fun rejectFormat() {
        if (form.value.result.status == CodeStatus.ACTIVATING) return
        verification?.cancel()
        revision++
        mutableForm.update { it.copy(result = ValidateReply(CodeStatus.INVALID_FORMAT)) }
    }

    fun edit(code: String, retry: Boolean = false) {
        val current = form.value
        if (current.result.status == CodeStatus.ACTIVATING || current.result.status == CodeStatus.ACTIVATED) return
        if (current.code == code && !retry && current.result.status != CodeStatus.INVALID_FORMAT) return
        verification?.cancel()
        val generation = ++revision
        if (code != current.code) requestId = UUID.randomUUID().toString()
        val stage = when (code.length) {
            0 -> CodeStatus.EMPTY
            RedeemFormat.length -> CodeStatus.VALIDATING
            else -> CodeStatus.INCOMPLETE
        }
        mutableForm.value = current.copy(code = code, result = ValidateReply(stage))
        if (stage != CodeStatus.VALIDATING) return
        verification = viewModelScope.launch {
            delay(320)
            val response = AccountRuntime.validate(code, current.kind, current.planId)
            if (generation == revision) mutableForm.update { it.copy(result = response) }
        }
    }

    fun redeem() {
        val current = form.value
        if (current.result.status != CodeStatus.VALID) return
        val key = requestId
        mutableForm.value = current.copy(result = current.result.copy(status = CodeStatus.ACTIVATING))
        viewModelScope.launch {
            val status = AccountRuntime.activate(current.code, current.kind, current.planId, key)
            mutableForm.value = current.copy(code = if (status == CodeStatus.ACTIVATED) "" else current.code,
                result = current.result.copy(status = status))
        }
    }

    fun saveProfile(name: String, handle: String, onSaved: () -> Unit) {
        val display = name.trim().takeIf { it.length in 1..48 && it.none(Char::isISOControl) }
        val username = handle.trim().removePrefix("@").lowercase(Locale.ROOT)
        when {
            display == null -> mutableProfileError.value = R.string.account_invalid_name
            !username.matches(Regex("[a-z0-9_]{3,24}")) -> mutableProfileError.value = R.string.account_invalid_username
            else -> updateProfile({
                viewModelScope.launch { AccountRuntime.syncAlias(username) }
                onSaved()
            }) { it.copy(displayName = display, username = username) }
        }
    }

    fun chooseAvatar(style: Int) = updateProfile { it.copy(avatarStyle = style, avatarImage = null) }

    fun chooseImage(uri: Uri) = updateProfile {
        val image = ImageDecoder.decodeBitmap(ImageDecoder.createSource(application.contentResolver, uri)) { decoder, info, _ ->
            val longest = maxOf(info.size.width, info.size.height)
            require(longest in 1..32_000)
            if (longest > 512) {
                val ratio = 512.0 / longest
                decoder.setTargetSize((info.size.width * ratio).toInt().coerceAtLeast(1),
                    (info.size.height * ratio).toInt().coerceAtLeast(1))
            }
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
        }
        val bytes = ByteArrayOutputStream().use { output ->
            check(image.compress(Bitmap.CompressFormat.JPEG, 86, output))
            output.toByteArray()
        }
        it.copy(avatarImage = bytes.base64())
    }

    private fun updateProfile(onSaved: () -> Unit = {}, edit: (AccountProfile) -> AccountProfile) {
        viewModelScope.launch {
            val updated = profileLock.withLock {
                withContext(Dispatchers.IO) {
                    runCatching {
                        edit(AccountRuntime.store.profile { application.getString(R.string.account_default_name, it) })
                            .also(AccountRuntime.store::saveProfile)
                    }.getOrNull()
                }
            }
            if (updated == null) mutableProfileError.value = R.string.account_profile_error else {
                mutableProfile.value = updated
                mutableProfileError.value = null
                onSaved()
            }
        }
    }
}
