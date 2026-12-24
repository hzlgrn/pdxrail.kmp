package com.hzlgrn.pdxrail.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.hzlgrn.pdxrail.compose.pdxrail.toArrivalsGeoJsonString
import com.hzlgrn.pdxrail.data.geo.LatLon
import com.hzlgrn.pdxrail.data.help.PdxRailSystemHelper
import com.hzlgrn.pdxrail.data.repository.RailSystemRepository
import com.hzlgrn.pdxrail.data.toRailSystemArrivalItem
import com.hzlgrn.pdxrail.data.toRailSystemMapItem
import com.hzlgrn.pdxrail.viewmodel.map.MapBounds
import com.hzlgrn.pdxrail.viewmodel.map.MapViewport
import com.hzlgrn.pdxrail.viewmodel.railsystem.RailSystemArrivals
import com.hzlgrn.pdxrail.viewmodel.railsystem.RailSystemMapItem
import com.hzlgrn.pdxrail.viewmodel.railsystem.RailSystemMapState
import com.hzlgrn.pdxrail.viewmodel.railsystem.StopType
import com.hzlgrn.pdxrail.viewmodel.railsystem.toGeoJsonString
import com.russhwolf.settings.Settings
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.maplibre.compose.sources.GeoJsonData
import org.maplibre.spatialk.geojson.Feature
import org.maplibre.spatialk.geojson.FeatureCollection
import org.maplibre.spatialk.geojson.Point
import org.maplibre.spatialk.geojson.toJson

class PdxRailViewModel(
    private val railSystemRepository: RailSystemRepository,
    private val settings: Settings,
) : ViewModel() {

    private val _isMyLocationEnabled = MutableStateFlow(false)
    val isMyLocationEnabled = _isMyLocationEnabled.asStateFlow()
    fun setIsMyLocationEnabled(enabled: Boolean) { _isMyLocationEnabled.value = enabled }

    private val _isDrawerOpen = MutableStateFlow(false)
    val isDrawerOpen = _isDrawerOpen.asStateFlow()
    fun openDrawer(isOpen: Boolean) { _isDrawerOpen.value = isOpen }

    private val _isHelpDialogVisible = MutableStateFlow(false)
    val isHelpDialogVisible = _isHelpDialogVisible.asStateFlow()

    fun initHelpDialog() {
        if (!settings.getBoolean(PdxRailSystemHelper.SETTING_HAS_SHOWN_HELP_DIALOG, false)) {
            settings.putBoolean(PdxRailSystemHelper.SETTING_HAS_SHOWN_HELP_DIALOG, true)
            _isHelpDialogVisible.value = true
        }
    }

    fun showHelpDialog() { _isHelpDialogVisible.value = true }
    fun dismissHelpDialog() { _isHelpDialogVisible.value = false }

    private val _railSystemMap = MutableStateFlow<RailSystemMapState>(RailSystemMapState.Idle)
    val railSystemMap = _railSystemMap.asStateFlow()
    private var _flowRailSystemMapJob: Job? = null
        set(job) {
            // Keep showing the last map data while the replacement flow starts
            // emitting; map content comes from the bundled database, so there is
            // no staleness concern while the new data arrives.
            field?.cancel()
            field = job
        }

    fun flowRailSystemMap() = startFlowingMapData(railSystemRepository.flowRailSystemMapData())

    private fun startFlowingMapData(flow: Flow<List<com.hzlgrn.pdxrail.data.model.RailSystemMapData>>) {
        _flowRailSystemMapJob = viewModelScope.launch {
            withContext(Dispatchers.Default) {
                flow.collect { mapData ->
                        with (mapData.map { it.toRailSystemMapItem() }) {
                            val maxStops = filterIsInstance<RailSystemMapItem.Marker.Stop>()
                                .filter { it.type == StopType.MAX }.toImmutableList()
                            val streetcarStops = filterIsInstance<RailSystemMapItem.Marker.Stop>()
                                .filter { it.type == StopType.STREETCAR }.toImmutableList()
                            val commuterStops = filterIsInstance<RailSystemMapItem.Marker.Stop>()
                                .filter { it.type == StopType.COMMUTER }.toImmutableList()

                            // Group line segments by their line code, one FeatureCollection per code.
                            val lineFeatures = filterIsInstance<RailSystemMapItem.LineItem>()
                                .groupBy { it.code }
                                .mapValues { (_, lines) -> GeoJsonData.JsonString(lines.toGeoJsonString()) }

                            RailSystemMapState.Display(
                                maxStopData = maxStops,
                                streetcarStopData = streetcarStops,
                                commuterStopData = commuterStops,

                                maxStops = GeoJsonData.JsonString(
                                    FeatureCollection(
                                        maxStops.map { stopFeature(it, STOP_TYPE_MAX) } +
                                            commuterStops.map { stopFeature(it, STOP_TYPE_COMMUTER) },
                                    ).toJson()
                                ),
                                streetcarStops = GeoJsonData.JsonString(
                                    FeatureCollection(
                                        streetcarStops.map { stopFeature(it, STOP_TYPE_STREETCAR) },
                                    ).toJson()
                                ),

                                lineFeatures = lineFeatures,
                            ).also { display ->
                                withContext(Dispatchers.Main) {
                                    _railSystemMap.value = display
                                }
                            }
                        }
                    }
            }
        }
    }

    private val _stationText = MutableStateFlow("")
    val stationText = _stationText.asStateFlow()

    private val _selectedStopPosition = MutableStateFlow<LatLon?>(null)
    val selectedStopPosition = _selectedStopPosition.asStateFlow()

    fun clearSelectedStop() {
        // Stop polling arrivals for the deselected stop.
        _flowRailSystemArrivalsJob = null
        lastArrivalsRequest = null
        _selectedStopPosition.value = null
        _stationText.value = ""
        _isDrawerOpen.value = false
    }

    fun onClickStop(stop: RailSystemMapItem.Marker.Stop) {
        _stationText.value = stop.stationText ?: ""
        _selectedStopPosition.value = stop.position
        // WES commuter rail is NOT streetcar: requesting with isStreetCar = true
        // hits the streetcar API and filters out every commuter arrival.
        flowArrivals(stop.position, isStreetCar = stop.type == StopType.STREETCAR)
    }

    private val _railSystemArrivals = MutableStateFlow<RailSystemArrivals>(RailSystemArrivals.Idle)
    val railSystemArrivals = _railSystemArrivals.asStateFlow()
    private var _flowRailSystemArrivalsJob: Job? = null
        set(job) {
            field?.cancel()
            if (field == null) _railSystemArrivals.value = RailSystemArrivals.Idle
            field = job
        }

    private var lastArrivalsRequest: Pair<LatLon, Boolean>? = null

    /** Stops the arrivals polling loop; the platform calls this when the app goes background. */
    fun onAppBackground() {
        _flowRailSystemArrivalsJob = null
    }

    /** Restarts arrivals polling for the last selected stop, if any. */
    fun onAppForeground() {
        lastArrivalsRequest?.let { (position, isStreetCar) -> flowArrivals(position, isStreetCar) }
    }

    private fun flowArrivals(position: LatLon, isStreetCar: Boolean) {
        lastArrivalsRequest = position to isStreetCar
        _flowRailSystemArrivalsJob = viewModelScope.launch {
            _railSystemArrivals.value = RailSystemArrivals.Loading
            withContext(Dispatchers.Default) {
                val locIds = railSystemRepository.getLocIds(position, isStreetCar)
                combine(
                    railSystemRepository.foreverGetArrivals(locIds, isStreetCar),
                    railSystemRepository.flowArrivalItems(locIds),
                    railSystemRepository.flowArrivalMarkers(locIds),
                ) { pollOk, itemData, markerData ->
                    if (!pollOk && itemData.isEmpty()) {
                        // The latest poll failed and there is no fresh data in the
                        // database, so surface an explicit error state instead of a
                        // misleading "no arrivals" one.
                        RailSystemArrivals.Error
                    } else {
                        val mapItems = markerData.map { it.toRailSystemMapItem() }
                        RailSystemArrivals.Display(
                            details = itemData.map { it.toRailSystemArrivalItem() }.toImmutableList(),
                            arrivalFeatures = GeoJsonData.JsonString(mapItems.toArrivalsGeoJsonString()),
                        )
                    }
                }.collect { display ->
                    withContext(Dispatchers.Main) {
                        _railSystemArrivals.value = display
                    }
                }
            }
        }
    }

    private val _isMapLoaded = MutableStateFlow(false)
    val isMapLoaded = _isMapLoaded.asStateFlow()
    fun onMapLoaded() {
        if (!_isMapLoaded.value) {
            _isMapLoaded.value = true
            flowRailSystemMap()
        }
    }

    private val _mapViewport = MutableStateFlow<MapViewport?>(null)
    val mapViewport = _mapViewport.asStateFlow()

    private var _mapRegionJob: Job? = null
    private var lastMapBounds: MapBounds? = null

    fun updateMapViewport(viewport: MapViewport) {
        _mapViewport.value = viewport
        val bounds = viewport.bounds ?: return
        _mapRegionJob?.cancel()
        _mapRegionJob = viewModelScope.launch {
            if (lastMapBounds != null && bounds == lastMapBounds) return@launch
            lastMapBounds = bounds
            startFlowingMapData(
                railSystemRepository.flowRailSystemMapDataByRegion(
                    north = bounds.north,
                    south = bounds.south,
                    east = bounds.east,
                    west = bounds.west,
                )
            )
        }
    }

    private fun stopFeature(
        stop: RailSystemMapItem.Marker.Stop,
        type: String,
    ): Feature<Point, JsonObject> = Feature(
        geometry = Point(stop.position.lon, stop.position.lat),
        properties = buildJsonObject {
            put("id", stop.uniqueId.uniqueIdString)
            put("type", type)
        },
    )

    companion object {
        private const val STOP_TYPE_MAX = "max"
        private const val STOP_TYPE_COMMUTER = "commuter"
        private const val STOP_TYPE_STREETCAR = "streetcar"
    }
}
