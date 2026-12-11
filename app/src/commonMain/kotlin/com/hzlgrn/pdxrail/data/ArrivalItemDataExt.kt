package com.hzlgrn.pdxrail.data

import com.hzlgrn.pdxrail.data.geo.LatLon
import com.hzlgrn.pdxrail.data.help.PdxRailSystemHelper
import com.hzlgrn.pdxrail.data.model.ArrivalItemData
import com.hzlgrn.pdxrail.viewmodel.railsystem.ArrivalLineBackground
import com.hzlgrn.pdxrail.viewmodel.railsystem.ArrivalMarkerIcon
import com.hzlgrn.pdxrail.viewmodel.railsystem.RailSystemArrivalItem

fun ArrivalItemData.toRailSystemArrivalItem(): RailSystemArrivalItem {
    val textShortSign = shortSign.orEmpty().removePrefix(PdxRailSystemHelper.PREFIX_PORTLAND_STREETCAR)
    return RailSystemArrivalItem(
        textShortSign = textShortSign,
        scheduled = scheduled,
        estimated = estimated ?: 0L,
        markerIcon = markerIconFromShortSign(shortSign),
        lineBackground = backgroundFromShortSign(shortSign),
        drawableRotation = heading,
        position = LatLon(lat, lon),
        hasBlockPosition = hasBlockPosition,
    )
}

/** Single owner of "which icon/background does this short sign get". */
internal fun markerIconFromShortSign(shortSign: String?): ArrivalMarkerIcon = when {
    shortSign == null -> ArrivalMarkerIcon.DEFAULT
    shortSign.contains("blue", true) -> ArrivalMarkerIcon.MAX_BLUE
    shortSign.contains("green", true) -> ArrivalMarkerIcon.MAX_GREEN
    shortSign.contains("orange", true) -> ArrivalMarkerIcon.MAX_ORANGE
    shortSign.contains("red", true) -> ArrivalMarkerIcon.MAX_RED
    shortSign.contains("yellow", true) -> ArrivalMarkerIcon.MAX_YELLOW
    shortSign.contains("ns line", true) -> ArrivalMarkerIcon.STREETCAR_NS
    shortSign.contains("a loop", true) || shortSign.contains("loop a", true) -> ArrivalMarkerIcon.STREETCAR_A_LOOP
    shortSign.contains("b loop", true) || shortSign.contains("loop b", true) -> ArrivalMarkerIcon.STREETCAR_B_LOOP
    else -> ArrivalMarkerIcon.DEFAULT
}

private fun backgroundFromShortSign(shortSign: String?): ArrivalLineBackground =
    markerIconFromShortSign(shortSign).toLineBackground()

private fun ArrivalMarkerIcon.toLineBackground(): ArrivalLineBackground = when (this) {
    ArrivalMarkerIcon.DEFAULT -> ArrivalLineBackground.DEFAULT
    ArrivalMarkerIcon.MAX_BLUE -> ArrivalLineBackground.MAX_BLUE
    ArrivalMarkerIcon.MAX_GREEN -> ArrivalLineBackground.MAX_GREEN
    ArrivalMarkerIcon.MAX_ORANGE -> ArrivalLineBackground.MAX_ORANGE
    ArrivalMarkerIcon.MAX_RED -> ArrivalLineBackground.MAX_RED
    ArrivalMarkerIcon.MAX_YELLOW -> ArrivalLineBackground.MAX_YELLOW
    ArrivalMarkerIcon.STREETCAR_NS -> ArrivalLineBackground.STREETCAR_NS
    ArrivalMarkerIcon.STREETCAR_A_LOOP -> ArrivalLineBackground.STREETCAR_A_LOOP
    ArrivalMarkerIcon.STREETCAR_B_LOOP -> ArrivalLineBackground.STREETCAR_B_LOOP
}
