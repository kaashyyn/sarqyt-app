package com.sarqyt.partner

import com.sarqyt.api.ErrorCode
import com.sarqyt.network.SarqytApiException
import kotlinx.coroutines.CancellationException

/** Only API business errors are suitable for display; native exceptions contain diagnostics. */
internal fun Throwable.partnerMessage(language: PartnerLanguage): String {
    if (this is CancellationException) throw this
    if (this is SarqytApiException) {
        if (code != ErrorCode.INTERNAL && message.isNotBlank()) return message
        return when (language) {
            PartnerLanguage.RU -> "Сервис временно недоступен. Попробуйте позже."
            PartnerLanguage.KZ -> "Сервис уақытша қолжетімсіз. Кейінірек қайталап көріңіз."
            PartnerLanguage.EN -> "The service is temporarily unavailable. Please try again later."
        }
    }
    return when (language) {
        PartnerLanguage.RU -> "Не удалось выполнить запрос. Проверьте соединение и попробуйте ещё раз."
        PartnerLanguage.KZ -> "Сұрауды орындау мүмкін болмады. Байланысты тексеріп, қайталап көріңіз."
        PartnerLanguage.EN -> "The request failed. Check your connection and try again."
    }
}
