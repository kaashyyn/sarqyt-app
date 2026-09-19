package com.sarqyt.ui.screen

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.Image
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sarqyt.ui.icons.SqIcons
import com.sarqyt.ui.i18n.pickupLabel
import com.sarqyt.ui.i18n.t
import com.sarqyt.ui.theme.*
import com.sarqyt.model.Listing
import com.sarqyt.viewmodel.PendingInvoice
import com.sarqyt.platform.openUrl
import org.jetbrains.compose.resources.painterResource
import sarqyt.shared.generated.resources.Res
import sarqyt.shared.generated.resources.kaspi_official

private const val PAYMENT_SUPPORT_EMAIL_URL =
    "mailto:support@sarqytapp.com?subject=Sarqyt%20App%20%E2%80%94%20%D0%BE%D0%BF%D0%BB%D0%B0%D1%82%D0%B0"

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PaymentBottomSheet(
    listing: Listing,
    isLoading: Boolean,
    /** true, пока не настроен мерчант Kaspi (BuildConfig.KASPI_PAY_URL пуст). */
    demoMode: Boolean,
    /**
     * Заполнено, когда бокс уже зарезервирован и остаётся ждать счёт
     * из Kaspi Pay. Тогда вместо кнопки оплаты показывается номер,
     * на который придёт счёт: платить по ссылке в этом режиме негде.
     */
    pendingInvoice: PendingInvoice?,
    onPay: () -> Unit,
    /** Отказ от уже начатой оплаты: бокс сразу возвращается на витрину. */
    onCancelPayment: () -> Unit,
    onDismiss: () -> Unit,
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
        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
        containerColor = surface
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp)
                .padding(bottom = 32.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Column(
                modifier = Modifier.fillMaxWidth().widthIn(max = 560.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(
                    text = t("Оформление", "Ресімдеу", "Checkout"),
                    fontWeight = FontWeight.ExtraBold,
                    fontSize = 24.sp,
                    lineHeight = 30.sp,
                    color = onSurface,
                    textAlign = TextAlign.Center,
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    text = buildAnnotatedString {
                        append(t("Вы спасаете пакет из ", "Сіз мына жерден бокс құтқарасыз: ", "You are saving a box from "))
                        pushStyle(SpanStyle(fontWeight = FontWeight.Bold, color = onSurface))
                        append(listing.name)
                        pop()
                    },
                    color = muted,
                    fontSize = 14.sp,
                    lineHeight = 20.sp,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(16.dp))

            // В демо-режиме прямо говорим, что списания не будет — иначе это ввод в заблуждение.
            if (demoMode) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(Color(0xFFF59E0B).copy(alpha = 0.12f))
                        .border(
                            1.dp,
                            Color(0xFFF59E0B).copy(alpha = 0.5f),
                            RoundedCornerShape(12.dp)
                        )
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        SqIcons.Info,
                        contentDescription = null,
                        tint = Color(0xFFD97706),
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        t(
                            "Демо-режим: деньги не списываются, пакет бронируется в приложении",
                            "Демо-режим: ақша алынбайды, бокс қосымшада брондалады",
                            "Demo mode: no money is charged, the box is reserved in the app",
                        ),
                        color = Color(0xFFD97706),
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Medium
                    )
                }

                Spacer(Modifier.height(16.dp))
            }

            // Price breakdown
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(20.dp))
                    .background(inputBg)
                    .border(1.dp, border, RoundedCornerShape(20.dp))
                    .padding(16.dp)
            ) {
                PriceRow(t("Стоимость", "Құны", "Price"), "${listing.price.formatTenge()} ₸", onSurface, muted)
                Spacer(Modifier.height(8.dp))
                // Цена за сервис приходит вместе с боксом и уже посчитана
                // сервером от его цены. Раньше здесь стоял «Эко-сбор 0 ₸»,
                // а итог равнялся цене бокса — человек видел одну сумму,
                // а списывалась другая, больше.
                PriceRow(t("Сервисный сбор", "Қызмет ақысы", "Service fee"), "${listing.serviceFee.formatTenge()} ₸", sarqytAccent(), muted)
                HorizontalDivider(modifier = Modifier.padding(vertical = 12.dp), color = border)
                PriceRow(
                    label = if (demoMode) {
                        t("Итого за пакет", "Бокс үшін барлығы", "Total for the box")
                    } else {
                        t("Итого к оплате", "Төлеуге барлығы", "Total to pay")
                    },
                    value = "${listing.totalPrice.formatTenge()} ₸",
                    valueColor = sarqytAccent(),
                    labelColor = onSurface,
                    labelBold = true,
                    valueFontSize = 22
                )
            }

            Spacer(Modifier.height(20.dp))

            if (pendingInvoice != null) {
                AwaitingInvoice(
                    invoice = pendingInvoice,
                    onSurface = onSurface,
                    muted = muted,
                    subtle = subtle,
                    border = border,
                    inputBg = inputBg,
                    cancelling = isLoading,
                    onDismiss = onDismiss,
                    onCancelPayment = onCancelPayment,
                )
                return@Column
            }

            Button(
                onClick = onPay,
                enabled = !isLoading,
                modifier = Modifier.fillMaxWidth().height(56.dp),
                shape = RoundedCornerShape(18.dp),
                colors = if (demoMode) ButtonDefaults.buttonColors(
                    containerColor = SarqytGreen,
                    // Белый на зелёном — 2.5:1, ниже порога читаемости.
                    // На сайте у брендовых кнопок текст почти чёрный.
                    contentColor = Color(0xFF04140F),
                    disabledContainerColor = SarqytGreen.copy(alpha = 0.6f)
                ) else ButtonDefaults.buttonColors(
                    containerColor = KaspiRed,
                    contentColor = Color.White,
                    disabledContainerColor = KaspiRed.copy(alpha = 0.55f),
                    disabledContentColor = Color.White.copy(alpha = 0.8f),
                ),
                elevation = ButtonDefaults.buttonElevation(defaultElevation = 0.dp)
            ) {
                val contentColor = if (demoMode) Color(0xFF04140F) else Color.White
                if (isLoading) {
                    CircularProgressIndicator(modifier = Modifier.size(24.dp), color = contentColor, strokeWidth = 2.5.dp)
                    Spacer(Modifier.width(12.dp))
                    Text(t("Обработка…", "Өңделуде…", "Processing…"), fontWeight = FontWeight.ExtraBold, fontSize = 16.sp)
                } else if (demoMode) {
                    // Без интеграции с Kaspi не показываем его брендинг — кнопка честно бронирует.
                    Text(t("Забронировать пакет", "Боксты брондау", "Reserve the box"), fontWeight = FontWeight.ExtraBold, fontSize = 16.sp)
                } else {
                    KaspiMark()
                    Spacer(Modifier.width(12.dp))
                    Text(t("Оплатить с Kaspi.kz", "Kaspi.kz арқылы төлеу", "Pay with Kaspi.kz"), fontWeight = FontWeight.ExtraBold, fontSize = 16.sp)
                }
            }

            TextButton(onClick = onDismiss, modifier = Modifier.fillMaxWidth()) {
                Text(t("Отмена", "Болдырмау", "Cancel"), color = subtle, fontWeight = FontWeight.Bold, fontSize = 16.sp)
            }
            TextButton(onClick = { openUrl(PAYMENT_SUPPORT_EMAIL_URL) }, modifier = Modifier.fillMaxWidth()) {
                Icon(SqIcons.MailOutline, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(t("Связаться с поддержкой", "Қолдау қызметіне жазу", "Contact support"), fontWeight = FontWeight.Bold)
            }
            }
        }
    }
}

/**
 * Ожидание счёта в Kaspi Pay.
 *
 * Кнопки «Оплатить» здесь нет намеренно: счёт выставляет человек из
 * заведения на номер покупателя, и ссылки, по которой можно заплатить
 * самому, не существует. Нарисовать её значило бы отправить человека
 * в никуда — до этого экран в таком режиме просто не открывался.
 */
@Composable
private fun AwaitingInvoice(
    invoice: PendingInvoice,
    onSurface: Color,
    muted: Color,
    subtle: Color,
    border: Color,
    inputBg: Color,
    cancelling: Boolean,
    onDismiss: () -> Unit,
    onCancelPayment: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(inputBg)
            .border(1.dp, border, RoundedCornerShape(20.dp))
            .padding(20.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Surface(color = KaspiRed, shape = RoundedCornerShape(12.dp)) {
            Row(Modifier.padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                KaspiMark()
                Spacer(Modifier.width(8.dp))
                Text("Kaspi.kz", color = Color.White, fontWeight = FontWeight.ExtraBold, fontSize = 15.sp)
            }
        }
        Spacer(Modifier.height(14.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            CircularProgressIndicator(modifier = Modifier.size(18.dp), color = sarqytAccent(), strokeWidth = 2.dp)
            Spacer(Modifier.width(10.dp))
            Text(t("Ждём счёт в Kaspi.kz", "Kaspi.kz-те шотты күтудеміз", "Waiting for the Kaspi.kz invoice"), fontWeight = FontWeight.ExtraBold, fontSize = 16.sp, color = onSurface)
        }

        Spacer(Modifier.height(12.dp))
        Text(
            t(
                "Счёт на ${invoice.amount.formatTenge()} ${invoice.currencySymbol} придёт в приложение Kaspi.kz на номер",
                "${invoice.amount.formatTenge()} ${invoice.currencySymbol} шоты Kaspi.kz қолданбасына мына нөмірге келеді",
                "An invoice for ${invoice.amount.formatTenge()} ${invoice.currencySymbol} will arrive in the Kaspi.kz app for the number",
            ),
            color = muted,
            fontSize = 13.sp
        )
        Spacer(Modifier.height(4.dp))
        Text(invoice.phone, fontWeight = FontWeight.Bold, fontSize = 18.sp, color = onSurface)

        Spacer(Modifier.height(12.dp))
        Text(
            t(
                "Бокс уже отложен за вами. Оплатите счёт — заказ и код выдачи появятся сами.",
                "Бокс сізге қойылды. Шотты төлеңіз — тапсырыс пен беру коды өзі пайда болады.",
                "The box is already held for you. Pay the invoice — the order and pickup code appear on their own.",
            ),
            color = muted,
            fontSize = 13.sp
        )

        if (invoice.expiresInMinutes > 0) {
            Spacer(Modifier.height(8.dp))
            Text(
                t(
                    "Если счёт не оплатить за ${invoice.expiresInMinutes} мин, бокс вернётся на витрину",
                    "Шот ${invoice.expiresInMinutes} мин ішінде төленбесе, бокс витринаға қайтады",
                    "If the invoice is not paid within ${invoice.expiresInMinutes} min, the box returns to the storefront",
                ),
                color = subtle,
                fontSize = 11.sp
            )
        }
    }

    TextButton(onClick = onDismiss, modifier = Modifier.fillMaxWidth()) {
        Text(t("Свернуть", "Жию", "Collapse"), color = subtle, fontWeight = FontWeight.Bold, fontSize = 16.sp)
    }
    TextButton(onClick = onCancelPayment, enabled = !cancelling, modifier = Modifier.fillMaxWidth()) {
        Text(t("Отменить оплату", "Төлемнен бас тарту", "Cancel payment"), color = subtle, fontWeight = FontWeight.Bold, fontSize = 16.sp)
    }
    TextButton(onClick = { openUrl(PAYMENT_SUPPORT_EMAIL_URL) }, modifier = Modifier.fillMaxWidth()) {
        Icon(SqIcons.MailOutline, contentDescription = null, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(8.dp))
        Text(t("Связаться с поддержкой", "Қолдау қызметіне жазу", "Contact support"), fontWeight = FontWeight.Bold)
    }
}

/** Официальный значок приложения Kaspi.kz из карточки Kaspi Bank в App Store. */
@Composable
internal fun KaspiMark() {
    Image(
        painter = painterResource(Res.drawable.kaspi_official),
        contentDescription = "Kaspi.kz",
        modifier = Modifier.size(28.dp).clip(RoundedCornerShape(8.dp)),
    )
}

@Composable
private fun PriceRow(
    label: String,
    value: String,
    valueColor: Color,
    labelColor: Color,
    labelBold: Boolean = false,
    valueFontSize: Int = 14
) {
    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(
            label,
            color = labelColor,
            fontSize = 14.sp,
            lineHeight = 20.sp,
            fontWeight = if (labelBold) FontWeight.Bold else FontWeight.Normal,
            modifier = Modifier.weight(1f).padding(end = 12.dp),
        )
        Text(
            value,
            color = valueColor,
            fontSize = valueFontSize.sp,
            lineHeight = (valueFontSize + 4).sp,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.End,
        )
    }
}
