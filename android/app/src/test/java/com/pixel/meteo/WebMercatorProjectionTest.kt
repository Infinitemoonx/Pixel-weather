package com.pixel.meteo

import com.pixel.meteo.ui.map.WebMercatorProjection
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WebMercatorProjectionTest {

    @Test
    fun `latLonToScreen and screenToLatLon roundtrip accurately`() {
        val centerLat = 39.9042
        val centerLon = 116.4074
        val zoom = 5.5
        val viewW = 1080.0
        val viewH = 1920.0
        val baseTilePx = 512.0

        // 中心点必在屏幕中心
        val centerPt = WebMercatorProjection.latLonToScreen(
            centerLat, centerLon, centerLat, centerLon, zoom, viewW, viewH, baseTilePx
        )
        assertEquals(540f, centerPt.x, 0.5f)
        assertEquals(960f, centerPt.y, 0.5f)

        // 任意城市正反变换误差小于 0.001 度
        val targetLat = 31.2304
        val targetLon = 121.4737
        val pt = WebMercatorProjection.latLonToScreen(
            targetLat, targetLon, centerLat, centerLon, zoom, viewW, viewH, baseTilePx
        )
        val back = WebMercatorProjection.screenToLatLon(
            pt.x.toDouble(), pt.y.toDouble(), centerLat, centerLon, zoom, viewW, viewH, baseTilePx
        )
        assertEquals(targetLat, back.lat, 0.001)
        assertEquals(targetLon, back.lon, 0.001)
    }

    @Test
    fun `visibleBounds contains center and handles antimeridian`() {
        val bounds = WebMercatorProjection.visibleBounds(
            centerLat = 35.0,
            centerLon = 175.0,
            zoom = 4.0,
            viewW = 1080.0,
            viewH = 1920.0,
            baseTilePx = 512.0
        )
        assertTrue(bounds.contains(35.0, 175.0))
        assertTrue(bounds.contains(35.0, -179.0))
        assertFalse(bounds.contains(35.0, 0.0))
    }
}
