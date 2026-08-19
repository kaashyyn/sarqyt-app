package com.sarqyt.baselineprofile

import androidx.benchmark.macro.junit4.BaselineProfileRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Запись baseline-профиля.
 *
 * Сценарий намеренно короткий: холодный старт до первого кадра. Это то, что
 * видит каждый человек при первом запуске после установки, и именно там ART
 * без профиля тратит время на интерпретацию Compose.
 *
 * Дальше экрана входа сценарий не идёт: за ним нужны SMS-код и живой сервер,
 * а профиль, записанный наполовину (когда часть прогона упала на таймауте),
 * хуже отсутствующего.
 */
@RunWith(AndroidJUnit4::class)
class BaselineProfileGenerator {

    @get:Rule
    val rule = BaselineProfileRule()

    @Test
    fun startup() = rule.collect(
        // Имя пакета передаёт сам плагин: он собирает отдельный вариант
        // приложения и знает его applicationId.
        packageName = InstrumentationRegistry.getArguments().getString("targetAppId")
            ?: error("targetAppId не передан — запускайте через :androidApp:generateBaselineProfile"),
        includeInStartupProfile = true,
    ) {
        pressHome()
        startActivityAndWait()
        device.waitForIdle()
    }
}
