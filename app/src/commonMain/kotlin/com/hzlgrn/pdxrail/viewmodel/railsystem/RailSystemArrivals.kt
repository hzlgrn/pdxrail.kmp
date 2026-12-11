package com.hzlgrn.pdxrail.viewmodel.railsystem

import kotlinx.collections.immutable.ImmutableList
import org.maplibre.compose.sources.GeoJsonData

sealed class RailSystemArrivals {
    data object Idle : RailSystemArrivals()
    data object Loading : RailSystemArrivals()

    /**
     * The latest arrivals poll failed and there is no fresh data to display.
     * Shown instead of a misleading "no arrivals" state.
     */
    data object Error : RailSystemArrivals()

    data class Display(
        val details: ImmutableList<RailSystemArrivalItem>,
        /** All arrival markers in one FeatureCollection; layers filter on the `icon` property. */
        val arrivalFeatures: GeoJsonData.JsonString,
    ) : RailSystemArrivals()
}
