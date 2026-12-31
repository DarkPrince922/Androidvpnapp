package com.darkprince.vpn

import com.darkprince.vpn.core.model.PingMethod
import com.darkprince.vpn.core.model.Protocol
import com.darkprince.vpn.core.model.ProxyProfile
import com.darkprince.vpn.core.xray.ProbeConfig
import com.darkprince.vpn.vpn.ServerPing
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import kotlinx.serialization.json.*
import org.junit.Assert.*
import org.junit.Test

class ServerPingTest {
    @Test fun defaultsAndIcmp() {
        assertEquals(PingMethod.GET, PingMethod.from(null))
        assertEquals(PingMethod.GET, PingMethod.from("invalid"))
        for (m in PingMethod.entries) assertEquals(m, PingMethod.from(m.name))
        assertEquals(1L, ServerPing.icmpMillis("ttl=57 time<1 ms"))
        assertEquals(47L, ServerPing.icmpMillis("time=46.82 ms"))
        assertNull(ServerPing.icmpMillis("100% packet loss"))
    }

    @Test fun checksUseOnlyTheSelectedProxy() {
        val raw = """{"inbounds":[{"port":1234}], "outbounds":[
            {"protocol":"freedom","tag":"direct"},{"protocol":"vless","tag":"vpn"}],
            "routing":{"rules":[{"network":"tcp","outboundTag":"direct"}]}}"""
        val profile = ProxyProfile(Protocol.VLESS, "Test", "test.invalid", 443, "", rawConfig = raw)
        fun check(probe: ProxyProfile) = Json.parseToJsonElement(ProbeConfig.build(probe, 30001)).jsonObject
        val config = check(profile)
        val inbound = config.getValue("inbounds").jsonArray.single().jsonObject
        assertEquals("127.0.0.1", inbound.getValue("listen").jsonPrimitive.content)
        assertEquals(30001, inbound.getValue("port").jsonPrimitive.int)
        assertFalse(config.toString().contains("freedom"))
        val rule = config.getValue("routing").jsonObject.getValue("rules").jsonArray.single().jsonObject
        assertEquals("vpn", rule.getValue("outboundTag").jsonPrimitive.content)
        val balanced = check(profile.copy(rawConfig = raw.replace("outboundTag", "balancerTag").replace("direct", "best")))
        // Несуществующая группа не должна перехватить проверку.
        assertFalse(balanced.toString().contains("balancerTag"))
        assertEquals(raw, profile.rawConfig)
    }

    @Test fun exactHttpMethodAndStatus() = runBlocking {
        for (method in listOf(PingMethod.GET, PingMethod.HEAD)) {
            for (status in listOf(204, 200, 302, 502)) {
                val calls = mutableListOf<String>()
                val http = OkHttpClient.Builder().addInterceptor { chain ->
                    val request = chain.request()
                    assertEquals(method.name, request.method)
                    assertTrue(request.url.isHttps)
                    assertEquals("/generate_204", request.url.encodedPath)
                    calls.add(request.url.host)
                    Response.Builder().request(request).protocol(okhttp3.Protocol.HTTP_1_1)
                        .message("test").code(status).body("".toResponseBody()).build()
                }.build()
                val ms = ServerPing.activeDelay(method, http) { true }
                assertEquals(status == 204, ms > 0)
                assertEquals(if (status == 204) ProbeConfig.hosts.take(1) else ProbeConfig.hosts, calls)
            }
        }
    }

    private val multi = ProxyProfile(Protocol.VLESS, "Multiple", "test.invalid", 443, "", rawConfig = """
        {"outbounds":[{"protocol":"vless","tag":"first"},{"protocol":"vless","tag":"second"},
         {"protocol":"freedom","tag":"direct"}],
         "routing":{"balancers":[{"tag":"other","selector":["first"],"fallbackTag":"direct"}],
         "rules":[{"type":"field","inboundTag":["other"],"outboundTag":"first"},
         {"type":"field","domain":["full:cp.cloudflare.com"],"outboundTag":"second"},
         {"type":"field","network":"udp","balancerTag":"other"},
         {"type":"field","port":443,"outboundTag":"second"}]}}
    """)

    @Test fun multipleOutboundsKeepOriginalOrderAndConditions() {
        val active = ProbeConfig.connection(multi)
        val connected = Json.parseToJsonElement(active.json).jsonObject
        val temp = Json.parseToJsonElement(ProbeConfig.build(multi, 30001)).jsonObject
        val rules = temp.getValue("routing").jsonObject.getValue("rules").jsonArray
        assertEquals(4, rules.size)
        assertEquals("second", rules[0].jsonObject["outboundTag"]!!.jsonPrimitive.content)
        assertEquals("udp", rules[1].jsonObject["network"]!!.jsonPrimitive.content)
        assertEquals(443, rules[2].jsonObject["port"]!!.jsonPrimitive.int)
        assertEquals(rules.toList(), connected["routing"]!!.jsonObject["rules"]!!.jsonArray.take(4))
        assertEquals(8, connected["routing"]!!.jsonObject["rules"]!!.jsonArray.size)
        assertEquals(2, connected["inbounds"]!!.jsonArray.size)
        assertEquals(active.probePort, connected["inbounds"]!!.jsonArray.last().jsonObject["port"]!!.jsonPrimitive.int)
        assertEquals("socks", temp["inbounds"]!!.jsonArray.single().jsonObject["protocol"]!!.jsonPrimitive.content)
        val safe = temp["routing"]!!.jsonObject["balancers"]!!.jsonArray.last().jsonObject
        assertEquals("first",safe["fallbackTag"]!!.jsonPrimitive.content)
        assertEquals(rules[1].jsonObject["balancerTag"], safe["tag"])
    }

    @Test fun noArbitraryProxyWhenDefaultIsDirect() {
        val raw = """{"outbounds":[{"protocol":"freedom","tag":"direct"},
            {"protocol":"vless","tag":"one"},{"protocol":"vless","tag":"two"}]}"""
        val temp = Json.parseToJsonElement(ProbeConfig.build(multi.copy(rawConfig = raw), 30002)).jsonObject
        val tag = temp["routing"]!!.jsonObject["rules"]!!.jsonArray.last().jsonObject["outboundTag"]
        val out = temp["outbounds"]!!.jsonArray.single { it.jsonObject["tag"] == tag }
        assertEquals("blackhole",out.jsonObject["protocol"]!!.jsonPrimitive.content)
    }
}
