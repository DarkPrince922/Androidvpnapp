package com.darkprince.vpn.data.repo

import com.darkprince.vpn.data.api.dto.SubscriptionListItem
import com.darkprince.vpn.data.prefs.AppPrefs
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import retrofit2.HttpException

/**
 * Покупка, на которую не хватило денег.
 *
 * Человек выбрал подписку, нажал «Купить» — а на балансе меньше нужного. Мы
 * запоминаем выбор и ведём его на пополнение с недостающей суммой. Как
 * только деньги зачислятся, оплачиваем именно эту подписку — и только её:
 * в любом другом случае пополнение остаётся просто пополнением.
 *
 * Хранится на диске, а не в памяти: оплата идёт в браузере, и за это время
 * система вполне может выгрузить приложение.
 */
@Serializable
data class PendingPurchase(
    /**
     * "renew" — продлить свою подписку, "buy" — купить тариф, "switch" —
     * перевести подписку [subscriptionId] на тариф [tariffId].
     */
    val kind: String,
    val subscriptionId: Long? = null,
    val tariffId: Long? = null,
    val periodDays: Int,
    val priceKopeks: Long,
    val missingKopeks: Long,
    /** Что показать человеку: «Стандарт · 30 дней». */
    val title: String,
    /**
     * Сроки подписок на момент нехватки. Бот умеет и сам оплатить корзину
     * после пополнения (если это включено в его настройках). Если срок
     * успел измениться — значит, он это уже сделал, и платить второй раз
     * нельзя.
     */
    val endDatesBefore: Map<Long, String?> = emptyMap(),
    val createdAt: Long = System.currentTimeMillis(),
    val ownerSession: String? = null,
    val cabinet: String? = null,
) {
    val isStale: Boolean get() = System.currentTimeMillis() - createdAt > TTL_MS

    // Старые заказы без достоверного снимка продлевать автоматически опасно.
    fun canRetry(current: List<SubscriptionListItem>): Boolean {
        val target = current.singleOrNull { it.id == subscriptionId }
        return when (kind) {
            "renew" -> target != null && target.endDate != null &&
                endDatesBefore[target.id] == target.endDate
            "switch" -> target != null && target.tariffId != tariffId &&
                endDatesBefore.containsKey(target.id) && endDatesBefore[target.id] == target.endDate
            "buy" -> tariffId != null && current.none { it.tariffId == tariffId }
            else -> false
        }
    }

    fun acceptsPrice(quote: Long?): Boolean = quote != null && quote >= 0 && quote == priceKopeks

    companion object {
        /** Через три часа это уже не «докинуть и купить», а забытая затея. */
        const val TTL_MS = 3 * 60 * 60 * 1000L
    }
}

class PendingPurchaseStore(private val prefs: AppPrefs) {
    // createdAt имеет динамическое значение по умолчанию. Оно всегда должно попасть
    // на диск для проверки срока и сравнения заказа при одновременных запросах.
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    fun belongsToCurrentSession(pending: PendingPurchase): Boolean =
        pending.ownerSession != null && pending.ownerSession == prefs.sessionId &&
            pending.cabinet == prefs.cachedBaseUrl && !pending.isStale

    suspend fun load(): PendingPurchase? {
        val owner = prefs.sessionId ?: return null
        val raw = prefs.pendingPurchaseJson() ?: return null
        val pending = runCatching { json.decodeFromString(PendingPurchase.serializer(), raw) }.getOrNull()
        if (pending == null || !belongsToCurrentSession(pending)) {
            prefs.updatePendingPurchase(owner, null, expected = raw)
            return null
        }
        return pending
    }

    suspend fun save(pending: PendingPurchase): Boolean {
        if (!belongsToCurrentSession(pending)) return false
        return prefs.updatePendingPurchase(
            requireNotNull(pending.ownerSession), json.encodeToString(PendingPurchase.serializer(), pending)
        )
    }

    // Удаляем именно проверенный заказ до запроса. Второй обработчик уже не сможет его отправить.
    suspend fun consume(pending: PendingPurchase): Boolean =
        belongsToCurrentSession(pending) && prefs.updatePendingPurchase(
            requireNotNull(pending.ownerSession), null, json.encodeToString(PendingPurchase.serializer(), pending)
        )

    suspend fun clear(owner: String) = prefs.updatePendingPurchase(owner, null)
}

/** Чем закончилась попытка купить или продлить. */
sealed interface PurchaseResult {
    data object Ok : PurchaseResult
    /** Не хватило денег; сколько именно — если бот сказал. */
    data class NotEnough(val missingKopeks: Long?) : PurchaseResult
    data class Failed(val message: String) : PurchaseResult
}

/**
 * Бот отвечает на нехватку денег кодом 402 и телом
 * `{"detail": {"code": "insufficient_funds", "missing_amount": <копейки>}}`.
 */
internal suspend fun attemptPurchase(block: suspend () -> Unit): PurchaseResult = try {
    block()
    PurchaseResult.Ok
} catch (e: HttpException) {
    if (e.code() == 402) {
        PurchaseResult.NotEnough(e.missingAmountKopeks())
    } else {
        PurchaseResult.Failed(e.userMessage())
    }
} catch (e: Exception) {
    PurchaseResult.Failed(e.userMessage())
}

internal fun HttpException.missingAmountKopeks(): Long? = runCatching {
    val body = response()?.errorBody()?.string() ?: return null
    val detail = Json.parseToJsonElement(body) as? JsonObject ?: return null
    val inner = detail["detail"] as? JsonObject ?: return null
    inner["missing_amount"]?.jsonPrimitive?.longOrNull
}.getOrNull()
