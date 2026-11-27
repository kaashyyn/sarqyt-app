package com.sarqyt.partner

import com.sarqyt.api.ErrorCode
import com.sarqyt.network.SarqytApiException
import kotlinx.coroutines.CancellationException
import kotlin.test.*

class PartnerErrorsTest {
    @Test fun nativeDiagnosticsNeverReachTheUser() {
        val failure = Exception("Exception in http request: Error Domain=NSURLErrorDomain Code=-1004 " +
            "UserInfo={_kCFStreamErrorCodeKey=61, interface: lo0, LocalDataTask <private-id>}".repeat(40))
        val messages = PartnerLanguage.entries.map { failure.partnerMessage(it) }
        assertEquals(3, messages.toSet().size)
        messages.forEach {
            assertTrue(it.length in 1..120)
            assertFalse(it.contains("NSURLError"))
            assertFalse(it.contains("private-id"))
        }
        assertEquals("Не удалось выполнить запрос. Проверьте соединение и попробуйте ещё раз.", messages.first())
    }

    @Test fun validationKeepsActionableServerMessage() {
        val failure = SarqytApiException(ErrorCode.VALIDATION, "Время выдачи уже прошло. Выберите завтра.")
        assertEquals(failure.message, failure.partnerMessage(PartnerLanguage.RU))
    }

    @Test fun internalAndEmptyErrorsHaveSafeFallbacks() {
        val internal = SarqytApiException(ErrorCode.INTERNAL, "SQLException: secret database details")
        assertEquals("Сервис временно недоступен. Попробуйте позже.", internal.partnerMessage(PartnerLanguage.RU))
        assertEquals(internal.partnerMessage(PartnerLanguage.EN),
            SarqytApiException(ErrorCode.VALIDATION, " ").partnerMessage(PartnerLanguage.EN))
        assertEquals(Exception().partnerMessage(PartnerLanguage.RU),
            Exception("").partnerMessage(PartnerLanguage.RU))
    }

    @Test fun cancellationIsNotPresentedAsAnError() {
        val cancellation = CancellationException("Screen closed")
        val thrown = assertFailsWith<CancellationException> { cancellation.partnerMessage(PartnerLanguage.RU) }
        assertSame(cancellation, thrown)
    }
}
