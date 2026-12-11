package com.hzlgrn.pdxrail.viewmodel.railsystem

import org.maplibre.spatialk.geojson.Feature
import org.maplibre.spatialk.geojson.FeatureCollection
import org.maplibre.spatialk.geojson.LineString
import org.maplibre.spatialk.geojson.Position
import org.maplibre.spatialk.geojson.toJson

fun List<RailSystemMapItem.LineItem>.toGeoJsonString(): String {
    val features = filter { it.polyline.size >= 2 }.map { line ->
        Feature(
            geometry = LineString(line.polyline.map { Position(it.lon, it.lat) }),
            properties = Unit,
        )
    }
    return FeatureCollection(features).toJson()
}
