package com.sarqyt.platform

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.sarqyt.model.Listing

/**
 * Карта с метками заведений: Google Maps на Android, MapKit на iOS.
 * Нативная карта на каждой платформе намеренно — это ровно тот случай,
 * где общий Compose-виджет проиграл бы и в жестах, и в качестве тайлов.
 */
@Composable
expect fun PlatformMap(
    listings: List<Listing>,
    onMarkerClick: (Listing) -> Unit,
    modifier: Modifier
)
