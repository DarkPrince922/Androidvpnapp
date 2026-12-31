package com.darkprince.vpn.debug

import android.os.Bundle
import android.os.SystemClock
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Scaffold
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import com.darkprince.vpn.core.model.Protocol
import com.darkprince.vpn.core.model.ProxyProfile
import com.darkprince.vpn.ui.screens.HomeContent
import com.darkprince.vpn.ui.theme.AnimatedBackground
import com.darkprince.vpn.ui.theme.AppTheme
import com.darkprince.vpn.ui.theme.AquaIcon
import com.darkprince.vpn.ui.theme.AquaNavBar
import com.darkprince.vpn.ui.theme.AquaNavItem
import com.darkprince.vpn.ui.theme.PulsePalette
import com.darkprince.vpn.ui.vm.HomeUiState
import com.darkprince.vpn.vpn.TrafficStats
import com.darkprince.vpn.vpn.VpnState
import com.darkprince.vpn.vpn.VpnStateStore

/**
 * Отладочный просмотр дизайна: те же экраны, что в приложении, но с
 * поддельными данными. Запуск: `am start -n .../.debug.DesignPreviewActivity
 * --es screen home_off|home_on|home_compact|home_light|settings|ping|ping_compact`.
 */
class DesignPreviewActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val screen = intent.getStringExtra("screen") ?: "home_off"
        val on = screen in setOf("home_on", "home_compact", "home_light", "servers", "ping", "ping_compact")
        VpnStateStore.setState(if (on) VpnState.CONNECTED else VpnState.DISCONNECTED)

        fun node(name: String, protocol: Protocol, security: String, network: String) =
            ProxyProfile(
                protocol = protocol, name = name, address = "x", port = 443, userId = "u",
                security = security, network = network,
            )

        val servers = listOf(
            node("🇩🇪 Германия · Франкфурт", Protocol.VLESS, "reality", "xhttp"),
            node("🇫🇮 Финляндия · Хельсинки", Protocol.VLESS, "tls", "xhttp"),
            node("🇳🇱 Нидерланды · Akenai", Protocol.VLESS, "reality", "tcp"),
            node("🇵🇱 Польша · LTE", Protocol.VLESS, "reality", "tcp"),
            node("🇸🇪 Швеция · Cloudflare", Protocol.VLESS, "tls", "ws"),
            node("🇹🇼 Тайвань · Hysteria2", Protocol.HYSTERIA2, "tls", "tcp"),
        )
        val pings = mapOf(
            servers[0].key to 42L, servers[1].key to 31L, servers[2].key to 76L,
            servers[3].key to 36L, servers[4].key to 185L, servers[5].key to -1L,
        )
        val state = HomeUiState(
            servers = servers, selectedServer = 0, pings = pings,
            pingProgress = if (screen.startsWith("ping")) com.darkprince.vpn.ui.vm.PingProgress(
                total = servers.size,
                targets = servers.map { it.key }.toSet(),
                active = servers.subList(1, 5).map { it.key }.toSet(),
                results = mapOf(servers.first().key to 42L),
            ) else null,
            subUserInfo = com.darkprince.vpn.data.repo.SubscriptionUserInfo(
                expireUnix = System.currentTimeMillis() / 1000 + 36 * 86400 + 4,
            ),
        )
        val items = listOf(
            AquaNavItem("home", "Главная", AquaIcon.Home),
            AquaNavItem("plans", "Тарифы", AquaIcon.Cart),
            AquaNavItem("balance", "Баланс", AquaIcon.Wallet),
            AquaNavItem("settings", "Ещё", AquaIcon.Gear),
        )

        setContent {
            AppTheme(if (screen == "home_light") com.darkprince.vpn.ui.theme.IndigoPalette else PulsePalette) {
                AnimatedBackground {
                    Scaffold(
                        contentColor = androidx.compose.material3.MaterialTheme.colorScheme.onBackground,
                        containerColor = Color.Transparent,
                        bottomBar = {
                            AquaNavBar(items, when (screen) { "settings" -> 3; else -> 0 }, on, {})
                        },
                    ) { inner ->
                        Box(Modifier.fillMaxSize().padding(inner)) {
                            if (screen == "settings") {
                                com.darkprince.vpn.ui.screens.SettingsScreen(
                                    user = null, guestMode = false, usingSharedSubscription = false,
                                    onOpenReferral = {}, onOpenGifts = {}, onOpenPromo = {}, onOpenDocs = {},
                                    pingMethod = com.darkprince.vpn.core.model.PingMethod.GET, onSelectPingMethod = {},
                                    onOpenApps = {}, autoConnectMode = "off", onSelectAutoConnect = {},
                                    failover = true, onToggleFailover = {}, killSwitch = false,
                                    onToggleKillSwitch = {}, onOpenVpnSettings = {}, onOpenShare = {},
                                    onOpenDevices = {}, onOpenSupport = {}, onOpenDiagnostics = {},
                                    onOpenNews = {}, newsUnreadCount = 2, supportUnreadCount = 1,
                                    onCreateAccount = {}, onLinkEmail = {}, onDropSharedSubscription = {},
                                    onLogout = {}, selectedThemeId = "pulse", onSelectTheme = {},
                                )
                            } else {
                                HomeContent(
                                    state = state,
                                    compact = screen.endsWith("_compact"),
                                    vpnState = if (on) VpnState.CONNECTED else VpnState.DISCONNECTED,
                                    stats = TrafficStats(
                                        uplinkBytes = 90_500_000L,
                                        downlinkBytes = 1_331_000_000L,
                                    ),
                                    vpnError = null,
                                    notice = null,
                                    switchedFrom = null,
                                    connectedSince = SystemClock.elapsedRealtime() - 2_537_000L,
                                    onPowerClick = {},
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
