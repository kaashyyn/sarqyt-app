package com.sarqyt.partner

import kotlin.test.Test
import kotlin.test.assertEquals

class PartnerClockTest {
    @Test fun publicationDayChangesAtAlmatyMidnight() {
        assertEquals("2026-10-17", partnerDate(now = 1792263599L))
        assertEquals("2026-10-18", partnerDate(now = 1792263600L))
        assertEquals("2026-10-19", partnerDate(1, now = 1792263600L))
    }

    @Test fun tomorrowCrossesMonthYearAndLeapDay() {
        assertEquals("2026-11-01", partnerDate(1, now = 1793448000L))
        assertEquals("2027-01-01", partnerDate(1, now = 1798718400L))
        assertEquals("2028-02-29", partnerDate(1, now = 1835352000L))
        assertEquals("2028-03-01", partnerDate(1, now = 1835438400L))
    }
}
