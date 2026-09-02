package com.sarqyt.api

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Разбор реферальных кодов.
 *
 * Обе функции стоят на границе с чужими форматами — ссылкой, которую
 * отдала система, и строкой, которую отдал Play, — и ошибка в любой из
 * них тихая: ничего не падает, просто вся статистика блогеров
 * обнуляется или, наоборот, наполняется мусором.
 */
class ReferralContractTest {

    @Test
    fun `kod iz ssylki go`() {
        assertEquals("aizhan", parseGoLink("https://sarqytapp.com/go/aizhan"))
        assertEquals("aizhan", parseGoLink("https://www.sarqytapp.com/go/aizhan"))
        // Регистр не значим: ссылку набирают руками и диктуют голосом.
        assertEquals("aizhan", parseGoLink("https://sarqytapp.com/go/AIZHAN"))
        // Хвосты от мессенджеров и аналитики к коду не относятся.
        assertEquals("aizhan", parseGoLink("https://sarqytapp.com/go/aizhan?utm_source=ig"))
        assertEquals("aizhan", parseGoLink("https://sarqytapp.com/go/aizhan#top"))
    }

    @Test
    fun `chuzhie ssylki na tot zhe domen ne kod`() {
        // Домен отдаёт ещё и лендинг, политику и удаление аккаунта.
        // Принять любую из них за код блогера нельзя.
        assertNull(parseGoLink("https://sarqytapp.com/"))
        assertNull(parseGoLink("https://sarqytapp.com/privacy"))
        assertNull(parseGoLink("https://sarqytapp.com/order/abc"))
        // «/go» без кода — это просто «скачать приложение».
        assertNull(parseGoLink("https://sarqytapp.com/go"))
        assertNull(parseGoLink("https://sarqytapp.com/go/"))
    }

    @Test
    fun `nash kod iz install referrer`() {
        // Наша ссылка кладёт в referrer сам код — Play отдаёт его как есть.
        assertEquals("aizhan", parseInstallReferrer("aizhan"))
        assertEquals("aizhan", parseInstallReferrer("  aizhan  "))
        assertEquals("aizhan", parseInstallReferrer("referrer=aizhan"))
        assertEquals("aizhan", parseInstallReferrer("utm_source=x&referrer=aizhan&utm_medium=y"))
    }

    @Test
    fun `organicheskaya ustanovka - ne kod blogera`() {
        // Это самое важное здесь: Play отдаёт utm-метки при обычной
        // установке из поиска. Принять их за код значило бы записать
        // на несуществующего блогера каждую органическую установку.
        assertNull(parseInstallReferrer("utm_source=google-play&utm_medium=organic"))
        assertNull(parseInstallReferrer(""))
        assertNull(parseInstallReferrer(null))
        // Пустое значение параметра — тоже не код.
        assertNull(parseInstallReferrer("referrer="))
    }

    @Test
    fun `kod diktuyut golosom - alfavit uzkiy`() {
        assertTrue(isValidReferralCode("aizhan"))
        assertTrue(isValidReferralCode("aizhan-kz"))
        assertTrue(isValidReferralCode("aizhan_2"))

        // Кириллица в адресной строке превращается в punycode и
        // перестаёт быть узнаваемой; пробелы и регистр — источник
        // опечаток при наборе на телефоне.
        assertFalse(isValidReferralCode("айжан"))
        assertFalse(isValidReferralCode("AIZHAN"))
        assertFalse(isValidReferralCode("ai zhan"))
        assertFalse(isValidReferralCode("ай"))
        assertFalse(isValidReferralCode("a".repeat(REFERRAL_CODE_MAX + 1)))
    }

    @Test
    fun `ssylka sobiraetsya bez dvoynogo slesha`() {
        assertEquals("https://sarqytapp.com/go/aizhan", ReferralApi.goUrl("https://sarqytapp.com", "aizhan"))
        assertEquals("https://sarqytapp.com/go/aizhan", ReferralApi.goUrl("https://sarqytapp.com/", "aizhan"))
    }
}
