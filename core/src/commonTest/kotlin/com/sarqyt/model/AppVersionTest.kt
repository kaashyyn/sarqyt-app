package com.sarqyt.model

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class AppVersionTest {

    @Test
    fun `ten is newer than nine`() {
        // Ровно та ошибка, ради которой сравнение не строковое:
        // «1.10.0» < «1.9.0» как текст, и обновлённое приложение
        // требовало бы обновиться снова.
        assertTrue(isOlderVersion("1.9.0", "1.10.0"))
        assertFalse(isOlderVersion("1.10.0", "1.9.0"))
    }

    @Test
    fun `missing parts count as zero`() {
        assertFalse(isOlderVersion("1.2", "1.2.0"))
        assertTrue(isOlderVersion("1.2", "1.2.1"))
    }

    @Test
    fun `debug suffix does not make a version older`() {
        // Отладочная сборка добавляет к номеру «-debug»; это та же версия.
        assertFalse(isOlderVersion("1.1.0-debug", "1.1.0"))
    }

    @Test
    fun `blank versions never ask to update`() {
        // Сервер номер не прислал или хост не задал свой — обновляться не с чего.
        assertFalse(isOlderVersion("1.0.0", ""))
        assertFalse(isOlderVersion("", "2.0.0"))
    }

    @Test
    fun `equal versions are not older`() {
        assertFalse(isOlderVersion("2.0.1", "2.0.1"))
        assertTrue(compareAppVersions("2.0.1", "2.0.1") == 0)
    }
}
