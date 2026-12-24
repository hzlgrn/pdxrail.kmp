package com.hzlgrn.pdxrail.data.repository.railsystem

import app.cash.sqldelight.db.SqlDriver
import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import com.hzlgrn.pdxrail.data.db.AppDatabase
import com.hzlgrn.pdxrail.data.db.ensureArrivalCacheTable
import com.hzlgrn.pdxrail.data.geo.LatLon
import com.hzlgrn.pdxrail.data.model.net.WsV1StopsResponse
import com.hzlgrn.pdxrail.data.model.net.WsV2ArrivalsResponse
import com.hzlgrn.pdxrail.data.net.PdxRailSystemClient
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.take
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest

/** Scriptable fake: the [PdxRailSystemClient] seam exists (open methods) so tests can drive success/failure. */
private val noEngine = HttpClient(MockEngine) { engine { addHandler { respond("") } } }

private class FakePdxRailSystemClient : PdxRailSystemClient(noEngine, "http://localhost/", "test-key") {
    var arrivalsResponse: WsV2ArrivalsResponse? = null
    var arrivalsError: Exception? = null
    var stopsResponse: WsV1StopsResponse? = null
    var wsV1Calls = 0
    var wsV2Calls = 0

    override suspend fun wsV1Stops(
        radiusInFeet: Long,
        lat: Double,
        lon: Double,
        isStreetCar: Boolean,
    ): WsV1StopsResponse {
        wsV1Calls++
        return stopsResponse ?: throw IllegalStateException("no scripted wsV1Stops response")
    }

    override suspend fun wsV2Arrivals(csvLocId: String, isStreetCar: Boolean): WsV2ArrivalsResponse {
        wsV2Calls++
        arrivalsError?.let { throw it }
        return arrivalsResponse ?: WsV2ArrivalsResponse(WsV2ArrivalsResponse.ResultSet(queryTime = 0L))
    }
}

private class Fixture(name: String) {
    // Unique temp file per fixture: an in-process sqlite file db survives a failed run otherwise.
    private val dbFile = java.io.File.createTempFile("memdb-$name-", ".db").apply { deleteOnExit() }
    val driver: SqlDriver = JdbcSqliteDriver("jdbc:sqlite:${dbFile.absolutePath}")
    val database = AppDatabase(driver).apply {
        AppDatabase.Schema.create(driver)
        ensureArrivalCacheTable(driver)
    }
    val client = FakePdxRailSystemClient()
    val repository = PdxRailSystemRepository(database, client)
}

private fun arrival(id: String, fullSign: String, locid: Long = 1L) = WsV2ArrivalsResponse.Arrival(
    scheduled = 1_000L,
    detoured = false,
    dir = 0,
    blockID = 0L,
    route = 0,
    shortSign = fullSign.substringBefore(" "),
    fullSign = fullSign,
    id = id,
    locid = locid,
    newTrip = false,
    status = "N",
)

private fun arrivalsResponse(vararg arrivals: WsV2ArrivalsResponse.Arrival) =
    WsV2ArrivalsResponse(WsV2ArrivalsResponse.ResultSet(arrival = arrivals.toList(), queryTime = 0L))

class PdxRailSystemRepositoryTest {

    @Test
    fun foreverGetArrivals_emitsTrueOnClientSuccess() = runTest {
        val f = Fixture("true")
        f.client.arrivalsResponse = arrivalsResponse(arrival("a1", "MAX Blue Line"))

        val first = f.repository.foreverGetArrivals(listOf(1L), isStreetCar = false).first()

        assertTrue(first)
        assertEquals(1, f.client.wsV2Calls)
    }

    @Test
    fun foreverGetArrivals_emitsFalseOnClientError_andKeepsPolling() = runTest {
        val f = Fixture("false")
        f.client.arrivalsError = RuntimeException("network down")

        // take(2) only completes if the flow survives the failure and polls again.
        val emissions = f.repository.foreverGetArrivals(listOf(1L), isStreetCar = false).take(2).toList()

        assertEquals(listOf(false, false), emissions)
        assertEquals(2, f.client.wsV2Calls)
    }

    @Test
    fun flowArrivalItems_returnsFetchedArrivals_untilTheyExpire() = runTest {
        val f = Fixture("expiry")
        val locIds = listOf(7L, 8L)
        f.client.arrivalsResponse = arrivalsResponse(
            arrival("a1", "MAX Blue Line", locid = 7L),
            arrival("a2", "MAX Green Line", locid = 8L),
        )
        f.repository.foreverGetArrivals(locIds, isStreetCar = false).first()

        val fresh = f.repository.flowArrivalItems(locIds).first()
        assertEquals(2, fresh.size)

        // Simulate EXPIRE_ARRIVALS having elapsed since the last fetch.
        val staleAt = kotlin.time.Clock.System.now().toEpochMilliseconds() - PdxRailSystemRepository.EXPIRE_ARRIVALS - 1_000L
        f.database.arrivalCacheQueries.upsert(PdxRailSystemRepository.arrivalsCacheKey(locIds), staleAt)

        val expired = f.repository.flowArrivalItems(locIds).first()
        assertTrue(expired.isEmpty(), "arrivals older than EXPIRE_ARRIVALS must be hidden")
    }

    @Test
    fun streetcarFetch_keepsOnlyStreetcarSigns() = runTest {
        val f = Fixture("streetcar")
        f.client.arrivalsResponse = arrivalsResponse(
            arrival("sc1", "NS Line - Streetcar to PSU"),
            arrival("max1", "MAX Blue Line"),
        )
        f.repository.foreverGetArrivals(listOf(1L), isStreetCar = true).first()

        val items = f.repository.flowArrivalItems(listOf(1L)).first()
        assertEquals(listOf("NS"), items.map { it.shortSign })
    }

    @Test
    fun maxFetch_keepsOnlyMaxAndWesSigns() = runTest {
        val f = Fixture("max")
        f.client.arrivalsResponse = arrivalsResponse(
            arrival("sc1", "NS Line - Streetcar to PSU"),
            arrival("max1", "MAX Blue Line"),
            arrival("wes1", "WES Line"),
        )
        f.repository.foreverGetArrivals(listOf(1L), isStreetCar = false).first()

        val items = f.repository.flowArrivalItems(listOf(1L)).first()
        assertEquals(listOf("MAX", "WES"), items.map { it.shortSign })
    }

    @Test
    fun successfulFetch_prunesExpiredArrivalCacheRows() = runTest {
        val f = Fixture("prune")
        val now = kotlin.time.Clock.System.now().toEpochMilliseconds()
        f.database.arrivalCacheQueries.upsert(
            PdxRailSystemRepository.arrivalsCacheKey(listOf(99L)),
            now - PdxRailSystemRepository.EXPIRE_ARRIVALS - 1_000L,
        )
        f.client.arrivalsResponse = arrivalsResponse(arrival("a1", "MAX Blue Line"))

        f.repository.foreverGetArrivals(listOf(1L), isStreetCar = false).first()

        assertNull(
            f.database.arrivalCacheQueries.getForLocIds(PdxRailSystemRepository.arrivalsCacheKey(listOf(99L)))
                .executeAsOneOrNull(),
            "expired cache rows must be pruned",
        )
        assertTrue(
            (f.database.arrivalCacheQueries.getForLocIds(PdxRailSystemRepository.arrivalsCacheKey(listOf(1L)))
                .executeAsOneOrNull() ?: 0L) > 0L,
        )
    }

    /**
     * Existing installs keep a database at schema version 1 that has no cache
     * table; [ensureArrivalCacheTable] must recreate it. Simulated by dropping
     * the table and re-ensuring it.
     */
    @Test
    fun ensureArrivalCacheTable_recreatesMissingTable() = runTest {
        val f = Fixture("legacy")
        f.driver.execute(null, "DROP TABLE railsystem_arrival_cache", 0) { }
        ensureArrivalCacheTable(f.driver)

        val staleAt = kotlin.time.Clock.System.now().toEpochMilliseconds()
        f.database.arrivalCacheQueries.upsert("1-2", staleAt)
        assertEquals(staleAt, f.database.arrivalCacheQueries.getForLocIds("1-2").executeAsOneOrNull())
    }

    @Test
    fun getLocIds_usesCache_withinThrottle_andRepingsAfterIt() = runTest {
        val f = Fixture("locid")
        val latLon = LatLon(45.51, -122.65)
        val latLonKey = "${latLon.lat},${latLon.lon}"
        val now = kotlin.time.Clock.System.now().toEpochMilliseconds()

        // Fresh cache row: client must not be pinged.
        f.database.locIdQueries.upsert(latlon = latLonKey, updated = now, csvlocid = "11,22")
        assertEquals(listOf(11L, 22L), f.repository.getLocIds(latLon, isStreetCar = false))
        assertEquals(0, f.client.wsV1Calls)

        // Cache older than THROTTLE_LOCID: client is pinged and csv replaced.
        f.database.locIdQueries.upsert(
            latlon = latLonKey,
            updated = now - PdxRailSystemRepository.THROTTLE_LOCID - 1_000L,
            csvlocid = "11,22",
        )
        f.client.stopsResponse = WsV1StopsResponse(
            WsV1StopsResponse.ResultSet(
                queryTime = 0L,
                location = listOf(
                    WsV1StopsResponse.ResultSet.Location(lng = -122.65, dir = "N", lat = 45.51, locid = 33L, desc = "MAX - Sample Station"),
                    WsV1StopsResponse.ResultSet.Location(lng = -122.64, dir = "N", lat = 45.51, locid = 34L, desc = null),
                ),
            )
        )
        assertEquals(listOf(33L), f.repository.getLocIds(latLon, isStreetCar = false))
        assertEquals(1, f.client.wsV1Calls)
    }
}
