package com.darkprince.vpn.core.model

enum class PingMethod(val title: String, val hint: String) {
    GET("HTTP GET", "Проверяет ответ 204 через VPN. Рекомендуется."),
    HEAD("HTTP HEAD", "Проверяет ответ 204 через VPN, запрашивая только заголовки."),
    TCP("TCP Connect", "Проверяет доступность порта. Работа VPN не проверяется."),
    ICMP("ICMP Ping", "Проверяет отклик узла. ICMP может быть заблокирован даже при рабочем VPN.");

    val http: Boolean get() = this == GET || this == HEAD

    companion object {
        fun from(value: String?) = entries.firstOrNull { it.name == value } ?: GET
    }
}
