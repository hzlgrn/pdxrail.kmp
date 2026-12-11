package com.hzlgrn.pdxrail.data

import com.hzlgrn.pdxrail.data.geo.LatLon
import com.hzlgrn.pdxrail.data.model.ArrivalMarkerData
import com.hzlgrn.pdxrail.viewmodel.railsystem.RailSystemMapItem

fun ArrivalMarkerData.toRailSystemMapItem(): RailSystemMapItem.Marker.Arrival {
    return RailSystemMapItem.Marker.Arrival(
        icon = markerIconFromShortSign(shortSign),
        position = LatLon(lat, lon),
        heading = heading.toFloat(),
    )
}
