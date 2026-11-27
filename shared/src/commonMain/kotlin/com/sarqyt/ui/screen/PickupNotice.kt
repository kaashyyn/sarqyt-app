package com.sarqyt.ui.screen

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sarqyt.model.Listing
import com.sarqyt.ui.i18n.pickupLabel
import com.sarqyt.ui.i18n.t
import com.sarqyt.ui.icons.SqIcons
import com.sarqyt.ui.theme.*

@Composable
internal fun PickupOnlyBadge(modifier: Modifier = Modifier) {
    Text(
        t("Только самовывоз", "Тек өзіңіз алып кету", "Pickup only"),
        modifier = modifier
            .background(if (LocalDarkTheme.current) DarkSurfaceAlt else SarqytGreenExtraLight, RoundedCornerShape(8.dp))
            .padding(horizontal = 8.dp, vertical = 5.dp),
        color = sarqytAccent(),
        fontSize = 11.sp,
        lineHeight = 15.sp,
        fontWeight = FontWeight.Bold,
    )
}

@Composable
internal fun PickupNotice(listing: Listing? = null) {
    val isDark = LocalDarkTheme.current
    Row(
        Modifier.fillMaxWidth()
            .background(if (isDark) DarkSurfaceAlt else SarqytGreenExtraLight, RoundedCornerShape(16.dp))
            .padding(14.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Icon(SqIcons.Storefront, contentDescription = null, tint = sarqytAccent(), modifier = Modifier.size(22.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(t("Только самовывоз", "Тек өзіңіз алып кету", "Pickup only"), color = sarqytAccent(), fontWeight = FontWeight.Bold, fontSize = 15.sp)
            Text(
                t("Доставки нет. Заберите заказ в заведении в указанное время.", "Жеткізу жоқ. Тапсырысты көрсетілген уақытта мекемеден алып кетіңіз.", "No delivery. Pick up your order at the venue during the stated time."),
                color = if (isDark) DarkText else SlateText,
                fontSize = 13.sp,
                lineHeight = 19.sp,
            )
            if (listing != null) {
                Text(listing.address, color = if (isDark) DarkText else SlateText, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                Text(listing.pickupLabel(), color = sarqytAccent(), fontSize = 13.sp, fontWeight = FontWeight.Bold)
            }
        }
    }
}
