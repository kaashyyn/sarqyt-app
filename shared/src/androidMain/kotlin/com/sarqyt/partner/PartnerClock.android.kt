package com.sarqyt.partner

import java.time.LocalDate

actual fun partnerToday(): String = LocalDate.now().toString()
