package com.sarqyt.server.pos

import com.sarqyt.api.PosCatalogPreview
import com.sarqyt.api.PosConnectionStatus
import com.sarqyt.server.ApiException

interface PosCatalogClient {
    val provider: com.sarqyt.api.PosProvider
    fun preview(): PosCatalogPreview
}

class PosIntegrationService(
    configuration: PosConfiguration,
    factory: (PosConnection) -> PosCatalogClient = { connection -> when (connection) {
        is IikoConnection -> IikoCatalogClient(connection)
        is PosterConnection -> PosterCatalogClient(connection)
        is RkeeperDeliveryConnection -> RkeeperDeliveryCatalogClient(connection)
    } },
) {
    private val clients = configuration.allConnections.associate { it.merchantId to factory(it) }

    fun status(merchantId: String): PosConnectionStatus = if (merchantId in clients) {
        PosConnectionStatus(configured = true, provider = clients.getValue(merchantId).provider, catalogPreviewSupported = true)
    } else PosConnectionStatus(configured = false)

    fun preview(merchantId: String): PosCatalogPreview {
        val client = clients[merchantId]
            ?: throw ApiException(409, "POS_NOT_CONFIGURED", "Кассовая система ещё не подключена")
        try {
            return client.preview()
        } catch (failure: PosFailure) {
            val name = when (client.provider) {
                com.sarqyt.api.PosProvider.IIKO -> "iiko"
                com.sarqyt.api.PosProvider.POSTER -> "Poster"
                com.sarqyt.api.PosProvider.RKEEPER_DELIVERY -> "r_keeper Delivery"
            }
            val (status, message) = when (failure.kind) {
                PosFailure.Kind.AUTHENTICATION -> 502 to "Проверьте доступ Саркыт к $name"
                PosFailure.Kind.ORGANIZATION_ACCESS -> 502 to "В доступе $name нет настроенного заведения"
                PosFailure.Kind.MENU_ACCESS -> 502 to "В $name не найдено настроенное внешнее меню"
                PosFailure.Kind.RATE_LIMITED -> 503 to "$name ограничила запросы. Попробуйте позже"
                PosFailure.Kind.INVALID_RESPONSE -> 502 to "Не удалось прочитать меню $name"
                PosFailure.Kind.UNAVAILABLE -> 503 to "$name временно недоступна. Попробуйте позже"
            }
            throw ApiException(status, "POS_${failure.kind.name}", message)
        }
    }
}
