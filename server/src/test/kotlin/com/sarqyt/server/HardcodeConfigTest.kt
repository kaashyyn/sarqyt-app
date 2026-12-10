package com.sarqyt.server

import kotlin.test.*

class HardcodeConfigTest {
    @Test fun localKeyIsRandomAndStableWithinProcess() {
        val first = Config.fromEnv { null }
        val second = Config.fromEnv { null }
        assertTrue(first.jwtSecretGenerated)
        assertTrue(first.jwtSecret.length >= 64)
        assertNotEquals(Config.DEV_SECRET, first.jwtSecret)
        assertEquals(first.jwtSecret, second.jwtSecret)
        first.validate()
    }

    @Test fun generatedKeyCannotBeUsedPubliclyOrInProduction() {
        val local = Config.fromEnv { null }
        for (config in listOf(local.copy(corsHosts = listOf("example.com")), local.copy(paymentsSimulated = false))) {
            val error = assertFailsWith<IllegalArgumentException> { config.validate() }
            assertTrue(error.message.orEmpty().contains("JWT_SECRET"))
        }
    }

    @Test fun devSecretIsRejectedEvenLocally() {
        val config = Config.fromEnv { if (it == "JWT_SECRET") Config.DEV_SECRET else null }
        val error = assertFailsWith<IllegalArgumentException> { config.validate() }
        assertTrue(error.message.orEmpty().contains("JWT_SECRET"))
    }

    @Test fun knownDbPasswordIsRejectedOnPublicServer() {
        val base = Config.fromEnv { if (it == "JWT_SECRET") "k".repeat(64) else null }
        for (password in Config.KNOWN_DB_PASSWORDS) {
            // Локально известный пароль допустим: Postgres наружу не смотрит.
            base.copy(databasePassword = password).validate()
            val public = base.copy(databasePassword = password, corsHosts = listOf("example.invalid"))
            val error = assertFailsWith<IllegalArgumentException> { public.validate() }
            assertTrue(error.message.orEmpty().contains("DATABASE_PASSWORD"))
        }
    }

    @Test fun configuredKeyIsPreserved() {
        val configured = "a".repeat(64)
        val config = Config.fromEnv { if (it == "JWT_SECRET") configured else null }
        assertFalse(config.jwtSecretGenerated)
        assertEquals(configured, config.jwtSecret)
        assertEquals(configured, config.codeHmacKey)
    }

    @Test fun co2EstimateIsOptionalAndValidated() {
        assertEquals(0f, Config.fromEnv { null }.orderSavedCo2Kg)
        val config = Config.fromEnv { if (it == "ORDER_SAVED_CO2_KG") "1.75" else null }
        config.validate()
        assertEquals(1.75f, config.orderSavedCo2Kg)
        for (invalid in listOf(-1f, Float.NaN, Float.POSITIVE_INFINITY)) {
            assertFailsWith<IllegalArgumentException> { config.copy(orderSavedCo2Kg = invalid).validate() }
        }
    }
}
