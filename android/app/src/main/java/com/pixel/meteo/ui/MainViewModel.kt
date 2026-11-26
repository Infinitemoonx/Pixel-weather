package com.pixel.meteo.ui

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.pixel.meteo.MainActivity
import com.pixel.meteo.WeatherClockWidgetProvider
import com.pixel.meteo.WeatherCompactWidgetProvider
import com.pixel.meteo.WeatherForecastWidgetProvider
import com.pixel.meteo.WeatherNotificationHelper
import com.pixel.meteo.WeatherSyncWorker
import com.pixel.meteo.core.designsystem.StatusPillTone
import com.pixel.meteo.core.feedback.HapticStyle
import com.pixel.meteo.core.feedback.PixelFeedback
import com.pixel.meteo.core.feedback.SfxType
import com.pixel.meteo.core.format.WeatherFormatter
import com.pixel.meteo.core.location.NativeLocationHelper
import com.pixel.meteo.data.city.BuiltinCities
import com.pixel.meteo.data.repository.WeatherRepository
import com.pixel.meteo.domain.calc.WeatherUtils
import com.pixel.meteo.domain.model.CachedWeatherEntry
import com.pixel.meteo.domain.model.CityLocation
import com.pixel.meteo.domain.model.CitySearchResult
import com.pixel.meteo.domain.model.CityTempSummary
import com.pixel.meteo.domain.model.DataSource
import com.pixel.meteo.domain.model.GeoInfo
import com.pixel.meteo.domain.model.HomeModuleId
import com.pixel.meteo.domain.model.MapLayerState
import com.pixel.meteo.domain.model.MapLayerType
import com.pixel.meteo.domain.model.SavedCity
import com.pixel.meteo.domain.model.UserSettings
import com.pixel.meteo.domain.model.WeatherSnapshot
import com.pixel.meteo.domain.model.WindGrid
import com.pixel.meteo.ui.map.MapBounds
import com.pixel.meteo.ui.map.MapTileManager
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlin.math.abs

enum class AppScreen {
    HOME, MAP, SETTINGS
}

enum class WidgetTab(val code: String, val specBadge: String) {
    CLOCK("clock", "4×2 像素天气时钟 · 实时时间/星期/温度/风力"),
    COMPACT("compact", "2×2 极简实况方块 · 城市/像素图标/温度/高低"),
    FORECAST("forecast", "4×2 未来5日趋势 · 当日实况 + 未来5天高低温度")
}

data class MainUiState(
    val currentScreen: AppScreen = AppScreen.HOME,
    val prevScreen: AppScreen = AppScreen.HOME,
    val settings: UserSettings = UserSettings(),
    val savedCities: List<SavedCity> = emptyList(),
    val activeCityIndex: Int = 0,
    val currentLocation: CityLocation = BuiltinCities.DEFAULT_HOME_CITY,
    val mapLocation: CityLocation = BuiltinCities.DEFAULT_MAP_CITY,
    val snapshot: WeatherSnapshot? = null,
    val widgetSnapshot: WeatherSnapshot? = null,
    val isLoading: Boolean = false,
    val isRefreshing: Boolean = false,
    val isLocatingGps: Boolean = false,
    val isFromCache: Boolean = false,
    val cacheSavedAtMs: Long? = null,
    val lastSyncMs: Long? = null,
    val statusTone: StatusPillTone = StatusPillTone.LOADING,
    val statusText: String = "◌ 同步中",
    val expandedAlert: Boolean = false,
    val activeBuffId: String? = null,
    val expandedDailyIdx: Int? = null,
    val homeSearchExpanded: Boolean = false,
    val homeSearchQuery: String = "",
    val homeSearchResults: List<CitySearchResult> = emptyList(),
    val settingsHomeQuery: String = "",
    val settingsHomeResults: List<CitySearchResult> = emptyList(),
    val settingsMapQuery: String = "",
    val settingsMapResults: List<CitySearchResult> = emptyList(),
    val showCityManager: Boolean = false,
    val toastMessage: String? = null,
    val activeWidgetTab: WidgetTab = WidgetTab.CLOCK,
    val cacheVersion: Int = 0,
    // 地图模式状态
    val mapCenterLat: Double = BuiltinCities.DEFAULT_MAP_CITY.lat,
    val mapCenterLon: Double = BuiltinCities.DEFAULT_MAP_CITY.lon,
    val mapZoom: Double = 5.0,
    val mapLayers: MapLayerState = MapLayerState(),
    val selectedHourIdx: Int = 0,
    val isPlayingTimeline: Boolean = false,
    val mapDockExpanded: Boolean = true,
    val mapSearchExpanded: Boolean = false,
    val mapSearchQuery: String = "",
    val mapSearchResults: List<CitySearchResult> = emptyList(),
    val activeWindGrid: WindGrid? = null,
    val cityTempBadges: Map<String, CityTempSummary> = emptyMap()
)

class MainViewModel(
    private val appContext: Context,
    private val repo: WeatherRepository,
    private val feedback: PixelFeedback,
    private val locationHelper: NativeLocationHelper,
    val tileManager: MapTileManager
) : ViewModel() {

    private val _uiState = MutableStateFlow(MainUiState())
    val uiState: StateFlow<MainUiState> = _uiState.asStateFlow()

    private var weatherReqSeq: Long = 0L
    private var forceReloadOnReturn: Boolean = false
    private var homeSearchJob: Job? = null
    private var mapSearchJob: Job? = null
    private var mapIdleJob: Job? = null
    private var timelineJob: Job? = null
    private var settingsHomeSearchJob: Job? = null
    private var settingsMapSearchJob: Job? = null
    private var toastJob: Job? = null
    private var weatherJob: Job? = null

    init {
        val initialSettings = repo.prefsStore.loadSettings()
        val initialCities = repo.prefsStore.loadSavedCities(initialSettings.homeDefaultCity)
        val homeDef = initialSettings.homeDefaultCity
        val mapDef = initialSettings.mapDefaultCity
        _uiState.update {
            it.copy(
                settings = initialSettings,
                savedCities = initialCities,
                activeCityIndex = repo.prefsStore.findCityIndex(initialCities, homeDef.lat, homeDef.lon).coerceAtLeast(0),
                currentLocation = homeDef,
                mapLocation = mapDef,
                mapCenterLat = mapDef.lat,
                mapCenterLon = mapDef.lon,
                mapZoom = (mapDef.zoom ?: 5).toDouble()
            )
        }
        loadCoordinates(homeDef.lat, homeDef.lon, homeDef.name, homeDef.geo, isRefresh = false)
        if (initialSettings.autoGps && locationHelper.hasLocationPermission()) {
            viewModelScope.launch {
                delay(450L)
                triggerGpsLocate(silent = true)
            }
        }
    }

    // -------------------------------------------------------------------------
    // 反馈与 Toast
    // -------------------------------------------------------------------------
    fun haptic(style: HapticStyle = HapticStyle.LIGHT) {
        feedback.triggerHaptic(style, _uiState.value.settings.hapticsEnabled)
    }

    fun sfx(type: SfxType = SfxType.CLICK) {
        feedback.playSfx(type, _uiState.value.settings.sfxEnabled)
    }

    fun showToast(msg: String) {
        toastJob?.cancel()
        _uiState.update { it.copy(toastMessage = msg) }
        toastJob = viewModelScope.launch {
            delay(2400L)
            _uiState.update { it.copy(toastMessage = null) }
        }
    }

    // -------------------------------------------------------------------------
    // 页面导航
    // -------------------------------------------------------------------------
    fun navigateTo(screen: AppScreen) {
        val cur = _uiState.value.currentScreen
        if (cur == screen) return
        haptic(HapticStyle.LIGHT)
        sfx(SfxType.SWITCH)
        if (cur == AppScreen.MAP && screen != AppScreen.MAP) {
            stopTimelinePlay()
        }

        if (screen == AppScreen.SETTINGS) {
            _uiState.update {
                it.copy(
                    prevScreen = cur,
                    currentScreen = AppScreen.SETTINGS,
                    homeSearchExpanded = false,
                    mapSearchExpanded = false
                )
            }
            ensureWidgetPreviewWeather()
            return
        }

        _uiState.update {
            it.copy(
                currentScreen = screen,
                homeSearchExpanded = false,
                mapSearchExpanded = false
            )
        }
        if (screen == AppScreen.MAP) {
            val mapLoc = _uiState.value.mapLocation
            val needFetch = forceReloadOnReturn ||
                abs(_uiState.value.currentLocation.lat - mapLoc.lat) > 0.001 ||
                abs(_uiState.value.currentLocation.lon - mapLoc.lon) > 0.001 ||
                _uiState.value.snapshot == null
            forceReloadOnReturn = false
            _uiState.update {
                it.copy(
                    mapCenterLat = mapLoc.lat,
                    mapCenterLon = mapLoc.lon,
                    mapZoom = (mapLoc.zoom ?: 5).toDouble()
                )
            }
            if (needFetch) {
                loadCoordinates(mapLoc.lat, mapLoc.lon, mapLoc.name, mapLoc.geo)
            }
            return
        }

        if (screen == AppScreen.HOME && forceReloadOnReturn) {
            forceReloadOnReturn = false
            val loc = _uiState.value.currentLocation
            loadCoordinates(loc.lat, loc.lon, loc.name, loc.geo, isRefresh = false)
        }
    }

    fun navigateBackFromSettings() {
        val prev = _uiState.value.prevScreen
        navigateTo(if (prev == AppScreen.SETTINGS) AppScreen.HOME else prev)
    }

    // -------------------------------------------------------------------------
    // 气象数据加载（缓存秒开 + 静默更新）
    // -------------------------------------------------------------------------
    fun loadCoordinates(
        lat: Double,
        lon: Double,
        name: String,
        geo: GeoInfo? = null,
        isRefresh: Boolean = false,
        explicitCityIndex: Int? = null
    ) {
        val seq = ++weatherReqSeq
        val settings = _uiState.value.settings
        val cached = repo.getCachedSnapshot(lat, lon, settings.dataSource)

        val matchedIdx = explicitCityIndex ?: repo.prefsStore.findCityIndex(_uiState.value.savedCities, lat, lon, name)
        val locObj = CityLocation(name = name, lat = lat, lon = lon, geo = geo)

        _uiState.update { st ->
            st.copy(
                currentLocation = locObj,
                activeCityIndex = if (matchedIdx >= 0) matchedIdx else st.activeCityIndex,
                snapshot = cached?.snapshot ?: st.snapshot,
                isFromCache = cached != null,
                cacheSavedAtMs = cached?.savedAtMs,
                isLoading = cached == null,
                isRefreshing = isRefresh,
                expandedAlert = false,
                expandedDailyIdx = null,
                selectedHourIdx = 0,
                statusTone = StatusPillTone.LOADING,
                statusText = if (cached != null) {
                    "◌ 缓存 ${WeatherUtils.formatRelativeAge(cached.savedAtMs)}"
                } else {
                    "◌ 同步 ${settings.dataSource.label}"
                }
            )
        }

        weatherJob?.cancel()
        weatherJob = viewModelScope.launch {
            val result = runCatching {
                repo.fetchForecast(
                    lat = lat,
                    lon = lon,
                    knownName = name,
                    geoInfo = geo,
                    settings = settings
                )
            }
            if (seq != weatherReqSeq) return@launch

            result.onSuccess { data ->
                val nowMs = System.currentTimeMillis()
                val homeDef = _uiState.value.settings.homeDefaultCity
                val isHomeDefault = abs(lat - homeDef.lat) < 0.05 && abs(lon - homeDef.lon) < 0.05
                if (isHomeDefault) {
                    repo.prefsStore.saveWeatherForWidget(data)
                    WeatherClockWidgetProvider.updateAllWidgetTypes(appContext)
                    WeatherNotificationHelper.updateOngoingNotification(appContext)
                }

                // 如果当前在收藏列表中，同步最新的 geo/name
                var updatedCities = _uiState.value.savedCities
                val idx = repo.prefsStore.findCityIndex(updatedCities, lat, lon)
                if (idx >= 0 && geo != null && updatedCities[idx].geo != geo) {
                    updatedCities = updatedCities.toMutableList().apply {
                        this[idx] = this[idx].copy(geo = geo)
                    }
                    repo.prefsStore.saveSavedCities(updatedCities)
                }

                _uiState.update { st ->
                    st.copy(
                        snapshot = data,
                        widgetSnapshot = if (isHomeDefault) data else st.widgetSnapshot,
                        savedCities = updatedCities,
                        isLoading = false,
                        isRefreshing = false,
                        isFromCache = false,
                        cacheSavedAtMs = null,
                        lastSyncMs = nowMs,
                        statusTone = StatusPillTone.OK,
                        statusText = "● ${WeatherFormatter.formatSyncTime(nowMs, st.settings.timeFormat)}",
                        cacheVersion = st.cacheVersion + 1
                    )
                }
            }.onFailure { err ->
                _uiState.update { st ->
                    st.copy(
                        isLoading = false,
                        isRefreshing = false,
                        statusTone = if (st.snapshot != null) StatusPillTone.LOADING else StatusPillTone.ERROR,
                        statusText = if (st.snapshot != null && st.cacheSavedAtMs != null) {
                            "◌ 离线缓存 (${WeatherUtils.formatRelativeAge(st.cacheSavedAtMs)})"
                        } else {
                            "✕ ${err.message ?: "网络请求失败"}"
                        }
                    )
                }
            }
        }
    }

    fun refreshCurrentCity() {
        haptic(HapticStyle.MEDIUM)
        sfx(SfxType.REFRESH)
        val loc = _uiState.value.currentLocation
        loadCoordinates(loc.lat, loc.lon, loc.name, loc.geo, isRefresh = true)
    }

    // -------------------------------------------------------------------------
    // 多城市管理与收藏
    // -------------------------------------------------------------------------
    fun selectSavedCityAt(index: Int) {
        val list = _uiState.value.savedCities
        val city = list.getOrNull(index) ?: return
        haptic(HapticStyle.LIGHT)
        sfx(SfxType.SWITCH)
        _uiState.update { it.copy(activeCityIndex = index, showCityManager = false) }
        loadCoordinates(city.lat, city.lon, city.name, city.geo, explicitCityIndex = index)
    }

    fun selectSearchResultOnHome(item: CitySearchResult) {
        haptic(HapticStyle.LIGHT)
        sfx(SfxType.CLICK)
        val displayName = if (item.country.isNotEmpty() && item.country != "中国" && item.name != item.country) {
            "${item.name} · ${item.country}"
        } else {
            item.name
        }
        val geo = if (item.qqProvince.isNotEmpty() || item.qqCity.isNotEmpty()) {
            GeoInfo(province = item.qqProvince, city = item.qqCity)
        } else {
            null
        }
        _uiState.update {
            it.copy(
                homeSearchExpanded = false,
                homeSearchQuery = "",
                homeSearchResults = emptyList()
            )
        }
        loadCoordinates(item.latitude, item.longitude, displayName, geo)
    }

    fun isCurrentCitySaved(): Boolean {
        val loc = _uiState.value.currentLocation
        return repo.prefsStore.findCityIndex(_uiState.value.savedCities, loc.lat, loc.lon) >= 0
    }

    fun toggleFavoriteCurrentCity() {
        val st = _uiState.value
        val loc = st.currentLocation
        val list = st.savedCities.toMutableList()
        val idx = repo.prefsStore.findCityIndex(list, loc.lat, loc.lon)

        if (idx >= 0) {
            val target = list[idx]
            if (target.isGps) {
                showToast("当前定位槽位已固定在列表首位")
                return
            }
            if (list.size <= 1) {
                showToast("至少保留 1 个常用城市")
                return
            }
            list.removeAt(idx)
            repo.prefsStore.saveSavedCities(list)
            _uiState.update {
                it.copy(
                    savedCities = list,
                    activeCityIndex = it.activeCityIndex.coerceIn(0, (list.size - 1).coerceAtLeast(0))
                )
            }
            showToast("已移除收藏: ${WeatherFormatter.shortCityName(target.name)}")
        } else {
            list += SavedCity(
                id = repo.prefsStore.makeCityId(loc.lat, loc.lon),
                name = loc.name,
                lat = loc.lat,
                lon = loc.lon,
                isGps = false,
                geo = loc.geo
            )
            repo.prefsStore.saveSavedCities(list)
            _uiState.update {
                it.copy(
                    savedCities = list,
                    activeCityIndex = list.lastIndex
                )
            }
            showToast("已收藏城市: ${WeatherFormatter.shortCityName(loc.name)}")
        }
        haptic(HapticStyle.LIGHT)
        sfx(SfxType.CLICK)
    }

    fun removeSavedCity(index: Int) {
        val list = _uiState.value.savedCities.toMutableList()
        val target = list.getOrNull(index) ?: return
        if (target.isGps) {
            showToast("GPS 定位槽位不可删除")
            return
        }
        if (list.size <= 1) {
            showToast("至少保留 1 个常用城市")
            return
        }
        list.removeAt(index)
        repo.prefsStore.saveSavedCities(list)
        val cur = _uiState.value.currentLocation
        val newIdx = repo.prefsStore.findCityIndex(list, cur.lat, cur.lon).coerceAtLeast(0)
        _uiState.update { it.copy(savedCities = list, activeCityIndex = newIdx) }
        haptic(HapticStyle.LIGHT)
        sfx(SfxType.CLICK)
        showToast("已移除: ${WeatherFormatter.shortCityName(target.name)}")
    }

    fun setShowCityManager(show: Boolean) {
        if (show) {
            haptic(HapticStyle.LIGHT)
            sfx(SfxType.CLICK)
        }
        _uiState.update { it.copy(showCityManager = show) }
    }

    fun getAnyCachedSummary(lat: Double, lon: Double): CachedWeatherEntry? =
        repo.getAnyCachedSummary(lat, lon)

    // -------------------------------------------------------------------------
    // GPS 定位
    // -------------------------------------------------------------------------
    fun hasLocationPermission(): Boolean = locationHelper.hasLocationPermission()

    fun triggerGpsLocate(silent: Boolean = false) {
        if (_uiState.value.isLocatingGps) return
        if (!locationHelper.hasLocationPermission()) {
            if (!silent) showToast("请在系统弹窗中授予位置权限")
            return
        }

        viewModelScope.launch {
            val prevTone = _uiState.value.statusTone
            val prevText = _uiState.value.statusText
            _uiState.update {
                it.copy(
                    isLocatingGps = true,
                    statusTone = StatusPillTone.LOADING,
                    statusText = "◌ 正在定位 GPS"
                )
            }
            val res = locationHelper.getCurrentLocation(8000L)
            if (res == null) {
                _uiState.update {
                    it.copy(
                        isLocatingGps = false,
                        statusTone = if (silent) prevTone else StatusPillTone.ERROR,
                        statusText = if (silent) prevText else "✕ 定位超时"
                    )
                }
                if (!silent) {
                    haptic(HapticStyle.MEDIUM)
                    sfx(SfxType.ALERT)
                    showToast("定位超时，请确认已开启系统位置服务")
                }
                return@launch
            }

            _uiState.update { it.copy(statusText = "◌ 正在解析位置") }
            val geo = repo.reverseGeocode(res.lat, res.lon, _uiState.value.settings)
            val displayName = geo?.displayName?.takeIf { it.isNotEmpty() }
                ?: BuiltinCities.findNearestBuiltinCity(res.lat, res.lon, 1.2)
                ?: WeatherUtils.formatCoords(res.lat, res.lon)
            val geoInfo = geo?.toGeoInfo()

            // 更新首位 GPS 槽位（始终置于列表首位）
            val list = _uiState.value.savedCities.filterNot { it.isGps }.toMutableList()
            val gpsEntry = SavedCity(
                id = "gps",
                name = displayName,
                lat = res.lat,
                lon = res.lon,
                isGps = true,
                geo = geoInfo
            )
            list.add(0, gpsEntry)
            repo.prefsStore.saveSavedCities(list)

            val curSettings = _uiState.value.settings
            val nextSettings = if (curSettings.autoGps) {
                val updated = curSettings.copy(
                    homeDefaultCity = CityLocation(
                        name = displayName,
                        lat = res.lat,
                        lon = res.lon,
                        geo = geoInfo
                    )
                )
                repo.prefsStore.saveSettings(updated)
                WeatherClockWidgetProvider.updateAllWidgetTypes(appContext)
                WeatherNotificationHelper.updateOngoingNotification(appContext)
                updated
            } else {
                curSettings
            }

            _uiState.update {
                it.copy(
                    isLocatingGps = false,
                    settings = nextSettings,
                    savedCities = list,
                    activeCityIndex = 0,
                    showCityManager = false
                )
            }
            if (!silent) {
                haptic(HapticStyle.MEDIUM)
                sfx(SfxType.REFRESH)
                showToast("已定位至: $displayName")
            }
            loadCoordinates(res.lat, res.lon, displayName, geoInfo, explicitCityIndex = 0)
        }
    }

    // -------------------------------------------------------------------------
    // 主页交互状态（预警 / Buff / 7日展开 / 搜索）
    // -------------------------------------------------------------------------
    fun toggleAlertExpanded() {
        haptic(HapticStyle.LIGHT)
        sfx(SfxType.CLICK)
        _uiState.update { it.copy(expandedAlert = !it.expandedAlert) }
    }

    fun selectRpgBuff(buffId: String) {
        haptic(HapticStyle.LIGHT)
        sfx(SfxType.CLICK)
        _uiState.update { it.copy(activeBuffId = buffId) }
    }

    fun toggleDailyExpanded(idx: Int) {
        haptic(HapticStyle.LIGHT)
        sfx(SfxType.CLICK)
        _uiState.update {
            it.copy(expandedDailyIdx = if (it.expandedDailyIdx == idx) null else idx)
        }
    }

    fun updateHomeModuleOrder(newOrder: List<HomeModuleId>) {
        val normalized = HomeModuleId.normalizeOrder(newOrder)
        val curSettings = _uiState.value.settings
        if (curSettings.homeModuleOrder == normalized) return
        val next = curSettings.copy(homeModuleOrder = normalized)
        repo.prefsStore.saveSettings(next)
        _uiState.update { it.copy(settings = next) }
    }

    fun toggleHomeSearch() {
        haptic(HapticStyle.LIGHT)
        sfx(SfxType.CLICK)
        val opening = !_uiState.value.homeSearchExpanded
        if (!opening) {
            homeSearchJob?.cancel()
            _uiState.update {
                it.copy(
                    homeSearchExpanded = false,
                    homeSearchQuery = "",
                    homeSearchResults = emptyList()
                )
            }
        } else {
            _uiState.update { it.copy(homeSearchExpanded = true) }
        }
    }

    fun closeHomeSearch() {
        homeSearchJob?.cancel()
        if (_uiState.value.homeSearchExpanded || _uiState.value.homeSearchQuery.isNotEmpty() || _uiState.value.homeSearchResults.isNotEmpty()) {
            _uiState.update {
                it.copy(
                    homeSearchExpanded = false,
                    homeSearchQuery = "",
                    homeSearchResults = emptyList()
                )
            }
        }
    }

    fun onHomeSearchQueryChange(query: String) {
        _uiState.update { it.copy(homeSearchQuery = query) }
        homeSearchJob?.cancel()
        if (query.isBlank()) {
            _uiState.update { it.copy(homeSearchResults = emptyList()) }
            return
        }
        homeSearchJob = viewModelScope.launch {
            delay(260L)
            val res = repo.searchCities(query, _uiState.value.settings)
            _uiState.update { it.copy(homeSearchResults = res) }
        }
    }

    fun submitHomeSearch() {
        val q = _uiState.value.homeSearchQuery.trim()
        if (q.isEmpty()) return
        homeSearchJob?.cancel()
        viewModelScope.launch {
            val res = repo.searchCities(q, _uiState.value.settings)
            if (res.isNotEmpty()) {
                selectSearchResultOnHome(res.first())
            } else {
                _uiState.update { it.copy(homeSearchResults = emptyList()) }
                showToast("未找到匹配城市")
            }
        }
    }

    // -------------------------------------------------------------------------
    // 设置页搜索与更新
    // -------------------------------------------------------------------------
    fun onSettingsCityQueryChange(isHome: Boolean, query: String) {
        if (isHome) {
            _uiState.update { it.copy(settingsHomeQuery = query) }
            settingsHomeSearchJob?.cancel()
            if (query.isBlank()) {
                _uiState.update { it.copy(settingsHomeResults = emptyList()) }
                return
            }
            settingsHomeSearchJob = viewModelScope.launch {
                delay(280L)
                val res = repo.searchCities(query, _uiState.value.settings)
                _uiState.update { it.copy(settingsHomeResults = res) }
            }
        } else {
            _uiState.update { it.copy(settingsMapQuery = query) }
            settingsMapSearchJob?.cancel()
            if (query.isBlank()) {
                _uiState.update { it.copy(settingsMapResults = emptyList()) }
                return
            }
            settingsMapSearchJob = viewModelScope.launch {
                delay(280L)
                val res = repo.searchCities(query, _uiState.value.settings)
                _uiState.update { it.copy(settingsMapResults = res) }
            }
        }
    }

    fun setHomeDefaultCity(city: CityLocation) {
        haptic(HapticStyle.LIGHT)
        sfx(SfxType.CLICK)
        val clean = city.copy(zoom = null)
        updateSettings(forceWidgetRefresh = true, reloadOnReturn = true) {
            it.copy(homeDefaultCity = clean)
        }
        _uiState.update {
            it.copy(
                settingsHomeQuery = "",
                settingsHomeResults = emptyList()
            )
        }
        showToast("已设置主页默认城市: ${clean.name}")
    }

    fun setMapDefaultCity(city: CityLocation) {
        haptic(HapticStyle.LIGHT)
        sfx(SfxType.CLICK)
        val curZoom = _uiState.value.settings.mapDefaultCity.zoom ?: 5
        val clean = city.copy(zoom = city.zoom ?: curZoom)
        updateSettings(forceWidgetRefresh = false, reloadOnReturn = false) {
            it.copy(mapDefaultCity = clean)
        }
        _uiState.update {
            it.copy(
                mapLocation = clean,
                settingsMapQuery = "",
                settingsMapResults = emptyList()
            )
        }
        showToast("已设置地图默认城市: ${clean.name}")
    }

    fun selectWidgetTab(tab: WidgetTab) {
        haptic(HapticStyle.LIGHT)
        sfx(SfxType.CLICK)
        _uiState.update { it.copy(activeWidgetTab = tab) }
    }

    fun updateSettings(
        forceWidgetRefresh: Boolean = false,
        reloadOnReturn: Boolean = false,
        transform: (UserSettings) -> UserSettings
    ) {
        val next = transform(_uiState.value.settings)
        repo.prefsStore.saveSettings(next)
        if (reloadOnReturn) {
            forceReloadOnReturn = true
        }
        _uiState.update { it.copy(settings = next) }
        WeatherClockWidgetProvider.updateAllWidgetTypes(appContext)
        WeatherNotificationHelper.updateOngoingNotification(appContext)
        WeatherSyncWorker.syncSchedule(appContext)

        if (forceWidgetRefresh) {
            ensureWidgetPreviewWeather(force = true)
        }
    }

    fun resetSettings() {
        haptic(HapticStyle.MEDIUM)
        sfx(SfxType.SWITCH)
        val defaults = UserSettings()
        repo.prefsStore.saveSettings(defaults)
        forceReloadOnReturn = true
        _uiState.update {
            it.copy(
                settings = defaults,
                mapLocation = defaults.mapDefaultCity
            )
        }
        WeatherClockWidgetProvider.updateAllWidgetTypes(appContext)
        WeatherNotificationHelper.updateOngoingNotification(appContext)
        WeatherSyncWorker.syncSchedule(appContext)
        ensureWidgetPreviewWeather(force = true)
        showToast("已恢复默认设置")
    }

    private fun ensureWidgetPreviewWeather(force: Boolean = false) {
        val homeDef = _uiState.value.settings.homeDefaultCity
        val existing = repo.getCachedSnapshot(homeDef.lat, homeDef.lon, _uiState.value.settings.dataSource)
        if (!force && existing != null) {
            _uiState.update { it.copy(widgetSnapshot = existing.snapshot) }
            return
        }
        viewModelScope.launch {
            runCatching {
                repo.fetchForecast(
                    lat = homeDef.lat,
                    lon = homeDef.lon,
                    knownName = homeDef.name,
                    geoInfo = homeDef.geo,
                    settings = _uiState.value.settings
                )
            }.onSuccess { data ->
                repo.prefsStore.saveWeatherForWidget(data)
                WeatherClockWidgetProvider.updateAllWidgetTypes(appContext)
                _uiState.update { it.copy(widgetSnapshot = data) }
            }
        }
    }

    fun requestPinWidget(context: Context, tab: WidgetTab) {
        haptic(HapticStyle.MEDIUM)
        sfx(SfxType.CLICK)
        val mgr = AppWidgetManager.getInstance(context)
        if (!mgr.isRequestPinAppWidgetSupported) {
            showToast("当前桌面不支持自动添加，请长按桌面手动添加「像素天气」小组件")
            return
        }
        val providerClass = when (tab) {
            WidgetTab.CLOCK -> WeatherClockWidgetProvider::class.java
            WidgetTab.COMPACT -> WeatherCompactWidgetProvider::class.java
            WidgetTab.FORECAST -> WeatherForecastWidgetProvider::class.java
        }
        val cn = ComponentName(context, providerClass)
        val cbIntent = Intent(context, MainActivity::class.java)
        val pi = PendingIntent.getActivity(
            context,
            tab.ordinal + 50,
            cbIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val requested = mgr.requestPinAppWidget(cn, null, pi)
        if (requested) {
            showToast("已向桌面发起添加请求")
        } else {
            showToast("发起添加失败，请在桌面小组件列表中手动添加")
        }
    }

    fun sendTestNotification(context: Context) {
        haptic(HapticStyle.MEDIUM)
        sfx(SfxType.CLICK)
        val sent = WeatherNotificationHelper.sendTestNotification(context)
        if (sent) {
            showToast("测试通知已发送")
        } else {
            showToast("请先允许通知权限")
        }
    }

    // -------------------------------------------------------------------------
    // 地图模式交互（拖动、缩放、选点、图层开关、24h时间轴、搜索）
    // -------------------------------------------------------------------------
    fun onMapCameraMoved(lat: Double, lon: Double, zoom: Double) {
        _uiState.update {
            it.copy(
                mapCenterLat = lat.coerceIn(-82.0, 82.0),
                mapCenterLon = WeatherUtils.wrapLon180(lon),
                mapZoom = zoom.coerceIn(2.0, 14.0)
            )
        }
    }

    fun zoomMapBy(delta: Double) {
        haptic(HapticStyle.LIGHT)
        sfx(SfxType.CLICK)
        _uiState.update {
            it.copy(mapZoom = (it.mapZoom + delta).coerceIn(2.0, 14.0))
        }
    }

    fun resetMapToDefault() {
        haptic(HapticStyle.LIGHT)
        sfx(SfxType.SWITCH)
        val def = _uiState.value.settings.mapDefaultCity
        mapSearchJob?.cancel()
        _uiState.update {
            it.copy(
                mapLocation = def,
                mapCenterLat = def.lat,
                mapCenterLon = def.lon,
                mapZoom = (def.zoom ?: 5).toDouble(),
                mapSearchExpanded = false,
                mapSearchQuery = "",
                mapSearchResults = emptyList()
            )
        }
        loadCoordinates(def.lat, def.lon, def.name, def.geo)
    }

    fun onMapTap(lat: Double, lon: Double) {
        val wrappedLon = WeatherUtils.wrapLon180(lon)
        val clampedLat = lat.coerceIn(-85.0, 85.0)
        haptic(HapticStyle.LIGHT)
        sfx(SfxType.CLICK)
        val fallbackName = BuiltinCities.findNearestBuiltinCity(clampedLat, wrappedLon, 1.2)
            ?: WeatherUtils.formatCoords(clampedLat, wrappedLon)
        _uiState.update {
            it.copy(
                mapLocation = CityLocation(fallbackName, clampedLat, wrappedLon, zoom = it.mapZoom.toInt()),
                mapSearchResults = emptyList()
            )
        }
        loadCoordinates(clampedLat, wrappedLon, fallbackName)
        viewModelScope.launch {
            val geo = repo.reverseGeocode(clampedLat, wrappedLon, _uiState.value.settings)
            if (geo != null && geo.displayName.isNotEmpty()) {
                val cur = _uiState.value.currentLocation
                if (abs(cur.lat - clampedLat) < 0.01 && abs(cur.lon - wrappedLon) < 0.01) {
                    _uiState.update {
                        it.copy(
                            currentLocation = cur.copy(name = geo.displayName, geo = geo.toGeoInfo()),
                            mapLocation = CityLocation(geo.displayName, clampedLat, wrappedLon, zoom = it.mapZoom.toInt(), geo = geo.toGeoInfo())
                        )
                    }
                }
            }
        }
    }

    fun onMapCameraIdle(bounds: MapBounds) {
        if (_uiState.value.currentScreen != AppScreen.MAP) return
        mapIdleJob?.cancel()
        mapIdleJob = viewModelScope.launch {
            delay(350L)
            val st = _uiState.value
            if (st.mapLayers.temp) {
                val now = System.currentTimeMillis()
                val visibleCities = BuiltinCities.MAJOR_CITIES
                    .filter { bounds.contains(it.lat, it.lon) }
                    .take(22)
                val toFetch = visibleCities.filter { city ->
                    val existing = st.cityTempBadges[city.name]
                    existing == null || now - existing.fetchedAtMs > BuiltinCities.CITY_CACHE_TTL_MS
                }
                if (toFetch.isNotEmpty()) {
                    val fresh = repo.fetchCityTemps(toFetch, st.settings)
                    if (fresh.isNotEmpty()) {
                        _uiState.update { cur ->
                            cur.copy(cityTempBadges = cur.cityTempBadges + fresh)
                        }
                    }
                }
            }
            if (st.mapLayers.wind) {
                val grid = runCatching {
                    repo.fetchWindGrid(
                        latMin = bounds.south.coerceAtLeast(-80.0),
                        latMax = bounds.north.coerceAtMost(80.0),
                        lonMin = bounds.west,
                        lonMax = bounds.east,
                        hourOffset = st.selectedHourIdx
                    )
                }.getOrNull()
                if (grid != null) {
                    _uiState.update { it.copy(activeWindGrid = grid) }
                } else {
                    val curGrid = _uiState.value.activeWindGrid
                    if (curGrid != null &&
                        (curGrid.latMax < bounds.south || curGrid.latMin > bounds.north ||
                            curGrid.lonMax < bounds.west || curGrid.lonMin > bounds.east)
                    ) {
                        _uiState.update { it.copy(activeWindGrid = null) }
                    }
                }
            }
        }
    }

    fun selectMapCityBadge(city: CityLocation) {
        haptic(HapticStyle.LIGHT)
        sfx(SfxType.CLICK)
        _uiState.update {
            it.copy(mapLocation = city.copy(zoom = it.mapZoom.toInt()))
        }
        loadCoordinates(city.lat, city.lon, city.name, city.geo)
    }

    fun toggleMapLayer(layer: MapLayerType) {
        haptic(HapticStyle.LIGHT)
        sfx(SfxType.CLICK)
        _uiState.update { st ->
            val next = when (layer) {
                MapLayerType.TEMP -> st.mapLayers.copy(temp = !st.mapLayers.temp)
                MapLayerType.WIND -> st.mapLayers.copy(wind = !st.mapLayers.wind)
                MapLayerType.PRECIP -> st.mapLayers.copy(precip = !st.mapLayers.precip)
                MapLayerType.LIGHT -> st.mapLayers.copy(light = !st.mapLayers.light)
            }
            st.copy(mapLayers = next)
        }
    }

    fun selectHourIdx(idx: Int) {
        val total = _uiState.value.snapshot?.hourlySlices?.size ?: return
        if (total == 0) return
        val clamped = idx.coerceIn(0, total - 1)
        _uiState.update { it.copy(selectedHourIdx = clamped) }
    }

    fun toggleTimelinePlay() {
        val total = _uiState.value.snapshot?.hourlySlices?.size ?: 0
        if (total <= 1) return
        haptic(HapticStyle.LIGHT)
        sfx(SfxType.CLICK)
        if (_uiState.value.isPlayingTimeline) {
            stopTimelinePlay()
            return
        }
        _uiState.update { it.copy(isPlayingTimeline = true) }
        timelineJob?.cancel()
        timelineJob = viewModelScope.launch {
            while (_uiState.value.isPlayingTimeline) {
                delay(850L)
                val size = _uiState.value.snapshot?.hourlySlices?.size ?: break
                if (size <= 1) break
                _uiState.update { st ->
                    st.copy(selectedHourIdx = (st.selectedHourIdx + 1) % size)
                }
            }
        }
    }

    fun stopTimelinePlay() {
        timelineJob?.cancel()
        timelineJob = null
        if (_uiState.value.isPlayingTimeline) {
            _uiState.update { it.copy(isPlayingTimeline = false) }
        }
    }

    fun toggleMapDockExpanded() {
        haptic(HapticStyle.LIGHT)
        sfx(SfxType.CLICK)
        _uiState.update { it.copy(mapDockExpanded = !it.mapDockExpanded) }
    }

    fun toggleMapSearch() {
        haptic(HapticStyle.LIGHT)
        sfx(SfxType.CLICK)
        val opening = !_uiState.value.mapSearchExpanded
        if (!opening) {
            mapSearchJob?.cancel()
            _uiState.update {
                it.copy(
                    mapSearchExpanded = false,
                    mapSearchQuery = "",
                    mapSearchResults = emptyList()
                )
            }
        } else {
            _uiState.update { it.copy(mapSearchExpanded = true) }
        }
    }

    fun closeMapSearch() {
        mapSearchJob?.cancel()
        if (_uiState.value.mapSearchExpanded || _uiState.value.mapSearchQuery.isNotEmpty() || _uiState.value.mapSearchResults.isNotEmpty()) {
            _uiState.update {
                it.copy(
                    mapSearchExpanded = false,
                    mapSearchQuery = "",
                    mapSearchResults = emptyList()
                )
            }
        }
    }

    fun onMapSearchQueryChange(query: String) {
        _uiState.update { it.copy(mapSearchQuery = query) }
        mapSearchJob?.cancel()
        if (query.isBlank()) {
            _uiState.update { it.copy(mapSearchResults = emptyList()) }
            return
        }
        mapSearchJob = viewModelScope.launch {
            delay(260L)
            val res = repo.searchCities(query, _uiState.value.settings)
            _uiState.update { it.copy(mapSearchResults = res) }
        }
    }

    fun submitMapSearch() {
        val q = _uiState.value.mapSearchQuery.trim()
        if (q.isEmpty()) return
        mapSearchJob?.cancel()
        viewModelScope.launch {
            val res = repo.searchCities(q, _uiState.value.settings)
            if (res.isNotEmpty()) {
                selectMapSearchResult(res.first())
            } else {
                _uiState.update { it.copy(mapSearchResults = emptyList()) }
                showToast("未找到匹配城市")
            }
        }
    }

    fun selectMapSearchResult(item: CitySearchResult) {
        haptic(HapticStyle.LIGHT)
        sfx(SfxType.CLICK)
        val displayName = if (item.country.isNotEmpty() && item.country != "中国" && item.name != item.country) {
            "${item.name} · ${item.country}"
        } else {
            item.name
        }
        val geo = if (item.qqProvince.isNotEmpty() || item.qqCity.isNotEmpty()) {
            GeoInfo(province = item.qqProvince, city = item.qqCity)
        } else {
            null
        }
        _uiState.update {
            it.copy(
                mapSearchExpanded = false,
                mapSearchQuery = "",
                mapSearchResults = emptyList(),
                mapLocation = CityLocation(displayName, item.latitude, item.longitude, zoom = 9, geo = geo),
                mapCenterLat = item.latitude,
                mapCenterLon = item.longitude,
                mapZoom = 9.0
            )
        }
        loadCoordinates(item.latitude, item.longitude, displayName, geo)
    }

    companion object {
        fun factory(appContext: Context, container: com.pixel.meteo.AppContainer): ViewModelProvider.Factory =
            object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T {
                    return MainViewModel(
                        appContext = appContext.applicationContext,
                        repo = container.weatherRepository,
                        feedback = container.pixelFeedback,
                        locationHelper = container.locationHelper,
                        tileManager = container.mapTileManager
                    ) as T
                }
            }
    }
}
