package com.sarqyt.server

import com.sarqyt.model.Category
import com.sarqyt.server.db.Merchants
import com.sarqyt.server.service.CatalogService
import org.jetbrains.exposed.sql.Database
import org.jetbrains.exposed.sql.SchemaUtils
import org.jetbrains.exposed.sql.SqlExpressionBuilder.eq
import org.jetbrains.exposed.sql.insert
import org.jetbrains.exposed.sql.update
import org.jetbrains.exposed.sql.transactions.transaction
import java.time.Instant
import kotlin.test.Test
import kotlin.test.assertEquals

class VenueCatalogTest {
    @Test
    fun directoryIncludesVenuesWithoutListingsAndFiltersInactiveAndOtherCities() {
        Database.connect("jdbc:h2:mem:venues-${System.nanoTime()};MODE=PostgreSQL;DB_CLOSE_DELAY=-1", driver = "org.h2.Driver")
        transaction {
            SchemaUtils.create(Merchants)
            for ((key, city, active) in listOf(
                Triple("near", "almaty", true), Triple("far", "almaty", true),
                Triple("closed", "almaty", false), Triple("other", "astana", true),
            )) {
                Merchants.insert {
                    it[id] = key
                    it[name] = key
                    it[category] = Category.CAFE
                    it[Merchants.city] = city
                    it[Merchants.active] = active
                    it[lat] = if (key == "near") 43.207916 else 43.25
                    it[lng] = 76.876856
                    it[address] = "Улица Щепкина, 42 к2"
                    it[imageUrl] = ""
                    it[loginCode] = key
                    it[createdAt] = Instant.now()
                }
            }
        }
        try {
            val venues = CatalogService().venues("almaty", 43.207916, 76.876856)
            assertEquals(listOf("near", "far"), venues.map { it.id })
            assertEquals("Улица Щепкина, 42 к2", venues.first().address)
            assertEquals(43.207916, venues.first().lat)
            assertEquals(3, CatalogService().venues().size)

            // С кэшем выборка переиспользуется, а сортировка — своя на каждую точку.
            val cached = CatalogService(cacheTtlMillis = 60_000)
            assertEquals(listOf("near", "far"), cached.venues("almaty", 43.207916, 76.876856).map { it.id })
            transaction { Merchants.update({ Merchants.id eq "far" }) { it[Merchants.active] = false } }
            assertEquals(listOf("far", "near"), cached.venues("almaty", 43.3, 76.876856).map { it.id })
            assertEquals(listOf("near"), CatalogService().venues("almaty").map { it.id })
        } finally {
            transaction { SchemaUtils.drop(Merchants) }
        }
    }
}
