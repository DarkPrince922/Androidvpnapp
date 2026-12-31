package com.darkprince.vpn.core.xray

import com.darkprince.vpn.core.model.ProxyProfile
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import java.net.InetAddress
import java.net.ServerSocket
import kotlinx.serialization.json.put

internal object ProbeConfig {
    private val serviceProtocols = setOf("", "direct", "freedom", "blackhole", "dns", "loopback")

    private fun JsonObject.text(name: String) = (get(name) as? JsonPrimitive)?.content.orEmpty()

    private fun JsonObject.proxies() = (get("outbounds") as? JsonArray).orEmpty()
        .map { it.jsonObject }.filterNot { it.text("protocol") in serviceProtocols }

    fun multipleTargets(profile: ProxyProfile): Boolean = profile.rawConfig?.let {
        Json.parseToJsonElement(it).jsonObject.proxies().size > 1
    } ?: false

    val hosts = listOf("cp.cloudflare.com", "connectivitycheck.gstatic.com")

    // В действующем ядре ограничиваем правило двумя контрольными адресами.
    // Не меняем обычные правила, DNS или резервный выход балансировщика.
    data class Connection(val json: String, val statsTags: Set<String>, val probePort: Int)

    fun localPort(): Int = ServerSocket(0, 1, InetAddress.getByName("127.0.0.1")).use { it.localPort }

    fun connection(profile: ProxyProfile): Connection {
        val port = if (multipleTargets(profile)) localPort() else XrayConfigBuilder.SOCKS_PORT
        val config = configure(profile, port, active = true)
        val tags = config.proxies().map { it.text("tag") }.filter { it.isNotBlank() }.toSet()
        return Connection(config.toString(), tags, port)
    }

    // Только для временного ядра. Прямой выход (включая запасной у
    // балансировщика) не должен давать успешный ответ при отказе VPN.
    fun build(profile: ProxyProfile, port: Int): String = configure(profile, port, active = false).toString()

    private fun configure(profile: ProxyProfile, port: Int, active: Boolean): JsonObject {
        val config = XrayConfigBuilder.template(profile)
        val proxies = config.proxies()
        val multiple = proxies.size > 1
        val original = config.getValue("outbounds") as JsonArray
        val routing = config["routing"] as? JsonObject ?: JsonObject(emptyMap())
        val originalRules = (routing["rules"] as? JsonArray).orEmpty()
        val groups = (routing["balancers"] as? JsonArray).orEmpty().map { it.jsonObject }
        val tagged = original.mapIndexed { i, raw ->
            val out = raw.jsonObject
            if (out.text("tag").isNotBlank() || out !in proxies) out else {
                val tag = generateSequence("probe-proxy-$i") { "$it-" }
                    .first { name -> original.none { it.jsonObject.text("tag") == name } }
                JsonObject(out + ("tag" to JsonPrimitive(tag)))
            }
        }
        val targets = tagged.filter { it.text("protocol") !in serviceProtocols }.map { it.text("tag") }
        val inbound = if (multiple) "dp-probe" else "socks"
        val inboundTags = JsonArray(listOf(JsonPrimitive(inbound)))
        val probeRules = mutableListOf<JsonObject>()
        var singleGroup: String? = null
        val extraGroups = mutableListOf<JsonObject>()
        // Для сложных профилей правила проверяет само ядро в исходном порядке,
        // включая условия по домену, IP и порту. Остальной трафик не трогаем.
        for (element in originalRules) {
            val rule = element.jsonObject
            val inputs = (rule["inboundTag"] as? JsonArray).orEmpty()
            if (inputs.isNotEmpty() && JsonPrimitive("socks") !in inputs) continue
            val group = groups.firstOrNull { it["tag"] != null && it["tag"] == rule["balancerTag"] }
            val scoped = rule.toMutableMap().apply {
                remove("ruleTag")
                put("inboundTag", inboundTags)
            }
            if (group != null) {
                val selectors = (group["selector"] as? JsonArray).orEmpty().map { (it as JsonPrimitive).content }
                val matching = tagged.filter { out -> selectors.any { out.text("tag").startsWith(it) } }
                val candidates = matching.filter { it.text("tag") in targets }
                if (candidates.isEmpty()) continue
                val fallback = group.text("fallbackTag")
                if (matching.size != candidates.size || (fallback.isNotBlank() && fallback !in targets)) {
                    if (!multiple) continue
                    // Никогда не выдаём прямой выход за успешную проверку VPN.
                    val safeTag = generateSequence("dp-probe-${extraGroups.size}") { "$it-" }
                        .first { tag -> groups.none { it.text("tag") == tag } }
                    extraGroups += JsonObject(group + mapOf(
                        "tag" to JsonPrimitive(safeTag),
                        "selector" to JsonArray(candidates.map { it.getValue("tag") }),
                        "fallbackTag" to candidates.first().getValue("tag"),
                    ))
                    scoped["balancerTag"] = JsonPrimitive(safeTag)
                }
            } else if (rule.text("outboundTag") !in targets || !multiple) continue
            if (multiple) {
                probeRules += JsonObject(scoped)
            } else if (singleGroup == null && rule.keys.all { it in setOf("type", "network", "inboundTag", "balancerTag", "ruleTag") } &&
                rule.text("network") in setOf("", "tcp", "tcp,udp", "udp,tcp")
            ) {
                singleGroup = rule.text("balancerTag").takeIf { it.isNotBlank() }
            }
        }
        // Без подходящего правила Xray использует первый выход. Прямой
        // выход в профиле с несколькими прокси не заменяем случайным узлом.
        val defaultProxy = targets.singleOrNull() ?: tagged.first().text("tag").takeIf { it in targets }
        val blocked = generateSequence("dp-probe-block") { "$it-" }
            .first { tag -> tagged.none { it.text("tag") == tag } }
        probeRules += buildJsonObject {
            put("type", "field")
            put("inboundTag", inboundTags)
            if (!multiple) {
                put("network", "tcp")
                put("port", "443")
                put("domain", JsonArray(hosts.map { JsonPrimitive("full:$it") }))
            }
            if (singleGroup != null) put("balancerTag", singleGroup)
            else put("outboundTag", defaultProxy ?: blocked)
        }
        val routes = JsonObject(routing.toMutableMap().apply {
            put("rules", JsonArray(probeRules + if (active) originalRules else emptyList()))
            if (extraGroups.isNotEmpty()) put("balancers", JsonArray(groups + extraGroups))
        })
        val listener = buildJsonObject {
            put("tag", inbound)
            put("listen", "127.0.0.1")
            put("protocol", "socks")
            put("port", port)
            put("settings", buildJsonObject { put("auth", "noauth"); put("udp", false) })
        }
        val outbounds = tagged + listOfNotNull(if (defaultProxy == null) buildJsonObject {
            put("protocol", "blackhole")
            put("tag", blocked)
        } else null)
        if (active) {
            val policy = config["policy"] as? JsonObject ?: JsonObject(emptyMap())
            val system = policy["system"] as? JsonObject ?: JsonObject(emptyMap())
            val counters = JsonObject(system + mapOf(
                "statsOutboundUplink" to JsonPrimitive(true),
                "statsOutboundDownlink" to JsonPrimitive(true),
            ))
            return JsonObject(config + mapOf(
                "policy" to JsonObject(policy + ("system" to counters)),
                "routing" to routes,
                "inbounds" to JsonArray((config.getValue("inbounds") as JsonArray) + listOfNotNull(listener.takeIf { multiple })),
                "outbounds" to JsonArray(outbounds),
            ))
        }
        val temporary = outbounds.map { out ->
            if (out.text("protocol") in setOf("freedom", "direct")) buildJsonObject {
                put("tag", out.text("tag").ifBlank { "direct" })
                put("protocol", "blackhole")
            } else out
        }
        return JsonObject(config.toMutableMap().apply {
            remove("api")
            remove("metrics")
            remove("reverse")
            put("log", buildJsonObject { put("loglevel", "none") })
            put("routing", routes)
            put("inbounds", JsonArray(listOf(listener)))
            put("outbounds", JsonArray(temporary))
        })
    }
}
