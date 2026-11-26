package com.pixel.meteo.ui.map

import com.pixel.meteo.domain.calc.WeatherUtils
import kotlin.math.PI
import kotlin.math.atan
import kotlin.math.cos
import kotlin.math.ln
import kotlin.math.pow
import kotlin.math.sinh
import kotlin.math.tan

data class MapBounds(
    val south: Double,
    val north: Double,
    val west: Double,
    val east: Double
) {
    fun contains(lat: Double, lon: Double): Boolean {
        if (lat < south || lat > north) return false
        val span = east - west
        if (span >= 360.0) return true
        val wLon = west + ((((lon - west) % 360.0) + 360.0) % 360.0)
        return wLon <= east
    }
}

data class ScreenPoint(val x: Float, val y: Float)
data class GeoPoint(val lat: Double, val lon: Double)

object WebMercatorProjection {
    private const val MAX_LAT = 85.05112878

    fun worldSize(zoom: Double, baseTilePx: Double = 256.0): Double =
        baseTilePx * 2.0.pow(zoom)

    fun latToWorldY(lat: Double, worldSize: Double): Double {
        val clampedLat = lat.coerceIn(-MAX_LAT, MAX_LAT)
        val latRad = clampedLat * WeatherUtils.DEG2RAD
        val mercN = ln(tan(PI / 4.0 + latRad / 2.0))
        return (worldSize / 2.0) - (worldSize * mercN / (2.0 * PI))
    }

    fun lonToWorldX(lon: Double, worldSize: Double): Double =
        ((lon + 180.0) / 360.0) * worldSize

    fun worldYToLat(wy: Double, worldSize: Double): Double {
        val mercN = PI * (1.0 - (2.0 * wy) / worldSize)
        return (atan(sinh(mercN)) * WeatherUtils.RAD2DEG).coerceIn(-MAX_LAT, MAX_LAT)
    }

    fun worldXToLon(wx: Double, worldSize: Double): Double =
        WeatherUtils.wrapLon180((wx / worldSize) * 360.0 - 180.0)

    fun latLonToScreen(
        lat: Double,
        lon: Double,
        centerLat: Double,
        centerLon: Double,
        zoom: Double,
        viewW: Double,
        viewH: Double,
        baseTilePx: Double = 256.0
    ): ScreenPoint {
        val ws = worldSize(zoom, baseTilePx)
        val cx = lonToWorldX(centerLon, ws)
        val cy = latToWorldY(centerLat, ws)
        var px = lonToWorldX(lon, ws)
        val py = latToWorldY(lat, ws)

        // 取跨 180° 经线最短水平距离
        var dx = px - cx
        if (dx > ws * 0.5) dx -= ws
        if (dx < -ws * 0.5) dx += ws
        px = cx + dx

        return ScreenPoint(
            x = (viewW * 0.5 + (px - cx)).toFloat(),
            y = (viewH * 0.5 + (py - cy)).toFloat()
        )
    }

    fun screenToLatLon(
        sx: Double,
        sy: Double,
        centerLat: Double,
        centerLon: Double,
        zoom: Double,
        viewW: Double,
        viewH: Double,
        baseTilePx: Double = 256.0
    ): GeoPoint {
        val ws = worldSize(zoom, baseTilePx)
        val cx = lonToWorldX(centerLon, ws)
        val cy = latToWorldY(centerLat, ws)
        val wx = cx + (sx - viewW * 0.5)
        val wy = (cy + (sy - viewH * 0.5)).coerceIn(0.0, ws)
        return GeoPoint(
            lat = worldYToLat(wy, ws),
            lon = worldXToLon(wx, ws)
        )
    }

    fun visibleBounds(
        centerLat: Double,
        centerLon: Double,
        zoom: Double,
        viewW: Double,
        viewH: Double,
        baseTilePx: Double = 256.0
    ): MapBounds {
        val ws = worldSize(zoom, baseTilePx)
        val cx = lonToWorldX(centerLon, ws)
        val cy = latToWorldY(centerLat, ws)
        val minWy = (cy - viewH * 0.5).coerceIn(0.0, ws)
        val maxWy = (cy + viewH * 0.5).coerceIn(0.0, ws)
        val north = worldYToLat(minWy, ws)
        val south = worldYToLat(maxWy, ws)

        val lonSpan = (viewW / ws) * 360.0
        return if (lonSpan >= 359.0) {
            MapBounds(south = south, north = north, west = -180.0, east = 180.0)
        } else {
            val west = WeatherUtils.wrapLon180(centerLon - lonSpan * 0.5)
            val east = west + lonSpan
            MapBounds(south = south, north = north, west = west, east = east)
        }
    }
}
