package com.sarqyt.ui.screen

import androidx.compose.foundation.LocalOverscrollFactory
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SheetState
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import coil3.compose.AsyncImage
import com.sarqyt.model.Listing
import com.sarqyt.model.ListingKind
import com.sarqyt.model.MerchantReviews
import com.sarqyt.model.Review
import com.sarqyt.platform.MapFocus
import com.sarqyt.platform.PlatformMap
import com.sarqyt.platform.nowEpochSeconds
import com.sarqyt.platform.openMap
import com.sarqyt.ui.i18n.boxTitle
import com.sarqyt.ui.i18n.t
import com.sarqyt.ui.icons.SqUi
import com.sarqyt.ui.theme.Sq
import com.sarqyt.ui.theme.sqSheetHeight
import com.sarqyt.ui.theme.SqSheetInsets
import com.sarqyt.ui.theme.SqButton
import com.sarqyt.ui.theme.SqChevron
import com.sarqyt.ui.theme.SqDiscountBadge
import com.sarqyt.ui.theme.SqGrayButton
import com.sarqyt.ui.theme.SqInfoRow
import com.sarqyt.ui.theme.SqLeftBadge
import com.sarqyt.ui.theme.SqMedium
import com.sarqyt.ui.theme.SqRating
import com.sarqyt.ui.theme.SqStars
import com.sarqyt.ui.theme.SqVenueAvatar

/**
 * Карточка товара шторкой почти во весь экран: фото с крестиком
 * и сердцем, цена со скидкой, окно выдачи, заведение с картой,
 * отзывы и закреплённая снизу кнопка «В корзину».
 *
 * Кнопки «Купить сразу» в макете нет: всё идёт через корзину, и
 * оформление одно — из неё.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ItemSheet(
    listing: Listing,
    venueImage: String?,
    isFavourite: Boolean,
    inCart: Int,
    reviews: MerchantReviews?,
    sheetState: SheetState,
    onDismiss: () -> Unit,
    onAddToCart: (quantity: Int) -> Unit,
    onToggleFavourite: () -> Unit,
    onOpenVenue: () -> Unit,
) {
    // Закрываем, только когда шторка уехала вниз: если убрать её из
    // композиции сразу, она пропадает за один кадр без анимации.
    // Действие — только когда шторка действительно уехала: если её на ходу
    // подхватили пальцем, hide() отменяется и действие не выполняется.
    // Одно закрытие за раз — два быстрых нажатия не добавят товар дважды.
    // Колбэки берутся свежие: за время анимации товар мог обновиться.
    val scope = rememberCoroutineScope()
    val dismiss by rememberUpdatedState(onDismiss)
    val addToCart by rememberUpdatedState(onAddToCart)
    val openVenue by rememberUpdatedState(onOpenVenue)
    var closing by remember { mutableStateOf(false) }
    val closeThen: (() -> Unit) -> Unit = { action ->
        if (!closing) {
            closing = true
            scope.launch {
                try {
                    sheetState.hide()
                    action()
                } finally {
                    closing = false
                }
            }
        }
    }
    // Карта MapKit — самый тяжёлый кусок карточки. Создаём её, когда шторка
    // доехала: иначе первый кадр открытия занят картой и анимация выезда
    // теряет кадры. Раз появившись, карта остаётся и при перетаскивании.
    var mapReady by remember(listing.id) { mutableStateOf(false) }
    LaunchedEffect(listing.id) {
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
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
                ItemPhoto(listing, isFavourite, { closeThen { dismiss() } }, onToggleFavourite)
                Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(listing.boxTitle(), color = Sq.Ink, fontSize = 20.sp, lineHeight = 26.sp, fontWeight = SqMedium)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text("${listing.price.formatTenge()} ₸", color = Sq.Ink, fontSize = 24.sp, fontWeight = SqMedium)
                            if (listing.oldPrice > listing.price) {
                                Text("${listing.oldPrice.formatTenge()} ₸", color = Sq.Muted, fontSize = 16.sp, textDecoration = TextDecoration.LineThrough)
                            }
                            SqDiscountBadge(listing.discountPercent)
                        }
                        SqRating(listing.rating, listing.reviewCount)
                    }
                    val description = listing.description.ifBlank {
                        if (listing.kind == ListingKind.SURPRISE_BOX) t(
                            "Состав заранее неизвестен: заведение соберёт то, что осталось к концу дня.",
                            "Құрамы алдын ала белгісіз: мекеме күн соңында қалғанын жинайды.",
                            "Contents are a surprise: the venue packs what is left at the end of the day.",
                        ) else ""
                    }
                    if (description.isNotBlank()) {
                        Text(description, color = Sq.Muted, fontSize = 14.sp, lineHeight = 22.sp)
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        SqInfoRow(SqUi.Clock, listing.windowText(), Modifier.weight(1f), fontSize = 16.sp, weight = SqMedium)
                        SqLeftBadge(listing.bagsLeft, large = true)
                    }
                    if (listing.serviceFee > 0) {
                        Text(
                            t(
                                "К цене добавится сервисный сбор ${listing.serviceFee.formatTenge()} ₸",
                                "Бағаға ${listing.serviceFee.formatTenge()} ₸ сервистік алым қосылады",
                                "A ${listing.serviceFee.formatTenge()} ₸ service fee is added",
                            ),
                            color = Sq.Muted, fontSize = 12.sp,
                        )
                    }
                }
                Spacer(Modifier.height(20.dp))
                VenueBlock(listing, venueImage, mapReady) { closeThen { openVenue() } }
                Spacer(Modifier.height(20.dp))
                ReviewsBlock(listing, reviews)
                if (listing.sellerName.isNotBlank()) {
                    Text(
                        t("Продавец: ", "Сатушы: ", "Seller: ") + listing.sellerName +
                            if (listing.sellerBin.isNotBlank()) t(", БИН/ИИН ", ", БСН/ЖСН ", ", BIN ") + listing.sellerBin else "",
                        color = Sq.Muted, fontSize = 12.sp,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                    )
                }
                Spacer(Modifier.height(12.dp))
            }
            BuyBar(listing, inCart) { qty -> closeThen { addToCart(qty) } }
        } }
    }
}

@Composable
private fun ItemPhoto(listing: Listing, isFavourite: Boolean, onClose: () -> Unit, onFavourite: () -> Unit) {
    Box(Modifier.fillMaxWidth().height(241.dp).padding(10.dp)) {
        Box(Modifier.fillMaxSize().clip(RoundedCornerShape(24.dp)).background(Sq.Field)) {
            AsyncImage(listing.imageUrl, listing.boxTitle(), contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
            Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.05f)))
        }
        PhotoButton(Modifier.align(Alignment.TopStart).padding(8.dp), onClose) {
            Icon(SqUi.Close, t("Закрыть", "Жабу", "Close"), tint = Sq.Ink, modifier = Modifier.size(24.dp))
        }
        PhotoButton(Modifier.align(Alignment.TopEnd).padding(8.dp), onFavourite) {
            Icon(
                if (isFavourite) SqUi.Heart else SqUi.HeartOutline,
                if (isFavourite) t("Убрать из любимых", "Сүйіктілерден алу", "Remove from favourites") else t("В любимые", "Сүйіктілерге", "Add to favourites"),
                tint = if (isFavourite) Sq.Red else Sq.Ink,
                modifier = Modifier.size(22.dp),
            )
        }
    }
}

@Composable
private fun PhotoButton(modifier: Modifier, onClick: () -> Unit, content: @Composable () -> Unit) {
    Box(
        modifier.size(36.dp).clip(RoundedCornerShape(10.dp)).background(Color.White).clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { content() }
}

@Composable
private fun VenueBlock(listing: Listing, venueImage: String?, mapReady: Boolean, onOpenVenue: () -> Unit) {
    Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
            Modifier.clip(RoundedCornerShape(8.dp)).clickable(onClick = onOpenVenue).padding(vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            SqVenueAvatar(listing.name, venueImage, size = 20.dp)
            Text(listing.name, color = Sq.Ink, fontSize = 14.sp, fontWeight = SqMedium)
            SqChevron(rotation = 90f, size = 18.dp)
        }
        SqInfoRow(SqUi.Location, listing.address)
        val mapModifier = Modifier.fillMaxWidth().height(117.dp)
        if (mapReady) {
            MapPreview(remember(listing) { listOf(listing) }, mapModifier)
        } else {
            // То же место и тот же фон, что у карты: когда она появится,
            // ничего не сдвинется.
            Box(mapModifier.clip(Sq.Shape).background(Sq.Field))
        }
        SqMapButton(listing, Modifier.fillMaxWidth())
    }
}

/**
 * Маленькая карта с метками. Жесты ей не нужны — в списке они спорили
 * бы с прокруткой, — поэтому поверх лежит прозрачный слой, который
 * открывает маршрут в системных картах.
 */
@Composable
internal fun MapPreview(listings: List<Listing>, modifier: Modifier = Modifier) {
    if (listings.isEmpty()) return
    val focus = remember(listings.map { it.id }) { MapFocus.of(listings) }
    Box(modifier.clip(Sq.Shape).background(Sq.Field)) {
        PlatformMap(
            listings = listings,
            focus = focus,
            selected = null,
            onMarkerClick = {},
            modifier = Modifier.fillMaxSize(),
        )
        Box(
            Modifier.fillMaxSize().clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
            ) {
                val first = listings.first()
                openMap(first.lat, first.lng, first.name)
            },
        )
    }
}

@Composable
private fun ReviewsBlock(listing: Listing, reviews: MerchantReviews?) {
    val list = reviews?.reviews.orEmpty().filter { !it.hidden && it.text.isNotBlank() }
    val rating = reviews?.rating?.takeIf { (reviews.count) > 0 } ?: listing.rating
    val count = reviews?.count ?: listing.reviewCount
    if (count <= 0 && list.isEmpty()) return
    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(t("Отзывы", "Пікірлер", "Reviews"), color = Sq.Ink, fontSize = 16.sp, fontWeight = SqMedium, modifier = Modifier.weight(1f))
        SqRating(rating, count)
    }
    if (list.isNotEmpty()) {
        Spacer(Modifier.height(8.dp))
        LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(list, key = { it.id }) { review -> ReviewCard(review) }
        }
    }
}

@Composable
private fun ReviewCard(review: Review) {
    Column(
        Modifier
            .width(260.dp)
            .clip(Sq.Shape)
            .border(1.dp, Sq.Divider, Sq.Shape)
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(verticalAlignment = Alignment.Top) {
            Column(Modifier.weight(1f)) {
                Text(review.authorName.ifBlank { t("Гость", "Қонақ", "Guest") }, color = Sq.Ink, fontSize = 14.sp, fontWeight = SqMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(relativeDay(review.createdAt), color = Sq.Muted, fontSize = 12.sp)
            }
            SqStars(review.rating)
        }
        Text(review.text, color = Sq.Ink, fontSize = 14.sp, lineHeight = 20.sp, maxLines = 4, overflow = TextOverflow.Ellipsis)
    }
}

/** «сегодня», «вчера», «5 дн. назад». */
@Composable
@ReadOnlyComposable
internal fun relativeDay(epochSeconds: Long): String {
    if (epochSeconds <= 0) return ""
    val days = ((nowEpochSeconds() - epochSeconds) / 86_400).coerceAtLeast(0)
    return when (days) {
        0L -> t("сегодня", "бүгін", "today")
        1L -> t("вчера", "кеше", "yesterday")
        else -> t("$days дн. назад", "$days күн бұрын", "$days days ago")
    }
}

/** Низ шторки: цена со сбором и «В корзину» с выбором количества. */
@Composable
private fun BuyBar(listing: Listing, inCart: Int, onAdd: (Int) -> Unit) {
    val limit = (listing.bagsLeft - inCart).coerceAtLeast(0)
    var qty by remember(listing.id) { mutableIntStateOf(1) }
    Row(
        Modifier
            .fillMaxWidth()
            .shadow(25.dp, RoundedCornerShape(topStart = 12.dp, topEnd = 12.dp), ambientColor = Color(0x2E8F8F8F), spotColor = Color(0x2E8F8F8F))
            .background(Color.White, RoundedCornerShape(topStart = 12.dp, topEnd = 12.dp))
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text("${(listing.totalPrice * qty).formatTenge()} ₸", color = Sq.GreenPrice, fontSize = 20.sp, fontWeight = SqMedium)
            if (listing.oldPrice > listing.price) {
                Text("${(listing.oldPrice * qty).formatTenge()} ₸", color = Sq.Muted, fontSize = 14.sp, textDecoration = TextDecoration.LineThrough)
            }
        }
        if (limit > 1) {
            QtyStepper(qty, onMinus = { if (qty > 1) qty-- }, onPlus = { if (qty < limit) qty++ }, modifier = Modifier.padding(end = 12.dp))
        }
        SqButton(
            text = when {
                listing.soldOut -> t("Разобрали", "Бітті", "Sold out")
                limit == 0 -> t("Уже в корзине", "Себетте бар", "In your cart")
                else -> t("В корзину", "Себетке", "Add to cart")
            },
            onClick = { onAdd(qty.coerceAtMost(limit)) },
            enabled = limit > 0,
            icon = SqUi.Basket,
            modifier = Modifier.width(179.dp),
        )
    }
}

/** «− 1 +» из корзины и карточки товара. */
@Composable
internal fun QtyStepper(qty: Int, onMinus: () -> Unit, onPlus: () -> Unit, modifier: Modifier = Modifier, plusEnabled: Boolean = true) {
    Row(modifier, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        StepButton(SqUi.Minus, t("Меньше", "Азырақ", "Less"), onMinus, enabled = true)
        Text(qty.toString(), color = Sq.Ink, fontSize = 14.sp, fontWeight = SqMedium, modifier = Modifier.width(20.dp), textAlign = androidx.compose.ui.text.style.TextAlign.Center)
        StepButton(SqUi.Plus, t("Больше", "Көбірек", "More"), onPlus, enabled = plusEnabled)
    }
}

@Composable
private fun StepButton(icon: androidx.compose.ui.graphics.vector.ImageVector, description: String, onClick: () -> Unit, enabled: Boolean) {
    Box(
        Modifier
            .size(28.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(Sq.Field)
            .clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, description, tint = if (enabled) Sq.Ink else Sq.Muted, modifier = Modifier.size(18.dp))
    }
}
