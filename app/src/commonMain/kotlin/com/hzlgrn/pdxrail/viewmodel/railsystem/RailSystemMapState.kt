package com.hzlgrn.pdxrail.viewmodel.railsystem

import kotlinx.collections.immutable.ImmutableList
import org.maplibre.compose.sources.GeoJsonData

sealed class RailSystemMapState {
    data object Idle : RailSystemMapState()
    data object Loading : RailSystemMapState()
    data class Display(
        val maxStopData: ImmutableList<RailSystemMapItem.Marker.Stop>,
        val streetcarStopData: ImmutableList<RailSystemMapItem.Marker.Stop>,
        val commuterStopData: ImmutableList<RailSystemMapItem.Marker.Stop>,

        val maxStops: GeoJsonData.JsonString,
        val streetcarStops: GeoJsonData.JsonString,

        /** Line geometry per line code; painted via LineStyles (see PdxRailMap). */
        val lineFeatures: Map<String, GeoJsonData.JsonString>,
    ) : RailSystemMapState()
}
