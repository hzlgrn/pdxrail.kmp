package com.hzlgrn.pdxrail.data.help

import com.hzlgrn.pdxrail.data.geo.LatLon

object PdxRailSystemHelper {

    const val DB_NAME = "pdxrail.db"

    const val SETTING_HAS_SHOWN_HELP_DIALOG = "has_shown_help_dialog"
    fun LatLon.isNWLovejoyAND22nd() =
        lat == 45.52974474648903 && lon == -122.69688015146481

    fun LatLon.isPioneerPlace() =
        lat == 45.51849907171159 && lon == -122.6777873516982

    /**
     * Bounds for the city of Portland
     */
    fun LatLon.isInCity() =
        lat < 45.536915 && lat > 45.504861 && lon > -122.698876 && lon < -122.667121

    /**
     * Radius is in Feet, represented as a Long for convenience in later calculations
     */
    fun LatLon.radiusPingLocIds(isStreetCar: Boolean) = when {
        isNWLovejoyAND22nd() -> 200L
        isStreetCar -> 50L
        isPioneerPlace() -> 100L
        isInCity() -> 125L
        else -> 200L
    }

    const val PREFIX_PORTLAND_STREETCAR = "Portland Streetcar "

    const val MAX = "MAX"

    const val STOP_MAX = MAX
    const val STOP_COMMUTER = "CR"
    const val STOP_STREETCAR = "SC"

    // Line codes and their paint live in LineStyles (data module).

    object CAMERA {
        val TARGET = LatLon(TARGET_LAT, TARGET_LNG)
        const val TARGET_LAT = 45.5231
        const val TARGET_LNG = -122.6765
        const val ZOOM = 13f
    }

    object BOUNDS {
        const val NORTH   = 45.635
        const val SOUTH   = 45.282
        const val EAST    = -122.378
        const val WEST    = -123.032
        const val ZOOM_MIN = 10f
    }

    // Short-sign predicates moved to ArrivalItemDataExt.markerIconFromShortSign.
}