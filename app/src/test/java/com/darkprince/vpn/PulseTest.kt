package com.darkprince.vpn

import com.darkprince.vpn.core.model.Protocol
import com.darkprince.vpn.core.model.ProxyProfile
import com.darkprince.vpn.ui.screens.*
import com.darkprince.vpn.ui.vm.runPingBatch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class PulseTest {
    private fun node(name: String, description: String? = null) =
        ProxyProfile(Protocol.VLESS, name, "example.invalid", 443, "test", serverDescription = description)
    private val servers = listOf(
        node("🇳🇱 Нидерланды • Амстердам · Wi-Fi"),
        node("🇩🇪 Германия · Франкфурт"),
        node("🇵🇱 Польша | Варшава · LTE"),
        node("Автовыбор", "Wi‑Fi"),
        node("Польша · Варшава", "LTE"),
    )

    @Test fun datesUseTheSameDayAcrossUtcMidnight() {
        val zone = java.time.ZoneId.of("Europe/Moscow")
        val end = subscriptionDate("2027-01-30T21:59:00Z", zone = zone)!!
        assertEquals("31.01.2027",end.full)
        assertEquals("31 января",end.label(false))
        assertEquals("31.01",end.label(true))
        assertEquals(1,end.daysFrom(java.time.LocalDate.of(2027,1,30)))
        assertEquals(end, subscriptionDate("2027-01-30T21:59:00",zone=zone))
        assertEquals(end, subscriptionDate("invalid",end.instant!!.epochSecond,zone))
        assertEquals("30.01.2027", subscriptionDate("2027-01-30",zone=zone)!!.full)
        assertNull(subscriptionDate(null,0,zone))
        assertNull(subscriptionDate("bad",Long.MAX_VALUE,zone))
    }

    @Test fun headingsKeepLocationAndSeparateNetwork() {
        assertEquals(ServerLabel("Нидерланды","Амстердам","Амстердам","Wi-Fi"), serverLabel(servers[0].name))
        assertEquals("Германия", serverLabel("🇩🇪 Германия · XHTTP").headline)
        assertEquals("Польша", serverLabel("🇵🇱 Польша · LTE").headline)
        assertEquals("Польша", serverLabel("Польша").title)
        assertEquals("Сервер", serverLabel(" ").title)
        assertNull(serverLabel("Alternative").network)
    }

    @Test fun filtersDoNotInventNetwork() {
        assertEquals(listOf(0,3), serverIndices(servers,emptyMap(),"",ServerFilter.WIFI))
        assertEquals(listOf(2,4), serverIndices(servers,emptyMap(),"",ServerFilter.LTE))
        assertEquals(listOf(0,1,2,3,4), serverIndices(servers,emptyMap(),""))
    }

    @Test fun searchAndSortRetainOriginalIndices() {
        val pings = mapOf(servers[2].key to -1L, servers[4].key to 7L)
        assertEquals(listOf(4,2), serverIndices(servers,pings,"ВАРШ поЛ",order=ServerOrder.DELAY))
        assertEquals(listOf(4,0,1,3,2),serverIndices(servers,pings,"",order=ServerOrder.DELAY))
        assertEquals(listOf(3,1,0,2,4),serverIndices(servers,pings,"",order=ServerOrder.NAME))
        assertTrue(serverIndices(servers,pings,"xxx").isEmpty())
    }

    @Test fun starsFollowServersWhenListChanges() {
        val stars = setOf(servers.last().key)
        assertEquals(listOf(4),serverIndices(servers,emptyMap(),"",ServerFilter.FAVORITES,stars))
        assertEquals(listOf(0),serverIndices(servers.reversed(),emptyMap(),"",ServerFilter.FAVORITES,stars))
        assertEquals(listOf(4,0,1,2,3),serverIndices(servers,emptyMap(),"",ServerFilter.ALL,stars,ServerOrder.STARS))
    }

    @Test fun noResultIsNotAPositivePing() {
        assertEquals("—",pingLabel(null))
        assertEquals("Нет ответа",pingLabel(-1))
        assertEquals("Недоступно",pingLabel(-2))
        assertEquals("0 мс",pingLabel(0))
    }

    @Test fun smallProbeBatchOnlyAnimatesItsOwnServers() = runBlocking {
        val targets=servers.take(2)
        val results=runPingBatch(targets+targets,1,{ 55 }) { progress ->
            assertEquals(2,progress.total)
            assertEquals(targets.map { it.key }.toSet(),progress.targets)
            assertFalse(servers[2].key in progress.targets)
            assertTrue(progress.active.size<=1)
        }
        assertEquals(2,results.size)
    }
}
