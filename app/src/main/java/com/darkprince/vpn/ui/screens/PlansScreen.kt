package com.darkprince.vpn.ui.screens

import com.darkprince.vpn.ui.theme.LoadingDots
import com.darkprince.vpn.ui.theme.LoadingCapsule
import com.darkprince.vpn.ui.theme.serviceDown
import com.darkprince.vpn.ui.theme.ServiceDownBanner
import com.darkprince.vpn.vpn.VpnStateStore
import com.darkprince.vpn.vpn.VpnState
import androidx.compose.animation.AnimatedVisibility
import com.darkprince.vpn.ui.theme.ink
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import androidx.compose.ui.graphics.Color
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.foundation.shape.CircleShape
import com.darkprince.vpn.ui.theme.AquaIcon
import com.darkprince.vpn.ui.theme.AquaIconView
import androidx.compose.material3.Switch
import androidx.compose.material3.TextButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.darkprince.vpn.data.repo.PeriodPrice
import com.darkprince.vpn.ui.vm.currentPeriod
import com.darkprince.vpn.data.repo.TariffOffer
import com.darkprince.vpn.ui.theme.PulseStatus
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextDecoration
import com.darkprince.vpn.ui.theme.PulseAction
import com.darkprince.vpn.ui.theme.PulseTitle
import com.darkprince.vpn.ui.theme.PulseGroup
import com.darkprince.vpn.ui.theme.PulseSection
import com.darkprince.vpn.ui.vm.PlansPresenter
import com.darkprince.vpn.ui.vm.OwnedSubscription
import com.darkprince.vpn.ui.vm.SwitchState
import com.darkprince.vpn.data.repo.AutopayInfo

/**
 * Тарифы.
 *
 * Экран отвечает на два разных вопроса, и они разведены: сверху «что у меня
 * есть и что с этим делать», снизу «что ещё можно купить». Раньше и то и
 * другое лежало вперемешку одинаковыми карточками, а блоку устройств
 * приходилось держать собственный переключатель подписки — из-за него на
 * экране и оказывались цифры одной подписки под именем другой.
 *
 * Купленный тариф из магазина уходит: он живёт наверху своей карточкой, и
 * продлевают его там.
 */
@Composable
fun PlansScreen(
    viewModel: PlansPresenter,
    onOpenDevices: (Long) -> Unit,
    onNeedTopUp: () -> Unit,
    onOpenUrl: (String) -> Unit,
    onOpenPromo: () -> Unit,
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val vpnState by VpnStateStore.state.collectAsStateWithLifecycle()
    val vpnOn = vpnState == VpnState.CONNECTED || vpnState == VpnState.CONNECTING
    // Кабинет лежит — купить, продлить и докупить всё равно не выйдет.
    // Кнопки гасим заранее, а не даём нажать и получить ошибку.
    val down = serviceDown()
    val busy = state.purchasing || state.loading || down

    // Денег не хватило — сразу на пополнение: недостающая сумма там уже
    // стоит, а выбранная подписка оплатится после зачисления.
    LaunchedEffect(state.needTopUp) {
        if (state.needTopUp) {
            viewModel.consumeTopUp()
            onNeedTopUp()
        }
    }

    // вернулись из банка — узнаём, подтвердился ли автоплатёж
    val lifecycleOwner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    androidx.compose.runtime.DisposableEffect(lifecycleOwner) {
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            if (event == androidx.lifecycle.Lifecycle.Event.ON_RESUME) viewModel.onResumed()
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(state.openUrl) {
        state.openUrl?.let {
            viewModel.consumeOpenUrl()
            onOpenUrl(it)
        }
    }

    state.switch?.let { switch ->
        SwitchTariffDialog(
            switch = switch,
            busy = busy,
            onPick = viewModel::previewSwitch,
            onBack = viewModel::backToSwitchList,
            onConfirm = viewModel::confirmSwitch,
            onDismiss = viewModel::cancelSwitch,
        )
    }

    // Аккордеон: раскрыта одна подписка. По умолчанию — та, по которой идёт
    // подключение, иначе первая; нажатие на раскрытую сворачивает всё.
    var expandedId by rememberSaveable { mutableStateOf<Long?>(null) }
    var offersOpen by rememberSaveable { mutableStateOf(false) }
    val offers = state.offers
    val openId = when (expandedId) {
        null -> state.workingSubscriptionId ?: state.cards.firstOrNull()?.id
        -1L -> null
        else -> expandedId
    }

    androidx.compose.runtime.DisposableEffect(viewModel, openId) {
        viewModel.expandedCard(openId)
        onDispose { viewModel.expandedCard(null) }
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 20.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item {
            PulseTitle("Тарифы")
            ServiceDownBanner(modifier = Modifier.padding(top = 10.dp))
            PromoStrip(
                discountPercent = state.discount?.takeIf { it.isActive }?.discountPercent,
                discountUntil = state.discount?.expiresAt,
                offersWaiting = state.offersWaiting,
                onClick = onOpenPromo,
            )
        }

        if (state.loading) {
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.Center,
                ) {
                    LoadingCapsule("Загружаем тарифы")
                }
            }
        }

        if (state.trialAvailable) {
            item {
                PulseGroup {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Text("Пробный период", style = MaterialTheme.typography.titleLarge)
                        PulseAction(
                            text = "Попробовать бесплатно",
                            enabled = !busy,
                            onClick = { viewModel.activateTrial() },
                        )
                    }
                }
            }
        }

        if (state.cards.isNotEmpty()) {
            item { SectionTitle(if (state.cards.size == 1) "Ваша подписка" else "Ваши подписки") }
            // Ключи с приставкой: ниже вторым списком идут тарифы, и их
            // нумерация своя. Голый номер подписки рано или поздно совпал бы
            // с номером тарифа, а LazyColumn требует ключи, уникальные по
            // всему списку, и на совпадении падает.
            items(state.cards, key = { "sub-${it.id}" }) { card ->
                MySubscriptionCard(
                    card = card,
                    expanded = card.id == openId,
                    onToggle = { expandedId = if (card.id == openId) -1L else card.id },
                    purchasing = busy,
                    working = card.id == state.workingSubscriptionId,
                    // при одной подписке выбирать нечего — строку не показываем
                    showWorkingRow = state.cards.size > 1,
                    switchLocked = vpnOn,
                    connected = vpnState == VpnState.CONNECTED,
                    retryRenewal = viewModel::refresh,
                    onMakeWorking = { viewModel.makeWorking(card.id) },
                    onRenew = { period -> viewModel.renew(card.id, period) },
                    onBuyDevices = { count -> viewModel.buyDevices(card.id, count) },
                    onReduceDevices = { limit -> viewModel.reduceDevices(card.id, limit) },
                    onBuyTraffic = { gb -> viewModel.buyTraffic(card.id, gb) },
                    onOpenDevices = { onOpenDevices(card.id) },
                    canSwitch = state.tariffs.any { it.id != card.sub.tariffId },
                    onSwitch = { viewModel.startSwitch(card.id) },
                    onRevoke = { viewModel.revoke(card.id) },
                    onDelete = { viewModel.deleteSubscription(card.id) },
                    onTogglePause = { viewModel.toggleDailyPause(card.id) },
                    onAutopay = { enabled, days -> viewModel.setAutopay(card.id, enabled, days) },
                    onEnableRecurrent = { viewModel.enableRecurrent(card.id) },
                    onCancelRecurrent = { viewModel.cancelRecurrent(card.id) },
                    onOpenUrl = { url -> viewModel.openUrl(url, card.id) },
                )
            }
        }

        if (offers.isNotEmpty()) {
            if (state.cards.isEmpty()) {
                item { SectionTitle("Выберите тариф") }
                items(offers, key = { "offer-${it.id}" }) { tariff ->
                    OfferCard(
                        tariff = tariff,
                        purchasing = busy || !state.discountConfirmed,
                        onBuy = { period -> viewModel.purchase(tariff, period) },
                    )
                }
            } else {
                item {
                    val cheapest = offers.flatMap { it.periods }.minOfOrNull { it.priceKopeks }
                    BuyMoreRow(
                        count = offers.size,
                        cheapest = cheapest,
                        open = offersOpen,
                        onToggle = { offersOpen = !offersOpen },
                    )
                }
                if (offersOpen) {
                    items(offers, key = { "offer-${it.id}" }) { tariff ->
                        OfferCard(
                            tariff = tariff,
                            purchasing = busy || !state.discountConfirmed,
                            onBuy = { period -> viewModel.purchase(tariff, period) },
                        )
                    }
                }
            }
        }

        // при лежащем кабинете ошибка запроса — та же новость, что в полосе сверху
        state.error?.takeIf { !down }?.let { error ->
            item {
                Column {
                    Text(error, color = MaterialTheme.colorScheme.error)
                    if (!state.discountConfirmed && !state.loading) {
                        TextButton(onClick = viewModel::refresh) { Text("Обновить тарифы") }
                    }
                }
            }
        }
        state.info?.let { info ->
            item { Text(info, color = MaterialTheme.colorScheme.primary) }
        }
        item { Spacer(Modifier.height(16.dp + com.darkprince.vpn.ui.theme.LocalBottomInset.current)) }
    }
}

@Composable
private fun SectionTitle(text: String) {
    PulseSection(text, Modifier.padding(top = 6.dp))
}

/**
 * Карточка своей подписки.
 *
 * На виду только главное: что за подписка, сколько осталось, и продление.
 * Устройства и трафик нужны редко — они свёрнуты в строку «Устройства и
 * трафик» и раскрываются по нажатию. Раньше всё было раскрыто сразу, и одна
 * подписка занимала два экрана.
 */
@Composable
private fun MySubscriptionCard(
    card: OwnedSubscription,
    expanded: Boolean,
    onToggle: () -> Unit,
    purchasing: Boolean,
    working: Boolean,
    showWorkingRow: Boolean,
    switchLocked: Boolean,
    connected: Boolean,
    retryRenewal: () -> Unit,
    onMakeWorking: () -> Unit,
    onRenew: (PeriodPrice) -> Unit,
    onBuyDevices: (Int) -> Unit,
    onReduceDevices: (Int) -> Unit,
    onBuyTraffic: (Int) -> Unit,
    onOpenDevices: () -> Unit,
    canSwitch: Boolean,
    onSwitch: () -> Unit,
    onRevoke: () -> Unit,
    onDelete: () -> Unit,
    onTogglePause: () -> Unit,
    onAutopay: (Boolean, Int?) -> Unit,
    onEnableRecurrent: () -> Unit,
    onCancelRecurrent: () -> Unit,
    onOpenUrl: (String) -> Unit,
) {
    var selectedDays by rememberSaveable(card.id) { mutableStateOf<Int?>(null) }
    val period = card.periods.currentPeriod(selectedDays)
    // Подписка без тарифа: продлить её нельзя, докупки ей не продаются —
    // только переход на тариф. Кнопки, которые кончились бы отказом, не рисуем.
    val legacy = card.sub.requiresTariffSelection
    var extrasOpen by rememberSaveable(card.id) { mutableStateOf(false) }
    var autopayOpen by rememberSaveable(card.id) { mutableStateOf(false) }
    var confirmRevoke by remember(card.id) { mutableStateOf(false) }
    var confirmDelete by remember(card.id) { mutableStateOf(false) }

    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("Удалить подписку?") },
            text = {
                Text(
                    "«${card.sub.displayName}» пропадёт из списка вместе со ссылкой и " +
                        "устройствами. Вернуть её не получится — только купить новую."
                )
            },
            confirmButton = {
                TextButton(onClick = { confirmDelete = false; onDelete() }) { Text("Удалить") }
            },
            dismissButton = {
                TextButton(onClick = { confirmDelete = false }) { Text("Отмена") }
            },
        )
    }

    if (confirmRevoke) {
        AlertDialog(
            onDismissRequest = { confirmRevoke = false },
            title = { Text("Сбросить ссылку?") },
            text = {
                Text(
                    "Подписка получит новую ссылку, а старая перестанет работать — " +
                        "везде, куда её добавляли вручную (Happ, v2rayNG и другие). " +
                        "Это приложение подхватит новую само.\n\n" +
                        "Пригодится, если ссылка попала к чужим людям."
                )
            },
            confirmButton = {
                TextButton(onClick = { confirmRevoke = false; onRevoke() }) { Text("Сбросить") }
            },
            dismissButton = {
                TextButton(onClick = { confirmRevoke = false }) { Text("Отмена") }
            },
        )
    }
    val switchable = canSwitch && card.sub.isActive && card.sub.isTrial != true && card.sub.tariffId != null
    val canManageDevices = legacy && card.devices != null
    // Редкие действия спрятаны в меню «⋯»: на виду остаётся то, чем пользуются
    // каждый месяц, — срок, продление, устройства.
    val hasMenu = switchable || canManageDevices || card.sub.isActive || card.sub.isDeletable
    var menuOpen by remember(card.id) { mutableStateOf(false) }
    val hasDevices = card.devices != null && !legacy
    val hasTraffic = !legacy && !card.unlimitedTraffic && card.trafficPackages.isNotEmpty()

    PulseGroup(Modifier.animateContentSize()) {
        Column(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .clickable(onClick = onToggle),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(card.title, fontSize = 21.sp, lineHeight = 25.sp,
                            fontWeight = FontWeight.SemiBold, letterSpacing = (-.65).sp)
                        androidx.compose.foundation.layout.FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            TermBadge(card)
                            card.sub.endDate?.let {
                                Text("До ${cabinetDate(it)}", modifier = Modifier.padding(vertical = 3.dp),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                    if (!expanded) {
                        Spacer(Modifier.width(8.dp))
                        AquaIconView(
                            AquaIcon.Chevron,
                            MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                            size = 18.dp,
                            stroke = 1.6f,
                        )
                    }
                    if (expanded && hasMenu) {
                        Box {
                            Box(
                                modifier = Modifier
                                    .padding(start = 4.dp)
                                    .size(48.dp)
                                    .clip(CircleShape)
                                    .clickable(onClickLabel = "Другие действия") { menuOpen = true },
                                contentAlignment = Alignment.Center,
                            ) {
                                AquaIconView(
                                    AquaIcon.More,
                                    MaterialTheme.colorScheme.onSurfaceVariant,
                                    size = 20.dp,
                                    stroke = 2.4f,
                                )
                            }
                            DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                                if (switchable) DropdownMenuItem(
                                    text = { Text("Сменить тариф") },
                                    enabled = !purchasing,
                                    onClick = { menuOpen = false; onSwitch() },
                                )
                                if (canManageDevices) DropdownMenuItem(
                                    text = { Text("Устройства") },
                                    onClick = { menuOpen = false; onOpenDevices() },
                                )
                                if (card.sub.isActive) DropdownMenuItem(
                                    text = { Text("Сбросить ссылку") },
                                    enabled = !purchasing,
                                    onClick = { menuOpen = false; confirmRevoke = true },
                                )
                                if (card.sub.isDeletable) DropdownMenuItem(
                                    text = { Text("Удалить подписку", color = MaterialTheme.colorScheme.error) },
                                    enabled = !purchasing,
                                    onClick = { menuOpen = false; confirmDelete = true },
                                )
                            }
                        }
                    }
                }
                if (expanded) {
                Text(
                    cardSummary(card),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                card.sub.graceUntil?.let { until ->
                    Text(
                        "Временный доступ до ${cabinetDate(until)}. Продлите подписку, чтобы VPN не отключился.",
                        style = MaterialTheme.typography.bodySmall,
                        color = PulseStatus.Warning,
                    )
                }
                if (legacy) {
                    Text(
                        "Подписка оформлена до появления тарифов. Продлить её можно, перейдя на тариф ниже.",
                        style = MaterialTheme.typography.bodySmall,
                        color = PulseStatus.Warning,
                    )
                }
                // Суточный тариф: на паузе деньги не списываются, но и VPN по нему
                // не работает. Снятие с паузы сразу списывает сутки.
                if (card.sub.isDaily == true) {
                    val paused = card.sub.isDailyPaused
                    Text(
                        if (paused) "На паузе: списаний нет, VPN по этой подписке не работает"
                        else "Оплата списывается раз в сутки. Не нужен VPN — поставьте на паузу",
                        style = MaterialTheme.typography.bodySmall,
                        color = if (paused) PulseStatus.Warning else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    SmallAction(
                        if (paused) "Возобновить" else "Поставить на паузу",
                        enabled = !purchasing,
                        onClick = onTogglePause,
                    )
                }
                if (showWorkingRow) {
                    if (working) {
                        Text(
                            if (connected) "● Подключение идёт по этой подписке" else "Выбрана для подключения",
                            style = MaterialTheme.typography.labelMedium,
                            color = if (connected) PulseStatus.Success else MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    } else if (card.sub.isActive) {
                        // Не молча при открытии карточки: переключение гасит
                        // поднятый туннель, и делать это за человека нельзя.
                        if (switchLocked) {
                            Text(
                                "Чтобы подключаться по этой, сначала отключите VPN",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        } else {
                            SmallAction("Подключаться по этой", enabled = !purchasing, onClick = onMakeWorking)
                        }
                    }
                }
                }
            }

            if (expanded) {
            if (card.periods.isEmpty() && !legacy && !card.loading && card.sub.isDaily != true) {
                Text("Цена продления недоступна", style = MaterialTheme.typography.bodyMedium)
                SmallAction("Обновить тарифы", enabled = !purchasing, onClick = retryRenewal)
            }
            if (card.periods.isNotEmpty() && !legacy) {
                PeriodRows(
                    periods = card.periods,
                    selected = period,
                    onSelect = { selectedDays = it.days },
                )
                PulseAction(
                    text = if (period != null) "Продлить за ${formatKopeks(period.priceKopeks)}" else "Выберите срок",
                    enabled = !purchasing && !card.loading && period != null,
                    onClick = { period?.let(onRenew) },
                )
            }

            val autopay = card.autopay
            if (!legacy && card.autopayAllowed && autopay != null && autopay.enabled != null) {
                ExpandRow(
                    title = "Автопродление",
                    summary = autopaySummary(autopay),
                    warn = false,
                    open = autopayOpen,
                    onToggle = { autopayOpen = !autopayOpen },
                )
                AnimatedVisibility(
                    visible = autopayOpen,
                    enter = fadeIn() + expandVertically(),
                    exit = fadeOut() + shrinkVertically(),
                ) {
                    AutopayBlock(
                        autopay = autopay,
                        busy = purchasing,
                        onAutopay = onAutopay,
                        onEnableRecurrent = onEnableRecurrent,
                        onCancelRecurrent = onCancelRecurrent,
                        onOpenUrl = onOpenUrl,
                    )
                }
            }

            if (hasDevices || hasTraffic) {
                ExpandRow(
                    title = if (hasTraffic) "Устройства и трафик" else "Устройства",
                    summary = devicesSummary(card),
                    warn = devicesOverLimit(card),
                    open = extrasOpen,
                    onToggle = { extrasOpen = !extrasOpen },
                )
                AnimatedVisibility(
                    visible = extrasOpen,
                    enter = fadeIn() + expandVertically(),
                    exit = fadeOut() + shrinkVertically(),
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                        if (hasDevices) {
                            DevicesBlock(
                                card = card,
                                purchasing = purchasing,
                                onBuy = onBuyDevices,
                                onReduce = onReduceDevices,
                                onOpenDevices = onOpenDevices,
                            )
                        }
                        if (hasTraffic) {
                            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                Text("Докупить трафик", style = MaterialTheme.typography.titleSmall)
                                TileGrid(
                                    items = card.trafficPackages,
                                    key = { it.gb },
                                ) { pkg, modifier ->
                                    OptionTile(
                                        title = "+${pkg.gb} ГБ",
                                        subtitle = formatKopeks(pkg.priceKopeks),
                                        selected = false,
                                        enabled = !purchasing,
                                        onClick = { onBuyTraffic(pkg.gb) },
                                        modifier = modifier,
                                    )
                                }
                            }
                        }
                    }
                }
            }
            }
        }
    }
}

private fun autopaySummary(autopay: AutopayInfo): String = when {
    autopay.recurrentOn -> "СБП"
    autopay.enabled == true -> "за ${autopay.daysBefore} дн."
    else -> "выкл."
}

/**
 * Автопродление: с баланса или через СБП. Включить можно что-то одно — бот
 * сам выключает второе, чтобы не списать дважды, — поэтому оба способа
 * показаны рядом и с пояснением.
 */
@Composable
private fun AutopayBlock(
    autopay: AutopayInfo,
    busy: Boolean,
    onAutopay: (Boolean, Int?) -> Unit,
    onEnableRecurrent: () -> Unit,
    onCancelRecurrent: () -> Unit,
    onOpenUrl: (String) -> Unit,
) {
    val enabled = autopay.enabled == true
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text("С баланса", style = MaterialTheme.typography.titleSmall)
                Text(
                    if (enabled) "Спишем цену продления за ${autopay.daysBefore} дн. до конца подписки"
                    else "Продлим сами, если на балансе хватит денег",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Spacer(Modifier.width(12.dp))
            Switch(checked = enabled, enabled = !busy, onCheckedChange = { onAutopay(it, null) })
        }
        if (enabled) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    "За сколько дней:",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                listOf(1, 3, 7).forEach { days ->
                    DayChip(
                        days = days,
                        selected = autopay.daysBefore == days,
                        enabled = !busy,
                        onClick = { onAutopay(true, days) },
                    )
                }
            }
        }

        val recurrent = autopay.recurrent
        if (recurrent != null) {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("Через СБП", style = MaterialTheme.typography.titleSmall)
                val status = recurrent.status.lowercase()
                when {
                    status == "active" -> {
                        Text(
                            listOfNotNull(
                                "Подключён",
                                recurrent.amountKopeks?.let { formatKopeks(it) },
                                recurrent.nextChargeAt?.let { "следующее списание ${cabinetDate(it)}" },
                            ).joinToString(" · "),
                            style = MaterialTheme.typography.bodySmall,
                            color = PulseStatus.Success,
                        )
                        SmallAction("Отключить", enabled = !busy, onClick = onCancelRecurrent)
                    }
                    autopay.recurrentOn -> {
                        Text(
                            "Ждёт подтверждения в банке",
                            style = MaterialTheme.typography.bodySmall,
                            color = PulseStatus.Warning,
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            recurrent.redirectUrl?.let { url ->
                                SmallAction("Подтвердить", enabled = !busy, onClick = { onOpenUrl(url) })
                            }
                            SmallAction("Отменить", enabled = !busy, onClick = onCancelRecurrent)
                        }
                    }
                    else -> {
                        Text(
                            "Банк сам спишет оплату за следующий период — баланс пополнять не нужно. " +
                                "Включение выключит автопродление с баланса.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        SmallAction("Подключить", enabled = !busy, onClick = onEnableRecurrent)
                    }
                }
            }
        }
    }
}

@Composable
private fun DayChip(days: Int, selected: Boolean, enabled: Boolean, onClick: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Text(
        "$days",
        style = MaterialTheme.typography.labelLarge,
        color = if (selected) scheme.onPrimary else scheme.onSurface,
        textAlign = TextAlign.Center,
        modifier = Modifier
            .clip(RoundedCornerShape(10.dp))
            .background(if (selected) scheme.primary else scheme.onSurface.copy(alpha = 0.06f))
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 6.dp),
    )
}

/** «12.05» из даты кабинета; не разобрали — первые десять знаков как есть. */
internal fun cabinetDate(raw: String): String = runCatching {
    val instant = runCatching { java.time.OffsetDateTime.parse(raw).toInstant() }
        .getOrElse { java.time.LocalDateTime.parse(raw).toInstant(java.time.ZoneOffset.UTC) }
    java.time.format.DateTimeFormatter.ofPattern("dd.MM.yyyy")
        .format(instant.atZone(java.time.ZoneId.systemDefault()))
}.getOrElse { raw.take(10) }

/** Полоса над тарифами: действующая скидка или предложения, которые ждут. */
@Composable
private fun PromoStrip(
    discountPercent: Int?,
    discountUntil: String?,
    offersWaiting: Int,
    onClick: () -> Unit,
) {
    val waiting = offersWaiting > 0
    if (!waiting && (discountPercent ?: 0) <= 0) return
    val accent = MaterialTheme.colorScheme.primary
    Row(Modifier.fillMaxWidth().padding(top = 8.dp)
        .clip(RoundedCornerShape(16.dp)).background(accent.copy(alpha = .10f))
        .clickable(role = Role.Button, onClick = onClick)
        .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if ((discountPercent ?: 0) <= 0) AquaIconView(AquaIcon.Star, accent, size = 25.dp)
        else Text("−$discountPercent%", fontSize = 24.sp, letterSpacing = (-.9).sp,
            fontWeight = FontWeight.SemiBold, color = accent)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(if ((discountPercent ?: 0) > 0) "Скидка учтена" else "Новое предложение",
                style = MaterialTheme.typography.titleSmall)
            val note = when {
                waiting && (discountPercent ?: 0) > 0 -> "Есть ещё предложение"
                waiting -> "Посмотреть условия"
                else -> discountUntil?.let { "До ${cabinetDate(it)}" }
            }
            note?.let { Text(it, style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant) }
        }
        AquaIconView(AquaIcon.Chevron, accent, size = 18.dp)
    }
}

/**
 * Смена тарифа в два шага: выбрать, на какой, — и увидеть, во что это
 * обойдётся. Доплату бот считает за оставшиеся дни, поэтому цена здесь своя,
 * не та, что на карточке тарифа.
 */
@Composable
private fun SwitchTariffDialog(
    switch: SwitchState,
    busy: Boolean,
    onPick: (TariffOffer) -> Unit,
    onBack: () -> Unit,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    val target = switch.target
    val preview = switch.preview
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (target == null) "Сменить тариф" else "${switch.fromName} → ${target.name}") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                when {
                    target == null -> {
                        Text(
                            "Оставшиеся дни перенесутся на новый тариф. Докупленные устройства и трафик не переносятся.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        switch.candidates.forEach { tariff ->
                            Text(
                                tariff.name + (offerSummary(tariff).takeIf { it.isNotBlank() }?.let { "  ·  $it" } ?: ""),
                                style = MaterialTheme.typography.bodyLarge,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.05f))
                                    .clickable { onPick(tariff) }
                                    .padding(horizontal = 14.dp, vertical = 12.dp),
                            )
                        }
                    }
                    switch.loading -> Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
                        LoadingDots()
                    }
                    switch.error != null -> Text(switch.error, color = MaterialTheme.colorScheme.error)
                    preview != null -> {
                        Text("Осталось дней: ${preview.remainingDays}")
                        Text(
                            if (preview.upgradeCostKopeks > 0) "Доплата: ${formatKopeks(preview.upgradeCostKopeks)}" +
                                (preview.discountPercent?.let { " (скидка $it%)" } ?: "")
                            else "Без доплаты",
                            style = MaterialTheme.typography.titleMedium,
                        )
                        if (preview.missingAmountKopeks > 0) {
                            Text(
                                "На балансе ${formatKopeks(preview.balanceKopeks)}, не хватает " +
                                    "${formatKopeks(preview.missingAmountKopeks)}. Пополните — и тариф сменится сам.",
                                style = MaterialTheme.typography.bodySmall,
                                color = PulseStatus.Warning,
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            if (preview != null && target != null) {
                TextButton(enabled = !busy, onClick = onConfirm) {
                    Text(if (preview.missingAmountKopeks > 0) "Пополнить и перейти" else "Перейти")
                }
            }
        },
        dismissButton = {
            TextButton(onClick = if (target == null) onDismiss else onBack) {
                Text(if (target == null) "Отмена" else "Назад")
            }
        },
    )
}

/** Срок подписки цветной «таблеткой»: зелёный — время есть, жёлтый — на исходе, красный — вышел. */
@Composable
private fun TermBadge(card: OwnedSubscription) {
    val days = card.daysLeft
    val (text, color) = when {
        card.sub.graceUntil != null -> "Временный доступ" to PulseStatus.Warning
        card.sub.isDailyPaused -> "На паузе" to PulseStatus.Warning
        !card.sub.isActive -> when (card.sub.status?.lowercase()) {
            "expired" -> "Истекла"
            "disabled", "inactive" -> "Отключена"
            "limited" -> "Лимит исчерпан"
            else -> card.sub.status ?: "Не активна"
        } to PulseStatus.Danger
        days == null -> "Активна" to PulseStatus.Success
        days < 0 -> "Истекла" to PulseStatus.Danger
        days == 0 -> "Последний день" to PulseStatus.Warning
        days <= 7 -> "$days дн." to PulseStatus.Warning
        else -> "$days дн." to PulseStatus.Success
    }
    Text(
        text,
        style = MaterialTheme.typography.labelMedium,
        color = color,
        modifier = Modifier
            .clip(RoundedCornerShape(7.dp))
            .background(color.copy(alpha = 0.12f))
            .padding(horizontal = 7.dp, vertical = 3.dp),
    )
}

/** Что входит в подписку, одной строкой. */
private fun cardSummary(card: OwnedSubscription): String {
    val parts = mutableListOf<String>()
    val limitGb = card.sub.trafficLimitGb
    parts += if (card.unlimitedTraffic) {
        "Безлимитный трафик"
    } else {
        val used = card.sub.trafficUsedGb
        if (used != null && limitGb != null) {
            String.format(java.util.Locale.US, "%.0f из %.0f ГБ", used, limitGb)
        } else {
            String.format(java.util.Locale.US, "%.0f ГБ", limitGb ?: 0.0)
        }
    }
    card.deviceLimit?.let { parts += "до $it устройств" }
    return parts.joinToString(" · ")
}

private fun devicesSummary(card: OwnedSubscription): String? {
    val limit = card.deviceLimit ?: return null
    val used = card.devices?.connectedCount ?: return "лимит $limit"
    return "$used из $limit"
}

private fun devicesOverLimit(card: OwnedSubscription): Boolean {
    val limit = card.deviceLimit ?: return false
    val used = card.devices?.connectedCount ?: return false
    return used > limit
}

/** Строка-раскрывашка: заголовок, сводка справа и стрелка. */
@Composable
private fun ExpandRow(
    title: String,
    summary: String?,
    warn: Boolean,
    open: Boolean,
    onToggle: () -> Unit,
) {
    val rotation by animateFloatAsState(if (open) 180f else 0f, label = "chevron")
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.04f))
            .clickable(onClick = onToggle)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(title, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
        summary?.let {
            Text(
                it,
                style = MaterialTheme.typography.bodySmall,
                color = if (warn) PulseStatus.Danger else MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.width(6.dp))
        }
        Icon(
            Icons.Default.ExpandMore,
            contentDescription = if (open) "Свернуть" else "Развернуть",
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.rotate(rotation),
        )
    }
}

/**
 * Устройства подписки: счётчик «− N +» и кнопка докупки в одну строку,
 * под ними — уменьшение лимита и список устройств.
 */
@Composable
private fun DevicesBlock(
    card: OwnedSubscription,
    purchasing: Boolean,
    onBuy: (Int) -> Unit,
    onReduce: (Int) -> Unit,
    onOpenDevices: () -> Unit,
) {
    val devices = card.devices ?: return
    var count by remember(card.id) { mutableIntStateOf(1) }
    val limit = card.deviceLimit

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text("Докупить устройства", style = MaterialTheme.typography.titleSmall)
        if (devices.purchaseAvailable) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Stepper(value = count, onChange = { count = it })
                val price = devices.pricePerDeviceKopeks
                SecondaryAction(
                    text = if (price != null) "+$count за ${formatKopeks(price * count)}" else "Докупить",
                    enabled = !purchasing,
                    onClick = { onBuy(count) },
                    modifier = Modifier.weight(1f),
                )
            }
        } else {
            // без пояснения кнопка просто исчезала, и было непонятно, это
            // ограничение тарифа или сбой запроса
            val limitReached = devices.maxDeviceLimit != null && limit != null &&
                limit >= devices.maxDeviceLimit
            Text(
                devices.purchaseNote
                    ?: if (limitReached) "Достигнут максимум тарифа: ${devices.maxDeviceLimit}"
                    else "Докупка устройств для этой подписки недоступна",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SmallAction("Мои устройства", onClick = onOpenDevices)
            if (devices.reduceAvailable && limit != null && limit > 1) {
                val newLimit = (limit - count).coerceAtLeast(1)
                SmallAction(
                    "Уменьшить до $newLimit",
                    enabled = !purchasing && newLimit < limit,
                    onClick = { onReduce(newLimit) },
                )
            }
        }
    }
}

/** Счётчик «− N +» в одной «таблетке». */
@Composable
private fun Stepper(value: Int, onChange: (Int) -> Unit, min: Int = 1, max: Int = 50) {
    val shape = RoundedCornerShape(14.dp)
    Row(
        modifier = Modifier
            .height(48.dp)
            .clip(shape)
            .border(1.dp, MaterialTheme.colorScheme.outline, shape),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        StepperButton("−", enabled = value > min) { onChange(value - 1) }
        Text(
            "$value",
            style = MaterialTheme.typography.titleMedium,
            textAlign = TextAlign.Center,
            modifier = Modifier.width(28.dp),
        )
        StepperButton("+", enabled = value < max) { onChange(value + 1) }
    }
}

@Composable
private fun StepperButton(text: String, enabled: Boolean, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .size(48.dp)
            .clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text,
            style = MaterialTheme.typography.titleLarge,
            color = if (enabled) MaterialTheme.colorScheme.onSurface
                else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f),
        )
    }
}

/** Второстепенная кнопка: рамка акцентного цвета, текст в одну строку. */
@Composable
private fun SecondaryAction(
    text: String,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    OutlinedButton(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier.heightIn(min = 48.dp),
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.6f)),
        contentPadding = PaddingValues(horizontal = 12.dp),
    ) {
        Text(text, style = MaterialTheme.typography.labelLarge, textAlign = TextAlign.Center)
    }
}

/** Маленькое действие-«таблетка» вместо голого текста-ссылки. */
@Composable
private fun SmallAction(text: String, enabled: Boolean = true, onClick: () -> Unit) {
    val accent = MaterialTheme.colorScheme.primary
    Text(
        text,
        style = MaterialTheme.typography.labelMedium,
        color = if (enabled) accent else accent.copy(alpha = 0.4f),
        maxLines = 1,
        modifier = Modifier
            .clip(RoundedCornerShape(10.dp))
            .background(accent.copy(alpha = 0.12f))
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 8.dp),
    )
}

/** Карточка тарифа в магазине: только то, чего у человека ещё нет. */
@Composable
private fun OfferCard(
    tariff: TariffOffer,
    purchasing: Boolean,
    onBuy: (PeriodPrice) -> Unit,
) {
    var selectedDays by rememberSaveable(tariff.id) { mutableStateOf<Int?>(null) }
    val period = tariff.periods.currentPeriod(selectedDays)

    PulseGroup {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                if (tariff.highlighted) BestValueBadge()
                Text(tariff.name, style = MaterialTheme.typography.titleLarge)
                tariff.description?.let {
                    Text(
                        it,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Text(
                    offerSummary(tariff),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            // единственный срок выбирать не из чего — он виден в кнопке
            if (tariff.periods.size == 1 && period != null && !period.daily) {
                Text("Срок подписки · ${daysLabel(period.days)}", style = MaterialTheme.typography.bodyMedium)
            }
            if (tariff.periods.size > 1) {
                PeriodRows(
                    periods = tariff.periods,
                    selected = period,
                    onSelect = { selectedDays = it.days },
                )
            }
            period?.regularPriceKopeks?.takeIf { period.daily || tariff.periods.size == 1 }?.let { regular ->
                Text(
                    text = if (period.daily) "Со второго дня — ${formatKopeks(regular)} в день"
                        else "Цена без персональной скидки — ${formatKopeks(regular)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            PulseAction(
                text = when {
                    period == null -> "Выберите срок"
                    period.daily && period.regularPriceKopeks != null ->
                        "Первый день за ${formatKopeks(period.priceKopeks)}"
                    period.daily -> "Подключить · ${formatKopeks(period.priceKopeks)} в день"
                    tariff.periods.size == 1 -> "${daysLabel(period.days)} за ${formatKopeks(period.priceKopeks)}"
                    else -> "Купить за ${formatKopeks(period.priceKopeks)}"
                },
                enabled = !purchasing && period != null,
                onClick = { period?.let(onBuy) },
            )
        }
    }
}

private fun offerSummary(tariff: TariffOffer): String {
    val parts = mutableListOf<String>()
    tariff.trafficLimitGb?.let {
        parts += if (it <= 0) "Безлимитный трафик" else "$it ГБ"
    }
    tariff.deviceLimit?.let { parts += "$it устройств" }
    return parts.joinToString(" · ")
}

private fun daysLabel(days: Int): String {
    val word = when {
        days % 10 == 1 && days % 100 != 11 -> "день"
        days % 10 in 2..4 && days % 100 !in 12..14 -> "дня"
        else -> "дней"
    }
    return "$days $word"
}

/** Плитки по три в ряд — при трёх сроках они встают одной строкой. */
@Composable
private fun <T> TileGrid(
    items: List<T>,
    key: (T) -> Any,
    columns: Int = 3,
    tile: @Composable (T, Modifier) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        items.chunked(columns).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                row.forEach { item ->
                    androidx.compose.runtime.key(key(item)) {
                        tile(item, Modifier.weight(1f))
                    }
                }
                repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

@Composable
private fun OptionTile(
    title: String,
    subtitle: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    badge: String? = null,
) {
    val scheme = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(16.dp)
    val background by animateColorAsState(
        if (selected) scheme.primary else scheme.onSurface.copy(alpha = 0.04f),
        label = "tile",
    )
    Column(
        modifier = modifier
            .clip(shape)
            .background(background)
            .border(1.dp, if (selected) scheme.primary else scheme.outline.copy(alpha = 0.7f), shape)
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        val content = if (selected) scheme.onPrimary else scheme.onSurface
        badge?.let {
            Text(
                "★ $it",
                style = MaterialTheme.typography.labelSmall,
                color = if (selected) content else PulseStatus.Warning,
                maxLines = 1,
            )
        }
        Text(title, style = MaterialTheme.typography.titleSmall, color = content, maxLines = 1)
        Text(
            subtitle,
            style = MaterialTheme.typography.bodySmall,
            color = if (selected) content.copy(alpha = 0.8f) else scheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** Отметка выгодного тарифа: админ ставит её в кабинете. */
@Composable
private fun BestValueBadge() {
    Text(
        "★ Выгодно",
        style = MaterialTheme.typography.labelMedium,
        color = PulseStatus.Warning,
        modifier = Modifier
            .clip(RoundedCornerShape(10.dp))
            .background(PulseStatus.Warning.copy(alpha = 0.14f))
            .padding(horizontal = 10.dp, vertical = 4.dp),
    )
}

/** «3 тарифа»: число и слово в правильной форме. */
private fun tariffsWord(n: Int): String {
    val last2 = n % 100
    val last = n % 10
    val word = when {
        last2 in 11..14 -> "тарифов"
        last == 1 -> "тариф"
        last in 2..4 -> "тарифа"
        else -> "тарифов"
    }
    return "$n $word"
}

/** Строка «Купить ещё»: раскрывает список тарифов, которых у человека нет. */
@Composable
private fun BuyMoreRow(count: Int, cheapest: Long?, open: Boolean, onToggle: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    PulseGroup {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(onClick = onToggle)
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                Modifier.size(38.dp).clip(RoundedCornerShape(13.dp)).background(scheme.primary.copy(alpha = 0.14f)),
                contentAlignment = Alignment.Center,
            ) { AquaIconView(AquaIcon.Cart, scheme.primary, size = 20.dp, stroke = 1.5f) }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text("Купить ещё", fontSize = 17.sp, fontWeight = FontWeight.Bold)
                Text(
                    tariffsWord(count) + (cheapest?.let { " · от ${formatKopeks(it)}" } ?: ""),
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.Medium,
                    color = scheme.onSurfaceVariant,
                )
            }
            AquaIconView(
                AquaIcon.Chevron,
                scheme.onSurfaceVariant.copy(alpha = 0.7f),
                size = 18.dp,
                stroke = 1.6f,
                modifier = Modifier.rotate(if (open) -90f else 90f),
            )
        }
    }
}

/**
 * Сроки строками с радио-кнопкой: название, отметка «Выгодно» и цена справа.
 * Выбранная строка залита акцентом.
 */
@Composable
private fun PeriodRows(
    periods: List<PeriodPrice>,
    selected: PeriodPrice?,
    onSelect: (PeriodPrice) -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(14.dp)
    Column(Modifier.fillMaxWidth().selectableGroup().clip(shape).border(1.dp, ink(.1f), shape)) {
        periods.forEachIndexed { index, period ->
            val active = selected?.days == period.days
            if (index > 0) androidx.compose.material3.HorizontalDivider(color = ink(.09f))
            Row(
                Modifier.fillMaxWidth().heightIn(min = 54.dp)
                    .background(if (active) scheme.primary.copy(alpha = .1f) else Color.Transparent)
                    .selectable(active, role = Role.RadioButton, onClick = { onSelect(period) })
                    .padding(horizontal = 12.dp, vertical = 9.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(Modifier.size(20.dp).clip(CircleShape)
                    .background(if (active) scheme.primary else Color.Transparent)
                    .border(1.5.dp, if (active) scheme.primary else ink(.36f), CircleShape),
                    contentAlignment = Alignment.Center) {
                    if (active) AquaIconView(AquaIcon.Check, scheme.onPrimary, size = 15.dp, stroke = 2.4f)
                }
                Spacer(Modifier.width(11.dp))
                BoxWithConstraints(Modifier.weight(1f)) {
                    val price = formatKopeks(period.priceKopeks)
                    val stacked = maxWidth < ((95 + price.length * 9) * LocalDensity.current.fontScale).dp
                    val label: @Composable (Modifier) -> Unit = { modifier ->
                        Column(modifier) {
                            Text(if (period.daily) "Посуточно" else daysLabel(period.days),
                                fontSize = 15.sp, lineHeight = 20.sp,
                                fontWeight = if (active) FontWeight.SemiBold else FontWeight.Medium)
                            if (period.highlighted) Text("Выгодно", style = MaterialTheme.typography.labelSmall,
                                color = scheme.primary)
                        }
                    }
                    val cost: @Composable () -> Unit = {
                        Column(horizontalAlignment = if (stacked) Alignment.Start else Alignment.End) {
                            period.regularPriceKopeks?.takeIf { it > period.priceKopeks }?.let {
                                Text(formatKopeks(it), textDecoration = TextDecoration.LineThrough,
                                    style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant)
                            }
                            Text(price, fontSize = 16.sp, fontWeight = FontWeight.SemiBold,
                                color = if (active) scheme.primary else scheme.onSurface)
                        }
                    }
                    if (stacked) Column { label(Modifier); cost() }
                    else Row(verticalAlignment = Alignment.CenterVertically) {
                        label(Modifier.weight(1f))
                        cost()
                    }
                }
            }
        }
    }
}
