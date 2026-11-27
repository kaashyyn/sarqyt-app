package com.sarqyt.ui.screen

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sarqyt.model.Listing
import com.sarqyt.platform.openMap
import com.sarqyt.ui.i18n.t
import com.sarqyt.ui.icons.SqUi
import com.sarqyt.ui.theme.Sq
import com.sarqyt.ui.theme.SqMedium

/**
 * «Посмотреть на карте» — одна кнопка для карточки товара, страницы
 * заведения и оформления заказа.
 *
 * Раньше их было две с разной логикой: «Подробнее об адресе» открывала
 * приложение карт, а «Посмотреть в 2ГИС» — сайт 2ГИС в браузере. Теперь
 * везде [openMap]: на iPhone — приложение 2ГИС, если оно стоит, иначе
 * Apple Maps; на Android — выбор из установленных карт.
 *
 * Зелёная на мятном: заметнее серой, но не спорит с главной кнопкой экрана.
 */
@Composable
internal fun SqMapButton(
    listing: Listing,
    modifier: Modifier = Modifier,
    text: String = t("Посмотреть на карте", "Картадан көру", "View on the map"),
) {
    Row(
        modifier = modifier
            .height(48.dp)
            .clip(Sq.Shape)
            .background(Sq.Mint)
            .clickable { openMap(listing.lat, listing.lng, listing.name) }
            .padding(horizontal = 16.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(SqUi.Location, null, tint = Sq.GreenText, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(8.dp))
        Text(text, color = Sq.GreenText, fontSize = 16.sp, fontWeight = SqMedium, maxLines = 1)
    }
}
