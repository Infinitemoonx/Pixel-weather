package com.pixel.meteo

import com.pixel.meteo.ui.map.WebMercatorProjection
import com.pixel.meteo.ui.map.computeWindCameraTransform
import com.pixel.meteo.ui.map.transformGridPoint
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
    fun `wind camera transform scales particle around center on zoom in`() {
        val viewW = 1080.0
        val viewH = 1920.0
        val gridW = 360
        val gridH = 640
        val baseTilePx = 512.0
        val centerLat = 39.9042
        val centerLon = 116.4074
        val prevZoom = 5.0
        val nextZoom = 6.0

        val targetLat = 31.2304
        val targetLon = 121.4737
        val ptBefore = WebMercatorProjection.latLonToScreen(
            targetLat, targetLon, centerLat, centerLon, prevZoom, viewW, viewH, baseTilePx
        )
        val sx = viewW / gridW
        val sy = viewH / gridH
        val gxBefore = (ptBefore.x / sx).toFloat()
        val gyBefore = (ptBefore.y / sy).toFloat()

        val transform = computeWindCameraTransform(
            prevLat = centerLat,
            prevLon = centerLon,
            prevZoom = prevZoom,
            nextLat = centerLat,
            nextLon = centerLon,
            nextZoom = nextZoom,
            viewW = viewW,
            viewH = viewH,
            gridW = gridW,
            gridH = gridH,
            baseTilePx = baseTilePx
        )
        assertEquals(2.0, transform.zoomRatio, 1e-6)

        val (gxAfter, gyAfter) = transformGridPoint(gxBefore, gyBefore, gridW, gridH, transform)
        val ptAfter = WebMercatorProjection.latLonToScreen(
            targetLat, targetLon, centerLat, centerLon, nextZoom, viewW, viewH, baseTilePx
        )
        assertEquals(ptAfter.x / sx.toFloat(), gxAfter, 0.5f)
        assertEquals(ptAfter.y / sy.toFloat(), gyAfter, 0.5f)
    }

    @Test
    fun `wind camera transform matches combined pan and zoom out`() {
        val viewW = 1080.0
        val viewH = 1920.0
        val gridW = 360
        val gridH = 640
        val baseTilePx = 512.0
        val prevLat = 39.9042
        val prevLon = 116.4074
        val prevZoom = 7.0
        val nextLat = 35.0
        val nextLon = 120.0
        val nextZoom = 5.5

        val targetLat = 31.2304
        val targetLon = 121.4737
        val ptBefore = WebMercatorProjection.latLonToScreen(
            targetLat, targetLon, prevLat, prevLon, prevZoom, viewW, viewH, baseTilePx
        )
        val sx = viewW / gridW
        val sy = viewH / gridH

        val transform = computeWindCameraTransform(
            prevLat = prevLat,
            prevLon = prevLon,
            prevZoom = prevZoom,
            nextLat = nextLat,
            nextLon = nextLon,
            nextZoom = nextZoom,
            viewW = viewW,
            viewH = viewH,
            gridW = gridW,
            gridH = gridH,
            baseTilePx = baseTilePx
        )
        val (gxAfter, gyAfter) = transformGridPoint(
            (ptBefore.x / sx).toFloat(),
            (ptBefore.y / sy).toFloat(),
            gridW,
            gridH,
            transform
        )
        val ptAfter = WebMercatorProjection.latLonToScreen(
            targetLat, targetLon, nextLat, nextLon, nextZoom, viewW, viewH, baseTilePx
        )
        assertEquals(ptAfter.x / sx.toFloat(), gxAfter, 0.5f)
        assertEquals(ptAfter.y / sy.toFloat(), gyAfter, 0.5f)
    }

    @Test
    fun `wind camera transform wraps pan across antimeridian`() {
        val viewW = 1080.0
        val viewH = 1920.0
        val gridW = 360
        val gridH = 640
        val baseTilePx = 512.0
        val zoom = 4.0

        val transform = computeWindCameraTransform(
            prevLat = 20.0,
            prevLon = 179.0,
            prevZoom = zoom,
            nextLat = 20.0,
            nextLon = -179.0,
            nextZoom = zoom,
            viewW = viewW,
            viewH = viewH,
            gridW = gridW,
            gridH = gridH,
            baseTilePx = baseTilePx
        )
        // Moving center east across 180° shifts world features left (negative X) by 2°
        assertTrue(transform.shiftGridX < 0.0)
        assertTrue(transform.shiftGridX > -gridW * 0.25)
        assertEquals(0.0, transform.shiftGridY, 1e-6)
    }
}
