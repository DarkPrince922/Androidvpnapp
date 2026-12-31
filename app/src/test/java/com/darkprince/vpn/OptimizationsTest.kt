package com.darkprince.vpn

import com.darkprince.vpn.core.model.PingMethod
import com.darkprince.vpn.core.model.Protocol
import com.darkprince.vpn.vpn.ServerPing
import okhttp3.OkHttpClient
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import com.darkprince.vpn.core.model.ProxyProfile
import com.darkprince.vpn.core.xray.ProbeConfig
import com.darkprince.vpn.data.api.dto.SubscriptionListItem
import com.darkprince.vpn.data.repo.*
import com.darkprince.vpn.ui.vm.automaticTargets
import kotlinx.coroutines.*
import kotlinx.serialization.json.*
import org.junit.Assert.*
import org.junit.Test

class OptimizationsTest {
    @Test fun oneDownloadPerSource() {
        val list = (1L..3L).map { SubscriptionListItem(it, subscriptionUrl = "https://example.invalid/$it") }
        val candidates = list + list + SubscriptionListItem(4)
        assertEquals(listOf(1L, 3L), otherSubscriptions(candidates, 2).map { it.id })
        assertTrue(freshSnapshot(1, 1800000, true))
        assertFalse(freshSnapshot(1, 1800001, true))
        assertFalse(freshSnapshot(2, 1, true))
        assertFalse(freshSnapshot(1, 1, false))
    }

    @Test fun inFlightOnlyAndIsolatedByAccount() = runBlocking {
        val calls = SharedRequest<String, Int>()
        val gate = CompletableDeferred<Unit>()
        var count = 0
        fun fetch(user: String) = async(start = CoroutineStart.UNDISPATCHED) {
            calls.run(user) { val n = ++count; gate.await(); n }
        }
        val results = listOf(fetch("a"), fetch("a"), fetch("b"))
        gate.complete(Unit)
        assertEquals(listOf(1, 1, 2), results.awaitAll())
        assertEquals(3, fetch("a").await())
    }

    @Test fun cancelledOwnerDoesNotPoisonWaiters() = runBlocking {
        val calls = SharedRequest<String, Int>()
        val first = launch(start = CoroutineStart.UNDISPATCHED) { calls.run("a") { awaitCancellation() } }
        val second = async(start = CoroutineStart.UNDISPATCHED) { calls.run("a") { 9 } }
        first.cancelAndJoin()
        assertEquals(9, second.await())
    }

    private val servers = (1..5).map { ProxyProfile(Protocol.VLESS, "$it", "test.invalid", 443, "id") }

    @Test fun automaticChecksStayBounded() {
        val pair = listOf(servers[2], servers[0])
        assertEquals(pair, automaticTargets(servers, 2, emptyMap()))
        assertTrue(automaticTargets(servers, 2, pair.associate { it.key to 5L }).isEmpty())
    }

    @Test fun activeHttpRequires204AndRetriesOnlyOnFailure() = runBlocking {
        suspend fun check(codes: List<Int>, expected: Boolean, attempts: Int) {
            val hosts = mutableListOf<String>()
            val client = OkHttpClient.Builder().addInterceptor { chain ->
                val request = chain.request()
                assertEquals("HEAD", request.method)
                val code = codes[hosts.size]
                hosts += request.url.host
                Response.Builder().request(request).protocol(okhttp3.Protocol.HTTP_1_1)
                    .message("test").code(code).body("".toResponseBody()).build()
            }.build()
            val delay = ServerPing.activeDelay(PingMethod.HEAD, client) { true }
            assertEquals(expected, delay > 0)
            assertEquals(attempts, hosts.size)
            assertEquals(attempts, hosts.distinct().size)
            assertEquals(-1L, ServerPing.activeDelay(PingMethod.GET, client) { false })
        }
        check(listOf(204), true, 1)
        check(listOf(302, 204), true, 2)
        check(listOf(200, 302), false, 2)
    }

    @Test fun activeProbeAvoidsDirectBalancerFallback() {
        val raw = """{"outbounds":[{"protocol":"freedom","tag":"direct"},{"protocol":"vless","tag":"vpn"}],
            "routing":{"balancers":[{"tag":"best","selector":["vpn"],"fallbackTag":"direct"}],
            "rules":[{"network":"tcp","balancerTag":"best"}]}}"""
        fun rule(config: String) = Json.parseToJsonElement(ProbeConfig.connection(
            servers.first().copy(rawConfig = config)).json).jsonObject["routing"]!!.jsonObject["rules"]!!.jsonArray.first().jsonObject
        assertEquals("vpn", rule(raw)["outboundTag"]!!.jsonPrimitive.content)
        assertEquals("best", rule(raw.replace("fallbackTag\":\"direct", "fallbackTag\":\"vpn"))["balancerTag"]!!.jsonPrimitive.content)
    }

    @Test fun tunnelCheckPrecedesDirectRuleAndPreservesOrdinaryTraffic() {
        val raw = """{"outbounds":[{"protocol":"freedom","tag":"direct"},{"protocol":"vless","tag":"vpn"}],
            "routing":{"rules":[{"network":"tcp","outboundTag":"direct"}]}}"""
        val active = ProbeConfig.connection(servers.first().copy(rawConfig = raw))
        val config = Json.parseToJsonElement(active.json).jsonObject
        assertEquals(setOf("vpn"), active.statsTags)
        assertTrue(config["policy"]!!.jsonObject["system"]!!.jsonObject["statsOutboundUplink"]!!.jsonPrimitive.boolean)
        val rules = config.getValue("routing").jsonObject.getValue("rules").jsonArray
        assertEquals(2, rules.size)
        assertEquals("vpn", rules.first().jsonObject.getValue("outboundTag").jsonPrimitive.content)
        assertEquals(2, rules.first().jsonObject.getValue("domain").jsonArray.size)
        assertEquals("direct", rules.last().jsonObject.getValue("outboundTag").jsonPrimitive.content)
    }
}
