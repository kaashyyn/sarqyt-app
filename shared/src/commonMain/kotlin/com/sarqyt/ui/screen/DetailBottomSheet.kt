package com.sarqyt.ui.screen

import com.sarqyt.viewmodel.ReviewReportState
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import com.sarqyt.ui.i18n.boxTitle
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sarqyt.platform.openMap
import com.sarqyt.ui.icons.SqIcons
import coil3.compose.AsyncImage
import com.sarqyt.ui.i18n.pickupLabel
import com.sarqyt.ui.i18n.t
import com.sarqyt.ui.i18n.pickupLabel
import com.sarqyt.ui.i18n.title
import com.sarqyt.ui.theme.*
import com.sarqyt.model.City
import com.sarqyt.model.Listing
import com.sarqyt.model.ListingKind
import com.sarqyt.model.MerchantReviews

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DetailBottomSheet(
    listing: Listing,
    isFavourite: Boolean,
    reviews: MerchantReviews?,
    reviewsLoading: Boolean,
    onDismiss: () -> Unit,
    onReserve: () -> Unit,
    onAddToCart: (Int) -> Unit,
    onToggleFavourite: () -> Unit,
    /** Открыть страницу заведения: что у него ещё есть и когда бывает. */
    onOpenVenue: () -> Unit,
    onReportReview: (String) -> Unit,
    reviewReports: ReviewReportState = ReviewReportState(),
    sheetState: SheetState
) {
    val isDark = LocalDarkTheme.current
    val surface = if (isDark) DarkCard else SlateCard
    val text = if (isDark) DarkText else SlateText
    val muted = if (isDark) DarkTextMuted else SlateTextMuted
    val maxQuantity = minOf(listing.bagsLeft, com.sarqyt.viewmodel.MAX_QTY_PER_BOX)
    var quantity by remember(listing.id) { mutableStateOf(1) }
    LaunchedEffect(listing.bagsLeft) { quantity = quantity.coerceIn(1, maxQuantity.coerceAtLeast(1)) }
    // Высота шторки считается от окна, а не от входящих ограничений.
    //
    // Раньше было fillMaxHeight(0.94f) плюс свой navigationBarsPadding().
    // На iOS ограничения и системные отступы шторки меняются, пока она
    // выезжает, — вместе с ними менялась её высота, а значит и точка,
    // куда шторка едет. Она догоняла новую точку, та снова сдвигалась,
    // и карточка бокса дёргалась вверх-вниз. Нижний системный отступ
    // шторка и так добавляет сама.
    val windowHeight = with(LocalDensity.current) { LocalWindowInfo.current.containerSize.height.toDp() }
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState, containerColor = surface, shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp)) {
        Column(Modifier.fillMaxWidth().height(windowHeight * 0.9f).padding(horizontal = 16.dp)) {
        // Без «резиновой» прокрутки: на iOS она спорила с жестом самой
        // шторки — тянешь список, а едет вся карточка.
        CompositionLocalProvider(LocalOverscrollFactory provides null) {
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onDismiss) { Icon(SqIcons.ArrowBack, t("Назад", "Артқа", "Back")) }
                Text(t("О боксе", "Бокс туралы", "About the box"), Modifier.weight(1f), fontSize = 20.sp, fontWeight = FontWeight.Bold, color = text)
                IconButton(onClick = onToggleFavourite) { Icon(if (isFavourite) SqIcons.Favorite else SqIcons.FavoriteBorder, t("Избранное", "Таңдаулы", "Favourite"), tint = sarqytAccent()) }
            }
            AsyncImage(listing.imageUrl, listing.boxTitle(), contentScale = ContentScale.Crop, modifier = Modifier.fillMaxWidth().height(220.dp).clip(RoundedCornerShape(20.dp)))
            Text(listing.boxTitle(), color = text, fontSize = 22.sp, fontWeight = FontWeight.ExtraBold)
            Text(if (listing.soldOut) t("Распродано", "Сатылып кетті", "Sold out") else t("Осталось ${listing.bagsLeft}", "${listing.bagsLeft} қалды", "${listing.bagsLeft} left"), color = sarqytAccent(), fontSize = 12.sp, modifier = Modifier.background(SarqytGreenExtraLight, CircleShape).padding(horizontal = 12.dp, vertical = 6.dp))
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("${listing.price.formatTenge()} ₸", color = sarqytAccent(), fontWeight = FontWeight.ExtraBold, fontSize = 28.sp)
                if (listing.oldPrice > listing.price) {
                    Text("${listing.oldPrice.formatTenge()} ₸", color = muted, textDecoration = TextDecoration.LineThrough)
                    Text("−${listing.discountPercent}%", color = sarqytAccent(), fontWeight = FontWeight.Bold)
                }
            }
            Row(Modifier.fillMaxWidth().border(1.dp, if (isDark) DarkBorder else SlateBorder, RoundedCornerShape(16.dp)).clip(RoundedCornerShape(16.dp)).clickable(onClick = onOpenVenue).padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(listing.name, color = text, fontWeight = FontWeight.Bold)
                    Text("${listing.pickupLabel()} • ${listing.address}", color = muted, fontSize = 12.sp)
                }
                Icon(SqIcons.ChevronRight, null, tint = sarqytAccent())
            }
            if (listing.description.isNotBlank()) Text(listing.description, color = muted, fontSize = 14.sp, lineHeight = 21.sp)
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(t("Количество", "Саны", "Quantity"), Modifier.weight(1f), color = text, fontWeight = FontWeight.Bold)
                OutlinedIconButton(onClick = { quantity-- }, enabled = quantity > 1) { Icon(SqIcons.Remove, t("Уменьшить", "Азайту", "Decrease")) }
                Text(quantity.toString(), Modifier.padding(horizontal = 16.dp), color = text, fontWeight = FontWeight.Bold, fontSize = 20.sp)
                FilledIconButton(onClick = { quantity++ }, enabled = quantity < maxQuantity) { Icon(SqIcons.Add, t("Увеличить", "Көбейту", "Increase")) }
            }
            if (listing.serviceFee > 0) Text(t("Сервисный сбор: ${(listing.serviceFee * quantity).formatTenge()} ₸", "Қызмет ақысы: ${(listing.serviceFee * quantity).formatTenge()} ₸", "Service fee: ${(listing.serviceFee * quantity).formatTenge()} ₸"), fontSize = 12.sp, color = muted)
            ReviewsSection(reviews = reviews, loading = reviewsLoading, isDark = isDark, onReport = onReportReview, reportState = reviewReports)
        }
        }
            HorizontalDivider(color = if (isDark) DarkBorder else SlateBorder)
            Spacer(Modifier.height(12.dp))
            Button(onClick = { onAddToCart(quantity) }, enabled = !listing.soldOut, modifier = Modifier.fillMaxWidth().heightIn(min = 54.dp), shape = RoundedCornerShape(14.dp), colors = ButtonDefaults.buttonColors(containerColor = SarqytGreenDark, contentColor = Color.White)) {
                Text(t("Добавить в корзину", "Себетке қосу", "Add to cart"), Modifier.weight(1f), fontWeight = FontWeight.Bold)
                Text("${(listing.totalPrice * quantity).formatTenge()} ₸", fontWeight = FontWeight.Bold)
            }
            Spacer(Modifier.height(12.dp))
        }
    }
}
