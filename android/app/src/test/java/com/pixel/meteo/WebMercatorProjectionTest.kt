package com.pixel.meteo

import com.pixel.meteo.ui.map.WebMercatorProjection
import com.pixel.meteo.ui.map.computeWindZoomProfile
import com.pixel.meteo.ui.map.screenToWorldNorm
import com.pixel.meteo.ui.map.worldNormToScreen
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

    @Test
    fun `worldNormToScreen and screenToWorldNorm roundtrip and scale with zoom`() {
        val viewW = 1080.0
        val viewH = 1920.0
        val baseTilePx = 512.0
        val centerLat = 39.9042
        val centerLon = 116.4074
        val zoom1 = 5.0
        val zoom2 = 6.0

        val ws1 = WebMercatorProjection.worldSize(zoom1, baseTilePx)
        val cx1 = WebMercatorProjection.lonToWorldX(centerLon, ws1)
        val cy1 = WebMercatorProjection.latToWorldY(centerLat, ws1)

        val sxBefore = 720.0
        val syBefore = 620.0
        val (wx, wy) = screenToWorldNorm(sxBefore, syBefore, cx1, cy1, ws1, viewW, viewH)

        val roundtrip = worldNormToScreen(wx, wy, cx1, cy1, ws1, viewW, viewH)
        assertEquals(sxBefore.toFloat(), roundtrip.x, 0.01f)
        assertEquals(syBefore.toFloat(), roundtrip.y, 0.01f)

        val ws2 = WebMercatorProjection.worldSize(zoom2, baseTilePx)
        val cx2 = WebMercatorProjection.lonToWorldX(centerLon, ws2)
        val cy2 = WebMercatorProjection.latToWorldY(centerLat, ws2)
        val zoomed = worldNormToScreen(wx, wy, cx2, cy2, ws2, viewW, viewH)

        // Zoom +1 doubles screen offset from viewport center
        assertEquals((viewW * 0.5 + (sxBefore - viewW * 0.5) * 2.0).toFloat(), zoomed.x, 0.05f)
        assertEquals((viewH * 0.5 + (syBefore - viewH * 0.5) * 2.0).toFloat(), zoomed.y, 0.05f)
    }

    @Test
    fun `worldNormToScreen wraps shortest path across antimeridian`() {
        val viewW = 1080.0
        val viewH = 1920.0
        val baseTilePx = 512.0
        val zoom = 4.0
        val ws = WebMercatorProjection.worldSize(zoom, baseTilePx)
        val cx = WebMercatorProjection.lonToWorldX(179.0, ws)
        val cy = WebMercatorProjection.latToWorldY(20.0, ws)

        val (wx, wy) = screenToWorldNorm(viewW * 0.5 + 80.0, viewH * 0.5, cx, cy, ws, viewW, viewH)
        val pt = worldNormToScreen(wx, wy, cx, cy, ws, viewW, viewH)
        assertEquals((viewW * 0.5 + 80.0).toFloat(), pt.x, 0.05f)
        assertEquals((viewH * 0.5).toFloat(), pt.y, 0.05f)
    }

    @Test
    fun `computeWindZoomProfile scales cell size trail speed and density with zoom`() {
        val density = 3.0f
        val z2 = computeWindZoomProfile(2.0, density)
        val z5 = computeWindZoomProfile(5.0, density)
        val z14 = computeWindZoomProfile(14.0, density)

        assertTrue(z14.cellPx > z5.cellPx && z5.cellPx > z2.cellPx)
        assertTrue(z14.cellPx / z2.cellPx > 5f)
        assertTrue(z14.trailSteps > z5.trailSteps && z5.trailSteps > z2.trailSteps)
        assertTrue(z14.speedFactor > z5.speedFactor && z5.speedFactor > z2.speedFactor)
        assertTrue(z2.activeCount > z5.activeCount && z5.activeCount > z14.activeCount)
    }
}
