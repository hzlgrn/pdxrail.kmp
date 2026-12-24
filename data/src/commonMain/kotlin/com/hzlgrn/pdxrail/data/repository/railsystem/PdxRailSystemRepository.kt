package com.hzlgrn.pdxrail.data.repository.railsystem

import app.cash.sqldelight.Query
import app.cash.sqldelight.coroutines.asFlow
import app.cash.sqldelight.coroutines.mapToList
import com.hzlgrn.pdxrail.data.db.AppDatabase
import com.hzlgrn.pdxrail.data.db.Railsystem_rail_line
import com.hzlgrn.pdxrail.data.db.Railsystem_rail_stop
import com.hzlgrn.pdxrail.data.geo.LatLon
import com.hzlgrn.pdxrail.data.help.PdxRailSystemHelper.radiusPingLocIds
import com.hzlgrn.pdxrail.data.model.ArrivalItemData
import com.hzlgrn.pdxrail.data.model.ArrivalMarkerData
import com.hzlgrn.pdxrail.data.model.RailSystemMapData
import com.hzlgrn.pdxrail.data.net.PdxRailSystemClient
import com.hzlgrn.pdxrail.data.repository.RailSystemRepository
import com.russhwolf.settings.Settings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.isActive
import kotlin.time.Clock
import kotlin.time.DurationUnit
import kotlin.time.toDuration

class PdxRailSystemRepository(
    private val appDatabase: AppDatabase,
    private val pdxRailSystemClient: PdxRailSystemClient,
    private val settings: Settings,
) : RailSystemRepository {

    override fun flowRailSystemMapDataByRegion(
        north: Double, south: Double, east: Double, west: Double,
    ): Flow<List<RailSystemMapData>> = flowMapData(
        appDatabase.railStopQueries.railStopsByRegion(north = north, south = south, east = east, west = west),
        appDatabase.railLineQueries.railLinesByRegion(north = north, south = south, east = east, west = west),
    )

    override fun flowRailSystemMapData(): Flow<List<RailSystemMapData>> = flowMapData(
        appDatabase.railStopQueries.railStops(),
        appDatabase.railLineQueries.railLines(),
    )

    private fun flowMapData(
        stopsQuery: Query<Railsystem_rail_stop>,
        linesQuery: Query<Railsystem_rail_line>,
    ): Flow<List<RailSystemMapData>> {
        val stopsFlow = stopsQuery.asFlow()
            .mapToList(Dispatchers.Default)
            .map { rows -> rows.map { RailSystemMapData.Stop(it.uniqueid, it.station, it.type, it.latitude, it.longitude) } }

        val linesFlow = linesQuery.asFlow()
            .mapToList(Dispatchers.Default)
            .map { rows -> rows.map { RailSystemMapData.Line(it.line, it.passage, it.type, it.polyline_string) } }

        return combine(stopsFlow, linesFlow) { stops, lines -> lines + stops }.conflate()
    }

    override suspend fun getLocIds(latLon: LatLon, isStreetCar: Boolean): List<Long> {
        val now = Clock.System.now().toEpochMilliseconds()
        val lat = latLon.lat
        val lon = latLon.lon

        val radiusInFeet: Long = latLon.radiusPingLocIds(isStreetCar)

        val cacheKey = "$lat,$lon"
        val cached = appDatabase.locIdQueries.getForLatLon(cacheKey).executeAsOneOrNull()
        val lastUpdated = cached?.updated ?: 0L
        if ((now - lastUpdated) <= THROTTLE_LOCID) {
            return cached?.csvlocid?.split(',').orEmpty().mapNotNull { it.toLongOrNull() }
        }

        wsV1Stops(radiusInFeet, lat, lon, isStreetCar)
        // Re-read: wsV1Stops upserts the row above.
        val csvLocId = appDatabase.locIdQueries.getForLatLon(cacheKey).executeAsOneOrNull()?.csvlocid
        return csvLocId?.split(',').orEmpty().mapNotNull { it.toLongOrNull() }
    }

    @OptIn(FlowPreview::class)
    override fun flowArrivalMarkers(
        locIds: List<Long>
    ): Flow<List<ArrivalMarkerData>> {
        return appDatabase.arrivalQueries
            .getArrivalMarkers(locIds)
            .asFlow()
            .debounce(DELIVERY_DEBOUNCE_MS.toDuration(DurationUnit.MILLISECONDS))
            .mapToList(Dispatchers.Default)
            .map { list ->
                if (!arrivalsFresh(locIds)) return@map emptyList()
                list.map {
                    ArrivalMarkerData(
                        it.short_sign,
                        it.lat,
                        it.lng,
                        it.heading.toInt(),
                    )
                }
            }
    }

    override fun foreverGetArrivals(locIds: List<Long>, isStreetCar: Boolean): Flow<Boolean> = flow {
        // Note: in kotlinx-coroutines 1.10 the flow builder receiver (FlowCollector)
        // is no longer a CoroutineScope, so use currentCoroutineContext().
        while (currentCoroutineContext().isActive) {
            // wsV2Arrivals never throws; it reports failures as `false`.
            val didArrivalFetchSucceed = wsV2Arrivals(locIds, isStreetCar)
            emit(didArrivalFetchSucceed)
            delay(THROTTLE_GET_ARRIVALS_S.toDuration(DurationUnit.SECONDS))
        }
    }

    @OptIn(FlowPreview::class)
    override fun flowArrivalItems(locIds: List<Long>): Flow<List<ArrivalItemData>> {
        return appDatabase.arrivalQueries.arrivalItemsForLocIds(locIds)
            .asFlow()
            .debounce(DELIVERY_DEBOUNCE_MS.toDuration(DurationUnit.MILLISECONDS))
            .mapToList(Dispatchers.Default)
            .map { rows ->
                if (!arrivalsFresh(locIds)) return@map emptyList()
                rows.map { row ->
                    ArrivalItemData(
                        scheduled = row.scheduled,
                        estimated = row.estimated,
                        shortSign = row.short_sign,
                        lat = row.lat ?: 0.0,
                        lon = row.lng ?: 0.0,
                        heading = (row.heading ?: 0L).toFloat(),
                        hasBlockPosition = row.block_position_id != null,
                    )
                }
            }
    }

    /** True when a successful arrivals fetch happened within [EXPIRE_ARRIVALS]. */
    private fun arrivalsFresh(locIds: List<Long>): Boolean {
        val lastFetch = settings.getLong(arrivalsSettingsKey(locIds), 0L)
        return Clock.System.now().toEpochMilliseconds() - lastFetch <= EXPIRE_ARRIVALS
    }

    private suspend fun wsV1Stops(radiusInFeet: Long, lat: Double, lon: Double, isStreetCar: Boolean) {
        try {
            val response = pdxRailSystemClient.wsV1Stops(radiusInFeet, lat, lon, isStreetCar)
            val locations = response.resultSet.location
            if (!locations.isNullOrEmpty()) {
                val csvLocId = locations.filter { location ->
                    isStreetCar
                            || location.desc?.contains("MAX", ignoreCase = true) == true
                            || location.desc?.contains("WES", ignoreCase = true) == true
                }.joinToString(",") { it.locid.toString() }

                appDatabase.locIdQueries.upsert(
                    latlon = "$lat,$lon",
                    updated = Clock.System.now().toEpochMilliseconds(),
                    csvlocid = csvLocId,
                )
            }
        } catch (_: Exception) {
            // non-fatal: stale or missing locId cache is handled at caller
        }
    }

    /**
     * Fetches arrivals for [locIds] and writes them to the database.
     *
     * Returns true when the data is current (freshly fetched, or there was
     * nothing to fetch) and false when the request failed. Never throws:
     * failures are reported as false so the [foreverGetArrivals] polling loop
     * survives transient errors and callers can tell a failure apart from a
     * genuinely empty result set.
     */
    private suspend fun wsV2Arrivals(locIds: List<Long>, isStreetCar: Boolean): Boolean {
        val csvLocId = locIds.joinToString(",")
        if (csvLocId.isBlank()) return true

        try {
            val response = pdxRailSystemClient.wsV2Arrivals(csvLocId, isStreetCar)

            // Take resultSet regardless of response code?
            val validArrivals = response.resultSet.arrival.orEmpty().filter { arrival ->
                if (isStreetCar) {
                    arrival.fullSign.contains("streetcar", ignoreCase = true)
                } else {
                    arrival.fullSign.contains("MAX", ignoreCase = true)
                            || arrival.fullSign.contains("WES", ignoreCase = true)
                }
            }

            appDatabase.transaction {
                appDatabase.arrivalQueries.deleteByLocIds(locIds)
                validArrivals.mapNotNull { it.blockPosition }.forEach { bp ->
                    appDatabase.blockPositionQueries.insertOrReplace(
                        id = bp.id,
                        route_number = bp.routeNumber.toLong(),
                        sign_message = bp.signMessage,
                        heading = bp.heading.toLong(),
                        next_stop_seq = bp.nextStopSeq.toLong(),
                        trip_id = bp.tripID,
                        at = bp.at,
                        sign_message_long = bp.signMessageLong,
                        last_loc_id = bp.lastLocID,
                        next_loc_id = bp.nextLocID,
                        last_stop_seq = bp.lastStopSeq?.toLong(),
                        vehicle_id = bp.vehicleID?.toLong(),
                        new_trip = bp.newTrip.boolToLong(),
                        direction = bp.direction.toLong(),
                        lat = bp.lat,
                        lng = bp.lng,
                    )
                }
                validArrivals.forEach { arrival ->
                    appDatabase.arrivalQueries.insertIgnore(
                        id = arrival.id,
                        feet = arrival.feet?.toLong() ?: 0L,
                        in_congestion = arrival.inCongestion?.boolToLong(),
                        departed = arrival.departed?.boolToLong(),
                        scheduled = arrival.scheduled,
                        load_percentage = arrival.loadPercentage?.toLong(),
                        short_sign = arrival.shortSign,
                        estimated = arrival.estimated,
                        detoured = arrival.detoured.boolToLong(),
                        trip_id = arrival.tripId,
                        dir = arrival.dir.toLong(),
                        block_id = arrival.blockID,
                        route = arrival.route.toLong(),
                        piece = arrival.piece,
                        full_sign = arrival.fullSign,
                        drop_off_only = arrival.dropOffOnly?.boolToLong(),
                        vehicle_id = arrival.vehicleID,
                        show_miles_away = arrival.showMilesAway?.boolToLong(),
                        locid = arrival.locid,
                        new_trip = arrival.newTrip.boolToLong(),
                        status = arrival.status,
                        block_position_id = arrival.blockPosition?.id,
                    )
                }
            }

            val now = Clock.System.now().toEpochMilliseconds()
            settings.putLong(arrivalsSettingsKey(locIds), now)
            pruneExpiredArrivalKeys(now)
        } catch (_: Exception) {
            return false
        }

        return true
    }

    /**
     * Bounds the settings store: drops freshness keys for locId sets that have
     * been expired longer than [EXPIRE_ARRIVALS]. Such keys read as stale anyway
     * (default 0), so removing them changes nothing observable.
     */
    private fun pruneExpiredArrivalKeys(now: Long) {
        val cutoff = now - EXPIRE_ARRIVALS
        settings.keys
            .filter { it.startsWith(ARRIVALS_KEY_PREFIX) }
            .forEach { key -> if (settings.getLong(key, 0L) < cutoff) settings.remove(key) }
    }

    companion object {
        internal const val THROTTLE_LOCID = 86400000L // 24 hours
        const val THROTTLE_GET_ARRIVALS_S = 10L // arrivals polling interval (10 seconds)
        const val EXPIRE_ARRIVALS = 300000L // 5 minutes
        const val DELIVERY_DEBOUNCE_MS = 600L

        // Single owner of the freshness settings key (see Task 3 of the arch plan).
        internal const val ARRIVALS_KEY_PREFIX = "arrivals-"
        internal fun arrivalsSettingsKey(locIds: List<Long>): String =
            "$ARRIVALS_KEY_PREFIX${locIds.joinToString("-")}"
    }
}

private fun Boolean.boolToLong() = if (this) 1L else 0L
