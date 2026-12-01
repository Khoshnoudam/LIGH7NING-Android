package com.v2ray.ang.handler

import com.v2ray.ang.vm.quickestGateways
import com.v2ray.ang.vm.quickestTunnel
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Test

class LocationCatalogTest {
    private val section = """
        United Kingdom
        Unidet Kingdom - England
        aether://192.0.2.1:8443?region=GB&transport=h2#Example
        .
        United States
        United States - New Jersey
        aether://198.51.100.2:443?region=US&transport=h2#Example
    """.trimIndent()

    @Test
    fun listsEachRegionAndKeepsItsPrivateRouteExactly() {
        val catalog = LocationCatalog.parse("\uFEFF" + section.replace("\n", "\r\n"))
        assertEquals(listOf("GB", "US"), catalog.map { it.location.code })
        assertEquals(listOf("England", "New Jersey"), catalog.map { it.location.city })
        assertEquals("aether://192.0.2.1:8443?region=GB&transport=h2#Example", catalog[0].link)
        assertEquals(catalog.map { it.location.id }, LocationCatalog.parse(section).map { it.location.id })
        assertNotEquals(catalog[0].location.id, catalog[1].location.id)
    }

    @Test
    fun rejectsAmbiguousOrIncompletePrivateData() {
        assertThrows(IllegalArgumentException::class.java) { LocationCatalog.parse(section + "\nMissing a route") }
        assertThrows(IllegalArgumentException::class.java) { LocationCatalog.parse(section.replace("region=GB", "region=GB&region=AU")) }
    }

    @Test
    fun ranksSuccessfulMeasurementsWithoutPromotingFailuresOrMissingValues() {
        val ids = listOf("no-result", "city-a", "unreachable", "city-b")
        assertEquals(listOf("city-b", "city-a"), quickestGateways(ids, mapOf("city-a" to 39, "unreachable" to -1, "city-b" to 12)))
        assertEquals("city-a", quickestTunnel(ids, mapOf("city-a" to 96, "city-b" to 160)))
        assertNull(quickestTunnel(ids, mapOf("city-a" to 0, "city-b" to -1)))
    }
}
