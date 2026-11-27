package com.sarqyt.partner

import com.sarqyt.platform.nowEpochSeconds

/** Дата выдачи в часовом поясе сервера (Asia/Almaty), в формате YYYY-MM-DD. */
expect fun partnerDate(daysFromToday: Int = 0, now: Long = nowEpochSeconds()): String

fun partnerToday(): String = partnerDate()
