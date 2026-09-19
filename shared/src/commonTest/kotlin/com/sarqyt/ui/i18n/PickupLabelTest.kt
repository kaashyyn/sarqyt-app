package com.sarqyt.ui.i18n

import kotlin.test.*

class PickupLabelTest {
    @Test fun preservesTimeWhenTranslatingDay() {
        assertEquals("Tomorrow, 20:00 – 21:00", localizedPickup("Завтра, 20:00 – 21:00", Lang.EN))
        assertEquals("Бүгін 17:00–18:00", localizedPickup("Сегодня 17:00–18:00", Lang.KZ))
        assertEquals("Day after tomorrow 12:00", localizedPickup("Послезавтра 12:00", Lang.EN))
    }
    @Test fun preservesExplicitDatesAndTimes() {
        assertEquals("14.09 12:00–13:00", localizedPickup("14.09 12:00–13:00", Lang.EN))
        assertEquals("Сегодня 12:00", localizedPickup("Сегодня 12:00", Lang.RU))
    }
}
