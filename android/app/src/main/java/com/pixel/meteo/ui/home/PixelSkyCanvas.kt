package com.pixel.meteo.ui.home

import android.graphics.Bitmap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.IntSize
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.pixel.meteo.domain.calc.WeatherUtils
import com.pixel.meteo.domain.model.FpsMode
import com.pixel.meteo.domain.model.LightPhase
import com.pixel.meteo.domain.model.PrecipKind
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

private val BAYER4 = intArrayOf(
    0, 8, 2, 10,
    12, 4, 14, 6,
    3, 11, 1, 9,
    15, 7, 13, 5
)

private val PIXEL_CLOUD_SPRITE = arrayOf(
    ".....WWWWWW.....",
    "...WWWWWWWWWW...",
    "..WWWWWWWWWWWW..",
    ".WWWWWWLLLLWWWW.",
    "WWWWLLLLLLLLWWWW",
    "DDLLLLLLLLLLLLDD",
    ".DDDDDDDDDDDDDD."
)

private data class SkyStar(
    val x: Int,
    val y: Int,
    val phase: Float,
    val color: Color
)

private class SkyCloud(
    var x: Float,
    val y: Int,
    val scale: Int,
    val speed: Float
)

private class SkyDrop(
    var x: Float,
    var y: Float,
    val len: Int,
    val speed: Float,
    val phase: Float
)

private enum class CelestialKind {
    SUN_HIGH, SUN_LOW, MOON, NONE
}

private data class SkyPalette(
    val bands: Array<IntArray>,
    val celestial: CelestialKind,
    val cloudW: Color,
    val cloudL: Color,
    val cloudD: Color
)

private fun getSkyPalette(phase: LightPhase, weatherCode: Int): SkyPalette {
    val isStorm = weatherCode >= 51 || weatherCode == 3 || weatherCode == 45 || weatherCode == 48
    return when {
        phase == LightPhase.NIGHT -> SkyPalette(
            bands = arrayOf(intArrayOf(8, 12, 28), intArrayOf(15, 24, 52), intArrayOf(24, 38, 76)),
            celestial = CelestialKind.MOON,
            cloudW = Color(0xFF7B89AD),
            cloudL = Color(0xFF4E5C82),
            cloudD = Color(0xFF2A3554)
        )
        phase == LightPhase.DAWN -> SkyPalette(
            bands = arrayOf(intArrayOf(45, 42, 92), intArrayOf(138, 88, 110), intArrayOf(232, 156, 74)),
            celestial = if (isStorm) CelestialKind.NONE else CelestialKind.SUN_LOW,
            cloudW = Color(0xFFF6C486),
            cloudL = Color(0xFFD48A72),
            cloudD = Color(0xFF7D546D)
        )
        phase == LightPhase.DUSK -> SkyPalette(
            bands = arrayOf(intArrayOf(36, 30, 74), intArrayOf(138, 62, 88), intArrayOf(217, 100, 89)),
            celestial = if (isStorm) CelestialKind.NONE else CelestialKind.SUN_LOW,
            cloudW = Color(0xFFF3A69E),
            cloudL = Color(0xFFB85C6B),
            cloudD = Color(0xFF5F3554)
        )
        isStorm -> SkyPalette(
            bands = arrayOf(intArrayOf(38, 48, 70), intArrayOf(58, 72, 98), intArrayOf(82, 98, 126)),
            celestial = CelestialKind.NONE,
            cloudW = Color(0xFFB4BFD6),
            cloudL = Color(0xFF7F8DA8),
            cloudD = Color(0xFF4A5670)
        )
        else -> SkyPalette(
            bands = arrayOf(intArrayOf(32, 82, 176), intArrayOf(56, 126, 218), intArrayOf(116, 186, 242)),
            celestial = CelestialKind.SUN_HIGH,
            cloudW = Color(0xFFF4F1DE),
            cloudL = Color(0xFFD1DCF0),
            cloudD = Color(0xFF8DA4C9)
        )
    }
}

private fun rgbInt(r: Int, g: Int, b: Int, a: Int = 255): Int =
    ((a and 0xFF) shl 24) or ((r and 0xFF) shl 16) or ((g and 0xFF) shl 8) or (b and 0xFF)

private fun buildBackdropBitmap(w: Int, h: Int, pal: SkyPalette): Bitmap {
    val pixels = IntArray(w * h)
    val bands = pal.bands
    val denom = max(1, h - 1).toFloat()

    for (y in 0 until h) {
        val ny = y / denom
        val seg = if (ny < 0.5f) 0 else 1
        val localT = if (ny < 0.5f) ny * 2f else (ny - 0.5f) * 2f
        val cA = bands[seg]
        val cB = bands[seg + 1]
        val bayerRow = (y and 3) * 4

        for (x in 0 until w) {
            val threshold = (BAYER4[bayerRow + (x and 3)] + 0.5f) / 16f
            val col = if (localT > threshold) cB else cA
            pixels[y * w + x] = rgbInt(col[0], col[1], col[2])
        }
    }

    if (pal.celestial == CelestialKind.SUN_HIGH || pal.celestial == CelestialKind.SUN_LOW) {
        val cx = (w * 0.78f).roundToInt()
        val cy = if (pal.celestial == CelestialKind.SUN_HIGH) (h * 0.16f).roundToInt() else (h * 0.54f).roundToInt()
        val r = 9
        for (dy in -r - 1..r + 1) {
            for (dx in -r - 1..r + 1) {
                val py = cy + dy
                val px = cx + dx
                if (px !in 0 until w || py !in 0 until h) continue
                val dist = dx * dx + dy * dy
                if (dist <= (r + 1) * (r + 1)) {
                    pixels[py * w + px] = if (dist <= (r - 2) * (r - 2)) 0xFFFFF1B8.toInt() else 0xFFF2C14E.toInt()
                }
            }
        }
    } else if (pal.celestial == CelestialKind.MOON) {
        val cx = (w * 0.78f).roundToInt()
        val cy = (h * 0.16f).roundToInt()
        val r = 8
        val moon = WeatherUtils.calcMoonPhase()
        val phaseCos = cos(moon.fraction * Math.PI * 2.0)
        for (dy in -r..r) {
            val maxX = sqrt(max(0.0, (r * r - dy * dy).toDouble()))
            for (dx in -r..r) {
                if (dx * dx + dy * dy > r * r) continue
                val py = cy + dy
                val px = cx + dx
                if (px !in 0 until w || py !in 0 until h) continue
                val lit = if (moon.fraction <= 0.5) dx >= phaseCos * maxX else dx <= -phaseCos * maxX
                if (lit) {
                    pixels[py * w + px] = 0xFFF2C14E.toInt()
                } else if (moon.fraction > 0.04 && moon.fraction < 0.96) {
                    pixels[py * w + px] = 0xFF28324E.toInt()
                }
            }
        }
    }

    return Bitmap.createBitmap(pixels, w, h, Bitmap.Config.ARGB_8888)
}

@Composable
fun PixelSkyCanvas(
    lightPhase: LightPhase,
    weatherCode: Int,
    windSpeed: Double,
    fpsMode: FpsMode,
    active: Boolean,
    modifier: Modifier = Modifier
) {
    val lifecycleOwner = LocalLifecycleOwner.current
    var canvasPxSize by remember { mutableStateOf(IntSize.Zero) }
    val pixelScale = 4

    val gridW = max(96, (canvasPxSize.width / pixelScale).coerceAtLeast(96))
    val gridH = max(160, (canvasPxSize.height / pixelScale).coerceAtLeast(160))

    val pal = remember(lightPhase, weatherCode) { getSkyPalette(lightPhase, weatherCode) }
    val backdropBitmap = remember(gridW, gridH, lightPhase, weatherCode) {
        buildBackdropBitmap(gridW, gridH, pal).asImageBitmap()
    }

    val stars = remember(gridW, gridH) {
        val rng = Random(42)
        List(64) { i ->
            SkyStar(
                x = rng.nextInt(gridW),
                y = rng.nextInt(max(20, (gridH * 0.62f).toInt())),
                phase = rng.nextFloat() * 6.283185f,
                color = if (i % 4 == 0) Color(0xFF9AA8C7) else Color(0xFFF4F1DE)
            )
        }
    }

    val clouds = remember(gridW, gridH) {
        val rng = Random(77)
        List(8) { i ->
            SkyCloud(
                x = rng.nextFloat() * (gridW + 40f) - 20f,
                y = 14 + rng.nextInt(max(30, (gridH * 0.42f).toInt())),
                scale = if (i % 3 == 0) 2 else 1,
                speed = 4f + rng.nextFloat() * 6f
            )
        }
    }

    val drops = remember(gridW, gridH) {
        val rng = Random(99)
        List(75) { i ->
            SkyDrop(
                x = rng.nextFloat() * gridW,
                y = rng.nextFloat() * gridH,
                len = 3 + (i % 3),
                speed = 0.8f + rng.nextFloat() * 0.45f,
                phase = rng.nextFloat() * 6.283185f
            )
        }
    }

    var frameTick by remember { mutableLongStateOf(0L) }
    var elapsedSec by remember { mutableStateOf(0f) }
    var lightningFlash by remember { mutableStateOf(0f) }

    LaunchedEffect(active, fpsMode, lifecycleOwner, gridW, gridH, weatherCode, windSpeed) {
        if (!active || fpsMode == FpsMode.STATIC) return@LaunchedEffect
        lifecycleOwner.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            var lastNs = System.nanoTime()
            val frameDelayMs = fpsMode.intervalMs.coerceAtLeast(16L)
            val meta = WeatherUtils.getWeatherMeta(weatherCode, if (lightPhase != LightPhase.NIGHT) 1 else 0)
            val windBoost = 0.6f + min(2.5f, (windSpeed / 16.0).toFloat())
            val rng = Random(System.currentTimeMillis())

            while (isActive) {
                delay(frameDelayMs)
                val nowNs = System.nanoTime()
                val dt = min(0.08f, (nowNs - lastNs) / 1_000_000_000f)
                lastNs = nowNs
                elapsedSec += dt

                for (cl in clouds) {
                    cl.x += cl.speed * windBoost * dt
                    if (cl.x > gridW + 12f) {
                        cl.x = -16f * cl.scale - 6f
                    }
                }

                when (meta.precipKind) {
                    PrecipKind.SNOW -> {
                        for (d in drops) {
                            d.y += 22f * d.speed * dt
                            d.x += sin(elapsedSec * 2f + d.phase) * 12f * dt
                            if (d.y > gridH) {
                                d.y = -3f
                                d.x = rng.nextFloat() * gridW
                            }
                        }
                    }
                    PrecipKind.DRIZZLE, PrecipKind.RAIN, PrecipKind.THUNDER -> {
                        val rSpeed = if (meta.precipKind == PrecipKind.DRIZZLE) 95f else 155f
                        for (d in drops) {
                            d.y += rSpeed * d.speed * dt
                            d.x += 22f * dt
                            if (d.y > gridH) {
                                d.y = -5f
                                d.x = rng.nextFloat() * gridW
                            }
                            if (d.x > gridW) d.x -= gridW
                        }
                        if (meta.precipKind == PrecipKind.THUNDER) {
                            if (lightningFlash <= 0f && rng.nextFloat() < 0.008f) {
                                lightningFlash = 0.14f
                            } else if (lightningFlash > 0f) {
                                lightningFlash = (lightningFlash - dt).coerceAtLeast(0f)
                            }
                        } else {
                            lightningFlash = 0f
                        }
                    }
                    PrecipKind.NONE -> {
                        lightningFlash = 0f
                    }
                }
                frameTick++
            }
        }
    }

    Canvas(
        modifier = modifier
            .fillMaxSize()
            .onSizeChanged { canvasPxSize = it }
    ) {
        // 读取 frameTick 以驱动重绘
        val tick = frameTick
        if (tick < 0L) return@Canvas

        val dstW = size.width.roundToInt().coerceAtLeast(1)
        val dstH = size.height.roundToInt().coerceAtLeast(1)
        drawImage(
            image = backdropBitmap,
            dstSize = IntSize(dstW, dstH),
            filterQuality = FilterQuality.None
        )

        val sx = size.width / gridW.toFloat()
        val sy = size.height / gridH.toFloat()
        val animateMotion = fpsMode != FpsMode.STATIC && active

        // 夜间星星
        if (lightPhase == LightPhase.NIGHT && weatherCode <= 2) {
            for (st in stars) {
                val twinkle = if (animateMotion) {
                    0.35f + 0.65f * sin(elapsedSec * 2.1f + st.phase)
                } else {
                    0.75f
                }
                drawRect(
                    color = st.color.copy(alpha = (twinkle * 0.85f).coerceIn(0f, 1f)),
                    topLeft = Offset(st.x * sx, st.y * sy),
                    size = Size(sx, sy)
                )
            }
        }

        // 像素云朵
        val cloudCount = when (weatherCode) {
            0 -> 2
            1, 2 -> 4
            else -> clouds.size
        }
        val cloudAlpha = if (weatherCode == 0) 0.72f else 0.9f
        for (i in 0 until cloudCount) {
            val cl = clouds[i]
            val x0 = cl.x.roundToInt()
            val y0 = cl.y
            for (r in PIXEL_CLOUD_SPRITE.indices) {
                val row = PIXEL_CLOUD_SPRITE[r]
                for (c in row.indices) {
                    val ch = row[c]
                    if (ch == '.') continue
                    val col = when (ch) {
                        'W' -> pal.cloudW
                        'L' -> pal.cloudL
                        else -> pal.cloudD
                    }
                    drawRect(
                        color = col.copy(alpha = cloudAlpha),
                        topLeft = Offset((x0 + c * cl.scale) * sx, (y0 + r * cl.scale) * sy),
                        size = Size(cl.scale * sx, cl.scale * sy)
                    )
                }
            }
        }

        // 雾霾横条
        if (weatherCode == 45 || weatherCode == 48) {
            for (i in 0 until 6) {
                val fy = (gridH * 0.25f + i * 16f).roundToInt()
                val fx = (((elapsedSec * (8f + i * 2f)) % (gridW + 60f)) - 60f).roundToInt()
                drawRect(
                    color = Color(0x47BFC8DE),
                    topLeft = Offset(fx * sx, fy * sy),
                    size = Size(46f * sx, 2f * sy)
                )
            }
        }

        if (!animateMotion) return@Canvas

        // 降水与闪电粒子
        val meta = WeatherUtils.getWeatherMeta(weatherCode, if (lightPhase != LightPhase.NIGHT) 1 else 0)
        if (meta.precipKind == PrecipKind.SNOW) {
            for (i in drops.indices) {
                val d = drops[i]
                val px = d.x.roundToInt()
                val py = d.y.roundToInt()
                drawRect(
                    color = Color(0xE0F4F1DE),
                    topLeft = Offset(px * sx, py * sy),
                    size = Size(sx, sy)
                )
                if (i % 4 == 0) {
                    drawRect(
                        color = Color(0xE0F4F1DE),
                        topLeft = Offset((px - 1) * sx, py * sy),
                        size = Size(sx, sy)
                    )
                    drawRect(
                        color = Color(0xE0F4F1DE),
                        topLeft = Offset((px + 1) * sx, py * sy),
                        size = Size(sx, sy)
                    )
                }
            }
        } else if (meta.precipKind != PrecipKind.NONE) {
            val dropColor = if (meta.precipKind == PrecipKind.THUNDER) {
                Color(0xD1A77BD6)
            } else {
                Color(0xD17EB0F2)
            }
            for (d in drops) {
                val px = d.x.roundToInt()
                val py = d.y.roundToInt()
                for (s in 0 until d.len) {
                    drawRect(
                        color = dropColor,
                        topLeft = Offset((px + (s shr 1)) * sx, (py + s) * sy),
                        size = Size(sx, sy)
                    )
                }
            }
            if (meta.precipKind == PrecipKind.THUNDER && lightningFlash > 0f) {
                drawRect(
                    color = Color(0x38F2C14E),
                    topLeft = Offset.Zero,
                    size = size
                )
            }
        }
    }
}
