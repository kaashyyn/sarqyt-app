package com.sarqyt.server.security

import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel
import com.google.zxing.qrcode.encoder.Encoder

/**
 * QR в виде SVG.
 *
 * Рисует сервер, а не кабинет: кабинет — Compose HTML, и тащить в него
 * JS-кодировщик ради одной картинки не за что. SVG, а не PNG, потому что
 * этот код печатают и наклеивают на кассу — растр на печати рассыпается.
 *
 * Уровень коррекции Q: наклейка на кассе живёт под брызгами и пальцами,
 * и четверть потерянного модуля она должна пережить.
 */
fun qrSvg(payload: String, quietZone: Int = 2): String {
    val matrix = Encoder.encode(
        payload,
        ErrorCorrectionLevel.Q,
        mapOf(EncodeHintType.CHARACTER_SET to "UTF-8"),
    ).matrix ?: error("Не удалось закодировать QR")

    val side = matrix.width + quietZone * 2

    // Один путь на все чёрные модули вместо тысячи <rect>: и файл меньше,
    // и браузер такое отрисовывает без задержки на слабом планшете.
    val path = buildString {
        for (y in 0 until matrix.height) {
            for (x in 0 until matrix.width) {
                if (matrix[x, y].toInt() == 1) {
                    append("M${x + quietZone} ${y + quietZone}h1v1h-1z")
                }
            }
        }
    }

    // Обычная строка с экранированием, а не raw: raw-строка не может
    // кончаться кавычкой — тройная кавычка закрывает её раньше. Ровно на
    // этом здесь и терялась закрывающая кавычка у aria-label, после чего
    // разбор атрибутов съезжал и картинка не рисовалась вовсе.
    return "<svg xmlns=\"http://www.w3.org/2000/svg\" viewBox=\"0 0 $side $side\" " +
        "shape-rendering=\"crispEdges\" role=\"img\" aria-label=\"QR\">" +
        "<rect width=\"$side\" height=\"$side\" fill=\"#fff\"/>" +
        "<path d=\"$path\" fill=\"#000\"/></svg>"
}
