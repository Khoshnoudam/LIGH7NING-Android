package com.v2ray.ang.handler

import android.content.Context
import com.v2ray.ang.AngApplication
import com.v2ray.ang.BuildConfig
import com.v2ray.ang.account.AccountRuntime
import com.v2ray.ang.dto.entities.ProfileItem
import com.v2ray.ang.fmt.AetherFmt
import java.io.FileNotFoundException
import java.io.IOException
import java.net.InetSocketAddress
import java.net.Socket
import java.net.URI
import java.nio.charset.StandardCharsets
import java.util.Locale
import java.util.UUID
import java.util.concurrent.TimeUnit

internal data class CatalogLocation(
    val id: String,
    val code: String,
    val country: String,
    val city: String,
)

internal object LocationCatalog {
    const val FILE_NAME = "ligh7ning-locations.txt"
    private const val MAX_BYTES = 256_000
    private const val MAX_LOCATIONS = 200
    private const val PERSONAL_FILE = "lightning-open-access-locations.txt"

    // The signed assets are canonical for this installation. Never consult the old MMKV profiles
    // or an on-device provisioned file. Installing a new version replaces this process cache.
    private val personalCatalog by lazy {
        runCatching {
            AngApplication.application.assets.open(PERSONAL_FILE).bufferedReader().use { reader ->
                validatePersonal(reader.readText()).associateBy { it.location.id }
            }
        }.getOrDefault(emptyMap())
    }

    internal class Source(val location: CatalogLocation, val link: String)

    internal fun validatePersonal(contents: String): List<Source> {
        require(contents.length in 1..MAX_BYTES)
        val sources = parse(contents)
        require(sources.size == 27 && sources.map { it.location.code }.distinct().size == sources.size)
        for (source in sources) {
            val profile = decode(source)
            require(profile.aetherProtocol == "masque" && profile.aetherTransport == "h2" &&
                profile.aetherScanMode == "balanced" && profile.aetherIpVersion == "both" &&
                profile.aetherMasqueSni == "chatgpt.com" && profile.aetherPsiphon == "chain" &&
                profile.aetherPsiphonMode == "auto" && profile.aetherPsiphonRegion == source.location.code &&
                !profile.server.isNullOrBlank())
        }
        return sources
    }

    internal fun parse(contents: String): List<Source> {
        val lines = contents.removePrefix("\uFEFF").lineSequence().map(String::trim)
            .filter { it.isNotEmpty() && it != "." }.toList()
        require(lines.isNotEmpty() && lines.size % 3 == 0 && lines.size / 3 <= MAX_LOCATIONS)
        val seen = mutableSetOf<String>()
        return lines.chunked(3).map { (country, label, link) ->
            require(country.length in 2..70 && label.length in 2..110 && !country.contains("://") && !label.contains("://"))
            val route = URI(link)
            val params = route.rawQuery.orEmpty().split('&')
            val code = params.single { it.startsWith("region=") }.substringAfter('=').uppercase(Locale.ROOT)
            require(route.scheme == "aether" && route.userInfo == null)
            require(route.rawAuthority == null || route.host != null && route.port in 1..65535)
            require(code.length == 2 && code in Locale.getISOCountries())
            // Use the location label as written in the file, including names of regions instead of cities.
            val city = label.substringAfter(" - ", label).trim()
            require(city.isNotEmpty())
            val name = "$code:${city.lowercase(Locale.ROOT)}"
            val variant = (1..MAX_LOCATIONS).first { seen.add("$name:$it") }
            val id = UUID.nameUUIDFromBytes("ligh7ning-location:$name:$variant".toByteArray(StandardCharsets.UTF_8)).toString()
            Source(CatalogLocation(id, code, country, city), link)
        }
    }

    /** Parse the complete catalog before publishing anything to the existing profile store. */
    fun load(context: Context): List<CatalogLocation> {
        if (BuildConfig.OPEN_ACCESS) {
            check(personalCatalog.isNotEmpty()) { "The personal catalog could not be loaded" }
            return personalCatalog.values.map(Source::location)
        }
        if (BuildConfig.LIGHTNING_ENTITLEMENT_KEYS.isNotBlank()) {
            val protectedCatalog = AccountRuntime.store.catalog() ?: return emptyList()
            return parse(protectedCatalog).map(Source::location)
        }
        val contents = readCatalog(context) ?: return emptyList()
        val values = parse(contents).map { source -> source.location to decode(source) }
        return values.map { (location, profile) ->
            if (MmkvManager.decodeServerConfig(location.id) != profile) {
                MmkvManager.encodeServerConfig(location.id, profile)
            }
            location
        }
    }

    fun managed(id: String): Boolean =
        BuildConfig.LIGHTNING_ENTITLEMENT_KEYS.isNotBlank() && AccountRuntime.store.managedLocation(id)

    fun personalProfile(id: String): ProfileItem? = personalCatalog[id]?.let(::decode)

    fun managedProfile(id: String): ProfileItem? {
        val catalog = AccountRuntime.store.catalog() ?: return null
        return parse(catalog).firstOrNull { it.location.id == id }?.let(::decode)
    }

    private fun decode(source: Source): ProfileItem {
        val profile = requireNotNull(AetherFmt.parse(source.link))
        require(profile.server.isNullOrBlank() || (profile.serverPort?.toIntOrNull() ?: 0) in 1..65535)
        profile.remarks = "${source.location.country} · ${source.location.city}"
        return profile
    }

    private fun readCatalog(context: Context): String? {
        val stream = try {
            context.assets.open(FILE_NAME)
        } catch (_: FileNotFoundException) {
            // Unprovisioned development builds can still use the existing on-device fixture.
            val file = context.noBackupFilesDir.resolve(FILE_NAME)
            if (!file.isFile) return null
            file.inputStream()
        }
        return stream.use {
            val bytes = ByteArray(MAX_BYTES + 1)
            var length = 0
            while (length < bytes.size) {
                val count = it.read(bytes, length, bytes.size - length)
                if (count < 0) break
                length += count
            }
            require(length in 1..MAX_BYTES)
            String(bytes, 0, length, StandardCharsets.UTF_8)
        }
    }

    /** TCP round trip to the configured gateway, not an end-to-end diagnosis of the VPN. */
    fun gatewayDelay(id: String): Long {
        val profile = MmkvManager.decodeServerConfig(id) ?: return -1
        val host = profile.server ?: return -1
        val port = profile.serverPort?.toIntOrNull() ?: return -1
        return try {
            val started = System.nanoTime()
            Socket().use { it.connect(InetSocketAddress(host, port), 1500) }
            TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - started).coerceAtLeast(1)
        } catch (_: IOException) {
            -1
        }
    }
}
