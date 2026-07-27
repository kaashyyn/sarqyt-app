package com.sarqyt.android.ui.screen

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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccessTime
import androidx.compose.material.icons.filled.Cancel
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ConfirmationNumber
import androidx.compose.material.icons.filled.QrCode2
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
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
import coil.compose.AsyncImage
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel
import com.google.zxing.qrcode.encoder.Encoder
import com.sarqyt.android.ui.theme.*
import com.sarqyt.model.Order
import com.sarqyt.model.OrderStatus

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun OrdersScreen(
    orders: List<Order>,
    onMarkPickedUp: (String) -> Unit = {},
    onCancelOrder: (String) -> Unit = {}
) {
    val isDark = LocalDarkTheme.current
    val bg = if (isDark) DarkBackground else SlateBackground
    val onBg = if (isDark) DarkText else SlateText
    val muted = if (isDark) DarkTextMuted else SlateTextMuted
    val subtle = if (isDark) DarkTextLight else SlateTextLight

    var ticketOrderId by remember { mutableStateOf<String?>(null) }

    // Билет всегда показывает актуальный статус заказа из state
    val currentTicket = ticketOrderId?.let { id -> orders.find { it.id == id } }

    val activeOrders = orders.filter { it.status == OrderStatus.ACTIVE }
    val pastOrders = orders.filter { it.status != OrderStatus.ACTIVE }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(bg)
            .padding(horizontal = 20.dp)
    ) {
        Text(
            text = "Мои спасения",
            fontWeight = FontWeight.ExtraBold,
            fontSize = 30.sp,
            color = onBg,
            modifier = Modifier.padding(top = 16.dp, bottom = 20.dp)
        )

        if (orders.isEmpty()) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(
                        Icons.Default.ConfirmationNumber,
                        contentDescription = null,
                        tint = subtle,
                        modifier = Modifier.size(64.dp)
                    )
                    Spacer(Modifier.height(12.dp))
                    Text("У вас пока нет активных заказов.", color = muted, fontWeight = FontWeight.Medium)
                }
            }
        } else {
            LazyColumn(
                verticalArrangement = Arrangement.spacedBy(16.dp),
                contentPadding = PaddingValues(bottom = 100.dp)
            ) {
                items(activeOrders, key = { it.id }) { order ->
                    OrderCard(order, isDark, onOpenTicket = { ticketOrderId = order.id })
                }
                if (pastOrders.isNotEmpty()) {
                    item(key = "past-header") {
                        Text(
                            "ПРОШЛЫЕ ЗАКАЗЫ",
                            color = subtle,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 1.sp,
                            modifier = Modifier.padding(top = 8.dp)
                        )
                    }
                    items(pastOrders, key = { it.id }) { order ->
                        OrderCard(order, isDark, onOpenTicket = { ticketOrderId = order.id })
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
            onMarkPickedUp = onMarkPickedUp,
            onCancelOrder = onCancelOrder
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun OrderCard(order: Order, isDark: Boolean, onOpenTicket: () -> Unit) {
    val surface = if (isDark) DarkCard else SlateCard
    val onSurface = if (isDark) DarkText else SlateText
    val muted = if (isDark) DarkTextMuted else SlateTextMuted
    val subtle = if (isDark) DarkTextLight else SlateTextLight
    val border = if (isDark) DarkBorder else SlateBorder
    val inputBg = if (isDark) Color(0xFF0F172A) else Color(0xFFF8FAFC)

    val isPast = order.status != OrderStatus.ACTIVE

    Card(
        onClick = onOpenTicket,
        modifier = Modifier
            .fillMaxWidth()
            .alpha(if (isPast) 0.7f else 1f),
        shape = RoundedCornerShape(24.dp),
        colors = CardDefaults.cardColors(containerColor = surface),
        elevation = CardDefaults.cardElevation(defaultElevation = if (isPast) 0.dp else 1.dp)
    ) {
        Column(modifier = Modifier.padding(20.dp)) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 16.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = "Заказ ${order.id}",
                            color = subtle,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 1.sp
                        )
                        StatusBadge(order.status, isDark, compact = true)
                    }
                    Text(
                        text = order.listing.name,
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = 20.sp,
                        color = onSurface,
                        textDecoration = if (order.status == OrderStatus.CANCELLED) TextDecoration.LineThrough else TextDecoration.None
                    )
                }
                Box(modifier = Modifier.size(48.dp).clip(RoundedCornerShape(12.dp))) {
                    AsyncImage(
                        model = order.listing.imageUrl,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                }
            }

            HorizontalDivider(color = border)

            if (!isPast) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(Color(0xFFDC2626).copy(alpha = if (isDark) 0.2f else 0.1f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Icons.Default.AccessTime, contentDescription = null, tint = Color(0xFFDC2626), modifier = Modifier.size(20.dp))
                    }
                    Column {
                        Text("Заберите сегодня в интервале:", color = subtle, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                        Text(order.listing.pickupTime, fontWeight = FontWeight.Bold, fontSize = 18.sp, color = onSurface)
                    }
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(inputBg)
                        .border(1.dp, border, RoundedCornerShape(16.dp))
                        .clickable(onClick = onOpenTicket)
                        .padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    Icon(
                        Icons.Default.QrCode2,
                        contentDescription = "QR код",
                        tint = onSurface,
                        modifier = Modifier.size(48.dp)
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Покажите QR на кассе", color = muted, fontSize = 12.sp)
                        Spacer(Modifier.height(6.dp))
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(if (isDark) SarqytGreenDarker else SarqytGreenExtraLight),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                "Открыть билет →",
                                color = if (isDark) SarqytGreen else SarqytGreenDark,
                                fontWeight = FontWeight.Bold,
                                fontSize = 13.sp,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                            )
                        }
                    }
                }
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(order.date, color = subtle, fontSize = 12.sp)
                    Text(
                        when (order.status) {
                            OrderStatus.PICKED_UP -> "Пакет получен"
                            OrderStatus.CANCELLED -> "Заказ отменён"
                            else -> ""
                        },
                        color = muted, fontSize = 12.sp, fontWeight = FontWeight.Medium
                    )
                }
            }
        }
    }
}

@Composable
private fun StatusBadge(status: OrderStatus, isDark: Boolean, compact: Boolean = false) {
    val (label, fg, bgColor) = when (status) {
        OrderStatus.ACTIVE -> Triple(
            "АКТИВЕН",
            if (isDark) SarqytGreen else SarqytGreenDark,
            if (isDark) SarqytGreenDarker.copy(alpha = 0.5f) else SarqytGreenExtraLight
        )
        OrderStatus.PICKED_UP -> Triple(
            "ПОЛУЧЕН",
            if (isDark) Color(0xFF93C5FD) else Color(0xFF2563EB),
            if (isDark) Color(0xFF1E3A8A).copy(alpha = 0.4f) else Color(0xFFDBEAFE)
        )
        OrderStatus.CANCELLED -> Triple(
            "ОТМЕНЁН",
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
 * Полноэкранный билет: QR-код по order id + человекочитаемый код (как посадочный талон).
 * Статусы: ACTIVE — обычный вид; PICKED_UP — зелёная галка; CANCELLED — серый, текст перечёркнут.
 */
@Composable
private fun TicketDialog(
    order: Order,
    isDark: Boolean,
    onDismiss: () -> Unit,
    onMarkPickedUp: (String) -> Unit,
    onCancelOrder: (String) -> Unit
) {
    val surface = if (isDark) DarkCard else SlateCard
    val onSurface = if (isDark) DarkText else SlateText
    val muted = if (isDark) DarkTextMuted else SlateTextMuted
    val subtle = if (isDark) DarkTextLight else SlateTextLight
    val border = if (isDark) DarkBorder else SlateBorder

    val isCancelled = order.status == OrderStatus.CANCELLED
    val isPickedUp = order.status == OrderStatus.PICKED_UP

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(if (isDark) DarkBackground else SlateBackground)
                .statusBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(vertical = 16.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Билет", fontWeight = FontWeight.ExtraBold, fontSize = 24.sp, color = onSurface)
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .clip(CircleShape)
                        .background(surface)
                        .clickable(onClick = onDismiss),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Default.Close, contentDescription = "Закрыть", tint = muted, modifier = Modifier.size(18.dp))
                }
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(28.dp))
                    .background(surface)
                    .border(1.dp, border, RoundedCornerShape(28.dp))
                    .padding(24.dp)
                    .alpha(if (isCancelled) 0.6f else 1f),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                StatusBadge(order.status, isDark)
                Spacer(Modifier.height(16.dp))

                Text(
                    order.listing.name,
                    fontWeight = FontWeight.ExtraBold,
                    fontSize = 22.sp,
                    color = onSurface,
                    textAlign = TextAlign.Center,
                    textDecoration = if (isCancelled) TextDecoration.LineThrough else TextDecoration.None
                )
                Text(order.listing.address, color = muted, fontSize = 13.sp, textAlign = TextAlign.Center)
                Spacer(Modifier.height(20.dp))

                // QR: белая подложка всегда — сканеру нужен контраст
                Box(
                    modifier = Modifier
                        .size(220.dp)
                        .clip(RoundedCornerShape(20.dp))
                        .background(Color.White)
                        .padding(16.dp),
                    contentAlignment = Alignment.Center
                ) {
                    when {
                        isPickedUp -> Icon(
                            Icons.Default.CheckCircle,
                            contentDescription = "Пакет получен",
                            tint = SarqytGreen,
                            modifier = Modifier.size(96.dp)
                        )
                        isCancelled -> Icon(
                            Icons.Default.Cancel,
                            contentDescription = "Заказ отменён",
                            tint = Color(0xFF94A3B8),
                            modifier = Modifier.size(96.dp)
                        )
                        else -> OrderQrCode(order = order, modifier = Modifier.fillMaxSize())
                    }
                }

                Spacer(Modifier.height(16.dp))

                // Человекочитаемый код — если сканер не сработал
                Text("КОД ЗАКАЗА", color = subtle, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 2.sp)
                Text(
                    order.id,
                    color = if (isCancelled) subtle else SarqytGreenDark,
                    fontSize = 32.sp,
                    fontWeight = FontWeight.Black,
                    letterSpacing = 3.sp,
                    textDecoration = if (isCancelled) TextDecoration.LineThrough else TextDecoration.None
                )

                Spacer(Modifier.height(16.dp))
                HorizontalDivider(color = border)
                Spacer(Modifier.height(16.dp))

                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Column {
                        Text("ВРЕМЯ ЗАБОРА", color = subtle, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
                        Text(order.listing.pickupTime, color = onSurface, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                    }
                    Column(horizontalAlignment = Alignment.End) {
                        Text("ДАТА", color = subtle, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
                        Text(order.date, color = onSurface, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                    }
                }
            }

            Spacer(Modifier.height(16.dp))

            when (order.status) {
                OrderStatus.ACTIVE -> {
                    Text(
                        "Покажите QR-код или назовите код заказа сотруднику заведения",
                        color = muted, fontSize = 13.sp, textAlign = TextAlign.Center, lineHeight = 18.sp
                    )
                    Spacer(Modifier.height(16.dp))
                    // Демо-кнопки смены статуса (в проде статус меняет бэкенд после сканирования)
                    Button(
                        onClick = { onMarkPickedUp(order.id) },
                        modifier = Modifier.fillMaxWidth().height(52.dp),
                        shape = RoundedCornerShape(16.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = SarqytGreen, contentColor = Color.White)
                    ) {
                        Text("Пакет получен ✓", fontWeight = FontWeight.ExtraBold, fontSize = 15.sp)
                    }
                    TextButton(
                        onClick = { onCancelOrder(order.id) },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Отменить заказ", color = Color(0xFFEF4444), fontWeight = FontWeight.Bold, fontSize = 14.sp)
                    }
                }
                OrderStatus.PICKED_UP -> Text(
                    "Пакет получен — спасибо, что спасаете еду! 🌍",
                    color = muted, fontSize = 13.sp, textAlign = TextAlign.Center
                )
                OrderStatus.CANCELLED -> Text(
                    "Заказ отменён. Деньги вернутся в течение 3 рабочих дней.",
                    color = muted, fontSize = 13.sp, textAlign = TextAlign.Center
                )
            }

            Spacer(Modifier.navigationBarsPadding().height(24.dp))
        }
    }
}

/**
 * Настоящий QR заказа. Payload читается любым сканером и содержит код заказа и заведение —
 * на стороне заведения достаточно телефона, отдельное приложение-сканер не нужно.
 * Уровень коррекции M: билет показывают с экрана, бликов хватает.
 */
@Composable
private fun OrderQrCode(order: Order, modifier: Modifier = Modifier) {
    val payload = "SARQYT:${order.id};${order.listing.name}"
    val matrix = remember(payload) {
        runCatching {
            Encoder.encode(
                payload,
                ErrorCorrectionLevel.M,
                mapOf(EncodeHintType.CHARACTER_SET to "UTF-8")
            ).matrix
        }.getOrNull()
    }

    if (matrix == null) {
        // Кодирование не должно ломать экран билета — человекочитаемый код ниже всё равно работает.
        Icon(
            Icons.Default.QrCode2,
            contentDescription = "QR недоступен",
            tint = Color(0xFF94A3B8),
            modifier = modifier
        )
        return
    }

    Canvas(modifier = modifier) {
        val quietZone = 2 // модули отступа: без него сканеры теряют код
        val modules = matrix.width + quietZone * 2
        val cell = size.minDimension / modules
        // Центрируем сетку в доступном квадрате
        val originX = (size.width - cell * modules) / 2 + cell * quietZone
        val originY = (size.height - cell * modules) / 2 + cell * quietZone

        for (row in 0 until matrix.height) {
            for (col in 0 until matrix.width) {
                if (matrix.get(col, row).toInt() == 1) {
                    drawRect(
                        Color.Black,
                        topLeft = Offset(originX + col * cell, originY + row * cell),
                        // +0.5 закрывает щели от округления при рендере
                        size = Size(cell + 0.5f, cell + 0.5f)
                    )
                }
            }
        }
    }
}
