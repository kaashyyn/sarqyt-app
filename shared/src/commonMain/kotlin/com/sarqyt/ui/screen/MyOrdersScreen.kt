package com.sarqyt.ui.screen

import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.sarqyt.model.Order
import com.sarqyt.model.OrderStatus
import com.sarqyt.model.Review
import com.sarqyt.platform.QrCodeImage
import com.sarqyt.platform.nowEpochSeconds
import com.sarqyt.platform.openMap
import com.sarqyt.platform.qrScannerAvailable
import com.sarqyt.ui.i18n.boxTitle
import com.sarqyt.ui.i18n.pickupLabel
import com.sarqyt.ui.i18n.t
import com.sarqyt.ui.icons.SqUi
import com.sarqyt.ui.theme.Sq
import com.sarqyt.ui.theme.SqButton
import com.sarqyt.ui.theme.SqEmptyState
import com.sarqyt.ui.theme.SqGrayButton
import com.sarqyt.ui.theme.SqInfoRow
import com.sarqyt.ui.theme.SqMedium
import com.sarqyt.ui.theme.SqUnderlineTabs
import com.sarqyt.ui.theme.SqVenueAvatar
import kotlinx.coroutines.delay
import org.jetbrains.compose.resources.painterResource
import sarqyt.shared.generated.resources.Res
import sarqyt.shared.generated.resources.sq_cat_bag
import sarqyt.shared.generated.resources.sq_cat_board
import sarqyt.shared.generated.resources.sq_cat_think

/**
 * «Мои заказы»: вкладки «Активные» и «История».
 *
 * Активный заказ открывается кнопкой «Забрать заказ» — там QR, код
 * выдачи и таймер. В истории у каждой строки кнопка повтора; полученный
 * заказ без отзыва открывает окно отзыва.
 */
@Composable
fun MyOrdersScreen(
    orders: List<Order>,
    venueImages: Map<String, String>,
    isGuest: Boolean,
    reviewsByOrder: Map<String, Review>,
    onSignIn: () -> Unit,
    onOpen: (Order) -> Unit,
    onRepeat: (Order) -> Unit,
    onReview: (Order) -> Unit,
    onBrowse: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var tab by remember { mutableStateOf(0) }
    val active = remember(orders) { orders.filter { it.status == OrderStatus.ACTIVE } }
    val history = remember(orders) { orders.filter { it.status != OrderStatus.ACTIVE } }

    Column(modifier.fillMaxSize().background(Color.White).statusBarsPadding()) {
        Box(Modifier.fillMaxWidth().height(56.dp), contentAlignment = Alignment.Center) {
            Text(t("Мои заказы", "Менің тапсырыстарым", "My orders"), color = Sq.Ink, fontSize = 20.sp, fontWeight = SqMedium)
        }
        SqUnderlineTabs(
            labels = listOf(t("Активные", "Белсенді", "Active"), t("История", "Тарих", "History")),
            selected = tab,
            onSelect = { tab = it },
        )
        val list = if (tab == 0) active else history
        when {
            isGuest -> Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                SqEmptyState(
                    image = Res.drawable.sq_cat_think,
                    title = t("Здесь будут ваши заказы", "Мұнда тапсырыстарыңыз болады", "Your orders will live here"),
                    body = t(
                        "Войдите, чтобы оформлять заказы и получать QR-код для выдачи.",
                        "Тапсырыс беру және беру QR-кодын алу үшін кіріңіз.",
                        "Sign in to place orders and get a pickup QR code.",
                    ),
                    imageSize = 130.dp,
                    button = t("Войти", "Кіру", "Sign in"),
                    onButton = onSignIn,
                    modifier = Modifier.padding(bottom = 40.dp),
                )
            }
            list.isEmpty() -> Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                // Вариант 1 из согласования: на «Активных» — кот с пустым
                // пакетом (заменится новым, когда выберут картинку), на
                // «Истории» — задумчивый кот. Тексты у вкладок свои.
                if (tab == 0) {
                    SqEmptyState(
                        image = Res.drawable.sq_cat_bag,
                        title = t("Активных заказов нет", "Белсенді тапсырыстар жоқ", "No active orders"),
                        body = t(
                            "Загляните на главную — там заведения рядом и боксы дня со скидкой.",
                            "Басты бетке кіріңіз — онда жақын мекемелер мен жеңілдікті күн бокстары.",
                            "Check the home screen for venues nearby and today's discounted boxes.",
                        ),
                        imageSize = 150.dp,
                        button = t("Перейти к покупкам", "Сатып алуға өту", "Start shopping"),
                        onButton = onBrowse,
                        modifier = Modifier.padding(bottom = 40.dp),
                    )
                } else {
                    SqEmptyState(
                        image = Res.drawable.sq_cat_think,
                        title = t("История пуста", "Тарих бос", "No orders yet"),
                        body = t(
                            "Здесь появятся заказы, которые вы уже забрали.",
                            "Мұнда сіз алған тапсырыстар пайда болады.",
                            "Orders you have picked up will appear here.",
                        ),
                        imageSize = 150.dp,
                        button = t("Найти первый бокс", "Алғашқы бокс табу", "Find your first box"),
                        onButton = onBrowse,
                        modifier = Modifier.padding(bottom = 40.dp),
                    )
                }
            }
            else -> LazyColumn(
                Modifier.weight(1f).fillMaxWidth(),
                contentPadding = PaddingValues(horizontal = 22.dp, vertical = 16.dp),
                verticalArrangement = Arrangement.spacedBy(0.dp),
            ) {
                items(list, key = { it.id }) { order ->
                    if (tab == 0) {
                        ActiveOrderCard(order, venueImages[order.listing.merchantId], onOpen = { onOpen(order) })
                    } else {
                        HistoryOrderRow(
                            order = order,
                            venueImage = venueImages[order.listing.merchantId],
                            canReview = order.status == OrderStatus.PICKED_UP && reviewsByOrder[order.id] == null,
                            onOpen = { onOpen(order) },
                            onRepeat = { onRepeat(order) },
                            onReview = { onReview(order) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun OrderThumb(order: Order) {
    Box(Modifier.size(width = 86.dp, height = 60.dp).clip(RoundedCornerShape(10.dp)).background(Sq.Field)) {
        AsyncImage(order.listing.imageUrl, order.listing.boxTitle(), contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
    }
}

@Composable
private fun ActiveOrderCard(order: Order, venueImage: String?, onOpen: () -> Unit) {
    val now = rememberNow(30)
    val waiting = order.listing.nextOpenAt(now) > 0
    val paused = order.listing.isPausedAt(now)
    Column(Modifier.padding(bottom = 16.dp)) {
        Row(Modifier.fillMaxWidth().clickable(onClick = onOpen), verticalAlignment = Alignment.CenterVertically) {
            OrderThumb(order)
            Column(Modifier.weight(1f).padding(start = 8.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(order.listing.boxTitle(), color = Sq.Ink, fontSize = 14.sp, fontWeight = SqMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Row {
                    Text(t("Время самовызова: ", "Алып кету уақыты: ", "Pickup: "), color = Sq.Muted, fontSize = 13.sp)
                    Text(order.listing.windowText(), color = Sq.Ink, fontSize = 13.sp, fontWeight = SqMedium, maxLines = 1)
                }
                Text(
                    if (paused) t("Заберите утром", "Таңертең алыңыз", "Pick up in the morning")
                    else if (waiting) t("Выдача ещё не началась", "Беру әлі басталмады", "Pickup hasn't started") else t("Готов к выдаче", "Беруге дайын", "Ready for pickup"),
                    color = if (waiting) Sq.Muted else Sq.Green, fontSize = 13.sp, fontWeight = SqMedium,
                )
            }
        }
        Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            SqVenueAvatar(order.listing.name, venueImage, size = 18.dp)
            Text(venueTitle(order.listing.merchantId, order.listing.name), color = Sq.Ink, fontSize = 14.sp, fontWeight = SqMedium, modifier = Modifier.weight(1f).padding(start = 6.dp), maxLines = 1)
            Text(order.listing.pickupLabel().substringBefore(',').trim(), color = Sq.Ink, fontSize = 13.sp, fontWeight = SqMedium)
        }
        SqButton(t("Забрать заказ", "Тапсырысты алу", "Pick up order"), onOpen, Modifier.fillMaxWidth().height(48.dp))
        Box(Modifier.fillMaxWidth().padding(top = 16.dp).height(1.dp).background(Sq.Divider))
    }
}

@Composable
private fun HistoryOrderRow(
    order: Order,
    venueImage: String?,
    canReview: Boolean,
    onOpen: () -> Unit,
    onRepeat: () -> Unit,
    onReview: () -> Unit,
) {
    Column(Modifier.clickable(onClick = onOpen).padding(vertical = 12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            OrderThumb(order)
            Column(Modifier.weight(1f).padding(start = 8.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(order.listing.boxTitle(), color = Sq.Ink, fontSize = 14.sp, fontWeight = SqMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("${order.pricePaid.formatTenge()} ₸", color = Sq.Ink, fontSize = 14.sp, fontWeight = SqMedium)
                    if (order.listing.oldPrice > order.pricePaid) {
                        Text("${order.listing.oldPrice.formatTenge()} ₸", color = Sq.Muted, fontSize = 11.sp, textDecoration = TextDecoration.LineThrough)
                    }
                }
                Text(order.status.historyLabel(), color = order.status.historyColor(), fontSize = 13.sp, fontWeight = SqMedium)
            }
            Box(
                Modifier.size(36.dp).clip(RoundedCornerShape(10.dp)).clickable(onClick = onRepeat),
                contentAlignment = Alignment.Center,
            ) {
                Icon(SqUi.Reload, t("Повторить заказ", "Тапсырысты қайталау", "Order again"), tint = Sq.Ink, modifier = Modifier.size(22.dp))
            }
        }
        Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            SqVenueAvatar(order.listing.name, venueImage, size = 14.dp)
            Text(venueTitle(order.listing.merchantId, order.listing.name), color = Sq.Ink, fontSize = 12.sp, fontWeight = SqMedium, modifier = Modifier.weight(1f).padding(start = 6.dp), maxLines = 1)
            if (canReview) {
                Text(
                    t("Оценить", "Бағалау", "Rate"),
                    color = Sq.GreenText, fontSize = 12.sp, fontWeight = SqMedium,
                    modifier = Modifier.clip(RoundedCornerShape(6.dp)).clickable(onClick = onReview).padding(horizontal = 6.dp, vertical = 2.dp),
                )
            }
            Text(order.date, color = Sq.Muted, fontSize = 11.sp, modifier = Modifier.padding(start = 6.dp))
        }
        Box(Modifier.fillMaxWidth().padding(top = 12.dp).height(1.dp).background(Sq.Divider))
    }
}

@Composable
@ReadOnlyComposable
private fun OrderStatus.historyLabel(): String = when (this) {
    OrderStatus.PICKED_UP -> t("Завершён", "Аяқталды", "Completed")
    OrderStatus.CANCELLED -> t("Отменён", "Бас тартылды", "Cancelled")
    OrderStatus.NO_SHOW -> t("Не забрали", "Алынбады", "Not collected")
    OrderStatus.ACTIVE -> t("Готов к выдаче", "Беруге дайын", "Ready for pickup")
}

private fun OrderStatus.historyColor(): Color = when (this) {
    OrderStatus.PICKED_UP, OrderStatus.ACTIVE -> Sq.Green
    OrderStatus.CANCELLED -> Sq.Red
    OrderStatus.NO_SHOW -> Color(0xFFE08A00)
}

/** Текущее время, обновляется раз в [everySeconds]. */
@Composable
private fun rememberNow(everySeconds: Int): Long {
    var now by remember { mutableLongStateOf(nowEpochSeconds()) }
    LaunchedEffect(everySeconds) {
        while (true) {
            delay(everySeconds * 1_000L)
            now = nowEpochSeconds()
        }
    }
    return now
}

/**
 * Экран заказа: зелёное поле с котом, который держит QR, таймер до
 * конца (или начала) выдачи, код получения, заведение, карта
 * и кнопки «Об маршруте» и «Связаться».
 *
 * Код под QR крупно: сканер у заведения бывает занят, и тогда код
 * называют голосом. Отменить заказ можно только через поддержку —
 * поэтому рядом с маршрутом стоит «Связаться».
 */
@Composable
fun ActiveOrderScreen(
    order: Order,
    venueImage: String?,
    onBack: () -> Unit,
    onSupport: () -> Unit,
    onScanVenueQr: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val isActive = order.status == OrderStatus.ACTIVE
    var bigQr by remember(order.id) { mutableStateOf(false) }

    BoxWithConstraints(modifier.fillMaxSize().background(Sq.Green)) {
        val heroHeight = (maxHeight * 0.56f).coerceIn(440.dp, 520.dp)
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
            Box(Modifier.fillMaxWidth().height(heroHeight).statusBarsPadding()) {
                Box(Modifier.fillMaxWidth().height(56.dp).padding(horizontal = 12.dp)) {
                    Box(
                        Modifier.size(40.dp).align(Alignment.CenterStart).clip(RoundedCornerShape(20.dp)).clickable(onClick = onBack),
                        contentAlignment = Alignment.Center,
                    ) { com.sarqyt.ui.theme.SqChevron(rotation = -90f, tint = Color.White) }
                    Text(
                        if (isActive) t("Активный заказ", "Белсенді тапсырыс", "Active order") else t("Заказ", "Тапсырыс", "Order"),
                        color = Color.White, fontSize = 20.sp, fontWeight = SqMedium,
                        modifier = Modifier.align(Alignment.Center),
                    )
                }
                CatWithQr(
                    order, isActive,
                    onClick = { bigQr = true },
                    modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 26.dp),
                )
            }
            Column(
                Modifier
                    .fillMaxWidth()
                    .offset(y = (-24).dp)
                    .clip(RoundedCornerShape(topStart = 32.dp, topEnd = 32.dp))
                    .background(Color.White)
                    .padding(horizontal = 16.dp)
                    .padding(top = 20.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                if (isActive && (order.listing.startsAt > 0 || order.listing.expiresAt > 0)) {
                    // Часы тикают только внутри блока таймера: раньше их
                    // читал весь экран, и раз в секунду перерисовывались
                    // карта, QR и кнопки.
                    PickupCountdown(order)
                } else {
                    Text(order.status.historyLabel(), color = order.status.historyColor(), fontSize = 18.sp, fontWeight = SqMedium)
                }
                if (isActive && order.pickupCode.isNotBlank()) {
                    Spacer(Modifier.height(14.dp))
                    Text(t("Код получения", "Алу коды", "Pickup code"), color = Sq.Muted, fontSize = 12.sp)
                    Text(order.pickupCode, color = Sq.Ink, fontSize = 40.sp, fontWeight = FontWeight.Black, letterSpacing = 4.sp)
                }
                Spacer(Modifier.height(16.dp))
                Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        SqVenueAvatar(order.listing.name, venueImage, size = 24.dp)
                        Text(venueTitle(order.listing.merchantId, order.listing.name), color = Sq.Ink, fontSize = 16.sp, fontWeight = SqMedium)
                    }
                    SqInfoRow(SqUi.Clock, order.listing.pickupLabel())
                    SqInfoRow(SqUi.Location, order.listing.address)
                    MapPreview(listOf(order.listing), Modifier.fillMaxWidth().height(100.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        SqGrayButton(t("Об маршруте", "Бағыт", "Directions"), { openMap(order.listing.lat, order.listing.lng, order.listing.name) }, Modifier.weight(1f))
                        SqGrayButton(t("Связаться", "Байланысу", "Contact"), onSupport, Modifier.weight(1f))
                    }
                    if (isActive && qrScannerAvailable()) {
                        Text(
                            t("Отсканировать QR заведения", "Мекеменің QR-ын сканерлеу", "Scan the venue QR"),
                            color = Sq.GreenText, fontSize = 14.sp, fontWeight = SqMedium, textAlign = TextAlign.Center,
                            modifier = Modifier.fillMaxWidth().clip(Sq.Shape).clickable(onClick = onScanVenueQr).padding(vertical = 10.dp),
                        )
                    }
                    Text(
                        orderNote(order),
                        color = Sq.Muted, fontSize = 12.sp, lineHeight = 17.sp, textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                    )
                    Text(
                        t("Заказ № ${order.id}", "Тапсырыс № ${order.id}", "Order #${order.id}"),
                        color = Sq.Muted, fontSize = 11.sp, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth(),
                    )
                }
                Spacer(Modifier.navigationBarsPadding().height(24.dp))
            }
        }
    }
    if (bigQr && isActive) {
        BigQrDialog(order, onClose = { bigQr = false })
    }
}

/**
 * QR во весь экран на белом — для кассы: камера сканера берёт его
 * с любого расстояния, а маленький QR на табличке кота — нет.
 * Закрывается нажатием в любом месте.
 */
@Composable
private fun BigQrDialog(order: Order, onClose: () -> Unit) {
    androidx.compose.ui.window.Dialog(
        onDismissRequest = onClose,
        properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Column(
            Modifier
                .fillMaxSize()
                .background(Color.White)
                .clickable(onClick = onClose)
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Text(venueTitle(order.listing.merchantId, order.listing.name), color = Sq.Ink, fontSize = 18.sp, fontWeight = SqMedium, textAlign = TextAlign.Center)
            Spacer(Modifier.height(20.dp))
            QrCodeImage(
                payload = orderQrPayload(order),
                modifier = Modifier.widthIn(max = 420.dp).fillMaxWidth().aspectRatio(1f, matchHeightConstraintsFirst = false).weight(1f, fill = false),
            )
            if (order.pickupCode.isNotBlank()) {
                Spacer(Modifier.height(20.dp))
                Text(t("Код получения", "Алу коды", "Pickup code"), color = Sq.Muted, fontSize = 14.sp)
                Text(order.pickupCode, color = Sq.Ink, fontSize = 44.sp, fontWeight = FontWeight.Black, letterSpacing = 4.sp)
            }
            Spacer(Modifier.height(24.dp))
            Text(
                t("Покажите на кассе · нажмите, чтобы закрыть", "Кассада көрсетіңіз · жабу үшін басыңыз", "Show at the counter · tap to close"),
                color = Sq.Muted, fontSize = 13.sp, textAlign = TextAlign.Center,
            )
        }
    }
}

/** Одно и то же содержимое QR на табличке и во весь экран. */
private fun orderQrPayload(order: Order) = "SARQYT:${order.id};${order.listing.name}"

/** Кот держит табличку, в табличке — QR заказа. */
@Composable
private fun CatWithQr(order: Order, active: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    // Картинка 600×656: держим её пропорции, иначе окно таблички
    // уедет относительно посчитанных ниже долей.
    // 310 dp, но не шире экрана с полями: на узком окне доли окна
    // таблички считались бы от картинки, которую родитель уже сжал.
    val w = minOf(310.dp, LocalWindowInfo.current.containerSize.width.let { with(LocalDensity.current) { it.toDp() } } - 40.dp)
    val h = w * (656f / 600f)
    // Белое окно таблички на картинке: 24,5–76 % по ширине и
    // 45,4–91 % по высоте (измерено по пикселям sq_cat_board).
    val windowLeft = w * 0.245f
    val windowTop = h * 0.454f
    val windowWidth = w * 0.515f
    val windowHeight = h * 0.456f
    // QR — квадрат по меньшей стороне окна с полями: так у окна видны
    // свои скруглённые углы и рамка, и код читается как напечатанный
    // на табличке, а не наклеенный поверх неё.
    val margin = 9.dp
    val side = minOf(windowWidth, windowHeight) - margin * 2
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.size(width = w, height = h)) {
            Image(
                painterResource(Res.drawable.sq_cat_board),
                contentDescription = null,
                contentScale = ContentScale.FillBounds,
                modifier = Modifier.fillMaxSize(),
            )
            QrCodeImage(
                payload = orderQrPayload(order),
                modifier = Modifier
                    .offset(
                        x = windowLeft + (windowWidth - side) / 2,
                        y = windowTop + (windowHeight - side) / 2,
                    )
                    .size(side)
                    .alpha(if (active) 1f else 0.2f)
                    .clickable(enabled = active, onClick = onClick),
            )
        }
        if (active) {
            Text(
                t("Нажмите на QR, чтобы увеличить", "Үлкейту үшін QR-ды басыңыз", "Tap the QR to enlarge"),
                color = Color.White.copy(alpha = 0.9f), fontSize = 13.sp, fontWeight = SqMedium,
                modifier = Modifier.padding(top = 2.dp),
            )
        }
    }
}

/** Подпись и таймер до начала или до конца выдачи. Единственное, что тикает. */
@Composable
private fun PickupCountdown(order: Order) {
    val now = rememberNow(1)
    val opensAt = order.listing.nextOpenAt(now)
    val waiting = opensAt > 0
    val target = if (waiting) opensAt else order.listing.expiresAt
    Text(
        if (waiting) t("До начала выдачи:", "Беру басталғанша:", "Pickup starts in:") else t("До получения осталось:", "Алуға дейін қалды:", "Time left to pick up:"),
        color = Sq.Ink, fontSize = 14.sp, fontWeight = SqMedium,
    )
    Spacer(Modifier.height(8.dp))
    Countdown((target - now).coerceAtLeast(0))
}

/** «4 : 44 : 56» тёмными плитками с подписями. */
@Composable
private fun Countdown(seconds: Long) {
    val h = seconds / 3600
    val m = (seconds % 3600) / 60
    val s = seconds % 60
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        CountdownCell(h.toString(), t("Часа", "Сағат", "Hours"))
        CountdownCell(m.toString().padStart(2, '0'), t("Минуты", "Минут", "Minutes"))
        CountdownCell(s.toString().padStart(2, '0'), t("Секунды", "Секунд", "Seconds"))
    }
}

@Composable
private fun CountdownCell(value: String, label: String) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            Modifier.height(44.dp).width(if (value.length > 2) 64.dp else 52.dp).clip(RoundedCornerShape(8.dp)).background(Color(0xFF2B2B2B)),
            contentAlignment = Alignment.Center,
        ) {
            Text(value, color = Color.White, fontSize = 28.sp, fontWeight = SqMedium)
        }
        Spacer(Modifier.height(4.dp))
        Text(label, color = Sq.Muted, fontSize = 11.sp)
    }
}

@Composable
@ReadOnlyComposable
private fun orderNote(order: Order): String = when (order.status) {
    OrderStatus.ACTIVE -> if (order.cancellableAt(nowEpochSeconds())) t(
        "Нужно отменить заказ? Напишите в поддержку не позднее чем за 1 час до конца выдачи — отменим и вернём деньги.",
        "Тапсырыстан бас тарту керек пе? Беру аяқталуына кемінде 1 сағат қалғанда қолдауға жазыңыз — тоқтатып, ақшаны қайтарамыз.",
        "Need to cancel? Message support at least 1 hour before pickup ends — we will cancel and refund.",
    ) else t(
        "До конца выдачи меньше часа — отменить заказ с возвратом уже нельзя. Если что-то не так, напишите в поддержку.",
        "Беру аяқталуына бір сағаттан аз қалды — ақшаны қайтарып бас тарту мүмкін емес. Мәселе болса, қолдауға жазыңыз.",
        "Less than an hour left — the order can no longer be cancelled with a refund. If something is wrong, message support.",
    )
    OrderStatus.PICKED_UP -> t("Заказ получен — спасибо, что спасаете еду!", "Тапсырыс алынды — тағамды құтқарғаныңызға рақмет!", "Order collected — thanks for saving food!")
    OrderStatus.NO_SHOW -> t(
        "Заказ не забрали до конца выдачи. Деньги остаются заведению — еда была собрана.",
        "Тапсырыс беру уақыты аяқталғанша алынбады. Ақша мекемеде қалады — тағам жиналған болатын.",
        "The order was not collected in time. The money stays with the venue — the food was packed.",
    )
    OrderStatus.CANCELLED -> t("Заказ отменён. Деньги вернутся в течение 3 рабочих дней.", "Тапсырыс тоқтатылды. Ақша 3 жұмыс күні ішінде қайтарылады.", "Order cancelled. The money comes back within 3 business days.")
}
