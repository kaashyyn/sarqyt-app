package com.sarqyt.partner

import java.time.Instant
import java.time.ZoneId

actual fun partnerDate(daysFromToday: Int, now: Long): String =
    Instant.ofEpochSecond(now).atZone(ZoneId.of("Asia/Almaty"))
        .toLocalDate().plusDays(daysFromToday.toLong()).toString()
