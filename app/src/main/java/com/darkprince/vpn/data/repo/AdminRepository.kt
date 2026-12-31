package com.darkprince.vpn.data.repo

import com.darkprince.vpn.data.api.ApiClient
import com.darkprince.vpn.data.api.dto.AdminBalanceRequest
import com.darkprince.vpn.data.api.dto.AdminSubscriptionAction
import com.darkprince.vpn.data.api.dto.AdminTariffOptionDto
import com.darkprince.vpn.data.api.dto.AdminUserDetailDto
import com.darkprince.vpn.data.api.dto.AdminBalanceResponse
import com.darkprince.vpn.data.api.dto.AdminDashboardDto
import com.darkprince.vpn.data.api.dto.AdminDeviceGroup
import com.darkprince.vpn.data.api.dto.AdminDevicesDto
import com.darkprince.vpn.data.api.dto.AdminExtendRequest
import com.darkprince.vpn.data.api.dto.AdminMessageRequest
import com.darkprince.vpn.data.api.dto.AdminPermissionsDto
import com.darkprince.vpn.data.api.dto.AdminPromoRequest
import com.darkprince.vpn.data.api.dto.AdminReplyRequest
import com.darkprince.vpn.data.api.dto.AdminStatusRequest
import com.darkprince.vpn.data.api.dto.AdminTicketDetailDto
import com.darkprince.vpn.data.api.dto.AdminTicketDto
import com.darkprince.vpn.data.api.dto.AdminTransactionDto
import com.darkprince.vpn.data.api.dto.AdminUsersListDto
import com.darkprince.vpn.data.api.dto.AdminTicketNotificationDto
import com.darkprince.vpn.data.api.dto.AdminTicketStatsDto
import com.darkprince.vpn.data.prefs.AppPrefs
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import org.json.JSONObject
import retrofit2.HttpException
import java.io.IOException

/**
 * Админская часть кабинета.
 *
 * Права здесь — только про то, что показать: решает всё равно сервер, и
 * устаревший клиент лишнего не сделает, он лишь нарисует кнопку, которая
 * ответит 403. Поэтому права перечитываются при каждом входе во вкладку —
 * так снятая в панели роль исчезает из приложения за секунды, а не когда
 * протухнет токен.
 */
class AdminRepository(
    private val client: ApiClient,
    private val prefs: AppPrefs,
) {
    private val api get() = client.api

    val isLoggedIn: Boolean get() = prefs.cachedRefreshToken != null

    /**
     * Админ ли текущий аккаунт.
     *
     * Ошибку не глотаем: «вкладки нет» и «вкладку не удалось спросить» — это
     * разные вещи, и без различия между ними непонятно, куда смотреть.
     * Ронять из-за неё запуск всё равно нельзя, поэтому причина возвращается
     * рядом с ответом, а не бросается наверх.
     */
    suspend fun isAdmin(): AdminCheck {
        if (!isLoggedIn) return AdminCheck(admin = false, reason = "нет входа в аккаунт")
        return try {
            val admin = api.isAdmin().isAdmin
            AdminCheck(
                admin = admin,
                reason = if (admin) "доступ есть" else "сервер ответил: не админ",
            )
        } catch (error: Exception) {
            AdminCheck(admin = false, reason = adminErrorMessage(error), retry = true)
        }
    }

    suspend fun permissions(): AdminPermissionsDto = api.adminPermissions()

    suspend fun tickets(status: String? = null, page: Int = 1): List<AdminTicketDto> =
        api.adminTickets(page = page, perPage = PAGE, status = status).items

    suspend fun stats(): AdminTicketStatsDto = api.adminTicketStats()

    /** Сколько уведомлений о тикетах админ ещё не смотрел. */
    suspend fun ticketUnreadCount(): Int = api.adminTicketUnreadCount().unreadCount

    /** Непрочитанные уведомления — из них берём номер и тему для оповещения. */
    suspend fun ticketNotifications(): List<AdminTicketNotificationDto> =
        api.adminTicketNotifications().items

    suspend fun ticket(id: Long): AdminTicketDetailDto = api.adminTicket(id)

    suspend fun reply(id: Long, message: String) {
        api.adminReply(id, AdminReplyRequest(message))
    }

    suspend fun setStatus(id: Long, status: String) {
        api.adminTicketStatus(id, AdminStatusRequest(status))
    }

    // ---------- сводка и люди ----------

    suspend fun dashboard(): AdminDashboardDto = api.adminDashboard()

    suspend fun users(
        search: String?,
        sortBy: String?,
        subscriptionStatus: String?,
        offset: Int,
        limit: Int = PAGE,
    ): AdminUsersListDto = api.adminUsers(
        search = search?.takeIf { it.isNotBlank() },
        sortBy = sortBy,
        subscriptionStatus = subscriptionStatus,
        limit = limit.coerceIn(1, MAX_PAGE),
        offset = offset,
    )

    suspend fun addBalance(userId: Long, amountKopeks: Long): AdminBalanceResponse =
        api.adminUpdateBalance(userId, AdminBalanceRequest(amountKopeks))

    suspend fun extendSubscription(userId: Long, days: Int) {
        api.adminExtendSubscription(userId, AdminExtendRequest(days = days))
    }

    // ---------- карточка человека ----------

    suspend fun user(userId: Long): AdminUserDetailDto = api.adminUser(userId)

    suspend fun subscriptionAction(userId: Long, action: AdminSubscriptionAction) {
        api.adminSubscriptionAction(userId, action)
    }

    suspend fun availableTariffs(userId: Long): List<AdminTariffOptionDto> =
        api.adminAvailableTariffs(userId).tariffs.filter { it.isActive }

    suspend fun setBlocked(userId: Long, blocked: Boolean) {
        if (blocked) api.adminBlockUser(userId, "Из приложения") else api.adminUnblockUser(userId)
    }

    suspend fun devices(userId: Long, subscriptionId: Long? = null): AdminDevicesDto =
        api.adminUserDevices(userId, subscriptionId)

    /**
     * Устройства по каждой подписке человека. У каждой подписки свой
     * пользователь в панели и свой список, общий запрос видит только один.
     */
    suspend fun deviceGroups(userId: Long, detail: AdminUserDetailDto?): List<AdminDeviceGroup> = coroutineScope {
        val subs = detail?.allSubscriptions.orEmpty()
        if (subs.isEmpty()) {
            val all = devices(userId)
            return@coroutineScope listOf(AdminDeviceGroup(null, null, all.devices, all.deviceLimit))
        }
        subs.map { sub ->
            async {
                val list = runCatching { devices(userId, sub.id) }.getOrNull()
                AdminDeviceGroup(
                    subscriptionId = sub.id,
                    title = sub.tariffName,
                    devices = list?.devices.orEmpty(),
                    limit = list?.deviceLimit?.takeIf { it > 0 } ?: sub.deviceLimit,
                    failed = list == null,
                )
            }
        }.awaitAll()
    }

    suspend fun removeDevice(userId: Long, hwid: String, subscriptionId: Long? = null) {
        api.adminDeleteDevice(userId, hwid, subscriptionId)
    }

    suspend fun transactions(userId: Long): List<AdminTransactionDto> =
        api.adminUserTransactions(userId).transactions

    suspend fun sendMessage(userId: Long, text: String) {
        api.adminSendMessage(userId, AdminMessageRequest(text))
    }

    // ---------- узлы и промокоды ----------

    suspend fun restartNode(uuid: String) {
        api.adminRestartNode(uuid)
    }

    /**
     * Промокод на баланс или на дни.
     *
     * Бонус на баланс кабинет считает в копейках, а дни — числом дней;
     * поле у каждого типа своё, и заполнять оба нельзя: сервер такой набор
     * отвергнет как противоречивый.
     */
    suspend fun createPromo(code: String, days: Int?, rubles: Int?, maxUses: Int) {
        val request = if (days != null) {
            AdminPromoRequest(
                code = code,
                type = "subscription_days",
                subscriptionDays = days,
                maxUses = maxUses,
            )
        } else {
            AdminPromoRequest(
                code = code,
                type = "balance",
                balanceBonusKopeks = (rubles ?: 0) * 100,
                maxUses = maxUses,
            )
        }
        api.adminCreatePromo(request)
    }

    companion object {
        const val PAGE = 30

        /** Предел кабинета на одну выдачу списка людей. */
        const val MAX_PAGE = 200

        // права, которые нас интересуют
        const val TICKETS_READ = "tickets:read"
        const val TICKETS_REPLY = "tickets:reply"
        const val TICKETS_CLOSE = "tickets:close"
        const val STATS_READ = "stats:read"
        const val USERS_READ = "users:read"
        const val USERS_BALANCE = "users:balance"
        const val USERS_SUBSCRIPTION = "users:subscription"
        const val USERS_EDIT = "users:edit"
        const val USERS_BLOCK = "users:block"
        const val USERS_SEND_MESSAGE = "users:send_message"
        const val REMNAWAVE_MANAGE = "remnawave:manage"
        const val PROMOCODES_CREATE = "promocodes:create"
        const val WITHDRAWALS_READ = "withdrawals:read"
        const val WITHDRAWALS_APPROVE = "withdrawals:approve"
        const val WITHDRAWALS_REJECT = "withdrawals:reject"
        const val PAYMENTS_READ = "payments:read"
        const val PAYMENTS_EDIT = "payments:edit"
        const val BROADCASTS_READ = "broadcasts:read"
        const val BROADCASTS_CREATE = "broadcasts:create"
        const val BROADCASTS_SEND = "broadcasts:send"
    }
}

/** Ответ на вопрос «админ ли я» вместе с причиной, если нет. */
data class AdminCheck(val admin: Boolean, val reason: String, val retry: Boolean = false)

/**
 * Человеческий текст ошибки.
 *
 * 403 здесь — не сбой, а нормальный ответ: роль в панели могли изменить
 * минуту назад, и приложение об этом ещё не знало.
 */
fun adminErrorMessage(error: Throwable): String = when {
    error is IOException -> "Нет соединения"
    error !is HttpException -> error.message ?: "Не удалось выполнить действие"
    error.code() == 401 -> "Сессия истекла. Войдите ещё раз"
    error.code() == 403 -> "Недостаточно прав — роль могли изменить в панели"
    error.code() == 404 -> "Обращение не найдено"
    error.code() == 400 -> "Сервер не принял запрос: проверьте текст"
    error.code() == 422 -> rejectedField(error)
        ?.let { "Панель не приняла параметр «$it» — возможно, версия бота старее" }
        ?: "Панель не приняла запрос (422)"
    else -> "Ошибка сервера (${error.code()})"
}

/**
 * Имя параметра, который не понравился серверу.
 *
 * Кабинет на FastAPI отвечает на 422 разбором по полям:
 * `{"detail":[{"loc":["query","sort_by"], ...}]}`. Название параметра здесь
 * важнее текста ошибки: «не приняли sort_by» сразу говорит, где смотреть,
 * а «unprocessable entity» не говорит ничего.
 */
private fun rejectedField(error: HttpException): String? = try {
    val body = error.response()?.errorBody()?.string().orEmpty()
    val detail = JSONObject(body).optJSONArray("detail")
    val loc = detail?.optJSONObject(0)?.optJSONArray("loc")
    // последний элемент loc — само поле, до него идёт «query» или «body»
    loc?.optString(loc.length() - 1)?.takeIf { it.isNotBlank() }
} catch (_: Exception) {
    null
}

/** Сервер отклонил именно этот параметр запроса. */
fun rejectedParameter(error: Throwable, name: String): Boolean =
    error is HttpException && error.code() == 422 && rejectedField(error) == name
