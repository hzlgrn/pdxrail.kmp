package com.hzlgrn.pdxrail.compose.pdxrail

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import com.hzlgrn.pdxrail.data.geo.LatLon
import com.hzlgrn.pdxrail.data.help.LineStyles
import com.hzlgrn.pdxrail.data.help.PdxRailSystemHelper
import com.hzlgrn.pdxrail.generated.resources.Res
import com.hzlgrn.pdxrail.generated.resources.attribution_carto
import com.hzlgrn.pdxrail.generated.resources.marker_max_arrival
import com.hzlgrn.pdxrail.generated.resources.marker_max_arrival_blue
import com.hzlgrn.pdxrail.generated.resources.marker_max_arrival_green
import com.hzlgrn.pdxrail.generated.resources.marker_max_arrival_orange
import com.hzlgrn.pdxrail.generated.resources.marker_max_arrival_red
import com.hzlgrn.pdxrail.generated.resources.marker_max_arrival_yellow
import com.hzlgrn.pdxrail.generated.resources.marker_max_stop
import com.hzlgrn.pdxrail.generated.resources.marker_select
import com.hzlgrn.pdxrail.generated.resources.marker_streetcar_a_loop
import com.hzlgrn.pdxrail.generated.resources.marker_streetcar_b_loop
import com.hzlgrn.pdxrail.generated.resources.marker_streetcar_ns_line
import com.hzlgrn.pdxrail.generated.resources.marker_streetcar_stop
import com.hzlgrn.pdxrail.theme.LocalAppDimensions
import com.hzlgrn.pdxrail.viewmodel.map.MapBounds
import com.hzlgrn.pdxrail.viewmodel.map.MapViewport
import com.hzlgrn.pdxrail.viewmodel.PdxRailViewModel
import com.hzlgrn.pdxrail.viewmodel.railsystem.ArrivalMarkerIcon
import com.hzlgrn.pdxrail.viewmodel.railsystem.RailSystemArrivals
import com.hzlgrn.pdxrail.viewmodel.railsystem.RailSystemMapItem
import com.hzlgrn.pdxrail.viewmodel.railsystem.RailSystemMapState
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.sample
import kotlinx.coroutines.flow.take
import kotlinx.serialization.json.JsonPrimitive
import org.jetbrains.compose.resources.imageResource
import org.maplibre.compose.camera.CameraPosition
import org.maplibre.compose.camera.rememberCameraState
import org.jetbrains.compose.resources.stringResource
import org.maplibre.compose.expressions.dsl.const
import org.maplibre.compose.expressions.dsl.nil
import org.maplibre.compose.expressions.dsl.eq
import org.maplibre.compose.expressions.dsl.feature
import org.maplibre.compose.expressions.dsl.image
import org.maplibre.compose.expressions.value.NumberValue
import org.maplibre.compose.expressions.value.StringValue
import org.maplibre.compose.layers.CircleLayer
import org.maplibre.compose.layers.LineLayer
import org.maplibre.compose.layers.SymbolLayer
import org.maplibre.compose.location.rememberDefaultLocationProvider
import org.maplibre.compose.map.MapOptions
import org.maplibre.compose.map.MaplibreMap
import org.maplibre.compose.map.OrnamentOptions
import org.maplibre.compose.sources.GeoJsonData
import org.maplibre.compose.sources.rememberGeoJsonSource
import org.maplibre.compose.style.BaseStyle
import org.maplibre.compose.style.rememberStyleState
import org.maplibre.compose.util.ClickResult
import org.maplibre.spatialk.geojson.BoundingBox
import org.maplibre.spatialk.geojson.Position
import kotlin.time.Duration.Companion.milliseconds

private const val STYLE_LIGHT = "https://tiles.openfreemap.org/styles/liberty"
private const val STYLE_DARK = "https://basemaps.cartocdn.com/gl/dark-matter-gl-style/style.json"

private const val EMPTY_FC_JSON = """{"type":"FeatureCollection","features":[]}"""
private val EMPTY_FC = GeoJsonData.JsonString(EMPTY_FC_JSON)

private const val IMG_ARRIVAL_DEFAULT = "arrival-default"
private const val IMG_ARRIVAL_BLUE = "arrival-blue"
private const val IMG_ARRIVAL_GREEN = "arrival-green"
private const val IMG_ARRIVAL_ORANGE = "arrival-orange"
private const val IMG_ARRIVAL_RED = "arrival-red"
private const val IMG_ARRIVAL_YELLOW = "arrival-yellow"
private const val IMG_ARRIVAL_NS = "arrival-ns"
private const val IMG_ARRIVAL_A_LOOP = "arrival-a-loop"
private const val IMG_ARRIVAL_B_LOOP = "arrival-b-loop"

@Composable
@Suppress("MissingPermission")
fun PdxRailMap(pdxRailViewModel: PdxRailViewModel) {
    val railSystemMap by pdxRailViewModel.railSystemMap.collectAsState()
    val railSystemArrivals by pdxRailViewModel.railSystemArrivals.collectAsState()
    val isMyLocationEnabled by pdxRailViewModel.isMyLocationEnabled.collectAsState()
    val isDarkTheme = isSystemInDarkTheme()
    val dimens = LocalAppDimensions.current

    val cameraState = rememberCameraState(
        CameraPosition(
            zoom = PdxRailSystemHelper.CAMERA.ZOOM.toDouble(),
            target = Position(
                longitude = PdxRailSystemHelper.CAMERA.TARGET_LNG,
                latitude = PdxRailSystemHelper.CAMERA.TARGET_LAT,
            ),
        )
    )
    val styleState = rememberStyleState()

    val maxStopBitmap       = imageResource(Res.drawable.marker_max_stop)
    val streetcarStopBitmap = imageResource(Res.drawable.marker_streetcar_stop)
    val selectBitmap        = imageResource(Res.drawable.marker_select)
    val arrivalDefaultBitmap = imageResource(Res.drawable.marker_max_arrival)
    val arrivalBlueBitmap   = imageResource(Res.drawable.marker_max_arrival_blue)
    val arrivalGreenBitmap  = imageResource(Res.drawable.marker_max_arrival_green)
    val arrivalOrangeBitmap = imageResource(Res.drawable.marker_max_arrival_orange)
    val arrivalRedBitmap    = imageResource(Res.drawable.marker_max_arrival_red)
    val arrivalYellowBitmap = imageResource(Res.drawable.marker_max_arrival_yellow)
    val arrivalNsBitmap     = imageResource(Res.drawable.marker_streetcar_ns_line)
    val arrivalALoopBitmap  = imageResource(Res.drawable.marker_streetcar_a_loop)
    val arrivalBLoopBitmap  = imageResource(Res.drawable.marker_streetcar_b_loop)

    val selectedStopPosition by pdxRailViewModel.selectedStopPosition.collectAsState()

    LaunchedEffect(Unit) { pdxRailViewModel.onMapLoaded() }

    LaunchedEffect(selectedStopPosition) {
        selectedStopPosition?.let { pos ->
            cameraState.animateTo(
                CameraPosition(
                    target = Position(longitude = pos.lon, latitude = pos.lat),
                    zoom = cameraState.position.zoom,
                )
            )
        }
    }

    LaunchedEffect(cameraState) {
        snapshotFlow { cameraState.position }
            .sample(200.milliseconds)
            .collect { position ->
                val bb = cameraState.projection?.queryVisibleBoundingBox()
                pdxRailViewModel.updateMapViewport(
                    MapViewport(
                        center = LatLon(
                            lat = position.target.latitude,
                            lon = position.target.longitude,
                        ),
                        zoom = position.zoom,
                        bounds = bb?.let {
                            MapBounds(north = it.north, south = it.south, east = it.east, west = it.west)
                        },
                    )
                )
            }
    }

    val mapDisplay: RailSystemMapState.Display? = railSystemMap as? RailSystemMapState.Display
    val arrivalsDisplay = railSystemArrivals as? RailSystemArrivals.Display

    // Capture stop lists for click handler lambdas
    val maxLayerStops    = (mapDisplay?.maxStopData ?: emptyList()) + (mapDisplay?.commuterStopData ?: emptyList())
    val streetcarStopData = mapDisplay?.streetcarStopData ?: emptyList()

    val selectedStopFC: GeoJsonData = selectedStopPosition?.let { pos ->
        GeoJsonData.JsonString("""{"type":"FeatureCollection","features":[{"type":"Feature","geometry":{"type":"Point","coordinates":[${pos.lon},${pos.lat}]},"properties":{}}]}""")
    } ?: EMPTY_FC

    Box(modifier = Modifier.fillMaxSize()) {
    MaplibreMap(
        modifier = Modifier.fillMaxSize(),
        baseStyle = BaseStyle.Uri(if (isDarkTheme) STYLE_DARK else STYLE_LIGHT),
        cameraState = cameraState,
        styleState = styleState,
        zoomRange = PdxRailSystemHelper.BOUNDS.ZOOM_MIN..20f,
        boundingBox = BoundingBox(
            west  = PdxRailSystemHelper.BOUNDS.WEST,
            south = PdxRailSystemHelper.BOUNDS.SOUTH,
            east  = PdxRailSystemHelper.BOUNDS.EAST,
            north = PdxRailSystemHelper.BOUNDS.NORTH,
        ),
        options = MapOptions(ornamentOptions = OrnamentOptions(isLogoEnabled = false, isAttributionEnabled = false, scaleBarAlignment = Alignment.TopCenter)),
        onMapClick = { _, _ ->
            pdxRailViewModel.clearSelectedStop()
            ClickResult.Pass
        },
    ) {
            val outlineColor = if (isDarkTheme) Color.DarkGray else Color.White

            // ── Line layers, driven by the LineStyles registry ────────────────────────
            // Per line: an outline beneath, then the base color solid and each later
            // color as a dashed overlay (dual/triple/quad lines).
            val lineFeatures = mapDisplay?.lineFeatures ?: emptyMap()
            LineStyles.LINE_STYLES.forEach { (code, paint) ->
                val layerId = code.replace("/", "-")
                val src = rememberGeoJsonSource(lineFeatures[code] ?: EMPTY_FC)
                LineLayer(id = "lo-$layerId", source = src, color = const(outlineColor), width = const(dimens.mapLineOutlineWidth))
                paint.colors.forEachIndexed { i, color ->
                    LineLayer(
                        id = "lc-$layerId-$i",
                        source = src,
                        color = const(Color(color)),
                        width = const(dimens.mapLineWidth),
                        dasharray = paint.dashes.getOrNull(i)?.let { const(it) } ?: nil(),
                    )
                }
            }

            val maxStopSource       = rememberGeoJsonSource(mapDisplay?.maxStops ?: EMPTY_FC)
            val streetcarStopSource = rememberGeoJsonSource(mapDisplay?.streetcarStops ?: EMPTY_FC)
            val selectedStopSource  = rememberGeoJsonSource(selectedStopFC)

            val arrivalSrc = rememberGeoJsonSource(arrivalsDisplay?.arrivalFeatures ?: EMPTY_FC)

            // ── Arrival markers ──────────────────────────────────────────────────────
            // MapLibre match expressions cannot have image() as output values, so each
            // arrival icon gets its own SymbolLayer — all reading the one arrival source
            // and filtering on the `icon` property.
            @Suppress("UNCHECKED_CAST")
            val iconKey = feature.get("icon") as org.maplibre.compose.expressions.ast.Expression<StringValue>
            @Suppress("UNCHECKED_CAST")
            val rotation = feature.get("rotation") as org.maplibre.compose.expressions.ast.Expression<NumberValue<Number>>

            SymbolLayer(id = "arrivals-default", source = arrivalSrc, iconImage = image(arrivalDefaultBitmap), iconRotate = rotation, iconAllowOverlap = const(true), iconIgnorePlacement = const(true), filter = iconKey eq const(IMG_ARRIVAL_DEFAULT))
            SymbolLayer(id = "arrivals-blue",    source = arrivalSrc, iconImage = image(arrivalBlueBitmap),    iconRotate = rotation, iconAllowOverlap = const(true), iconIgnorePlacement = const(true), filter = iconKey eq const(IMG_ARRIVAL_BLUE))
            SymbolLayer(id = "arrivals-green",   source = arrivalSrc, iconImage = image(arrivalGreenBitmap),   iconRotate = rotation, iconAllowOverlap = const(true), iconIgnorePlacement = const(true), filter = iconKey eq const(IMG_ARRIVAL_GREEN))
            SymbolLayer(id = "arrivals-orange",  source = arrivalSrc, iconImage = image(arrivalOrangeBitmap),  iconRotate = rotation, iconAllowOverlap = const(true), iconIgnorePlacement = const(true), filter = iconKey eq const(IMG_ARRIVAL_ORANGE))
            SymbolLayer(id = "arrivals-red",     source = arrivalSrc, iconImage = image(arrivalRedBitmap),     iconRotate = rotation, iconAllowOverlap = const(true), iconIgnorePlacement = const(true), filter = iconKey eq const(IMG_ARRIVAL_RED))
            SymbolLayer(id = "arrivals-yellow",  source = arrivalSrc, iconImage = image(arrivalYellowBitmap),  iconRotate = rotation, iconAllowOverlap = const(true), iconIgnorePlacement = const(true), filter = iconKey eq const(IMG_ARRIVAL_YELLOW))
            SymbolLayer(id = "arrivals-ns",      source = arrivalSrc, iconImage = image(arrivalNsBitmap),      iconRotate = rotation, iconAllowOverlap = const(true), iconIgnorePlacement = const(true), filter = iconKey eq const(IMG_ARRIVAL_NS))
            SymbolLayer(id = "arrivals-a-loop",  source = arrivalSrc, iconImage = image(arrivalALoopBitmap),   iconRotate = rotation, iconAllowOverlap = const(true), iconIgnorePlacement = const(true), filter = iconKey eq const(IMG_ARRIVAL_A_LOOP))
            SymbolLayer(id = "arrivals-b-loop",  source = arrivalSrc, iconImage = image(arrivalBLoopBitmap),   iconRotate = rotation, iconAllowOverlap = const(true), iconIgnorePlacement = const(true), filter = iconKey eq const(IMG_ARRIVAL_B_LOOP))

            // ── Stop markers ─────────────────────────────────────────────────────────
            SymbolLayer(
                id = "max-stops-layer",
                source = maxStopSource,
                iconImage = image(maxStopBitmap),
                iconAllowOverlap = const(true),
                onClick = { features ->
                    features.firstOrNull()?.properties?.let { props ->
                        val id = (props["id"] as? JsonPrimitive)?.content ?: return@let
                        maxLayerStops.firstOrNull { it.uniqueId.uniqueIdString == id }
                            ?.let { pdxRailViewModel.onClickStop(it) }
                        pdxRailViewModel.openDrawer(true)
                    }
                    ClickResult.Consume
                },
            )
            SymbolLayer(
                id = "streetcar-stops-layer",
                source = streetcarStopSource,
                iconImage = image(streetcarStopBitmap),
                iconAllowOverlap = const(true),
                onClick = { features ->
                    features.firstOrNull()?.properties?.let { props ->
                        val id = (props["id"] as? JsonPrimitive)?.content ?: return@let
                        streetcarStopData.firstOrNull { it.uniqueId.uniqueIdString == id }
                            ?.let { pdxRailViewModel.onClickStop(it) }
                        pdxRailViewModel.openDrawer(true)
                    }
                    ClickResult.Consume
                },
            )

            // ── User location ────────────────────────────────────────────────────────
            // LocationPuck is avoided here: it uses GeoJsonData.Features internally which
            // crashes on the spatialk polymorphic serializer (same bug as all other sources).
            if (isMyLocationEnabled) {
                val locationProvider = rememberDefaultLocationProvider()

                LaunchedEffect(locationProvider) {
                    locationProvider.location
                        .filterNotNull()
                        .take(1)
                        .collect { loc ->
                            val lat = loc.position.latitude
                            val lon = loc.position.longitude
                            if (lat in PdxRailSystemHelper.BOUNDS.SOUTH..PdxRailSystemHelper.BOUNDS.NORTH &&
                                lon in PdxRailSystemHelper.BOUNDS.WEST..PdxRailSystemHelper.BOUNDS.EAST
                            ) {
                                cameraState.animateTo(
                                    CameraPosition(
                                        target = Position(longitude = lon, latitude = lat),
                                        zoom = PdxRailSystemHelper.CAMERA.ZOOM.toDouble(),
                                    )
                                )
                            }
                        }
                }

                val userLocation by locationProvider.location.collectAsState()
                val userLocationFC: GeoJsonData = userLocation?.let { loc ->
                    GeoJsonData.JsonString("""{"type":"FeatureCollection","features":[{"type":"Feature","geometry":{"type":"Point","coordinates":[${loc.position.longitude},${loc.position.latitude}]},"properties":{}}]}""")
                } ?: EMPTY_FC
                val userLocationSource = rememberGeoJsonSource(userLocationFC)
                CircleLayer(
                    id = "user-location-dot",
                    source = userLocationSource,
                    radius = const(dimens.mapLocationDotRadius),
                    color = const(Color(0xFF2196F3)),
                    strokeColor = const(Color.White),
                    strokeWidth = const(dimens.mapLocationDotStroke),
                )
            }

            // ── Selected stop overlay ────────────────────────────────────────────────
            SymbolLayer(
                id = "selected-stop-layer",
                source = selectedStopSource,
                iconImage = image(selectBitmap),
                iconAllowOverlap = const(true),
                iconIgnorePlacement = const(true),
            )
        }
        if (isDarkTheme) {
            Text(
                text = stringResource(Res.string.attribution_carto),
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(start = dimens.paddingXSmall, bottom = dimens.paddingXSmall),
                style = MaterialTheme.typography.labelSmall,
                color = Color.White.copy(alpha = 0.8f),
            )
        }
    }
}

private fun ArrivalMarkerIcon.imageKey(): String = when (this) {
    ArrivalMarkerIcon.DEFAULT -> IMG_ARRIVAL_DEFAULT
    ArrivalMarkerIcon.MAX_BLUE -> IMG_ARRIVAL_BLUE
    ArrivalMarkerIcon.MAX_GREEN -> IMG_ARRIVAL_GREEN
    ArrivalMarkerIcon.MAX_ORANGE -> IMG_ARRIVAL_ORANGE
    ArrivalMarkerIcon.MAX_RED -> IMG_ARRIVAL_RED
    ArrivalMarkerIcon.MAX_YELLOW -> IMG_ARRIVAL_YELLOW
    ArrivalMarkerIcon.STREETCAR_NS -> IMG_ARRIVAL_NS
    ArrivalMarkerIcon.STREETCAR_A_LOOP -> IMG_ARRIVAL_A_LOOP
    ArrivalMarkerIcon.STREETCAR_B_LOOP -> IMG_ARRIVAL_B_LOOP
}

fun List<RailSystemMapItem.Marker.Arrival>.toArrivalsGeoJsonString(): String {
    val features = joinToString(",") { arrival ->
        val icon = arrival.icon.imageKey()
        """{"type":"Feature","geometry":{"type":"Point","coordinates":[${arrival.position.lon},${arrival.position.lat}]},"properties":{"icon":"$icon","rotation":${arrival.heading}}}"""
    }
    return """{"type":"FeatureCollection","features":[$features]}"""
}
