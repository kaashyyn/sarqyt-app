package com.sarqyt.ui.screen

import androidx.compose.foundation.LocalOverscrollFactory
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.foundation.Image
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SheetState
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.sarqyt.model.Listing
import com.sarqyt.model.Order
import com.sarqyt.platform.openUrl
import com.sarqyt.ui.i18n.boxTitle
import com.sarqyt.ui.i18n.pickupLabel
import com.sarqyt.ui.i18n.t
import com.sarqyt.ui.icons.SqUi
import com.sarqyt.ui.theme.Sq
import com.sarqyt.ui.theme.sqSheetHeight
import com.sarqyt.ui.theme.SqSheetInsets
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import com.sarqyt.ui.theme.SqButton
import com.sarqyt.ui.theme.SqDiscountBadge
import com.sarqyt.ui.theme.SqDottedRow
import com.sarqyt.ui.theme.SqEmptyState
import com.sarqyt.ui.theme.SqGrayButton
import com.sarqyt.ui.theme.SqInfoRow
import com.sarqyt.ui.theme.SqMedium
import com.sarqyt.ui.theme.SqTopBar
import com.sarqyt.ui.theme.SqVenueAvatar
import com.sarqyt.viewmodel.CartLine
import com.sarqyt.viewmodel.CheckoutProgress
import org.jetbrains.compose.resources.painterResource
import sarqyt.shared.generated.resources.Res
import sarqyt.shared.generated.resources.kaspi_official
import sarqyt.shared.generated.resources.sq_basket
import sarqyt.shared.generated.resources.sq_cat_check

/**
 * Вкладка «Корзина»: товары по заведениям, количество, итог и
 * закреплённая кнопка «Оформить заказ».
 *
 * Корзина живёт и у гостя — войти просим только на «Оформить».
 */
@Composable
fun CartScreen(
    lines: List<CartLine>,
    total: Int,
    venueImages: Map<String, String>,
    onSetQty: (listingId: Int, qty: Int) -> Unit,
    onClear: () -> Unit,
    onShare: () -> Unit,
    onOpenListing: (Listing) -> Unit,
    onCheckout: () -> Unit,
    onBrowse: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var confirmClear by remember { mutableStateOf(false) }
    val groups = remember(lines) { lines.groupBy { it.listing.venueKey }.values.toList() }

    Box(modifier.fillMaxSize().background(Color.White)) {
        Column(Modifier.fillMaxSize().statusBarsPadding()) {
            SqTopBar(
                title = t("Корзина", "Себет", "Cart"),
                navIcon = if (lines.isNotEmpty()) SqUi.Trash else null,
                onNav = if (lines.isNotEmpty()) ({ confirmClear = true }) else null,
                navDescription = t("Очистить корзину", "Себетті тазалау", "Clear cart"),
                actionIcon = SqUi.Share,
                onAction = onShare,
                actionDescription = t("Поделиться", "Бөлісу", "Share"),
            )
            if (lines.isEmpty()) {
                Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                    SqEmptyState(
                        image = Res.drawable.sq_basket,
                        title = t("Корзина пустая :(", "Себет бос :(", "Your cart is empty :("),
                        body = t(
                            "Выберите что-нибудь вкусное со скидкой и добавьте в корзину.",
                            "Жеңілдікпен дәмді бірдеңе таңдап, себетке салыңыз.",
                            "Pick something tasty at a discount and add it to your cart.",
                        ),
                        imageSize = 160.dp,
                        button = t("Перейти к покупкам", "Сатып алуға өту", "Start shopping"),
                        onButton = onBrowse,
                        modifier = Modifier.padding(bottom = 40.dp),
                    )
                }
            } else {
                LazyColumn(
                    Modifier.weight(1f).fillMaxWidth(),
                    contentPadding = PaddingValues(start = Sq.Gutter, end = Sq.Gutter, top = 4.dp, bottom = 96.dp),
                ) {
                    groups.forEach { group ->
                        val venue = group.first().listing
                        item(key = "venue-${venue.venueKey}") {
                            Row(
                                Modifier.padding(top = 12.dp, bottom = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                SqVenueAvatar(venue.name, venueImages[venue.merchantId], size = 24.dp)
                                Text(venueTitle(venue.merchantId, venue.name), color = Sq.Ink, fontSize = 14.sp, fontWeight = SqMedium)
                            }
                        }
                        items(group, key = { "line-${it.listing.id}" }) { line ->
                            CartRow(
                                line = line,
                                onMinus = { onSetQty(line.listing.id, line.qty - 1) },
                                onPlus = { onSetQty(line.listing.id, line.qty + 1) },
                                onOpen = { onOpenListing(line.listing) },
                            )
                        }
                    }
                }
            }
        }
        if (lines.isNotEmpty()) {
            Row(
                Modifier
                    .align(Alignment.BottomCenter)
                    .padding(horizontal = Sq.Gutter, vertical = 12.dp)
                    .widthIn(max = 560.dp)
                    .fillMaxWidth()
                    .height(52.dp)
                    .shadow(8.dp, Sq.Shape, ambientColor = Color(0x2E3F3F3F), spotColor = Color(0x2E3F3F3F))
                    .clip(Sq.Shape)
                    .background(Sq.Green)
                    .clickable(onClick = onCheckout)
                    .padding(horizontal = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(t("Оформить заказ", "Тапсырысты рәсімдеу", "Checkout"), color = Color.White, fontSize = 16.sp, fontWeight = SqMedium, modifier = Modifier.weight(1f))
                Text("${total.formatTenge()} ₸", color = Color.White, fontSize = 16.sp, fontWeight = SqMedium)
            }
        }
    }

    if (confirmClear) {
        AlertDialog(
            onDismissRequest = { confirmClear = false },
            containerColor = Color.White,
            title = { Text(t("Очистить корзину?", "Себетті тазалау керек пе?", "Clear the cart?"), color = Sq.Ink, fontWeight = SqMedium) },
            text = { Text(t("Все товары будут удалены из корзины.", "Барлық тауар себеттен өшіріледі.", "All items will be removed from the cart."), color = Sq.Muted) },
            confirmButton = {
                TextButton(onClick = { confirmClear = false; onClear() }) {
                    Text(t("Очистить", "Тазалау", "Clear"), color = Sq.Red, fontWeight = SqMedium)
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmClear = false }) {
                    Text(t("Отмена", "Бас тарту", "Cancel"), color = Sq.Ink)
                }
            },
        )
    }
}

@Composable
private fun CartRow(line: CartLine, onMinus: () -> Unit, onPlus: () -> Unit, onOpen: () -> Unit) {
    val listing = line.listing
    Column {
        Row(
            Modifier.fillMaxWidth().padding(vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.size(60.dp).clickable(onClick = onOpen)) {
                Box(Modifier.size(60.dp).clip(RoundedCornerShape(10.dp)).background(Sq.Field)) {
                    AsyncImage(listing.imageUrl, listing.boxTitle(), contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                }
                SqDiscountBadge(listing.discountPercent, Modifier.offset(x = 28.dp, y = (-4).dp), solid = true)
            }
            Column(Modifier.weight(1f).padding(horizontal = 8.dp).clickable(onClick = onOpen)) {
                Text(listing.boxTitle(), color = Sq.Ink, fontSize = 14.sp, fontWeight = SqMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Spacer(Modifier.height(4.dp))
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("${listing.price.formatTenge()} ₸", color = Sq.Ink, fontSize = 16.sp, fontWeight = SqMedium)
                    if (listing.oldPrice > listing.price) {
                        Text("${listing.oldPrice.formatTenge()} ₸", color = Sq.Muted, fontSize = 12.sp, textDecoration = TextDecoration.LineThrough)
                    }
                }
            }
            QtyStepper(line.qty, onMinus, onPlus, plusEnabled = line.qty < listing.bagsLeft)
        }
        Box(Modifier.fillMaxWidth().height(1.dp).background(Sq.Divider))
    }
}

/**
 * «Оформление заказа»: где и когда забирать по каждому заведению,
 * карта, способ оплаты и детали суммы.
 *
 * Поля промокода из макета здесь нет намеренно: промокодов у сервера
 * нет, и поле, которое ничего не меняет в сумме, обещало бы скидку,
 * которой не будет.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CheckoutSheet(
    lines: List<CartLine>,
    venueImages: Map<String, String>,
    checkout: CheckoutProgress?,
    demoMode: Boolean,
    sheetState: SheetState,
    onPay: () -> Unit,
    onDismiss: () -> Unit,
) {
    val groups = remember(lines) { lines.groupBy { it.listing.venueKey }.values.toList() }
    val count = lines.sumOf { it.qty }
    val goods = lines.sumOf { it.listing.price * it.qty }
    val fee = lines.sumOf { it.listing.serviceFee * it.qty }
    val total = goods + fee
    val old = lines.sumOf { maxOf(it.listing.oldPrice, it.listing.price) * it.qty } + fee
    // Крестик сначала уводит шторку вниз, потом закрывает — как в ItemSheet.
    val scope = rememberCoroutineScope()
    val dismiss by rememberUpdatedState(onDismiss)
    var closing by remember { mutableStateOf(false) }
    val close: () -> Unit = {
        if (!closing) {
            closing = true
            scope.launch {
                try {
                    sheetState.hide()
                    dismiss()
                } finally {
                    closing = false
                }
            }
        }
    }
    // Карта создаётся, когда шторка доехала, чтобы не отнимать кадры у анимации.
    var mapReady by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        snapshotFlow { sheetState.currentValue == SheetValue.Expanded && sheetState.targetValue == SheetValue.Expanded }
            .first { it }
        mapReady = true
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        shape = Sq.SheetShape,
        containerColor = Color.White,
        scrimColor = Sq.Scrim,
        dragHandle = null,
        contentWindowInsets = SqSheetInsets,
    ) {
        // Без «резиновой» прокрутки: на iOS она спорит с жестом самой
        // шторки — тянешь список, а едет вся карточка.
        CompositionLocalProvider(LocalOverscrollFactory provides null) { Column(Modifier.fillMaxWidth().height(sqSheetHeight())) {
            SqTopBar(
                title = t("Оформление заказа", "Тапсырысты рәсімдеу", "Checkout"),
                navIcon = SqUi.Close,
                onNav = close,
                navDescription = t("Закрыть", "Жабу", "Close"),
                modifier = Modifier.padding(top = 8.dp),
            )
            Column(
                Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp),
            ) {
                PickupPlaces(groups.map { it.first().listing }, venueImages)
                Spacer(Modifier.height(12.dp))
                val places = remember(groups) { groups.map { it.first().listing } }
                if (mapReady) {
                    MapPreview(places, Modifier.fillMaxWidth().height(117.dp))
                } else {
                    Box(Modifier.fillMaxWidth().height(117.dp).clip(Sq.Shape).background(Sq.Field))
                }
                Spacer(Modifier.height(8.dp))
                // Заведений несколько — по кнопке на каждое: одна кнопка
                // открыла бы на карте только первое из них.
                groups.forEach { group ->
                    val place = group.first().listing
                    SqMapButton(
                        place,
                        Modifier.fillMaxWidth().padding(bottom = 6.dp),
                        text = if (groups.size > 1) venueTitle(place.merchantId, place.name) else t("Посмотреть на карте", "Картадан көру", "View on the map"),
                    )
                }
                Spacer(Modifier.height(24.dp))
                Text(t("Способ оплаты", "Төлем тәсілі", "Payment method"), color = Sq.Ink, fontSize = 16.sp, fontWeight = SqMedium)
                Spacer(Modifier.height(10.dp))
                KaspiMethod()
                Spacer(Modifier.height(24.dp))
                Text(t("Детали оплаты", "Төлем мәліметтері", "Payment details"), color = Sq.Ink, fontSize = 16.sp, fontWeight = SqMedium)
                Spacer(Modifier.height(4.dp))
                SqDottedRow(itemsLabel(count), "${goods.formatTenge()} ₸")
                SqDottedRow(t("Сервисный сбор", "Сервистік алым", "Service fee"), "${fee.formatTenge()} ₸")
                SqDottedRow(t("Итого", "Барлығы", "Total"), "${total.formatTenge()} ₸", bold = true)
                Spacer(Modifier.height(12.dp))
                if (demoMode) {
                    Text(
                        t("Тестовый режим: деньги не списываются.", "Сынақ режимі: ақша алынбайды.", "Test mode: no money is charged."),
                        color = Sq.Muted, fontSize = 12.sp,
                    )
                }
                Text(
                    t(
                        "Нажимая «Оплатить», вы принимаете условия публичной оферты. Отменить заказ можно через поддержку не позднее чем за 1 час до конца выдачи.",
                        "«Төлеу» батырмасын басу арқылы жария оферта шарттарын қабылдайсыз. Тапсырыстан беру аяқталуына 1 сағат қалғанға дейін қолдау арқылы бас тартуға болады.",
                        "By tapping “Pay” you accept the public offer. You can cancel through support up to 1 hour before pickup ends.",
                    ),
                    color = Sq.Muted, fontSize = 12.sp, lineHeight = 16.sp,
                    modifier = Modifier.padding(top = 4.dp).clickable { openUrl("https://sarqytapp.com/legal") },
                )
                Spacer(Modifier.height(16.dp))
            }
            Row(
                Modifier
                    .fillMaxWidth()
                    .shadow(25.dp, RoundedCornerShape(topStart = 12.dp, topEnd = 12.dp), ambientColor = Color(0x2E8F8F8F), spotColor = Color(0x2E8F8F8F))
                    .background(Color.White, RoundedCornerShape(topStart = 12.dp, topEnd = 12.dp))
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text("${total.formatTenge()} ₸", color = Sq.GreenPrice, fontSize = 20.sp, fontWeight = SqMedium)
                    if (old > total) Text("${old.formatTenge()} ₸", color = Sq.Muted, fontSize = 14.sp, textDecoration = TextDecoration.LineThrough)
                }
                SqButton(
                    text = if (checkout != null) t("Оплата ${checkout.done + 1} из ${checkout.total}", "Төлем ${checkout.done + 1}/${checkout.total}", "Paying ${checkout.done + 1} of ${checkout.total}")
                    else t("Оплатить", "Төлеу", "Pay"),
                    onClick = onPay,
                    loading = checkout != null && checkout.total <= 1,
                    enabled = lines.isNotEmpty() && checkout == null,
                    modifier = Modifier.width(174.dp),
                )
            }
        } }
    }
}

/** Заведения заказа: логотип, когда и где забирать. Между ними — тонкая черта. */
@Composable
internal fun PickupPlaces(listings: List<Listing>, venueImages: Map<String, String>) {
    listings.forEachIndexed { index, listing ->
        if (index > 0) Box(Modifier.fillMaxWidth().padding(vertical = 4.dp).height(1.dp).background(Sq.Divider))
        Column(Modifier.padding(vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SqVenueAvatar(listing.name, venueImages[listing.merchantId], size = 24.dp)
                Text(venueTitle(listing.merchantId, listing.name), color = Sq.Ink, fontSize = 16.sp, fontWeight = SqMedium)
            }
            SqInfoRow(SqUi.Clock, listing.pickupLabel())
            SqInfoRow(SqUi.Location, listing.address)
        }
    }
}

@Composable
private fun KaspiMethod() {
    Box(
        Modifier
            .width(136.dp)
            .clip(Sq.Shape)
            .border(1.5.dp, Sq.Green, Sq.Shape)
            .padding(10.dp),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Image(
                painterResource(Res.drawable.kaspi_official),
                contentDescription = null,
                contentScale = ContentScale.Fit,
                modifier = Modifier.size(28.dp).clip(RoundedCornerShape(6.dp)),
            )
            Text("Kaspi Bank", color = Sq.Ink, fontSize = 14.sp, fontWeight = SqMedium)
        }
        Box(
            Modifier.align(Alignment.TopEnd).size(14.dp).clip(CircleShape).border(2.dp, Sq.Green, CircleShape).padding(3.dp).clip(CircleShape).background(Sq.Green),
        )
    }
}

@Composable
private fun itemsLabel(count: Int): String = t(
    "$count ${ruPlural(count, "товар", "товара", "товаров")}",
    "$count тауар",
    "$count ${if (count == 1) "item" else "items"}",
)

/**
 * «Заказ оформлен» после оплаты — по макету, присланному отдельно:
 * шапка «Оплата», кот с галочкой, где и когда забирать, карта
 * и «Перейти к заказам».
 */
@Composable
fun OrderPlacedScreen(
    orders: List<Order>,
    venueImages: Map<String, String>,
    onClose: () -> Unit,
    onOpenOrders: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val places = remember(orders) { orders.map { it.listing }.distinctBy { it.venueKey } }
    Column(modifier.fillMaxSize().background(Color.White).statusBarsPadding().navigationBarsPadding()) {
        SqTopBar(
            title = t("Оплата", "Төлем", "Payment"),
            navIcon = SqUi.Close,
            onNav = onClose,
            navDescription = t("Закрыть", "Жабу", "Close"),
        )
        Column(
            Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = Sq.Gutter),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Spacer(Modifier.height(16.dp))
            CatWithCheck()
            Spacer(Modifier.height(16.dp))
            Text(t("Заказ оформлен", "Тапсырыс рәсімделді", "Order placed"), color = Sq.Ink, fontSize = 20.sp, fontWeight = SqMedium)
            Spacer(Modifier.height(8.dp))
            Text(
                t(
                    "Заберите заказ в указанное время —\nQR-код уже ждёт в разделе «Заказы».",
                    "Тапсырысты көрсетілген уақытта алыңыз —\nQR-код «Тапсырыстар» бөлімінде.",
                    "Pick up your order in the time shown —\nthe QR code is waiting in Orders.",
                ),
                color = Sq.Muted, fontSize = 14.sp, lineHeight = 20.sp, textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(16.dp))
            Column(Modifier.fillMaxWidth()) {
                PickupPlaces(places, venueImages)
                Spacer(Modifier.height(8.dp))
                MapPreview(places, Modifier.fillMaxWidth().height(136.dp))
            }
            Spacer(Modifier.height(16.dp))
        }
        SqButton(
            t("Перейти к заказам", "Тапсырыстарға өту", "Go to orders"),
            onClick = onOpenOrders,
            modifier = Modifier.fillMaxWidth().padding(horizontal = Sq.Gutter, vertical = 12.dp),
        )
    }
}

/** Кот, облокотившийся на зелёную галочку, — картинка из макета. */
@Composable
private fun CatWithCheck() {
    Image(
        painterResource(Res.drawable.sq_cat_check),
        contentDescription = null,
        contentScale = ContentScale.Fit,
        modifier = Modifier.size(220.dp),
    )
}
