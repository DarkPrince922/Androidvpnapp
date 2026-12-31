package com.darkprince.vpn.data.repo

import com.darkprince.vpn.data.api.dto.SubscriptionListItem
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

internal fun freshSnapshot(savedAt: Long, now: Long, sameSource: Boolean): Boolean =
    sameSource && savedAt > 0 && now - savedAt in 0L until 30 * 60_000L

internal fun otherSubscriptions(list: List<SubscriptionListItem>, selected: Long?) =
    list.filter { it.id != selected && !it.subscriptionUrl.isNullOrBlank() }.distinctBy { it.id }

// Один запрос на ключ. После отмены инициатора оставшийся подписчик может повторить запрос.
internal class SharedRequest<K, T> {
    private val pending = mutableMapOf<K, CompletableDeferred<Result<T>>>()

    suspend fun run(key: K, load: suspend () -> T): T {
        while (true) {
            currentCoroutineContext().ensureActive()
            val mine = CompletableDeferred<Result<T>>()
            val shared = synchronized(pending) { pending.getOrPut(key) { mine } }
            if (shared === mine) {
                val result = runCatching { load() }
                synchronized(pending) { pending.remove(key) }
                mine.complete(result)
                return result.getOrThrow()
            }
            val result = shared.await()
            if (result.exceptionOrNull() !is CancellationException) return result.getOrThrow()
        }
    }
}
