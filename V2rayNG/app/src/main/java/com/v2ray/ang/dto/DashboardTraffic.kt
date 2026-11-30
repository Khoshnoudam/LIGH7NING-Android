package com.v2ray.ang.dto

import java.io.Serializable

/** Proxy traffic only, in bytes per second. */
internal data class DashboardTraffic(val upload: Long = 0, val download: Long = 0) : Serializable
