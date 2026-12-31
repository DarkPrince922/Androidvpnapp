package com.darkprince.vpn.ui.vm

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.darkprince.vpn.core.model.ProxyProfile
import com.darkprince.vpn.data.api.dto.SubscriptionListItem
import com.darkprince.vpn.data.api.dto.SubscriptionStatusResponse
import com.darkprince.vpn.data.repo.SubscriptionUserInfo
import com.darkprince.vpn.data.repo.userMessage
import com.darkprince.vpn.data.update.AppUpdater
import com.darkprince.vpn.di.ServiceLocator
import com.darkprince.vpn.vpn.TrafficStats
import com.darkprince.vpn.vpn.ServerPing
import com.darkprince.vpn.vpn.VpnState
import com.darkprince.vpn.vpn.VpnStateStore
import com.darkprince.vpn.vpn.XVpnService
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** Результат замера: >=0 — задержка в мс, -1 — нет ответа, -2 — метод недоступен. */
data class HomeUiState(
    val subscription: SubscriptionStatusResponse? = null,
    val subUserInfo: SubscriptionUserInfo? = null,
    val servers: List<ProxyProfile> = emptyList(),
    val selectedServer: Int = 0,
    val loading: Boolean = false,
    val error: String? = null,
    /** Задержки по устойчивому имени узла, а не по номеру в списке. */
    val pings: Map<String, Long> = emptyMap(),
    val pingProgress: PingProgress? = null,
    /** Подписки пользователя; переключатель показываем, когда их больше одной. */
    val subscriptions: List<SubscriptionListItem> = emptyList(),
    val selectedSubscriptionId: Long? = null,
    /** Чьи серверы сейчас в [servers]: номер подписки, для которой их скачали. */
    val serversSubId: Long? = null,
    /** Карточки напоминаний из кабинета: продлить, пригласить друга и т.п. */
    val reminders: List<com.darkprince.vpn.data.api.dto.ReminderCardDto> = emptyList(),
) {
    /**
     * Выбранная подписка, а если её в списке уже нет — активная.
     *
     * Раньше запасным вариантом был просто первый элемент, то есть тот, что
     * панель отдала первым. У человека с истёкшей и действующей подпиской
     * первой запросто оказывалась истёкшая, и карточка показывала её: ноль
     * дней и чужой остаток трафика — при живой второй подписке.
     */
    val selectedSubscription: SubscriptionListItem?
        get() = subscriptions.firstOrNull { it.id == selectedSubscriptionId }
            ?: subscriptions.firstOrNull { it.isActive }
            ?: subscriptions.firstOrNull()
}

/**
 * Короткое сообщение об итоге ручного обновления.
 *
 * Раньше нажатие на «обновить» заканчивалось молча: если данные не менялись,
 * человек не мог отличить успешное обновление от того, что кнопка не сработала.
 */
data class Notice(val text: String, val ok: Boolean)

internal fun confirmedAbsent(count: Int?, missing: Boolean, guestLink: Boolean) =
    count == 0 && missing && !guestLink

class HomeViewModel : ViewModel() {
    private val subRepo = ServiceLocator.subscriptionRepository
    private val prefs = ServiceLocator.prefs
    private val updater = ServiceLocator.appUpdater

    val winter = prefs.winterFlow
    val initialWinter get() = prefs.cachedWinter
    val favorites = prefs.favoritesFlow
    val pingMethod = prefs.pingMethodFlow

    fun toggleFavorite(key: String) {
        if (_state.value.servers.none { it.key == key }) return
        viewModelScope.launch { prefs.toggleFavorite(key) }
    }

    fun setPingMethod(method: com.darkprince.vpn.core.model.PingMethod) {
        viewModelScope.launch { prefs.setPingMethod(method) }
    }

    private val _compactHome = MutableStateFlow(prefs.cachedCompactHome)
    val compactHome: StateFlow<Boolean> = _compactHome

    fun setCompactHome(enabled: Boolean) {
        _compactHome.value = enabled
        viewModelScope.launch { prefs.setCompactHome(enabled) }
    }

    private val _state = MutableStateFlow(HomeUiState())
    val state: StateFlow<HomeUiState> = _state

    val vpnState: StateFlow<VpnState> = VpnStateStore.state
    val vpnStats: StateFlow<TrafficStats> = VpnStateStore.stats
    val vpnError: StateFlow<String?> = VpnStateStore.lastError

    /** Имя узла, который просили, если подключились не к нему. */
    val switchedFrom: StateFlow<String?> = VpnStateStore.switchedFrom

    /** Обновление, о котором стоит сказать. null — говорить нечего. */
    private val _update = MutableStateFlow<AppUpdater.Update?>(null)
    val update: StateFlow<AppUpdater.Update?> = _update

    /** Идёт закачка: кнопку нажимать второй раз незачем. */
    private val _updateBusy = MutableStateFlow(false)
    val updateBusy: StateFlow<Boolean> = _updateBusy

    /** Не получилось скачать. Отдельно от ошибок подписки: это про другое. */
    private val _updateError = MutableStateFlow<String?>(null)
    val updateError: StateFlow<String?> = _updateError

    /** Скачано и всего байт. Ноль во втором — размер неизвестен. */
    private val _updateProgress = MutableStateFlow(0L to 0L)
    val updateProgress: StateFlow<Pair<Long, Long>> = _updateProgress

    /** Итог последнего обновления по кнопке. null — показывать нечего. */
    private val _notice = MutableStateFlow<Notice?>(null)
    val notice: StateFlow<Notice?> = _notice

    fun consumeNotice() {
        _notice.value = null
    }

    /**
     * Текущее обновление. Новое отменяет прежнее: иначе прежнее, договорив с
     * сервером позже, записывало поверх серверы и номер подписки, которые
     * человек уже успел сменить.
     */
    private var refreshJob: Job? = null
    private var pingJob: Job? = null
    private var switchJob: Job? = null

    init {
        viewModelScope.launch {
            prefs.pingMethodFlow.distinctUntilChanged().drop(1).collect {
                pingJob?.cancel()
                _state.update { state -> state.copy(pings = emptyMap(), pingProgress = null) }
            }
        }
        viewModelScope.launch {
            com.darkprince.vpn.data.api.NetworkMonitor.networkChanges.collect {
                val next = ServerPing.physicalNetwork(ServiceLocator.appContext)
                if (next != pingNetwork) {
                    cancelPing()
                    pingNetwork = next
                    _state.update { state -> state.copy(pings = emptyMap()) }
                    if (next != null) autoPing(_state.value.servers)
                }
            }
        }
        checkUpdate()
        refresh()
        // продлили, докупили, закончилась — срок и трафик на главной
        // обновляются сразу, без ожидания следующего захода
        viewModelScope.launch {
            com.darkprince.vpn.data.api.CabinetEvents.events.collect { event ->
                if (event.type.startsWith("subscription.") || event.type == "autopay.success") refresh(forceServers = true)
            }
        }
        // открыли без сети — когда она появится, догружаем сами
        viewModelScope.launch {
            com.darkprince.vpn.data.api.ServiceHealth.backOnline.collect {
                val s = _state.value
                val loggedIn = ServiceLocator.authRepository.isLoggedIn
                if (!s.loading && (s.error != null || s.servers.isEmpty() || (loggedIn && s.subscription == null))) {
                    refresh(forceServers = s.servers.isEmpty())
                }
            }
        }
    }

    /**
     * @param notify показать итог сообщением. Нужно, когда обновление запросил
     * человек кнопкой: автоматическое обновление при открытии экрана молчит,
     * иначе сообщение всплывало бы при каждом входе.
     */
    /** Вход, выход, гостевой режим — какой сессии принадлежит то, что на экране. */
    private var session: Pair<Boolean, Boolean>? = null

    /**
     * Сменился аккаунт: всё, что на экране, — от прежнего. Список серверов,
     * подписки, срок и замеры сбрасываем и грузим заново. На диске это уже
     * стёрто при выходе, но экран держал данные в памяти, и новый аккаунт
     * видел — и мог подключаться по — серверам прежнего.
     */
    fun sessionChanged(loggedIn: Boolean, guest: Boolean) {
        val now = loggedIn to guest
        val before = session
        session = now
        if (before == null || before == now) return
        refreshJob?.cancel()
        reminderJob?.cancel()
        switchJob?.cancel()
        pingJob?.cancel()
        _state.value = HomeUiState()
        refresh(forceServers = loggedIn)
    }

    /**
     * Напоминания приходят отдельным запросом и сами по себе: их сбой не
     * должен мешать подписке и серверам, поэтому ошибку просто глотаем.
     */
    private var reminderJob: Job? = null
    private fun loadReminders() {
        reminderJob?.cancel()
        val owner = prefs.sessionId
        reminderJob = viewModelScope.launch {
            val cards = runCatching { ServiceLocator.apiClient.api.activeReminders() }.getOrNull() ?: return@launch
            coroutineContext.ensureActive()
            if (owner == prefs.sessionId) _state.update { it.copy(reminders = cards) }
        }
    }

    /** Закрыть карточку: убираем сразу, кабинет запомнит, что её закрыли. */
    fun dismissReminder(id: Long) {
        _state.update { it.copy(reminders = it.reminders.filterNot { r -> r.id == id }) }
        viewModelScope.launch {
            runCatching { ServiceLocator.apiClient.api.dismissReminder(id) }
        }
    }

    fun clearProfiles() {
        refreshJob?.cancel()
        switchJob?.cancel()
        pingJob?.cancel()
        _notice.value = null
        _state.value = HomeUiState()
    }

    fun refresh(forceServers: Boolean = false, notify: Boolean = false) {
        _state.value = _state.value.copy(loading = true, error = null)
        if (notify) _notice.value = null
        refreshJob?.cancel()
        refreshJob = viewModelScope.launch {
            // 1) мгновенно показываем сохранённую подписку (работает офлайн)
            val owner = prefs.sessionId
            val cachedId = prefs.selectedSubscriptionFlow.first()
            // до первого чтения: забрать наследство старого формата, иначе
            // подписке подсунется общий кэш от другой
            prefs.adoptLegacySelection(cachedId)
            subRepo.cachedServersFor(cachedId)?.let { (cachedServers, cachedInfo) ->
                val selected = resolveSelected(cachedId, cachedServers)
                resetPingIfChanged(cachedId, cachedServers)
                _state.value = _state.value.copy(
                    serversSubId = cachedId,
                    servers = cachedServers,
                    subUserInfo = cachedInfo ?: _state.value.subUserInfo,
                    selectedServer = selected,
                )
            }

            // 2) фоном обновляем из сети
            var error: String? = null
            // null — список спросить не удалось; оставляем прежний, иначе
            // подписки пропадут с экрана из-за одной сетевой заминки
            val listed = subRepo.subscriptions()
            val subs = listed ?: _state.value.subscriptions
            var selectedId = prefs.selectedSubscriptionFlow.first()
            if (subs.isNotEmpty() && subs.none { it.id == selectedId }) {
                // выбранной подписки больше нет — берём активную, иначе первую
                selectedId = (subs.firstOrNull { it.isActive } ?: subs.first()).id
                prefs.setSelectedSubscription(selectedId)
                // номер узнали только сейчас: переносим под него то, что
                // человек успел выбрать, пока номера не было
                prefs.adoptLegacySelection(selectedId)
            }
            _state.value = _state.value.copy(subscriptions = subs, selectedSubscriptionId = selectedId)

            // без аккаунта кабинет недоступен — только подписка по ссылке
            val guest = !ServiceLocator.authRepository.isLoggedIn
            if (guest) _state.value = _state.value.copy(reminders = emptyList()) else loadReminders()
            // 404 — подписки правда нет; обрыв сети — это не «нет подписки»:
            // оставляем прежнюю карточку, а не пугаем «Нет активной подписки»
            var missing = false
            val sub = if (guest) null else try {
                subRepo.status()
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                missing = (e as? retrofit2.HttpException)?.code() == 404
                error = if (missing) "Нет активной подписки. Выберите тариф." else e.userMessage()
                if (missing) null else _state.value.subscription
            }
            // Для удаления кэша нужны два подтверждения. При сетевой ошибке сохраняем офлайн-режим.
            val noSubscription = confirmedAbsent(listed?.size, missing, prefs.cachedGuestSubUrl != null)
            if (noSubscription) {
                coroutineContext.ensureActive()
                if (prefs.sessionId != owner || prefs.selectedSubscriptionFlow.first() != selectedId) return@launch
                prefs.forgetSubscription(selectedId, owner, clearSelection = true)
                if (selectedId != null) prefs.forgetSubscription(null, owner)
                if (prefs.sessionId != owner) return@launch
                XVpnService.forgetProfile(ServiceLocator.appContext)
                selectedId = null
            }
            val fresh = if (noSubscription) null else try {
                subRepo.fetchServers(
                    forceRefresh = forceServers || notify, list = listed.orEmpty(), owner = owner,
                    knownStatus = sub, statusChecked = !guest,
                )
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                if (error == null) error = e.userMessage()
                null
            }
            // Не скачали — оставляем прежний список, но только если он той же
            // подписки. Иначе после смены аккаунта или подписки на экране
            // оставались чужие серверы, и VPN подключался по ним.
            val servers = fresh?.first ?: _state.value.servers
                .takeIf { !noSubscription && _state.value.serversSubId == selectedId }
                .orEmpty()
            val userInfo = fresh?.second ?: _state.value.subUserInfo.takeIf { !noSubscription && _state.value.serversSubId == selectedId }
            coroutineContext.ensureActive()
            if (prefs.sessionId != owner || prefs.selectedSubscriptionFlow.first() != selectedId) return@launch
            // если данные в итоге есть — сетевую ошибку не показываем
            if (notify) {
                _notice.value = when {
                    fresh != null -> Notice("Подписка обновлена", ok = true)
                    servers.isNotEmpty() -> Notice("Не удалось обновить подписку. Показан сохранённый список.", ok = false)
                    else -> Notice(error ?: "Не удалось обновить подписку", ok = false)
                }
            }
            if (servers.isNotEmpty()) error = null
            // кабинет лежит — об этом уже говорит полоса «сервис недоступен»,
            // вторая строка с той же бедой только пугает
            if (com.darkprince.vpn.data.api.ServiceHealth.isDown) error = null
            val selected = resolveSelected(selectedId, servers)
            resetPingIfChanged(selectedId, servers)
            _state.value = _state.value.copy(
                subscription = sub,
                subUserInfo = userInfo,
                servers = servers,
                serversSubId = selectedId,
                selectedServer = selected,
                loading = false,
                error = error,
                subscriptions = subs,
                selectedSubscriptionId = selectedId,
            )

            autoPing(servers)

            // остальные подписки догружаем фоном, чтобы переключение было
            // мгновенным и работало без сети
            if (listed != null && listed.size > 1) {
                launch { subRepo.prefetchOtherSubscriptions(listed, selectedId, owner, force = notify) }
            }
        }
    }

    /** Переключение между подписками: серверы перезагружаются под выбранную. */
    fun selectSubscription(id: Long) {
        if (id == _state.value.selectedSubscriptionId) return
        // Пока VPN поднят, подписку не меняем — экран это и не даёт сделать,
        // а здесь страховка от второго пути сюда.
        if (VpnStateStore.state.value.let { it == VpnState.CONNECTED || it == VpnState.CONNECTING }) return
        refreshJob?.cancel()
        switchJob?.cancel()
        switchJob = viewModelScope.launch {
            // Сохранённый профиль — сервер прежней подписки. Оставь его, и
            // автоподключение или «постоянный VPN» подняли бы туннель по ней.
            val wasOn = VpnStateStore.state.value.let {
                it == VpnState.CONNECTED || it == VpnState.CONNECTING
            }
            if (wasOn) XVpnService.stop(ServiceLocator.appContext)
            XVpnService.forgetProfile(ServiceLocator.appContext)
            subRepo.selectSubscription(id)
            // серверы этой подписки уже могут лежать в кэше — показываем сразу
            val cached = subRepo.cachedServersFor(id)
            coroutineContext.ensureActive()
            if (prefs.selectedSubscriptionFlow.first() != id) return@launch
            val cachedServers = cached?.first ?: emptyList()
            val selected = resolveSelected(id, cachedServers)
            resetPingIfChanged(id, cachedServers)
            _state.value = _state.value.copy(
                selectedSubscriptionId = id,
                serversSubId = id,
                servers = cachedServers,
                subUserInfo = cached?.second,
                selectedServer = selected,
            )
            refresh()
        }
    }

    /**
     * Номер выбранного узла в текущем списке.
     *
     * Хранится имя, а не номер: в панели узлы переставляют, и номер после
     * этого указывал бы на другую страну. Если сохранённого имени в списке
     * нет — узел убрали или переименовали, берём первый.
     *
     * Заодно переносит старый выбор, сохранённый номером, на имя — один раз
     * при первом запуске после обновления.
     */
    /**
     * Какой узел показать выбранным после обновления списка.
     *
     * Ключ узла — «имя|адрес:порт», и адрес панель меняет чаще, чем кажется:
     * достаточно переехать за другой домен, и точного совпадения уже нет,
     * хотя узел тот же самый. Поэтому если по ключу не нашли — ищем по имени,
     * и только потом сдаёмся.
     *
     * Что нашли, то и записываем обратно. Раньше при промахе просто
     * возвращался ноль, ключ оставался старым, и выбор слетал на первый узел
     * при каждом обновлении подписки, а не один раз.
     */
    private suspend fun resolveSelected(subId: Long?, servers: List<ProxyProfile>): Int {
        if (servers.isEmpty()) return 0
        val savedKey = prefs.selectedServerKeyFor(subId)
        if (savedKey != null) {
            val exact = servers.indexOfFirst { it.key == savedKey }
            if (exact >= 0) return exact
            // адрес мог смениться — имя узла переживает переезд
            val savedName = savedKey.substringBefore('|')
            val byName = servers.indexOfFirst { it.name == savedName }
            if (byName >= 0) {
                prefs.setSelectedServerKeyFor(subId, servers[byName].key)
                return byName
            }
        }
        val legacy = prefs.selectedServerFor(subId).coerceIn(0, servers.size - 1)
        prefs.setSelectedServerKeyFor(subId, servers[legacy].key)
        return legacy
    }

    fun selectServer(index: Int) {
        viewModelScope.launch {
            // Пока список подписок не пришёл, номера в состоянии нет, а
            // выбор надо где-то сохранить. Берём его из хранилища, иначе
            // запись уйдёт под «default» и потеряется, как только номер
            // появится.
            val subId = _state.value.selectedSubscriptionId
                ?: prefs.selectedSubscriptionFlow.first()
            val chosen = _state.value.servers.getOrNull(index)
            prefs.setSelectedServerFor(subId, index)
            if (chosen != null) prefs.setSelectedServerKeyFor(subId, chosen.key)
            _state.value = _state.value.copy(selectedServer = index)
            // при активном VPN сразу переключаемся на выбранный сервер
            val profile = chosen
            val vpnActive = VpnStateStore.state.value == VpnState.CONNECTED ||
                VpnStateStore.state.value == VpnState.CONNECTING
            if (profile != null && vpnActive) {
                XVpnService.start(ServiceLocator.appContext, profile)
            }
        }
    }

    fun selectedProfile(): ProxyProfile? =
        _state.value.servers.getOrNull(_state.value.selectedServer)

    // Смена подписки или набора серверов отменяет текущую очередь. Обычная
    // перезагрузка тех же узлов не должна прерывать замер.
    private fun resetPingIfChanged(id: Long?, servers: List<ProxyProfile>) {
        val old = _state.value
        if (old.serversSubId == id && old.servers.toSet() == servers.toSet()) return
        pingJob?.cancel()
        _state.update { it.copy(pings = emptyMap(), pingProgress = null) }
    }

    private var automatic = false
    private var pingNetwork: android.net.Network? = null

    private fun autoPing(servers: List<ProxyProfile>) {
        val state = _state.value
        val sameNetwork = pingNetwork == ServerPing.physicalNetwork(ServiceLocator.appContext)
        startPing(automaticTargets(servers, state.selectedServer, if (sameNetwork) state.pings else emptyMap()), true)
    }

    fun pingAll() = startPing(_state.value.servers, false)

    fun pingOne(key: String) {
        val target = _state.value.servers.firstOrNull { it.key == key } ?: return
        startPing(listOf(target), false)
    }

    fun cancelPing() {
        pingJob?.cancel()
        _state.update { it.copy(pingProgress = null) }
    }

    private fun startPing(targets: List<ProxyProfile>, auto: Boolean) {
        if (targets.isEmpty()) return
        if (pingJob?.isActive == true) {
            if (auto || !automatic) return
            pingJob?.cancel()
        }
        automatic = auto
        val context = ServiceLocator.appContext
        val network = ServerPing.physicalNetwork(context)
        val state = _state.value
        if (network != pingNetwork) _state.update { it.copy(pings = emptyMap()) }
        pingNetwork = network
        pingJob = viewModelScope.launch {
            try {
                val method = prefs.pingMethodFlow.first()
                val results = runPingBatch(
                    parallelism = if (method.http) 2 else 4,
                    servers = targets,
                    measure = {
                        if (ServerPing.physicalNetwork(context) == network) ServerPing.measure(context, it, method)
                        else -1L
                    },
                    onProgress = { progress -> _state.update { it.copy(pingProgress = progress) } },
                )
                // До последнего ответа сохраняем прежний порядок при сортировке по пингу.
                if (network != ServerPing.physicalNetwork(context) || method != prefs.pingMethodFlow.first()) return@launch
                coroutineContext.ensureActive()
                val merged = _state.value.pings + results
                _state.update { it.copy(pings = merged, pingProgress = null) }
                try {
                    prefs.savePings(merged, method, state.servers, network?.networkHandle)
                } catch (_: java.io.IOException) {
                    // Если запись на диск не удалась, оставляем свежие замеры на экране.
                }
            } finally {
                // Отменённая очередь не должна сбросить индикаторы следующей.
                if (pingJob === coroutineContext[Job]) {
                    _state.update { it.copy(pingProgress = null) }
                }
            }
        }
    }

    /**
     * Спрашивает манифест обновлений.
     *
     * Ошибки глотаются внутри AppUpdater: проверка обновлений не должна мешать
     * пользоваться приложением, а показать всё равно нечего.
     */
    fun checkUpdate() {
        viewModelScope.launch {
            val found = updater.check() ?: return@launch
            // полосу про эту версию уже закрывали крестиком
            if (found.versionCode <= prefs.hiddenUpdateCode()) return@launch
            _update.value = found
        }
    }

    /**
     * Качает APK и отдаёт системному установщику.
     *
     * Если разрешение на установку ещё не выдано, сначала уводим в системные
     * настройки: оно выдаётся отдельно каждому приложению, и то, что человек
     * когда-то разрешил браузеру, на нас не распространяется.
     */
    fun installUpdate() {
        val found = _update.value ?: return
        if (!updater.canInstall()) {
            updater.requestInstallPermission()
            return
        }
        if (_updateBusy.value) return

        viewModelScope.launch {
            _updateBusy.value = true
            try {
                _updateError.value = null
                _updateProgress.value = 0L to 0L
                val apk = updater.download(found) { downloaded, total ->
                    // total = -1, когда сервер не сказал размер заранее
                    _updateProgress.value = downloaded to total.coerceAtLeast(0L)
                }
                if (apk == null) {
                    _updateError.value = "Не удалось скачать обновление"
                    return@launch
                }
                updater.install(apk)
            } finally {
                _updateBusy.value = false
            }
        }
    }

    /** Больше не показывать полосу про эту версию. */
    fun hideUpdate() {
        val found = _update.value ?: return
        _update.value = null
        viewModelScope.launch { prefs.setHiddenUpdateCode(found.versionCode) }
    }
}
