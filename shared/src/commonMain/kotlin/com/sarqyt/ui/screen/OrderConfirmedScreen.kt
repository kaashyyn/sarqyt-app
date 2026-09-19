package com.sarqyt.ui.screen

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sarqyt.model.Order
import com.sarqyt.platform.MapFocus
import com.sarqyt.platform.PlatformMap
import com.sarqyt.platform.openMap
import com.sarqyt.ui.i18n.pickupLabel
import com.sarqyt.ui.i18n.t
import com.sarqyt.ui.icons.SqIcons
import com.sarqyt.ui.theme.*

/**
 * «Заказ оформлен!» — первое, что человек видит после подтверждения оплаты.
 *
 * Раньше вместо него мелькало окно «Открываем ваш билет…» и сразу
 * открывался QR. Но за едой идут позже, и в эту минуту важнее «когда»
 * и «куда», чем код: код ждёт во вкладке «Заказы».
 *
 * [order] может ещё не прийти — список заказов перечитывается с сервера.
 * Тогда экран показывает номер и подтверждение, а детали дорисует сам.
 */
@Composable
fun OrderConfirmedScreen(
    orderId: String,
    order: Order?,
    onShowOnMap: () -> Unit,
    onHome: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val isDark = LocalDarkTheme.current
    val onBg = if (isDark) DarkText else SlateText
    val muted = if (isDark) DarkTextMuted else SlateTextMuted
    val border = if (isDark) DarkBorder else SlateBorder
    val surface = if (isDark) DarkCard else SlateCard
    val accent = sarqytAccent()
    val reveal = remember(orderId) { Animatable(0f) }
    LaunchedEffect(orderId) { reveal.animateTo(1f, tween(450)) }

    Column(
        modifier
            .fillMaxSize()
            .background(if (isDark) DarkBackground else SlateBackground)
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(horizontal = 16.dp),
    ) {
        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState()),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Spacer(Modifier.height(32.dp))
            Box(
                Modifier.size(80.dp).graphicsLayer {
                    alpha = reveal.value
                    scaleX = 0.7f + 0.3f * reveal.value
                    scaleY = scaleX
                }.clip(CircleShape).background(if (isDark) DarkSurfaceAlt else SarqytGreenExtraLight),
                contentAlignment = Alignment.Center,
            ) { Icon(SqIcons.Check, null, tint = accent, modifier = Modifier.size(40.dp)) }
            Spacer(Modifier.height(20.dp))
            Text(t("Заказ оформлен!", "Тапсырыс рәсімделді!", "Order placed!"), color = onBg, fontSize = 26.sp, fontWeight = FontWeight.ExtraBold, textAlign = TextAlign.Center)
            Spacer(Modifier.height(8.dp))
            Text(t("Номер заказа: #$orderId", "Тапсырыс нөмірі: #$orderId", "Order number: #$orderId"), color = muted, fontSize = 15.sp, textAlign = TextAlign.Center)
            Spacer(Modifier.height(24.dp))

            if (order != null) {
                val listing = order.listing
                Column(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(20.dp))
                        .background(surface)
                        .border(1.dp, border, RoundedCornerShape(20.dp))
                        .padding(16.dp),
                ) {
                    Text(t("ВРЕМЯ ПОЛУЧЕНИЯ", "АЛУ УАҚЫТЫ", "PICKUP TIME"), color = muted, fontSize = 12.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.5.sp)
                    Text(listing.pickupLabel(), color = accent, fontSize = 18.sp, fontWeight = FontWeight.ExtraBold)
                    HorizontalDivider(color = border, modifier = Modifier.padding(vertical = 12.dp))
                    Text(t("АДРЕС ЗАВЕДЕНИЯ", "МЕКЕМЕ МЕКЕНЖАЙЫ", "VENUE ADDRESS"), color = muted, fontSize = 12.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.5.sp)
                    Text(listing.name, color = onBg, fontSize = 17.sp, fontWeight = FontWeight.ExtraBold)
                    Text(listing.address, color = muted, fontSize = 14.sp)
                    HorizontalDivider(color = border, modifier = Modifier.padding(vertical = 12.dp))
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .height(110.dp)
                            .clip(RoundedCornerShape(16.dp)),
                    ) {
                        PlatformMap(
                            listings = listOf(listing),
                            focus = MapFocus(listing.lat, listing.lng, 900.0),
                            selected = listing,
                            onMarkerClick = {},
                            modifier = Modifier.fillMaxSize(),
                        )
                        Box(
                            Modifier
                                .align(Alignment.BottomEnd)
                                .padding(10.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(surface)
                                .clickable { openMap(listing.lat, listing.lng, listing.name) }
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                        ) {
                            Text(t("Открыть в 2ГИС", "2ГИС-те ашу", "Open in 2GIS"), color = onBg, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            } else {
                CircularProgressIndicator(color = accent, modifier = Modifier.size(28.dp))
            }
            Spacer(Modifier.height(16.dp))
        }

        OutlinedButton(
            onClick = onShowOnMap,
            enabled = order != null,
            shape = RoundedCornerShape(50),
            border = BorderStroke(1.dp, accent),
            modifier = Modifier.fillMaxWidth().height(52.dp),
        ) {
            Text(t("Показать на карте", "Картадан көрсету", "Show on map"), color = accent, fontSize = 16.sp, fontWeight = FontWeight.Bold)
        }
        TextButton(onClick = onHome, modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp)) {
            Text(t("Вернуться на главную", "Басты бетке оралу", "Back to home"), color = muted, fontSize = 15.sp, fontWeight = FontWeight.Bold)
        }
    }
}
