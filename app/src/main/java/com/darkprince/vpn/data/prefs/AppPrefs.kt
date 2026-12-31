package com.darkprince.vpn.data.prefs

import android.app.Application
import android.content.Context
import com.darkprince.vpn.core.model.ProxyProfile
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.darkprince.vpn.core.model.PingMethod
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

private val Context.dataStore by preferencesDataStore(name = "app_prefs")

/** Локальная метка запроса. Retrofit не отправляет её в сеть. */
data class SessionKey(val id: String)

/**
 * Хранилище настроек и токенов. Токены дополнительно кэшируются в памяти,
 * чтобы сетевые интерцепторы могли читать их синхронно.
 */
class AppPrefs(private val context: Application) {

    private object Keys {
        val BASE_URL = stringPreferencesKey("base_url")
        val ACCESS_TOKEN = stringPreferencesKey("access_token")
        val REFRESH_TOKEN = stringPreferencesKey("refresh_token")
        val ACCESS_EXPIRES_AT = longPreferencesKey("access_expires_at")
        val USER_JSON = stringPreferencesKey("user_json")
        val SUB_URL = stringPreferencesKey("subscription_url")
        val SERVERS_RAW = stringPreferencesKey("servers_raw")
        val SUB_USERINFO = stringPreferencesKey("sub_userinfo")
        val SELECTED_SERVER = intPreferencesKey("selected_server")
        val LAST_EXPIRY_NOTIFY_DAY = stringPreferencesKey("last_expiry_notify_day")
        val EXPIRED_NOTIFIED = stringPreferencesKey("expired_notified")
        // о скольких непрочитанных обращениях человек уже оповещён: чтобы одно
        // и то же сообщение не всплывало каждый час
        val SUPPORT_NOTIFIED = intPreferencesKey("support_notified_count")
        val ADMIN_TICKETS_NOTIFIED = intPreferencesKey("admin_tickets_notified_count")
        val NEWS_LAST_SEEN_ID = longPreferencesKey("news_last_seen_id")
        val HWID = stringPreferencesKey("hwid")
        val SELECTED_SUBSCRIPTION = longPreferencesKey("selected_subscription")
        val SPLIT_MODE = stringPreferencesKey("split_mode")
        val SPLIT_APPS = stringSetPreferencesKey("split_apps")
        val GUEST_SUB_URL = stringPreferencesKey("guest_sub_url")
        val HIDDEN_UPDATE = intPreferencesKey("hidden_update_code")
        val COMPACT_HOME = booleanPreferencesKey("compact_home")
        val WINTER = booleanPreferencesKey("winter_decor")
        val FAVORITES = stringSetPreferencesKey("favorite_servers")
        val THEME = stringPreferencesKey("theme")
        val AUTOCONNECT = stringPreferencesKey("autoconnect_mode")
        val KILL_SWITCH = booleanPreferencesKey("kill_switch")
        val FAILOVER = booleanPreferencesKey("failover")
        val USER_STOPPED = booleanPreferencesKey("user_stopped")
        val PINGS = stringPreferencesKey("last_pings_v2")
        val PING_SCOPE = stringPreferencesKey("last_pings_scope")
        val PING_METHOD = stringPreferencesKey("ping_method")
        // почему в прошлый раз оборвалась сессия: человек видит это на экране
        // входа, а мы — в обращении в поддержку
        val SESSION_END = stringPreferencesKey("session_end_reason")
        // покупка, на которую не хватило денег: после пополнения её оплачиваем
        val PENDING_PURCHASE = stringPreferencesKey("pending_purchase")
        val SESSION_ID = stringPreferencesKey("session_id")
    }

    // Меняется при входе, но переживает перезапуск приложения и обновление токенов.
    private val sessionMutex = Mutex()
    private val session = MutableStateFlow<String?>(null)
    val sessionIdFlow = session.asStateFlow()
    val sessionId: String? get() = session.value

    @Volatile var cachedBaseUrl: String = ""
        private set
    @Volatile var cachedHwid: String = ""
        private set

    /** Гостевой режим: подписка получена по ссылке, аккаунта кабинета нет. */
    @Volatile var cachedGuestSubUrl: String? = null
        private set

    /**
     * Почему прошлая сессия оборвалась сама. Пусто, если человек вышел сам
     * или ещё не выходил ни разу.
     *
     * Внезапный выход из аккаунта иначе неотличим от «приложение забыло»:
     * человек видит экран входа наутро и не знает, что случилось ночью, —
     * и мы не знаем тоже, потому что журнал живёт в памяти и умирает вместе
     * с процессом.
     */
    @Volatile var cachedSessionEnd: String? = null
        private set
    @Volatile var cachedAccessToken: String? = null
        private set
    @Volatile var cachedRefreshToken: String? = null
        private set
    @Volatile var cachedAccessExpiresAt: Long = 0L
        private set

    /** Вид главного экрана и тема доступны до первого кадра. */
    @Volatile var cachedCompactHome: Boolean = false
        private set
    @Volatile var cachedWinter: Boolean = true
        private set
    @Volatile var cachedTheme: String? = null
        private set

    companion object {
        const val AUTO_OFF = "off"
        const val AUTO_BOOT = "boot"
        const val AUTO_NETWORK = "network"

        // Переносим только прежний штатный адрес, сохраняя пользовательский сервер.
        internal fun resolveApiBaseUrl(saved: String?): String {
            val url = saved?.trim()?.trimEnd('/')
            return when (url) {
                null, "https://cabinet.darkprincepanel.ru/api" ->
                    com.darkprince.vpn.BuildConfig.DEFAULT_API_BASE_URL.trimEnd('/')
                else -> url
            }
        }
    }

    fun warmUp() = runBlocking {
        val p = context.dataStore.data.first()
        cachedBaseUrl = resolveApiBaseUrl(p[Keys.BASE_URL])
        cachedAccessToken = p[Keys.ACCESS_TOKEN]
        cachedRefreshToken = p[Keys.REFRESH_TOKEN]
        if (cachedRefreshToken != null) {
            session.value = p[Keys.SESSION_ID] ?: java.util.UUID.randomUUID().toString().also { id ->
                // Заказ старой версии не содержит сведений о владельце.
                context.dataStore.edit {
                    it[Keys.SESSION_ID] = id
                    it.remove(Keys.PENDING_PURCHASE)
                }
            }
        }
        cachedAccessExpiresAt = p[Keys.ACCESS_EXPIRES_AT] ?: 0L
        cachedGuestSubUrl = p[Keys.GUEST_SUB_URL]
        cachedSessionEnd = p[Keys.SESSION_END]
        // тема нужна синхронно: окно красится до первой отрисовки Compose,
        // иначе при светлой теме запуск начинается с тёмной вспышки
        cachedTheme = p[Keys.THEME]
        cachedWinter = p[Keys.WINTER] ?: true
        cachedCompactHome = p[Keys.COMPACT_HOME] ?: false
        // идентификатор устройства для учёта в панели: один на установку
        cachedHwid = p[Keys.HWID] ?: java.util.UUID.randomUUID().toString().also { generated ->
            context.dataStore.edit { it[Keys.HWID] = generated }
        }
    }

    /**
     * Автоподключение и защита от обрыва.
     *
     * Оба читаются и из служб, которые поднимаются без интерфейса — при
     * загрузке телефона Compose ещё нет, а решать, подключаться ли, уже надо.
     * Поэтому рядом с потоками лежат и синхронные чтения.
     */
    val pingMethodFlow: Flow<PingMethod> = context.dataStore.data.map { PingMethod.from(it[Keys.PING_METHOD]) }

    suspend fun setPingMethod(method: PingMethod) {
        context.dataStore.edit {
            if (PingMethod.from(it[Keys.PING_METHOD]) != method) it.remove(Keys.PINGS)
            it[Keys.PING_METHOD] = method.name
        }
    }

    val autoConnectFlow: Flow<String> =
        context.dataStore.data.map { it[Keys.AUTOCONNECT] ?: AUTO_OFF }

    suspend fun setAutoConnect(mode: String) {
        context.dataStore.edit { it[Keys.AUTOCONNECT] = mode }
    }

    fun autoConnectBlocking(): String = runBlocking {
        context.dataStore.data.first()[Keys.AUTOCONNECT] ?: AUTO_OFF
    }

    val killSwitchFlow: Flow<Boolean> =
        context.dataStore.data.map { it[Keys.KILL_SWITCH] ?: false }

    suspend fun setKillSwitch(enabled: Boolean) {
        context.dataStore.edit { it[Keys.KILL_SWITCH] = enabled }
    }

    fun killSwitchBlocking(): Boolean = runBlocking {
        context.dataStore.data.first()[Keys.KILL_SWITCH] ?: false
    }

    /**
     * Перебор запасных узлов. По умолчанию включён: сидеть без связи, когда
     * рядом есть живой сервер, — не то, что кто-то выбрал бы сознательно.
     */
    val failoverFlow: Flow<Boolean> =
        context.dataStore.data.map { it[Keys.FAILOVER] ?: true }

    suspend fun setFailover(enabled: Boolean) {
        context.dataStore.edit { it[Keys.FAILOVER] = enabled }
    }

    fun failoverBlocking(): Boolean = runBlocking {
        context.dataStore.data.first()[Keys.FAILOVER] ?: true
    }

    /**
     * VPN выключили сами — кнопкой, плиткой или из уведомления.
     *
     * Автоподключение обязано это уважать. Без флага режим «при появлении
     * сети» поднимал туннель обратно через секунды после того, как человек
     * его выключил, и выключить VPN по-настоящему было нельзя. Флаг снимается
     * явным подключением и перезагрузкой телефона.
     */
    fun userStoppedBlocking(): Boolean = runBlocking {
        context.dataStore.data.first()[Keys.USER_STOPPED] ?: false
    }

    fun setUserStoppedBlocking(stopped: Boolean) = runBlocking {
        context.dataStore.edit { it[Keys.USER_STOPPED] = stopped }
    }

    /**
     * Последние измеренные задержки: «ключ узла=миллисекунды» через точку с
     * запятой. Нужны службе, чтобы при переборе начинать с ближайшего, а не
     * с первого попавшегося. Мерить их заново в момент сбоя нельзя — это
     * минуты ожидания там, где человек и так остался без связи.
     */
    private fun pingScope(servers: List<ProxyProfile>, network: Long?) =
        listOf(network, servers.map { it.hashCode() }.sorted()).joinToString("|")

    suspend fun savePings(pings: Map<String, Long>, method: PingMethod,
                          servers: List<ProxyProfile>, network: Long?) {
        val packed = pings.entries.joinToString(";") { "${it.key.replace(';', ' ')}=${it.value}" }
        context.dataStore.edit {
            if (PingMethod.from(it[Keys.PING_METHOD]) == method) {
                it[Keys.PINGS] = packed
                it[Keys.PING_SCOPE] = "${it[Keys.SELECTED_SUBSCRIPTION]}|${pingScope(servers, network)}"
            }
        }
    }

    fun pingsBlocking(servers: List<ProxyProfile>, network: Long?): Map<String, Long> = runBlocking {
        val data = context.dataStore.data.first()
        if (data[Keys.PING_SCOPE] != "${data[Keys.SELECTED_SUBSCRIPTION]}|${pingScope(servers, network)}")
            return@runBlocking emptyMap()
        val packed = data[Keys.PINGS] ?: return@runBlocking emptyMap()
        packed.split(";").mapNotNull { pair ->
            val at = pair.lastIndexOf('=')
            if (at <= 0) return@mapNotNull null
            val ms = pair.substring(at + 1).toLongOrNull() ?: return@mapNotNull null
            pair.substring(0, at) to ms
        }.toMap()
    }

    val guestSubUrlFlow: Flow<String?> = context.dataStore.data.map { it[Keys.GUEST_SUB_URL] }

    suspend fun setGuestSubUrl(url: String?) {
        cachedGuestSubUrl = url
        context.dataStore.edit { p ->
            if (url != p[Keys.GUEST_SUB_URL]) p.remove(Keys.FAVORITES)
            if (url == null) p.remove(Keys.GUEST_SUB_URL) else p[Keys.GUEST_SUB_URL] = url
        }
    }

    val selectedSubscriptionFlow: Flow<Long?> =
        context.dataStore.data.map { it[Keys.SELECTED_SUBSCRIPTION] }

    suspend fun setCompactHome(enabled: Boolean) {
        context.dataStore.edit { it[Keys.COMPACT_HOME] = enabled }
        cachedCompactHome = enabled
    }

    val winterFlow = context.dataStore.data.map { it[Keys.WINTER] ?: true }

    suspend fun setWinter(enabled: Boolean) {
        context.dataStore.edit { it[Keys.WINTER] = enabled }
        cachedWinter = enabled
    }

    val favoritesFlow = context.dataStore.data.map { it[Keys.FAVORITES].orEmpty() }

    suspend fun toggleFavorite(key: String) {
        context.dataStore.edit { p ->
            val old = p[Keys.FAVORITES].orEmpty()
            p[Keys.FAVORITES] = if (key in old) old - key else old + key
        }
    }

    val themeFlow: Flow<String?> = context.dataStore.data.map { it[Keys.THEME] }

    suspend fun setTheme(id: String) {
        cachedTheme = id
        context.dataStore.edit { it[Keys.THEME] = id }
    }

    /** Режим раздельного туннелирования: ALL / ONLY_SELECTED / EXCEPT_SELECTED. */
    val splitModeFlow: Flow<String> =
        context.dataStore.data.map { it[Keys.SPLIT_MODE] ?: "ALL" }

    val splitAppsFlow: Flow<Set<String>> =
        context.dataStore.data.map { it[Keys.SPLIT_APPS] ?: emptySet() }

    suspend fun splitMode(): String = context.dataStore.data.first()[Keys.SPLIT_MODE] ?: "ALL"

    suspend fun splitApps(): Set<String> = context.dataStore.data.first()[Keys.SPLIT_APPS] ?: emptySet()

    suspend fun setSplitMode(mode: String) {
        context.dataStore.edit { it[Keys.SPLIT_MODE] = mode }
    }

    suspend fun setSplitApps(packages: Set<String>) {
        context.dataStore.edit { it[Keys.SPLIT_APPS] = packages }
    }

    suspend fun setSelectedSubscription(id: Long?) {
        context.dataStore.edit { p ->
            if (id == null) p.remove(Keys.SELECTED_SUBSCRIPTION) else p[Keys.SELECTED_SUBSCRIPTION] = id
        }
    }

    val baseUrlFlow: Flow<String> = context.dataStore.data.map {
        resolveApiBaseUrl(it[Keys.BASE_URL])
    }
    val accessTokenFlow: Flow<String?> = context.dataStore.data.map { it[Keys.ACCESS_TOKEN] }
    val userJsonFlow: Flow<String?> = context.dataStore.data.map { it[Keys.USER_JSON] }
    val subscriptionUrlFlow: Flow<String?> = context.dataStore.data.map { it[Keys.SUB_URL] }
    val serversRawFlow: Flow<String?> = context.dataStore.data.map { it[Keys.SERVERS_RAW] }
    val subUserInfoFlow: Flow<String?> = context.dataStore.data.map { it[Keys.SUB_USERINFO] }

    // --- Данные по конкретной подписке ---
    // Каждая подписка держит свой список серверов, ссылку и выбранный сервер,
    // поэтому переключение между подписками ничего не теряет.

    private fun updatedKey(id: Long?) = longPreferencesKey("sub_updated_${id ?: "default"}")
    private fun sourceKey(id: Long?) = stringPreferencesKey("sub_source_${id ?: "default"}")
    private fun serversKey(subId: Long?) = stringPreferencesKey("servers_raw_${subId ?: "default"}")
    private fun subUrlKey(subId: Long?) = stringPreferencesKey("sub_url_${subId ?: "default"}")
    private fun userInfoKey(subId: Long?) = stringPreferencesKey("sub_userinfo_${subId ?: "default"}")
    private fun serverIndexKey(subId: Long?) = intPreferencesKey("selected_server_${subId ?: "default"}")
    private fun serverKeyKey(subId: Long?) = stringPreferencesKey("selected_server_key_${subId ?: "default"}")

    suspend fun serversRawFor(subId: Long?): String? =
        context.dataStore.data.first()[serversKey(subId)]

    /**
     * Разовый переезд со старого формата, когда кэш и выбор сервера были
     * общими на всё приложение.
     *
     * Раньше это был откат при чтении: нет кэша у подписки — берём общий. Но
     * писать в общий давно перестали, и он навсегда остался с серверами той
     * подписки, которая была активна до разделения. В итоге любая подписка,
     * у которой своего кэша ещё нет, получала чужой список — и выбранный
     * сервер, разумеется, в нём не находился.
     *
     * Сюда же переносим выбор, сохранённый под «default»: экран сохраняет его
     * под номером подписки, а номер известен не сразу — до ответа кабинета он
     * null, и первый же выбор человека уходил не в тот ящик.
     *
     * Переносим только в пустое место: то, что подписка уже знает про себя,
     * всегда вернее старых общих данных.
     */
    suspend fun adoptLegacySelection(subId: Long?) {
        context.dataStore.edit { p ->
            val legacyRaw = p[Keys.SERVERS_RAW]
            if (legacyRaw != null) {
                if (p[serversKey(subId)] == null) p[serversKey(subId)] = legacyRaw
                p.remove(Keys.SERVERS_RAW)
            }
            val legacyInfo = p[Keys.SUB_USERINFO]
            if (legacyInfo != null) {
                if (p[userInfoKey(subId)] == null) p[userInfoKey(subId)] = legacyInfo
                p.remove(Keys.SUB_USERINFO)
            }
            if (subId != null) {
                val defaultKey = p[serverKeyKey(null)]
                if (defaultKey != null) {
                    if (p[serverKeyKey(subId)] == null) p[serverKeyKey(subId)] = defaultKey
                    p.remove(serverKeyKey(null))
                }
                val defaultIndex = p[serverIndexKey(null)]
                if (defaultIndex != null) {
                    if (p[serverIndexKey(subId)] == null) p[serverIndexKey(subId)] = defaultIndex
                    p.remove(serverIndexKey(null))
                }
            }
        }
    }

    /** Удаляем снимок вместе с URL. Старый адрес не должен ожить после перезапуска. */
    suspend fun forgetSubscription(id: Long?, owner: String?, clearSelection: Boolean = false) {
        context.dataStore.edit { data ->
            if (data[Keys.SESSION_ID] != owner) return@edit
            data.remove(serversKey(id))
            data.remove(sourceKey(id))
            data.remove(updatedKey(id))
            data.remove(subUrlKey(id))
            data.remove(userInfoKey(id))
            if (data[Keys.SELECTED_SUBSCRIPTION] == id) {
                data.remove(Keys.SUB_URL)
                data.remove(Keys.SERVERS_RAW)
                if (clearSelection) data.remove(Keys.SELECTED_SUBSCRIPTION)
            }
        }
    }

    suspend fun setServersRawFor(subId: Long?, raw: String?) {
        context.dataStore.edit { p ->
            p.remove(updatedKey(subId))
            p.remove(sourceKey(subId))
            if (raw == null) p.remove(serversKey(subId)) else p[serversKey(subId)] = raw
        }
    }

    suspend fun snapshotIsFresh(id: Long?, url: String): Boolean {
        val p = context.dataStore.data.first()
        return com.darkprince.vpn.data.repo.freshSnapshot(
            p[updatedKey(id)] ?: 0L, System.currentTimeMillis(),
            p[sourceKey(id)] == url && !p[serversKey(id)].isNullOrEmpty()
        )
    }

    // Кэш, его источник и время обновляются вместе. Старой сессии запись запрещена.
    suspend fun saveSnapshot(
        id: Long?, url: String, raw: String, info: String?, owner: String?, guest: String?,
    ): Boolean {
        var saved = false
        context.dataStore.edit { p ->
            if (owner != p[Keys.SESSION_ID] || guest != p[Keys.GUEST_SUB_URL]) return@edit
            p[serversKey(id)] = raw
            if (info == null) p.remove(userInfoKey(id)) else p[userInfoKey(id)] = info
            p[sourceKey(id)] = url
            p[updatedKey(id)] = System.currentTimeMillis()
            if (id != null) p[subUrlKey(id)] = url
            saved = true
        }
        return saved
    }

    suspend fun subUrlFor(subId: Long?): String? = context.dataStore.data.first()[subUrlKey(subId)]

    suspend fun setSubUrlFor(subId: Long?, url: String?) {
        context.dataStore.edit { p ->
            if (url == null) p.remove(subUrlKey(subId)) else p[subUrlKey(subId)] = url
        }
    }

    suspend fun userInfoFor(subId: Long?): String? = context.dataStore.data.first()[userInfoKey(subId)]

    suspend fun setUserInfoFor(subId: Long?, json: String?) {
        context.dataStore.edit { p ->
            if (json == null) p.remove(userInfoKey(subId)) else p[userInfoKey(subId)] = json
        }
    }

    /**
     * Номер сборки обновления, полосу про которое закрыли крестиком.
     * Переживает перезапуск: иначе полоса возвращалась бы при каждом запуске.
     */
    suspend fun hiddenUpdateCode(): Int =
        context.dataStore.data.first()[Keys.HIDDEN_UPDATE] ?: 0

    suspend fun setHiddenUpdateCode(code: Int) {
        context.dataStore.edit { it[Keys.HIDDEN_UPDATE] = code }
    }

    suspend fun selectedServerFor(subId: Long?): Int =
        context.dataStore.data.first()[serverIndexKey(subId)] ?: 0

    suspend fun setSelectedServerFor(subId: Long?, index: Int) {
        context.dataStore.edit { it[serverIndexKey(subId)] = index }
    }

    /** Выбранный узел по имени. null — выбор ещё не переносили со старого формата. */
    suspend fun selectedServerKeyFor(subId: Long?): String? =
        context.dataStore.data.first()[serverKeyKey(subId)]

    suspend fun setSelectedServerKeyFor(subId: Long?, key: String) {
        context.dataStore.edit { it[serverKeyKey(subId)] = key }
    }
    val selectedServerFlow: Flow<Int> = context.dataStore.data.map { it[Keys.SELECTED_SERVER] ?: 0 }

    suspend fun setBaseUrl(url: String) {
        val normalized = resolveApiBaseUrl(url)
        cachedBaseUrl = normalized
        context.dataStore.edit { it[Keys.BASE_URL] = normalized }
    }

    suspend fun setTokens(
        access: String, refresh: String?, expiresInSeconds: Long?,
        expectedSession: String? = null, userId: Long? = null,
    ): Boolean = sessionMutex.withLock {
        if (expectedSession != null && sessionId != expectedSession) return@withLock false
        val id = expectedSession ?: "${userId ?: "user"}-${java.util.UUID.randomUUID()}"
        val expiresAt = if (expiresInSeconds != null) {
            System.currentTimeMillis() + expiresInSeconds * 1000L
        } else 0L
        withContext(NonCancellable) {
            context.dataStore.edit { p ->
                if (expectedSession == null) {
                    p.remove(Keys.PENDING_PURCHASE)
                    p.remove(Keys.SESSION_END)
                }
                p[Keys.SESSION_ID] = id
                p[Keys.ACCESS_TOKEN] = access
                if (refresh == null) p.remove(Keys.REFRESH_TOKEN) else p[Keys.REFRESH_TOKEN] = refresh
                p[Keys.ACCESS_EXPIRES_AT] = expiresAt
            }
            if (expectedSession == null) cachedSessionEnd = null
            cachedAccessToken = access
            cachedRefreshToken = refresh
            cachedAccessExpiresAt = expiresAt
            session.value = id.takeIf { refresh != null }
        }
        true
    }

    /**
     * Записывает, почему сессия оборвалась. Текст сервера обрезаем: в теле
     * ошибки может приехать целая HTML-страница промежуточного узла.
     */
    suspend fun expireSession(expectedSession: String, code: Int, detail: String?): Boolean {
        val at = java.text.SimpleDateFormat("dd.MM HH:mm", java.util.Locale.US)
            .format(java.util.Date())
        val tail = detail?.trim()?.take(120)?.takeIf { it.isNotEmpty() }
        val text = if (tail == null) "$at — сервер ответил $code" else "$at — сервер ответил $code: $tail"
        return clearSession(expectedSession, text)
    }

    suspend fun pendingPurchaseJson(): String? = context.dataStore.data.first()[Keys.PENDING_PURCHASE]

    /** Проверяем владельца и заменяем заказ одной транзакцией DataStore. */
    suspend fun updatePendingPurchase(owner: String, json: String?, expected: String? = null): Boolean {
        var updated = false
        context.dataStore.edit { p ->
            if (p[Keys.SESSION_ID] != owner || p[Keys.REFRESH_TOKEN] == null) return@edit
            if (expected != null && p[Keys.PENDING_PURCHASE] != expected) return@edit
            if (json == null) p.remove(Keys.PENDING_PURCHASE) else p[Keys.PENDING_PURCHASE] = json
            updated = true
        }
        return updated
    }

    suspend fun setUserJson(json: String?) {
        context.dataStore.edit { p ->
            if (json == null) p.remove(Keys.USER_JSON) else p[Keys.USER_JSON] = json
        }
    }

    suspend fun setSubscriptionUrl(url: String?, owner: String? = sessionId) {
        context.dataStore.edit { p ->
            if (p[Keys.SESSION_ID] != owner) return@edit
            if (url == null) p.remove(Keys.SUB_URL) else p[Keys.SUB_URL] = url
        }
    }

    suspend fun setServersRaw(raw: String?) {
        context.dataStore.edit { p ->
            if (raw == null) p.remove(Keys.SERVERS_RAW) else p[Keys.SERVERS_RAW] = raw
        }
    }

    /**
     * Наибольший id новости, которую человек уже видел в ленте. Пусто значит
     * «ленту ещё не открывали» — тогда точку не рисуем вовсе: новичку помечать
     * непрочитанным весь архив бессмысленно.
     */
    val newsLastSeenIdFlow: Flow<Long?> =
        context.dataStore.data.map { it[Keys.NEWS_LAST_SEEN_ID] }

    suspend fun setNewsLastSeenId(id: Long) {
        context.dataStore.edit { it[Keys.NEWS_LAST_SEEN_ID] = id }
    }

    val lastExpiryNotifyDayFlow: Flow<String?> =
        context.dataStore.data.map { it[Keys.LAST_EXPIRY_NOTIFY_DAY] }

    suspend fun setLastExpiryNotifyDay(day: String) {
        context.dataStore.edit { it[Keys.LAST_EXPIRY_NOTIFY_DAY] = day }
    }

    /** О каких окончаниях уже сказали: «номер@дата окончания» через запятую. */
    val expiredNotifiedFlow: Flow<String?> =
        context.dataStore.data.map { it[Keys.EXPIRED_NOTIFIED] }

    suspend fun setExpiredNotified(value: String) {
        context.dataStore.edit { it[Keys.EXPIRED_NOTIFIED] = value }
    }

    val supportNotifiedFlow: Flow<Int> =
        context.dataStore.data.map { it[Keys.SUPPORT_NOTIFIED] ?: 0 }

    suspend fun setSupportNotified(count: Int) {
        context.dataStore.edit { it[Keys.SUPPORT_NOTIFIED] = count }
    }

    val adminTicketsNotifiedFlow: Flow<Int> =
        context.dataStore.data.map { it[Keys.ADMIN_TICKETS_NOTIFIED] ?: 0 }

    suspend fun setAdminTicketsNotified(count: Int) {
        context.dataStore.edit { it[Keys.ADMIN_TICKETS_NOTIFIED] = count }
    }

    suspend fun setSubUserInfo(json: String?) {
        context.dataStore.edit { p ->
            if (json == null) p.remove(Keys.SUB_USERINFO) else p[Keys.SUB_USERINFO] = json
        }
    }

    suspend fun setSelectedServer(index: Int) {
        context.dataStore.edit { it[Keys.SELECTED_SERVER] = index }
    }

    /**
     * Полностью забывает всё, что относилось к прошлому аккаунту.
     *
     * Данные подписок лежат под ключами, в имя которых входит её номер, —
     * перечислить их заранее нельзя, поэтому идём по префиксам. Без этого
     * человек выходил из аккаунта, заходил в другой и видел чужую подписку:
     * остаток трафика, срок и список серверов оставались от предыдущего.
     */
    suspend fun clearSession(expectedSession: String? = null, reason: String? = null): Boolean = sessionMutex.withLock {
        if (expectedSession != null && sessionId != expectedSession) return@withLock false
        withContext(NonCancellable) {
            context.dataStore.edit { p ->
                p.remove(Keys.SESSION_ID)
                p.remove(Keys.PENDING_PURCHASE)
                p.remove(Keys.ACCESS_TOKEN)
                p.remove(Keys.REFRESH_TOKEN)
                p.remove(Keys.ACCESS_EXPIRES_AT)
                if (reason != null) p[Keys.SESSION_END] = reason else p.remove(Keys.SESSION_END)
                p.remove(Keys.USER_JSON)
                p.remove(Keys.SUB_URL)
                p.remove(Keys.SERVERS_RAW)
                p.remove(Keys.SUB_USERINFO)
                p.remove(Keys.SELECTED_SUBSCRIPTION)
                p.remove(Keys.SELECTED_SERVER)
                p.remove(Keys.PINGS)
                p.remove(Keys.PING_SCOPE)
                p.remove(Keys.FAVORITES)
                val prefixes = listOf(
                    "servers_raw_", "sub_updated_", "sub_source_",
                    "sub_url_",
                    "sub_userinfo_",
                    "selected_server_",
                    "selected_server_key_",
                )
                val stale = p.asMap().keys.filter { key -> prefixes.any { key.name.startsWith(it) } }
                stale.forEach { p.remove(it) }
            }
            cachedSessionEnd = reason
            cachedAccessToken = null
            cachedRefreshToken = null
            cachedAccessExpiresAt = 0L
            session.value = null
        }
        true
    }
}
