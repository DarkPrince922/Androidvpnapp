package com.darkprince.vpn.vpn

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.os.SystemClock
import com.darkprince.vpn.core.model.PingMethod
import com.darkprince.vpn.core.model.Protocol
import com.darkprince.vpn.core.model.ProxyProfile
import com.darkprince.vpn.core.xray.ProbeConfig
import com.darkprince.vpn.core.xray.XrayConfigBuilder
import com.darkprince.vpn.data.repo.SharedRequest
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import okhttp3.ConnectionPool
import okhttp3.OkHttpClient
import okhttp3.Request
import java.net.Proxy
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket
import java.util.concurrent.TimeUnit
import kotlin.math.roundToLong
import libv2ray.CoreCallbackHandler
import libv2ray.Libv2ray

/** -1 означает отсутствие ответа, -2 — недоступный способ измерения. */
object ServerPing {
    private const val CONNECT_TIMEOUT_MS = 2_000
    private val temporary = Semaphore(2)
    private val fullConfig = Semaphore(1)
    private data class Target(val profile: ProxyProfile, val method: PingMethod, val network: Network?)
    private val running = SharedRequest<Target, Long>()
    private class Tunnel(val profile: ProxyProfile, val port: Int) {
        val requests = SharedRequest<Pair<PingMethod, Network?>, Long>()
    }

    @Volatile private var active: Tunnel? = null

    internal fun setActive(profile: ProxyProfile?, port: Int = XrayConfigBuilder.SOCKS_PORT) {
        active = profile?.let { Tunnel(it, port) }
    }

    private val client by lazy {
        OkHttpClient.Builder()
            .proxy(Proxy(Proxy.Type.SOCKS, InetSocketAddress("127.0.0.1", XrayConfigBuilder.SOCKS_PORT)))
            .connectionPool(ConnectionPool(0, 1, TimeUnit.SECONDS))
            .followRedirects(false).followSslRedirects(false).retryOnConnectionFailure(false)
            .callTimeout(4, TimeUnit.SECONDS).build()
    }

    private fun via(port: Int) = if (port == XrayConfigBuilder.SOCKS_PORT) client else
        client.newBuilder().proxy(Proxy(Proxy.Type.SOCKS, InetSocketAddress("127.0.0.1", port))).build()

    internal suspend fun throughTunnel(context: Context, profile: ProxyProfile, method: PingMethod): Long {
        val tunnel = active?.takeIf { it.profile == profile } ?: return -1L
        return tunnel.requests.run(method to physicalNetwork(context)) {
            activeDelay(method, via(tunnel.port)) { active === tunnel }
        }
    }

    internal suspend fun activeDelay(method: PingMethod, http: OkHttpClient, current: () -> Boolean): Long {
        require(method.http)
        for (host in ProbeConfig.hosts) {
            currentCoroutineContext().ensureActive()
            if (!current()) return -1L
            val request = Request.Builder().url("https://$host/generate_204")
                .method(method.name, null).header("Cache-Control", "no-cache").build()
            val start = System.nanoTime()
            try {
                http.newCall(request).execute().use {
                    if (it.code == 204 && current())
                        return ((System.nanoTime() - start) / 1_000_000).coerceAtLeast(1L)
                }
            } catch (_: java.io.IOException) {
                // Второй адрес может отвечать, когда первый недоступен.
            }
        }
        return -1L
    }

    private suspend fun webDelay(context: Context, profile: ProxyProfile, method: PingMethod): Long {
        if (active?.profile == profile) return throughTunnel(context, profile, method)
        suspend fun check() = temporary.withPermit {
            currentCoroutineContext().ensureActive()
            if (active?.profile == profile) throughTunnel(context, profile, method)
            else httpDelay(context, profile, method)
        }
        return running.run(Target(profile, method, physicalNetwork(context))) {
            if (profile.rawConfig == null) check() else fullConfig.withPermit { check() }
        }
    }
    private val callback = object : CoreCallbackHandler {
        override fun startup(): Long = 0
        override fun shutdown(): Long = 0
        override fun onEmitStatus(status: Long, message: String?): Long = 0
    }

    suspend fun measure(context: Context, profile: ProxyProfile, method: PingMethod): Long = try {
        val host = profile.address.trim().removeSurrounding("[", "]")
        when {
            method.http -> webDelay(context, profile, method)
            host.isBlank() || host == "-" || ProbeConfig.multipleTargets(profile) -> -2L
            method == PingMethod.ICMP -> icmpDelay(context, host)
            overUdp(profile) || profile.port !in 1..65535 -> -2L
            else -> tcpDelay(context, host, profile.port)
        }
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        -1L
    } catch (_: LinkageError) {
        -2L
    }

    private fun overUdp(profile: ProxyProfile): Boolean {
        val network = profile.network.lowercase()
        return profile.protocol == Protocol.HYSTERIA2 ||
            profile.protocol == Protocol.TUIC ||
            profile.protocol == Protocol.WIREGUARD ||
            // незнакомый протокол: чем он ходит, мы не знаем
            profile.protocol == Protocol.OTHER ||
            network in setOf("kcp", "mkcp", "quic", "hysteria")
    }

    private fun tcpDelay(context: Context, host: String, port: Int): Long {
        val network = physicalNetwork(context)
        // Имя разрешаем заранее и на той же сети: время DNS — не задержка сервера.
        val addresses = runCatching {
            (network?.getAllByName(host) ?: InetAddress.getAllByName(host)).toList()
        }.getOrDefault(emptyList())

        for (address in addresses.take(2)) {
            val ms = connectTime(network, InetSocketAddress(address, port))
            if (ms >= 0) return ms.coerceAtLeast(1L)
        }
        return -1L
    }

    private fun connectTime(network: Network?, target: InetSocketAddress): Long {
        val socket = runCatching { network?.socketFactory?.createSocket() }.getOrNull() ?: Socket()
        return try {
            val start = SystemClock.elapsedRealtimeNanos()
            socket.connect(target, CONNECT_TIMEOUT_MS)
            (SystemClock.elapsedRealtimeNanos() - start) / 1_000_000
        } catch (_: Exception) {
            -1L
        } finally {
            runCatching { socket.close() }
        }
    }

    /**
     * Настоящая сеть телефона — не VPN. Приложение и так исключено из своего
     * туннеля, но полагаться на это здесь незачем: сокет, открытый на
     * конкретной сети, в туннель не попадёт при любых настройках.
     */
    internal fun physicalNetwork(context: Context): Network? {
        val manager = context.getSystemService(ConnectivityManager::class.java) ?: return null
        val isPhysical = { network: Network? ->
            val caps = network?.let { runCatching { manager.getNetworkCapabilities(it) }.getOrNull() }
            caps != null &&
                caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
                caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_VPN)
        }
        val active = runCatching { manager.activeNetwork }.getOrNull()
        if (isPhysical(active)) return active
        @Suppress("DEPRECATION")
        return runCatching { manager.allNetworks.firstOrNull { isPhysical(it) } }.getOrNull()
    }

    private val icmpTime = Regex("""time[=<]\s*([0-9]+(?:[.,][0-9]+)?)\s*ms""")

    internal fun icmpMillis(output: String): Long? =
        icmpTime.find(output)?.groupValues?.get(1)?.replace(',', '.')?.toDoubleOrNull()
            ?.roundToLong()?.coerceAtLeast(1L)

    private fun icmpDelay(context: Context, host: String): Long {
        val network = physicalNetwork(context)
        val addresses = network?.getAllByName(host) ?: InetAddress.getAllByName(host)
        for (ip in addresses.take(2)) {
            val tool = if (ip is java.net.Inet6Address) "/system/bin/ping6" else "/system/bin/ping"
            val process = try {
                ProcessBuilder(tool, "-n", "-c", "1", "-W", "2", ip.hostAddress)
                    .redirectErrorStream(true).start()
            } catch (_: java.io.IOException) {
                continue
            }
            try {
                if (!process.waitFor(3, TimeUnit.SECONDS)) return -1L
                val output = process.inputStream.bufferedReader().use { it.readText() }
                if (process.exitValue() == 0) return icmpMillis(output) ?: -2L
                if (process.exitValue() == 1) return -1L
            } finally {
                process.destroyForcibly()
            }
        }
        return -2L
    }

    private suspend fun httpDelay(context: Context, profile: ProxyProfile, method: PingMethod): Long {
        CoreEnv.ensure(context)
        val port = ProbeConfig.localPort()
        val config = ProbeConfig.build(profile, port)
        val controller = Libv2ray.newCoreController(callback)
        try {
            controller.startLoop(config, -1)
            return activeDelay(method, via(port)) { true }
        } finally {
            runCatching { controller.stopLoop() }
        }
    }
}
