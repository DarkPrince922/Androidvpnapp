package com.darkprince.vpn.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Apps
import androidx.compose.material.icons.outlined.Campaign
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Devices
import androidx.compose.material.icons.outlined.CardGiftcard
import androidx.compose.material.icons.outlined.Email
import androidx.compose.material.icons.outlined.LocalOffer
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.automirrored.outlined.Logout
import androidx.compose.material.icons.outlined.PersonAdd
import androidx.compose.material.icons.outlined.PlayCircle
import androidx.compose.material.icons.outlined.QrCode2
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.SwapHoriz
import androidx.compose.material.icons.outlined.ShoppingBag
import androidx.compose.material.icons.outlined.SupportAgent
import androidx.compose.material.icons.outlined.Troubleshoot
import androidx.compose.material.icons.outlined.VerifiedUser
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.darkprince.vpn.data.api.dto.UserDto
import com.darkprince.vpn.core.model.PingMethod
import com.darkprince.vpn.data.prefs.AppPrefs
import com.darkprince.vpn.ui.theme.AppPalette
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.darkprince.vpn.ui.theme.AquaIcon
import com.darkprince.vpn.ui.theme.AquaIconView
import com.darkprince.vpn.ui.theme.PulseTitle
import com.darkprince.vpn.ui.theme.PulseSection
import com.darkprince.vpn.ui.theme.PulseGroup
import com.darkprince.vpn.ui.theme.UnreadBadge
import com.darkprince.vpn.ui.theme.ink
import com.darkprince.vpn.ui.theme.ThemePicker

@Composable
fun SettingsScreen(
    user: UserDto?,
    guestMode: Boolean,
    usingSharedSubscription: Boolean,
    onOpenReferral: () -> Unit,
    onOpenGifts: () -> Unit,
    onOpenPromo: () -> Unit,
    onOpenDocs: () -> Unit,
    onOpenApps: () -> Unit,
    pingMethod: PingMethod,
    onSelectPingMethod: (PingMethod) -> Unit,
    autoConnectMode: String,
    onSelectAutoConnect: (String) -> Unit,
    failover: Boolean,
    onToggleFailover: (Boolean) -> Unit,
    killSwitch: Boolean,
    onToggleKillSwitch: (Boolean) -> Unit,
    onOpenVpnSettings: () -> Unit,
    onOpenShare: () -> Unit,
    onOpenDevices: () -> Unit,
    onOpenSupport: () -> Unit,
    onOpenDiagnostics: () -> Unit,
    onOpenNews: () -> Unit,
    newsUnreadCount: Int = 0,
    supportUnreadCount: Int,
    onCreateAccount: () -> Unit,
    onLinkEmail: () -> Unit,
    onDropSharedSubscription: () -> Unit,
    onLogout: () -> Unit,
    selectedThemeId: String,
    onSelectTheme: (AppPalette) -> Unit,
    winter: Boolean = true,
    onWinterChange: (Boolean) -> Unit = {},
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp),
    ) {
        PulseTitle("Ещё")
        Spacer(Modifier.height(10.dp))
        PulseGroup {
            val identity = user?.email ?: user?.username?.let { "@$it" }
                ?: user?.telegramId?.let { "Telegram ID $it" }
            val name = user?.firstName?.trim()?.takeIf { it.isNotEmpty() }
            Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                val accent = MaterialTheme.colorScheme.primary
                Box(Modifier.size(46.dp).clip(CircleShape).background(accent.copy(alpha = .14f)),
                    contentAlignment = Alignment.Center) {
                    if (guestMode || name == null || !name.first().isLetter()) {
                        Icon(Icons.Outlined.VerifiedUser, null, tint = accent)
                    } else {
                        Text(name.first().uppercase(), fontSize = 21.sp,
                            fontWeight = FontWeight.SemiBold, color = accent)
                    }
                }
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    Text(if (guestMode) "Гостевой доступ" else name ?: "Мой аккаунт",
                        fontSize = 18.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-.4).sp)
                    val hint = if (guestMode) "Подпиской управляет владелец" else identity
                    hint?.let { Text(it, style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant) }
                    if (usingSharedSubscription && !guestMode) Text(
                        "Сейчас подключена чужая подписка. После покупки включится ваша.",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }

            // Почта — для входа без Telegram. Привязать можно, только если её
            // ещё нет; есть, но не подтверждена — напоминаем про письмо.
            if (!guestMode && user != null && user.email == null) {
                RowDivider()
                SettingsRow(
                    icon = Icons.Outlined.Email,
                    title = "Привязать почту",
                    subtitle = "Для входа без Telegram",
                    onClick = onLinkEmail,
                )
            } else if (!guestMode && user?.email != null && user.emailVerified == false) {
                RowDivider()
                SettingsRow(
                    icon = Icons.Outlined.Email,
                    title = "Почта не подтверждена",
                    subtitle = "Перейдите по ссылке из письма на ${user.email}",
                    showChevron = false,
                )
            }

            if (guestMode) {
                RowDivider()
                SettingsRow(
                    icon = Icons.Outlined.ShoppingBag,
                    title = "Своя подписка",
                    subtitle = "Зарегистрируйтесь и купите собственную",
                    onClick = onCreateAccount,
                )
            }
        }

        Spacer(Modifier.height(24.dp))

        PulseSection("Оформление", Modifier.padding(bottom = 12.dp))
        ThemePicker(selectedId = selectedThemeId, onSelect = onSelectTheme)
        Spacer(Modifier.height(10.dp))
        SettingsRow(
            icon = Icons.Outlined.CardGiftcard,
            title = "Новый год",
            subtitle = "Снег и ёлка на главной",
            checked = winter,
            onClick = { onWinterChange(!winter) },
        )
        Spacer(Modifier.height(16.dp))

        // --- Помощь ---
        PulseSection("Помощь", Modifier.padding(bottom = 10.dp))
        PulseGroup {
            // Стоит перед поддержкой намеренно: половина обращений — это то,
            // что человек может выяснить сам за пять секунд.
            SettingsRow(
                icon = Icons.Outlined.Troubleshoot,
                title = "Диагностика",
                subtitle = "Подписка, трафик и сеть",
                onClick = onOpenDiagnostics,
            )

            RowDivider()

            SettingsRow(
                icon = Icons.Outlined.SupportAgent,
                title = "Техподдержка",
                subtitle = if (guestMode) "Написать в Telegram" else null,
                badge = supportUnreadCount,
                onClick = onOpenSupport,
            )

            // Гостю по чужой ссылке новости не показываем: кабинет отдаёт их
            // только аккаунту, и строка вела бы на объяснение, почему пусто.
            if (!guestMode) {
                RowDivider()
                SettingsRow(
                    icon = Icons.Outlined.Campaign,
                    title = "Новости",
                    badge = newsUnreadCount,
                    onClick = onOpenNews,
                )
                RowDivider()
                SettingsRow(
                    icon = Icons.Outlined.Description,
                    title = "Вопросы и документы",
                    onClick = onOpenDocs,
                )
            }
        }

        Spacer(Modifier.height(24.dp))

        // --- Подключение ---
        PulseSection("Подключение", Modifier.padding(bottom = 10.dp))
        PulseGroup {
            SettingsRow(
                icon = Icons.Outlined.Apps,
                title = "Приложения через VPN",
                subtitle = "Какие идут через VPN, а какие в обход",
                onClick = onOpenApps,
            )

            RowDivider()

            var pingOpen by remember { mutableStateOf(false) }
            SettingsRow(
                icon = Icons.Outlined.Troubleshoot,
                title = "Проверка серверов",
                subtitle = pingMethod.title,
                onClick = { pingOpen = true },
            )
            if (pingOpen) {
                AlertDialog(
                    onDismissRequest = { pingOpen = false },
                    title = { Text("Проверка серверов") },
                    text = {
                        Column(Modifier.verticalScroll(rememberScrollState())) {
                            PingMethod.entries.forEach { method ->
                                Row(
                                    modifier = Modifier.fillMaxWidth().clickable {
                                        onSelectPingMethod(method)
                                        pingOpen = false
                                    }.padding(vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    RadioButton(selected = method == pingMethod, onClick = null)
                                    Spacer(Modifier.width(12.dp))
                                    Column {
                                        Text(method.title, style = MaterialTheme.typography.titleSmall)
                                        Text(method.hint, style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                }
                            }
                        }
                    },
                    confirmButton = { TextButton(onClick = { pingOpen = false }) { Text("Закрыть") } },
                )
            }

            RowDivider()

            var autoOpen by remember { mutableStateOf(false) }
            SettingsRow(
                icon = Icons.Outlined.PlayCircle,
                title = "Автоподключение",
                subtitle = autoConnectTitle(autoConnectMode),
                onClick = { autoOpen = true },
            )
            if (autoOpen) {
                AutoConnectDialog(
                    selected = autoConnectMode,
                    onSelect = {
                        onSelectAutoConnect(it)
                        autoOpen = false
                    },
                    onDismiss = { autoOpen = false },
                )
            }

            RowDivider()

            SettingsRow(
                icon = Icons.Outlined.SwapHoriz,
                title = "Запасной сервер при сбое",
                subtitle = if (failover) {
                    "Если выбранный не отвечает, подключимся к ближайшему живому"
                } else {
                    "Подключаемся только к выбранному серверу"
                },
                checked = failover,
                onClick = { onToggleFailover(!failover) },
            )

            RowDivider()

            SettingsRow(
                icon = Icons.Outlined.Shield,
                title = "Блокировать трафик при обрыве",
                subtitle = if (killSwitch) {
                    "Пока туннель поднимается заново, сеть не работает"
                } else {
                    "Сейчас при обрыве трафик идёт напрямую"
                },
                checked = killSwitch,
                onClick = { onToggleKillSwitch(!killSwitch) },
            )

            if (killSwitch) {
                RowDivider()
                SettingsRow(
                    icon = Icons.Outlined.Lock,
                    title = "Запретить сеть без VPN",
                    subtitle = "Системная настройка: постоянный VPN и блокировка " +
                        "соединений без него. Включается только вручную",
                    onClick = onOpenVpnSettings,
                )
            }
        }

        if (!guestMode) {
            Spacer(Modifier.height(24.dp))

            // --- Подписка ---
            PulseSection("Подписка", Modifier.padding(bottom = 10.dp))
            PulseGroup {
                SettingsRow(
                    icon = Icons.Outlined.Devices,
                    title = "Подключённые устройства",
                    subtitle = "Отключите лишние, чтобы освободить лимит",
                    onClick = onOpenDevices,
                )
                RowDivider()
                SettingsRow(
                    icon = Icons.Outlined.QrCode2,
                    title = "Поделиться подпиской",
                    subtitle = "QR-код для близких, без доступа к оплате",
                    onClick = onOpenShare,
                )
                RowDivider()
                SettingsRow(
                    icon = Icons.Outlined.PersonAdd,
                    title = "Пригласить друга",
                    subtitle = "Бонусы с платежей приглашённых и вывод",
                    tint = MaterialTheme.colorScheme.secondary,
                    onClick = onOpenReferral,
                )
                RowDivider()
                SettingsRow(
                    icon = Icons.Outlined.CardGiftcard,
                    title = "Подарки",
                    subtitle = "Подарить подписку или активировать код",
                    tint = MaterialTheme.colorScheme.secondary,
                    onClick = onOpenGifts,
                )
                RowDivider()
                SettingsRow(
                    icon = Icons.Outlined.LocalOffer,
                    title = "Скидки и бонусы",
                    subtitle = "Персональные предложения и уровни лояльности",
                    tint = MaterialTheme.colorScheme.secondary,
                    onClick = onOpenPromo,
                )
            }
        }

        Spacer(Modifier.height(24.dp))

        // --- Выход ---
        PulseGroup {
            if (!guestMode && usingSharedSubscription) {
                SettingsRow(
                    icon = Icons.Outlined.QrCode2,
                    title = "Отключить гостевой доступ",
                    subtitle = "Перестать пользоваться чужой подпиской",
                    showChevron = false,
                    onClick = onDropSharedSubscription,
                )
                RowDivider()
            }
            SettingsRow(
                icon = Icons.AutoMirrored.Outlined.Logout,
                title = if (guestMode) "Отключить гостевой доступ" else "Выйти из аккаунта",
                tint = MaterialTheme.colorScheme.error,
                showChevron = false,
                onClick = onLogout,
            )
        }

        Spacer(Modifier.height(24.dp + com.darkprince.vpn.ui.theme.LocalBottomInset.current))
    }
}

/** Как назвать выбранный режим одной строкой. */
private fun autoConnectTitle(mode: String): String = when (mode) {
    AppPrefs.AUTO_BOOT -> "При включении телефона"
    AppPrefs.AUTO_NETWORK -> "При включении телефона и появлении сети"
    else -> "Выключено"
}

/**
 * Выбор повода для автоподключения.
 *
 * Поводов ровно два, и второй включает первый: «при появлении сети» без
 * подключения после перезагрузки был бы странным набором. Различать домашнюю
 * сеть и чужую мы не умеем — для этого нужно читать имя сети, а его Android
 * отдаёт только вместе с доступом к местоположению. Просить у людей
 * геолокацию ради этого мы не будем, поэтому и не обещаем.
 */
@Composable
private fun AutoConnectDialog(
    selected: String,
    onSelect: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val options = listOf(
        AppPrefs.AUTO_OFF to "Подключаться только вручную",
        AppPrefs.AUTO_BOOT to "После включения телефона",
        AppPrefs.AUTO_NETWORK to "После включения и когда появляется сеть",
    )
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Автоподключение") },
        text = {
            Column {
                options.forEach { (mode, label) ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onSelect(mode) }
                            .padding(vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(selected = selected == mode, onClick = { onSelect(mode) })
                        Spacer(Modifier.width(8.dp))
                        Text(label, style = MaterialTheme.typography.bodyMedium)
                    }
                }
                Spacer(Modifier.height(8.dp))
                Text(
                    "Приложение не будет спрашивать разрешение на VPN само — " +
                        "если оно ещё не выдано, подключитесь один раз вручную.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Закрыть") } },
    )
}


@Composable
private fun RowDivider() {
    HorizontalDivider(Modifier.padding(start = 52.dp), color = ink(.085f))
}

@Composable
private fun SettingsRow(
    icon: ImageVector,
    title: String,
    subtitle: String? = null,
    tint: Color = MaterialTheme.colorScheme.onSurfaceVariant,
    badge: Int = 0,
    showChevron: Boolean = true,
    checked: Boolean? = null,
    onClick: (() -> Unit)? = null,
) {
    val action = when {
        onClick == null -> Modifier
        checked != null -> Modifier.toggleable(checked, role = Role.Switch) { onClick() }
        else -> Modifier.clickable(role = Role.Button, onClick = onClick)
    }
    Row(Modifier.fillMaxWidth().heightIn(min = 54.dp).then(action)
        .padding(horizontal = 15.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(22.dp))
        Spacer(Modifier.width(15.dp))
        Column(Modifier.weight(1f)) {
            Text(title, fontSize = 15.5.sp, lineHeight = 21.sp, letterSpacing = (-.22).sp,
                fontWeight = FontWeight.Medium,
                color = if (tint == MaterialTheme.colorScheme.error) tint else MaterialTheme.colorScheme.onSurface)
            subtitle?.let {
                Text(it, fontSize = 13.sp, lineHeight = 18.sp, modifier = Modifier.padding(top = 2.dp),
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        if (badge > 0) UnreadBadge(badge)
        if (checked != null) {
            Spacer(Modifier.width(8.dp))
            Switch(checked = checked, onCheckedChange = null)
        } else if (showChevron && onClick != null) {
            Spacer(Modifier.width(6.dp))
            AquaIconView(AquaIcon.Chevron, MaterialTheme.colorScheme.onSurfaceVariant, size = 17.dp)
        }
    }
}
