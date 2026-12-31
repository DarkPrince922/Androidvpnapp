package com.darkprince.vpn.ui.screens

import com.darkprince.vpn.ui.theme.serviceDown
import com.darkprince.vpn.ui.theme.ServiceDownBanner
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.foundation.verticalScroll
import com.darkprince.vpn.ui.theme.PulseAction
import com.darkprince.vpn.ui.theme.PulseTitle
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.runtime.remember
import com.darkprince.vpn.ui.theme.LocalBottomInset
import com.darkprince.vpn.ui.theme.LocalNavHidden
import com.darkprince.vpn.ui.theme.LocalPalette
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.LocalOffer
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.darkprince.vpn.data.api.dto.TransactionDto
import com.darkprince.vpn.ui.theme.AquaIcon
import com.darkprince.vpn.ui.theme.AquaIconView
import com.darkprince.vpn.ui.theme.PulseStatus
import com.darkprince.vpn.ui.theme.ink
import com.darkprince.vpn.ui.theme.PulseGroup
import com.darkprince.vpn.ui.theme.RowDivider
import com.darkprince.vpn.ui.theme.PulseSection
import com.darkprince.vpn.ui.vm.BalancePresenter
import java.util.Locale
import kotlin.math.abs

/**
 * Деньги по-человечески: «285 ₽», «1 322,50 ₽», «−63 ₽».
 *
 * Копейки показываем, только когда они есть: «285,00 ₽» на каждой кнопке
 * читается как бухгалтерская выписка. Тысячи отбиваются пробелом.
 */
fun formatKopeks(kopeks: Long): String {
    val sign = if (kopeks < 0) "−" else ""
    val whole = String.format(Locale("ru"), "%,d", abs(kopeks / 100))
    val rest = abs(kopeks % 100)
    return if (rest == 0L) "$sign$whole ₽"
    else "$sign$whole," + String.format(Locale.US, "%02d", rest) + " ₽"
}

/** Частые суммы пополнения — одним нажатием, без клавиатуры. */
private val QuickAmounts = listOf(100, 300, 500, 1000)

/** Пределы суммы пополнения: меньше десяти рублей касса не принимает. */
private const val MIN_TOPUP = 10L
private const val MAX_TOPUP = 100_000L
private const val TOPUP_STEP = 50L

/** «1 000», «300»: тысячи через неразрывный пробел, без копеек. */
private fun formatAmount(rubles: Long): String = String.format(Locale("ru"), "%,d", rubles)

/** Круглая кнопка «−» / «+» рядом с суммой. */
@Composable
private fun StepButton(symbol: String, enabled: Boolean, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .size(48.dp)
            .clip(CircleShape)
            .background(ink(0.05f))
            .border(1.dp, ink(0.12f), CircleShape)
            .semantics { contentDescription = if (symbol == "+") "Увеличить сумму" else "Уменьшить сумму" }
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            symbol,
            fontSize = 22.sp,
            fontWeight = FontWeight.Light,
            color = if (enabled) MaterialTheme.colorScheme.onBackground else ink(0.3f),
        )
    }
}

/**
 * Своя цифровая панель вместо системной клавиатуры: кнопка «Пополнить»
 * остаётся над цифрами и сразу показывает введённую сумму. Пока панель
 * открыта, нижняя навигация спрятана. Первая нажатая цифра заменяет
 * прежнюю сумму, дальше цифры дописываются.
 */
@Composable
private fun AmountKeypad(
    amount: String,
    canPay: Boolean,
    payLabel: String,
    onChange: (String) -> Unit,
    onPay: () -> Unit,
    onDismiss: () -> Unit,
) {
    val hidden = LocalNavHidden.current
    DisposableEffect(Unit) {
        hidden?.value = true
        onDispose { hidden?.value = false }
    }
    androidx.activity.compose.BackHandler(onBack = onDismiss)

    var fresh by rememberSaveable { mutableStateOf(true) }
    fun press(digits: String) {
        val base = if (fresh) "" else amount
        val next = (base + digits).trimStart('0')
        fresh = false
        if (next.length <= 6 && (next.toLongOrNull() ?: 0) <= MAX_TOPUP) onChange(next)
    }

    Box(Modifier.fillMaxSize()) {
        // тап мимо панели закрывает её
        Box(
            Modifier
                .fillMaxSize()
                .clickable(
                    interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() },
                    indication = null,
                    onClick = onDismiss,
                )
        )
        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .clip(RoundedCornerShape(topStart = 30.dp, topEnd = 30.dp))
                .background(LocalPalette.current.background)
                .border(
                    1.dp, ink(0.10f),
                    RoundedCornerShape(topStart = 30.dp, topEnd = 30.dp),
                )
                .clickable(enabled = false) {}
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(start = 12.dp, end = 12.dp, top = 10.dp, bottom = 14.dp),
        ) {
            Box(
                Modifier
                    .align(Alignment.CenterHorizontally)
                    .width(36.dp)
                    .height(4.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(ink(0.2f))
            )
            PulseAction(payLabel, canPay, onPay,
                Modifier.padding(start = 8.dp, end = 8.dp, top = 12.dp))
            Spacer(Modifier.height(10.dp))
            val rows = listOf(listOf("1", "2", "3"), listOf("4", "5", "6"), listOf("7", "8", "9"))
            rows.forEach { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    row.forEach { d -> Key(Modifier.weight(1f), onClick = { press(d) }) { KeyText(d) } }
                }
                Spacer(Modifier.height(6.dp))
            }
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Key(Modifier.weight(1f), plain = true, onClick = { press("00") }) { KeyText("00") }
                Key(Modifier.weight(1f), onClick = { press("0") }) { KeyText("0") }
                Key(Modifier.weight(1f).semantics { contentDescription = "Стереть цифру" }, plain = true, onClick = {
                    fresh = false
                    onChange(amount.dropLast(1))
                }) {
                    AquaIconView(AquaIcon.Backspace, MaterialTheme.colorScheme.onBackground, size = 26.dp, stroke = 1.4f)
                }
            }
        }
    }
}

@Composable
private fun KeyText(text: String) {
    Text(text, fontSize = 26.sp, fontWeight = FontWeight.Light)
}

@Composable
private fun Key(
    modifier: Modifier,
    plain: Boolean = false,
    onClick: () -> Unit,
    content: @Composable () -> Unit,
) {
    Box(
        modifier = modifier
            .heightIn(min = 58.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(if (plain) Color.Transparent else ink(0.06f))
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { content() }
}

/** Сколько операций видно сразу; остальные — по кнопке. */
private const val HISTORY_PREVIEW = 5

@Composable
fun BalanceScreen(viewModel: BalancePresenter) {
    val state by viewModel.state.collectAsStateWithLifecycle()

    // возвращаемся из окна оплаты — сразу подтягиваем баланс
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) viewModel.onScreenResumed()
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    var amount by rememberSaveable { mutableStateOf("300") }
    var keypadOpen by rememberSaveable { mutableStateOf(false) }
    val down = serviceDown()

    // Пришли сюда за недостающей суммой — подставляем её: ровно столько,
    // сколько не хватает, округлив вверх до рубля (и не меньше 10 ₽ — меньше
    // касса не принимает).
    val pendingPurchase = state.pendingPurchase
    LaunchedEffect(pendingPurchase?.createdAt, pendingPurchase?.missingKopeks) {
        val missing = pendingPurchase?.missingKopeks ?: return@LaunchedEffect
        amount = ((missing + 99) / 100).coerceAtLeast(10).toString()
    }
    var selectedMethod by rememberSaveable { mutableStateOf<String?>(null) }
    var promo by rememberSaveable { mutableStateOf("") }
    LaunchedEffect(state.promoAccepted) { if (state.promoAccepted > 0) promo = "" }
    var showAllHistory by rememberSaveable { mutableStateOf(false) }

    // Все варианты всех способов одним рядом: человеку неважно, что СБП и
    // карта — это одна касса, ему важно, чем платить.
    val choices = state.methods.flatMap { it.choices }
    val choice = choices.firstOrNull { it.key == selectedMethod } ?: choices.firstOrNull()

    val history = if (showAllHistory) state.transactions
        else state.transactions.take(HISTORY_PREVIEW)

    // код на дни, а подписок несколько — бот спрашивает, к какой применить
    state.promoChoice?.let { choice ->
        AlertDialog(
            onDismissRequest = viewModel::dismissPromoChoice,
            title = { Text("К какой подписке применить?") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    choice.options.forEach { option ->
                        Column(
                            Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .clickable { viewModel.activatePromo(choice.code, option.id) }
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                        ) {
                            Text(
                                option.tariffName?.takeIf { it.isNotBlank() } ?: "Подписка #${option.id}",
                                style = MaterialTheme.typography.bodyLarge,
                            )
                            option.daysLeft?.let { days ->
                                Text(
                                    if (days > 0) "осталось $days дн." else "истекла",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = {},
            dismissButton = { TextButton(onClick = viewModel::dismissPromoChoice) { Text("Отмена") } },
        )
    }

    Box(Modifier.fillMaxSize()) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 20.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            item {
                PulseTitle("Баланс")
                MoneyLabel(state.balanceKopeks?.let(::formatKopeks) ?: "—", 48)
                val deposit = state.transactions.firstOrNull {
                    it.type == "deposit" && (it.amountKopeks ?: 0) > 0
                }
                if (deposit != null) {
                    val date = deposit.createdAt?.let(::formatTxDate)
                    FlowRow(Modifier.padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("Последнее пополнение", style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text("+" + formatKopeks(deposit.amountKopeks ?: 0),
                            style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                        date?.let { Text(it, style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant) }
                    }
                }
            }

            if (down) item {
                ServiceDownBanner(unavailable = "Пополнить баланс и применить промокод можно будет, когда сервис вернётся.")
            }

            pendingPurchase?.let { pending ->
                item { PendingPurchaseBanner(pending, state.completingPurchase, viewModel::cancelPendingPurchase) }
            }

            item {
                val rubles = amount.toLongOrNull() ?: 0
                val valid = rubles in MIN_TOPUP..MAX_TOPUP
                PulseGroup {
                    Column(Modifier.padding(16.dp)) {
                        PulseSection("Пополнение")
                        Row(Modifier.fillMaxWidth().padding(top = 12.dp),
                            verticalAlignment = Alignment.CenterVertically) {
                            StepButton("−", enabled = rubles > MIN_TOPUP) {
                                amount = (rubles - TOPUP_STEP).coerceAtLeast(MIN_TOPUP).toString()
                            }
                            Box(Modifier.weight(1f).heightIn(min = 52.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .clickable(role = Role.Button, onClickLabel = "Изменить сумму") { keypadOpen = true },
                                contentAlignment = Alignment.Center) {
                                MoneyLabel("${formatAmount(rubles)} ₽", 36, centered = true)
                            }
                            StepButton("+", enabled = rubles < MAX_TOPUP) {
                                amount = (rubles + TOPUP_STEP).coerceAtMost(MAX_TOPUP).toString()
                            }
                        }
                        Text(
                            if (valid) "Нажмите на сумму для ввода"
                            else "От ${formatAmount(MIN_TOPUP)} до ${formatAmount(MAX_TOPUP)} ₽",
                            modifier = Modifier.fillMaxWidth().padding(top = 2.dp),
                            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                            style = MaterialTheme.typography.bodySmall,
                            color = if (valid) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.error,
                        )
                        BoxWithConstraints(Modifier.fillMaxWidth().padding(top = 14.dp).selectableGroup()) {
                            val columns = if (maxWidth < (282 * LocalDensity.current.fontScale).dp) 2 else 4
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                QuickAmounts.chunked(columns).forEach { group ->
                                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        group.forEach { rub ->
                                            Pill(
                                                text = "${formatAmount(rub.toLong())} ₽",
                                                selected = amount == rub.toString(),
                                                onClick = { amount = rub.toString() },
                                                modifier = Modifier.weight(1f),
                                            )
                                        }
                                    }
                                }
                            }
                        }
                        if (choices.size > 1) {
                            Text("Способ оплаты", style = MaterialTheme.typography.titleSmall,
                                modifier = Modifier.padding(top = 18.dp, bottom = 8.dp))
                            FlowRow(Modifier.fillMaxWidth().selectableGroup(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                choices.forEach { option ->
                                    Pill(option.label, option.key == choice?.key,
                                        onClick = { selectedMethod = option.key }, wide = true)
                                }
                            }
                        } else if (choices.isEmpty() && !state.loading) {
                            Text("Способы оплаты сейчас недоступны", style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 12.dp))
                        }
                        PulseAction(
                            text = when {
                                state.creatingPayment -> "Создаём платёж…"
                                valid -> "Пополнить на ${formatKopeks(rubles * 100)}"
                                else -> "Пополнить"
                            },
                            enabled = !state.creatingPayment && choice != null && valid && !down,
                            onClick = { choice?.let { viewModel.topup(rubles, it.method, it.optionId) } },
                            modifier = Modifier.padding(top = 16.dp),
                        )
                        if (choices.size == 1) {
                            Text("Оплата через ${choices.first().label}", style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.align(Alignment.CenterHorizontally).padding(top = 8.dp))
                        }
                        if (state.pendingPayment != null) {
                            OutlinedButton(
                                onClick = { viewModel.checkPending() },
                                modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                                shape = RoundedCornerShape(18.dp),
                            ) {
                                Text("Я оплатил — проверить")
                            }
                        }
                    }
                }
            }

            // При крупном шрифте оставляем поле на всю ширину.
            item {
                PulseGroup {
                    BoxWithConstraints(Modifier.fillMaxWidth()) {
                        val narrow = maxWidth < (282 * LocalDensity.current.fontScale).dp
                        val applyCode: @Composable () -> Unit = {
                            TextButton(onClick = { viewModel.activatePromo(promo) },
                                enabled = promo.isNotBlank() && !down) { Text("Применить") }
                        }
                        Column {
                            Row(Modifier.padding(start = 16.dp, end = 8.dp),
                                verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Default.LocalOffer, contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
                                TextField(
                                    value = promo,
                                    onValueChange = { promo = it.trim() },
                                    modifier = Modifier.weight(1f),
                                    placeholder = { Text("Промокод") },
                                    singleLine = true,
                                    colors = TextFieldDefaults.colors(
                                        focusedContainerColor = Color.Transparent,
                                        unfocusedContainerColor = Color.Transparent,
                                        disabledContainerColor = Color.Transparent,
                                        focusedIndicatorColor = Color.Transparent,
                                        unfocusedIndicatorColor = Color.Transparent,
                                    ),
                                )
                                if (!narrow) applyCode()
                            }
                            if (narrow) Box(Modifier.align(Alignment.End).padding(end = 8.dp)) { applyCode() }
                        }
                    }
                }
            }

            state.error?.takeIf { !down }?.let { error ->
                item { Text(error, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium) }
            }
            state.info?.let { info ->
                item { Text(info, color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.bodyMedium) }
            }

            item {
                Spacer(Modifier.height(4.dp))
                PulseSection("История операций")
                if (state.transactions.isEmpty()) {
                    Text(
                        "Операций пока нет",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 8.dp),
                    )
                }
            }

            // Вся история — одна карточка со строками, а не стопка отдельных
            // плашек: так это читается как выписка, а не как лента.
            if (history.isNotEmpty()) {
                item {
                    PulseGroup {
                        history.forEachIndexed { index, tx ->
                            if (index > 0) RowDivider()
                            TransactionRow(tx)
                        }
                    }
                }
            }

            if (!showAllHistory && state.transactions.size > HISTORY_PREVIEW) {
                item {
                    TextButton(
                        onClick = { showAllHistory = true },
                        modifier = Modifier.fillMaxWidth(),
                    ) { Text("Показать все · ${state.transactions.size}") }
                }
            }

            item { Spacer(Modifier.height(16.dp + LocalBottomInset.current)) }
        }

        if (keypadOpen) {
            AmountKeypad(
                amount = amount,
                canPay = (amount.toLongOrNull() ?: 0) in MIN_TOPUP..MAX_TOPUP && !state.creatingPayment &&
                    choice != null && !down,
                payLabel = (amount.toLongOrNull() ?: 0).let {
                    if (it in MIN_TOPUP..MAX_TOPUP) "Пополнить на ${formatKopeks(it * 100)}"
                    else "$it ₽ · минимум $MIN_TOPUP ₽"
                },
                onChange = { amount = it },
                onPay = {
                    keypadOpen = false
                    choice?.let { viewModel.topup(amount.toLongOrNull() ?: 0, it.method, it.optionId) }
                },
                onDismiss = { keypadOpen = false },
            )
        }
    }
}

/**
 * Зачем пополняем: «Не хватает 182 ₽ на „Стандарт · 30 дн.“». После
 * зачисления покупка оплатится сама — об этом и говорим, чтобы человек не
 * шёл потом на «Тарифы» платить второй раз.
 */
@Composable
private fun PendingPurchaseBanner(
    pending: com.darkprince.vpn.data.repo.PendingPurchase,
    completing: Boolean,
    onCancel: () -> Unit,
) {
    val accent = MaterialTheme.colorScheme.primary
    val shape = RoundedCornerShape(20.dp)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(accent.copy(alpha = 0.12f))
            .border(1.dp, accent.copy(alpha = 0.5f), shape)
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text(
            "Не хватает ${formatKopeks(pending.missingKopeks)}",
            style = MaterialTheme.typography.titleMedium,
        )
        Text(
            "на «${pending.title}» за ${formatKopeks(pending.priceKopeks)}",
            style = MaterialTheme.typography.bodyMedium,
        )
        Text(
            if (completing) "Оплачиваем подписку…"
            else "Пополните баланс — подписка оплатится сама, сразу после зачисления.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (!completing) {
            TextButton(
                onClick = onCancel,
                contentPadding = androidx.compose.foundation.layout.PaddingValues(0.dp),
            ) { Text("Не оплачивать автоматически") }
        }
    }
}

/** Пилюля-переключатель: одна строка, текст по центру, выбранная залита. */
/** Размер подбирается по фактической ширине суммы, включая копейки и знак. */
@Composable
private fun MoneyLabel(text: String, largest: Int, centered: Boolean = false) {
    val measurer = rememberTextMeasurer()
    val base = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.SemiBold)
    BoxWithConstraints(Modifier.fillMaxWidth(),
        contentAlignment = if (centered) Alignment.Center else Alignment.CenterStart) {
        val width = constraints.maxWidth
        val style = remember(text, largest, width, measurer, base) {
            fun font(size: Int) = base.copy(fontSize = size.sp,
                lineHeight = (size + 6).sp, letterSpacing = (-size * .04f).sp)
            val size = (largest downTo 14 step 2).firstOrNull {
                measurer.measure(text, font(it), softWrap = false, maxLines = 1).size.width <= width
            }
            font(size ?: 14)
        }
        Text(text, style = style)
    }
}

@Composable
private fun Pill(
    text: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    wide: Boolean = false,
) {
    val scheme = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(13.dp)
    Box(modifier.heightIn(min = 48.dp).clip(shape)
        .background(if (selected) scheme.primary.copy(alpha = .12f) else ink(.055f))
        .border(1.dp, if (selected) scheme.primary else Color.Transparent, shape)
        .selectable(selected, role = Role.RadioButton, onClick = onClick)
        .padding(horizontal = if (wide) 16.dp else 2.dp, vertical = 6.dp),
        contentAlignment = Alignment.Center) {
        Text(text, fontSize = 14.sp, lineHeight = 19.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
            color = if (selected) scheme.primary else scheme.onSurface)
    }
}

@Composable
private fun TransactionRow(tx: TransactionDto) {
    val amount = tx.amountKopeks
    val income = (amount ?: 0) > 0
    val tint = if (income) PulseStatus.Success else MaterialTheme.colorScheme.onSurfaceVariant
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(36.dp)
                .clip(CircleShape)
                .background(tint.copy(alpha = 0.14f)),
            contentAlignment = Alignment.Center,
        ) {
            AquaIconView(
                if (income) AquaIcon.Down else AquaIcon.Up,
                tint,
                size = 18.dp,
                stroke = 1.6f,
            )
        }
        Spacer(Modifier.width(12.dp))
        BoxWithConstraints(Modifier.weight(1f)) {
            val label = amount?.let { (if (income) "+" else "") + formatKopeks(it) }
            val stacked = maxWidth < ((125 + (label?.length ?: 0) * 9) * LocalDensity.current.fontScale).dp
            val details: @Composable (Modifier) -> Unit = { modifier ->
                Column(modifier) {
                    Text(transactionTitle(tx), style = MaterialTheme.typography.bodyMedium,
                        maxLines = 2, overflow = TextOverflow.Ellipsis)
                    tx.createdAt?.let { formatTxDate(it) }?.let {
                        Text(it, style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
            val value: @Composable () -> Unit = {
                if (label != null) Text(label, style = MaterialTheme.typography.titleSmall,
                    color = if (income) tint else MaterialTheme.colorScheme.onSurface)
            }
            if (stacked) Column { details(Modifier); value() }
            else Row(verticalAlignment = Alignment.CenterVertically) {
                details(Modifier.weight(1f).padding(end = 8.dp))
                value()
            }
        }
    }
}

/**
 * Подпись операции. Бот пишет часть описаний по-английски — служебные
 * переводим, остальное показываем как есть.
 */
private fun transactionTitle(tx: TransactionDto): String {
    val text = tx.description?.trim().orEmpty()
    return when {
        text.equals("Admin balance adjustment", ignoreCase = true) -> "Начисление от администрации"
        text.isNotEmpty() -> text
        tx.type == "deposit" -> "Пополнение"
        tx.type == "subscription_payment" -> "Оплата подписки"
        else -> "Операция"
    }
}

/**
 * «26 авг., 06:26» вместо «2026-08-26 06:26:09». Год — только если не
 * текущий. Время сервер отдаёт в UTC, показываем по часам телефона.
 */
private fun formatTxDate(raw: String): String? = runCatching {
    val zone = java.time.ZoneId.systemDefault()
    val instant = runCatching { java.time.OffsetDateTime.parse(raw).toInstant() }
        .getOrElse {
            java.time.LocalDateTime.parse(raw.take(19)).toInstant(java.time.ZoneOffset.UTC)
        }
    val local = instant.atZone(zone)
    val pattern = if (local.year == java.time.LocalDate.now(zone).year) "d MMM, HH:mm" else "d MMM yyyy, HH:mm"
    java.time.format.DateTimeFormatter.ofPattern(pattern, Locale("ru")).format(local)
}.getOrNull()
