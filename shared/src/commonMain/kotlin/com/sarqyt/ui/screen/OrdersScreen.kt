package com.sarqyt.ui.screen

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.sarqyt.platform.openMap
import com.sarqyt.ui.icons.SqIcons
import coil3.compose.AsyncImage
import androidx.compose.foundation.BorderStroke
import com.sarqyt.platform.QrCodeImage
import com.sarqyt.platform.qrScannerAvailable
import com.sarqyt.ui.i18n.t
import com.sarqyt.ui.theme.*
import com.sarqyt.model.Order
import com.sarqyt.model.OrderStatus
import com.sarqyt.model.Review

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun OrdersScreen(
    orders: List<Order>,
    onCancelOrder: (String) -> Unit = {},
    /**
     * Гость сам закрывает заказ, отсканировав QR заведения. Второй путь
     * выдачи наравне с кодом: за прилавком очередь, и телефон сотрудника
     * бывает занят — тогда камеру достаёт гость.
     */
    onScanPickupQr: () -> Unit = {},
    onRefresh: () -> Unit = {},
    ticketToOpen: String? = null,
    onTicketOpened: () -> Unit = {},
    /**
     * Приложение открыто без входа. Вкладка при этом открывается как обычно
     * и объясняет, что здесь появится, — вход предлагается кнопкой, а не
     * выталкиванием с вкладки: заказы у гостя не спрятаны, их просто ещё нет.
     */
    isGuest: Boolean = false,
    onSignIn: () -> Unit = {},
    /**
     * Свои отзывы по номеру заказа. Приходят с сервера: отзыв могли
     * написать с другого устройства, и «Оценить» на нём — обещание,
     * которое сервер не выполнит.
     */
    reviewsByOrder: Map<String, Review> = emptyMap(),
    onReview: (Order) -> Unit = {},
    modifier: Modifier = Modifier,
) {
    // Статус меняет заведение при выдаче, поэтому список подтягиваем
    // при каждом открытии вкладки. Гостю обновлять нечего.
    LaunchedEffect(isGuest) { if (!isGuest) onRefresh() }

    val isDark = LocalDarkTheme.current
    val onBg = if (isDark) DarkText else SlateText
    val muted = if (isDark) DarkTextMuted else SlateTextMuted
    val subtle = if (isDark) DarkTextLight else SlateTextLight

    var ticketOrderId by remember { mutableStateOf<String?>(null) }

    // После подтверждения оплаты открываем именно созданный билет. Если
    // список ещё перечитывается с сервера, ждём появления заказа вместо
    // того, чтобы погасить событие слишком рано.
    LaunchedEffect(ticketToOpen, orders) {
        val id = ticketToOpen ?: return@LaunchedEffect
        if (orders.any { it.id == id }) {
            ticketOrderId = id
            onTicketOpened()
        }
    }

    // Билет всегда показывает актуальный статус заказа из state
    val currentTicket = ticketOrderId?.let { id -> orders.find { it.id == id } }

    val activeOrders = orders.filter { it.status == OrderStatus.ACTIVE }
    val pastOrders = orders.filter { it.status != OrderStatus.ACTIVE }

    // Без своей заливки: под вкладкой лежит общий фон приложения.
    Column(
        modifier = Modifier
            .then(modifier)
            .fillMaxSize()
            .padding(horizontal = 20.dp)
    ) {
        Text(
            text = t("Мои спасения", "Менің құтқаруларым", "My rescues"),
            fontWeight = FontWeight.ExtraBold,
            fontSize = 30.sp,
            color = onBg,
            modifier = Modifier.padding(top = 16.dp, bottom = 20.dp)
        )

        if (isGuest) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.padding(bottom = 80.dp),
                ) {
                    Icon(
                        SqIcons.ConfirmationNumber,
                        contentDescription = null,
                        tint = subtle,
                        modifier = Modifier.size(64.dp),
                    )
                    Spacer(Modifier.height(14.dp))
                    Text(
                        t("Здесь будут ваши билеты", "Мұнда билеттеріңіз болады", "Your tickets will be here"),
                        color = onBg,
                        fontSize = 19.sp,
                        fontWeight = FontWeight.ExtraBold,
                        textAlign = TextAlign.Center,
                    )
                    Spacer(Modifier.height(8.dp))
                    Text(
                        t(
                            "Заказы и коды выдачи привязаны к аккаунту. Витрину и карту можно смотреть и без него.",
                            "Тапсырыстар мен беру кодтары аккаунтқа байланысты. Витрина мен картаны онсыз да қарауға болады.",
                            "Orders and pickup codes belong to your account. The storefront and map stay open without one.",
                        ),
                        color = muted,
                        fontSize = 14.sp,
                        lineHeight = 20.sp,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.widthIn(max = 320.dp),
                    )
                    Spacer(Modifier.height(22.dp))
                    Button(
                        onClick = onSignIn,
                        colors = ButtonDefaults.buttonColors(containerColor = SarqytGreen),
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier.widthIn(max = 320.dp).fillMaxWidth().height(52.dp),
                    ) {
                        Text(
                            t("Войти", "Кіру", "Sign in"),
                            color = Color.White,
                            fontWeight = FontWeight.Bold,
                            fontSize = 15.sp,
                        )
                    }
                }
            }
        } else if (orders.isEmpty()) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(
                        SqIcons.ConfirmationNumber,
                        contentDescription = null,
                        tint = subtle,
                        modifier = Modifier.size(64.dp)
                    )
                    Spacer(Modifier.height(12.dp))
                    Text(t("У вас пока нет активных заказов.", "Әзірге белсенді тапсырыс жоқ.", "No active orders yet."), color = muted, fontWeight = FontWeight.Medium)
                }
            }
        } else {
            LazyColumn(
                verticalArrangement = Arrangement.spacedBy(16.dp),
                contentPadding = PaddingValues(bottom = 100.dp)
            ) {
                items(activeOrders, key = { it.id }) { order ->
                    OrderCard(order, isDark, onOpenTicket = { ticketOrderId = order.id })
                }
                if (pastOrders.isNotEmpty()) {
                    item(key = "past-header") {
                        Text(
                            t("ПРОШЛЫЕ ЗАКАЗЫ", "ӨТКЕН ТАПСЫРЫСТАР", "PAST ORDERS"),
                            color = subtle,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 1.sp,
                            modifier = Modifier.padding(top = 8.dp)
                        )
                    }
                    items(pastOrders, key = { it.id }) { order ->
                        OrderCard(
                            order,
                            isDark,
                            onOpenTicket = { ticketOrderId = order.id },
                            myReview = reviewsByOrder[order.id],
                            onReview = { onReview(order) },
                        )
                    }
                }
            }
        }
    }

    // Полноэкранный билет с QR
    currentTicket?.let { order ->
        TicketDialog(
            order = order,
            isDark = isDark,
            onDismiss = { ticketOrderId = null },
            onCancelOrder = onCancelOrder,
            onScanPickupQr = onScanPickupQr,
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun OrderCard(
    order: Order,
    isDark: Boolean,
    onOpenTicket: () -> Unit,
    /** Свой отзыв за этот заказ, если он уже написан. */
    myReview: Review? = null,
    onReview: () -> Unit = {},
) {
    val surface = if (isDark) DarkCard else SlateCard
    val onSurface = if (isDark) DarkText else SlateText
    val muted = if (isDark) DarkTextMuted else SlateTextMuted
    val subtle = if (isDark) DarkTextLight else SlateTextLight
    val border = if (isDark) DarkBorder else SlateBorder
    val inputBg = if (isDark) DarkSurfaceAlt else SlateBackground

    val isPast = order.status != OrderStatus.ACTIVE

    Card(
        onClick = onOpenTicket,
        modifier = Modifier
            .fillMaxWidth()
            .alpha(if (isPast) 0.7f else 1f),
        shape = RoundedCornerShape(24.dp),
        colors = CardDefaults.cardColors(containerColor = surface),
        elevation = CardDefaults.cardElevation(defaultElevation = if (isPast) 0.dp else 1.dp)
    ) {
        Column(modifier = Modifier.padding(20.dp)) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 16.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = t("Заказ ${order.id}", "Тапсырыс ${order.id}", "Order ${order.id}"),
                            color = subtle,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 1.sp
                        )
                        StatusBadge(order.status, isDark, compact = true)
                    }
                    Text(
                        text = order.listing.name,
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = 20.sp,
                        color = onSurface,
                        textDecoration = if (order.status == OrderStatus.CANCELLED) TextDecoration.LineThrough else TextDecoration.None
                    )
                }
                Box(modifier = Modifier.size(48.dp).clip(RoundedCornerShape(12.dp))) {
                    AsyncImage(
                        model = order.listing.imageUrl,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                }
            }

            HorizontalDivider(color = border)

            if (!isPast) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(Color(0xFFDC2626).copy(alpha = if (isDark) 0.2f else 0.1f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(SqIcons.AccessTime, contentDescription = null, tint = Color(0xFFDC2626), modifier = Modifier.size(20.dp))
                    }
                    Column {
                        Text(t("Заберите сегодня в интервале:", "Бүгін мына аралықта алыңыз:", "Pick up today between:"), color = subtle, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                        Text(order.listing.pickupTime, fontWeight = FontWeight.Bold, fontSize = 18.sp, color = onSurface)
                    }
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(inputBg)
                        .border(1.dp, border, RoundedCornerShape(16.dp))
                        .clickable(onClick = onOpenTicket)
                        .padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    Icon(
                        SqIcons.QrCode2,
                        contentDescription = "QR код",
                        tint = onSurface,
                        modifier = Modifier.size(48.dp)
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(t("Покажите QR на кассе", "Кассада QR-ды көрсетіңіз", "Show the QR at the till"), color = muted, fontSize = 12.sp)
                        Spacer(Modifier.height(6.dp))
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(if (isDark) SarqytGreenDarker else SarqytGreenExtraLight),
                            contentAlignment = Alignment.Center
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                            ) {
                                Text(
                                    t("Открыть билет", "Билетті ашу", "Open ticket"),
                                    color = sarqytAccent(),
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 13.sp
                                )
                                Icon(
                                    SqIcons.ArrowForward,
                                    contentDescription = null,
                                    tint = sarqytAccent(),
                                    modifier = Modifier.size(14.dp)
                                )
                            }
                        }
                    }
                }
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(order.date, color = subtle, fontSize = 12.sp)
                    Text(
                        when (order.status) {
                            OrderStatus.PICKED_UP -> t("Пакет получен", "Бокс алынды", "Box picked up")
                            OrderStatus.CANCELLED -> t("Заказ отменён", "Тапсырыс тоқтатылды", "Order cancelled")
                            else -> ""
                        },
                        color = muted, fontSize = 12.sp, fontWeight = FontWeight.Medium
                    )
                }

                // Оценить можно то, что заведение закрыло: выданный бокс
                // и несостоявшуюся выдачу. Отменённый заказ — событие,
                // которого не было, оценивать в нём нечего.
                val reviewable = order.status == OrderStatus.PICKED_UP || order.status == OrderStatus.NO_SHOW
                if (reviewable && myReview != null) {
                    // Свою оценку показываем на месте кнопки: иначе
                    // человек не знает, дошла ли она, и ставит ещё раз.
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            t("Ваша оценка", "Сіздің бағаңыз", "Your rating"),
                            color = subtle,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium,
                        )
                        StarRow(myReview.rating, size = 14.dp, inactiveColor = subtle)
                    }
                } else if (reviewable) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 12.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(if (isDark) SarqytGreenDarker.copy(alpha = 0.4f) else SarqytGreenExtraLight)
                            .clickable(onClick = onReview)
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(
                            SqIcons.StarBorder,
                            contentDescription = null,
                            tint = sarqytAccent(),
                            modifier = Modifier.size(18.dp),
                        )
                        Text(
                            t("Оценить заведение", "Орынды бағалау", "Rate this place"),
                            color = sarqytAccent(),
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.weight(1f),
                        )
                        Icon(
                            SqIcons.ChevronRight,
                            contentDescription = null,
                            tint = sarqytAccent(),
                            modifier = Modifier.size(16.dp),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun StatusBadge(status: OrderStatus, isDark: Boolean, compact: Boolean = false) {
    val (label, fg, bgColor) = when (status) {
        OrderStatus.ACTIVE -> Triple(
            t("АКТИВЕН", "БЕЛСЕНДІ", "ACTIVE"),
            sarqytAccent(),
            if (isDark) SarqytGreenDarker.copy(alpha = 0.5f) else SarqytGreenExtraLight
        )
        OrderStatus.PICKED_UP -> Triple(
            t("ПОЛУЧЕН", "АЛЫНДЫ", "PICKED UP"),
            if (isDark) Color(0xFF93C5FD) else Color(0xFF2563EB),
            if (isDark) Color(0xFF1E3A8A).copy(alpha = 0.4f) else Color(0xFFDBEAFE)
        )
        OrderStatus.NO_SHOW -> Triple(
            t("НЕ ЗАБРАЛИ", "АЛЫНБАДЫ", "NOT COLLECTED"),
            if (isDark) Color(0xFFFCD34D) else Color(0xFFB45309),
            if (isDark) Color(0xFF78350F).copy(alpha = 0.45f) else Color(0xFFFEF3C7)
        )
        OrderStatus.CANCELLED -> Triple(
            t("ОТМЕНЁН", "ТОҚТАТЫЛДЫ", "CANCELLED"),
            if (isDark) DarkTextMuted else SlateTextMuted,
            if (isDark) DarkBorder.copy(alpha = 0.5f) else Color(0xFFF1F5F9)
        )
    }
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .background(bgColor)
            .padding(horizontal = if (compact) 6.dp else 10.dp, vertical = if (compact) 2.dp else 4.dp)
    ) {
        Text(label, color = fg, fontSize = if (compact) 9.sp else 11.sp, fontWeight = FontWeight.Black, letterSpacing = 0.5.sp)
    }
}

/**
 * Полноэкранный билет: QR-код по order id + человекочитаемый код (как посадочный талон).
 * Статусы: ACTIVE — обычный вид; PICKED_UP — зелёная галка; CANCELLED — серый, текст перечёркнут.
 */
@Composable
private fun TicketDialog(
    order: Order,
    isDark: Boolean,
    onDismiss: () -> Unit,
    onCancelOrder: (String) -> Unit,
    onScanPickupQr: () -> Unit = {},
) {
    val surface = if (isDark) DarkCard else SlateCard
    val onSurface = if (isDark) DarkText else SlateText
    val muted = if (isDark) DarkTextMuted else SlateTextMuted
    val subtle = if (isDark) DarkTextLight else SlateTextLight
    val border = if (isDark) DarkBorder else SlateBorder

    val isCancelled = order.status == OrderStatus.CANCELLED
    val isPickedUp = order.status == OrderStatus.PICKED_UP

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(if (isDark) DarkBackground else SlateBackground)
                .statusBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(vertical = 16.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(t("Билет", "Билет", "Ticket"), fontWeight = FontWeight.ExtraBold, fontSize = 24.sp, color = onSurface)
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .clip(CircleShape)
                        .background(surface)
                        .clickable(onClick = onDismiss),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(SqIcons.Close, contentDescription = t("Закрыть", "Жабу", "Close"), tint = muted, modifier = Modifier.size(18.dp))
                }
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(28.dp))
                    .background(surface)
                    .border(1.dp, border, RoundedCornerShape(28.dp))
                    .padding(24.dp)
                    .alpha(if (isCancelled) 0.6f else 1f),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                StatusBadge(order.status, isDark)
                Spacer(Modifier.height(16.dp))

                Text(
                    order.listing.name,
                    fontWeight = FontWeight.ExtraBold,
                    fontSize = 22.sp,
                    color = onSurface,
                    textAlign = TextAlign.Center,
                    textDecoration = if (isCancelled) TextDecoration.LineThrough else TextDecoration.None
                )
                // Тот же адрес-ссылка, что и в карточке бокса: билет открывают
                // по дороге за заказом, и «куда идти» здесь нужнее всего.
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(12.dp))
                        .clickable { openMap(order.listing.lat, order.listing.lng, order.listing.name) }
                        .padding(horizontal = 8.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Icon(
                        SqIcons.LocationOn,
                        contentDescription = null,
                        tint = sarqytAccent(),
                        modifier = Modifier.size(14.dp),
                    )
                    Text(
                        order.listing.address,
                        color = sarqytAccent(),
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        textAlign = TextAlign.Center,
                    )
                }
                Spacer(Modifier.height(20.dp))

                // QR: белая подложка всегда — сканеру нужен контраст
                Box(
                    modifier = Modifier
                        .size(220.dp)
                        .clip(RoundedCornerShape(20.dp))
                        .background(Color.White)
                        .padding(16.dp),
                    contentAlignment = Alignment.Center
                ) {
                    when {
                        isPickedUp -> Icon(
                            SqIcons.CheckCircle,
                            contentDescription = t("Пакет получен", "Бокс алынды", "Box picked up"),
                            tint = SarqytGreen,
                            modifier = Modifier.size(96.dp)
                        )
                        isCancelled -> Icon(
                            SqIcons.Cancel,
                            contentDescription = t("Заказ отменён", "Тапсырыс тоқтатылды", "Order cancelled"),
                            tint = Color(0xFF94A3B8),
                            modifier = Modifier.size(96.dp)
                        )
                        else -> OrderQrCode(order = order, modifier = Modifier.fillMaxSize())
                    }
                }

                Spacer(Modifier.height(16.dp))

                // Человекочитаемый код — если сканер не сработал
                Text(t("КОД ЗАКАЗА", "ТАПСЫРЫС КОДЫ", "ORDER CODE"), color = subtle, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 2.sp)
                Text(
                    order.id,
                    color = if (isCancelled) subtle else sarqytAccent(),
                    fontSize = 32.sp,
                    fontWeight = FontWeight.Black,
                    letterSpacing = 3.sp,
                    textDecoration = if (isCancelled) TextDecoration.LineThrough else TextDecoration.None
                )

                Spacer(Modifier.height(16.dp))
                HorizontalDivider(color = border)
                Spacer(Modifier.height(16.dp))

                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Column {
                        Text(t("ВРЕМЯ ЗАБОРА", "АЛУ УАҚЫТЫ", "PICKUP TIME"), color = subtle, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
                        Text(order.listing.pickupTime, color = onSurface, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                    }
                    Column(horizontalAlignment = Alignment.End) {
                        Text(t("ДАТА", "КҮНІ", "DATE"), color = subtle, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
                        Text(order.date, color = onSurface, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                    }
                }
            }

            Spacer(Modifier.height(16.dp))

            when (order.status) {
                OrderStatus.ACTIVE -> {
                    Text(
                        t(
                            "Покажите QR-код или назовите код заказа сотруднику заведения",
                            "QR-кодты көрсетіңіз немесе тапсырыс кодын мекеме қызметкеріне айтыңыз",
                            "Show the QR code or tell the order code to the staff",
                        ),
                        color = muted, fontSize = 13.sp, textAlign = TextAlign.Center, lineHeight = 18.sp
                    )
                    Spacer(Modifier.height(16.dp))
                    // Кнопки «получено» здесь больше нет: заказ закрывает
                    // заведение, вводя этот код у себя в кабинете. Иначе любой
                    // мог бы отметить бокс полученным, не приходя за ним.
                    if (order.pickupCode.isNotBlank()) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(16.dp))
                                .background(if (isDark) SarqytGreenDarker.copy(alpha = 0.4f) else SarqytGreenExtraLight)
                                .padding(vertical = 14.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Text(
                                    t("КОД ВЫДАЧИ", "БЕРУ КОДЫ", "PICKUP CODE"),
                                    color = sarqytAccent(),
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold,
                                    letterSpacing = 1.5.sp
                                )
                                Spacer(Modifier.height(4.dp))
                                Text(
                                    order.pickupCode,
                                    color = sarqytAccent(),
                                    fontSize = 30.sp,
                                    fontWeight = FontWeight.Black,
                                    letterSpacing = 8.sp
                                )
                            }
                        }
                    }
                    if (qrScannerAvailable()) {
                        Spacer(Modifier.height(12.dp))
                        // Второй путь выдачи: у заведения на стойке висит свой
                        // QR, и гость закрывает заказ сам. Раньше этот QR
                        // рисовался в кабинете, а отсканировать его в
                        // приложении было нечем.
                        OutlinedButton(
                            onClick = {
                                onDismiss()
                                onScanPickupQr()
                            },
                            modifier = Modifier.fillMaxWidth().height(50.dp),
                            shape = RoundedCornerShape(16.dp),
                            border = BorderStroke(1.dp, border),
                        ) {
                            Icon(SqIcons.QrCode2, contentDescription = null, tint = sarqytAccent(), modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(
                                t("Отсканировать QR заведения", "Мекеменің QR-ын сканерлеу", "Scan the venue QR"),
                                color = sarqytAccent(),
                                fontWeight = FontWeight.Bold,
                                fontSize = 14.sp,
                            )
                        }
                    }
                    TextButton(
                        onClick = { onCancelOrder(order.id) },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(t("Отменить заказ", "Тапсырыстан бас тарту", "Cancel order"), color = Color(0xFFEF4444), fontWeight = FontWeight.Bold, fontSize = 14.sp)
                    }
                }
                OrderStatus.PICKED_UP -> Text(
                    t(
                        "Пакет получен — спасибо, что спасаете еду!",
                        "Бокс алынды — тағамды құтқарғаныңыз үшін рақмет!",
                        "Box picked up — thank you for saving food!",
                    ),
                    color = muted, fontSize = 13.sp, textAlign = TextAlign.Center
                )
                OrderStatus.NO_SHOW -> Text(
                    t(
                        "Заказ не забрали до конца окна выдачи. Деньги остаются заведению — еда была собрана.",
                        "Тапсырыс беру уақыты аяқталғанша алынбады. Ақша мекемеде қалады — тағам жиналған болатын.",
                        "The order was not collected before the window closed. The money stays with the venue — the food was packed.",
                    ),
                    color = muted, fontSize = 13.sp, textAlign = TextAlign.Center, lineHeight = 18.sp
                )
                OrderStatus.CANCELLED -> Text(
                    t(
                        "Заказ отменён. Деньги вернутся в течение 3 рабочих дней.",
                        "Тапсырыс тоқтатылды. Ақша 3 жұмыс күні ішінде қайтарылады.",
                        "Order cancelled. The money comes back within 3 business days.",
                    ),
                    color = muted, fontSize = 13.sp, textAlign = TextAlign.Center
                )
            }

            Spacer(Modifier.navigationBarsPadding().height(24.dp))
        }
    }
}

/**
 * Настоящий QR заказа. Payload читается любым сканером и содержит код заказа и заведение —
 * на стороне заведения достаточно телефона, отдельное приложение-сканер не нужно.
 * Само рисование зависит от платформы: zxing на Android, CoreImage на iOS.
 */
@Composable
private fun OrderQrCode(order: Order, modifier: Modifier = Modifier) {
    QrCodeImage(payload = "SARQYT:${order.id};${order.listing.name}", modifier = modifier)
}
