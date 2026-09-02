package com.sarqyt.server.service

import com.sarqyt.api.NewsItemDto
import com.sarqyt.api.NewsResponse
import com.sarqyt.api.NewsUpsertRequest
import com.sarqyt.server.ApiException
import com.sarqyt.server.db.NewsItems
import org.jetbrains.exposed.sql.SortOrder
import org.jetbrains.exposed.sql.deleteWhere
import org.jetbrains.exposed.sql.insert
import org.jetbrains.exposed.sql.selectAll
import org.jetbrains.exposed.sql.transactions.transaction
import org.jetbrains.exposed.sql.update
import org.jetbrains.exposed.sql.SqlExpressionBuilder.eq

class NewsService {
    fun published(): NewsResponse = transaction {
        NewsResponse(NewsItems.selectAll().where { NewsItems.published eq true }
            .orderBy(NewsItems.sortOrder to SortOrder.ASC)
            .map(::dto))
    }

    fun all(): NewsResponse = transaction {
        NewsResponse(NewsItems.selectAll().orderBy(NewsItems.sortOrder to SortOrder.ASC).map(::dto))
    }

    fun upsert(request: NewsUpsertRequest): NewsItemDto = transaction {
        require(request.id.matches(Regex("[a-zA-Z0-9_-]{1,80}"))) { "Некорректный id новости" }
        val exists = NewsItems.selectAll().where { NewsItems.id eq request.id }.count() > 0
        if (exists) NewsItems.update({ NewsItems.id eq request.id }) { row ->
            row[badge] = request.badge.take(120); row[title] = request.title.take(240); row[body] = request.body
            row[icon] = request.icon.take(40); row[published] = request.published; row[sortOrder] = request.sortOrder
        } else NewsItems.insert { row ->
            row[id] = request.id; row[badge] = request.badge.take(120); row[title] = request.title.take(240); row[body] = request.body
            row[icon] = request.icon.take(40); row[published] = request.published; row[sortOrder] = request.sortOrder
        }
        NewsItems.selectAll().where { NewsItems.id eq request.id }.single().let(::dto)
    }

    fun delete(id: String) = transaction {
        if (NewsItems.deleteWhere { NewsItems.id eq id } == 0) throw ApiException(404, "NOT_FOUND", "Новость не найдена")
    }

    private fun dto(row: org.jetbrains.exposed.sql.ResultRow) = NewsItemDto(row[NewsItems.id], row[NewsItems.badge], row[NewsItems.title], row[NewsItems.body], row[NewsItems.icon], row[NewsItems.published], row[NewsItems.sortOrder])
}
