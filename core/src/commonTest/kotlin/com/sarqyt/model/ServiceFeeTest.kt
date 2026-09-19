package com.sarqyt.model

import com.sarqyt.api.serviceFeeFor
import kotlin.test.Test
import kotlin.test.assertEquals

class ServiceFeeTest {
    @Test fun percentageReplacesAllLegacyBaseFees() {
        for (legacy in listOf(0, 350, 500)) assertEquals(250, serviceFeeFor(1000, legacy))
        assertEquals(238, serviceFeeFor(950))
        assertEquals(288, serviceFeeFor(1150))
        assertEquals(0, serviceFeeFor(0))
        assertEquals(0, serviceFeeFor(-1))
        assertEquals(536870912, serviceFeeFor(Int.MAX_VALUE))
    }
}
