package com.darkprince.vpn.ui.screens

import com.darkprince.vpn.core.model.PingMethod
import com.darkprince.vpn.core.model.ProxyProfile
import com.darkprince.vpn.ui.theme.nameWithoutEmoji

/** Состояние из настроек и действия. В списке не хранятся профили или данные учётной записи. */
data class ServerTools(
    val favorites: Set<String> = emptySet(),
    val toggleFavorite: (String) -> Unit = {},
    val method: PingMethod = PingMethod.GET,
    val setMethod: (PingMethod) -> Unit = {},
    val cancel: () -> Unit = {},
    val pingOne: (String) -> Unit = {},
)

internal enum class ServerFilter(val title: String) {
    ALL("Все"), WIFI("Wi-Fi"), LTE("LTE"), FAVORITES("Избранные")
}

internal enum class ServerOrder(val title: String) {
    ORIGINAL("Как в подписке"), DELAY("По задержке"), NAME("По названию"), STARS("Сначала избранные")
}

private val splitName = Regex("""\s*[·•|]\s*|\s+[—–]\s+""")
private val linkType = Regex("""(?i)(?<![\p{L}\d])(wi[\s‐‑-]?fi|lte)(?![\p{L}\d])""")
private val technical = Regex("""(?i)^(xhttp|tcp|ws|grpc|vless|vision|reality|tls|hysteria2|cloudflare)$""")

internal data class ServerLabel(
    val title: String, val subtitle: String, val headline: String, val network: String?,
)

/** Показываем только подписи из подписки. Отсутствие метки LTE не означает Wi-Fi. */
internal fun serverLabel(name: String, description: String? = null): ServerLabel {
    val clean = nameWithoutEmoji(name).trimStart('\uFE0F', ' ')
    val mode = linkType.find(clean) ?: description?.let { linkType.find(it) }
    val network = mode?.let { if (it.value.equals("lte", true)) "LTE" else "Wi-Fi" }
    val parts = clean.split(splitName).map { it.trim() }.filter(String::isNotEmpty)
    val main = parts.firstOrNull() ?: clean.ifBlank { "Сервер" }
    val others = parts.drop(1).filterNot(linkType::matches)
    val extra = description?.trim()?.takeIf { it.isNotBlank() && !linkType.matches(it) }
    val subtitle = (others + listOfNotNull(extra)).distinct().joinToString(" · ")
    val headline = others.firstOrNull()?.takeUnless(technical::matches) ?: main
    return ServerLabel(main, subtitle, headline, network)
}

internal fun pingLabel(ms: Long?): String = when {
    ms == null -> "—"
    ms == -1L -> "Нет ответа"
    ms < 0 -> "Недоступно"
    else -> "$ms мс"
}

internal fun serverIndices(
    servers: List<ProxyProfile>, pings: Map<String, Long>, query: String,
    filter: ServerFilter = ServerFilter.ALL, favorites: Set<String> = emptySet(),
    order: ServerOrder = ServerOrder.ORIGINAL,
): List<Int> {
    val words = query.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
    val indices = servers.indices.filter { index ->
        val server = servers[index]
        val matches = when (filter) {
            ServerFilter.ALL -> true
            ServerFilter.FAVORITES -> server.key in favorites
            else -> serverLabel(server.name, server.serverDescription).network == filter.title
        }
        matches && words.all { word ->
            server.name.contains(word, ignoreCase = true) ||
                server.serverDescription?.contains(word, ignoreCase = true) == true ||
                server.transportParts.any { it.contains(word, ignoreCase = true) }
        }
    }
    return when (order) {
        ServerOrder.ORIGINAL -> indices
        ServerOrder.DELAY -> indices.sortedBy { index ->
            when (val ping = pings[servers[index].key]) {
                null -> Long.MAX_VALUE - 1
                else -> if (ping < 0) Long.MAX_VALUE else ping
            }
        }
        ServerOrder.NAME -> indices.sortedBy { nameWithoutEmoji(servers[it].name).lowercase() }
        ServerOrder.STARS -> indices.sortedByDescending { servers[it].key in favorites }
    }
}
