package com.hzlgrn.pdxrail.viewmodel.railsystem

import com.hzlgrn.pdxrail.data.geo.LatLon

enum class StopType { MAX, STREETCAR, COMMUTER, UNDEFINED }

sealed class RailSystemMapItem {
    /** A rail line segment; [code] is the line code from pdxrail.db (see LineStyles for paint). */
    data class LineItem(val code: String, val polyline: List<LatLon>) : RailSystemMapItem()

    sealed class Marker : RailSystemMapItem() {
        data class MarkerId(val uniqueIdString: String)
        abstract val position: LatLon

        data class Undefined(override val position: LatLon) : Marker()

        data class Stop(
            val type: StopType,
            override val position: LatLon,
            val uniqueId: MarkerId,
            val stationText: String?,
        ) : Marker()

        data class Arrival(
            val icon: ArrivalMarkerIcon,
            override val position: LatLon,
            val heading: Float,
        ) : Marker()
    }
}
