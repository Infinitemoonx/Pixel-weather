package com.pixel.meteo.ui.map

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pixel.meteo.core.designsystem.PixelButton
import com.pixel.meteo.core.designsystem.PixelCard
import com.pixel.meteo.core.designsystem.PixelColors
import com.pixel.meteo.core.designsystem.PixelInsetBox
import com.pixel.meteo.core.designsystem.PixelStatusPill
import com.pixel.meteo.core.designsystem.PixelToastBanner
import com.pixel.meteo.core.designsystem.PressStartFont
import com.pixel.meteo.core.designsystem.ZpixFont
import com.pixel.meteo.core.format.WeatherFormatter
import com.pixel.meteo.core.pixel.MiniLightPhaseIcon
import com.pixel.meteo.core.pixel.PixelIcon
import com.pixel.meteo.data.city.BuiltinCities
import com.pixel.meteo.domain.calc.WeatherUtils
import com.pixel.meteo.domain.model.DailyForecastItem
import com.pixel.meteo.domain.model.HourlySlice
import com.pixel.meteo.domain.model.LightPhase
import com.pixel.meteo.domain.model.MapLayerType
import com.pixel.meteo.domain.model.MapTileSource
import com.pixel.meteo.domain.model.PrecipKind
import com.pixel.meteo.domain.model.TempUnit
import com.pixel.meteo.domain.model.TimeFormat
import com.pixel.meteo.domain.model.WindUnit
import com.pixel.meteo.ui.AppScreen
import com.pixel.meteo.ui.MainUiState
import com.pixel.meteo.ui.MainViewModel
import kotlinx.coroutines.delay
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.roundToInt

@Composable
fun MapScreen(
    uiState: MainUiState,
    viewModel: MainViewModel
) {
    val density = LocalDensity.current
    val baseTilePx = with(density) { 256.dp.toPx().toDouble() }
    var viewSize by remember { mutableStateOf(IntSize.Zero) }

    val slices = uiState.snapshot?.hourlySlices.orEmpty()
    val activeSlice = slices.getOrNull(uiState.selectedHourIdx.coerceIn(0, (slices.size - 1).coerceAtLeast(0)))
    val activeMeta = activeSlice?.let { WeatherUtils.getWeatherMeta(it.weatherCode, it.isDay) }
    val activePhase = activeSlice?.lightPhase ?: if (activeSlice?.isDay == 0) LightPhase.NIGHT else LightPhase.DAY
    val isOvercast = activeSlice?.isOvercast ?: false

    val latestLat by rememberUpdatedState(uiState.mapCenterLat)
    val latestLon by rememberUpdatedState(uiState.mapCenterLon)
    val latestZoom by rememberUpdatedState(uiState.mapZoom)

    LaunchedEffect(
        uiState.mapCenterLat,
        uiState.mapCenterLon,
        uiState.mapZoom,
        viewSize,
        uiState.mapLayers.temp,
        uiState.mapLayers.wind,
        uiState.selectedHourIdx,
        uiState.settings.dataSource
    ) {
        if (viewSize.width > 0 && viewSize.height > 0) {
            val bounds = WebMercatorProjection.visibleBounds(
                centerLat = uiState.mapCenterLat,
                centerLon = uiState.mapCenterLon,
                zoom = uiState.mapZoom,
                viewW = viewSize.width.toDouble(),
                viewH = viewSize.height.toDouble(),
                baseTilePx = baseTilePx
            )
            viewModel.onMapCameraIdle(bounds)
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF101624))
            .onSizeChanged { viewSize = it }
    ) {
        // 1) Web Mercator 栅格瓦片底图 + 手势交互
        MapTileCanvas(
            tileManager = viewModel.tileManager,
            tileSource = uiState.settings.mapTileSource,
            centerLat = uiState.mapCenterLat,
            centerLon = uiState.mapCenterLon,
            zoom = uiState.mapZoom,
            baseTilePx = baseTilePx,
            lightPhase = activePhase,
            isOvercast = isOvercast,
            lightEnabled = uiState.mapLayers.light,
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(baseTilePx) {
                    detectTransformGestures { _, pan, zoomChange, _ ->
                        val curZoom = latestZoom
                        val nextZoom = if (zoomChange != 1f) {
                            (curZoom + ln(zoomChange.toDouble()) / ln(2.0)).coerceIn(2.0, 14.0)
                        } else {
                            curZoom
                        }
                        val ws = WebMercatorProjection.worldSize(nextZoom, baseTilePx)
                        val cx = WebMercatorProjection.lonToWorldX(latestLon, ws) - pan.x
                        val cy = (WebMercatorProjection.latToWorldY(latestLat, ws) - pan.y).coerceIn(0.0, ws)
                        viewModel.onMapCameraMoved(
                            lat = WebMercatorProjection.worldYToLat(cy, ws),
                            lon = WebMercatorProjection.worldXToLon(cx, ws),
                            zoom = nextZoom
                        )
                    }
                }
                .pointerInput(viewSize, baseTilePx) {
                    detectTapGestures(
                        onDoubleTap = { offset ->
                            if (viewSize.width > 0 && viewSize.height > 0) {
                                val geo = WebMercatorProjection.screenToLatLon(
                                    sx = offset.x.toDouble(),
                                    sy = offset.y.toDouble(),
                                    centerLat = latestLat,
                                    centerLon = latestLon,
                                    zoom = latestZoom,
                                    viewW = viewSize.width.toDouble(),
                                    viewH = viewSize.height.toDouble(),
                                    baseTilePx = baseTilePx
                                )
                                viewModel.onMapCameraMoved(geo.lat, geo.lon, latestZoom + 1.0)
                            }
                        },
                        onTap = { offset ->
                            if (viewSize.width > 0 && viewSize.height > 0) {
                                val geo = WebMercatorProjection.screenToLatLon(
                                    sx = offset.x.toDouble(),
                                    sy = offset.y.toDouble(),
                                    centerLat = latestLat,
                                    centerLon = latestLon,
                                    zoom = latestZoom,
                                    viewW = viewSize.width.toDouble(),
                                    viewH = viewSize.height.toDouble(),
                                    baseTilePx = baseTilePx
                                )
                                viewModel.onMapTap(geo.lat, geo.lon)
                            }
                        }
                    )
                }
        )

        // 2) 晨昏线光照 + 风场粒子 + 降水粒子特效层
        MapWeatherFxLayer(
            centerLat = uiState.mapCenterLat,
            centerLon = uiState.mapCenterLon,
            zoom = uiState.mapZoom,
            baseTilePx = baseTilePx,
            targetLat = uiState.currentLocation.lat,
            targetLon = uiState.currentLocation.lon,
            layers = uiState.mapLayers,
            activeUtcMs = activeSlice?.utcMs ?: System.currentTimeMillis(),
            daylight = activeSlice?.daylight ?: 1.0,
            isOvercast = isOvercast,
            windSpeed = activeSlice?.windSpeed ?: 12.0,
            windDirDeg = activeSlice?.windDir ?: 45.0,
            precipKind = activeMeta?.precipKind ?: PrecipKind.NONE,
            precipIntensity = activeSlice?.let { max(it.precip, max(it.rain, it.snowfall)) } ?: 0.0,
            windGrid = uiState.activeWindGrid,
            fpsMode = uiState.settings.fpsMode,
            active = uiState.currentScreen == AppScreen.MAP
        )

        // 3) 视野内城市温度标牌 & 当前选点像素图钉
        if (viewSize.width > 0 && viewSize.height > 0) {
            if (uiState.mapLayers.temp) {
                val bounds = WebMercatorProjection.visibleBounds(
                    uiState.mapCenterLat, uiState.mapCenterLon, uiState.mapZoom,
                    viewSize.width.toDouble(), viewSize.height.toDouble(), baseTilePx
                )
                BuiltinCities.MAJOR_CITIES.forEach { city ->
                    if (!bounds.contains(city.lat, city.lon)) return@forEach
                    if (abs(city.lat - uiState.currentLocation.lat) < 0.35 &&
                        abs(city.lon - uiState.currentLocation.lon) < 0.35
                    ) {
                        return@forEach
                    }
                    val badge = uiState.cityTempBadges[city.name] ?: return@forEach
                    val pt = WebMercatorProjection.latLonToScreen(
                        city.lat, city.lon,
                        uiState.mapCenterLat, uiState.mapCenterLon, uiState.mapZoom,
                        viewSize.width.toDouble(), viewSize.height.toDouble(), baseTilePx
                    )
                    if (pt.x in -60f..(viewSize.width + 60f) && pt.y in -40f..(viewSize.height + 40f)) {
                        CityTempBadgeMarker(
                            name = city.name,
                            tempText = WeatherFormatter.formatTemp(badge.tempC, uiState.settings.tempUnit, 0, false),
                            tempColor = Color(WeatherUtils.getTempColorInt(badge.tempC)),
                            xPx = pt.x.roundToInt(),
                            yPx = pt.y.roundToInt(),
                            onClick = { viewModel.selectMapCityBadge(city) }
                        )
                    }
                }
            }

            val pinPt = WebMercatorProjection.latLonToScreen(
                uiState.currentLocation.lat, uiState.currentLocation.lon,
                uiState.mapCenterLat, uiState.mapCenterLon, uiState.mapZoom,
                viewSize.width.toDouble(), viewSize.height.toDouble(), baseTilePx
            )
            val pinTempText = if (uiState.mapLayers.temp && activeSlice != null) {
                WeatherFormatter.formatTemp(activeSlice.temp, uiState.settings.tempUnit, 0, true)
            } else {
                null
            }
            PixelLocationPinOverlay(
                xPx = pinPt.x.roundToInt(),
                yPx = pinPt.y.roundToInt(),
                tempText = pinTempText
            )
        }

        // 4) 顶部悬浮 HUD & 底部 RPG 面板
        Column(
            modifier = Modifier
                .fillMaxSize()
                .safeDrawingPadding()
                .padding(12.dp),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            MapTopHud(
                uiState = uiState,
                viewModel = viewModel,
                activeSlice = activeSlice,
                activeMetaLabel = activeMeta?.label ?: "晴朗",
                activePrecipKind = activeMeta?.precipKind ?: PrecipKind.NONE,
                activePhase = activePhase
            )

            MapBottomRpgDock(
                uiState = uiState,
                activeSlice = activeSlice,
                viewModel = viewModel
            )
        }

        val toast = uiState.toastMessage
        if (!toast.isNullOrEmpty()) {
            PixelToastBanner(
                message = toast,
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .safeDrawingPadding()
                    .padding(top = 68.dp)
            )
        }
    }
}

@Composable
private fun MapTileCanvas(
    tileManager: MapTileManager,
    tileSource: MapTileSource,
    centerLat: Double,
    centerLon: Double,
    zoom: Double,
    baseTilePx: Double,
    lightPhase: LightPhase,
    isOvercast: Boolean,
    lightEnabled: Boolean,
    modifier: Modifier = Modifier
) {
    val tileRevision by tileManager.tileRevision.collectAsStateWithLifecycle()
    val cfg = BuiltinCities.MAP_TILE_CONFIGS[tileSource]
        ?: BuiltinCities.MAP_TILE_CONFIGS.getValue(MapTileSource.AMAP)

    val colorFilter = remember(lightPhase, isOvercast, lightEnabled) {
        val brightness = when {
            !lightEnabled -> 0.78f
            lightPhase == LightPhase.NIGHT -> 0.42f
            lightPhase == LightPhase.DUSK -> 0.68f
            lightPhase == LightPhase.DAWN -> 0.78f
            isOvercast -> 0.80f
            else -> 0.92f
        }
        val m = ColorMatrix().apply {
            setToScale(brightness, brightness, if (lightPhase == LightPhase.NIGHT && lightEnabled) brightness * 1.12f else brightness, 1f)
        }
        ColorFilter.colorMatrix(m)
    }

    Canvas(modifier = modifier) {
        val rev = tileRevision
        if (rev < 0L) return@Canvas

        val tileZ = (floor(zoom).toInt() + cfg.zoomOffset).coerceIn(1, cfg.maxNativeZoom)
        val numTiles = 1 shl tileZ
        val tileWorldSize = baseTilePx * (1 shl tileZ)
        val scaleToScreen = 2.0.pow(zoom - tileZ)
        val renderedTilePx = baseTilePx * scaleToScreen

        val worldSizeAtZ = WebMercatorProjection.worldSize(zoom, baseTilePx)
        val centerWx = WebMercatorProjection.lonToWorldX(centerLon, worldSizeAtZ)
        val centerWy = WebMercatorProjection.latToWorldY(centerLat, worldSizeAtZ)
        val topLeftWx = centerWx - size.width * 0.5
        val topLeftWy = centerWy - size.height * 0.5

        val minTx = floor(topLeftWx / renderedTilePx).toInt()
        val maxTx = floor((topLeftWx + size.width) / renderedTilePx).toInt()
        val minTy = floor(topLeftWy / renderedTilePx).toInt().coerceAtLeast(0)
        val maxTy = floor((topLeftWy + size.height) / renderedTilePx).toInt().coerceAtMost(numTiles - 1)

        if (tileWorldSize <= 0.0) return@Canvas

        for (ty in minTy..maxTy) {
            for (tx in minTx..maxTx) {
                val wrappedTx = ((tx % numTiles) + numTiles) % numTiles
                val bmp = tileManager.getOrRequestTile(tileSource, tileZ, wrappedTx, ty)
                val dx = (tx * renderedTilePx - topLeftWx).roundToInt()
                val dy = (ty * renderedTilePx - topLeftWy).roundToInt()
                val dw = ((tx + 1) * renderedTilePx - topLeftWx).roundToInt() - dx
                val dh = ((ty + 1) * renderedTilePx - topLeftWy).roundToInt() - dy

                if (bmp != null) {
                    drawImage(
                        image = bmp,
                        dstOffset = IntOffset(dx, dy),
                        dstSize = IntSize(dw.coerceAtLeast(1), dh.coerceAtLeast(1)),
                        filterQuality = FilterQuality.None,
                        colorFilter = colorFilter
                    )
                } else {
                    drawRect(
                        color = Color(0xFF131A2D),
                        topLeft = Offset(dx.toFloat(), dy.toFloat()),
                        size = androidx.compose.ui.geometry.Size(dw.toFloat(), dh.toFloat())
                    )
                }
            }
        }
    }
}

@Composable
private fun CityTempBadgeMarker(
    name: String,
    tempText: String,
    tempColor: Color,
    xPx: Int,
    yPx: Int,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .offset { IntOffset(xPx - 44, yPx - 16) }
            .background(PixelColors.BgPanel, RectangleShape)
            .border(2.dp, PixelColors.BevelLight, RectangleShape)
            .clickable(onClick = onClick)
            .padding(horizontal = 6.dp, vertical = 3.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(name, fontFamily = ZpixFont, fontSize = 10.sp, color = PixelColors.TextMuted)
        Text(tempText, fontFamily = ZpixFont, fontSize = 11.sp, fontWeight = FontWeight.Bold, color = tempColor)
    }
}

@Composable
private fun PixelLocationPinOverlay(
    xPx: Int,
    yPx: Int,
    tempText: String?
) {
    val inf = rememberInfiniteTransition(label = "pinBounce")
    val dy by inf.animateFloat(
        initialValue = 0f,
        targetValue = -4f,
        animationSpec = infiniteRepeatable(tween(600), RepeatMode.Reverse),
        label = "pinDy"
    )
    Column(
        modifier = Modifier.offset {
            IntOffset(xPx - 24, (yPx - if (tempText != null) 54 else 30 + dy.roundToInt()))
        },
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        if (tempText != null) {
            Box(
                modifier = Modifier
                    .background(PixelColors.BgPanel, RectangleShape)
                    .border(2.dp, PixelColors.AccentGold, RectangleShape)
                    .padding(horizontal = 6.dp, vertical = 2.dp)
            ) {
                Text(tempText, fontFamily = ZpixFont, fontSize = 10.sp, color = PixelColors.AccentGold)
            }
        }
        PixelIcon("pin", 24.dp)
    }
}

@Composable
private fun MapTopHud(
    uiState: MainUiState,
    viewModel: MainViewModel,
    activeSlice: HourlySlice?,
    activeMetaLabel: String,
    activePrecipKind: PrecipKind,
    activePhase: LightPhase
) {
    val focusRequester = remember { FocusRequester() }
    LaunchedEffect(uiState.mapSearchExpanded) {
        if (uiState.mapSearchExpanded) {
            delay(60L)
            runCatching { focusRequester.requestFocus() }
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        // 顶部搜索与主控条
        PixelCard(contentPadding = PaddingValues(6.dp), shadowOffset = 4.dp) {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    PixelButton(
                        onClick = { viewModel.navigateTo(AppScreen.HOME) },
                        compact = true,
                        leadingIcon = { PixelIcon("home-icon", 13.dp) },
                        text = "主页"
                    )
                    PixelButton(
                        onClick = { viewModel.toggleMapSearch() },
                        compact = true,
                        active = uiState.mapSearchExpanded,
                        leadingIcon = { PixelIcon("search", 13.dp) },
                        text = "搜索"
                    )
                    Spacer(modifier = Modifier.weight(1f))
                    PixelButton(
                        onClick = { viewModel.resetMapToDefault() },
                        compact = true,
                        text = "回默认"
                    )
                    PixelButton(
                        onClick = { viewModel.navigateTo(AppScreen.SETTINGS) },
                        compact = true,
                        leadingIcon = { PixelIcon("settings", 12.dp) }
                    )
                }

                AnimatedVisibility(visible = uiState.mapSearchExpanded) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            PixelInsetBox(
                                modifier = Modifier.weight(1f),
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp)
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    PixelIcon("search", 13.dp)
                                    Box(modifier = Modifier.weight(1f)) {
                                        if (uiState.mapSearchQuery.isEmpty()) {
                                            Text(
                                                text = "搜索全球城市...",
                                                fontFamily = ZpixFont,
                                                fontSize = 11.sp,
                                                color = PixelColors.TextDim,
                                                maxLines = 1
                                            )
                                        }
                                        BasicTextField(
                                            value = uiState.mapSearchQuery,
                                            onValueChange = { viewModel.onMapSearchQueryChange(it) },
                                            singleLine = true,
                                            textStyle = TextStyle(fontFamily = ZpixFont, fontSize = 11.sp, color = PixelColors.TextMain),
                                            cursorBrush = SolidColor(PixelColors.AccentGold),
                                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                                            keyboardActions = KeyboardActions(onSearch = { viewModel.submitMapSearch() }),
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .focusRequester(focusRequester)
                                        )
                                    }
                                }
                            }
                            PixelButton(
                                onClick = { viewModel.submitMapSearch() },
                                compact = true,
                                text = "搜索"
                            )
                            PixelButton(
                                onClick = { viewModel.closeMapSearch() },
                                compact = true,
                                text = "收起"
                            )
                        }

                        if (uiState.mapSearchResults.isNotEmpty()) {
                            PixelInsetBox(modifier = Modifier.fillMaxWidth(), contentPadding = PaddingValues(4.dp)) {
                                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    uiState.mapSearchResults.forEach { item ->
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clickable { viewModel.selectMapSearchResult(item) }
                                                .padding(horizontal = 8.dp, vertical = 5.dp),
                                            horizontalArrangement = Arrangement.SpaceBetween
                                        ) {
                                            Text(item.name, fontFamily = ZpixFont, fontSize = 11.sp, color = PixelColors.TextMain)
                                            Text(
                                                listOf(item.admin1, item.country).filter { it.isNotEmpty() }.joinToString(" · "),
                                                fontFamily = ZpixFont,
                                                fontSize = 10.sp,
                                                color = PixelColors.TextMuted
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // 图层开关 + 缩放按钮
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.Top
        ) {
            Row(
                modifier = Modifier
                    .weight(1f)
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                LayerToggleChip("温度", uiState.mapLayers.temp) { viewModel.toggleMapLayer(MapLayerType.TEMP) }
                LayerToggleChip("风场", uiState.mapLayers.wind) { viewModel.toggleMapLayer(MapLayerType.WIND) }
                LayerToggleChip("降水", uiState.mapLayers.precip) { viewModel.toggleMapLayer(MapLayerType.PRECIP) }
                LayerToggleChip("光照", uiState.mapLayers.light) { viewModel.toggleMapLayer(MapLayerType.LIGHT) }
            }
            Spacer(modifier = Modifier.width(6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                PixelButton(onClick = { viewModel.zoomMapBy(1.0) }, compact = true, text = "+")
                PixelButton(onClick = { viewModel.zoomMapBy(-1.0) }, compact = true, text = "-")
            }
        }

        // 状态与风速/降水/光照图例条
        PixelCard(contentPadding = PaddingValues(horizontal = 8.dp, vertical = 5.dp), shadowOffset = 3.dp) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                val windKmh = activeSlice?.windSpeed ?: 0.0
                Text(
                    text = "风速: ${WeatherFormatter.formatWindSpeed(windKmh, uiState.settings.windUnit)}",
                    fontFamily = ZpixFont,
                    fontSize = 10.sp,
                    color = Color(WeatherUtils.getWindColorInt(windKmh, false))
                )

                val precipText = if (activePrecipKind == PrecipKind.NONE && (activeSlice?.precip ?: 0.0) <= 0.0) {
                    "降水: 无 0.0mm"
                } else {
                    String.format(java.util.Locale.US, "降水: %s %.1fmm", activeMetaLabel, activeSlice?.precip ?: 0.0)
                }
                Text(
                    text = precipText,
                    fontFamily = ZpixFont,
                    fontSize = 10.sp,
                    color = if (activePrecipKind == PrecipKind.NONE) PixelColors.AccentCyan else PixelColors.AccentGold
                )

                val lightMeta = WeatherUtils.getLightPhaseMeta(activePhase)
                Row(
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    MiniLightPhaseIcon(activePhase, 10.dp)
                    Text(
                        text = if (uiState.mapLayers.light) lightMeta.label else "光照关",
                        fontFamily = ZpixFont,
                        fontSize = 10.sp,
                        color = if (uiState.mapLayers.light) Color(lightMeta.colorInt) else PixelColors.TextDim
                    )
                }
            }
        }
    }
}

@Composable
private fun LayerToggleChip(
    label: String,
    active: Boolean,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .background(if (active) PixelColors.ActiveBg else PixelColors.BgPanelAlt, RectangleShape)
            .border(2.dp, if (active) PixelColors.AccentCyan else PixelColors.BevelLight, RectangleShape)
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 5.dp),
        horizontalArrangement = Arrangement.spacedBy(5.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(8.dp)
                .background(if (active) PixelColors.AccentGreen else PixelColors.TextDim, RectangleShape)
                .border(1.dp, PixelColors.BorderOutline, RectangleShape)
        )
        Text(
            text = label,
            fontFamily = ZpixFont,
            fontSize = 10.sp,
            color = if (active) PixelColors.AccentGold else PixelColors.TextMain
        )
    }
}

@Composable
private fun MapBottomRpgDock(
    uiState: MainUiState,
    activeSlice: HourlySlice?,
    viewModel: MainViewModel
) {
    val slices = uiState.snapshot?.hourlySlices.orEmpty()
    val daily = uiState.snapshot?.daily.orEmpty()

    PixelCard(
        modifier = Modifier
            .fillMaxWidth()
            .widthIn(max = 760.dp),
        contentPadding = PaddingValues(0.dp)
    ) {
        // 标题栏
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(Color(0xFF161C2C))
                .padding(horizontal = 10.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                modifier = Modifier.weight(1f),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("▸", fontFamily = ZpixFont, fontSize = 12.sp, color = PixelColors.AccentGold)
                Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
                    Text(
                        text = uiState.currentLocation.name,
                        fontFamily = ZpixFont,
                        fontSize = 12.sp,
                        color = PixelColors.TextMain,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = WeatherUtils.formatCoords(uiState.currentLocation.lat, uiState.currentLocation.lon),
                        fontFamily = ZpixFont,
                        fontSize = 9.sp,
                        color = PixelColors.TextDim
                    )
                }
            }

            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                PixelStatusPill(text = uiState.statusText, tone = uiState.statusTone)
                if (activeSlice != null && !activeSlice.isLive) {
                    PixelButton(onClick = { viewModel.selectHourIdx(0) }, compact = true, text = "回实时")
                }
                PixelButton(
                    onClick = { viewModel.toggleMapDockExpanded() },
                    compact = true,
                    text = if (uiState.mapDockExpanded) "收起" else "展开"
                )
            }
        }

        if (uiState.mapDockExpanded && activeSlice != null) {
            Column(
                modifier = Modifier.padding(10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                // 实况与选中小时详情行
                val meta = WeatherUtils.getWeatherMeta(activeSlice.weatherCode, activeSlice.isDay)
                val bft = WeatherUtils.getWindBeaufortLevel(activeSlice.windSpeed)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        PixelIcon(meta.icon, 40.dp)
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = WeatherFormatter.formatTemp(activeSlice.temp, uiState.settings.tempUnit, 1, true),
                                fontFamily = PressStartFont,
                                fontSize = 18.sp,
                                color = Color(WeatherUtils.getTempColorInt(activeSlice.temp))
                            )
                            Text(
                                text = "${meta.label} · ${WeatherFormatter.formatSliceLabel(activeSlice, uiState.settings.timeFormat)}",
                                fontFamily = ZpixFont,
                                fontSize = 10.sp,
                                color = PixelColors.AccentGold
                            )
                        }
                    }

                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = "体感 ${WeatherFormatter.formatTemp(activeSlice.apparent, uiState.settings.tempUnit, 0, true)} · 湿度 ${activeSlice.humidity.roundToInt()}%",
                                fontFamily = ZpixFont,
                                fontSize = 10.sp,
                                color = PixelColors.TextMuted
                            )
                            Text(
                                text = "${WeatherUtils.getWindDirectionText(activeSlice.windDir)} · ${WeatherFormatter.formatWindSpeed(activeSlice.windSpeed, uiState.settings.windUnit)} (${bft}级)",
                                fontFamily = ZpixFont,
                                fontSize = 10.sp,
                                color = PixelColors.TextMain
                            )
                        }
                        PixelIcon("wind-vane", 16.dp, rotationDegrees = activeSlice.windDir.toFloat())
                    }
                }

                // 24小时互动时间轴
                if (slices.isNotEmpty()) {
                    PixelInsetBox(modifier = Modifier.fillMaxWidth(), contentPadding = PaddingValues(8.dp)) {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            val minT = slices.minOf { it.temp }
                            val maxT = slices.maxOf { it.temp }
                            val span = max(1.0, maxT - minT)

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                PixelButton(
                                    onClick = { viewModel.toggleTimelinePlay() },
                                    compact = true,
                                    active = uiState.isPlayingTimeline,
                                    text = if (uiState.isPlayingTimeline) "❚❚" else "▶"
                                )
                                Row(
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(34.dp),
                                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                                    verticalAlignment = Alignment.Bottom
                                ) {
                                    slices.forEachIndexed { idx, s ->
                                        val selected = idx == uiState.selectedHourIdx
                                        val frac = (0.18f + ((s.temp - minT) / span).toFloat() * 0.78f).coerceIn(0.18f, 1f)
                                        val lpColor = Color(WeatherUtils.getLightPhaseMeta(s.lightPhase).colorInt)
                                        Column(
                                            modifier = Modifier
                                                .weight(1f)
                                                .fillMaxHeight()
                                                .border(
                                                    width = if (selected) 1.dp else 0.dp,
                                                    color = if (selected) PixelColors.AccentGold else Color.Transparent,
                                                    shape = RectangleShape
                                                )
                                                .clickable { viewModel.selectHourIdx(idx) },
                                            verticalArrangement = Arrangement.Bottom
                                        ) {
                                            Box(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .weight(1f),
                                                contentAlignment = Alignment.BottomCenter
                                            ) {
                                                Box(
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .fillMaxHeight(frac)
                                                        .background(
                                                            Color(WeatherUtils.getTempColorInt(s.temp)),
                                                            RectangleShape
                                                        )
                                                )
                                            }
                                            Box(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .height(3.dp)
                                                    .background(lpColor, RectangleShape)
                                            )
                                        }
                                    }
                                }
                            }

                            if (slices.size > 1) {
                                Slider(
                                    value = uiState.selectedHourIdx.toFloat(),
                                    onValueChange = { viewModel.selectHourIdx(it.roundToInt()) },
                                    valueRange = 0f..(slices.size - 1).toFloat(),
                                    steps = (slices.size - 2).coerceAtLeast(0),
                                    colors = SliderDefaults.colors(
                                        thumbColor = PixelColors.AccentGold,
                                        activeTrackColor = PixelColors.AccentCyan,
                                        inactiveTrackColor = PixelColors.BevelDark
                                    ),
                                    modifier = Modifier.height(22.dp)
                                )
                            }
                        }
                    }
                }

                // 7 日迷你趋势卡片条
                if (daily.isNotEmpty()) {
                    MiniDailyStrip(
                        daily = daily,
                        tempUnit = uiState.settings.tempUnit
                    )
                }
            }
        }
    }
}

@Composable
private fun MiniDailyStrip(
    daily: List<DailyForecastItem>,
    tempUnit: TempUnit
) {
    val weekMin = daily.minOf { it.tempMin }
    val weekMax = daily.maxOf { it.tempMax }
    val weekSpan = max(1.0, weekMax - weekMin)

    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        itemsIndexed(daily) { idx, d ->
            val meta = WeatherUtils.getWeatherMeta(d.weatherCode, 1)
            val loStr = WeatherFormatter.formatTemp(d.tempMin, tempUnit, 0, false)
            val hiStr = WeatherFormatter.formatTemp(d.tempMax, tempUnit, 0, false)
            val leftFrac = ((d.tempMin - weekMin) / weekSpan).toFloat().coerceIn(0f, 0.88f)
            val widthFrac = (((d.tempMax - d.tempMin) / weekSpan).toFloat()).coerceIn(0.12f, 1f - leftFrac)

            Column(
                modifier = Modifier
                    .width(74.dp)
                    .background(if (idx == 0) PixelColors.ActiveBg else PixelColors.BgInset, RectangleShape)
                    .border(2.dp, if (idx == 0) PixelColors.AccentCyan else PixelColors.BevelDark, RectangleShape)
                    .padding(horizontal = 6.dp, vertical = 5.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                Text(WeatherUtils.formatDayLabel(d.date, idx), fontFamily = ZpixFont, fontSize = 10.sp, color = if (idx == 0) PixelColors.AccentGold else PixelColors.TextMain)
                PixelIcon(meta.icon, 20.dp)
                Text("$loStr/$hiStr", fontFamily = ZpixFont, fontSize = 10.sp, color = PixelColors.TextMain)
                BoxWithConstraints(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(4.dp)
                        .background(Color(0xFF0A0E18), RectangleShape)
                ) {
                    Box(
                        modifier = Modifier
                            .padding(start = maxWidth * leftFrac)
                            .width(maxWidth * widthFrac)
                            .fillMaxHeight()
                            .background(PixelColors.AccentGold, RectangleShape)
                    )
                }
            }
        }
    }
}
