package com.sarqyt.server

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

/**
 * Регресс на падение прода: `CORS_HOSTS=https://sarqytapp.com` роняло сервер
 * при старте — Ktor требует в allowHost голый хост, схема идёт отдельным
 * параметром. Записать домены как URL слишком естественно, чтобы это
 * приводило к крэш-лупу.
 */
class ConfigTest {

    @Test
    fun `пункты обновления делятся вертикальной чертой`() {
        assertEquals(
            listOf("Страницы заведений", "Брони, уведомления"),
            Config.parseUpdateNotes("Страницы заведений | Брони, уведомления"),
        )
    }

    @Test
    fun `пустой список обновления допустим`() {
        assertEquals(emptyList(), Config.parseUpdateNotes(""))
        assertEquals(emptyList(), Config.parseUpdateNotes(" | | "))
    }

    @Test
    fun `схема отбрасывается`() {
        assertEquals(
            listOf("sarqytapp.com", "www.sarqytapp.com"),
            Config.parseCorsHosts("https://sarqytapp.com,http://www.sarqytapp.com"),
        )
    }

    @Test
    fun `голые хосты остаются как есть`() {
        assertEquals(
            listOf("sarqytapp.com", "localhost:8081"),
            Config.parseCorsHosts("sarqytapp.com, localhost:8081"),
        )
    }

    @Test
    fun `хвост пути и пробелы срезаются`() {
        assertEquals(
            listOf("sarqytapp.com"),
            Config.parseCorsHosts("  https://sarqytapp.com/  "),
        )
    }

    @Test
    fun `пустое значение даёт пустой список`() {
        assertEquals(emptyList(), Config.parseCorsHosts(""))
        assertEquals(emptyList(), Config.parseCorsHosts(" , , "))
    }

    @Test
    fun `platform update settings distinguish missing and disabled`() {
        val config = kaspiConfig("LATEST_APP_VERSION" to "2.0", "LATEST_IOS_APP_VERSION" to " 1.2.1 ",
            "LATEST_ANDROID_APP_VERSION" to "", "MIN_IOS_APP_VERSION" to "1.1.0")
        assertEquals("1.2.1", config.latestIosAppVersion)
        assertEquals("", config.latestAndroidAppVersion)
        assertEquals("1.1.0", config.minIosAppVersion)
        assertEquals(null, config.minAndroidAppVersion)
    }

    @Test
    fun `partner update settings are read separately`() {
        val config = kaspiConfig("MIN_IOS_APP_VERSION" to "1.2.5", "MIN_PARTNER_IOS_APP_VERSION" to " 1.1.1 ",
            "MIN_PARTNER_ANDROID_APP_VERSION" to "1.1.1")
        assertEquals("1.1.1", config.minPartnerIosAppVersion)
        assertEquals("1.1.1", config.minPartnerAndroidAppVersion)
        assertEquals(null, config.latestPartnerAndroidAppVersion)
    }

    // ── Kaspi ────────────────────────────────────────────────
    //
    // Включённая интеграция без реквизитов — сервер, который принимает
    // заказы и не умеет брать деньги. Такое состояние обязано ронять старт,
    // а не выясняться на первом покупателе.

    private fun kaspiConfig(vararg env: Pair<String, String>): Config {
        val map = env.toMap()
        return Config.fromEnv { key ->
            map[key] ?: when (key) {
                "DATABASE_URL" -> "jdbc:h2:mem:cfg;MODE=PostgreSQL"
                "PAYMENTS_SIMULATED" -> "false"
                "PAYMENTS_MANUAL" -> "true"
                "JWT_SECRET" -> "x".repeat(40)
                "EMAIL_API_KEY" -> "re_test"
                "EMAIL_FROM" -> "Sarqyt <noreply@example.com>"
                // Боевая доставка почты делает конфигурацию боевой, а та
                // требует явных CORS-хостов. Без них падала бы эта проверка,
                // а не та, ради которой написан тест.
                "CORS_HOSTS" -> "https://sarqytapp.com"
                else -> null
            }
        }
    }

    /**
     * Лимиты частоты живут в памяти процесса: второй инстанс делит каждый
     * из них на число инстансов и делает это молча. Защита от перебора
     * кода входа ослабевала бы без единого признака в логах — поэтому
     * масштабирование обязано ломать старт.
     */
    @Test
    fun `несколько инстансов не дают стартовать с лимитами в памяти`() {
        val e = assertFailsWith<IllegalArgumentException> {
            kaspiConfig("SERVER_INSTANCES" to "3").validate()
        }
        assertTrue(e.message!!.contains("RateLimiter"), "сообщение должно говорить, что чинить")
        assertTrue(e.message!!.contains("Redis"), "и куда переносить")
    }

    @Test
    fun `один инстанс — обычный случай, старт не ломается`() {
        kaspiConfig("SERVER_INSTANCES" to "1").validate()
    }

    @Test
    fun `KASPI_ENABLED без адреса API не даёт стартовать`() {
        val e = assertFailsWith<IllegalArgumentException> {
            kaspiConfig("KASPI_ENABLED" to "true").validate()
        }
        assertTrue(e.message!!.contains("KASPI_API_URL"), "в сообщении должно быть видно, чего не хватает")
    }

    @Test
    fun `KASPI_ENABLED без секрета вебхука не даёт стартовать`() {
        val e = assertFailsWith<IllegalArgumentException> {
            kaspiConfig(
                "KASPI_ENABLED" to "true",
                "KASPI_API_URL" to "https://api.example.invalid",
                "KASPI_MERCHANT_ID" to "m-1",
                "KASPI_CLIENT_ID" to "c-1",
                "KASPI_CLIENT_SECRET" to "s-1",
            ).validate()
        }
        assertTrue(e.message!!.contains("KASPI_WEBHOOK_SECRET"))
    }

    @Test
    fun `боевой Kaspi вместе с симуляцией оплаты не даёт стартовать`() {
        val e = assertFailsWith<IllegalArgumentException> {
            kaspiConfig(
                "KASPI_ENABLED" to "true",
                "PAYMENTS_SIMULATED" to "true",
                "KASPI_API_URL" to "https://api.example.invalid",
                "KASPI_MERCHANT_ID" to "m-1",
                "KASPI_CLIENT_ID" to "c-1",
                "KASPI_CLIENT_SECRET" to "s-1",
                "KASPI_WEBHOOK_SECRET" to "w-1",
            ).validate()
        }
        assertTrue(e.message!!.contains("PAYMENTS_SIMULATED"))
    }

    @Test
    fun `полный набор реквизитов Kaspi проходит проверку`() {
        kaspiConfig(
            "KASPI_ENABLED" to "true",
            "KASPI_API_URL" to "https://api.example.invalid",
            "KASPI_MERCHANT_ID" to "m-1",
            "KASPI_CLIENT_ID" to "c-1",
            "KASPI_CLIENT_SECRET" to "s-1",
            "KASPI_WEBHOOK_SECRET" to "w-1",
        ).validate()
    }

    // ── QR-оплата через I-Pay ────────────────────────────────

    @Test
    fun `QR-оплата без ключа проекта не даёт стартовать`() {
        val e = assertFailsWith<IllegalArgumentException> {
            kaspiConfig("IPAY_ENABLED" to "true").validate()
        }
        assertTrue(e.message!!.contains("IPAY_API_KEY"))
    }

    @Test
    fun `QR-оплата без секрета вебхука не даёт стартовать`() {
        // Вебхук без подписи — это кнопка «заказ оплачен» для любого,
        // кто узнал адрес. Ронять старт дешевле, чем раздавать боксы.
        val e = assertFailsWith<IllegalArgumentException> {
            kaspiConfig("IPAY_ENABLED" to "true", "IPAY_API_KEY" to "kpa_live_x").validate()
        }
        assertTrue(e.message!!.contains("IPAY_WEBHOOK_SECRET"))
    }

    @Test
    fun `QR-оплата без запасного пути не даёт стартовать`() {
        // Подписка кончается по календарю, лимит — в час пик, сессия
        // кассы рвётся от одного входа в Kaspi Pay. Без ручного счёта
        // любое из этих событий останавливает заказы совсем.
        val e = assertFailsWith<IllegalArgumentException> {
            kaspiConfig(
                "IPAY_ENABLED" to "true",
                "IPAY_API_KEY" to "kpa_live_x",
                "IPAY_WEBHOOK_SECRET" to "s",
                "PAYMENTS_MANUAL" to "false",
            ).validate()
        }
        assertTrue(e.message!!.contains("PAYMENTS_MANUAL"))
    }

    @Test
    fun `QR-оплата при симулированной оплате не даёт стартовать`() {
        val e = assertFailsWith<IllegalArgumentException> {
            Config.fromEnv { key ->
                when (key) {
                    "DATABASE_URL" -> "jdbc:h2:mem:cfg;MODE=PostgreSQL"
                    "IPAY_ENABLED" -> "true"
                    "IPAY_API_KEY" -> "kpa_live_x"
                    "IPAY_WEBHOOK_SECRET" -> "s"
                    "JWT_SECRET" -> "x".repeat(40)
                    else -> null
                }
            }.validate()
        }
        assertTrue(e.message!!.contains("PAYMENTS_SIMULATED"))
    }

    @Test
    fun `настроенная QR-оплата проходит проверку`() {
        kaspiConfig(
            "IPAY_ENABLED" to "true",
            "IPAY_API_KEY" to "kpa_live_x",
            "IPAY_WEBHOOK_SECRET" to "s",
        ).validate()
    }

    @Test
    fun `ключ и секрет I-Pay не попадают в печать конфигурации`() {
        // Ключ проекта — это создание платежей и вся история операций.
        val text = kaspiConfig(
            "IPAY_ENABLED" to "true",
            "IPAY_API_KEY" to "kpa_live_секрет",
            "IPAY_WEBHOOK_SECRET" to "секрет-вебхука",
        ).toString()

        assertTrue(!text.contains("kpa_live_секрет"), "ключ в логе: $text")
        assertTrue(!text.contains("секрет-вебхука"), "секрет в логе: $text")
        assertTrue(text.contains("ipayEnabled=true"), "режим видеть надо: $text")
    }

    // ── Сверка с Магазином ───────────────────────────────────

    @Test
    fun `сверка с Магазином без токена не даёт стартовать`() {
        val e = assertFailsWith<IllegalArgumentException> {
            kaspiConfig("KASPI_SHOP_ENABLED" to "true").validate()
        }
        assertTrue(e.message!!.contains("KASPI_SHOP_TOKEN"))
    }

    @Test
    fun `сверка с Магазином при симулированной оплате не даёт стартовать`() {
        val e = assertFailsWith<IllegalArgumentException> {
            Config.fromEnv { key ->
                when (key) {
                    "DATABASE_URL" -> "jdbc:h2:mem:cfg;MODE=PostgreSQL"
                    "KASPI_SHOP_ENABLED" -> "true"
                    "KASPI_SHOP_TOKEN" -> "t-1"
                    "JWT_SECRET" -> "x".repeat(40)
                    else -> null
                }
            }.validate()
        }
        assertTrue(e.message!!.contains("PAYMENTS_SIMULATED"))
    }

    @Test
    fun `сверка с Магазином и токеном проходит проверку`() {
        kaspiConfig("KASPI_SHOP_ENABLED" to "true", "KASPI_SHOP_TOKEN" to "t-1").validate()
    }

    @Test
    fun `токен Магазина не попадает в печать конфигурации`() {
        // Токен из кабинета продавца — это доступ ко всем заказам магазина.
        val text = kaspiConfig(
            "KASPI_SHOP_ENABLED" to "true",
            "KASPI_SHOP_TOKEN" to "токен-магазина",
        ).toString()

        assertTrue("токен-магазина" !in text)
        assertTrue("kaspiShopEnabled=true" in text)
    }

    @Test
    fun `секреты не попадают в печать конфигурации`() {
        val text = kaspiConfig(
            "KASPI_ENABLED" to "true",
            "KASPI_API_URL" to "https://api.example.invalid",
            "KASPI_MERCHANT_ID" to "m-1",
            "KASPI_CLIENT_ID" to "c-1",
            "KASPI_CLIENT_SECRET" to "секрет-клиента",
            "KASPI_WEBHOOK_SECRET" to "секрет-вебхука",
        ).toString()

        assertTrue("секрет-клиента" !in text, "секрет клиента не должен попадать в логи")
        assertTrue("секрет-вебхука" !in text, "секрет вебхука не должен попадать в логи")
        assertTrue("kaspiEnabled=true" in text, "полезное при этом видно")
    }
}
