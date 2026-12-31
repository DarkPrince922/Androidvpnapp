package com.darkprince.vpn.ui.vm

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.darkprince.vpn.data.api.dto.ActiveDiscountDto
import com.darkprince.vpn.data.api.dto.SubscriptionListItem
import com.darkprince.vpn.data.api.dto.TariffSwitchPreviewDto
import com.darkprince.vpn.data.repo.AutopayInfo
import com.darkprince.vpn.data.repo.DevicesInfo
import com.darkprince.vpn.data.repo.PendingPurchase
import com.darkprince.vpn.data.repo.PeriodPrice
import com.darkprince.vpn.data.repo.PurchaseResult
import com.darkprince.vpn.data.repo.TariffOffer
import com.darkprince.vpn.data.repo.TrafficPackage
import com.darkprince.vpn.data.repo.userMessage
import com.darkprince.vpn.di.ServiceLocator
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import com.darkprince.vpn.vpn.VpnState
import com.darkprince.vpn.vpn.VpnStateStore
import com.darkprince.vpn.vpn.XVpnService
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * Одна подписка человека со всем, что к ней относится.
 *
 * Всё, что кабинет считает по подписке — цены продления, устройства, пакеты
 * трафика, — спрашивается с её номером. Раньше эти запросы уходили без
 * номера, кабинет отвечал про подписку, которую сам считает текущей, и на
 * карточке одного тарифа оказывались чужие цифры и чужая цена.
 */
data class OwnedSubscription(
    val sub: SubscriptionListItem,
    /** Тариф подписки — из него берём периоды, если кабинет не дал своих. */
    val tariff: TariffOffer? = null,
    val devices: DevicesInfo? = null,
    val renewalOptions: List<PeriodPrice> = emptyList(),
    val trafficPackages: List<TrafficPackage> = emptyList(),
    /** Автопродление; null — не загружено или подписке не положено. */
    val autopay: AutopayInfo? = null,
    val loading: Boolean = true,
) {
    /** Автопродление бывает только у купленного периодного тарифа. */
    val autopayAllowed: Boolean
        get() = sub.isTrial != true && sub.isDaily != true && sub.tariffId != null
    val id: Long get() = sub.id
    val title: String get() = sub.displayName

    /** Цены покупки и продления могут различаться. */
    val periods: List<PeriodPrice>
        get() = renewalOptions

    val unlimitedTraffic: Boolean get() = (sub.trafficLimitGb ?: 0.0) <= 0.0

    /** Действующий лимит устройств: он может быть больше тарифного из-за докупки. */
    val deviceLimit: Int? get() = devices?.deviceLimit ?: sub.deviceLimit

    /** Сколько из лимита докуплено сверх тарифа. */
    val extraDevices: Int?
        get() {
            val limit = deviceLimit ?: return null
            val base = tariff?.deviceLimit ?: return null
            return (limit - base).takeIf { it > 0 }
        }

    /** Дней до окончания. Отрицательное — подписка уже истекла. */
    val daysLeft: Int? get() = sub.endDate?.let(::daysUntilDate)
}

internal fun ActiveDiscountDto.expiryMillis(): Long? = expiresAt?.let {
    val value = it.trim().replace(' ', 'T')
    runCatching { java.time.OffsetDateTime.parse(value).toInstant() }
        .recoverCatching { java.time.LocalDateTime.parse(value).toInstant(java.time.ZoneOffset.UTC) }
        .recoverCatching { java.time.LocalDate.parse(value).atStartOfDay().toInstant(java.time.ZoneOffset.UTC) }
        .getOrNull()?.toEpochMilli()
}

// purchase-options уже учитывает группу. Как и в кабинете, округляем вниз
// размер персональной скидки в копейках, а не итоговую цену.
internal fun TariffOffer.purchasePrices(discount: ActiveDiscountDto?): TariffOffer {
    if (discount?.isActive != true || discount.discountPercent <= 0 ||
        (discount.expiryMillis() ?: Long.MAX_VALUE) <= System.currentTimeMillis()) return this
    val percent = discount.discountPercent.coerceAtMost(100)
    return copy(periods = periods.map { period ->
        val price = period.regularPriceKopeks ?: period.priceKopeks
        val saving = price / 100 * percent + (price % 100) * percent / 100
        period.copy(priceKopeks = price - saving, regularPriceKopeks = price.takeIf { saving > 0 })
    })
}

internal fun List<PeriodPrice>.currentPeriod(selectedDays: Int?): PeriodPrice? =
    if (selectedDays != null) singleOrNull { it.days == selectedDays }
    else firstOrNull { it.highlighted } ?: firstOrNull()

// Повторно запрашиваем цену именно выбранного срока, без подстановки другого периода.
internal suspend fun PendingPurchase.currentQuote(): Long? {
    val repo = ServiceLocator.subscriptionRepository
    return try {
        when (kind) {
            "renew" -> repo.renewalOptions(requireNotNull(subscriptionId)).currentPeriod(periodDays)?.priceKopeks
            "buy" -> {
                val discount = ServiceLocator.promoRepository.discountResult().getOrThrow()
                repo.tariffs().singleOrNull { it.id == tariffId }?.purchasePrices(discount)
                    ?.periods?.currentPeriod(periodDays)?.priceKopeks
            }
            "switch" -> repo.switchPreview(requireNotNull(subscriptionId), requireNotNull(tariffId), periodDays)
                .getOrThrow().upgradeCostKopeks
            else -> null
        }
    } catch (e: kotlinx.coroutines.CancellationException) {
        throw e
    } catch (_: Exception) {
        null
    }
}

data class PlansUiState(
    /** Ваши подписки — сверху экрана. */
    val cards: List<OwnedSubscription> = emptyList(),
    /** Всё, что продаётся. */
    val tariffs: List<TariffOffer> = emptyList(),
    val trialAvailable: Boolean = false,
    /**
     * Подписка, по которой идёт подключение.
     *
     * Выбирают её на главной, под кнопкой; остальные экраны за ней следуют.
     * Здесь она нужна, чтобы показать, какая карточка рабочая, и дать
     * переключиться, не возвращаясь на главную.
     */
    val workingSubscriptionId: Long? = null,
    val loading: Boolean = false,
    val purchasing: Boolean = false,
    val error: String? = null,
    val info: String? = null,
    /** Денег не хватило — экрану пора увести человека на пополнение. */
    val needTopUp: Boolean = false,
    /** Страница банка или кассы, которую надо открыть. */
    val openUrl: String? = null,
    /** Смена тарифа: что выбрали и сколько это стоит. */
    val switch: SwitchState? = null,
    /** Ссылку сбросили — главной пора перекачать серверы. */
    val revoked: RevokeDone? = null,
    /** Действующая персональная скидка. */
    val discount: ActiveDiscountDto? = null,
    val discountConfirmed: Boolean = true,
    /** Сколько предложений ждут, чтобы их забрали. */
    val offersWaiting: Int = 0,
) {
    private val ownedTariffIds: Set<Long>
        get() = cards.mapNotNull { it.sub.tariffId }.toSet()

    /**
     * Магазин: только то, чего у человека ещё нет.
     *
     * Купленный тариф из магазина уходит — он живёт наверху своей карточкой,
     * и продлевают его там. Три одинаковые карточки подряд, из которых две
     * «ваши», читались как список, в котором непонятно, что делать.
     */
    val offers: List<TariffOffer>
        get() {
            val owned = ownedTariffIds
            return tariffs.filter { it.id !in owned }.map { it.purchasePrices(discount) }
        }
}

/** Смена тарифа у подписки [subId]: на какой и во что обойдётся. */
data class SwitchState(
    val subId: Long,
    val fromName: String,
    /** Куда можно перейти. */
    val candidates: List<TariffOffer>,
    val target: TariffOffer? = null,
    val preview: TariffSwitchPreviewDto? = null,
    val loading: Boolean = false,
    val error: String? = null,
)

/** Ссылку подписки сбросили. [working] — по ней шло подключение. */
data class RevokeDone(val subId: Long, val working: Boolean)

private const val STALE_MS = 20_000L

interface PlansPresenter {
    val state: StateFlow<PlansUiState>
    fun refresh()
    fun expandedCard(id: Long?)
    fun setAutopay(subId: Long, enabled: Boolean, daysBefore: Int? = null)
    fun enableRecurrent(subId: Long)
    fun onResumed()
    fun cancelRecurrent(subId: Long)
    fun openUrl(url: String, subId: Long? = null)
    fun consumeOpenUrl()
    fun startSwitch(subId: Long)
    fun previewSwitch(target: TariffOffer)
    fun backToSwitchList()
    fun cancelSwitch()
    fun confirmSwitch()
    fun toggleDailyPause(subId: Long)
    fun revoke(subId: Long)
    fun deleteSubscription(subId: Long)
    fun makeWorking(subId: Long)
    fun purchase(tariff: TariffOffer, period: PeriodPrice)
    fun renew(subId: Long, period: PeriodPrice)
    fun consumeTopUp()
    fun buyDevices(subId: Long, count: Int)
    fun reduceDevices(subId: Long, newLimit: Int)
    fun buyTraffic(subId: Long, gb: Int)
    fun activateTrial()
}

class PlansViewModel : ViewModel(), PlansPresenter {
    private val repo = ServiceLocator.subscriptionRepository

    private val _state = MutableStateFlow(PlansUiState())
    override val state: StateFlow<PlansUiState> = _state

    /** Последняя загрузка не удалась — по возвращении связи пробуем снова. */
    private var lastLoadFailed = false
    private var lastLoadedAt = 0L

    private var refreshJob: Job? = null
    private var expiryJob: Job? = null
    private var detailJob: Job? = null
    private var expanded: Long? = null
    private val loadedDetails = mutableSetOf<Long>()

    init {
        viewModelScope.launch {
            ServiceLocator.promoRepository.priceChanges.collect { refresh() }
        }
        refresh()
        viewModelScope.launch {
            com.darkprince.vpn.data.api.ServiceHealth.backOnline.collect {
                if (lastLoadFailed && !_state.value.purchasing) refresh()
            }
        }
        // продление, автоплатёж, докупка — сразу перечитываем карточки
        viewModelScope.launch {
            com.darkprince.vpn.data.api.CabinetEvents.events.collect { event ->
                val relevant = event.type.startsWith("subscription.") || event.type.startsWith("autopay.") ||
                    event.type.startsWith("promo.")
                if (relevant && !_state.value.purchasing) refresh()
            }
        }
    }

    override fun refresh() {
        refreshJob?.cancel()
        detailJob?.cancel()
        loadedDetails.clear()
        _state.update { it.copy(loading = true, error = null) }
        refreshJob = viewModelScope.launch {
            val promo = ServiceLocator.promoRepository
            val discountRequest = async { promo.discountResult() }
            val (tariffsOrNull, trial, subsOrNull) = coroutineScope {
                val tariffsDeferred = async { runOrNull { repo.tariffs() } }
                val trialDeferred = async {
                    runOrNull {
                        val info = repo.trialInfo()
                        info.available ?: info.isAvailable ?: false
                    } ?: false
                }
                val subsDeferred = async { repo.subscriptions() }
                Triple(tariffsDeferred.await(), trialDeferred.await(), subsDeferred.await())
            }
            // Не ответил кабинет — оставляем то, что уже на экране. Раньше
            // обрыв сети стирал и подписки, и тарифы, а вернуть их можно было
            // только уйдя с экрана и вернувшись.
            lastLoadFailed = tariffsOrNull == null || subsOrNull == null
            lastLoadedAt = System.currentTimeMillis()
            if (subsOrNull == null && tariffsOrNull == null && (_state.value.cards.isNotEmpty() || _state.value.tariffs.isNotEmpty())) {
                _state.update {
                    it.copy(
                        loading = false,
                        cards = it.cards.map { card -> card.copy(renewalOptions = emptyList(), loading = false) },
                        discountConfirmed = false,
                        error = "Нет связи с сервисом — показаны прежние данные. Обновим, как только связь вернётся.",
                    )
                }
                return@launch
            }
            val discountResult = discountRequest.await()
            if (discountResult.isFailure) lastLoadFailed = true
            val discount = discountResult.getOrElse { _state.value.discount }?.takeIf {
                (it.expiryMillis() ?: Long.MAX_VALUE) > System.currentTimeMillis()
            }
            ensureActive()
            expiryJob?.cancel()
            expiryJob = discount?.expiryMillis()?.let { expiry ->
                viewModelScope.launch {
                    kotlinx.coroutines.delay((expiry - System.currentTimeMillis()).coerceAtLeast(1L))
                    refresh()
                }
            }
            val tariffs = tariffsOrNull ?: _state.value.tariffs
            val subs = subsOrNull ?: _state.value.cards.map { it.sub }
            val working = ServiceLocator.prefs.selectedSubscriptionFlow.first()

            // Действующие сверху, истёкшие следом: продлить истёкшую тоже надо
            // где-то, но начинать список с неё незачем.
            val ordered = subs.sortedWith(
                compareByDescending<SubscriptionListItem> { it.isActive }
                    .thenBy { it.endDate ?: "" }
            )
            // подробности прежней карточки переносим: пока догружаются новые,
            // а тем более без сети, цены продления и устройства не пропадают
            val previous = _state.value.cards.associateBy { it.id }
            val cards = ordered.map { sub ->
                val prev = previous[sub.id]
                OwnedSubscription(
                    sub = sub,
                    tariff = tariffs.firstOrNull { it.id == sub.tariffId }?.purchasePrices(discount),
                    devices = prev?.devices,
                    renewalOptions = emptyList(),
                    trafficPackages = prev?.trafficPackages.orEmpty(),
                    autopay = prev?.autopay,
                    loading = true,
                )
            }

            val error = when {
                tariffs.isEmpty() && subs.isEmpty() && !trial ->
                    "Не удалось загрузить тарифы. Обновим сами, как только появится связь."
                discountResult.isFailure ->
                    "Не удалось проверить скидку. Обновите тарифы перед покупкой."
                else -> null
            }

            launch {
                val offers = promo.offers()
                ensureActive()
                _state.update { it.copy(offersWaiting = offers.size) }
            }

            _state.update {
                it.copy(
                    cards = cards,
                    tariffs = tariffs,
                    discount = discount,
                    discountConfirmed = discountResult.isSuccess && tariffsOrNull != null,
                    trialAvailable = trial,
                    workingSubscriptionId = working,
                    loading = false,
                    error = error,
                )
            }

            // Цены нужны сразу. Устройства и автоплатёж нужны только открытой карточке.
            loadExpandedDetails()
            cards.map { card ->
                async {
                    val renewals = runOrNull { repo.renewalOptions(card.id) }
                    ensureActive()
                    updateCard(card.id) {
                        it.copy(renewalOptions = renewals.orEmpty(), loading = false)
                    }
                }
            }.awaitAll()
        }
    }

    override fun expandedCard(id: Long?) {
        if (expanded != id) detailJob?.cancel()
        expanded = id
        loadExpandedDetails()
    }

    private fun loadExpandedDetails() {
        val id = expanded ?: return
        if (_state.value.loading || id in loadedDetails || detailJob?.isActive == true) return
        if (_state.value.cards.none { it.id == id }) return
        detailJob = viewModelScope.launch {
            loadDetails(id)
            loadedDetails.add(id)
        }
    }

    private suspend fun loadDetails(subId: Long) = coroutineScope {
        val devicesDeferred = async {
            runOrNull {
                // «пустая» сводка (все поля недоступны) — блок не показываем
                repo.devicesInfo(subId).takeIf {
                    it.deviceLimit != null || it.purchaseAvailable || it.reduceAvailable
                }
            }
        }
        val trafficDeferred = async { runOrNull { repo.trafficPackages(subId) } }
        val card = _state.value.cards.firstOrNull { it.id == subId }
        val autopayDeferred = async {
            if (card?.autopayAllowed == true) runOrNull { repo.autopayInfo(subId) } else null
        }

        val devices = devicesDeferred.await()
        val traffic = trafficDeferred.await()
        val autopay = autopayDeferred.await()

        ensureActive()
        // не ответило — оставляем прежнее, а не стираем
        updateCard(subId) {
            it.copy(
                devices = devices ?: it.devices,
                trafficPackages = traffic ?: it.trafficPackages,
                autopay = autopay ?: it.autopay,
            )
        }
    }

    // --- Автопродление ---

    override fun setAutopay(subId: Long, enabled: Boolean, daysBefore: Int?) {
        val card = _state.value.cards.firstOrNull { it.id == subId } ?: return
        val days = daysBefore ?: card.autopay?.daysBefore ?: 3
        // сразу двигаем переключатель — ответ кабинета либо подтвердит, либо вернёт как было
        updateCard(subId) { it.copy(autopay = it.autopay?.copy(enabled = enabled, daysBefore = days)) }
        _state.update { it.copy(error = null, info = null) }
        viewModelScope.launch {
            val error = repo.setAutopay(subId, enabled, days)
            if (error != null) {
                updateCard(subId) { it.copy(autopay = card.autopay) }
                _state.update { it.copy(error = error) }
            } else {
                _state.update {
                    it.copy(
                        info = if (enabled) "Автопродление включено: спишем с баланса за $days ${daysWord(days)} до конца"
                        else "Автопродление выключено",
                    )
                }
                // включение с баланса отменяет автоплатёж СБП — перечитываем
                runOrNull { repo.autopayInfo(subId) }?.let { info -> updateCard(subId) { it.copy(autopay = info) } }
            }
        }
    }

    /** Автоплатёж через СБП: подтверждают его на странице банка. */
    override fun enableRecurrent(subId: Long) {
        _state.update { it.copy(purchasing = true, error = null, info = null) }
        viewModelScope.launch {
            repo.enableRecurrent(subId)
                .onSuccess { url ->
                    bankPending = subId
                    _state.update {
                        it.copy(
                            purchasing = false,
                            openUrl = url,
                            info = "Подтвердите автоплатёж в банке и вернитесь в приложение",
                        )
                    }
                }
                .onFailure { e -> _state.update { it.copy(purchasing = false, error = e.message) } }
        }
    }

    /** Ушли подтверждать автоплатёж в банк: по возвращении перечитать его состояние. */
    private var bankPending: Long? = null

    override fun onResumed() {
        // Вкладка живёт между переходами, и без этого «Тарифы» показывали
        // данные часовой давности: оплатили на «Балансе» — а здесь старый срок.
        val stale = System.currentTimeMillis() - lastLoadedAt > STALE_MS
        if ((lastLoadFailed || stale) && !_state.value.purchasing && !_state.value.loading) {
            bankPending = null
            refresh()
            return
        }
        val subId = bankPending ?: return
        bankPending = null
        viewModelScope.launch {
            runOrNull { repo.autopayInfo(subId) }?.let { info -> updateCard(subId) { it.copy(autopay = info) } }
        }
    }

    override fun cancelRecurrent(subId: Long) = act("Автоплатёж через СБП отключён") { repo.cancelRecurrent(subId) }

    override fun openUrl(url: String, subId: Long?) {
        if (subId != null) bankPending = subId
        _state.update { it.copy(openUrl = url) }
    }

    override fun consumeOpenUrl() {
        _state.update { it.copy(openUrl = null) }
    }

    // --- Смена тарифа ---

    override fun startSwitch(subId: Long) {
        val card = _state.value.cards.firstOrNull { it.id == subId } ?: return
        val candidates = _state.value.tariffs.filter { it.id != card.sub.tariffId }
        if (candidates.isEmpty()) {
            _state.update { it.copy(info = "Других тарифов сейчас нет") }
            return
        }
        _state.update { it.copy(switch = SwitchState(subId, card.title, candidates), error = null, info = null) }
    }

    override fun previewSwitch(target: TariffOffer) {
        val current = _state.value.switch ?: return
        _state.update { it.copy(switch = current.copy(target = target, preview = null, loading = true, error = null)) }
        viewModelScope.launch {
            val result = repo.switchPreview(current.subId, target.id, switchPeriod(target))
            _state.update { state ->
                val now = state.switch?.takeIf { it.subId == current.subId && it.target?.id == target.id }
                    ?: return@update state
                state.copy(
                    switch = now.copy(
                        preview = result.getOrNull(),
                        error = result.exceptionOrNull()?.message,
                        loading = false,
                    )
                )
            }
        }
    }

    /** Назад к выбору тарифа из расчёта. */
    override fun backToSwitchList() {
        _state.update { s -> s.copy(switch = s.switch?.copy(target = null, preview = null, error = null, loading = false)) }
    }

    override fun cancelSwitch() {
        _state.update { it.copy(switch = null) }
    }

    override fun confirmSwitch() {
        val switch = _state.value.switch ?: return
        val target = switch.target ?: return
        val preview = switch.preview ?: return
        val period = switchPeriod(target)
        _state.update { it.copy(switch = null) }
        buy(
            pending = PendingPurchase(
                kind = "switch",
                subscriptionId = switch.subId,
                tariffId = target.id,
                periodDays = period,
                priceKopeks = preview.upgradeCostKopeks,
                missingKopeks = preview.missingAmountKopeks.takeIf { it > 0 } ?: preview.upgradeCostKopeks,
                title = "${switch.fromName} → ${target.name}",
            ),
            success = "Тариф сменён на «${target.name}»",
        ) { repo.switchTariff(switch.subId, target.id, period) }
    }

    /** Срок для запроса смены: бот требует его, но считает доплату по оставшимся дням. */
    private fun switchPeriod(target: TariffOffer): Int = target.periods.firstOrNull()?.days ?: 30

    // --- Пауза суточного тарифа ---

    override fun toggleDailyPause(subId: Long) {
        _state.update { it.copy(purchasing = true, error = null, info = null) }
        viewModelScope.launch {
            repo.toggleDailyPause(subId)
                .onSuccess { paused ->
                    _state.update {
                        it.copy(
                            purchasing = false,
                            info = if (paused) "Суточный тариф на паузе: списаний нет, VPN по нему не работает"
                            else "Суточный тариф возобновлён",
                        )
                    }
                    refresh()
                }
                .onFailure { e -> _state.update { it.copy(purchasing = false, error = e.message) } }
        }
    }

    // --- Сброс ссылки ---

    override fun revoke(subId: Long) {
        val working = subId == _state.value.workingSubscriptionId
        _state.update { it.copy(purchasing = true, error = null, info = null) }
        viewModelScope.launch {
            val error = repo.revoke(subId)
            if (error == null) {
                _state.update {
                    it.copy(
                        purchasing = false,
                        info = "Ссылка сброшена. Старая больше не работает — в других приложениях " +
                            "добавьте подписку заново",
                        revoked = RevokeDone(subId, working),
                    )
                }
                refresh()
            } else {
                _state.update { it.copy(purchasing = false, error = error) }
            }
        }
    }

    override fun deleteSubscription(subId: Long) {
        _state.update { it.copy(purchasing = true, error = null, info = null) }
        viewModelScope.launch {
            val error = repo.deleteSubscription(subId)
            if (error == null) {
                _state.update {
                    it.copy(
                        purchasing = false,
                        info = "Подписка удалена",
                        cards = it.cards.filterNot { card -> card.id == subId },
                    )
                }
                refresh()
            } else {
                _state.update { it.copy(purchasing = false, error = error) }
            }
        }
    }

    fun consumeRevoked() {
        _state.update { it.copy(revoked = null) }
    }

    private fun updateCard(subId: Long, block: (OwnedSubscription) -> OwnedSubscription) {
        _state.update { state ->
            state.copy(
                cards = state.cards.map { if (it.id == subId) block(it) else it },
            )
        }
    }

    /**
     * Сделать эту подписку рабочей — той, по которой идёт подключение.
     *
     * Ровно то же, что делает главный экран, и с теми же последствиями:
     * поднятый туннель гасится, серверы перечитываются под новую подписку.
     * Поэтому это отдельное нажатие, а не побочный эффект просмотра карточки:
     * листать «Тарифы» и остаться без связи никто не подписывался.
     */
    override fun makeWorking(subId: Long) {
        if (subId == _state.value.workingSubscriptionId) return
        if (VpnStateStore.state.value.let { it == VpnState.CONNECTED || it == VpnState.CONNECTING }) {
            _state.update { it.copy(info = "Отключите VPN, чтобы сменить подписку") }
            return
        }
        val name = _state.value.cards.firstOrNull { it.id == subId }?.title
        _state.update { it.copy(purchasing = true, error = null, info = null) }
        viewModelScope.launch {
            // Сохранённый профиль — сервер прежней подписки. Оставь его, и
            // автоподключение или «постоянный VPN» подняли бы туннель по ней.
            val wasOn = VpnStateStore.state.value.let {
                it == VpnState.CONNECTED || it == VpnState.CONNECTING
            }
            if (wasOn) XVpnService.stop(ServiceLocator.appContext)
            XVpnService.forgetProfile(ServiceLocator.appContext)
            repo.selectSubscription(subId)
            _state.update {
                it.copy(
                    purchasing = false,
                    workingSubscriptionId = subId,
                    info = (if (name != null) "Подключение переключено на «$name»"
                    else "Подключение переключено") +
                        if (wasOn) ". VPN выключен — выберите сервер и подключитесь снова" else "",
                )
            }
        }
    }

    override fun purchase(tariff: TariffOffer, period: PeriodPrice) = buy(
        pending = PendingPurchase(
            kind = "buy",
            tariffId = tariff.id,
            periodDays = period.days,
            priceKopeks = period.priceKopeks,
            missingKopeks = period.priceKopeks,
            title = "${tariff.name} · ${periodTitle(period)}",
        ),
        success = "Подписка оформлена!",
    ) { repo.purchaseTariffChecked(tariff.id, period.days) }

    override fun renew(subId: Long, period: PeriodPrice) {
        val card = _state.value.cards.firstOrNull { it.id == subId } ?: return
        if (card.loading || card.periods.currentPeriod(period.days) != period) return
        buy(
            pending = PendingPurchase(
                kind = "renew",
                subscriptionId = subId,
                periodDays = period.days,
                priceKopeks = period.priceKopeks,
                missingKopeks = period.priceKopeks,
                title = "${card.title} · продление на ${periodTitle(period)}",
            ),
            success = "Подписка продлена!",
        ) { repo.renewChecked(period.days, subId) }
    }

    /**
     * Купить или продлить. Не хватило денег — запоминаем выбор и просим
     * экран увести человека на пополнение: там уже стоит недостающая сумма,
     * а после зачисления эта покупка оплатится сама.
     */
    private fun buy(pending: PendingPurchase, success: String, block: suspend () -> PurchaseResult) {
        if (_state.value.purchasing || _state.value.loading) return
        val owner = ServiceLocator.prefs.sessionId ?: return
        val cabinet = ServiceLocator.prefs.cachedBaseUrl
        _state.update { it.copy(purchasing = true, error = null, info = null) }
        viewModelScope.launch {
            val price = pending.currentQuote()
            ensureActive()
            if (owner != ServiceLocator.prefs.sessionId || cabinet != ServiceLocator.prefs.cachedBaseUrl) return@launch
            if (!pending.acceptsPrice(price)) {
                _state.update { it.copy(purchasing = false, info = if (price == null)
                    "Не удалось проверить цену. Повторите после обновления тарифов."
                    else "Стоимость изменилась. Проверьте сумму и подтвердите заказ заново.") }
                refresh()
                return@launch
            }
            when (val result = block()) {
                PurchaseResult.Ok -> {
                    ServiceLocator.pendingPurchases.clear(owner)
                    _state.update { it.copy(purchasing = false, info = success) }
                    refresh()
                }
                is PurchaseResult.NotEnough -> {
                    val current = runOrNull { repo.subscriptions() }
                    val snapshot = current?.associate { it.id to it.endDate }
                    if (current == null || snapshot == null || !pending.copy(endDatesBefore = snapshot).canRetry(current)) {
                        ServiceLocator.pendingPurchases.clear(owner)
                        _state.update { it.copy(purchasing = false, error =
                            "Не хватает средств. Не удалось проверить подписку. Автооплата отменена. Обновите тарифы и повторите заказ.") }
                        return@launch
                    }
                    val saved = ServiceLocator.pendingPurchases.save(
                        pending.copy(
                            ownerSession = owner,
                            cabinet = cabinet,
                            missingKopeks = result.missingKopeks ?: pending.priceKopeks,
                            endDatesBefore = snapshot,
                        )
                    )
                    _state.update { it.copy(purchasing = false, needTopUp = saved) }
                }
                is PurchaseResult.Failed -> _state.update { it.copy(purchasing = false, error = result.message) }
            }
        }
    }

    /** Экран увёл на пополнение — флаг больше не нужен. */
    override fun consumeTopUp() {
        _state.update { it.copy(needTopUp = false) }
    }

    private fun periodTitle(period: PeriodPrice): String =
        if (period.daily) "посуточно" else "${period.days} дн."

    override fun buyDevices(subId: Long, count: Int) {
        if (count <= 0) return
        act("Устройства добавлены!") { repo.buyDevices(count, subId) }
    }

    override fun reduceDevices(subId: Long, newLimit: Int) {
        if (newLimit <= 0) return
        act("Лимит устройств уменьшен") { repo.reduceDevices(newLimit, subId) }
    }

    override fun buyTraffic(subId: Long, gb: Int) = act("Трафик добавлен!") {
        repo.buyTraffic(gb, subId)
    }

    override fun activateTrial() = act("Пробный период активирован!") {
        if (repo.activateTrial()) null else "Не удалось активировать пробный период"
    }

    /**
     * Общая обвязка покупок: заблокировать кнопки, сходить, показать итог.
     *
     * Удачная покупка всегда заканчивается перечитыванием: меняются и срок, и
     * лимит устройств, и цены продления, а угадывать новое состояние на
     * клиенте — верный способ показать не то, за что человек заплатил.
     */
    private fun act(success: String, block: suspend () -> String?) {
        _state.update { it.copy(purchasing = true, error = null, info = null) }
        viewModelScope.launch {
            val error = try {
                block()
            } catch (e: Exception) {
                e.userMessage()
            }
            if (error == null) {
                _state.update { it.copy(purchasing = false, info = success) }
                refresh()
            } else {
                _state.update { it.copy(purchasing = false, error = error) }
            }
        }
    }

    /**
     * Запрос, которому позволено не удаться: экран собирается из нескольких, и
     * один упавший не должен уносить остальные.
     *
     * Лямбда именно suspend: внутрь ходят в сеть.
     */
    private suspend fun <T> runOrNull(block: suspend () -> T): T? = try {
        block()
    } catch (_: Exception) {
        null
    }
}

/**
 * Сколько дней осталось до даты окончания. Отрицательное число значит, что
 * срок уже вышел.
 *
 * Кабинет отдаёт время в UTC — иногда с поясом, иногда без. Календарный день
 * считаем по часам телефона: подписка до 21:00 UTC у человека в Москве
 * кончается в полночь следующего дня, и взять день прямо из строки значило бы
 * недосчитать сутки.
 */
private fun daysUntilDate(endDate: String): Int? = try {
    val zone = java.time.ZoneId.systemDefault()
    val end = runCatching { java.time.OffsetDateTime.parse(endDate).toInstant() }
        .recoverCatching {
            java.time.LocalDateTime.parse(endDate).toInstant(java.time.ZoneOffset.UTC)
        }
        .map { it.atZone(zone).toLocalDate() }
        .getOrElse { java.time.LocalDate.parse(endDate.take(10)) }
    java.time.temporal.ChronoUnit.DAYS.between(java.time.LocalDate.now(zone), end).toInt()
} catch (_: Exception) {
    null
}

private fun daysWord(days: Int): String = when {
    days % 10 == 1 && days % 100 != 11 -> "день"
    days % 10 in 2..4 && days % 100 !in 12..14 -> "дня"
    else -> "дней"
}
