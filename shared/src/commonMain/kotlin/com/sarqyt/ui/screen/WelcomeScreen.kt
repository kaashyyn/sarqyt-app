package com.sarqyt.ui.screen

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sarqyt.ui.i18n.t
import com.sarqyt.ui.icons.SqUi
import com.sarqyt.ui.theme.Sq
import com.sarqyt.ui.theme.SqButton
import com.sarqyt.ui.theme.SqMedium
import org.jetbrains.compose.resources.painterResource
import sarqyt.shared.generated.resources.Res
import sarqyt.shared.generated.resources.sq_cat_box

/** Силуэты еды на зелёном фоне — чуть светлее заливки, как в макете. */
private val FoodTint = Color(0xFF03BF5D)

/**
 * Положение силуэта на артборде макета 393×852: x, y и размер в dp макета.
 * На других экранах всё масштабируется пропорционально ширине и высоте.
 */
private class FoodSpot(val icon: ImageVector, val x: Float, val y: Float, val size: Float, val rotation: Float = 0f)

private val FoodSpots by lazy {
    listOf(
        FoodSpot(SqUi.FoodPizza, 274f, 67f, 132f),
        FoodSpot(SqUi.FoodEgg, 249f, 212f, 182f),
        FoodSpot(SqUi.FoodFish, 29f, 378f, 142f, -1.6f),
        FoodSpot(SqUi.FoodDrumstick, -13f, 250f, 123f),
        FoodSpot(SqUi.FoodFastfood, -11f, 83f, 119f),
        FoodSpot(SqUi.FoodMeat, 245f, 391f, 137f),
        FoodSpot(SqUi.FoodTaco, 313f, 620f, 96f),
        FoodSpot(SqUi.FoodRamen, -29f, 564f, 121f),
    )
}

/**
 * Первый экран гостя: кот в коробке и «Вход и регистрация».
 *
 * Показывается один раз. Витрина в Sarqyt открыта и без аккаунта —
 * поэтому под кнопкой есть тихая ссылка «Посмотреть без входа»: требовать
 * вход ради просмотра каталога App Store не разрешает (5.1.1), а человек,
 * который пришёл посмотреть цены, не должен упираться в форму.
 */
@Composable
fun WelcomeScreen(onSignIn: () -> Unit, onBrowse: () -> Unit) {
    BoxWithConstraints(Modifier.fillMaxSize().background(Sq.Green)) {
        val sx = maxWidth.value / 393f
        val sy = maxHeight.value / 852f
        FoodSpots.forEach { spot ->
            Icon(
                spot.icon,
                contentDescription = null,
                tint = FoodTint,
                modifier = Modifier
                    .offset((spot.x * sx).dp, (spot.y * sy).dp)
                    .size((spot.size * minOf(sx, sy)).dp)
                    .rotate(spot.rotation),
            )
        }

        Column(
            Modifier.fillMaxSize().navigationBarsPadding(),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Spacer(Modifier.height((150 * sy).dp))
            // Надпись набрана в макете шрифтом Gluten с наклоном −4°;
            // здесь — её контуры, чтобы не тянуть шрифт ради одного слова.
            Icon(
                SqUi.Wordmark,
                contentDescription = "Sarqyt",
                tint = Color.White,
                modifier = Modifier
                    .widthIn(max = 420.dp)
                    .fillMaxWidth(0.86f)
                    .aspectRatio(337f / 102f),
            )
            Spacer(Modifier.height(8.dp))
            Text(
                t("Спасай еду. Экономь до 66%.", "Тағамды құтқар. 66%-ға дейін үнемде.", "Save food. Save up to 66%."),
                color = Color.White,
                fontSize = 16.sp,
                fontWeight = SqMedium,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(horizontal = 24.dp),
            )
            Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                CatInBox(maxSize = minOf(300.dp, (300 * sy).dp))
            }
            SqButton(
                text = t("Вход и регистрация", "Кіру және тіркелу", "Sign in or sign up"),
                onClick = onSignIn,
                container = Color.White,
                content = Sq.Ink,
                modifier = Modifier.widthIn(max = 520.dp).fillMaxWidth().padding(horizontal = 16.dp),
            )
            Text(
                t("Посмотреть без входа", "Кірмей қарау", "Browse without signing in"),
                color = Color.White.copy(alpha = 0.85f),
                fontSize = 14.sp,
                fontWeight = SqMedium,
                modifier = Modifier
                    .padding(top = 6.dp)
                    .clickable(onClick = onBrowse)
                    .padding(horizontal = 16.dp, vertical = 10.dp),
            )
            LegalConsent(
                textColor = Color.White.copy(alpha = 0.8f),
                linkColor = Color.White,
                modifier = Modifier.widthIn(max = 520.dp).fillMaxWidth().padding(start = 28.dp, end = 28.dp, bottom = 12.dp),
            )
        }
    }
}

/** Кот в коробке с мягкой тенью под ней. */
@Composable
private fun CatInBox(maxSize: Dp) {
    Box(Modifier.size(maxSize), contentAlignment = Alignment.Center) {
        Box(
            Modifier
                .align(Alignment.BottomCenter)
                .offset(y = (-maxSize.value * 0.02f).dp)
                .width(maxSize * 0.95f)
                .height(maxSize * 0.32f)
                .background(
                    Brush.radialGradient(
                        0.27f to Color(0x9C2E2E2E),
                        1f to Color(0x00525252),
                    ),
                ),
        )
        Image(
            painterResource(Res.drawable.sq_cat_box),
            contentDescription = null,
            contentScale = ContentScale.Fit,
            modifier = Modifier.fillMaxSize(),
        )
    }
}
