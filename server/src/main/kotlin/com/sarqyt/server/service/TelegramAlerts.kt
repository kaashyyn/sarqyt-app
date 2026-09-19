package com.sarqyt.server.service

import com.sarqyt.server.Config
import com.sarqyt.server.db.TelegramAlerts
import org.jetbrains.exposed.sql.insert
import java.time.Instant

/** Called inside the business transaction: rollback also removes the alert. */
internal fun queueTelegramAlert(config: Config, event: String, message: String) {
    if (!config.telegramBotEnabled) return
    config.telegramBotAdmins.forEach { chat ->
        TelegramAlerts.insert {
            it[TelegramAlerts.event] = event
            it[chatId] = chat
            it[TelegramAlerts.message] = message
            it[createdAt] = Instant.now()
        }
    }
}
