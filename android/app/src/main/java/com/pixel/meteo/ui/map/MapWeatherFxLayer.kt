package com.pixel.meteo.ui.map

import android.graphics.Bitmap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntSize
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.pixel.meteo.domain.calc.WeatherUtils
import com.pixel.meteo.domain.model.FpsMode
import com.pixel.meteo.domain.model.MapLayerState
import com.pixel.meteo.domain.model.PrecipKind
import com.pixel.meteo.domain.model.WindGrid
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.random.Random

private val MAP_BAYER4 = intArrayOf(
    0, 8, 2, 10,
    12, 4, 14, 6,
    3, 11, 1, 9,
    15, 7, 13, 5
)

private const val TRAIL_CAP = 12
private const val MAX_WIND_PARTICLES = 240

private val WIND_COLORS_NIGHT = arrayOf(
    Color(0xFF5EC2B7),
    Color(0xFF84D97C),
    Color(0xFFF2C14E),
    Color(0xFFE06C65)
)

private val WIND_COLORS_DAY = arrayOf(
    Color(0xFF0F7A72),
    Color(0xFF2F8F46),
    Color(0xFFD4821C),
    Color(0xFFC94038)
)

private const val COLOR_CLEAR = 0
private const val COLOR_NIGHT = 0x8A090E26.toInt()
private const val COLOR_DAWN_DEEP = 0x44E89C4A.toInt()
private const val COLOR_DUSK_DEEP = 0x54A84E76.toInt()
private const val COLOR_DAWN_SOFT = 0x3EE89C4A.toInt()
private const val COLOR_DUSK_SOFT = 0x46D96459.toInt()

internal data class WindZoomProfile(
    val cellPx: Float,
    val speedFactor: Float,
    val trailSteps: Int,
    val activeCount: Int,
    val zoomScale: Float
)

internal fun computeWindZoomProfile(zoom: Double, density: Float): WindZoomProfile {
    val clampedZ = zoom.coerceIn(2.0, 14.0)
    val zoomScale = 2.0.pow((clampedZ - 5.0) * 0.24).toFloat()
    val baseCellPx = (density * 1.15f).coerceAtLeast(2.0f)
    val cellPx = (baseCellPx * zoomScale).coerceIn(1.5f, baseCellPx * 4.6f)
    val speedFactor = 2.0.pow((clampedZ - 5.0) * 0.22).toFloat()
    val trailSteps = (5.0 + (clampedZ - 2.0) * (7.0 / 12.0)).roundToInt().coerceIn(5, TRAIL_CAP)
    val activeCount = (145.0 / zoomScale.toDouble().pow(1.05)).roundToInt().coerceIn(34, MAX_WIND_PARTICLES)
    return WindZoomProfile(
        cellPx = cellPx,
        speedFactor = speedFactor,
        trailSteps = trailSteps,
        activeCount = activeCount,
        zoomScale = zoomScale
    )
}

internal fun worldNormToScreen(
    wxNorm: Double,
    wyNorm: Double,
    centerWxPx: Double,
    centerWyPx: Double,
    worldSizePx: Double,
    viewW: Double,
    viewH: Double
): ScreenPoint {
    var dx = wxNorm * worldSizePx - centerWxPx
    if (dx > worldSizePx * 0.5) dx -= worldSizePx
    if (dx < -worldSizePx * 0.5) dx += worldSizePx
    val dy = wyNorm * worldSizePx - centerWyPx
    return ScreenPoint(
        x = (viewW * 0.5 + dx).toFloat(),
        y = (viewH * 0.5 + dy).toFloat()
    )
}

internal fun screenToWorldNorm(
    sx: Double,
    sy: Double,
    centerWxPx: Double,
    centerWyPx: Double,
    worldSizePx: Double,
    viewW: Double,
    viewH: Double
): Pair<Double, Double> {
    val wxPx = centerWxPx + (sx - viewW * 0.5)
    val wyPx = (centerWyPx + (sy - viewH * 0.5)).coerceIn(0.0, worldSizePx)
    val wxNorm = (((wxPx / worldSizePx) % 1.0) + 1.0) % 1.0
    val wyNorm = (wyPx / worldSizePx).coerceIn(0.0, 1.0)
    return wxNorm to wyNorm
}

private class CameraAnchor(
    var initialized: Boolean = false,
    var lat: Double = 0.0,
    var lon: Double = 0.0,
    var zoom: Double = 0.0,
    var viewW: Int = 0,
    var viewH: Int = 0,
    var activeCount: Int = 0
)

private class WindParticle {
    var wx = 0.0
    var wy = 0.0
    var age = 0
    var maxAge = 60
    val trailWx = DoubleArray(TRAIL_CAP)
    val trailWy = DoubleArray(TRAIL_CAP)
    var trailHead = 0
    var trailLen = 0
    var tier = 0
    var vx = 0f
    var vy = 0f
    var speedFactor = 1f
    var isArrowHead = false
}

private class MapDrop(
    var x: Float,
    var y: Float,
    val len: Int,
    val speed: Float,
    val phase: Float
)

private class MapSplash(
    val x: Int,
    val y: Int,
    var life: Float
)

private class MapStar(
    val x: Int,
    val y: Int,
    val phase: Float,
    val color: Color,
    var nightFactor: Float = 0f
)

private fun getWindTier(kmh: Double): Int = when {
    kmh < 12.0 -> 0
    kmh < 28.0 -> 1
    kmh < 48.0 -> 2
    else -> 3
}

private fun spawnParticleInViewport(
    p: WindParticle,
    viewW: Double,
    viewH: Double,
    centerWxPx: Double,
    centerWyPx: Double,
    worldSizePx: Double,
    rng: Random,
    randomAge: Boolean,
    excludeRect: FloatArray? = null
) {
    var sx = rng.nextDouble() * viewW
    var sy = rng.nextDouble() * viewH
    if (excludeRect != null) {
        val minX = excludeRect[0].toDouble()
        val minY = excludeRect[1].toDouble()
        val maxX = excludeRect[2].toDouble()
        val maxY = excludeRect[3].toDouble()
        for (attempt in 0 until 8) {
            if (sx < minX || sx > maxX || sy < minY || sy > maxY) break
            sx = rng.nextDouble() * viewW
            sy = rng.nextDouble() * viewH
        }
    }
    val (wx, wy) = screenToWorldNorm(sx, sy, centerWxPx, centerWyPx, worldSizePx, viewW, viewH)
    p.wx = wx
    p.wy = wy.coerceIn(0.002, 0.998)
    p.maxAge = 46 + rng.nextInt(48)
    p.age = if (randomAge) rng.nextInt((p.maxAge - 8).coerceAtLeast(1)) else 0
    p.trailHead = 0
    p.trailLen = 0
    p.speedFactor = 0.78f + rng.nextFloat() * 0.45f
    p.isArrowHead = rng.nextFloat() < 0.16f
}

@Composable
fun MapWeatherFxLayer(
    centerLat: Double,
    centerLon: Double,
    zoom: Double,
    baseTilePx: Double,
    targetLat: Double,
    targetLon: Double,
    layers: MapLayerState,
    activeUtcMs: Long,
    daylight: Double,
    isOvercast: Boolean,
    windSpeed: Double,
    windDirDeg: Double,
    precipKind: PrecipKind,
    precipIntensity: Double,
    windGrid: WindGrid?,
    fpsMode: FpsMode,
    active: Boolean,
    modifier: Modifier = Modifier
) {
    val lifecycleOwner = LocalLifecycleOwner.current
    val density = LocalDensity.current.density
    var viewSize by remember { mutableStateOf(IntSize.Zero) }

    val pixelScale = 3
    val gridW = max(120, (viewSize.width / pixelScale).coerceAtLeast(120))
    val gridH = max(120, (viewSize.height / pixelScale).coerceAtLeast(120))
    val windCellPx = 8
    val wfCols = ceil(gridW.toFloat() / windCellPx).toInt() + 1
    val wfRows = ceil(gridH.toFloat() / windCellPx).toInt() + 1

    val particles = remember {
        List(MAX_WIND_PARTICLES) { WindParticle() }
    }
    val drops = remember(gridW, gridH) {
        val rng = Random(202)
        List(95) {
            MapDrop(
                x = rng.nextFloat() * gridW,
                y = rng.nextFloat() * gridH,
                len = 3 + rng.nextInt(4),
                speed = 0.8f + rng.nextFloat() * 0.5f,
                phase = rng.nextFloat() * 6.283185f
            )
        }
    }
    val splashes = remember { mutableListOf<MapSplash>() }
    val stars = remember(gridW, gridH) {
        val rng = Random(303)
        List(72) { i ->
            MapStar(
                x = rng.nextInt(gridW),
                y = rng.nextInt(gridH),
                phase = rng.nextFloat() * 6.283185f,
                color = if (i % 5 == 0) Color(0xFF9AA8C7) else Color(0xFFF4F1DE)
            )
        }
    }

    val cameraAnchor = remember { CameraAnchor() }
    val cameraRng = remember { Random(404) }
    remember(centerLat, centerLon, zoom, viewSize, baseTilePx, density) {
        if (viewSize.width > 0 && viewSize.height > 0) {
            val viewW = viewSize.width.toDouble()
            val viewH = viewSize.height.toDouble()
            val ws = WebMercatorProjection.worldSize(zoom, baseTilePx)
            val centerWx = WebMercatorProjection.lonToWorldX(centerLon, ws)
            val centerWy = WebMercatorProjection.latToWorldY(centerLat, ws)
            val profile = computeWindZoomProfile(zoom, density)
            val marginPx = max(24f, profile.cellPx * 6f)

            if (!cameraAnchor.initialized) {
                for (i in 0 until MAX_WIND_PARTICLES) {
                    spawnParticleInViewport(
                        p = particles[i],
                        viewW = viewW,
                        viewH = viewH,
                        centerWxPx = centerWx,
                        centerWyPx = centerWy,
                        worldSizePx = ws,
                        rng = cameraRng,
                        randomAge = true
                    )
                }
                cameraAnchor.initialized = true
                cameraAnchor.lat = centerLat
                cameraAnchor.lon = centerLon
                cameraAnchor.zoom = zoom
                cameraAnchor.viewW = viewSize.width
                cameraAnchor.viewH = viewSize.height
                cameraAnchor.activeCount = profile.activeCount
            } else if (
                centerLat != cameraAnchor.lat ||
                centerLon != cameraAnchor.lon ||
                zoom != cameraAnchor.zoom ||
                viewSize.width != cameraAnchor.viewW ||
                viewSize.height != cameraAnchor.viewH
            ) {
                val zoomRatio = 2.0.pow(zoom - cameraAnchor.zoom)
                if (zoomRatio < 1.0) {
                    val prevWs = WebMercatorProjection.worldSize(cameraAnchor.zoom, baseTilePx)
                    val prevCx = WebMercatorProjection.lonToWorldX(cameraAnchor.lon, prevWs)
                    val prevCy = WebMercatorProjection.latToWorldY(cameraAnchor.lat, prevWs)
                    val prevW = cameraAnchor.viewW.toDouble()
                    val prevH = cameraAnchor.viewH.toDouble()
                    val (tlWx, tlWy) = screenToWorldNorm(0.0, 0.0, prevCx, prevCy, prevWs, prevW, prevH)
                    val (brWx, brWy) = screenToWorldNorm(prevW, prevH, prevCx, prevCy, prevWs, prevW, prevH)
                    val tlScr = worldNormToScreen(tlWx, tlWy, centerWx, centerWy, ws, viewW, viewH)
                    val brScr = worldNormToScreen(brWx, brWy, centerWx, centerWy, ws, viewW, viewH)
                    val excludeRect = floatArrayOf(
                        min(tlScr.x, brScr.x),
                        min(tlScr.y, brScr.y),
                        max(tlScr.x, brScr.x),
                        max(tlScr.y, brScr.y)
                    )
                    val areaRatio = (zoomRatio * zoomRatio).coerceIn(0.0, 1.0)
                    for (i in 0 until profile.activeCount) {
                        val p = particles[i]
                        if (i >= cameraAnchor.activeCount) {
                            spawnParticleInViewport(
                                p = p,
                                viewW = viewW,
                                viewH = viewH,
                                centerWxPx = centerWx,
                                centerWyPx = centerWy,
                                worldSizePx = ws,
                                rng = cameraRng,
                                randomAge = true,
                                excludeRect = excludeRect
                            )
                        } else {
                            val sp = worldNormToScreen(p.wx, p.wy, centerWx, centerWy, ws, viewW, viewH)
                            val outOfBounds = sp.x < -marginPx || sp.x > viewW + marginPx ||
                                sp.y < -marginPx || sp.y > viewH + marginPx
                            if (outOfBounds || cameraRng.nextDouble() > areaRatio) {
                                spawnParticleInViewport(
                                    p = p,
                                    viewW = viewW,
                                    viewH = viewH,
                                    centerWxPx = centerWx,
                                    centerWyPx = centerWy,
                                    worldSizePx = ws,
                                    rng = cameraRng,
                                    randomAge = false,
                                    excludeRect = excludeRect
                                )
                            }
                        }
                    }
                } else {
                    for (i in 0 until profile.activeCount) {
                        val p = particles[i]
                        if (i >= cameraAnchor.activeCount) {
                            spawnParticleInViewport(
                                p = p,
                                viewW = viewW,
                                viewH = viewH,
                                centerWxPx = centerWx,
                                centerWyPx = centerWy,
                                worldSizePx = ws,
                                rng = cameraRng,
                                randomAge = true
                            )
                        } else {
                            val sp = worldNormToScreen(p.wx, p.wy, centerWx, centerWy, ws, viewW, viewH)
                            if (sp.x < -marginPx || sp.x > viewW + marginPx ||
                                sp.y < -marginPx || sp.y > viewH + marginPx
                            ) {
                                spawnParticleInViewport(
                                    p = p,
                                    viewW = viewW,
                                    viewH = viewH,
                                    centerWxPx = centerWx,
                                    centerWyPx = centerWy,
                                    worldSizePx = ws,
                                    rng = cameraRng,
                                    randomAge = false
                                )
                            }
                        }
                    }
                }
                cameraAnchor.lat = centerLat
                cameraAnchor.lon = centerLon
                cameraAnchor.zoom = zoom
                cameraAnchor.viewW = viewSize.width
                cameraAnchor.viewH = viewSize.height
                cameraAnchor.activeCount = profile.activeCount
            }
        }
        Unit
    }

    // 1) 离屏像素晨昏线光照缓冲
    val lightBitmap = remember(
        gridW, gridH, viewSize, centerLat, centerLon, zoom, baseTilePx, activeUtcMs, layers.light
    ) {
        if (!layers.light || viewSize.width <= 0 || viewSize.height <= 0) {
            null
        } else {
            val cols = ceil(gridW / 2.0).toInt()
            val rows = ceil(gridH / 2.0).toInt()
            val subsolar = WeatherUtils.getSubsolarPoint(activeUtcMs)
            val rowSinLat = DoubleArray(rows)
            val rowCosLat = DoubleArray(rows)
            val colCosDiff = DoubleArray(cols)
            val colSinDiff = DoubleArray(cols)

            for (r in 0 until rows) {
                val sy = (r * 2 + 1) * pixelScale.toDouble()
                val lat = WebMercatorProjection.screenToLatLon(
                    sx = 0.0,
                    sy = sy,
                    centerLat = centerLat,
                    centerLon = centerLon,
                    zoom = zoom,
                    viewW = viewSize.width.toDouble(),
                    viewH = viewSize.height.toDouble(),
                    baseTilePx = baseTilePx
                ).lat * WeatherUtils.DEG2RAD
                rowSinLat[r] = sin(lat)
                rowCosLat[r] = cos(lat)
            }

            for (c in 0 until cols) {
                val sx = (c * 2 + 1) * pixelScale.toDouble()
                val lon = WebMercatorProjection.screenToLatLon(
                    sx = sx,
                    sy = 0.0,
                    centerLat = centerLat,
                    centerLon = centerLon,
                    zoom = zoom,
                    viewW = viewSize.width.toDouble(),
                    viewH = viewSize.height.toDouble(),
                    baseTilePx = baseTilePx
                ).lon * WeatherUtils.DEG2RAD
                val dLon = lon - subsolar.subLonRad
                colCosDiff[c] = cos(dLon)
                colSinDiff[c] = sin(dLon)
            }

            val pixels = IntArray(gridW * gridH)
            for (r in 0 until rows) {
                val sLat = rowSinLat[r] * subsolar.sinDecl
                val cLat = rowCosLat[r] * subsolar.cosDecl
                val y0 = r * 2
                val bayerRow = (r and 3) * 4
                val rowOff0 = y0 * gridW
                val hasRow1 = y0 + 1 < gridH
                val rowOff1 = rowOff0 + gridW

                for (c in 0 until cols) {
                    val sinAlt = sLat + cLat * colCosDiff[c]
                    val bayer = (MAP_BAYER4[bayerRow + (c and 3)] + 0.5) / 16.0
                    val isMorning = colSinDiff[c] < 0.0

                    val colInt = when {
                        sinAlt <= -0.2 -> COLOR_NIGHT
                        sinAlt <= -0.08 -> {
                            val t = (sinAlt + 0.2) / 0.12
                            if (t < bayer) COLOR_NIGHT else if (isMorning) COLOR_DAWN_DEEP else COLOR_DUSK_DEEP
                        }
                        sinAlt <= 0.14 -> {
                            val t = (sinAlt + 0.08) / 0.22
                            if (t < bayer) (if (isMorning) COLOR_DAWN_SOFT else COLOR_DUSK_SOFT) else COLOR_CLEAR
                        }
                        else -> COLOR_CLEAR
                    }

                    val x0 = c * 2
                    val hasCol1 = x0 + 1 < gridW
                    pixels[rowOff0 + x0] = colInt
                    if (hasCol1) pixels[rowOff0 + x0 + 1] = colInt
                    if (hasRow1) {
                        pixels[rowOff1 + x0] = colInt
                        if (hasCol1) pixels[rowOff1 + x0 + 1] = colInt
                    }
                }
            }

            for (st in stars) {
                val sr = min(rows - 1, st.y shr 1)
                val sc = min(cols - 1, st.x shr 1)
                val sinAlt = rowSinLat[sr] * subsolar.sinDecl + rowCosLat[sr] * subsolar.cosDecl * colCosDiff[sc]
                st.nightFactor = if (sinAlt <= -0.1) min(1.0, (-0.1 - sinAlt) / 0.14).toFloat() else 0f
            }

            Bitmap.createBitmap(pixels, gridW, gridH, Bitmap.Config.ARGB_8888).asImageBitmap()
        }
    }

    // 2) 屏幕风场粗网格（双线性插值）
    val screenWindField = remember(
        wfCols, wfRows, viewSize, centerLat, centerLon, zoom, baseTilePx, windGrid, windSpeed, windDirDeg
    ) {
        val total = wfCols * wfRows
        val uField = FloatArray(total)
        val vField = FloatArray(total)
        if (windGrid == null || viewSize.width <= 0 || viewSize.height <= 0) {
            val (u, v) = WeatherUtils.windToUV(windSpeed, windDirDeg)
            uField.fill(u.toFloat())
            vField.fill(v.toFloat())
        } else {
            val gCols = windGrid.cols
            val gRows = windGrid.rows
            val latSpan = max(1e-6, windGrid.latMax - windGrid.latMin)
            val lonSpan = max(1e-6, windGrid.lonMax - windGrid.lonMin)
            val midLon = (windGrid.lonMin + windGrid.lonMax) * 0.5

            val cellScaleX = viewSize.width.toDouble() / gridW
            val cellScaleY = viewSize.height.toDouble() / gridH
            val rowLats = DoubleArray(wfRows) { r ->
                WebMercatorProjection.screenToLatLon(
                    0.0, r * windCellPx * cellScaleY,
                    centerLat, centerLon, zoom, viewSize.width.toDouble(), viewSize.height.toDouble(), baseTilePx
                ).lat
            }
            val colLons = DoubleArray(wfCols) { c ->
                WebMercatorProjection.screenToLatLon(
                    c * windCellPx * cellScaleX, 0.0,
                    centerLat, centerLon, zoom, viewSize.width.toDouble(), viewSize.height.toDouble(), baseTilePx
                ).lon
            }

            for (r in 0 until wfRows) {
                val cLat = rowLats[r].coerceIn(windGrid.latMin, windGrid.latMax)
                val fy = ((windGrid.latMax - cLat) / latSpan) * (gRows - 1)
                val r0 = min(gRows - 2, floor(fy).toInt()).coerceAtLeast(0)
                val r1 = min(gRows - 1, r0 + 1)
                val ty = fy - r0

                for (c in 0 until wfCols) {
                    val shiftedLon = midLon + ((((colLons[c] - midLon + 180.0) % 360.0) + 360.0) % 360.0) - 180.0
                    val cLon = shiftedLon.coerceIn(windGrid.lonMin, windGrid.lonMax)
                    val fx = ((cLon - windGrid.lonMin) / lonSpan) * (gCols - 1)
                    val c0 = min(gCols - 2, floor(fx).toInt()).coerceAtLeast(0)
                    val c1 = min(gCols - 1, c0 + 1)
                    val tx = fx - c0

                    val i00 = r0 * gCols + c0
                    val i10 = r0 * gCols + c1
                    val i01 = r1 * gCols + c0
                    val i11 = r1 * gCols + c1

                    val uTop = windGrid.uGrid[i00] + (windGrid.uGrid[i10] - windGrid.uGrid[i00]) * tx
                    val uBot = windGrid.uGrid[i01] + (windGrid.uGrid[i11] - windGrid.uGrid[i01]) * tx
                    val vTop = windGrid.vGrid[i00] + (windGrid.vGrid[i10] - windGrid.vGrid[i00]) * tx
                    val vBot = windGrid.vGrid[i01] + (windGrid.vGrid[i11] - windGrid.vGrid[i01]) * tx

                    val idx = r * wfCols + c
                    uField[idx] = (uTop + (uBot - uTop) * ty).toFloat()
                    vField[idx] = (vTop + (vBot - vTop) * ty).toFloat()
                }
            }
        }
        uField to vField
    }

    val latestCenterLat by rememberUpdatedState(centerLat)
    val latestCenterLon by rememberUpdatedState(centerLon)
    val latestZoom by rememberUpdatedState(zoom)
    val latestViewSize by rememberUpdatedState(viewSize)
    val latestDensity by rememberUpdatedState(density)
    val latestWindField by rememberUpdatedState(screenWindField)
    val latestLayers by rememberUpdatedState(layers)
    val latestPrecipKind by rememberUpdatedState(precipKind)
    val latestPrecipIntensity by rememberUpdatedState(precipIntensity)
    val latestWindSpeed by rememberUpdatedState(windSpeed)
    val latestWindDirDeg by rememberUpdatedState(windDirDeg)

    fun sampleWindScreen(sx: Float, sy: Float, viewW: Double, viewH: Double): Triple<Float, Float, Double> {
        val (uArr, vArr) = latestWindField
        val stepX = (windCellPx * viewW / gridW.toDouble()).toFloat().coerceAtLeast(1f)
        val stepY = (windCellPx * viewH / gridH.toDouble()).toFloat().coerceAtLeast(1f)
        val fx = (sx / stepX).coerceIn(0f, (wfCols - 1.001f).coerceAtLeast(0f))
        val fy = (sy / stepY).coerceIn(0f, (wfRows - 1.001f).coerceAtLeast(0f))
        val c0 = floor(fx).toInt()
        val r0 = floor(fy).toInt()
        val c1 = min(wfCols - 1, c0 + 1)
        val r1 = min(wfRows - 1, r0 + 1)
        val tx = fx - c0
        val ty = fy - r0

        val i00 = r0 * wfCols + c0
        val i10 = r0 * wfCols + c1
        val i01 = r1 * wfCols + c0
        val i11 = r1 * wfCols + c1

        val uTop = uArr[i00] + (uArr[i10] - uArr[i00]) * tx
        val uBot = uArr[i01] + (uArr[i11] - uArr[i01]) * tx
        val vTop = vArr[i00] + (vArr[i10] - vArr[i00]) * tx
        val vBot = vArr[i01] + (vArr[i11] - vArr[i01]) * tx

        val u = uTop + (uBot - uTop) * ty
        val v = vTop + (vBot - vTop) * ty
        return Triple(u, v, hypot(u.toDouble(), v.toDouble()))
    }

    var frameTick by remember { mutableLongStateOf(0L) }
    var elapsedSec by remember { mutableFloatStateOf(0f) }
    var lightningFlash by remember { mutableFloatStateOf(0f) }
    var boltPoints by remember { mutableStateOf<List<Pair<Int, Int>>>(emptyList()) }

    LaunchedEffect(
        active, fpsMode, lifecycleOwner, gridW, gridH
    ) {
        if (!active || fpsMode == FpsMode.STATIC) return@LaunchedEffect
        lifecycleOwner.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            var lastNs = System.nanoTime()
            val frameDelayMs = fpsMode.intervalMs.coerceAtLeast(16L)
            val rng = Random(System.currentTimeMillis())

            while (isActive) {
                delay(frameDelayMs)
                val nowNs = System.nanoTime()
                val dt = min(0.08f, (nowNs - lastNs) / 1_000_000_000f)
                lastNs = nowNs
                elapsedSec += dt

                val curLayers = latestLayers
                val curPrecipKind = latestPrecipKind
                val curPrecipIntensity = latestPrecipIntensity
                val curWindSpeed = latestWindSpeed
                val curWindDirDeg = latestWindDirDeg
                val curViewSize = latestViewSize

                if (curLayers.wind && curViewSize.width > 0 && curViewSize.height > 0) {
                    val viewW = curViewSize.width.toDouble()
                    val viewH = curViewSize.height.toDouble()
                    val curZoom = latestZoom
                    val curDensity = latestDensity
                    val ws = WebMercatorProjection.worldSize(curZoom, baseTilePx)
                    val centerWx = WebMercatorProjection.lonToWorldX(latestCenterLon, ws)
                    val centerWy = WebMercatorProjection.latToWorldY(latestCenterLat, ws)
                    val profile = computeWindZoomProfile(curZoom, curDensity)
                    val marginPx = max(24f, profile.cellPx * 6f)
                    val densityScale = (curDensity / 3f).coerceIn(0.6f, 1.8f)

                    for (i in 0 until profile.activeCount) {
                        val p = particles[i]
                        p.age++
                        val sp = worldNormToScreen(p.wx, p.wy, centerWx, centerWy, ws, viewW, viewH)
                        if (
                            p.age > p.maxAge ||
                            sp.x < -marginPx || sp.x > viewW + marginPx ||
                            sp.y < -marginPx || sp.y > viewH + marginPx ||
                            p.wy <= 0.002 || p.wy >= 0.998
                        ) {
                            spawnParticleInViewport(
                                p = p,
                                viewW = viewW,
                                viewH = viewH,
                                centerWxPx = centerWx,
                                centerWyPx = centerWy,
                                worldSizePx = ws,
                                rng = rng,
                                randomAge = false
                            )
                            continue
                        }

                        val (u1, v1, spd1) = sampleWindScreen(sp.x, sp.y, viewW, viewH)
                        val pxSpd1 = (24.0 + spd1 * 4.65).coerceIn(36.0, 345.0) * densityScale * profile.speedFactor
                        val scale1 = ((pxSpd1 / max(0.05, spd1)) * p.speedFactor).toFloat()
                        val vx1 = u1 * scale1
                        val vy1 = -v1 * scale1

                        val (u2, v2, spd2) = sampleWindScreen(sp.x + vx1 * dt * 0.5f, sp.y + vy1 * dt * 0.5f, viewW, viewH)
                        val pxSpd2 = (24.0 + spd2 * 4.65).coerceIn(36.0, 345.0) * densityScale * profile.speedFactor
                        val scale2 = ((pxSpd2 / max(0.05, spd2)) * p.speedFactor).toFloat()
                        val vx2 = u2 * scale2
                        val vy2 = -v2 * scale2

                        p.vx = vx2
                        p.vy = vy2
                        p.tier = getWindTier(spd2)
                        p.trailWx[p.trailHead] = p.wx
                        p.trailWy[p.trailHead] = p.wy
                        p.trailHead = (p.trailHead + 1) % TRAIL_CAP
                        if (p.trailLen < TRAIL_CAP) p.trailLen++
                        p.wx = (((p.wx + (vx2 * dt) / ws) % 1.0) + 1.0) % 1.0
                        p.wy = (p.wy + (vy2 * dt) / ws).coerceIn(0.001, 0.999)
                    }
                }

                if (curLayers.precip && curPrecipKind != PrecipKind.NONE) {
                    val activeRatio = min(1.0, 0.35 + curPrecipIntensity * 0.16)
                    val activeCount = (drops.size * activeRatio).toInt()
                    val windTilt = ((curWindSpeed / 40.0) * sin((curWindDirDeg + 90.0) * PI / 180.0))
                        .coerceIn(-1.2, 1.2).toFloat()

                    if (curPrecipKind == PrecipKind.SNOW) {
                        for (i in 0 until activeCount) {
                            val d = drops[i]
                            d.y += 28f * d.speed * dt
                            d.x += (sin(elapsedSec * 2f + d.phase) * 14f + windTilt * 18f) * dt
                            if (d.y > gridH) {
                                d.y = -3f
                                d.x = rng.nextFloat() * gridW
                            }
                            if (d.x < 0f) d.x += gridW
                            if (d.x > gridW) d.x -= gridW
                        }
                    } else {
                        val rainSpeed = if (curPrecipKind == PrecipKind.DRIZZLE) 115f else 195f
                        for (i in 0 until activeCount) {
                            val d = drops[i]
                            d.y += rainSpeed * d.speed * dt
                            d.x += windTilt * 55f * dt
                            if (d.y > gridH) {
                                if (rng.nextFloat() < 0.35f && splashes.size < 30) {
                                    splashes += MapSplash(d.x.roundToInt(), gridH - 3 - rng.nextInt(14), 0.22f)
                                }
                                d.y = -6f
                                d.x = rng.nextFloat() * gridW
                            }
                            if (d.x < 0f) d.x += gridW
                            if (d.x > gridW) d.x -= gridW
                        }
                        for (i in splashes.indices.reversed()) {
                            splashes[i].life -= dt
                            if (splashes[i].life <= 0f) splashes.removeAt(i)
                        }
                        if (curPrecipKind == PrecipKind.THUNDER) {
                            if (lightningFlash <= 0f && rng.nextFloat() < 0.008f) {
                                lightningFlash = 0.16f
                                val bx = (gridW * (0.2f + rng.nextFloat() * 0.6f)).roundToInt()
                                boltPoints = listOf(
                                    bx to 0, bx - 4 to 18, bx + 3 to 24, bx - 5 to 48, bx + 2 to 62
                                )
                            } else if (lightningFlash > 0f) {
                                lightningFlash = (lightningFlash - dt).coerceAtLeast(0f)
                            }
                        } else {
                            lightningFlash = 0f
                        }
                    }
                }
                frameTick++
            }
        }
    }

    Canvas(
        modifier = modifier
            .fillMaxSize()
            .onSizeChanged { viewSize = it }
    ) {
        val tick = frameTick
        val camSync = centerLat + centerLon + zoom
        if (tick < 0L && camSync.isNaN()) return@Canvas

        val sx = size.width / gridW.toFloat()
        val sy = size.height / gridH.toFloat()
        val dstSize = IntSize(size.width.roundToInt().coerceAtLeast(1), size.height.roundToInt().coerceAtLeast(1))

        // 1) 光照层与夜空星点
        if (layers.light && lightBitmap != null) {
            drawImage(image = lightBitmap, dstSize = dstSize, filterQuality = FilterQuality.None)
            if (!isOvercast) {
                for (st in stars) {
                    if (st.nightFactor <= 0f) continue
                    val twinkle = 0.45f + 0.55f * sin(elapsedSec * 2.2f + st.phase)
                    val a = (st.nightFactor * twinkle * 0.65f).coerceIn(0f, 1f)
                    drawRect(
                        color = st.color.copy(alpha = a),
                        topLeft = Offset(st.x * sx, st.y * sy),
                        size = Size(sx, sy)
                    )
                }
            }
        }

        if (!active || fpsMode == FpsMode.STATIC) return@Canvas

        // 2) 风场粒子流线（随地图缩放平滑同步坐标与像素尺寸）
        if (layers.wind && size.width > 0f && size.height > 0f) {
            val viewW = size.width.toDouble()
            val viewH = size.height.toDouble()
            val ws = WebMercatorProjection.worldSize(zoom, baseTilePx)
            val centerWx = WebMercatorProjection.lonToWorldX(centerLon, ws)
            val centerWy = WebMercatorProjection.latToWorldY(centerLat, ws)
            val profile = computeWindZoomProfile(zoom, density)
            val cellPx = profile.cellPx
            val cellSize = Size(cellPx, cellPx)
            val shadowOff = max(1f, cellPx * 0.35f)
            val maxSteps = profile.trailSteps
            val maxTrailPx = cellPx * (maxSteps * 2.4f)

            val isDayBright = !layers.light || daylight > 0.45
            val palette = if (isDayBright) WIND_COLORS_DAY else WIND_COLORS_NIGHT
            val trailBaseAlpha = if (isDayBright) 0.88f else 0.75f
            val shadowColorBase = Color(0x6B090C14)

            for (i in 0 until profile.activeCount) {
                val p = particles[i]
                val headPt = worldNormToScreen(p.wx, p.wy, centerWx, centerWy, ws, viewW, viewH)
                if (headPt.x < -cellPx * 8f || headPt.x > size.width + cellPx * 8f ||
                    headPt.y < -cellPx * 8f || headPt.y > size.height + cellPx * 8f
                ) {
                    continue
                }

                val fadeIn = (p.age / 6f).coerceIn(0.25f, 1f)
                val fadeOut = ((p.maxAge - p.age) / 8f).coerceIn(0f, 1f)
                val lifeFade = min(fadeIn, fadeOut)
                if (lifeFade <= 0.02f) continue

                val col = palette[p.tier]
                val hc = (headPt.x / cellPx).roundToInt()
                val hr = (headPt.y / cellPx).roundToInt()

                val stepsToDraw = min(p.trailLen, maxSteps)
                if (stepsToDraw > 0) {
                    var prevX = headPt.x
                    var prevY = headPt.y
                    var prevC = hc
                    var prevR = hr
                    var accumDist = 0f

                    for (step in 0 until stepsToDraw) {
                        val idx = (p.trailHead - 1 - step + TRAIL_CAP * 2) % TRAIL_CAP
                        val tp = worldNormToScreen(p.trailWx[idx], p.trailWy[idx], centerWx, centerWy, ws, viewW, viewH)
                        val segDist = hypot(tp.x - prevX, tp.y - prevY)
                        if (segDist > cellPx * 28f || accumDist + segDist > maxTrailPx) break
                        accumDist += segDist

                        val pc = (tp.x / cellPx).roundToInt()
                        val pr = (tp.y / cellPx).roundToInt()
                        val interpSteps = max(abs(pc - prevC), abs(pr - prevR)).coerceAtLeast(1)
                        val startK = if (step == 0) 1 else 0
                        for (k in startK..interpSteps) {
                            val t = k.toFloat() / interpSteps
                            val cc = (prevC + (pc - prevC) * t).roundToInt()
                            val cr = (prevR + (pr - prevR) * t).roundToInt()
                            val progress = (step + t) / (stepsToDraw + 1f)
                            val alpha = ((1f - progress) * trailBaseAlpha * lifeFade).coerceIn(0f, 1f)
                            val cellX = cc * cellPx
                            val cellY = cr * cellPx
                            if (isDayBright) {
                                drawRect(
                                    shadowColorBase.copy(alpha = (0.42f * lifeFade).coerceIn(0f, 1f)),
                                    Offset(cellX + shadowOff, cellY + shadowOff),
                                    cellSize
                                )
                            }
                            drawRect(col.copy(alpha = alpha), Offset(cellX, cellY), cellSize)
                        }
                        prevX = tp.x
                        prevY = tp.y
                        prevC = pc
                        prevR = pr
                    }
                }

                if (p.isArrowHead && stepsToDraw >= 2 && (p.vx != 0f || p.vy != 0f)) {
                    val angle = atan2(p.vy.toDouble(), p.vx.toDouble())
                    val backX = (-cos(angle) * 2.0).roundToInt()
                    val backY = (-sin(angle) * 2.0).roundToInt()
                    val perpX = (-sin(angle)).roundToInt()
                    val perpY = cos(angle).roundToInt()
                    val arrowCol = col.copy(alpha = (0.92f * lifeFade).coerceIn(0f, 1f))
                    drawRect(arrowCol, Offset((hc + backX + perpX) * cellPx, (hr + backY + perpY) * cellPx), cellSize)
                    drawRect(arrowCol, Offset((hc + backX - perpX) * cellPx, (hr + backY - perpY) * cellPx), cellSize)
                    if (zoom >= 8.5) {
                        val wingBackX = (-cos(angle) * 3.0).roundToInt()
                        val wingBackY = (-sin(angle) * 3.0).roundToInt()
                        val wingPerpX = (-sin(angle) * 2.0).roundToInt()
                        val wingPerpY = (cos(angle) * 2.0).roundToInt()
                        drawRect(arrowCol, Offset((hc + wingBackX + wingPerpX) * cellPx, (hr + wingBackY + wingPerpY) * cellPx), cellSize)
                        drawRect(arrowCol, Offset((hc + wingBackX - wingPerpX) * cellPx, (hr + wingBackY - wingPerpY) * cellPx), cellSize)
                    }
                }

                if (isDayBright) {
                    drawRect(
                        shadowColorBase.copy(alpha = (0.42f * lifeFade).coerceIn(0f, 1f)),
                        Offset(hc * cellPx + shadowOff, hr * cellPx + shadowOff),
                        cellSize
                    )
                }
                val headCol = (if (isDayBright) Color(0xF2FFFFFF) else Color(0xF2F4F1DE)).let {
                    it.copy(alpha = (it.alpha * lifeFade).coerceIn(0f, 1f))
                }
                drawRect(headCol, Offset(hc * cellPx, hr * cellPx), cellSize)
            }
        }

        // 3) 降水与雷达脉冲环
        if (layers.precip) {
            if (precipKind == PrecipKind.NONE) {
                val pt = WebMercatorProjection.latLonToScreen(
                    targetLat, targetLon, centerLat, centerLon, zoom,
                    size.width.toDouble(), size.height.toDouble(), baseTilePx
                )
                val cx = (pt.x / sx).roundToInt()
                val cy = (pt.y / sy).roundToInt()
                val radius = (12f + ((elapsedSec * 22f) % 34f)).roundToInt()
                val alpha = max(0.12f, 0.55f - radius / 70f)
                val ringCol = Color(0xFF5EC2B7).copy(alpha = alpha)
                val steps = 28
                for (s in 0 until steps) {
                    val a = (s.toDouble() / steps) * PI * 2.0
                    val rx = (cx + cos(a) * radius).roundToInt()
                    val ry = (cy + sin(a) * radius).roundToInt()
                    drawRect(ringCol, Offset(rx * sx, ry * sy), Size(sx, sy))
                }
            } else if (precipKind == PrecipKind.SNOW) {
                val activeCount = (drops.size * min(1.0, 0.35 + precipIntensity * 0.16)).toInt()
                val snowCol = Color(0xD9F4F1DE)
                for (i in 0 until activeCount) {
                    val d = drops[i]
                    val px = d.x.roundToInt()
                    val py = d.y.roundToInt()
                    drawRect(snowCol, Offset(px * sx, py * sy), Size(sx, sy))
                    if (i % 4 == 0) {
                        drawRect(snowCol, Offset((px - 1) * sx, py * sy), Size(sx, sy))
                        drawRect(snowCol, Offset((px + 1) * sx, py * sy), Size(sx, sy))
                        drawRect(snowCol, Offset(px * sx, (py - 1) * sy), Size(sx, sy))
                        drawRect(snowCol, Offset(px * sx, (py + 1) * sy), Size(sx, sy))
                    }
                }
            } else {
                val activeCount = (drops.size * min(1.0, 0.35 + precipIntensity * 0.16)).toInt()
                val windTilt = ((windSpeed / 40.0) * sin((windDirDeg + 90.0) * PI / 180.0))
                    .coerceIn(-1.2, 1.2).toFloat()
                val rainCol = (if (precipKind == PrecipKind.THUNDER) Color(0xFFA77BD6) else Color(0xFF5B8FD9))
                    .copy(alpha = if (precipKind == PrecipKind.DRIZZLE) 0.65f else 0.85f)

                for (i in 0 until activeCount) {
                    val d = drops[i]
                    val px = d.x.roundToInt()
                    val py = d.y.roundToInt()
                    val streakLen = if (precipKind == PrecipKind.DRIZZLE) 2 else d.len
                    for (s in 0 until streakLen) {
                        drawRect(rainCol, Offset((px + s * windTilt * 0.35f).roundToInt() * sx, (py + s) * sy), Size(sx, sy))
                    }
                    drawRect(Color(0xD9F4F1DE), Offset(px * sx, (py + streakLen) * sy), Size(sx, sy))
                }

                val splashCol = Color(0xB39EC3F5)
                for (sp in splashes) {
                    drawRect(splashCol, Offset((sp.x - 1) * sx, sp.y * sy), Size(sx, sy))
                    drawRect(splashCol, Offset((sp.x + 1) * sx, sp.y * sy), Size(sx, sy))
                    drawRect(splashCol, Offset(sp.x * sx, (sp.y - 1) * sy), Size(sx, sy))
                }

                if (precipKind == PrecipKind.THUNDER && lightningFlash > 0f) {
                    drawRect(Color(0x29F2C14E), Offset.Zero, size)
                    val boltCol = Color(0xF2F2C14E)
                    for (b in 0 until boltPoints.size - 1) {
                        val (x1, y1) = boltPoints[b]
                        val (x2, y2) = boltPoints[b + 1]
                        val steps = max(abs(x2 - x1), abs(y2 - y1)).coerceAtLeast(1)
                        for (s in 0..steps) {
                            val lx = (x1 + ((x2 - x1) * s.toFloat() / steps)).roundToInt()
                            val ly = (y1 + ((y2 - y1) * s.toFloat() / steps)).roundToInt()
                            drawRect(boltCol, Offset(lx * sx, ly * sy), Size(2f * sx, 2f * sy))
                        }
                    }
                }
            }
        }
    }
}
