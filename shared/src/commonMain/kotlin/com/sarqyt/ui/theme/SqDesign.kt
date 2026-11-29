package com.sarqyt.ui.theme

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sarqyt.ui.i18n.t
import com.sarqyt.ui.icons.SqUi
import org.jetbrains.compose.resources.DrawableResource
import org.jetbrains.compose.resources.painterResource

/**
 * Дизайн-система редизайна ноября 2026 (макет Figma «Sarqyt app»).
 *
 * Цвета и размеры сняты с макета: зелёный `Main` #00AF54, текст #171717,
 * вторичный #9CA4AF, подложка полей #F8F8F8, скругления 12 dp, кнопки
 * высотой 52 dp. Шрифт макета (Graphik LCG) коммерческий и в сборку не
 * входит — используется системный с теми же кеглями и насыщенностью
 * Medium, что и в макете.
 *
 * Экраны собираются из этих кирпичей, а не из Material-компонентов
 * напрямую: так кнопка, поле или пустое состояние выглядят одинаково
 * на каждом экране, и правка одного места меняет все.
 */
/**
 * Высота содержимого шторки во весь рост — от окна, а не от входящих
 * ограничений, и всегда с запасом под статус-баром и нижним отступом.
 *
 * Шторка Material3 даёт содержимому отступ сверху тем больше, чем глубже
 * она заехала под статус-бар (`consumeWindowInsets(top = offset)` плюс
 * `windowInsetsPadding(safeDrawing)`). Если шторка выше места под
 * статус-баром — на iPhone с «островом» это 0.9 экрана + 34 pt снизу
 * против экрана минус 59 pt сверху, — она заезжает под него, от отступа
 * становится выше, её точка остановки сдвигается, анимация догоняет новую
 * точку, отступ снова меняется — и карточка без касаний качается вверх-вниз.
 * Поэтому высота ограничена местом между статус-баром и нижним отступом,
 * а шторки с такой высотой передают [SqSheetInsets] (без верхнего отступа).
 *
 * `fillMaxHeight` внутри шторки по той же причине нельзя: её ограничения
 * меняются, пока она выезжает.
 */
@Composable
fun sqSheetHeight(fraction: Float = 0.9f): Dp {
    val density = LocalDensity.current
    val window = with(density) { LocalWindowInfo.current.containerSize.height.toDp() }
    val insets = WindowInsets.safeDrawing
    val top = with(density) { insets.getTop(this).toDp() }
    val bottom = with(density) { insets.getBottom(this).toDp() }
    return minOf(window * fraction, window - top - bottom - SheetTopGap).coerceAtLeast(0.dp)
}

/** Сколько видно экрана над шторкой во весь рост, под статус-баром. */
private val SheetTopGap = 8.dp

/**
 * Отступы содержимого шторки: только снизу. Верхний отступ у Material3
 * зависит от положения шторки и раскачивает её — см. [sqSheetHeight].
 * Снизу отступ постоянный: шторка прижата к низу экрана.
 */
val SqSheetInsets: @Composable () -> WindowInsets = { WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom) }

object Sq {
    /** Карточки лент на главной. */
    val CardShape = androidx.compose.foundation.shape.RoundedCornerShape(16.dp)
    val Green = Color(0xFF00AF54)
    /** Ссылки «Все» и мелкий зелёный текст: на 1–2 тона темнее основной заливки. */
    val GreenText = Color(0xFF009B46)
    /** Итоговая цена у кнопки «В корзину» и «Оплатить». */
    val GreenPrice = Color(0xFF09BC5E)
    val Mint = Color(0xFFEBFFF4)
    val DiscountBg = Color(0xFFE5FFDD)
    val DiscountText = Color(0xFF0AA04E)
    val Ink = Color(0xFF171717)
    val Muted = Color(0xFF9CA4AF)
    val Field = Color(0xFFF8F8F8)
    val Divider = Color(0xFFF2F2F2)
    /** Невыбранная вкладка нижней панели. */
    val TabIdle = Color(0xFF4B5563)
    /** Рамка плавающей нижней панели. */
    val BarBorder = Color(0xFFF0F0F0)
    /** Мягкая тень плавающих элементов. */
    val SoftShadow = Color(0x22000000)
    val Red = Color(0xFFF33636)
    val Disabled = Color(0xFFD9D9D9)
    val DisabledText = Color(0xFF9CA4AF)
    val Star = Color(0xFF00AF54)
    val StarEmpty = Color(0xFFE5E7EB)
    val Scrim = Color(0x85151515)

    val Radius = 12.dp
    val Shape = RoundedCornerShape(12.dp)
    val SheetShape = RoundedCornerShape(topStart = 32.dp, topEnd = 32.dp)
    val Gutter = 20.dp
}

/** Medium из макета: им набрано почти всё, Regular — только описания и подписи. */
val SqMedium = FontWeight.Medium

/** Основная кнопка: зелёная, 52 dp, текст 16 Medium. */
@Composable
fun SqButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    loading: Boolean = false,
    icon: ImageVector? = null,
    container: Color = Sq.Green,
    content: Color = Color.White,
) {
    val active = enabled && !loading
    Row(
        modifier = modifier
            .height(52.dp)
            .clip(Sq.Shape)
            .background(if (enabled) container else Sq.Disabled)
            .clickable(enabled = active, onClick = onClick)
            .padding(horizontal = 16.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (loading) {
            CircularProgressIndicator(color = content, strokeWidth = 2.dp, modifier = Modifier.size(20.dp))
        } else {
            if (icon != null) {
                Icon(icon, null, tint = if (enabled) content else Sq.DisabledText, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(8.dp))
            }
            Text(
                text,
                color = if (enabled) content else Color.White,
                fontSize = 16.sp,
                fontWeight = SqMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/** Серая кнопка из карточек: «Подробнее об адресе», «Об маршруте», «Связаться». */
@Composable
fun SqGrayButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, icon: ImageVector? = null) {
    Row(
        modifier = modifier
            .height(44.dp)
            .clip(Sq.Shape)
            .background(Sq.Field)
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) {
            Icon(icon, null, tint = Sq.Ink, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
        }
        Text(text, color = Sq.Ink, fontSize = 14.sp, fontWeight = SqMedium, maxLines = 1)
    }
}

/**
 * Шапка экрана: заголовок 20 Medium по центру, слева — закрыть или назад,
 * справа — необязательное действие. Высота 56 dp, как в макете.
 */
@Composable
fun SqTopBar(
    title: String,
    modifier: Modifier = Modifier,
    navIcon: ImageVector? = null,
    onNav: (() -> Unit)? = null,
    navDescription: String? = null,
    actionIcon: ImageVector? = null,
    onAction: (() -> Unit)? = null,
    actionDescription: String? = null,
    actionTint: Color = Sq.Muted,
    leading: (@Composable () -> Unit)? = null,
) {
    Box(modifier.fillMaxWidth().height(56.dp).padding(horizontal = 12.dp)) {
        when {
            leading != null -> Box(Modifier.align(Alignment.CenterStart)) { leading() }
            navIcon != null && onNav != null -> SqIconButton(
                navIcon, navDescription, onNav, Modifier.align(Alignment.CenterStart), tint = Sq.Muted,
            )
        }
        Text(
            title,
            color = Sq.Ink,
            fontSize = 20.sp,
            fontWeight = SqMedium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
            modifier = Modifier.align(Alignment.Center).padding(horizontal = 48.dp),
        )
        if (actionIcon != null && onAction != null) {
            SqIconButton(actionIcon, actionDescription, onAction, Modifier.align(Alignment.CenterEnd), tint = actionTint)
        }
    }
}

/** Кнопка-иконка 40 dp без ряби Material: в макете у иконок шапки нет подложки. */
@Composable
fun SqIconButton(
    icon: ImageVector,
    description: String?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    tint: Color = Sq.Ink,
    size: Dp = 24.dp,
) {
    Box(
        modifier
            .size(40.dp)
            .clip(CircleShape)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, description, tint = tint, modifier = Modifier.size(size))
    }
}

/** Иконка «назад» — шеврон макета, повёрнутый влево. */
val SqBackIcon: ImageVector get() = SqUi.ChevronUp

/** Шеврон, повёрнутый на нужный угол: в макете один и тот же chevron-up служит всем стрелкам. */
@Composable
fun SqChevron(rotation: Float, tint: Color = Sq.Muted, size: Dp = 24.dp, modifier: Modifier = Modifier) {
    Icon(SqUi.ChevronUp, null, tint = tint, modifier = modifier.size(size).rotate(rotation))
}

/** Кнопка «назад» в шапке. */
@Composable
fun SqBackButton(onClick: () -> Unit, modifier: Modifier = Modifier) {
    Box(
        modifier.size(40.dp).clip(CircleShape).clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        SqChevron(rotation = -90f, tint = Sq.Muted)
    }
}

/** Поле ввода макета: серая подложка #F8F8F8, 52 dp, текст 16 Medium. */
@Composable
fun SqTextField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier,
    keyboardType: KeyboardType = KeyboardType.Text,
    keyboardActions: KeyboardActions = KeyboardActions.Default,
    imeAction: androidx.compose.ui.text.input.ImeAction = androidx.compose.ui.text.input.ImeAction.Next,
    enabled: Boolean = true,
    leading: ImageVector? = null,
    trailing: (@Composable () -> Unit)? = null,
    height: Dp = 52.dp,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(height)
            .clip(Sq.Shape)
            .background(Sq.Field)
            .padding(horizontal = if (leading != null) 10.dp else 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (leading != null) {
            Icon(leading, null, tint = Sq.Muted, modifier = Modifier.size(24.dp))
            Spacer(Modifier.width(10.dp))
        }
        Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
            if (value.isEmpty()) {
                Text(placeholder, color = Sq.Muted, fontSize = 16.sp, fontWeight = SqMedium, maxLines = 1)
            }
            BasicTextField(
                value = value,
                onValueChange = onValueChange,
                enabled = enabled,
                singleLine = true,
                textStyle = TextStyle(color = Sq.Ink, fontSize = 16.sp, fontWeight = SqMedium),
                cursorBrush = SolidColor(Sq.Green),
                keyboardOptions = KeyboardOptions(keyboardType = keyboardType, imeAction = imeAction),
                keyboardActions = keyboardActions,
                modifier = Modifier.fillMaxWidth(),
            )
        }
        trailing?.invoke()
    }
}

/**
 * Вкладки с подчёркиванием: «Активные / История». Активная — чёрный
 * текст и зелёная черта 2 dp, неактивная — серый текст и тонкая серая.
 */
@Composable
fun SqUnderlineTabs(labels: List<String>, selected: Int, onSelect: (Int) -> Unit, modifier: Modifier = Modifier) {
    Row(modifier.fillMaxWidth()) {
        labels.forEachIndexed { index, label ->
            val active = index == selected
            Column(
                Modifier
                    .weight(1f)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                    ) { onSelect(index) },
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(
                    label,
                    color = if (active) Sq.Ink else Sq.Muted,
                    fontSize = 16.sp,
                    fontWeight = SqMedium,
                    modifier = Modifier.padding(vertical = 10.dp),
                )
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(if (active) 2.dp else 1.dp)
                        .background(if (active) Sq.Green else Sq.Divider),
                )
            }
        }
    }
}

/**
 * Пустое состояние: картинка (кот или корзина), заголовок 20 Medium,
 * пояснение серым по центру и зелёная кнопка.
 */
@Composable
fun SqEmptyState(
    image: DrawableResource,
    title: String,
    body: String,
    modifier: Modifier = Modifier,
    imageSize: Dp = 150.dp,
    button: String? = null,
    onButton: (() -> Unit)? = null,
) {
    Column(
        modifier.fillMaxWidth().padding(horizontal = Sq.Gutter),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Image(
            painterResource(image),
            contentDescription = null,
            contentScale = ContentScale.Fit,
            modifier = Modifier.size(imageSize),
        )
        Spacer(Modifier.height(16.dp))
        Text(title, color = Sq.Ink, fontSize = 20.sp, fontWeight = SqMedium, textAlign = TextAlign.Center)
        Spacer(Modifier.height(8.dp))
        Text(
            body,
            color = Sq.Muted,
            fontSize = 14.sp,
            lineHeight = 20.sp,
            textAlign = TextAlign.Center,
            modifier = Modifier.widthIn(max = 300.dp),
        )
        if (button != null && onButton != null) {
            Spacer(Modifier.height(24.dp))
            SqButton(button, onButton, Modifier.fillMaxWidth().widthIn(max = 420.dp))
        }
    }
}

/** Красная плашка «Осталось: N» поверх фото. */
@Composable
fun SqLeftBadge(left: Int, modifier: Modifier = Modifier, large: Boolean = false) {
    Box(
        modifier
            .clip(RoundedCornerShape(85.dp))
            .background(Sq.Red)
            .padding(horizontal = if (large) 8.dp else 6.dp, vertical = if (large) 6.dp else 2.dp),
    ) {
        Text(
            if (left > 0) t("Осталось: $left", "Қалды: $left", "Left: $left") else t("Разобрали", "Бітті", "Sold out"),
            color = Color.White,
            fontSize = if (large) 12.sp else 10.sp,
            lineHeight = if (large) 16.sp else 18.sp,
            fontWeight = SqMedium,
        )
    }
}

/** Зелёная плашка скидки «-67%». */
@Composable
fun SqDiscountBadge(percent: Int, modifier: Modifier = Modifier, solid: Boolean = false) {
    if (percent <= 0) return
    Box(
        modifier
            .clip(RoundedCornerShape(43.dp))
            .background(if (solid) Sq.Green else Sq.DiscountBg)
            .padding(horizontal = 4.dp, vertical = 1.dp),
    ) {
        Text(
            "-$percent%",
            color = if (solid) Color.White else Sq.DiscountText,
            fontSize = if (solid) 10.sp else 12.sp,
            lineHeight = 16.sp,
            fontWeight = SqMedium,
        )
    }
}

/** Зачёркнутая старая цена. */
@Composable
fun SqOldPrice(text: String, fontSize: TextUnit = 12.sp, modifier: Modifier = Modifier) {
    Text(
        text,
        color = Sq.Muted,
        fontSize = fontSize,
        textDecoration = TextDecoration.LineThrough,
        maxLines = 1,
        modifier = modifier,
    )
}

/** «★ 4,9 (25)» — оценка с количеством отзывов. */
@Composable
fun SqRating(rating: Float, count: Int, modifier: Modifier = Modifier, size: Dp = 20.dp, fontSize: TextUnit = 16.sp) {
    if (count <= 0) return
    Row(modifier, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        Icon(SqUi.Star, null, tint = Sq.Star, modifier = Modifier.size(size))
        Text(formatRating(rating), color = Sq.Ink, fontSize = fontSize, fontWeight = SqMedium)
        Text("($count)", color = Sq.Muted, fontSize = 12.sp)
    }
}

/** Пять звёзд отзыва. */
@Composable
fun SqStars(rating: Int, size: Dp = 16.dp) {
    Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
        repeat(5) { i ->
            Icon(SqUi.Star, null, tint = if (i < rating) Sq.Star else Sq.StarEmpty, modifier = Modifier.size(size))
        }
    }
}

/** 4.9 → «4,9» в русской и казахской записи, «4.9» в английской. */
@Composable
fun formatRating(value: Float): String {
    val tenth = kotlin.math.round(value * 10).toInt()
    val text = "${tenth / 10}${t(",", ",", ".")}${tenth % 10}"
    return text
}

/**
 * Кружок заведения: фото, если есть, иначе первая буква названия
 * на чёрном — как логотип CoffeeBoom в макете.
 */
@Composable
fun SqVenueAvatar(name: String, imageUrl: String?, size: Dp, modifier: Modifier = Modifier, ring: Dp = 0.dp) {
    Box(
        modifier
            .size(size)
            .clip(CircleShape)
            .background(Color.White)
            .padding(ring)
            .clip(CircleShape)
            .background(Color(0xFF111111)),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            name.trim().firstOrNull()?.uppercase() ?: "S",
            color = Color.White,
            fontSize = (size.value * 0.42f).sp,
            fontWeight = FontWeight.Bold,
        )
        if (!imageUrl.isNullOrBlank()) {
            coil3.compose.AsyncImage(
                model = imageUrl,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.matchParentSize(),
            )
        }
    }
}

/** Строка «иконка + текст» из карточек: время, адрес, заведение. */
@Composable
fun SqInfoRow(
    icon: ImageVector,
    text: String,
    modifier: Modifier = Modifier,
    iconTint: Color = Sq.Muted,
    color: Color = Sq.Ink,
    fontSize: TextUnit = 14.sp,
    weight: FontWeight = FontWeight.Normal,
    iconSize: Dp = 20.dp,
) {
    Row(modifier, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Icon(icon, null, tint = iconTint, modifier = Modifier.size(iconSize))
        Text(text, color = color, fontSize = fontSize, fontWeight = weight, maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
}

/** Пунктирная строка «Сервисный сбор ........ 149 ₸» из деталей оплаты. */
@Composable
fun SqDottedRow(label: String, value: String, bold: Boolean = false) {
    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.Bottom) {
        Text(label, color = Sq.Ink, fontSize = 14.sp, fontWeight = if (bold) SqMedium else FontWeight.Normal)
        androidx.compose.foundation.Canvas(
            Modifier.weight(1f).height(1.dp).padding(horizontal = 8.dp).alpha(0.6f),
        ) {
            val dash = 4.dp.toPx()
            var x = 0f
            while (x < size.width) {
                drawLine(Sq.Muted, androidx.compose.ui.geometry.Offset(x, 0f), androidx.compose.ui.geometry.Offset((x + dash).coerceAtMost(size.width), 0f), strokeWidth = 1.dp.toPx())
                x += dash * 2
            }
        }
        Text(value, color = Sq.Ink, fontSize = 16.sp, fontWeight = if (bold) SqMedium else FontWeight.Normal)
    }
}

/** Карточка с серой подложкой из профиля: «2800 ₸ / Вы сэкономили». */
@Composable
fun SqStatCard(value: String, label: String, modifier: Modifier = Modifier) {
    Column(
        modifier
            .clip(Sq.Shape)
            .background(Sq.Field)
            .padding(16.dp),
    ) {
        Text(value, color = Sq.Ink, fontSize = 18.sp, fontWeight = SqMedium, maxLines = 1)
        Spacer(Modifier.height(2.dp))
        Text(label, color = Sq.Muted, fontSize = 12.sp, maxLines = 1)
    }
}

/** Строка меню профиля: текст и серый шеврон, тонкая черта снизу. */
@Composable
fun SqMenuRow(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    color: Color = Sq.Ink,
    trailing: (@Composable RowScope.() -> Unit)? = null,
    divider: Boolean = true,
) {
    Column(modifier.fillMaxWidth().clickable(onClick = onClick)) {
        Row(
            Modifier.fillMaxWidth().height(44.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(label, color = color, fontSize = 14.sp, fontWeight = SqMedium, modifier = Modifier.weight(1f))
            if (trailing != null) trailing() else SqChevron(rotation = 90f, tint = Sq.Muted, size = 22.dp)
        }
        if (divider) Box(Modifier.fillMaxWidth().height(1.dp).background(Sq.Divider))
    }
}

/** Плашка-подложка 32 dp сверху: белый лист, наезжающий на зелёную шапку. */
@Composable
fun SqSheetTop(modifier: Modifier = Modifier) {
    Box(modifier.fillMaxWidth().height(32.dp).clip(Sq.SheetShape).background(Color.White))
}

/** Квадратная кнопка с тенью из шапки «Подтверждение почты». */
@Composable
fun SqShadowIconButton(icon: ImageVector, description: String?, onClick: () -> Unit, rotation: Float = 0f, modifier: Modifier = Modifier) {
    Box(
        modifier
            .size(35.dp)
            .shadow(8.dp, RoundedCornerShape(10.dp), ambientColor = Color(0x2E5F5F5F), spotColor = Color(0x2E5F5F5F))
            .clip(RoundedCornerShape(10.dp))
            .background(Color.White)
            .border(0.5.dp, Sq.Divider, RoundedCornerShape(10.dp))
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, description, tint = Sq.Muted, modifier = Modifier.size(24.dp).rotate(rotation))
    }
}
