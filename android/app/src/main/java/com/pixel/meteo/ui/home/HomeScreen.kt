package com.pixel.meteo.ui.home

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.scrollBy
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.zIndex
import com.pixel.meteo.core.designsystem.PixelButton
import com.pixel.meteo.core.designsystem.PixelCard
import com.pixel.meteo.core.designsystem.PixelColors
import com.pixel.meteo.core.designsystem.PixelInsetBox
import com.pixel.meteo.core.designsystem.PixelSectionHeader
import com.pixel.meteo.core.designsystem.PixelStatusPill
import com.pixel.meteo.core.designsystem.PixelToastBanner
import com.pixel.meteo.core.designsystem.PressStartFont
import com.pixel.meteo.core.designsystem.ZpixFont
import com.pixel.meteo.core.feedback.HapticStyle
import com.pixel.meteo.core.format.WeatherFormatter
import com.pixel.meteo.core.pixel.MiniLightPhaseIcon
import com.pixel.meteo.core.pixel.PixelIcon
import com.pixel.meteo.data.city.BuiltinCities
import com.pixel.meteo.domain.calc.WeatherUtils
import com.pixel.meteo.domain.model.AlertLevel
import com.pixel.meteo.domain.model.BuffKind
import com.pixel.meteo.domain.model.CachedWeatherEntry
import com.pixel.meteo.domain.model.CityLocation
import com.pixel.meteo.domain.model.DailyForecastItem
import com.pixel.meteo.domain.model.HomeModuleId
import com.pixel.meteo.domain.model.HourlySlice
import com.pixel.meteo.domain.model.LightPhase
import com.pixel.meteo.domain.model.MinutelyForecast
import com.pixel.meteo.domain.model.SavedCity
import com.pixel.meteo.domain.model.TempUnit
import com.pixel.meteo.domain.model.TimeFormat
import com.pixel.meteo.domain.model.UserSettings
import com.pixel.meteo.domain.model.WeatherAlert
import com.pixel.meteo.domain.model.WeatherExtras
import com.pixel.meteo.domain.model.WeatherSnapshot
import com.pixel.meteo.domain.model.WindUnit
import com.pixel.meteo.ui.AppScreen
import com.pixel.meteo.ui.MainUiState
import com.pixel.meteo.ui.MainViewModel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    uiState: MainUiState,
    viewModel: MainViewModel,
    onRequestGps: () -> Unit
) {
    val curSlice = uiState.snapshot?.hourlySlices?.firstOrNull()
    val lightPhase = curSlice?.lightPhase ?: if (curSlice?.isDay == 0) LightPhase.NIGHT else LightPhase.DAY
    val weatherCode = curSlice?.weatherCode ?: 0
    val windSpeed = curSlice?.windSpeed ?: 10.0

    val density = LocalDensity.current
    val spacingPx = with(density) { 12.dp.toPx() }
    val edgeThresholdPx = with(density) { 88.dp.toPx() }
    val scrollState = rememberScrollState()

    var draggingModule by remember { mutableStateOf<HomeModuleId?>(null) }
    var dragOffsetY by remember { mutableFloatStateOf(0f) }
    var dragWindowY by remember { mutableFloatStateOf(0f) }
    var viewportTopY by remember { mutableFloatStateOf(0f) }
    var viewportBottomY by remember { mutableFloatStateOf(0f) }
    var workingOrder by remember { mutableStateOf(HomeModuleId.normalizeOrder(uiState.settings.homeModuleOrder)) }
    val moduleHeights = remember { mutableStateMapOf<HomeModuleId, Int>() }
    val moduleTopWindowY = remember { mutableStateMapOf<HomeModuleId, Float>() }

    LaunchedEffect(uiState.settings.homeModuleOrder) {
        if (draggingModule == null) {
            workingOrder = HomeModuleId.normalizeOrder(uiState.settings.homeModuleOrder)
        }
    }

    LaunchedEffect(draggingModule) {
        if (draggingModule == null) return@LaunchedEffect
        while (isActive && draggingModule != null) {
            val step = when {
                dragWindowY < viewportTopY + edgeThresholdPx -> -14f
                dragWindowY > viewportBottomY - edgeThresholdPx -> 14f
                else -> 0f
            }
            if (step != 0f) {
                val consumed = scrollState.scrollBy(step)
                if (consumed != 0f) {
                    dragOffsetY += consumed
                }
            }
            delay(16L)
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        PixelSkyCanvas(
            lightPhase = lightPhase,
            weatherCode = weatherCode,
            windSpeed = windSpeed,
            fpsMode = uiState.settings.fpsMode,
            active = uiState.currentScreen == AppScreen.HOME
        )

        PullToRefreshBox(
            isRefreshing = uiState.isRefreshing,
            onRefresh = { viewModel.refreshCurrentCity() },
            modifier = Modifier
                .fillMaxSize()
                .safeDrawingPadding()
                .onGloballyPositioned { coords ->
                    val top = coords.positionInWindow().y
                    viewportTopY = top
                    viewportBottomY = top + coords.size.height
                }
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(scrollState, enabled = draggingModule == null)
                    .padding(horizontal = 14.dp, vertical = 12.dp)
                    .widthIn(max = 560.dp)
                    .align(Alignment.TopCenter),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                HomeTopBar(
                    uiState = uiState,
                    onGpsClick = onRequestGps,
                    onCityManagerClick = { viewModel.setShowCityManager(true) },
                    onMapClick = { viewModel.navigateTo(AppScreen.MAP) },
                    onSettingsClick = { viewModel.navigateTo(AppScreen.SETTINGS) }
                )

                HomeSearchAndQuickCitiesCard(
                    uiState = uiState,
                    viewModel = viewModel
                )

                HomeHeroSection(
                    uiState = uiState,
                    curSlice = curSlice,
                    isSaved = viewModel.isCurrentCitySaved(),
                    onToggleStar = { viewModel.toggleFavoriteCurrentCity() },
                    onSelectPagerCity = { idx -> viewModel.selectSavedCityAt(idx) },
                    onSwipeCity = { delta ->
                        val size = uiState.savedCities.size
                        if (size > 1) {
                            val next = (uiState.activeCityIndex + delta + size) % size
                            viewModel.selectSavedCityAt(next)
                        }
                    }
                )

                val snapshot = uiState.snapshot
                if (snapshot != null && curSlice != null) {
                    if (snapshot.extras.alerts.isNotEmpty()) {
                        HomeAlertsBanner(
                            alerts = snapshot.extras.alerts,
                            expanded = uiState.expandedAlert,
                            onToggle = { viewModel.toggleAlertExpanded() }
                        )
                    }

                    val minutely = snapshot.extras.minutely
                    if (minutely != null && minutely.hasRain && minutely.bins.isNotEmpty()) {
                        HomeMinutelyCard(minutely = minutely)
                    }

                    val hasDaily by rememberUpdatedState(snapshot.daily.isNotEmpty())
                    val visibleModules = workingOrder.filter { it != HomeModuleId.DAILY || hasDaily }

                    visibleModules.forEach { moduleId ->
                        key(moduleId) {
                            val isDragging = draggingModule == moduleId
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .zIndex(if (isDragging) 10f else 0f)
                                    .onSizeChanged { moduleHeights[moduleId] = it.height }
                                    .onGloballyPositioned { coords ->
                                        moduleTopWindowY[moduleId] = coords.positionInWindow().y
                                    }
                                    .graphicsLayer {
                                        if (isDragging) {
                                            translationY = dragOffsetY
                                            scaleX = 1.02f
                                            scaleY = 1.02f
                                            alpha = 0.94f
                                        }
                                    }
                                    .then(
                                        if (isDragging) {
                                            Modifier.border(2.dp, PixelColors.AccentGold, RectangleShape)
                                        } else {
                                            Modifier
                                        }
                                    )
                                    .pointerInput(moduleId) {
                                        detectDragGesturesAfterLongPress(
                                            onDragStart = { startOffset ->
                                                draggingModule = moduleId
                                                dragOffsetY = 0f
                                                dragWindowY = (moduleTopWindowY[moduleId] ?: 0f) + startOffset.y
                                                viewModel.haptic(HapticStyle.MEDIUM)
                                            },
                                            onDrag = { change, dragAmount ->
                                                change.consume()
                                                dragOffsetY += dragAmount.y
                                                dragWindowY += dragAmount.y

                                                var curList = workingOrder.filter { it != HomeModuleId.DAILY || hasDaily }
                                                var curIdx = curList.indexOf(moduleId)
                                                while (curIdx in curList.indices) {
                                                    if (curIdx < curList.lastIndex) {
                                                        val nextId = curList[curIdx + 1]
                                                        val nextH = (moduleHeights[nextId] ?: 0).toFloat()
                                                        if (nextH > 0f && dragOffsetY > (nextH + spacingPx) * 0.5f) {
                                                            val fromFull = workingOrder.indexOf(moduleId)
                                                            val toFull = workingOrder.indexOf(nextId)
                                                            workingOrder = HomeModuleId.moveItem(workingOrder, fromFull, toFull)
                                                            dragOffsetY -= (nextH + spacingPx)
                                                            viewModel.haptic(HapticStyle.LIGHT)
                                                            curList = workingOrder.filter { it != HomeModuleId.DAILY || hasDaily }
                                                            curIdx = curList.indexOf(moduleId)
                                                            continue
                                                        }
                                                    }
                                                    if (curIdx > 0) {
                                                        val prevId = curList[curIdx - 1]
                                                        val prevH = (moduleHeights[prevId] ?: 0).toFloat()
                                                        if (prevH > 0f && dragOffsetY < -(prevH + spacingPx) * 0.5f) {
                                                            val fromFull = workingOrder.indexOf(moduleId)
                                                            val toFull = workingOrder.indexOf(prevId)
                                                            workingOrder = HomeModuleId.moveItem(workingOrder, fromFull, toFull)
                                                            dragOffsetY += (prevH + spacingPx)
                                                            viewModel.haptic(HapticStyle.LIGHT)
                                                            curList = workingOrder.filter { it != HomeModuleId.DAILY || hasDaily }
                                                            curIdx = curList.indexOf(moduleId)
                                                            continue
                                                        }
                                                    }
                                                    break
                                                }
                                            },
                                            onDragEnd = {
                                                viewModel.updateHomeModuleOrder(workingOrder)
                                                draggingModule = null
                                                dragOffsetY = 0f
                                            },
                                            onDragCancel = {
                                                viewModel.updateHomeModuleOrder(workingOrder)
                                                draggingModule = null
                                                dragOffsetY = 0f
                                            }
                                        )
                                    }
                            ) {
                                when (moduleId) {
                                    HomeModuleId.RPG_BUFFS -> HomeRpgBuffsBar(
                                        cur = curSlice,
                                        todayDaily = snapshot.daily.firstOrNull(),
                                        extras = snapshot.extras,
                                        activeBuffId = uiState.activeBuffId,
                                        onSelectBuff = { viewModel.selectRpgBuff(it) }
                                    )

                                    HomeModuleId.HOURLY -> HomeHourlyCard(
                                        slices = snapshot.hourlySlices,
                                        tempUnit = uiState.settings.tempUnit,
                                        timeFormat = uiState.settings.timeFormat
                                    )

                                    HomeModuleId.DAILY -> HomeDailyCard(
                                        daily = snapshot.daily,
                                        curTemp = curSlice.temp,
                                        expandedIdx = uiState.expandedDailyIdx,
                                        tempUnit = uiState.settings.tempUnit,
                                        windUnit = uiState.settings.windUnit,
                                        timeFormat = uiState.settings.timeFormat,
                                        onToggleDay = { viewModel.toggleDailyExpanded(it) }
                                    )

                                    HomeModuleId.ASTRO -> HomeAstroCard(
                                        cur = curSlice,
                                        timeFormat = uiState.settings.timeFormat
                                    )

                                    HomeModuleId.METRICS -> HomeExtendedMetricsGrid(
                                        cur = curSlice,
                                        extras = snapshot.extras,
                                        settings = uiState.settings
                                    )
                                }
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))
            }
        }

        if (uiState.showCityManager) {
            CityManagerDialog(
                uiState = uiState,
                getAnyCached = { lat, lon -> viewModel.getAnyCachedSummary(lat, lon) },
                onDismiss = { viewModel.setShowCityManager(false) },
                onSelectCity = { idx -> viewModel.selectSavedCityAt(idx) },
                onRemoveCity = { idx -> viewModel.removeSavedCity(idx) },
                onSetDefault = { city ->
                    viewModel.setHomeDefaultCity(
                        CityLocation(name = city.name, lat = city.lat, lon = city.lon, geo = city.geo)
                    )
                },
                onGpsLocate = {
                    viewModel.setShowCityManager(false)
                    onRequestGps()
                }
            )
        }

        val toast = uiState.toastMessage
        if (!toast.isNullOrEmpty()) {
            PixelToastBanner(
                message = toast,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .safeDrawingPadding()
                    .padding(bottom = 18.dp, start = 16.dp, end = 16.dp)
            )
        }
    }
}

@Composable
private fun HomeTopBar(
    uiState: MainUiState,
    onGpsClick: () -> Unit,
    onCityManagerClick: () -> Unit,
    onMapClick: () -> Unit,
    onSettingsClick: () -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .weight(1f)
                .padding(end = 6.dp)
        ) {
            Text(
                text = "像素天气",
                fontFamily = ZpixFont,
                fontSize = 15.sp,
                color = PixelColors.AccentGold,
                maxLines = 1
            )
            PixelStatusPill(
                text = uiState.statusText,
                tone = uiState.statusTone
            )
        }

        Row(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            PixelButton(
                onClick = onGpsClick,
                compact = true,
                leadingIcon = { PixelIcon("gps", 13.dp) }
            )
            PixelButton(
                onClick = onCityManagerClick,
                compact = true,
                leadingIcon = { PixelIcon("cities", 13.dp) },
                text = uiState.savedCities.size.toString()
            )
            PixelButton(
                onClick = onMapClick,
                compact = true,
                leadingIcon = { PixelIcon("map-icon", 13.dp) },
                text = "地图"
            )
            PixelButton(
                onClick = onSettingsClick,
                compact = true,
                leadingIcon = { PixelIcon("settings", 13.dp) }
            )
        }
    }
}

@Composable
private fun HomeSearchAndQuickCitiesCard(
    uiState: MainUiState,
    viewModel: MainViewModel
) {
    val focusRequester = remember { FocusRequester() }
    LaunchedEffect(uiState.homeSearchExpanded) {
        if (uiState.homeSearchExpanded) {
            delay(60L)
            runCatching { focusRequester.requestFocus() }
        }
    }

    PixelCard(contentPadding = PaddingValues(10.dp)) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            AnimatedVisibility(visible = uiState.homeSearchExpanded) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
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
                                PixelIcon("search", 14.dp)
                                Box(modifier = Modifier.weight(1f)) {
                                    if (uiState.homeSearchQuery.isEmpty()) {
                                        Text(
                                            text = "搜索城市 / 拼音 (如 北京 / hangzhou)",
                                            fontFamily = ZpixFont,
                                            fontSize = 11.sp,
                                            color = PixelColors.TextDim,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    BasicTextField(
                                        value = uiState.homeSearchQuery,
                                        onValueChange = { viewModel.onHomeSearchQueryChange(it) },
                                        singleLine = true,
                                        textStyle = TextStyle(
                                            fontFamily = ZpixFont,
                                            fontSize = 12.sp,
                                            color = PixelColors.TextMain
                                        ),
                                        cursorBrush = SolidColor(PixelColors.AccentGold),
                                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                                        keyboardActions = KeyboardActions(onSearch = { viewModel.submitHomeSearch() }),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .focusRequester(focusRequester)
                                    )
                                }
                            }
                        }
                        PixelButton(
                            onClick = { viewModel.submitHomeSearch() },
                            compact = true,
                            text = "搜索"
                        )
                        PixelButton(
                            onClick = { viewModel.closeHomeSearch() },
                            compact = true,
                            text = "收起"
                        )
                    }

                    if (uiState.homeSearchResults.isNotEmpty()) {
                        PixelInsetBox(
                            modifier = Modifier.fillMaxWidth(),
                            contentPadding = PaddingValues(4.dp)
                        ) {
                            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                uiState.homeSearchResults.forEach { item ->
                                    val sub = listOf(item.admin1, item.country).filter { it.isNotBlank() }.joinToString(" · ")
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable { viewModel.selectSearchResultOnHome(item) }
                                            .padding(horizontal = 8.dp, vertical = 6.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = item.name,
                                            fontFamily = ZpixFont,
                                            fontSize = 11.sp,
                                            color = PixelColors.TextMain
                                        )
                                        if (sub.isNotEmpty()) {
                                            Text(
                                                text = sub,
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

            // 快捷城市横向标签（收藏城市优先，附带缓存温度）
            val quickEntries = remember(uiState.savedCities, uiState.cacheVersion) {
                if (uiState.savedCities.isNotEmpty()) {
                    uiState.savedCities.mapIndexed { idx, c ->
                        Triple(idx, c.name, CityLocation(c.name, c.lat, c.lon, geo = c.geo))
                    }
                } else {
                    BuiltinCities.QUICK_CITIES.mapIndexed { idx, c -> Triple(idx, c.name, c) }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                PixelButton(
                    onClick = { viewModel.toggleHomeSearch() },
                    compact = true,
                    active = uiState.homeSearchExpanded,
                    leadingIcon = { PixelIcon("search", 13.dp) },
                    text = "搜索"
                )

                Row(
                    modifier = Modifier
                        .weight(1f)
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    quickEntries.forEach { (idx, name, loc) ->
                        val isCurrent = if (uiState.savedCities.isNotEmpty()) {
                            idx == uiState.activeCityIndex &&
                                abs(loc.lat - uiState.currentLocation.lat) < 0.12 &&
                                abs(loc.lon - uiState.currentLocation.lon) < 0.12
                        } else {
                            abs(loc.lat - uiState.currentLocation.lat) < 0.12 &&
                                abs(loc.lon - uiState.currentLocation.lon) < 0.12
                        }
                        val cached = viewModel.getAnyCachedSummary(loc.lat, loc.lon)
                        val tempStr = cached?.snapshot?.current?.temperature2m?.let {
                            WeatherFormatter.formatTemp(it, uiState.settings.tempUnit, 0, false)
                        }

                        Row(
                            modifier = Modifier
                                .background(
                                    if (isCurrent) PixelColors.ActiveBg else PixelColors.BgInset,
                                    RectangleShape
                                )
                                .border(
                                    2.dp,
                                    if (isCurrent) PixelColors.AccentCyan else PixelColors.BevelDark,
                                    RectangleShape
                                )
                                .clickable {
                                    if (uiState.savedCities.isNotEmpty()) {
                                        viewModel.selectSavedCityAt(idx)
                                    } else {
                                        viewModel.loadCoordinates(loc.lat, loc.lon, loc.name, loc.geo)
                                    }
                                }
                                .padding(horizontal = 8.dp, vertical = 5.dp),
                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            val isGpsSlot = uiState.savedCities.getOrNull(idx)?.isGps == true
                            if (isGpsSlot) {
                                PixelIcon("gps", 11.dp)
                            }
                            Text(
                                text = WeatherFormatter.shortCityName(name),
                                fontFamily = ZpixFont,
                                fontSize = 11.sp,
                                color = if (isCurrent) PixelColors.AccentGold else PixelColors.TextMuted
                            )
                            if (tempStr != null) {
                                Text(
                                    text = tempStr,
                                    fontFamily = ZpixFont,
                                    fontSize = 10.sp,
                                    color = PixelColors.AccentCyan
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun HomeHeroSection(
    uiState: MainUiState,
    curSlice: HourlySlice?,
    isSaved: Boolean,
    onToggleStar: () -> Unit,
    onSelectPagerCity: (Int) -> Unit,
    onSwipeCity: (Int) -> Unit
) {
    var dragAccum by remember { mutableFloatStateOf(0f) }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .pointerInput(uiState.savedCities.size, uiState.activeCityIndex) {
                detectHorizontalDragGestures(
                    onDragStart = { dragAccum = 0f },
                    onHorizontalDrag = { _, dragAmount -> dragAccum += dragAmount },
                    onDragEnd = {
                        if (dragAccum < -90f) {
                            onSwipeCity(1)
                        } else if (dragAccum > 90f) {
                            onSwipeCity(-1)
                        }
                        dragAccum = 0f
                    }
                )
            }
            .padding(vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        val activeSaved = uiState.savedCities.getOrNull(uiState.activeCityIndex)
        val isCurrentGps = activeSaved?.isGps == true &&
            abs(activeSaved.lat - uiState.currentLocation.lat) < 0.02 &&
            abs(activeSaved.lon - uiState.currentLocation.lon) < 0.02
        val geo = uiState.currentLocation.geo
        val heroTitle = if (geo != null && geo.district.isNotEmpty() && geo.city.isNotEmpty() && geo.district != geo.city) {
            "${geo.city} · ${geo.district}"
        } else {
            uiState.currentLocation.name
        }
        val heroStreet = if (geo != null && geo.district.isNotEmpty() && geo.city.isNotEmpty() && geo.district != geo.city) {
            geo.street.takeIf { it.isNotEmpty() && it != geo.district && it != geo.city }.orEmpty()
        } else {
            ""
        }

        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (isCurrentGps) {
                PixelIcon("gps", 14.dp)
            }
            Text(
                text = heroTitle,
                fontFamily = ZpixFont,
                fontSize = 19.sp,
                color = PixelColors.TextMain,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false)
            )
            Box(
                modifier = Modifier
                    .background(
                        if (isSaved) Color(0xD92D2616) else Color(0xB8101524),
                        RectangleShape
                    )
                    .border(
                        2.dp,
                        if (isSaved) PixelColors.AccentGold else PixelColors.BevelLight,
                        RectangleShape
                    )
                    .clickable(onClick = onToggleStar)
                    .padding(4.dp)
            ) {
                PixelIcon(if (isSaved) "star" else "star-empty", 15.dp)
            }
        }

        if (heroStreet.isNotEmpty()) {
            Text(
                text = if (isCurrentGps) "GPS · $heroStreet" else heroStreet,
                fontFamily = ZpixFont,
                fontSize = 10.sp,
                color = PixelColors.TextMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        // 多城市页码指示点
        if (uiState.savedCities.isNotEmpty()) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                uiState.savedCities.forEachIndexed { idx, city ->
                    val active = idx == uiState.activeCityIndex &&
                        abs(city.lat - uiState.currentLocation.lat) < 0.12 &&
                        abs(city.lon - uiState.currentLocation.lon) < 0.12
                    val dotColor = when {
                        active -> PixelColors.AccentGold
                        city.isGps -> Color(0x735EC2B7)
                        else -> Color(0x6B9AA8C7)
                    }
                    Box(
                        modifier = Modifier
                            .width(if (active) 16.dp else if (city.isGps) 10.dp else 8.dp)
                            .height(if (city.isGps && !active) 10.dp else 8.dp)
                            .background(dotColor, RectangleShape)
                            .border(1.dp, PixelColors.BorderOutline, RectangleShape)
                            .clickable { onSelectPagerCity(idx) }
                    )
                }
            }
        }

        if (curSlice != null) {
            val meta = WeatherUtils.getWeatherMeta(curSlice.weatherCode, curSlice.isDay)
            val tempColor = Color(WeatherUtils.getTempColorInt(curSlice.temp))

            Row(
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(vertical = 2.dp)
            ) {
                PixelIcon(meta.icon, 52.dp)
                Text(
                    text = WeatherFormatter.formatTemp(curSlice.temp, uiState.settings.tempUnit, 0, false),
                    fontFamily = PressStartFont,
                    fontSize = 38.sp,
                    color = tempColor
                )
            }

            Text(
                text = meta.label,
                fontFamily = ZpixFont,
                fontSize = 13.sp,
                color = PixelColors.AccentGold
            )

            val today = uiState.snapshot?.daily?.firstOrNull()
            if (today != null) {
                val hiStr = WeatherFormatter.formatTemp(today.tempMax, uiState.settings.tempUnit, 0, true)
                val loStr = WeatherFormatter.formatTemp(today.tempMin, uiState.settings.tempUnit, 0, true)
                Text(
                    text = "最高 $hiStr · 最低 $loStr",
                    fontFamily = ZpixFont,
                    fontSize = 12.sp,
                    color = PixelColors.TextMain
                )
            }

            val lightMeta = WeatherUtils.getLightPhaseMeta(curSlice.lightPhase)
            val srText = WeatherFormatter.formatTimeStr(curSlice.sunriseStr, uiState.settings.timeFormat)
            val ssText = WeatherFormatter.formatTimeStr(curSlice.sunsetStr, uiState.settings.timeFormat)
            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                MiniLightPhaseIcon(curSlice.lightPhase, 12.dp)
                Text(
                    text = "${lightMeta.label} · 日出 $srText / 日落 $ssText",
                    fontFamily = ZpixFont,
                    fontSize = 11.sp,
                    color = PixelColors.TextMuted
                )
            }
        } else {
            PixelIcon("cloudy", 52.dp)
            Text(
                text = "--°",
                fontFamily = PressStartFont,
                fontSize = 36.sp,
                color = PixelColors.AccentGold
            )
            Text(
                text = if (uiState.isLoading) "正在拉取气象实况..." else "暂无数据，下拉刷新重试",
                fontFamily = ZpixFont,
                fontSize = 12.sp,
                color = PixelColors.TextMuted
            )
        }
    }
}

@Composable
private fun HomeAlertsBanner(
    alerts: List<WeatherAlert>,
    expanded: Boolean,
    onToggle: () -> Unit
) {
    val first = alerts.first()
    val (bg, border) = when (first.level) {
        AlertLevel.RED -> Color(0xE0422026) to PixelColors.AccentCoral
        AlertLevel.ORANGE -> Color(0xE6422816) to PixelColors.AccentOrange
        AlertLevel.BLUE -> Color(0xE6182A46) to PixelColors.AccentBlue
        AlertLevel.YELLOW -> Color(0xE63A3216) to PixelColors.AccentGold
    }
    val titleText = if (alerts.size > 1) "${first.title} (+${alerts.size - 1})" else first.title

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(bg, RectangleShape)
            .border(2.dp, border, RectangleShape)
            .clickable(onClick = onToggle)
            .padding(horizontal = 12.dp, vertical = 9.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.weight(1f)
            ) {
                PixelIcon("alert", 16.dp)
                Text(
                    text = titleText,
                    fontFamily = ZpixFont,
                    fontSize = 11.sp,
                    color = Color(0xFFFFF3D6)
                )
            }
            Text(
                text = if (expanded) "收起 ▲" else "详情 ▼",
                fontFamily = ZpixFont,
                fontSize = 10.sp,
                color = PixelColors.TextMuted
            )
        }

        if (expanded) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, Color(0x47F4F1DE), RectangleShape)
                    .padding(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                alerts.forEach { a ->
                    Text(
                        text = "▸ ${a.title}${if (a.time.isNotEmpty()) " (${a.time})" else ""}\n${a.detail}",
                        fontFamily = ZpixFont,
                        fontSize = 10.sp,
                        color = PixelColors.TextMain,
                        lineHeight = 15.sp
                    )
                }
            }
        }
    }
}

@Composable
private fun HomeMinutelyCard(minutely: MinutelyForecast) {
    PixelCard(contentPadding = PaddingValues(12.dp)) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            PixelSectionHeader(title = "▸ 未来 2 小时短临降水")
            Text(
                text = minutely.summary,
                fontFamily = ZpixFont,
                fontSize = 11.sp,
                color = PixelColors.TextMain
            )
            val maxMm = max(1.5, minutely.bins.maxOfOrNull { it.precipMm } ?: 1.5)
            PixelInsetBox(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(68.dp),
                contentPadding = PaddingValues(horizontal = 6.dp, vertical = 6.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxSize(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.Bottom
                ) {
                    minutely.bins.forEach { bin ->
                        val ratio = ((bin.precipMm / maxMm).toFloat()).coerceIn(0.08f, 1f)
                        val isHeavy = bin.precipMm >= 1.5
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight(),
                            verticalArrangement = Arrangement.Bottom,
                            horizontalAlignment = Alignment.CenterHorizontally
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
                                        .fillMaxHeight(ratio)
                                        .background(
                                            if (isHeavy) PixelColors.AccentViolet else PixelColors.AccentBlue,
                                            RectangleShape
                                        )
                                        .border(
                                            1.dp,
                                            if (isHeavy) Color(0xFFDFD0F7) else Color(0xFF9EC3F5),
                                            RectangleShape
                                        )
                                )
                            }
                            Spacer(modifier = Modifier.height(3.dp))
                            Text(
                                text = bin.label,
                                fontFamily = ZpixFont,
                                fontSize = 9.sp,
                                color = PixelColors.TextMuted,
                                maxLines = 1
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun HomeRpgBuffsBar(
    cur: HourlySlice,
    todayDaily: DailyForecastItem?,
    extras: WeatherExtras,
    activeBuffId: String?,
    onSelectBuff: (String) -> Unit
) {
    val buffs = remember(cur, todayDaily, extras) {
        WeatherUtils.buildRpgBuffs(cur, todayDaily, extras)
    }
    if (buffs.isEmpty()) return

    val currentId = activeBuffId?.takeIf { id -> buffs.any { it.id == id } } ?: buffs.first().id
    val activeBuff = buffs.firstOrNull { it.id == currentId } ?: buffs.first()

    PixelCard(contentPadding = PaddingValues(12.dp)) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            PixelSectionHeader(title = "▸ 今日冒险状态 & 生活指数")
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                buffs.forEach { b ->
                    val selected = b.id == currentId
                    val (bg, border, textColor) = when (b.kind) {
                        BuffKind.BUFF -> Triple(Color(0xFF1A3429), PixelColors.AccentGreen, PixelColors.AccentGreen)
                        BuffKind.WARN -> Triple(Color(0xFF3A3118), PixelColors.AccentGold, PixelColors.AccentGold)
                        BuffKind.DEBUFF -> Triple(Color(0xFF3D1D24), PixelColors.AccentCoral, PixelColors.AccentCoral)
                        BuffKind.NEUTRAL -> Triple(PixelColors.BgPanelAlt, PixelColors.BevelLight, PixelColors.TextMain)
                    }
                    Row(
                        modifier = Modifier
                            .background(bg, RectangleShape)
                            .border(
                                width = 2.dp,
                                color = if (selected) PixelColors.AccentGold else border,
                                shape = RectangleShape
                            )
                            .clickable { onSelectBuff(b.id) }
                            .padding(horizontal = 8.dp, vertical = 5.dp),
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        PixelIcon(b.icon, 13.dp)
                        Text(
                            text = b.tag,
                            fontFamily = ZpixFont,
                            fontSize = 11.sp,
                            color = textColor
                        )
                    }
                }
            }

            PixelInsetBox(modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = "▸ ${activeBuff.detail}",
                    fontFamily = ZpixFont,
                    fontSize = 11.sp,
                    color = PixelColors.TextMain,
                    lineHeight = 16.sp
                )
            }
        }
    }
}

@Composable
private fun HomeHourlyCard(
    slices: List<HourlySlice>,
    tempUnit: TempUnit,
    timeFormat: TimeFormat
) {
    PixelCard(contentPadding = PaddingValues(12.dp)) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            PixelSectionHeader(title = "▸ 24 小时逐小时预报")
            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                itemsIndexed(slices) { idx, s ->
                    val meta = WeatherUtils.getWeatherMeta(s.weatherCode, s.isDay)
                    val hh = s.time.drop(11).take(2).toIntOrNull() ?: 0
                    val timeLabel = if (idx == 0) "现在" else WeatherFormatter.formatHourOnly(hh, timeFormat)
                    val tempStr = WeatherFormatter.formatTemp(s.temp, tempUnit, 0, false)
                    Column(
                        modifier = Modifier
                            .width(56.dp)
                            .background(
                                if (idx == 0) PixelColors.ActiveBg else PixelColors.BgInset,
                                RectangleShape
                            )
                            .border(
                                2.dp,
                                if (idx == 0) PixelColors.AccentCyan else PixelColors.BevelDark,
                                RectangleShape
                            )
                            .padding(vertical = 8.dp, horizontal = 4.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = timeLabel,
                            fontFamily = ZpixFont,
                            fontSize = 10.sp,
                            color = if (idx == 0) PixelColors.AccentGold else PixelColors.TextMuted
                        )
                        PixelIcon(meta.icon, 24.dp)
                        Text(
                            text = tempStr,
                            fontFamily = ZpixFont,
                            fontSize = 12.sp,
                            color = PixelColors.TextMain
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun HomeDailyCard(
    daily: List<DailyForecastItem>,
    curTemp: Double,
    expandedIdx: Int?,
    tempUnit: TempUnit,
    windUnit: WindUnit,
    timeFormat: TimeFormat,
    onToggleDay: (Int) -> Unit
) {
    val weekMin = daily.minOf { it.tempMin }
    val weekMax = daily.maxOf { it.tempMax }
    val weekSpan = max(1.0, weekMax - weekMin)
    val nowPct = ((curTemp - weekMin) / weekSpan).toFloat().coerceIn(0.02f, 0.98f)

    PixelCard(contentPadding = PaddingValues(12.dp)) {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            PixelSectionHeader(
                title = "▸ 未来 7 日预报",
                trailing = {
                    Text(
                        text = "点击展开详情",
                        fontFamily = ZpixFont,
                        fontSize = 10.sp,
                        color = PixelColors.TextDim
                    )
                }
            )

            daily.forEachIndexed { idx, d ->
                val meta = WeatherUtils.getWeatherMeta(d.weatherCode, 1)
                val loStr = WeatherFormatter.formatTemp(d.tempMin, tempUnit, 0, false)
                val hiStr = WeatherFormatter.formatTemp(d.tempMax, tempUnit, 0, false)
                val leftFrac = ((d.tempMin.roundToInt() - weekMin) / weekSpan).toFloat().coerceIn(0f, 0.9f)
                val widthFrac = (((d.tempMax.roundToInt() - d.tempMin.roundToInt()) / weekSpan).toFloat()).coerceIn(0.10f, 1f - leftFrac)
                val expanded = expandedIdx == idx

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(
                            if (idx == 0) Color(0xFF1A2338) else PixelColors.BgInset,
                            RectangleShape
                        )
                        .border(
                            2.dp,
                            if (expanded) PixelColors.AccentCyan else PixelColors.BevelDark,
                            RectangleShape
                        )
                        .clickable { onToggleDay(idx) }
                        .padding(horizontal = 10.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = WeatherUtils.formatDayLabel(d.date, idx),
                            fontFamily = ZpixFont,
                            fontSize = 11.sp,
                            color = if (idx == 0) PixelColors.AccentGold else PixelColors.TextMain,
                            modifier = Modifier.width(38.dp)
                        )
                        PixelIcon(meta.icon, 22.dp)
                        Text(
                            text = loStr,
                            fontFamily = ZpixFont,
                            fontSize = 11.sp,
                            color = PixelColors.AccentCyan,
                            modifier = Modifier.width(32.dp)
                        )

                        // 温度范围轨道
                        BoxWithConstraints(
                            modifier = Modifier
                                .weight(1f)
                                .height(10.dp)
                                .background(Color(0xFF0A0E18), RectangleShape)
                                .border(1.dp, PixelColors.BevelDark, RectangleShape)
                        ) {
                            val totalW = maxWidth
                            Box(
                                modifier = Modifier
                                    .padding(start = totalW * leftFrac)
                                    .width(totalW * widthFrac)
                                    .fillMaxHeight()
                                    .background(PixelColors.AccentGold, RectangleShape)
                            )
                            if (idx == 0) {
                                Box(
                                    modifier = Modifier
                                        .padding(start = (totalW * nowPct - 3.dp).coerceAtLeast(0.dp))
                                        .size(6.dp)
                                        .align(Alignment.CenterStart)
                                        .background(PixelColors.TextMain, RectangleShape)
                                        .border(1.dp, PixelColors.BorderOutline, RectangleShape)
                                )
                            }
                        }

                        Text(
                            text = hiStr,
                            fontFamily = ZpixFont,
                            fontSize = 11.sp,
                            color = PixelColors.AccentCoral,
                            modifier = Modifier.width(32.dp)
                        )
                    }

                    if (expanded) {
                        val srStr = WeatherFormatter.formatTimeStr(d.sunrise.drop(11).take(5), timeFormat)
                        val ssStr = WeatherFormatter.formatTimeStr(d.sunset.drop(11).take(5), timeFormat)
                        val dateShort = if (d.date.length >= 10) d.date.drop(5) else d.date
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(Color(0xFF0E1320), RectangleShape)
                                .padding(8.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text("天气: ${meta.label} ($dateShort)", fontFamily = ZpixFont, fontSize = 10.sp, color = PixelColors.TextMain)
                                Text("降水概率: ${d.precipProbMax.roundToInt()}%", fontFamily = ZpixFont, fontSize = 10.sp, color = PixelColors.AccentCyan)
                            }
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text("最大风速: ${WeatherFormatter.formatWindSpeed(d.windSpeedMax, windUnit)}", fontFamily = ZpixFont, fontSize = 10.sp, color = PixelColors.TextMuted)
                                Text("日出/日落: $srStr / $ssStr", fontFamily = ZpixFont, fontSize = 10.sp, color = PixelColors.TextMuted)
                            }
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                val uvTxt = d.uvIndexMax?.let { "紫外线峰值: UV ${it.roundToInt()}" } ?: "温差跨度: ${(d.tempMax - d.tempMin).roundToInt()}°"
                                Text(uvTxt, fontFamily = ZpixFont, fontSize = 10.sp, color = PixelColors.AccentGold)
                                if (d.uvIndexMax != null) {
                                    Text("温差跨度: ${(d.tempMax - d.tempMin).roundToInt()}°", fontFamily = ZpixFont, fontSize = 10.sp, color = PixelColors.TextMuted)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun HomeAstroCard(
    cur: HourlySlice,
    timeFormat: TimeFormat
) {
    fun parseMinutes(hhmm: String): Int? {
        val parts = hhmm.split(":")
        val h = parts.getOrNull(0)?.toIntOrNull() ?: return null
        val m = parts.getOrNull(1)?.toIntOrNull() ?: return null
        return h * 60 + m
    }

    val srMin = parseMinutes(cur.sunriseStr) ?: 390
    val ssMin = parseMinutes(cur.sunsetStr) ?: 1080
    val nowMin = parseMinutes(cur.time.drop(11).take(5)) ?: 720
    val dayLenMin = max(60, ssMin - srMin)
    val progress = ((nowMin - srMin).toFloat() / dayLenMin.toFloat()).coerceIn(0f, 1f)
    val isSunUp = nowMin in srMin..ssMin
    val moon = remember(cur.utcMs) { WeatherUtils.calcMoonPhase(cur.utcMs) }

    PixelCard(contentPadding = PaddingValues(12.dp)) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            PixelSectionHeader(title = "▸ 太阳轨道 & 今日月相")
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(
                    modifier = Modifier.weight(1.1f),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Canvas(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(64.dp)
                            .background(PixelColors.BgInset, RectangleShape)
                            .border(2.dp, PixelColors.BevelDark, RectangleShape)
                    ) {
                        val sx = size.width / 160f
                        val sy = size.height / 64f
                        val xStart = 14f
                        val xEnd = 146f
                        val yHorizon = 50f
                        val yPeak = 10f

                        // 地平线
                        drawRect(
                            color = PixelColors.BevelLight,
                            topLeft = Offset(6f * sx, yHorizon * sy),
                            size = Size(148f * sx, 2f * sy)
                        )

                        val sunX = (xStart + (xEnd - xStart) * progress).roundToInt()
                        val sunY = (yHorizon - 4f * progress * (1f - progress) * (yHorizon - yPeak)).roundToInt()

                        for (i in 0..16) {
                            val t = i / 16f
                            val px = (xStart + (xEnd - xStart) * t).roundToInt()
                            val py = (yHorizon - 4f * t * (1f - t) * (yHorizon - yPeak)).roundToInt()
                            val dotColor = if (px <= sunX && isSunUp) PixelColors.AccentGold else PixelColors.BevelLight
                            drawRect(
                                color = dotColor,
                                topLeft = Offset((px - 1) * sx, (py - 1) * sy),
                                size = Size(3f * sx, 3f * sy)
                            )
                        }

                        if (isSunUp) {
                            drawRect(color = PixelColors.AccentOrange, topLeft = Offset((sunX - 4) * sx, (sunY - 4) * sy), size = Size(8f * sx, 8f * sy))
                            drawRect(color = PixelColors.AccentGold, topLeft = Offset((sunX - 3) * sx, (sunY - 3) * sy), size = Size(6f * sx, 6f * sy))
                            drawRect(color = Color(0xFFFFF1B8), topLeft = Offset((sunX - 1) * sx, (sunY - 1) * sy), size = Size(2f * sx, 2f * sy))
                        } else {
                            drawRect(color = Color(0xFF7C93D6), topLeft = Offset((sunX - 2) * sx, (yHorizon - 2) * sy), size = Size(4f * sx, 4f * sy))
                        }
                    }

                    Text(
                        text = "日出 ${WeatherFormatter.formatTimeStr(cur.sunriseStr, timeFormat)} · 日落 ${WeatherFormatter.formatTimeStr(cur.sunsetStr, timeFormat)}",
                        fontFamily = ZpixFont,
                        fontSize = 10.sp,
                        color = PixelColors.TextMain
                    )
                    Text(
                        text = "昼长 ${dayLenMin / 60}小时${dayLenMin % 60}分",
                        fontFamily = ZpixFont,
                        fontSize = 10.sp,
                        color = PixelColors.TextMuted
                    )
                }

                PixelInsetBox(
                    modifier = Modifier.weight(0.9f),
                    contentPadding = PaddingValues(10.dp)
                ) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        PixelIcon(moon.icon, 38.dp)
                        Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            Text(
                                text = moon.name,
                                fontFamily = ZpixFont,
                                fontSize = 12.sp,
                                color = PixelColors.AccentGold
                            )
                            Text(
                                text = "照明 ${moon.illumination}%",
                                fontFamily = ZpixFont,
                                fontSize = 10.sp,
                                color = PixelColors.TextMain
                            )
                            Text(
                                text = "月龄 ${moon.ageDays}天",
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

@Composable
private fun HomeExtendedMetricsGrid(
    cur: HourlySlice,
    extras: WeatherExtras,
    settings: UserSettings
) {
    val diff = cur.apparent - cur.temp
    val apparentNote = when {
        diff <= -3.0 -> "受风寒影响，体感偏凉"
        diff >= 3.0 -> "受湿度/日照影响，体感偏闷"
        else -> "与实际气温相近"
    }
    val hum = cur.humidity.roundToInt()
    val humNote = when {
        hum < 35 -> "空气偏干燥，注意补水"
        hum <= 70 -> "体感舒适湿度区间"
        else -> "空气较潮湿"
    }
    val beaufort = WeatherUtils.getWindBeaufortLevel(cur.windSpeed)
    val windSub = if (settings.windUnit == WindUnit.BFT) {
        "${WeatherUtils.getWindDirectionText(cur.windDir)} · ${cur.windSpeed.roundToInt()} km/h"
    } else {
        "${WeatherUtils.getWindDirectionText(cur.windDir)} · ${beaufort}级风"
    }

    val aqiMeta = WeatherUtils.getAqiMeta(extras.aqi)
    val aqiVal = if (extras.aqi != null) {
        "${extras.aqi} ${extras.aqiName.ifEmpty { aqiMeta.label }}"
    } else {
        "-- 暂无"
    }
    val pmParts = buildList {
        extras.pm25?.let { add("PM2.5 ${it.roundToInt()}") }
        extras.pm10?.let { add("PM10 ${it.roundToInt()}") }
    }
    val aqiSub = if (pmParts.isNotEmpty()) pmParts.joinToString(" · ") else aqiMeta.advice

    val uvNum = (extras.uvIndex ?: 0.0).roundToInt()
    val uvMeta = WeatherUtils.getUvMeta(extras.uvIndex)
    val uvSub = if (extras.uvEstimated) "${uvMeta.advice} (太阳高度估算)" else uvMeta.advice

    val pVal = extras.pressure?.let { "$it hPa" } ?: "-- hPa"
    val pSub = when {
        extras.pressure == null -> "当前数据源未返回实时气压"
        extras.pressure >= 1020 -> "偏高气压 · 天气较稳定"
        extras.pressure <= 1002 -> "偏低气压 · 留意天气变化"
        else -> "标准海平面气压区间"
    }

    val dewStr = extras.dewPoint?.let { "露点 ${WeatherFormatter.formatTemp(it, settings.tempUnit, 1, true)}" } ?: "露点 --"
    val visVal = extras.visibility?.let { "$it km" } ?: WeatherFormatter.formatTemp(extras.dewPoint ?: cur.temp, settings.tempUnit, 1, true)
    val visSub = if (extras.visibility != null) {
        "$dewStr · ${if (extras.visibility >= 10.0) "视野通透" else "注意视线变化"}"
    } else {
        "当前露点温度 · ${if ((extras.dewPoint ?: 10.0) >= 18.0) "空气偏闷热" else "体感干爽"}"
    }

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            MetricTile(
                modifier = Modifier.weight(1f),
                icon = "thermometer",
                title = "体感温度",
                value = WeatherFormatter.formatTemp(cur.apparent, settings.tempUnit, 1, true),
                sub = apparentNote
            )
            MetricTile(
                modifier = Modifier.weight(1f),
                icon = "droplet",
                title = "相对湿度",
                value = "$hum%",
                sub = humNote,
                extraBar = {
                    val filled = (hum / 10.0).roundToInt()
                    Row(horizontalArrangement = Arrangement.spacedBy(2.dp), modifier = Modifier.fillMaxWidth()) {
                        repeat(10) { i ->
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .height(5.dp)
                                    .background(
                                        if (i < filled) PixelColors.AccentCyan else PixelColors.BgInset,
                                        RectangleShape
                                    )
                            )
                        }
                    }
                }
            )
        }

        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            MetricTile(
                modifier = Modifier.weight(1f),
                icon = "wind-vane",
                iconRotation = cur.windDir.toFloat(),
                title = "风速与风向",
                value = WeatherFormatter.formatWindSpeed(cur.windSpeed, settings.windUnit),
                sub = windSub
            )
            MetricTile(
                modifier = Modifier.weight(1f),
                icon = "umbrella",
                title = "降水概率",
                value = "${cur.precipProb.roundToInt()}%",
                sub = String.format(java.util.Locale.US, "当前降水量 %.1f mm", cur.precip)
            )
        }

        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            MetricTile(
                modifier = Modifier.weight(1f),
                icon = "aqi",
                title = "空气质量 AQI",
                value = aqiVal,
                valueColor = Color(aqiMeta.colorInt),
                sub = aqiSub,
                extraBar = {
                    val tierColors = listOf(
                        Color(0xFF84D97C), Color(0xFFF2C14E), Color(0xFFE89C4A),
                        Color(0xFFE06C65), Color(0xFFA77BD6), Color(0xFFD6456B)
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(3.dp), modifier = Modifier.fillMaxWidth()) {
                        tierColors.forEachIndexed { idx, col ->
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .height(5.dp)
                                    .background(
                                        if (aqiMeta.tier > 0 && idx < aqiMeta.tier) col else col.copy(alpha = 0.22f),
                                        RectangleShape
                                    )
                            )
                        }
                    }
                }
            )
            MetricTile(
                modifier = Modifier.weight(1f),
                icon = "uv",
                title = "紫外线 UV",
                value = "$uvNum ${uvMeta.label}",
                valueColor = Color(uvMeta.colorInt),
                sub = uvSub,
                extraBar = {
                    Row(horizontalArrangement = Arrangement.spacedBy(3.dp), modifier = Modifier.fillMaxWidth()) {
                        repeat(5) { idx ->
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .height(5.dp)
                                    .background(
                                        if (idx < uvMeta.tier) Color(uvMeta.colorInt) else PixelColors.BgInset,
                                        RectangleShape
                                    )
                            )
                        }
                    }
                }
            )
        }

        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            MetricTile(
                modifier = Modifier.weight(1f),
                icon = "pressure",
                title = "海平面气压",
                value = pVal,
                sub = pSub
            )
            MetricTile(
                modifier = Modifier.weight(1f),
                icon = "eye",
                title = if (extras.visibility != null) "能见度 & 露点" else "露点温度",
                value = visVal,
                sub = visSub
            )
        }
    }
}

@Composable
private fun MetricTile(
    modifier: Modifier = Modifier,
    icon: String,
    iconRotation: Float = 0f,
    title: String,
    value: String,
    valueColor: Color = PixelColors.TextMain,
    sub: String,
    extraBar: (@Composable () -> Unit)? = null
) {
    PixelCard(
        modifier = modifier,
        contentPadding = PaddingValues(10.dp),
        shadowOffset = 4.dp
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                PixelIcon(icon, 16.dp, rotationDegrees = iconRotation)
                Text(
                    text = title,
                    fontFamily = ZpixFont,
                    fontSize = 10.sp,
                    color = PixelColors.TextMuted
                )
            }
            Text(
                text = value,
                fontFamily = ZpixFont,
                fontSize = 15.sp,
                fontWeight = FontWeight.Bold,
                color = valueColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (extraBar != null) {
                extraBar()
            }
            Text(
                text = sub,
                fontFamily = ZpixFont,
                fontSize = 10.sp,
                color = PixelColors.TextMuted,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                lineHeight = 14.sp
            )
        }
    }
}

@Composable
private fun CityManagerDialog(
    uiState: MainUiState,
    getAnyCached: (Double, Double) -> CachedWeatherEntry?,
    onDismiss: () -> Unit,
    onSelectCity: (Int) -> Unit,
    onRemoveCity: (Int) -> Unit,
    onSetDefault: (SavedCity) -> Unit,
    onGpsLocate: () -> Unit
) {
    Dialog(onDismissRequest = onDismiss) {
        PixelCard(
            backgroundColor = PixelColors.BgPanel,
            contentPadding = PaddingValues(14.dp)
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        PixelIcon("cities", 16.dp)
                        Text(
                            text = "收藏城市管理",
                            fontFamily = ZpixFont,
                            fontSize = 14.sp,
                            color = PixelColors.AccentGold
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        PixelButton(
                            onClick = onGpsLocate,
                            compact = true,
                            leadingIcon = { PixelIcon("gps", 12.dp) },
                            text = "定位"
                        )
                        PixelButton(onClick = onDismiss, compact = true, text = "关闭")
                    }
                }

                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(320.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    itemsIndexed(uiState.savedCities) { idx, city ->
                        val isCurrent = abs(city.lat - uiState.currentLocation.lat) < 0.12 &&
                            abs(city.lon - uiState.currentLocation.lon) < 0.12
                        val isHomeDefault = abs(city.lat - uiState.settings.homeDefaultCity.lat) < 0.12 &&
                            abs(city.lon - uiState.settings.homeDefaultCity.lon) < 0.12
                        val cached = getAnyCached(city.lat, city.lon)
                        val cur = cached?.snapshot?.current
                        val today = cached?.snapshot?.daily?.firstOrNull()
                        val aqi = cached?.snapshot?.extras?.aqi

                        val tempText = cur?.let {
                            WeatherFormatter.formatTemp(it.temperature2m, uiState.settings.tempUnit, 0, true)
                        } ?: "--°"
                        val meta = cur?.let { WeatherUtils.getWeatherMeta(it.weatherCode, it.isDay) }
                        val rangeStr = today?.let {
                            "${WeatherFormatter.formatTemp(it.tempMin, uiState.settings.tempUnit, 0, false)}/${WeatherFormatter.formatTemp(it.tempMax, uiState.settings.tempUnit, 0, false)}"
                        } ?: ""
                        val aqiStr = aqi?.let { "AQI $it" } ?: ""
                        val sub = listOf(meta?.label ?: "待同步", rangeStr, aqiStr)
                            .filter { it.isNotEmpty() }
                            .joinToString(" · ")

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(
                                    if (isCurrent) PixelColors.ActiveBg else PixelColors.BgInset,
                                    RectangleShape
                                )
                                .border(
                                    2.dp,
                                    if (isCurrent) PixelColors.AccentCyan else PixelColors.BevelDark,
                                    RectangleShape
                                )
                                .clickable { onSelectCity(idx) }
                                .padding(10.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = WeatherFormatter.shortCityName(city.name),
                                        fontFamily = ZpixFont,
                                        fontSize = 13.sp,
                                        color = PixelColors.TextMain
                                    )
                                    if (city.isGps) {
                                        Text("GPS", fontFamily = ZpixFont, fontSize = 9.sp, color = PixelColors.AccentCyan)
                                    } else if (isHomeDefault) {
                                        Text("默认", fontFamily = ZpixFont, fontSize = 9.sp, color = PixelColors.AccentGold)
                                    }
                                }
                                Text(
                                    text = sub,
                                    fontFamily = ZpixFont,
                                    fontSize = 10.sp,
                                    color = PixelColors.TextMuted
                                )
                            }

                            Row(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = tempText,
                                    fontFamily = ZpixFont,
                                    fontSize = 14.sp,
                                    color = PixelColors.AccentGold
                                )
                                if (!isHomeDefault) {
                                    PixelButton(
                                        onClick = { onSetDefault(city) },
                                        compact = true,
                                        text = "设默认"
                                    )
                                }
                                if (!city.isGps && uiState.savedCities.size > 1) {
                                    PixelButton(
                                        onClick = { onRemoveCity(idx) },
                                        compact = true,
                                        warn = true,
                                        text = "删"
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
