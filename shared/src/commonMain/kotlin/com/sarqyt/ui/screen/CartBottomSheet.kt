package com.sarqyt.ui.screen

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.sarqyt.ui.icons.SqIcons
import com.sarqyt.ui.i18n.pickupLabel
import com.sarqyt.ui.i18n.t
import com.sarqyt.ui.i18n.boxTitle
import com.sarqyt.ui.theme.*
import com.sarqyt.viewmodel.CartLine
import com.sarqyt.viewmodel.CheckoutProgress

/**
 * Корзина.
 *
 * До неё бокс можно было купить только по одному: открыть карточку,
 * оплатить, вернуться, открыть следующую. По дороге домой человек берёт
 * и выпечку, и кофе, и на сайте это давно можно было сделать одним
 * заходом — в приложении нет.
 *
 * Оплата всё равно идёт по одному боксу: у каждого свой резерв на
 * сервере и свой код выдачи. Корзина избавляет от повторного поиска
 * между покупками, а не подменяет собой платёж.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CartBottomSheet(
    lines: List<CartLine>,
    total: Int,
    /** Не null — оформление уже идёт; список в этот момент не трогают. */
    checkout: CheckoutProgress?,
    onSetQty: (Int, Int) -> Unit,
    onRemove: (Int) -> Unit,
    onClear: () -> Unit,
    onCheckout: () -> Unit,
    onDismiss: () -> Unit,
    sheetState: SheetState,
    demoMode: Boolean = false,
) {
    val isDark = LocalDarkTheme.current
    val surface = if (isDark) DarkCard else SlateCard
    val onSurface = if (isDark) DarkText else SlateText
    val muted = if (isDark) DarkTextMuted else SlateTextMuted
    val border = if (isDark) DarkBorder else SlateBorder
    val busy = checkout != null

    ModalBottomSheet(
        // Пока идёт оплата, шторку не закрываем свайпом: за ней очередь
        // из боксов, и уход с экрана посреди неё выглядел бы как отмена,
        // которой не было.
        onDismissRequest = { if (!busy) onDismiss() },
        sheetState = sheetState,
        shape = RoundedCornerShape(topStart = 32.dp, topEnd = 32.dp),
        containerColor = surface,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp)
                .padding(bottom = 28.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    t("Корзина", "Себет", "Cart"),
                    color = onSurface,
                    fontSize = 24.sp,
                    fontWeight = FontWeight.ExtraBold,
                    modifier = Modifier.weight(1f),
                )
                if (lines.isNotEmpty() && !busy) {
                    TextButton(onClick = onClear) {
                        Text(
                            t("Очистить", "Тазалау", "Clear"),
                            color = muted,
                            fontWeight = FontWeight.Bold,
                            fontSize = 14.sp,
                        )
                    }
                }
            }

            if (lines.isEmpty()) {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(vertical = 40.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Icon(
                        SqIcons.ShoppingCart,
                        contentDescription = null,
                        tint = if (isDark) DarkTextLight else SlateTextLight,
                        modifier = Modifier.size(40.dp),
                    )
                    Text(
                        t("Пока пусто", "Әзірге бос", "Nothing here yet"),
                        color = onSurface,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(top = 14.dp),
                    )
                    Text(
                        t(
                            "Добавляйте боксы с витрины — оплатить можно все сразу.",
                            "Витринадан бокс қосыңыз — бәрін бірден төлеуге болады.",
                            "Add boxes from the storefront — pay for them in one go.",
                        ),
                        color = muted,
                        fontSize = 13.sp,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.padding(top = 6.dp),
                    )
                }
                return@Column
            }

            Column(
                modifier = Modifier
                    .heightIn(max = 380.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                lines.groupBy { it.listing.venueKey }.values.forEach { venueLines ->
                    Text(venueLines.first().listing.name, color = onSurface, fontWeight = FontWeight.Bold, fontSize = 15.sp, modifier = Modifier.padding(top = 12.dp, bottom = 4.dp))
                    venueLines.forEach { line ->
                    CartRow(
                        line = line,
                        enabled = !busy,
                        onSetQty = { qty -> onSetQty(line.listing.id, qty) },
                        onRemove = { onRemove(line.listing.id) },
                    )
                    }
                }
            }

            Spacer(Modifier.height(18.dp))
            Column(Modifier.fillMaxWidth().border(1.dp, border, RoundedCornerShape(20.dp)).padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(t("Детали оплаты", "Төлем мәліметтері", "Payment details"), color = muted, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(t("Боксы", "Бокстар", "Boxes"), color = muted)
                    Text("${lines.sumOf { it.listing.price * it.qty }.formatTenge()} ₸", color = onSurface)
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(t("Сервисный сбор", "Қызмет ақысы", "Service fee"), color = muted)
                    Text("${lines.sumOf { it.listing.serviceFee * it.qty }.formatTenge()} ₸", color = onSurface)
                }
                HorizontalDivider(color = border)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(t("Итого к оплате", "Төлеуге барлығы", "Total to pay"), color = onSurface, fontWeight = FontWeight.Bold)
                    Text("${total.formatTenge()} ₸", color = sarqytAccent(), fontWeight = FontWeight.ExtraBold, fontSize = 18.sp)
                }
            }

            Spacer(Modifier.height(14.dp))
            Button(
                onClick = onCheckout,
                enabled = !busy,
                modifier = Modifier.fillMaxWidth().height(56.dp),
                shape = RoundedCornerShape(18.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = if (demoMode) SarqytGreenDark else KaspiRed,
                    contentColor = Color.White,
                    disabledContainerColor = if (isDark) SarqytGreenDarker else SarqytGreen.copy(alpha = 0.4f),
                ),
            ) {
                if (!demoMode) { KaspiMark(); Spacer(Modifier.width(10.dp)) }
                Text(
                    text = if (checkout != null) {
                        t(
                            "Оплачиваем ${checkout.done + 1} из ${checkout.total}…",
                            "${checkout.total} ішінен ${checkout.done + 1} төленуде…",
                            "Paying ${checkout.done + 1} of ${checkout.total}…",
                        )
                    } else {
                        if (demoMode) t("Демо: оформить без оплаты", "Демо: төлемсіз рәсімдеу", "Demo: reserve without payment") else t("Оформить с Kaspi.kz", "Kaspi.kz арқылы рәсімдеу", "Check out with Kaspi.kz")
                    },
                    fontWeight = FontWeight.Bold,
                    fontSize = 15.sp,
                )
            }
            if (busy) {
                Text(
                    t(
                        "Каждый бокс оплачивается отдельно — у него свой код выдачи.",
                        "Әр бокс бөлек төленеді — оның өз коды бар.",
                        "Each box is paid separately — every one has its own pickup code.",
                    ),
                    color = muted,
                    fontSize = 12.sp,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth().padding(top = 10.dp),
                )
            }
        }
    }
}

@Composable
private fun CartRow(
    line: CartLine,
    enabled: Boolean,
    onSetQty: (Int) -> Unit,
    onRemove: () -> Unit,
) {
    val isDark = LocalDarkTheme.current
    val onSurface = if (isDark) DarkText else SlateText
    val muted = if (isDark) DarkTextMuted else SlateTextMuted
    val border = if (isDark) DarkBorder else SlateBorder
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .border(1.dp, border, RoundedCornerShape(20.dp))
            .padding(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        AsyncImage(
            model = line.listing.imageUrl,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.size(56.dp).clip(RoundedCornerShape(14.dp)),
        )
        Column(
            modifier = Modifier.weight(1f).padding(horizontal = 12.dp),
        ) {
            Text(
                line.listing.boxTitle(),
                color = onSurface,
                fontSize = 14.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                "${line.listing.name} · ${line.listing.pickupLabel()}",
                color = muted,
                fontSize = 11.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                "${(line.listing.totalPrice * line.qty).formatTenge()} ₸",
                color = sarqytAccent(),
                fontSize = 14.sp,
                fontWeight = FontWeight.ExtraBold,
            )
        }
        QtyButton(SqIcons.Remove, enabled) {
            if (line.qty <= 1) onRemove() else onSetQty(line.qty - 1)
        }
        Text(
            line.qty.toString(),
            color = onSurface,
            fontSize = 15.sp,
            fontWeight = FontWeight.ExtraBold,
            textAlign = TextAlign.Center,
            modifier = Modifier.width(28.dp),
        )
        // Больше, чем осталось у заведения, взять нельзя: остаток —
        // единственное, что стоит между корзиной и отказом на кассе.
        QtyButton(SqIcons.Add, enabled && line.qty < line.listing.bagsLeft) {
            onSetQty(line.qty + 1)
        }
    }
}

@Composable
private fun QtyButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    val isDark = LocalDarkTheme.current
    val accent = sarqytAccent()
    Box(
        modifier = Modifier
            .size(32.dp)
            .clip(CircleShape)
            .background(if (isDark) DarkSurfaceAlt else SlateBackground)
            .clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            icon,
            contentDescription = null,
            tint = if (enabled) accent else (if (isDark) DarkTextLight else SlateTextLight),
            modifier = Modifier.size(16.dp),
        )
    }
}
