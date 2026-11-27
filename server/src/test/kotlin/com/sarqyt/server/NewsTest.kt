package com.sarqyt.server

import com.sarqyt.api.NewsUpsertRequest
import com.sarqyt.model.NewsPost
import com.sarqyt.server.db.ALL_TABLES
import com.sarqyt.server.service.NewsService
import org.jetbrains.exposed.sql.Database
import org.jetbrains.exposed.sql.SchemaUtils
import org.jetbrains.exposed.sql.transactions.transaction
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

/** «Новости Sarqyt»: лента на главной, которую ведём мы из админки. */
class NewsTest {
    private var clock = 1_000L
    private lateinit var news: NewsService

    @BeforeTest
    fun setUp() {
        Database.connect("jdbc:h2:mem:news-${System.nanoTime()};MODE=PostgreSQL;DB_CLOSE_DELAY=-1", driver = "org.h2.Driver")
        transaction { SchemaUtils.create(*ALL_TABLES) }
        news = NewsService { clock }
    }

    @AfterTest
    fun tearDown() = transaction { SchemaUtils.drop(*ALL_TABLES) }

    private fun post(id: String, published: Boolean = true) =
        news.upsert(NewsUpsertRequest(id = id, title = "Пост $id", body = "Текст", published = published))

    @Test
    fun `пост об обновлении заводится один раз и не воскресает после удаления`() {
        news.seedLaunchOnce()
        assertEquals(listOf(NewsPost.LAUNCH.id), news.published().posts.map { it.id })

        news.delete(NewsPost.LAUNCH.id)
        news.seedLaunchOnce()
        assertTrue(news.published().posts.isEmpty())
    }

    @Test
    fun `свежие первыми, скрытые покупателю не видны`() {
        post("old"); clock = 2_000
        post("new"); clock = 3_000
        post("hidden", published = false)

        assertEquals(listOf("new", "old"), news.published().posts.map { it.id })
        assertEquals(3, news.all().items.size)
    }

    @Test
    fun `правка не поднимает пост наверх`() {
        post("first"); clock = 2_000
        post("second"); clock = 3_000
        news.upsert(NewsUpsertRequest(id = "first", title = "Исправлено", body = ""))

        val ids = news.published().posts.map { it.id }
        assertEquals(listOf("second", "first"), ids)
        assertEquals("Исправлено", news.published().posts.last().title)
    }

    @Test
    fun `картинка только по https`() {
        val e = assertFailsWith<ApiException> {
            news.upsert(NewsUpsertRequest(id = "img", title = "Т", body = "", imageUrl = "http://x/y.png"))
        }
        assertEquals(400, e.status)
    }
}
