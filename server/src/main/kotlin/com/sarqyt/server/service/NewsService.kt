package com.sarqyt.server.service

import com.sarqyt.api.AdminNewsItem
import com.sarqyt.api.AdminNewsResponse
import com.sarqyt.api.NewsResponse
import com.sarqyt.api.NewsUpsertRequest
import com.sarqyt.model.NewsPost
import com.sarqyt.server.ApiException
import com.sarqyt.server.db.NewsPosts
import com.sarqyt.server.db.ServerState
import org.jetbrains.exposed.sql.ResultRow
import org.jetbrains.exposed.sql.SortOrder
import org.jetbrains.exposed.sql.SqlExpressionBuilder.eq
import org.jetbrains.exposed.sql.deleteWhere
import org.jetbrains.exposed.sql.insert
import org.jetbrains.exposed.sql.insertIgnore
import org.jetbrains.exposed.sql.selectAll
import org.jetbrains.exposed.sql.transactions.transaction
import org.jetbrains.exposed.sql.update

/**
 * «Новости Sarqyt» — лента наших публикаций на главной приложения.
 *
 * Первую публикацию, о большом обновлении, сервер заводит сам один раз
 * ([seedLaunchOnce]). Отметка о том, что она заведена, лежит отдельно
 * от самой строки: удалённый из админки пост не должен воскресать при
 * следующем перезапуске.
 */
class NewsService(private val now: () -> Long = { System.currentTimeMillis() / 1000 }) {

    /** Что видит покупатель: опубликованное, свежее первым. */
    fun published(limit: Int = 10): NewsResponse = transaction {
        NewsResponse(
            NewsPosts.selectAll().where { NewsPosts.published eq true }
                .orderBy(NewsPosts.publishedAt to SortOrder.DESC)
                .limit(limit)
                .map(::post),
        )
    }

    /** Всё, включая скрытое. */
    fun all(): AdminNewsResponse = transaction {
        AdminNewsResponse(
            NewsPosts.selectAll()
                .orderBy(NewsPosts.publishedAt to SortOrder.DESC)
                .map { AdminNewsItem(post(it), it[NewsPosts.published]) },
        )
    }

    /**
     * Новый пост или правка. Дата публикации ставится при создании и
     * при правке не меняется: исправленная опечатка не должна поднимать
     * старую новость наверх ленты.
     */
    fun upsert(request: NewsUpsertRequest): AdminNewsItem {
        val id = request.id.trim()
        if (!id.matches(ID)) throw ApiException(400, "BAD_REQUEST", "Некорректный id: латиница, цифры, дефис")
        val title = request.title.trim().take(120)
        if (title.isBlank()) throw ApiException(400, "BAD_REQUEST", "Заголовок обязателен")
        val body = request.body.trim().take(600)
        val image = request.imageUrl.trim().take(500)
        if (image.isNotEmpty() && !image.startsWith("https://")) {
            throw ApiException(400, "BAD_REQUEST", "Картинка — ссылка https://")
        }
        transaction {
            val exists = NewsPosts.selectAll().where { NewsPosts.id eq id }.count() > 0
            if (exists) {
                NewsPosts.update({ NewsPosts.id eq id }) {
                    it[NewsPosts.title] = title
                    it[NewsPosts.body] = body
                    it[imageUrl] = image
                    it[published] = request.published
                }
            } else {
                NewsPosts.insert {
                    it[NewsPosts.id] = id
                    it[NewsPosts.title] = title
                    it[NewsPosts.body] = body
                    it[imageUrl] = image
                    it[published] = request.published
                    it[publishedAt] = now()
                }
            }
        }
        // Пост могли удалить между сохранением и ответом — тогда 404, а не 500.
        return all().items.firstOrNull { it.post.id == id }
            ?: throw ApiException(404, "NOT_FOUND", "Пост не найден")
    }

    fun delete(id: String) = transaction {
        if (NewsPosts.deleteWhere { NewsPosts.id eq id } == 0) {
            throw ApiException(404, "NOT_FOUND", "Пост не найден")
        }
    }

    /**
     * Заводит пост об обновлении, если не заводил раньше.
     *
     * Флаг захватывается атомарно (`INSERT … ON CONFLICT DO NOTHING`):
     * два сервера, стартовавшие одновременно, не столкнутся на ключе —
     * пост заведёт только тот, чья вставка флага прошла.
     */
    fun seedLaunchOnce() = transaction {
        val claimed = ServerState.insertIgnore {
            it[key] = ServerState.NEWS_LAUNCH_SEEDED
            it[value] = now().toString()
        }.insertedCount > 0
        if (!claimed) return@transaction
        NewsPosts.insertIgnore {
            it[id] = NewsPost.LAUNCH.id
            it[title] = NewsPost.LAUNCH.title
            it[body] = NewsPost.LAUNCH.body
            it[imageUrl] = ""
            it[published] = true
            it[publishedAt] = now()
        }
    }

    private fun post(row: ResultRow) = NewsPost(
        id = row[NewsPosts.id],
        title = row[NewsPosts.title],
        body = row[NewsPosts.body],
        imageUrl = row[NewsPosts.imageUrl],
        publishedAt = row[NewsPosts.publishedAt],
    )

    private companion object {
        val ID = Regex("[a-zA-Z0-9_-]{1,80}")
    }
}
