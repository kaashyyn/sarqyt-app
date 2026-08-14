package com.sarqyt.server

import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * Регресс на падение прода: `CORS_HOSTS=https://sarqytapp.com` роняло сервер
 * при старте — Ktor требует в allowHost голый хост, схема идёт отдельным
 * параметром. Записать домены как URL слишком естественно, чтобы это
 * приводило к крэш-лупу.
 */
class ConfigTest {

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
}
