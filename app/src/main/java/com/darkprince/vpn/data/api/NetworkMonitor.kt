package com.darkprince.vpn.data.api

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.os.SystemClock

/**
 * Следит, когда у телефона пропадает и снова появляется интернет.
 *
 * Вернулся после пропажи — сообщаем [ServiceHealth.networkReturned]: экраны
 * с ошибкой перезагружаются, сокет событий переподключается сразу, а не
 * через минуты ожидания.
 *
 * Короткие «пропажи» не в счёт: при включении и выключении VPN сеть по
 * умолчанию меняется за доли секунды, и это не обрыв.
 */
object NetworkMonitor {
    private val changes = kotlinx.coroutines.flow.MutableSharedFlow<Unit>(
        extraBufferCapacity = 1, onBufferOverflow = kotlinx.coroutines.channels.BufferOverflow.DROP_OLDEST,
    )
    val networkChanges: kotlinx.coroutines.flow.SharedFlow<Unit> = changes

    @Volatile private var lostAt = 0L
    @Volatile private var online = true

    fun start(context: Context) {
        val manager = context.getSystemService(ConnectivityManager::class.java) ?: return
        // Физическая сеть может смениться и при непрерывной работе VPN.
        runCatching {
            val request = android.net.NetworkRequest.Builder()
                .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                .addCapability(NetworkCapabilities.NET_CAPABILITY_NOT_VPN).build()
            manager.registerNetworkCallback(request, object : ConnectivityManager.NetworkCallback() {
                override fun onAvailable(network: Network) { changes.tryEmit(Unit) }
                override fun onLost(network: Network) { changes.tryEmit(Unit) }
            })
        }
        // Запустились без сети — помним об этом сразу. Иначе первое её
        // появление не считалось бы возвращением, и экраны, открытые
        // офлайн, так и оставались пустыми.
        online = runCatching {
            manager.getNetworkCapabilities(manager.activeNetwork)
                ?.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED) == true
        }.getOrDefault(true)
        if (!online) lostAt = SystemClock.elapsedRealtime() - MIN_OUTAGE_MS
        runCatching {
            manager.registerDefaultNetworkCallback(object : ConnectivityManager.NetworkCallback() {
                override fun onCapabilitiesChanged(network: Network, caps: NetworkCapabilities) {
                    changes.tryEmit(Unit)
                    val validated = caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
                        caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
                    if (validated && !online) {
                        online = true
                        if (SystemClock.elapsedRealtime() - lostAt >= MIN_OUTAGE_MS) {
                            ServiceHealth.networkReturned()
                            CabinetEvents.kick()
                        }
                    }
                }

                override fun onLost(network: Network) {
                    if (online) lostAt = SystemClock.elapsedRealtime()
                    online = false
                }
            })
        }
    }

    private const val MIN_OUTAGE_MS = 3_000L
}
