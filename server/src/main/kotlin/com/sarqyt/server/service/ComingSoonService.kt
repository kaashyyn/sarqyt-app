package com.sarqyt.server.service

import com.sarqyt.api.AdminComingSoonItem
import com.sarqyt.api.AdminComingSoonResponse
import com.sarqyt.api.ComingSoonResponse
import com.sarqyt.api.ComingSoonUpsertRequest
import com.sarqyt.model.Category
import com.sarqyt.model.ComingSoonVenue
import com.sarqyt.server.ApiException
import com.sarqyt.server.db.ComingSoonVenues
import org.jetbrains.exposed.sql.ResultRow
import org.jetbrains.exposed.sql.SortOrder
import org.jetbrains.exposed.sql.SqlExpressionBuilder.eq
import org.jetbrains.exposed.sql.deleteWhere
import org.jetbrains.exposed.sql.insert
import org.jetbrains.exposed.sql.selectAll
import org.jetbrains.exposed.sql.transactions.transaction
import org.jetbrains.exposed.sql.update

/**
 * «Скоро в Sarqyt»: заведения, с которыми договорились.
 *
 * Отсев подключившихся делает сервер, а не приложение. Логика одна на
 * всех ([ComingSoonVenue.visible] лежит в `core`), но считать её на
 * клиенте значило бы отдавать ему строки, которые он всё равно спрячет,
 * — и полагаться на то, что каждая версия приложения считает их одинаково.
 */
class ComingSoonService(private val catalog: CatalogService) {

    /** Что показать покупателю в этом городе. */
    fun published(city: String?): ComingSoonResponse {
        if (city.isNullOrBlank()) return ComingSoonResponse()
        val promised = transaction {
            ComingSoonVenues.selectAll().where { ComingSoonVenues.published eq true }
                .orderBy(ComingSoonVenues.sortOrder to SortOrder.ASC, ComingSoonVenues.name to SortOrder.ASC)
                .map(::venue)
        }
        return ComingSoonResponse(ComingSoonVenue.visible(city, promised, catalog.venues(city = city)))
    }

    /** Всё, что заведено в панели, включая скрытое. */
    fun all(): AdminComingSoonResponse {
        val rows = transaction {
            ComingSoonVenues.selectAll()
                .orderBy(ComingSoonVenues.sortOrder to SortOrder.ASC, ComingSoonVenues.name to SortOrder.ASC)
                .map { row -> venue(row) to (row[ComingSoonVenues.published] to row[ComingSoonVenues.sortOrder]) }
        }
        // Каталог тянем по разу на город, а не по разу на строку.
        val catalogByCity = rows.map { it.first.city }.distinct()
            .associateWith { catalog.venues(city = it) }
        return AdminComingSoonResponse(rows.map { (soon, flags) ->
            val (published, sortOrder) = flags
            val live = ComingSoonVenue.visible(soon.city, listOf(soon), catalogByCity[soon.city].orEmpty()).isEmpty()
            AdminComingSoonItem(venue = soon, published = published, sortOrder = sortOrder, liveInCatalog = live)
        })
    }

    fun upsert(request: ComingSoonUpsertRequest): AdminComingSoonItem {
        val id = request.id.trim()
        if (!id.matches(ID)) throw ApiException(400, "BAD_REQUEST", "Некорректный id: латиница, цифры, дефис")
        val name = request.name.trim().take(200)
        if (name.isBlank()) throw ApiException(400, "BAD_REQUEST", "Название обязательно")
        val city = request.city.trim().take(80)
        if (city.isBlank()) throw ApiException(400, "BAD_REQUEST", "Город обязателен")
        if (request.lat !in -90.0..90.0 || request.lng !in -180.0..180.0) {
            throw ApiException(400, "BAD_REQUEST", "Координаты вне допустимых значений")
        }
        val address = request.address.trim().take(300)
        val logo = request.logo?.trim()?.takeIf { it.isNotBlank() }?.take(80)
        transaction {
            val exists = ComingSoonVenues.selectAll().where { ComingSoonVenues.id eq id }.count() > 0
            if (exists) ComingSoonVenues.update({ ComingSoonVenues.id eq id }) {
                it[ComingSoonVenues.name] = name
                it[ComingSoonVenues.city] = city
                it[ComingSoonVenues.address] = address
                it[ComingSoonVenues.lat] = request.lat
                it[ComingSoonVenues.lng] = request.lng
                it[ComingSoonVenues.category] = request.category.name
                it[ComingSoonVenues.logo] = logo
                it[ComingSoonVenues.published] = request.published
                it[ComingSoonVenues.sortOrder] = request.sortOrder
            } else ComingSoonVenues.insert {
                it[ComingSoonVenues.id] = id
                it[ComingSoonVenues.name] = name
                it[ComingSoonVenues.city] = city
                it[ComingSoonVenues.address] = address
                it[ComingSoonVenues.lat] = request.lat
                it[ComingSoonVenues.lng] = request.lng
                it[ComingSoonVenues.category] = request.category.name
                it[ComingSoonVenues.logo] = logo
                it[ComingSoonVenues.published] = request.published
                it[ComingSoonVenues.sortOrder] = request.sortOrder
            }
        }
        return all().items.first { it.venue.id == id }
    }

    fun delete(id: String) = transaction {
        if (ComingSoonVenues.deleteWhere { ComingSoonVenues.id eq id } == 0) {
            throw ApiException(404, "NOT_FOUND", "Строка не найдена")
        }
    }

    private fun venue(row: ResultRow) = ComingSoonVenue(
        id = row[ComingSoonVenues.id],
        name = row[ComingSoonVenues.name],
        city = row[ComingSoonVenues.city],
        address = row[ComingSoonVenues.address],
        lat = row[ComingSoonVenues.lat],
        lng = row[ComingSoonVenues.lng],
        category = runCatching { Category.valueOf(row[ComingSoonVenues.category]) }.getOrDefault(Category.COFFEE),
        logo = row[ComingSoonVenues.logo],
    )

    private companion object {
        val ID = Regex("[a-zA-Z0-9_-]{1,80}")
    }
}
