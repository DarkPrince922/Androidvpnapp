package com.darkprince.vpn.ui.vm

import com.darkprince.vpn.core.model.ProxyProfile
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext

/** Активные узлы уже меряем, остальные ещё в очереди либо получили результат. */
data class PingProgress(
    val total: Int,
    val active: Set<String> = emptySet(),
    val results: Map<String, Long> = emptyMap(),
)

private const val PING_PARALLEL = 4

/** Вызывается на главном потоке. На IO уходит только блокирующий замер. */
internal suspend fun runPingBatch(
    servers: List<ProxyProfile>,
    measure: (ProxyProfile) -> Long,
    onProgress: (PingProgress) -> Unit,
): Map<String, Long> {
    val targets = servers.distinctBy { it.key }
    val slots = Semaphore(PING_PARALLEL)
    var progress = PingProgress(targets.size)
    onProgress(progress)
    coroutineScope {
        targets.forEach { profile ->
            launch {
                slots.withPermit {
                    ensureActive()
                    val key = profile.key
                    progress = progress.copy(active = progress.active + key)
                    onProgress(progress)
                    val ms = try {
                        withContext(Dispatchers.IO) { measure(profile) }
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (_: Exception) {
                        -1L
                    }
                    ensureActive()
                    progress = progress.copy(
                        active = progress.active - key,
                        results = progress.results + (key to ms),
                    )
                    onProgress(progress)
                }
            }
        }
    }
    return progress.results
}
