package com.pixel.meteo.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pixel.meteo.core.designsystem.PixelButton
import com.pixel.meteo.core.designsystem.PixelCard
import com.pixel.meteo.core.designsystem.PixelColors
import com.pixel.meteo.core.designsystem.PixelInsetBox
import com.pixel.meteo.core.designsystem.PixelSectionHeader
import com.pixel.meteo.core.designsystem.PixelToastBanner
import com.pixel.meteo.core.designsystem.PressStartFont
import com.pixel.meteo.core.designsystem.ZpixFont
import com.pixel.meteo.core.feedback.HapticStyle
import com.pixel.meteo.core.feedback.SfxType
import com.pixel.meteo.core.format.WeatherFormatter
import com.pixel.meteo.core.pixel.PixelIcon
import com.pixel.meteo.data.city.BuiltinCities
import com.pixel.meteo.domain.calc.WeatherUtils
import com.pixel.meteo.domain.model.CityLocation
import com.pixel.meteo.domain.model.CitySearchResult
import com.pixel.meteo.domain.model.DataSource
import com.pixel.meteo.domain.model.FpsMode
import com.pixel.meteo.domain.model.GeoInfo
import com.pixel.meteo.domain.model.MapTileSource
import com.pixel.meteo.domain.model.TempUnit
import com.pixel.meteo.domain.model.TimeFormat
import com.pixel.meteo.domain.model.WeatherSnapshot
import com.pixel.meteo.domain.model.WidgetTheme
import com.pixel.meteo.domain.model.WindUnit
import com.pixel.meteo.ui.MainUiState
import com.pixel.meteo.ui.MainViewModel
import com.pixel.meteo.ui.WidgetTab
import kotlinx.coroutines.delay
import java.time.LocalDateTime
import java.util.Locale
import kotlin.math.abs

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(
    uiState: MainUiState,
    viewModel: MainViewModel,
    onEnsureNotificationPermission: (onGranted: () -> Unit) -> Unit
) {
    val context = LocalContext.current
    val settings = uiState.settings

    var qwHostDraft by remember(settings.qweatherHost) { mutableStateOf(settings.qweatherHost) }
    var qwKeyDraft by remember(settings.qweatherKey) { mutableStateOf(settings.qweatherKey) }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF101628))
            .safeDrawingPadding()
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 14.dp, vertical = 12.dp)
                .widthIn(max = 580.dp)
                .align(Alignment.TopCenter),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // 顶部栏
            PixelCard(contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        PixelIcon("settings", 18.dp)
                        Text(
                            text = "系统设置",
                            fontFamily = ZpixFont,
                            fontSize = 15.sp,
                            color = PixelColors.AccentGold
                        )
                    }
                    PixelButton(
                        onClick = { viewModel.navigateBackFromSettings() },
                        compact = true,
                        text = "← 返回"
                    )
                }
            }

            // 1. 默认城市设置
            PixelCard {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    PixelSectionHeader(title = "▸ 默认城市配置")

                    DefaultCityEditor(
                        title = "主页默认城市",
                        city = settings.homeDefaultCity,
                        query = uiState.settingsHomeQuery,
                        results = uiState.settingsHomeResults,
                        currentLoc = uiState.currentLocation,
                        onQueryChange = { viewModel.onSettingsCityQueryChange(true, it) },
                        onSelectCity = { viewModel.setHomeDefaultCity(it) }
                    )

                    DefaultCityEditor(
                        title = "地图默认中心城市",
                        city = settings.mapDefaultCity,
                        query = uiState.settingsMapQuery,
                        results = uiState.settingsMapResults,
                        currentLoc = uiState.currentLocation,
                        onQueryChange = { viewModel.onSettingsCityQueryChange(false, it) },
                        onSelectCity = { viewModel.setMapDefaultCity(it) }
                    )
                }
            }

            // 2. 单位与时间制式
            PixelCard {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    PixelSectionHeader(title = "▸ 单位与时间制式")

                    SegmentedSettingRow(
                        label = "温度单位",
                        options = listOf(TempUnit.C to "摄氏 °C", TempUnit.F to "华氏 °F"),
                        selected = settings.tempUnit,
                        onSelect = { unit ->
                            viewModel.haptic(HapticStyle.LIGHT)
                            viewModel.sfx(SfxType.CLICK)
                            viewModel.updateSettings { it.copy(tempUnit = unit) }
                        }
                    )

                    SegmentedSettingRow(
                        label = "风速单位",
                        options = listOf(
                            WindUnit.KMH to "km/h",
                            WindUnit.MS to "m/s",
                            WindUnit.MPH to "mph",
                            WindUnit.KN to "kt",
                            WindUnit.BFT to "蒲福风级"
                        ),
                        selected = settings.windUnit,
                        onSelect = { unit ->
                            viewModel.haptic(HapticStyle.LIGHT)
                            viewModel.sfx(SfxType.CLICK)
                            viewModel.updateSettings { it.copy(windUnit = unit) }
                        }
                    )

                    SegmentedSettingRow(
                        label = "时间制式",
                        options = listOf(TimeFormat.H24 to "24小时制", TimeFormat.H12 to "12小时制"),
                        selected = settings.timeFormat,
                        onSelect = { fmt ->
                            viewModel.haptic(HapticStyle.LIGHT)
                            viewModel.sfx(SfxType.CLICK)
                            viewModel.updateSettings { it.copy(timeFormat = fmt) }
                        }
                    )
                }
            }

            // 3. 数据源与地图底图
            PixelCard {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    PixelSectionHeader(title = "▸ 气象数据源 & 地图底图")

                    SegmentedSettingRow(
                        label = "气象数据源",
                        options = listOf(
                            DataSource.QQ to "腾讯天气",
                            DataSource.METNO to "挪威气象",
                            DataSource.QWEATHER to "和风天气",
                            DataSource.OPENMETEO to "Open-Meteo"
                        ),
                        selected = settings.dataSource,
                        onSelect = { ds ->
                            viewModel.haptic(HapticStyle.LIGHT)
                            viewModel.sfx(SfxType.CLICK)
                            viewModel.updateSettings(forceWidgetRefresh = true, reloadOnReturn = true) {
                                it.copy(dataSource = ds)
                            }
                        }
                    )

                    val dsHint = when (settings.dataSource) {
                        DataSource.QQ -> "腾讯天气：中国大陆免 Key 直连，支持国内城市实况、AQI、预警、24 小时与 7 日预报（海外自动回退挪威气象）。"
                        DataSource.METNO -> "挪威气象 (MET Norway)：全球免 Key 直连，覆盖全球经纬度与逐小时/7日预报，大陆通常可直连。"
                        DataSource.QWEATHER -> "和风天气：国内专业高精度气象源，支持分钟级降雨/预警/AQI（需填写个人免费版 Host 与 Key）。"
                        DataSource.OPENMETEO -> "Open-Meteo：国际开源全能气象源（支持风场网格、15分钟降水与全球 AQI），部分大陆网络可能无法直连。"
                    }
                    Text(
                        text = dsHint,
                        fontFamily = ZpixFont,
                        fontSize = 10.sp,
                        color = PixelColors.TextMuted,
                        lineHeight = 15.sp
                    )

                    if (settings.dataSource == DataSource.QWEATHER) {
                        PixelInsetBox(modifier = Modifier.fillMaxWidth()) {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text("和风 API Host (不含 https://)", fontFamily = ZpixFont, fontSize = 10.sp, color = PixelColors.AccentCyan)
                                PixelTextInputRow(
                                    value = qwHostDraft,
                                    placeholder = "例如 devapi.qweather.com 或专属 Host",
                                    onValueChange = { qwHostDraft = it }
                                )
                                Text("和风 API Key", fontFamily = ZpixFont, fontSize = 10.sp, color = PixelColors.AccentCyan)
                                PixelTextInputRow(
                                    value = qwKeyDraft,
                                    placeholder = "填写 X-QW-Api-Key",
                                    onValueChange = { qwKeyDraft = it }
                                )
                                PixelButton(
                                    onClick = {
                                        viewModel.haptic(HapticStyle.MEDIUM)
                                        viewModel.sfx(SfxType.CLICK)
                                        viewModel.updateSettings(forceWidgetRefresh = true, reloadOnReturn = true) {
                                            it.copy(
                                                qweatherHost = qwHostDraft.trim(),
                                                qweatherKey = qwKeyDraft.trim()
                                            )
                                        }
                                        viewModel.showToast("和风天气配置已保存")
                                    },
                                    compact = true,
                                    active = true,
                                    text = "保存和风配置"
                                )
                            }
                        }
                    }

                    SegmentedSettingRow(
                        label = "地图底图源（Phase 4 地图启用）",
                        options = listOf(
                            MapTileSource.AMAP to "高德地图",
                            MapTileSource.ESRI to "Esri 街景",
                            MapTileSource.OSM to "OSM"
                        ),
                        selected = settings.mapTileSource,
                        onSelect = { tile ->
                            viewModel.haptic(HapticStyle.LIGHT)
                            viewModel.sfx(SfxType.CLICK)
                            viewModel.updateSettings { it.copy(mapTileSource = tile) }
                        }
                    )
                }
            }

            // 4. 定位、性能与反馈
            PixelCard {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    PixelSectionHeader(title = "▸ 定位、性能与反馈")

                    ToggleSettingRow(
                        title = "启动时自动 GPS 定位",
                        subtitle = "冷启动先秒开默认城市，随后后台定位更新",
                        checked = settings.autoGps,
                        onToggle = {
                            viewModel.haptic(HapticStyle.LIGHT)
                            viewModel.sfx(SfxType.CLICK)
                            viewModel.updateSettings { it.copy(autoGps = !it.autoGps) }
                        }
                    )

                    SegmentedSettingRow(
                        label = "像素天空动画帧率",
                        options = listOf(
                            FpsMode.FPS60 to "60 FPS",
                            FpsMode.FPS30 to "30 FPS",
                            FpsMode.FPS15 to "15 FPS",
                            FpsMode.STATIC to "静止省电"
                        ),
                        selected = settings.fpsMode,
                        onSelect = { fps ->
                            viewModel.haptic(HapticStyle.LIGHT)
                            viewModel.sfx(SfxType.CLICK)
                            viewModel.updateSettings { it.copy(fpsMode = fps) }
                        }
                    )

                    ToggleSettingRow(
                        title = "触觉震动反馈",
                        subtitle = "切换城市、点击芯片与下拉刷新时提供短震动",
                        checked = settings.hapticsEnabled,
                        onToggle = {
                            val next = !settings.hapticsEnabled
                            viewModel.updateSettings { it.copy(hapticsEnabled = next) }
                            if (next) viewModel.haptic(HapticStyle.LIGHT)
                        }
                    )

                    ToggleSettingRow(
                        title = "8-bit 掌机音效",
                        subtitle = "交互按键与刷新完成时播放怀旧合成音",
                        checked = settings.sfxEnabled,
                        onToggle = {
                            val next = !settings.sfxEnabled
                            viewModel.updateSettings { it.copy(sfxEnabled = next) }
                            if (next) viewModel.sfx(SfxType.SWITCH)
                        }
                    )
                }
            }

            // 5. 桌面小组件家族预览与主题
            PixelCard {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    PixelSectionHeader(title = "▸ 桌面小组件家族 & 主题")

                    SegmentedSettingRow(
                        label = "小组件规格",
                        options = listOf(
                            WidgetTab.CLOCK to "4×2 时钟",
                            WidgetTab.COMPACT to "2×2 极简",
                            WidgetTab.FORECAST to "4×2 5日"
                        ),
                        selected = uiState.activeWidgetTab,
                        onSelect = { viewModel.selectWidgetTab(it) }
                    )

                    Text(
                        text = uiState.activeWidgetTab.specBadge,
                        fontFamily = ZpixFont,
                        fontSize = 10.sp,
                        color = PixelColors.AccentCyan
                    )

                    SegmentedSettingRow(
                        label = "小组件外观主题",
                        options = listOf(
                            WidgetTheme.CLASSIC to "经典",
                            WidgetTheme.TRANSLUCENT to "半透",
                            WidgetTheme.CLEAR to "透明",
                            WidgetTheme.GAMEBOY to "GameBoy"
                        ),
                        selected = settings.widgetTheme,
                        onSelect = { theme ->
                            viewModel.haptic(HapticStyle.LIGHT)
                            viewModel.sfx(SfxType.CLICK)
                            viewModel.updateSettings { it.copy(widgetTheme = theme) }
                        }
                    )

                    WidgetPreviewStage(
                        tab = uiState.activeWidgetTab,
                        theme = settings.widgetTheme,
                        cityName = settings.homeDefaultCity.name,
                        snapshot = uiState.widgetSnapshot ?: uiState.snapshot,
                        tempUnit = settings.tempUnit,
                        windUnit = settings.windUnit,
                        timeFormat = settings.timeFormat
                    )

                    PixelButton(
                        onClick = { viewModel.requestPinWidget(context, uiState.activeWidgetTab) },
                        active = true,
                        text = "添加到桌面 (${uiState.activeWidgetTab.specBadge.substringBefore(" ")})"
                    )
                }
            }

            // 6. 通知推送管理
            PixelCard {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    PixelSectionHeader(title = "▸ 通知推送管理")

                    ToggleSettingRow(
                        title = "常驻天气状态栏",
                        subtitle = "在通知栏常驻显示当前默认城市实况天气",
                        checked = settings.notifOngoing,
                        onToggle = {
                            if (!settings.notifOngoing) {
                                onEnsureNotificationPermission {
                                    viewModel.updateSettings { it.copy(notifOngoing = true) }
                                }
                            } else {
                                viewModel.updateSettings { it.copy(notifOngoing = false) }
                            }
                        }
                    )

                    ToggleSettingRow(
                        title = "恶劣天气灾害预警",
                        subtitle = "后台检测到气象灾害预警时高优先级推送",
                        checked = settings.notifAlerts,
                        onToggle = {
                            if (!settings.notifAlerts) {
                                onEnsureNotificationPermission {
                                    viewModel.updateSettings { it.copy(notifAlerts = true) }
                                }
                            } else {
                                viewModel.updateSettings { it.copy(notifAlerts = false) }
                            }
                        }
                    )

                    ToggleSettingRow(
                        title = "出门前降雨提醒",
                        subtitle = "未来 2-3 小时存在降水时提醒带伞（3小时防骚扰）",
                        checked = settings.notifRain,
                        onToggle = {
                            if (!settings.notifRain) {
                                onEnsureNotificationPermission {
                                    viewModel.updateSettings { it.copy(notifRain = true) }
                                }
                            } else {
                                viewModel.updateSettings { it.copy(notifRain = false) }
                            }
                        }
                    )

                    ToggleSettingRow(
                        title = "每日早晚通勤简报",
                        subtitle = "早 7-9 点 / 晚 19-21 点推送温差穿衣简报",
                        checked = settings.notifBriefing,
                        onToggle = {
                            if (!settings.notifBriefing) {
                                onEnsureNotificationPermission {
                                    viewModel.updateSettings { it.copy(notifBriefing = true) }
                                }
                            } else {
                                viewModel.updateSettings { it.copy(notifBriefing = false) }
                            }
                        }
                    )

                    PixelButton(
                        onClick = {
                            onEnsureNotificationPermission {
                                viewModel.sendTestNotification(context)
                            }
                        },
                        leadingIcon = { PixelIcon("bell", 14.dp) },
                        text = "发送测试通知"
                    )
                }
            }

            // 7. 重置默认设置
            PixelButton(
                onClick = { viewModel.resetSettings() },
                warn = true,
                text = "恢复默认设置",
                modifier = Modifier.fillMaxWidth()
            )

            Spacer(modifier = Modifier.height(20.dp))
        }

        val toast = uiState.toastMessage
        if (!toast.isNullOrEmpty()) {
            PixelToastBanner(
                message = toast,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 18.dp, start = 16.dp, end = 16.dp)
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DefaultCityEditor(
    title: String,
    city: CityLocation,
    query: String,
    results: List<CitySearchResult>,
    currentLoc: CityLocation,
    onQueryChange: (String) -> Unit,
    onSelectCity: (CityLocation) -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(Color(0xB80E1322), RectangleShape)
            .border(2.dp, PixelColors.BevelDark, RectangleShape)
            .padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(title, fontFamily = ZpixFont, fontSize = 12.sp, color = PixelColors.TextMain)
            PixelButton(
                onClick = { onSelectCity(currentLoc) },
                compact = true,
                text = "用当前城市"
            )
        }

        PixelInsetBox(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("★ ${city.name}", fontFamily = ZpixFont, fontSize = 11.sp, color = PixelColors.AccentGold)
                Text(WeatherUtils.formatCoords(city.lat, city.lon), fontFamily = ZpixFont, fontSize = 10.sp, color = PixelColors.TextMuted)
            }
        }

        PixelTextInputRow(
            value = query,
            placeholder = "搜索更换默认城市...",
            onValueChange = onQueryChange
        )

        if (results.isNotEmpty()) {
            PixelInsetBox(modifier = Modifier.fillMaxWidth(), contentPadding = PaddingValues(4.dp)) {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    results.forEach { item ->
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
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    onSelectCity(CityLocation(displayName, item.latitude, item.longitude, geo = geo))
                                }
                                .padding(horizontal = 8.dp, vertical = 5.dp),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(item.name, fontFamily = ZpixFont, fontSize = 11.sp, color = PixelColors.TextMain)
                            Text(listOf(item.admin1, item.country).filter { it.isNotEmpty() }.joinToString(" · "), fontFamily = ZpixFont, fontSize = 10.sp, color = PixelColors.TextMuted)
                        }
                    }
                }
            }
        }

        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            BuiltinCities.QUICK_CITIES.forEach { qc ->
                val isMatch = abs(qc.lat - city.lat) < 0.25 && abs(qc.lon - city.lon) < 0.25
                PixelButton(
                    onClick = { onSelectCity(qc) },
                    compact = true,
                    active = isMatch,
                    text = qc.name
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun <T> SegmentedSettingRow(
    label: String,
    options: List<Pair<T, String>>,
    selected: T,
    onSelect: (T) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(label, fontFamily = ZpixFont, fontSize = 11.sp, color = PixelColors.TextMain)
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            options.forEach { (value, text) ->
                PixelButton(
                    onClick = { onSelect(value) },
                    compact = true,
                    active = value == selected,
                    text = text
                )
            }
        }
    }
}

@Composable
private fun ToggleSettingRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onToggle: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(PixelColors.BgInset, RectangleShape)
            .border(2.dp, PixelColors.BevelDark, RectangleShape)
            .padding(horizontal = 10.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(
            modifier = Modifier
                .weight(1f)
                .padding(end = 10.dp),
            verticalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            Text(title, fontFamily = ZpixFont, fontSize = 11.sp, color = PixelColors.TextMain)
            Text(subtitle, fontFamily = ZpixFont, fontSize = 10.sp, color = PixelColors.TextMuted)
        }
        PixelButton(
            onClick = onToggle,
            compact = true,
            active = checked,
            text = if (checked) "已开启" else "已关闭"
        )
    }
}

@Composable
private fun PixelTextInputRow(
    value: String,
    placeholder: String,
    onValueChange: (String) -> Unit
) {
    PixelInsetBox(
        modifier = Modifier.fillMaxWidth(),
        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 7.dp)
    ) {
        Box(modifier = Modifier.fillMaxWidth()) {
            if (value.isEmpty()) {
                Text(
                    text = placeholder,
                    fontFamily = ZpixFont,
                    fontSize = 11.sp,
                    color = PixelColors.TextDim,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            BasicTextField(
                value = value,
                onValueChange = onValueChange,
                singleLine = true,
                textStyle = TextStyle(
                    fontFamily = ZpixFont,
                    fontSize = 11.sp,
                    color = PixelColors.TextMain
                ),
                cursorBrush = SolidColor(PixelColors.AccentGold),
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

@Composable
private fun WidgetPreviewStage(
    tab: WidgetTab,
    theme: WidgetTheme,
    cityName: String,
    snapshot: WeatherSnapshot?,
    tempUnit: TempUnit,
    windUnit: WindUnit,
    timeFormat: TimeFormat
) {
    var clockTick by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(tab) {
        while (true) {
            clockTick = System.currentTimeMillis()
            delay(1000L)
        }
    }
    val now = remember(clockTick) { LocalDateTime.now() }
    val weekNames = arrayOf("星期一", "星期二", "星期三", "星期四", "星期五", "星期六", "星期日")
    val dateStr = String.format(Locale.US, "%02d月%02d日 %s", now.monthValue, now.dayOfMonth, weekNames[now.dayOfWeek.value - 1])
    val timeStr = if (timeFormat == TimeFormat.H12) {
        val h12 = if (now.hour % 12 == 0) 12 else now.hour % 12
        val period = if (now.hour >= 12) "PM" else "AM"
        String.format(Locale.US, "%02d:%02d %s", h12, now.minute, period)
    } else {
        String.format(Locale.US, "%02d:%02d", now.hour, now.minute)
    }

    val (frameBg, frameBorder) = when (theme) {
        WidgetTheme.CLASSIC -> PixelColors.BgPanel to PixelColors.BevelLight
        WidgetTheme.TRANSLUCENT -> Color(0x9E1E2436) to PixelColors.BevelLight
        WidgetTheme.CLEAR -> Color(0x57101624) to Color(0x8C9AA8C7)
        WidgetTheme.GAMEBOY -> Color(0xFF16261E) to PixelColors.AccentCyan
    }

    val shortName = WeatherFormatter.shortCityName(cityName)
    val cur = snapshot?.current
    val today = snapshot?.daily?.firstOrNull()
    val meta = cur?.let { WeatherUtils.getWeatherMeta(it.weatherCode, it.isDay) }
    val tempStr = cur?.let { WeatherFormatter.formatTemp(it.temperature2m, tempUnit, 0, true) } ?: "--${WeatherFormatter.getTempUnitSymbol(tempUnit)}"
    val tempShort = cur?.let { WeatherFormatter.formatTemp(it.temperature2m, tempUnit, 0, false) } ?: "--°"
    val tempCol = cur?.let { Color(WeatherUtils.getTempColorInt(it.temperature2m)) } ?: PixelColors.AccentGold
    val rangeTxt = if (today != null) {
        "${WeatherFormatter.formatTemp(today.tempMin, tempUnit, 0, false)}/${WeatherFormatter.formatTemp(today.tempMax, tempUnit, 0, false)}"
    } else {
        "--/--"
    }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .background(Color(0xFF121829), RectangleShape)
            .border(2.dp, PixelColors.BevelDark, RectangleShape)
            .padding(12.dp),
        contentAlignment = Alignment.Center
    ) {
        when (tab) {
            WidgetTab.CLOCK -> {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(frameBg, RectangleShape)
                        .border(2.dp, frameBorder, RectangleShape)
                        .padding(12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(timeStr, fontFamily = PressStartFont, fontSize = 18.sp, color = PixelColors.TextMain)
                        Text(dateStr, fontFamily = ZpixFont, fontSize = 10.sp, color = PixelColors.TextMuted)
                    }
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        PixelIcon(meta?.icon ?: "clear-day", 30.dp)
                        Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(tempStr, fontFamily = ZpixFont, fontSize = 16.sp, color = tempCol)
                            val desc = if (cur != null && meta != null) {
                                "${meta.label} · ${WeatherFormatter.formatWindSpeed(cur.windSpeed10m, windUnit)}"
                            } else {
                                "等待同步"
                            }
                            Text(desc, fontFamily = ZpixFont, fontSize = 9.sp, color = PixelColors.TextMuted)
                            Text("$shortName · $rangeTxt", fontFamily = ZpixFont, fontSize = 9.sp, color = PixelColors.AccentCyan)
                        }
                    }
                }
            }

            WidgetTab.COMPACT -> {
                Column(
                    modifier = Modifier
                        .width(184.dp)
                        .background(frameBg, RectangleShape)
                        .border(2.dp, frameBorder, RectangleShape)
                        .padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(shortName, fontFamily = ZpixFont, fontSize = 11.sp, color = PixelColors.AccentCyan)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        PixelIcon(meta?.icon ?: "clear-day", 34.dp)
                        Text(tempShort, fontFamily = PressStartFont, fontSize = 18.sp, color = tempCol)
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(meta?.label ?: "同步中", fontFamily = ZpixFont, fontSize = 10.sp, color = PixelColors.TextMuted)
                        Text(rangeTxt, fontFamily = ZpixFont, fontSize = 10.sp, color = PixelColors.TextMuted)
                    }
                }
            }

            WidgetTab.FORECAST -> {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(frameBg, RectangleShape)
                        .border(2.dp, frameBorder, RectangleShape)
                        .padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("$shortName · ${meta?.label ?: "同步中"}", fontFamily = ZpixFont, fontSize = 11.sp, color = PixelColors.AccentCyan)
                        Text(tempStr, fontFamily = ZpixFont, fontSize = 14.sp, color = tempCol)
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        val days = snapshot?.daily?.take(5).orEmpty()
                        for (i in 0 until 5) {
                            val d = days.getOrNull(i)
                            val dMeta = d?.let { WeatherUtils.getWeatherMeta(it.weatherCode, 1) }
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(3.dp)
                            ) {
                                Text(d?.let { WeatherUtils.formatDayLabel(it.date, i) } ?: "+${i}d", fontFamily = ZpixFont, fontSize = 9.sp, color = PixelColors.TextMuted)
                                PixelIcon(dMeta?.icon ?: "cloudy", 20.dp)
                                Text(d?.let { WeatherFormatter.formatTemp(it.tempMax, tempUnit, 0, false) } ?: "--°", fontFamily = ZpixFont, fontSize = 10.sp, color = PixelColors.AccentGold)
                                Text(d?.let { WeatherFormatter.formatTemp(it.tempMin, tempUnit, 0, false) } ?: "--°", fontFamily = ZpixFont, fontSize = 10.sp, color = PixelColors.AccentCyan)
                            }
                        }
                    }
                }
            }
        }
    }
}
