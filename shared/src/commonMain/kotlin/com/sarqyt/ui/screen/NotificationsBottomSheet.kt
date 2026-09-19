package com.sarqyt.ui.screen

import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sarqyt.ui.icons.SqIcons
import com.sarqyt.model.Order
import com.sarqyt.model.Listing
import com.sarqyt.model.OrderStatus
import com.sarqyt.ui.i18n.t
import com.sarqyt.ui.theme.*

/**
 * Уведомления.
 *
 * Push-канала в продукте пока нет, поэтому панель не выдумывает
 * сообщения, а показывает то, что действительно знает приложение:
 * заказы, которые ждут человека в заведении, и недавно закрытые.
 * Пустой список — честное «пока тихо», а не выдуманная активность.
 *
 * @param notificationsEnabled выключены в профиле — говорим об этом прямо,
 *   иначе пустая панель читается как «уведомлений нет»
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NotificationsBottomSheet(
    orders: List<Order>,
    newBoxes: List<Listing> = emptyList(),
    notificationsEnabled: Boolean,
    sheetState: SheetState,
    onDismiss: () -> Unit,
    onOpenOrders: () -> Unit
) {
    val isDark = LocalDarkTheme.current
    val surface = if (isDark) DarkCard else SlateCard
    val onSurface = if (isDark) DarkText else SlateText
    val muted = if (isDark) DarkTextMuted else SlateTextMuted
    val subtle = if (isDark) DarkTextLight else SlateTextLight
    val border = if (isDark) DarkBorder else SlateBorder
    val nested = if (isDark) DarkSurfaceAlt else SlateBackground

    val active = orders.filter { it.status == OrderStatus.ACTIVE }
    val closed = orders.filter { it.status == OrderStatus.PICKED_UP || it.status == OrderStatus.NO_SHOW }
        .take(3)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = surface,
        shape = RoundedCornerShape(topStart = 32.dp, topEnd = 32.dp),
        dragHandle = { BottomSheetDefaults.DragHandle(color = border) }
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp)
                .padding(bottom = 32.dp)
        ) {
            Text(
                t("Уведомления", "Хабарламалар", "Notifications"),
                color = onSurface,
                fontSize = 22.sp,
                fontWeight = FontWeight.ExtraBold
            )
            Spacer(Modifier.height(4.dp))
            Text(
                if (notificationsEnabled) {
                    t(
                        "Напоминания о заказах, которые пора забрать.",
                        "Алатын уақыты келген тапсырыстар туралы еске салу.",
                        "Reminders about orders it is time to pick up.",
                    )
                } else {
                    t(
                        "Уведомления выключены в профиле — здесь остаются только напоминания о заказах.",
                        "Хабарламалар профильде өшірілген — мұнда тек тапсырыс еске салулары қалады.",
                        "Notifications are off in your profile — only order reminders stay here.",
                    )
                },
                color = muted,
                fontSize = 13.sp,
                lineHeight = 18.sp
            )
            Spacer(Modifier.height(20.dp))

            newBoxes.forEach { listing ->
                NotificationRow(
                    icon = SqIcons.Storefront,
                    accent = true,
                    title = t("Новые боксы: ${listing.name}", "Жаңа бокстар: ${listing.name}", "New boxes: ${listing.name}"),
                    body = listing.pickupTime,
                    nested = nested, onSurface = onSurface, muted = muted, border = border,
                )
                Spacer(Modifier.height(10.dp))
            }
            if (active.isEmpty() && closed.isEmpty() && newBoxes.isEmpty()) {
                EmptyNotifications(nested = nested, onSurface = onSurface, muted = muted, subtle = subtle)
            } else {
                active.forEach { order ->
                    NotificationRow(
                        icon = SqIcons.Schedule,
                        accent = true,
                        title = t(
                            "Заберите заказ из ${order.listing.name}",
                            "${order.listing.name} тапсырысын алыңыз",
                            "Pick up your order from ${order.listing.name}",
                        ),
                        body = t(
                            "Сегодня с ${order.listing.pickupTime} · код ${order.id}",
                            "Бүгін ${order.listing.pickupTime} бастап · код ${order.id}",
                            "Today from ${order.listing.pickupTime} · code ${order.id}",
                        ),
                        nested = nested,
                        onSurface = onSurface,
                        muted = muted,
                        border = border
                    )
                    Spacer(Modifier.height(10.dp))
                }
                closed.forEach { order ->
                    NotificationRow(
                        icon = SqIcons.Storefront,
                        accent = false,
                        title = if (order.status == OrderStatus.PICKED_UP) {
                            t(
                                "Заказ получен: ${order.listing.name}",
                                "Тапсырыс алынды: ${order.listing.name}",
                                "Order picked up: ${order.listing.name}",
                            )
                        } else {
                            t(
                                "Заказ не забрали: ${order.listing.name}",
                                "Тапсырыс алынбады: ${order.listing.name}",
                                "Order not collected: ${order.listing.name}",
                            )
                        },
                        body = order.date,
                        nested = nested,
                        onSurface = onSurface,
                        muted = muted,
                        border = border
                    )
                    Spacer(Modifier.height(10.dp))
                }

                if (active.isNotEmpty()) {
                    Spacer(Modifier.height(10.dp))
                    Button(
                        onClick = onOpenOrders,
                        modifier = Modifier.fillMaxWidth().height(52.dp),
                        shape = RoundedCornerShape(18.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (isDark) SarqytGreenBright else SarqytGreen,
                            // Тот же почти-чёрный, что и на кнопках сайта:
                            // белый на зелёном не проходит по контрасту.
                            contentColor = Color(0xFF04140F)
                        )
                    ) {
                        Text(t("Открыть билеты", "Билеттерді ашу", "Open tickets"), fontWeight = FontWeight.ExtraBold, fontSize = 15.sp)
                    }
                }
            }

            Spacer(Modifier.navigationBarsPadding().height(8.dp))
        }
    }
}

@Composable
private fun NotificationRow(
    icon: ImageVector,
    accent: Boolean,
    title: String,
    body: String,
    nested: Color,
    onSurface: Color,
    muted: Color,
    border: Color
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(nested)
            .border(1.dp, border, RoundedCornerShape(18.dp))
            .padding(14.dp),
        verticalAlignment = Alignment.Top,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Box(
            modifier = Modifier
                .size(38.dp)
                .clip(CircleShape)
                .background(
                    if (accent) sarqytAccent().copy(alpha = 0.16f) else muted.copy(alpha = 0.12f)
                ),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                icon,
                contentDescription = null,
                tint = if (accent) sarqytAccent() else muted,
                modifier = Modifier.size(18.dp)
            )
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(title, color = onSurface, fontSize = 14.sp, fontWeight = FontWeight.Bold, lineHeight = 19.sp)
            Spacer(Modifier.height(2.dp))
            Text(body, color = muted, fontSize = 12.5.sp)
        }
    }
}

@Composable
private fun EmptyNotifications(nested: Color, onSurface: Color, muted: Color, subtle: Color) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(nested)
            .padding(vertical = 36.dp, horizontal = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            modifier = Modifier
                .size(56.dp)
                .clip(CircleShape)
                .background(muted.copy(alpha = 0.12f)),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                SqIcons.NotificationsNone,
                contentDescription = null,
                tint = muted,
                modifier = Modifier.size(26.dp)
            )
        }
        Spacer(Modifier.height(14.dp))
        Text(t("Пока тихо", "Әзірге тыныш", "All quiet"), color = onSurface, fontSize = 16.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(4.dp))
        Text(
            t(
                "Забронируйте бокс — напомним, когда придёт время его забрать.",
                "Бокс брондаңыз — алатын уақыты келгенде еске саламыз.",
                "Reserve a box — we will remind you when it is time to collect it.",
            ),
            color = subtle,
            fontSize = 13.sp,
            lineHeight = 18.sp,
            textAlign = TextAlign.Center
        )
    }
}
