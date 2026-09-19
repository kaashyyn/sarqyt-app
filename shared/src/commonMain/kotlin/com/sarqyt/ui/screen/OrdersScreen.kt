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
import androidx.compose.ui.draw.shadow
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
import com.sarqyt.platform.nowEpochSeconds
import com.sarqyt.platform.openMap
import com.sarqyt.ui.icons.SqIcons
import coil3.compose.AsyncImage
import androidx.compose.foundation.BorderStroke
import com.sarqyt.platform.QrCodeImage
import com.sarqyt.platform.qrScannerAvailable
import com.sarqyt.ui.i18n.boxTitle
import com.sarqyt.ui.i18n.pickupLabel
import com.sarqyt.viewmodel.CartLine
import com.sarqyt.ui.i18n.t
import com.sarqyt.ui.theme.*
import com.sarqyt.model.Order
import com.sarqyt.model.OrderStatus
import com.sarqyt.model.Review

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun OrdersScreen(
    orders: List<Order>,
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
    onBrowse: () -> Unit = {},
    onSupport: () -> Unit = {},
    onCart: () -> Unit = {},
    cartCount: Int = 0,
    onRepeat: (Order) -> Unit = {},
    /** Что лежит в корзине — показывается под текущим заказом, как в макете. */
    cart: List<CartLine> = emptyList(),
    modifier: Modifier = Modifier,
) {
    // Статус меняет заведение при выдаче, поэтому список подтягиваем
    // при каждом открытии вкладки. Гостю обновлять нечего.
    LaunchedEffect(isGuest) { if (!isGuest) onRefresh() }

    val isDark = LocalDarkTheme.current
    val onBg = if (isDark) DarkText else SlateText
    val muted = if (isDark) DarkTextMuted else SlateTextMuted
    val subtle = if (isDark) DarkTextLight else SlateTextLight

    var showHistory by remember { mutableStateOf(false) }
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

    val activeOrders = remember(orders) { orders.filter { it.status == OrderStatus.ACTIVE } }
    val pastOrders = remember(orders) { orders.filter { it.status != OrderStatus.ACTIVE } }

    val border = if (isDark) DarkBorder else SlateBorder
    val sectionColor = if (isDark) DarkTextMuted else Color(0xFF64748B)

    // Без своей заливки: под вкладкой лежит общий фон приложения.
    Column(
        modifier = Modifier
            .then(modifier)
            .fillMaxSize()
            .padding(horizontal = 16.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(top = 16.dp, bottom = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = t("Мои заказы", "Менің тапсырыстарым", "My orders"),
                fontWeight = FontWeight.ExtraBold,
                fontSize = 22.sp,
                color = onBg,
                modifier = Modifier.weight(1f),
            )
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .background(if (isDark) DarkCard else SlateCard)
                    .border(1.dp, border, RoundedCornerShape(50))
                    .clickable(onClick = onSupport)
                    .padding(horizontal = 14.dp, vertical = 8.dp),
            ) {
                Text(t("Поддержка", "Қолдау", "Support"), color = muted, fontSize = 13.sp, fontWeight = FontWeight.Bold)
            }
        }

        OrdersTabSwitcher(
            showHistory = showHistory,
            activeCount = activeOrders.size,
            isDark = isDark,
            onSelect = { showHistory = it },
        )
        Spacer(Modifier.height(12.dp))

        if (showHistory && pastOrders.isEmpty()) {
            OrdersEmptyState(
                icon = SqIcons.BagOutline,
                title = t("У вас пока нет заказов", "Әзірге тапсырыс жоқ", "No orders yet"),
                body = t(
                    "Здесь будут отображаться ваши прошлые заказы",
                    "Мұнда өткен тапсырыстарыңыз көрсетіледі",
                    "Your past orders will appear here",
                ),
                action = t("Перейти в каталог", "Каталогқа өту", "Browse boxes"),
                onAction = onBrowse,
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            LazyColumn(
                verticalArrangement = Arrangement.spacedBy(12.dp),
                contentPadding = PaddingValues(bottom = 24.dp),
            ) {
                if (!showHistory) {
                    item(key = "current-header") {
                        OrdersSectionLabel(t("ТЕКУЩИЙ ЗАКАЗ", "АҒЫМДАҒЫ ТАПСЫРЫС", "CURRENT ORDER"), sectionColor)
                    }
                    if (activeOrders.isEmpty()) {
                        item(key = "no-active") {
                            OrdersEmptyState(
                                icon = SqIcons.OrderBox,
                                title = t("У вас пока нет заказов", "Әзірге тапсырыс жоқ", "No orders yet"),
                                body = t("Ваши заказы появятся здесь", "Тапсырыстарыңыз осында пайда болады", "Your orders will appear here"),
                                modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp),
                                tile = true,
                            )
                        }
                    }
                    items(activeOrders, key = { it.id }) { order ->
                        CurrentOrderCard(order, isDark, onOpenTicket = { ticketOrderId = order.id })
                    }
                    item(key = "cart-header") {
                        OrdersSectionLabel(t("КОРЗИНА", "СЕБЕТ", "CART"), sectionColor, Modifier.padding(top = 8.dp))
                    }
                    if (cart.isEmpty()) {
                        item(key = "cart-empty") {
                            OrdersEmptyState(
                                icon = SqIcons.EmptyCart,
                                title = t("Ваша корзина пуста", "Себетіңіз бос", "Your cart is empty"),
                                body = t("Добавьте боксы из заведений", "Мекемелерден бокс қосыңыз", "Add boxes from venues"),
                                action = t("Перейти к заведениям", "Мекемелерге өту", "Go to venues"),
                                onAction = onBrowse,
                                modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                            )
                        }
                    }
                    items(cart, key = { "cart-${it.listing.id}" }) { line ->
                        CompactOrderRow(
                            listing = line.listing,
                            corner = if (line.qty > 1) "× ${line.qty}" else "",
                            price = line.listing.totalPrice * line.qty,
                            oldPrice = line.listing.oldPrice * line.qty,
                            action = t("Продолжить", "Жалғастыру", "Continue"),
                            isDark = isDark,
                            onClick = onCart,
                            onAction = onCart,
                        )
                    }
                } else {
                    item(key = "past-header") {
                        OrdersSectionLabel(t("ИСТОРИЯ ЗАКАЗОВ", "ТАПСЫРЫСТАР ТАРИХЫ", "ORDER HISTORY"), sectionColor)
                    }
                    items(pastOrders, key = { it.id }) { order ->
                        CompactOrderRow(
                            listing = order.listing,
                            corner = order.date,
                            price = order.pricePaid,
                            oldPrice = order.listing.oldPrice,
                            action = t("Повторить", "Қайталау", "Order again"),
                            isDark = isDark,
                            onClick = { ticketOrderId = order.id },
                            onAction = { onRepeat(order) },
                            status = order.status,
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
            onScanPickupQr = onScanPickupQr,
            onSupport = onSupport,
        )
    }
}

@Composable
private fun OrdersSectionLabel(text: String, color: Color, modifier: Modifier = Modifier) {
    Text(
        text,
        color = color,
        fontSize = 14.sp,
        fontWeight = FontWeight.ExtraBold,
        letterSpacing = 0.5.sp,
        modifier = modifier,
    )
}

/** Серая дорожка с белым бегунком — как в макете, а не два отдельных чипа. */
@Composable
private fun OrdersTabSwitcher(
    showHistory: Boolean,
    activeCount: Int,
    isDark: Boolean,
    onSelect: (Boolean) -> Unit,
) {
    val track = if (isDark) DarkSurfaceAlt else Color(0xFFE2E8F0)
    val thumb = if (isDark) DarkCard else SlateCard
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(track)
            .padding(4.dp),
    ) {
        listOf(
            false to if (activeCount > 0) t("Активные ($activeCount)", "Белсенді ($activeCount)", "Active ($activeCount)") else t("Активные", "Белсенді", "Active"),
            true to t("История", "Тарих", "History"),
        ).forEach { (history, label) ->
            val selected = history == showHistory
            Box(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(10.dp))
                    .background(if (selected) thumb else Color.Transparent)
                    .clickable { onSelect(history) }
                    .padding(vertical = 6.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    label,
                    color = if (selected) (if (isDark) DarkText else SlateText) else (if (isDark) DarkTextMuted else SlateTextMuted),
                    fontWeight = FontWeight.Bold,
                    fontSize = 13.sp,
                )
            }
        }
    }
}

/**
 * Пустое состояние из макета.
 *
 * [tile] — мятная скруглённая плитка с контурной иконкой: «нет текущего
 * заказа» внутри вкладки, где ниже ещё корзина. Без плитки — большой мятный
 * круг с белым кругом и мягкой тенью: самостоятельный пустой экран.
 */
@Composable
private fun OrdersEmptyState(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    body: String,
    modifier: Modifier = Modifier,
    action: String? = null,
    onAction: () -> Unit = {},
    tile: Boolean = false,
) {
    val isDark = LocalDarkTheme.current
    val mint = if (isDark) DarkSurfaceAlt else Color(0xFFE8F4F1)
    Box(modifier, contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(horizontal = 8.dp)) {
            if (tile) {
                Box(
                    Modifier.size(96.dp).clip(RoundedCornerShape(24.dp)).background(mint),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(icon, contentDescription = null, tint = sarqytAccent(), modifier = Modifier.size(40.dp))
                }
                Spacer(Modifier.height(24.dp))
            } else {
                Box(
                    Modifier.size(160.dp).clip(CircleShape).background(mint),
                    contentAlignment = Alignment.Center,
                ) {
                    Box(
                        Modifier
                            .size(110.dp)
                            .shadow(12.dp, CircleShape, ambientColor = Color(0x14064E3B), spotColor = Color(0x1F064E3B))
                            .clip(CircleShape)
                            .background(if (isDark) DarkCard else SlateCard),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(icon, contentDescription = null, tint = sarqytAccent(), modifier = Modifier.size(44.dp))
                    }
                }
                Spacer(Modifier.height(20.dp))
            }
            Text(
                title,
                color = if (isDark) DarkText else SlateText,
                fontSize = if (tile) 24.sp else 20.sp,
                fontWeight = FontWeight.ExtraBold,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(6.dp))
            Text(body, color = if (isDark) DarkTextMuted else SlateTextMuted, fontSize = 14.sp, lineHeight = 20.sp, textAlign = TextAlign.Center, modifier = Modifier.widthIn(max = 320.dp))
            if (action != null) {
                Spacer(Modifier.height(20.dp))
                Button(
                    onClick = onAction,
                    colors = ButtonDefaults.buttonColors(containerColor = SarqytGreenDark),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth().height(52.dp),
                ) {
                    Text(action, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                }
            }
        }
    }
}

private val ClockTime = Regex("""\b([01]?\d|2[0-3]):([0-5]\d)\b""")

/**
 * «Заберите заказ сегодня до 21:00»: конец окна — последнее время в строке
 * выдачи, день — то, что стоит перед запятой («Завтра, 20:00 – 21:00»).
 * Строку без времени показываем как есть, не придумывая срок.
 */
@Composable
private fun pickupDeadline(order: Order, waiting: Boolean): Pair<String, String>? {
    val label = order.listing.pickupLabel()
    val times = ClockTime.findAll(label).map { it.value }.toList()
    val end = times.lastOrNull() ?: return null
    val start = times.firstOrNull() ?: end
    val day = label.substringBefore(',', "").trim().lowercase()
        .ifBlank { t("сегодня", "бүгін", "today") }
    return if (waiting) {
        t("Выдача начнётся $day в ", "Беру $day сағат ", "Pickup starts $day at ") to
            (start + t("", " басталады", ""))
    } else {
        t("Заберите заказ $day до ", "Тапсырысты $day сағат ", "Pick up $day by ") to
            (end + t("", " дейін алыңыз", ""))
    }
}

/**
 * Где заказ во времени: окно ещё не открылось или уже можно забирать.
 * Сервер без [com.sarqyt.model.Listing.startsAt] — считаем окно открытым.
 */
private fun pickupWaiting(order: Order, now: Long): Boolean =
    order.listing.startsAt > 0 && now < order.listing.startsAt

/** Какая доля окна выдачи уже прошла — для последнего шага полосы. */
private fun windowProgress(order: Order, now: Long): Float {
    val start = order.listing.startsAt
    val end = order.listing.expiresAt
    if (start <= 0 || end <= start) return 0.4f
    return ((now - start).toFloat() / (end - start)).coerceIn(0.1f, 1f)
}

/** Часы на экране заказа: раз в полминуты, минуты точнее не нужны. */
@Composable
private fun rememberNowSeconds(key: Any): Long {
    var now by remember { mutableStateOf(nowEpochSeconds()) }
    LaunchedEffect(key) {
        while (true) {
            kotlinx.coroutines.delay(30_000)
            now = nowEpochSeconds()
        }
    }
    return now
}

@Composable
private fun CurrentOrderCard(
    order: Order,
    isDark: Boolean,
    onOpenTicket: () -> Unit,
) {
    val surface = if (isDark) DarkCard else SlateCard
    val onSurface = if (isDark) DarkText else SlateText
    val muted = if (isDark) DarkTextMuted else SlateTextMuted
    val border = if (isDark) DarkBorder else SlateBorder
    val accent = sarqytAccent()
    val inner = if (isDark) DarkSurfaceAlt else Color(0xFFF6F7F5)
    val now = rememberNowSeconds(order.id)
    val waiting = pickupWaiting(order, now)
    val startClock = ClockTime.find(order.listing.pickupLabel())?.value

    Card(
        onClick = onOpenTicket,
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(24.dp),
        colors = CardDefaults.cardColors(containerColor = surface),
        border = BorderStroke(1.dp, border),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
    ) {
        Column(Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                AsyncImage(
                    model = order.listing.imageUrl,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.size(44.dp).clip(RoundedCornerShape(12.dp)),
                )
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(order.listing.name, color = onSurface, fontWeight = FontWeight.ExtraBold, fontSize = 17.sp, maxLines = 1)
                    Text(order.listing.boxTitle(), color = muted, fontSize = 13.sp, maxLines = 1)
                }
                Spacer(Modifier.width(8.dp))
                // До окна — «Выдача с 20:00», в окне — «Можно забирать»:
                // человек видит, пора ли выходить, не считая время сам.
                Box(
                    Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(
                            if (waiting) (if (isDark) DarkSurfaceAlt else Color(0xFFF1F5F9))
                            else if (isDark) SarqytGreenDarker.copy(alpha = 0.5f) else SarqytGreenExtraLight,
                        )
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                ) {
                    Text(
                        if (waiting) t("Выдача с ${startClock.orEmpty()}", "${startClock.orEmpty()} бастап", "From ${startClock.orEmpty()}")
                        else t("Можно забирать", "Алуға болады", "Ready to pick up"),
                        color = if (waiting) muted else accent,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.ExtraBold,
                    )
                }
            }

            // Четыре шага: оплачен, ждём окна, окно открыто, получен. До окна
            // заполнены два, в окне — три и доля прошедшего времени.
            Spacer(Modifier.height(16.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                repeat(4) { step ->
                    Box(
                        Modifier
                            .weight(1f)
                            .height(6.dp)
                            .clip(RoundedCornerShape(50))
                            .background(if (isDark) DarkBorder else Color(0xFFF1F5F9)),
                    ) {
                        Box(
                            Modifier
                                .fillMaxHeight()
                                .fillMaxWidth(
                                    when {
                                        waiting && step < 2 -> 1f
                                        waiting && step == 2 -> 0.4f
                                        waiting -> 0f
                                        step < 3 -> 1f
                                        else -> windowProgress(order, now)
                                    },
                                )
                                .clip(RoundedCornerShape(50))
                                .background(accent),
                        )
                    }
                }
            }
            pickupDeadline(order, waiting)?.let { (lead, time) ->
                Spacer(Modifier.height(10.dp))
                Text(
                    androidx.compose.ui.text.buildAnnotatedString {
                        append(lead)
                        pushStyle(androidx.compose.ui.text.SpanStyle(fontWeight = FontWeight.ExtraBold, color = onSurface))
                        append(time.substringBefore(' '))
                        pop()
                        if (' ' in time) append(time.substring(time.indexOf(' ')))
                    },
                    color = muted,
                    fontSize = 14.sp,
                )
            }

            Spacer(Modifier.height(14.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(inner)
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                verticalAlignment = Alignment.Bottom,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(t("КОД ПОЛУЧЕНИЯ", "АЛУ КОДЫ", "PICKUP CODE"), color = muted, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                    Text(
                        order.pickupCode.ifBlank { "—" },
                        color = accent,
                        fontSize = 28.sp,
                        fontWeight = FontWeight.Black,
                        letterSpacing = 1.sp,
                    )
                }
                Column(horizontalAlignment = Alignment.End) {
                    Text(t("СУММА К ОПЛАТЕ", "ТӨЛЕМ СОМАСЫ", "TOTAL"), color = muted, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                    Text("${order.pricePaid.formatTenge()} ₸", color = onSurface, fontSize = 18.sp, fontWeight = FontWeight.ExtraBold)
                }
            }

            Spacer(Modifier.height(14.dp))
            Button(
                onClick = { openMap(order.listing.lat, order.listing.lng, order.listing.name) },
                colors = ButtonDefaults.buttonColors(containerColor = SarqytGreenDark),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth().height(52.dp),
            ) {
                Text(t("Показать на карте", "Картадан көрсету", "Show on map"), color = Color.White, fontWeight = FontWeight.Bold, fontSize = 15.sp)
            }
        }
    }
}

/** Строка корзины и истории: фото, заведение, бокс, цена и одна кнопка справа. */
@Composable
private fun CompactOrderRow(
    listing: com.sarqyt.model.Listing,
    corner: String,
    price: Int,
    oldPrice: Int,
    action: String,
    isDark: Boolean,
    onClick: () -> Unit,
    onAction: () -> Unit,
    status: OrderStatus? = null,
    myReview: Review? = null,
    onReview: () -> Unit = {},
) {
    val surface = if (isDark) DarkCard else SlateCard
    val onSurface = if (isDark) DarkText else SlateText
    val muted = if (isDark) DarkTextMuted else SlateTextMuted
    val subtle = if (isDark) DarkTextLight else SlateTextLight
    val border = if (isDark) DarkBorder else SlateBorder
    val accent = sarqytAccent()

    Card(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = surface),
        border = BorderStroke(1.dp, border),
    ) {
        Column(Modifier.padding(14.dp)) {
            Row(verticalAlignment = Alignment.Top) {
                AsyncImage(
                    model = listing.imageUrl,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.size(48.dp).clip(RoundedCornerShape(12.dp)),
                )
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        listing.name,
                        color = onSurface,
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = 16.sp,
                        maxLines = 1,
                        textDecoration = if (status == OrderStatus.CANCELLED) TextDecoration.LineThrough else TextDecoration.None,
                    )
                    Text(listing.boxTitle(), color = muted, fontSize = 13.sp, maxLines = 1)
                    status?.takeIf { it != OrderStatus.PICKED_UP }?.let { StatusBadge(it, isDark, compact = true) }
                }
                if (corner.isNotBlank()) Text(corner, color = subtle, fontSize = 12.sp)
            }
            HorizontalDivider(color = border, modifier = Modifier.padding(vertical = 12.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("${price.formatTenge()} ₸", color = accent, fontWeight = FontWeight.ExtraBold, fontSize = 16.sp)
                if (oldPrice > price) {
                    Spacer(Modifier.width(8.dp))
                    Text("${oldPrice.formatTenge()} ₸", color = subtle, fontSize = 13.sp, textDecoration = TextDecoration.LineThrough)
                }
                Spacer(Modifier.weight(1f))
                Box(
                    Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .border(1.dp, accent, RoundedCornerShape(10.dp))
                        .clickable(onClick = onAction)
                        .padding(horizontal = 12.dp, vertical = 7.dp),
                ) {
                    Text(action, color = accent, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                }
            }

            // Оценить можно то, что заведение закрыло: выданный бокс
            // и несостоявшуюся выдачу. Отменённый заказ оценивать не в чем.
            val reviewable = status == OrderStatus.PICKED_UP || status == OrderStatus.NO_SHOW
            if (reviewable && myReview != null) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(top = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(t("Ваша оценка", "Сіздің бағаңыз", "Your rating"), color = subtle, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                    StarRow(myReview.rating, size = 14.dp, inactiveColor = subtle)
                }
            } else if (reviewable) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 10.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(if (isDark) SarqytGreenDarker.copy(alpha = 0.4f) else SarqytGreenExtraLight)
                        .clickable(onClick = onReview)
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(SqIcons.StarBorder, contentDescription = null, tint = accent, modifier = Modifier.size(18.dp))
                    Text(t("Оценить заведение", "Орынды бағалау", "Rate this place"), color = accent, fontSize = 14.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                    Icon(SqIcons.ChevronRight, contentDescription = null, tint = accent, modifier = Modifier.size(16.dp))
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
 * «Активный заказ»: сколько осталось до конца выдачи, QR с крупным кодом
 * под ним и два действия — поддержка и маршрут. Для закрытых заказов тот
 * же экран показывает итог вместо QR.
 *
 * Кнопки «Позвонить» из макета нет: телефон заведения API не отдаёт,
 * а вопрос по заказу решает поддержка.
 */
@Composable
private fun TicketDialog(
    order: Order,
    isDark: Boolean,
    onDismiss: () -> Unit,
    onScanPickupQr: () -> Unit = {},
    onSupport: () -> Unit = {},
) {
    val surface = if (isDark) DarkCard else SlateCard
    val onSurface = if (isDark) DarkText else SlateText
    val muted = if (isDark) DarkTextMuted else SlateTextMuted
    val border = if (isDark) DarkBorder else SlateBorder
    val accent = sarqytAccent()

    val isActive = order.status == OrderStatus.ACTIVE
    val isCancelled = order.status == OrderStatus.CANCELLED
    val isPickedUp = order.status == OrderStatus.PICKED_UP

    val now = rememberNowSeconds(order.id)
    val waiting = isActive && pickupWaiting(order, now)

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Box(
            Modifier.fillMaxSize().background(if (isDark) DarkBackground else SlateBackground),
            contentAlignment = Alignment.TopCenter,
        ) {
        Column(
            modifier = Modifier
                .widthIn(max = 560.dp)
                .fillMaxSize()
                .statusBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .background(surface)
                        .border(1.dp, border, CircleShape)
                        .clickable(onClick = onDismiss),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(SqIcons.ArrowBack, contentDescription = t("Назад", "Артқа", "Back"), tint = onSurface, modifier = Modifier.size(20.dp))
                }
                Text(
                    if (isActive) t("Активный заказ", "Белсенді тапсырыс", "Active order") else t("Заказ", "Тапсырыс", "Order"),
                    fontWeight = FontWeight.ExtraBold, fontSize = 20.sp, color = onSurface,
                )
            }

            // ── Сколько осталось ──
            Column(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(20.dp))
                    .background(surface)
                    .border(1.dp, border, RoundedCornerShape(20.dp))
                    .padding(16.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        when {
                            waiting -> t("ДО НАЧАЛА ВЫДАЧИ", "БЕРУ БАСТАЛҒАНША", "PICKUP STARTS IN")
                            isActive -> t("ДО КОНЦА ВЫДАЧИ", "БЕРУ АЯҚТАЛҒАНША", "PICKUP ENDS IN")
                            else -> t("ВРЕМЯ ПОЛУЧЕНИЯ", "АЛУ УАҚЫТЫ", "PICKUP TIME")
                        },
                        color = muted, fontSize = 12.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.5.sp,
                        modifier = Modifier.weight(1f),
                    )
                    StatusBadge(order.status, isDark)
                }
                Spacer(Modifier.height(6.dp))
                val target = if (waiting) order.listing.startsAt else order.listing.expiresAt
                val left = target - now
                if (isActive && target > 0 && left > 0) {
                    val h = left / 3600
                    val m = (left % 3600) / 60
                    Text(
                        "${h.toString().padStart(2, '0')} ${t("ч", "сағ", "h")} : ${m.toString().padStart(2, '0')} ${t("мин", "мин", "min")}",
                        color = onSurface, fontSize = 34.sp, fontWeight = FontWeight.ExtraBold,
                    )
                } else {
                    Text(order.listing.pickupLabel(), color = onSurface, fontSize = 24.sp, fontWeight = FontWeight.ExtraBold)
                }
                if (isActive) {
                    Spacer(Modifier.height(6.dp))
                    Text(pickupSentence(order, onSurface, accent), color = muted, fontSize = 14.sp, lineHeight = 20.sp)
                }
            }

            Spacer(Modifier.height(12.dp))

            // ── QR ──
            Column(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(20.dp))
                    .background(surface)
                    .border(1.dp, border, RoundedCornerShape(20.dp))
                    .padding(16.dp)
                    .alpha(if (isCancelled) 0.6f else 1f),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                if (isActive) {
                    Text(t("Покажите этот QR-код на кассе", "Осы QR-кодты кассада көрсетіңіз", "Show this QR code at the counter"), color = onSurface, fontSize = 16.sp, fontWeight = FontWeight.ExtraBold, textAlign = TextAlign.Center)
                    Spacer(Modifier.height(12.dp))
                }
                // QR: белая подложка всегда — сканеру нужен контраст
                Box(
                    modifier = Modifier
                        .widthIn(max = 260.dp).fillMaxWidth().aspectRatio(1f)
                        .clip(RoundedCornerShape(16.dp))
                        .background(Color.White)
                        .padding(12.dp),
                    contentAlignment = Alignment.Center
                ) {
                    when {
                        isPickedUp -> Icon(SqIcons.CheckCircle, contentDescription = t("Пакет получен", "Бокс алынды", "Box picked up"), tint = SarqytGreen, modifier = Modifier.size(96.dp))
                        isCancelled -> Icon(SqIcons.Cancel, contentDescription = t("Заказ отменён", "Тапсырыс тоқтатылды", "Order cancelled"), tint = Color(0xFF94A3B8), modifier = Modifier.size(96.dp))
                        order.status == OrderStatus.NO_SHOW -> Icon(SqIcons.AccessTime, contentDescription = null, tint = Color(0xFFB45309), modifier = Modifier.size(96.dp))
                        else -> OrderQrCode(order = order, modifier = Modifier.fillMaxSize())
                    }
                }
                // Код под QR крупно: сканер у заведения бывает занят,
                // и тогда код называют голосом.
                if (isActive && order.pickupCode.isNotBlank()) {
                    Spacer(Modifier.height(12.dp))
                    Text(t("КОД ПОЛУЧЕНИЯ", "АЛУ КОДЫ", "PICKUP CODE"), color = muted, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    Text(order.pickupCode, color = if (isDark) SarqytGreenBright else SarqytGreenDark, fontSize = 44.sp, fontWeight = FontWeight.Black, letterSpacing = 4.sp)
                }
                Text(t("Заказ № ${order.id}", "Тапсырыс № ${order.id}", "Order #${order.id}"), color = muted, fontSize = 12.sp, modifier = Modifier.padding(top = 6.dp))
                HorizontalDivider(color = border, modifier = Modifier.padding(vertical = 12.dp))
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        "${order.listing.name} · ${order.listing.boxTitle()}",
                        color = muted, fontSize = 14.sp, maxLines = 1, modifier = Modifier.weight(1f),
                        textDecoration = if (isCancelled) TextDecoration.LineThrough else TextDecoration.None,
                    )
                    Spacer(Modifier.width(8.dp))
                    Text("${order.pricePaid.formatTenge()} ₸", color = onSurface, fontSize = 15.sp, fontWeight = FontWeight.ExtraBold)
                }
            }

            Spacer(Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                TicketAction(SqIcons.SupportAgent, t("Поддержка", "Қолдау", "Support"), onSurface, surface, border, Modifier.weight(1f)) {
                    onDismiss()
                    onSupport()
                }
                TicketAction(SqIcons.LocationOn, t("Маршрут", "Бағыт", "Directions"), accent, surface, border, Modifier.weight(1f)) {
                    openMap(order.listing.lat, order.listing.lng, order.listing.name)
                }
            }
            Spacer(Modifier.height(16.dp))

            when (order.status) {
                OrderStatus.ACTIVE -> {
                    // Кнопки «получено» здесь нет: заказ закрывает заведение,
                    // вводя код у себя в кабинете, или гость сканирует QR на стойке.
                    if (qrScannerAvailable()) {
                        OutlinedButton(
                            onClick = {
                                onDismiss()
                                onScanPickupQr()
                            },
                            modifier = Modifier.fillMaxWidth().height(50.dp),
                            shape = RoundedCornerShape(14.dp),
                            border = BorderStroke(1.dp, border),
                        ) {
                            Icon(SqIcons.QrCode2, contentDescription = null, tint = accent, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(t("Отсканировать QR заведения", "Мекеменің QR-ын сканерлеу", "Scan the venue QR"), color = accent, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                        }
                    }
                    // Кнопки отмены нет: заказ отменяет поддержка (оферта, п. 4).
                    // Здесь — как это сделать и до какого момента вернут деньги,
                    // чтобы человек не искал кнопку, которой нет.
                    if (order.cancellableAt(nowEpochSeconds())) {
                        TicketNote(
                            t(
                                "Нужно отменить заказ? Напишите в «Поддержку» не позднее чем за 1 час до конца выдачи — отменим и вернём деньги.",
                                "Тапсырыстан бас тарту керек пе? Беру аяқталуына кемінде 1 сағат қалғанда «Қолдау» бөліміне жазыңыз — тоқтатып, ақшаны қайтарамыз.",
                                "Need to cancel? Message Support at least 1 hour before pickup ends — we will cancel and refund.",
                            ),
                            muted,
                        )
                    } else {
                        TicketNote(
                            t(
                                "До конца выдачи меньше часа — отменить заказ с возвратом уже нельзя. Если с заказом что-то не так, напишите в «Поддержку».",
                                "Беру аяқталуына бір сағаттан аз қалды — ақшаны қайтарып тапсырыстан бас тарту мүмкін емес. Тапсырыста мәселе болса, «Қолдау» бөліміне жазыңыз.",
                                "Less than an hour of pickup left — the order can no longer be cancelled with a refund. If something is wrong, message Support.",
                            ),
                            muted,
                        )
                    }
                }
                OrderStatus.PICKED_UP -> TicketNote(t("Пакет получен — спасибо, что спасаете еду!", "Бокс алынды — тағамды құтқарғаныңыз үшін рақмет!", "Box picked up — thank you for saving food!"), muted)
                OrderStatus.NO_SHOW -> TicketNote(t(
                    "Заказ не забрали до конца окна выдачи. Деньги остаются заведению — еда была собрана.",
                    "Тапсырыс беру уақыты аяқталғанша алынбады. Ақша мекемеде қалады — тағам жиналған болатын.",
                    "The order was not collected before the window closed. The money stays with the venue — the food was packed.",
                ), muted)
                OrderStatus.CANCELLED -> TicketNote(t("Заказ отменён. Деньги вернутся в течение 3 рабочих дней.", "Тапсырыс тоқтатылды. Ақша 3 жұмыс күні ішінде қайтарылады.", "Order cancelled. The money comes back within 3 business days."), muted)
            }

            Spacer(Modifier.navigationBarsPadding().height(24.dp))
        }
        }
    }
}

@Composable
private fun TicketAction(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    color: Color,
    surface: Color,
    border: Color,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    Row(
        modifier
            .clip(RoundedCornerShape(14.dp))
            .background(surface)
            .border(1.dp, border, RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 14.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, null, tint = color, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(8.dp))
        Text(label, color = color, fontSize = 15.sp, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun TicketNote(text: String, color: Color) {
    Text(text, color = color, fontSize = 13.sp, textAlign = TextAlign.Center, lineHeight = 18.sp, modifier = Modifier.fillMaxWidth())
}

/** «Заберите ваш Сюрприз-бокс в заведении **Paul** завтра до **17:45**.» */
@Composable
private fun pickupSentence(order: Order, strong: Color, accent: Color): androidx.compose.ui.text.AnnotatedString {
    val label = order.listing.pickupLabel()
    val end = ClockTime.findAll(label).lastOrNull()?.value
    val day = label.substringBefore(',', "").trim().lowercase().ifBlank { t("сегодня", "бүгін", "today") }
    val box = order.listing.boxTitle()
    val lang = t("ru", "kk", "en")
    val bold = androidx.compose.ui.text.SpanStyle(fontWeight = FontWeight.ExtraBold, color = strong)
    val time = androidx.compose.ui.text.SpanStyle(fontWeight = FontWeight.ExtraBold, color = accent)
    return androidx.compose.ui.text.buildAnnotatedString {
        fun b(text: String) { pushStyle(bold); append(text); pop() }
        fun tm(text: String) { pushStyle(time); append(text); pop() }
        when (lang) {
            "kk" -> {
                append("$box — "); b(order.listing.name); append(" мекемесінен")
                if (end != null) { append(" $day сағат "); tm(end); append(" дейін алыңыз.") } else append(" алыңыз.")
            }
            "en" -> {
                append("Pick up your ${box.lowercase()} at "); b(order.listing.name)
                if (end != null) { append(" $day by "); tm(end); append(".") } else append(".")
            }
            else -> {
                append("Заберите ваш $box в заведении "); b(order.listing.name)
                if (end != null) { append(" $day до "); tm(end); append(".") } else append(".")
            }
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
