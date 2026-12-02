package com.v2ray.ang.account

import com.v2ray.ang.BuildConfig

internal fun createAccountBackend(store: AccountStore): AccountBackend =
    HttpsAccountBackend(BuildConfig.ACCOUNT_API, store)

internal fun accountDemoCode(kind: RedemptionKind, plan: String?): String? = null
