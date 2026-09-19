package com.sarqyt.platform

import androidx.compose.runtime.Composable

/**
 * Обработчик из `androidx.activity.compose`: он сам подписывается на
 * диспетчер активити и снимает подписку, когда composable уходит с экрана.
 *
 * Заодно это включает предиктивный жест «назад» Android 13+: система
 * знает, что нажатие кто-то перехватит, и показывает анимацию возврата
 * внутрь приложения вместо съезжающего рабочего стола.
 */
@Composable
actual fun SarqytBackHandler(enabled: Boolean, onBack: () -> Unit) {
    androidx.activity.compose.BackHandler(enabled = enabled, onBack = onBack)
}
