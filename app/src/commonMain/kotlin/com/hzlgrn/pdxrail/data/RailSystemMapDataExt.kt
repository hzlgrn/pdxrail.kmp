package com.hzlgrn.pdxrail.data

import com.hzlgrn.pdxrail.data.geo.LatLon
import com.hzlgrn.pdxrail.data.help.PdxRailSystemHelper
import com.hzlgrn.pdxrail.data.model.RailSystemMapData
import com.hzlgrn.pdxrail.viewmodel.railsystem.RailSystemMapItem
import com.hzlgrn.pdxrail.viewmodel.railsystem.StopType

fun RailSystemMapData.toRailSystemMapItem(): RailSystemMapItem = when (this) {
    is RailSystemMapData.Stop -> toRailSystemMapItem()
    is RailSystemMapData.Line -> toRailSystemMapItem()
}

fun RailSystemMapData.Stop.toRailSystemMapItem(): RailSystemMapItem.Marker.Stop {
    return RailSystemMapItem.Marker.Stop(
        type = when (type) {
            PdxRailSystemHelper.STOP_MAX -> StopType.MAX
            PdxRailSystemHelper.STOP_STREETCAR -> StopType.STREETCAR
            PdxRailSystemHelper.STOP_COMMUTER -> StopType.COMMUTER
            else -> StopType.UNDEFINED
        },
        position = LatLon(lat, lon),
        uniqueId = RailSystemMapItem.Marker.MarkerId(uniqueId),
        stationText = station,
    )
}

fun RailSystemMapData.Line.toRailSystemMapItem(): RailSystemMapItem.LineItem {
    val polyline = buildList {
        polylineString.split(" ").forEach { point ->
            val parts = point.split(",")
            if (parts.size == 2) {
                val lat = parts[0].toDoubleOrNull() ?: return@forEach
                val lng = parts[1].toDoubleOrNull() ?: return@forEach
                add(LatLon(lat, lng))
            }
        }
    }
    // The line code is the identity; LineStyles.paint(code) decides how it renders.
    return RailSystemMapItem.LineItem(code = line.orEmpty(), polyline = polyline)
}
