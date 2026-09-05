package com.sarqyt.ui.screen

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sarqyt.platform.openMap
import com.sarqyt.ui.icons.SqIcons
import coil3.compose.AsyncImage
import com.sarqyt.ui.i18n.t
import com.sarqyt.ui.theme.*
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
    onAddToCart: () -> Unit,
    onToggleFavourite: () -> Unit,
    onReportReview: (String) -> Unit,
    sheetState: SheetState
) {
    val isDark = LocalDarkTheme.current
    val surface = if (isDark) DarkCard else SlateCard
    val onSurface = if (isDark) DarkText else SlateText
    val muted = if (isDark) DarkTextMuted else SlateTextMuted
    val subtle = if (isDark) DarkTextLight else SlateTextLight
    val border = if (isDark) DarkBorder else SlateBorder
    val inputBg = if (isDark) DarkSurfaceAlt else SlateBackground

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        shape = RoundedCornerShape(topStart = 32.dp, topEnd = 32.dp),
        containerColor = surface
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
        ) {
            // Hero image
            Box(
                modifier = Modifier
                    .padding(horizontal = 24.dp)
                    .fillMaxWidth()
                    .height(190.dp)
                    .clip(RoundedCornerShape(20.dp))
            ) {
                AsyncImage(
                    model = listing.imageUrl,
                    contentDescription = listing.name,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Brush.verticalGradient(colors = listOf(Color.Transparent, Color.Black.copy(alpha = 0.7f))))
                )
                Text(
                    text = listing.category.displayName,
                    color = Color.White,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(16.dp)
                        .clip(RoundedCornerShape(20.dp))
                        .background(Color.White.copy(alpha = 0.2f))
                        .border(1.dp, Color.White.copy(alpha = 0.3f), RoundedCornerShape(20.dp))
                        .padding(horizontal = 12.dp, vertical = 4.dp)
                )
            }

            Spacer(Modifier.height(20.dp))

            // Публичный профиль заведения: как в Wolt/Glovo, покупатель
            // сразу видит, кто отвечает за бокс, а не только название блюда.
            Row(
                modifier = Modifier
                    .padding(horizontal = 24.dp)
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(18.dp))
                    .background(if (isDark) DarkSurfaceAlt else Color.White.copy(alpha = 0.72f))
                    .border(1.dp, border, RoundedCornerShape(18.dp))
                    .padding(12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                AsyncImage(
                    model = listing.imageUrl,
                    contentDescription = listing.name,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .size(52.dp)
                        .clip(CircleShape),
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        "ПРОФИЛЬ ЗАВЕДЕНИЯ",
                        color = muted,
                        fontSize = 9.sp,
                        fontWeight = FontWeight.ExtraBold,
                        letterSpacing = 1.sp,
                    )
                    Text(
                        listing.name,
                        color = onSurface,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.ExtraBold,
                        maxLines = 1,
                    )
                    Text(
                        "${listing.category.displayName} • ${listing.city}",
                        color = subtle,
                        fontSize = 12.sp,
                        maxLines = 1,
                    )
                }
                Icon(
                    SqIcons.CheckCircle,
                    contentDescription = "Проверенное заведение",
                    tint = sarqytAccent(),
                    modifier = Modifier.size(22.dp),
                )
            }

            Spacer(Modifier.height(16.dp))

            // Name + rating
            Row(
                modifier = Modifier.padding(horizontal = 24.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top
            ) {
                Text(
                    text = listing.headline,
                    fontWeight = FontWeight.ExtraBold,
                    fontSize = 24.sp,
                    color = onSurface,
                    lineHeight = 28.sp,
                    modifier = Modifier.weight(1f)
                )
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(12.dp))
                        .background(if (isDark) SarqytGreenDarker else SarqytGreenExtraLight)
                        .border(1.dp, if (isDark) SarqytGreenDark else SarqytGreenLight, RoundedCornerShape(12.dp))
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Icon(SqIcons.Star, contentDescription = null, tint = SarqytGreen, modifier = Modifier.size(16.dp))
                    // Рейтинг приходит с сервера (Merchants.rating) и уже
                    // рисуется так на сайте. Здесь стоял литерал «4.8»:
                    // у заведения с оценкой 4.4 приложение показывало 4.8.
                    //
                    // Без отзывов цифры нет совсем: 4.8 у нового заведения —
                    // значение по умолчанию в базе, а не оценка покупателей.
                    val count = reviews?.count ?: listing.reviewCount
                    if (count > 0) {
                        Text(
                            listing.rating.formatOneDecimal(),
                            color = sarqytAccent(),
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            "($count)",
                            color = sarqytAccent().copy(alpha = 0.7f),
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium,
                        )
                    } else {
                        Text(
                            t("Нет отзывов", "Пікір жоқ", "No reviews"),
                            color = sarqytAccent(),
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium,
                        )
                    }
                }
            }

            // Адрес открывает карту: за боксом надо дойти, а переписывать
            // адрес руками в 2ГИС никто не станет. Строка выглядит ссылкой —
            // акцентный цвет и стрелка, — иначе по ней не нажмут.
            Row(
                modifier = Modifier
                    .padding(horizontal = 16.dp, vertical = 4.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .clickable { openMap(listing.lat, listing.lng, listing.name) }
                    .padding(horizontal = 8.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Icon(SqIcons.LocationOn, contentDescription = null, tint = sarqytAccent(), modifier = Modifier.size(16.dp))
                // Заголовок у позиции занят её названием, поэтому заведение
                // подставляется к адресу: иначе непонятно, к кому идти.
                Text(
                    if (listing.kind == ListingKind.ITEM) "${listing.name}, ${listing.address}" else listing.address,
                    color = sarqytAccent(),
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Icon(
                    SqIcons.ChevronRight,
                    contentDescription = t("Открыть на карте", "Картадан ашу", "Open in maps"),
                    tint = sarqytAccent(),
                    modifier = Modifier.size(16.dp),
                )
            }

            // Surprise bag box
            Row(
                modifier = Modifier
                    .padding(horizontal = 24.dp)
                    .padding(top = 8.dp)
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(20.dp))
                    .background(if (isDark) Color(0xFF1C1608) else Color(0xFFFFFBEB))
                    .border(1.dp, if (isDark) Color(0xFF78350F) else Color(0xFFFDE68A), RoundedCornerShape(20.dp))
                    .padding(16.dp),
                horizontalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(if (isDark) Color(0xFF291A00) else Color(0xFFFEF3C7)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(SqIcons.CardGiftcard, contentDescription = null, tint = Color(0xFFD97706), modifier = Modifier.size(24.dp))
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        if (listing.kind == ListingKind.ITEM) listing.title else t("Пакет-Сюрприз", "Сюрприз-бокс", "Surprise box"),
                        fontWeight = FontWeight.Bold,
                        color = if (isDark) Color(0xFFFCD34D) else Color(0xFF78350F),
                        fontSize = 14.sp,
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(listing.description, color = if (isDark) Color(0xFFFBBF24).copy(alpha = 0.7f) else Color(0xFF92400E).copy(alpha = 0.8f), fontSize = 12.sp, lineHeight = 18.sp)
                }
            }

            // Pickup time + bags left
            Row(
                modifier = Modifier
                    .padding(horizontal = 24.dp, vertical = 16.dp)
                    .fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Box(
                        modifier = Modifier.size(40.dp).clip(CircleShape).background(inputBg),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(SqIcons.AccessTime, contentDescription = null, tint = muted, modifier = Modifier.size(20.dp))
                    }
                    Column {
                        Text(t("ВРЕМЯ ЗАБОРА", "АЛУ УАҚЫТЫ", "PICKUP TIME"), color = subtle, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
                        Text(listing.pickupTime, color = onSurface, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                    }
                }
                Column(horizontalAlignment = Alignment.End) {
                    Text(t("ОСТАЛОСЬ", "ҚАЛДЫ", "LEFT"), color = subtle, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
                    Text(
                        text = "${listing.bagsLeft} шт",
                        color = Color(0xFFDC2626),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(Color(0xFFDC2626).copy(alpha = if (isDark) 0.2f else 0.1f))
                            .padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                }
            }

            HorizontalDivider(color = border, modifier = Modifier.padding(horizontal = 24.dp))

            ReviewsSection(
                reviews = reviews,
                loading = reviewsLoading,
                isDark = isDark,
                onReport = onReportReview,
                modifier = Modifier.padding(horizontal = 24.dp, vertical = 18.dp),
            )

            HorizontalDivider(color = border, modifier = Modifier.padding(horizontal = 24.dp))

            // Price + button
            Column(modifier = Modifier.fillMaxWidth().padding(24.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.Bottom
                ) {
                    Column {
                        Text(t("К ОПЛАТЕ", "ТӨЛЕУГЕ", "TO PAY"), color = subtle, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
                        Row(
                            verticalAlignment = Alignment.Bottom,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = "${listing.price.formatTenge()} ₸",
                                color = sarqytAccent(),
                                fontSize = 32.sp,
                                fontWeight = FontWeight.ExtraBold
                            )
                            Text(
                                text = "${listing.oldPrice.formatTenge()} ₸",
                                color = subtle,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Medium,
                                textDecoration = TextDecoration.LineThrough,
                                modifier = Modifier.padding(bottom = 4.dp)
                            )
                        }
                    }
                }
                Spacer(Modifier.height(16.dp))
                Button(
                    onClick = if (listing.bagsLeft > 0) onReserve else ({}),
                    enabled = listing.bagsLeft > 0,
                    modifier = Modifier.fillMaxWidth().height(56.dp),
                    shape = RoundedCornerShape(18.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (isDark) SarqytGreenBright else SarqytGreen,
                        contentColor = Color(0xFF04140F),
                        disabledContainerColor = if (isDark) SarqytGreenDarker else SarqytGreen.copy(alpha = 0.4f)
                    ),
                    elevation = ButtonDefaults.buttonElevation(defaultElevation = 8.dp)
                ) {
                    Text(
                        text = if (listing.bagsLeft > 0) {
                            t("Забронировать", "Брондау", "Reserve")
                        } else {
                            t("Распродано", "Сатылып кетті", "Sold out")
                        },
                        fontWeight = FontWeight.Bold,
                        fontSize = 17.sp
                    )
                }

                // Второй ряд — то, что не оформляет заказ прямо сейчас:
                // отложить бокс в корзину и запомнить заведение.
                Spacer(Modifier.height(10.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    OutlinedButton(
                        onClick = onAddToCart,
                        enabled = listing.bagsLeft > 0,
                        modifier = Modifier.weight(1f).height(50.dp),
                        shape = RoundedCornerShape(16.dp),
                        border = BorderStroke(1.dp, sarqytAccent().copy(alpha = 0.55f)),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = sarqytAccent()),
                    ) {
                        Icon(SqIcons.ShoppingCart, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(
                            t("В корзину", "Себетке", "Add to cart"),
                            fontWeight = FontWeight.Bold,
                            fontSize = 15.sp,
                        )
                    }
                    Box(
                        modifier = Modifier
                            .size(50.dp)
                            .clip(RoundedCornerShape(16.dp))
                            .background(inputBg)
                            .border(1.dp, border, RoundedCornerShape(16.dp))
                            .clickable(onClick = onToggleFavourite),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            if (isFavourite) SqIcons.Favorite else SqIcons.FavoriteBorder,
                            contentDescription = if (isFavourite) {
                                t("Убрать из избранного", "Таңдаулыдан алу", "Remove from favourites")
                            } else {
                                t("В избранное", "Таңдаулыға", "Add to favourites")
                            },
                            tint = if (isFavourite) Color(0xFFFF7257) else muted,
                            modifier = Modifier.size(21.dp),
                        )
                    }
                }
                Spacer(Modifier.height(4.dp))
            }
        }
    }
}
