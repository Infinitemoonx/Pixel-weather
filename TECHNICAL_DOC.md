# 像素天气 (Pixel Weather) 技术开发指南

> 本文档面向需要快速理解项目结构、架构设计、核心链路与修改规范的开发者 / AI Agent。所有路径、符号、常量与行为均基于当前代码库实测核对。

---

## 1. 项目总览与快速上手

### 1.1 基本信息

| 项目属性 | 配置详情 |
| --- | --- |
| 应用名称 | 像素天气 (`Pixel Weather`) |
| Application ID / 包名 | `com.pixel.meteo` |
| 技术栈 | 纯原生 **Kotlin + Jetpack Compose + Material3**（无 WebView / 混合框架残留） |
| 版本信息 | `versionCode = 2` · `versionName = "2.0.0"` |
| SDK 兼容性 | `minSdk = 29` (Android 10) · `compileSdk = 36` · `targetSdk = 36` |
| 工具链 | `AGP 8.13.2` · `Kotlin 2.3.10` · `JVM 17` · `Compose BOM 2026.02.01` |

### 1.2 核心依赖（`android/gradle/libs.versions.toml`）

- **UI 与生命周期**：`androidx-activity-compose (1.9.3)`、`androidx-core-splashscreen (1.0.1)`、`androidx-compose-*`（Foundation / UI / Graphics / Material3）、`androidx-lifecycle-runtime-ktx / runtime-compose / viewmodel-compose (2.8.7)`
- **网络与序列化**：`okhttp (4.12.0)`、`kotlinx-serialization-json (1.8.1)`
- **异步与后台**：`kotlinx-coroutines-android (1.9.0)`、`androidx-work-runtime-ktx (2.10.0)`
- **测试**：`junit (4.13.2)`、`kotlinx-coroutines-test (1.9.0)`

### 1.3 构建与验证命令

所有 Gradle 命令均在 `android/` 目录下执行：

```powershell
# Windows PowerShell：运行全部 JVM 单元测试并构建 Debug APK
cd android; .\gradlew.bat testDebugUnitTest assembleDebug
```

```bash
# macOS / Linux / Git Bash
cd android && ./gradlew testDebugUnitTest assembleDebug
```

- **仅运行单元测试**：`.\gradlew.bat testDebugUnitTest`
- **构建 Release APK**：`.\gradlew.bat assembleRelease`（启用 `isMinifyEnabled = true` 与 `isShrinkResources = true`，签名配置读取 `android/keystore.properties` 及 `android/app/pixel-meteo-release.jks`，R8 混淆规则见 `android/app/proguard-rules.pro`）。

---

## 2. 整体架构与依赖装配

### 2.1 分层架构图

```mermaid
flowchart TD
    App["PixelWeatherApp (AppContainer)"] --> MainAct["MainActivity (权限与BackHandler)"]
    MainAct --> VM["MainViewModel (StateFlow&lt;MainUiState&gt;)"]
    VM --> HomeUI["HomeScreen + PixelSkyCanvas"]
    VM --> MapUI["MapScreen + MapWeatherFxLayer + MapTileManager"]
    VM --> SettingsUI["SettingsScreen"]

    VM --> Repo["WeatherRepository"]
    VM --> Loc["NativeLocationHelper (LocationManager + Geocoder)"]
    VM --> Fb["PixelFeedback (Vibrator + AudioTrack)"]

    Repo --> Prefs["WeatherPrefsStore (SharedPreferences)"]
    Repo --> Geo["GeocodingApi (原生Geocoder / BDC / Nominatim / 和风)"]
    Repo --> QQ["QqWeatherApi (腾讯天气)"]
    Repo --> MetNo["MetNoWeatherApi (挪威气象)"]
    Repo --> QW["QWeatherApi (和风天气)"]
    Repo --> OM["OpenMeteoApi (Open-Meteo)"]

    QQ --> Builder["WeatherSnapshotBuilder"]
    MetNo --> Builder
    QW --> Builder
    OM --> Builder

    Worker["WeatherSyncWorker (30min周期)"] --> Repo
    Worker --> Widgets["3款桌面小组件 Provider"]
    Worker --> Notif["WeatherNotificationHelper"]
    NotifRecv["NotificationRefreshReceiver"] --> Repo
```

### 2.2 依赖注入（手工容器）

项目未使用 Hilt / Koin，而是在 `android/app/src/main/java/com/pixel/meteo/PixelWeatherApp.kt` 中通过 `AppContainer` 集中装配单例：

- `httpClient`: `HttpClient`（OkHttp + `kotlinx.serialization.json.Json`）
- `prefsStore`: `WeatherPrefsStore(application)`
- `pixelFeedback`: `PixelFeedback(application)`
- `locationHelper`: `NativeLocationHelper(application)`
- `mapTileManager`: `MapTileManager()`
- `geocodingApi`: `GeocodingApi(httpClient, locationHelper::reverseGeocodeNative)`
- `metNoWeatherApi`: `MetNoWeatherApi(httpClient)`
- `qqWeatherApi`: `QqWeatherApi(httpClient, geocodingApi, metNoWeatherApi)`
- `qWeatherApi`: `QWeatherApi(httpClient)`
- `openMeteoApi`: `OpenMeteoApi(httpClient)`
- `weatherRepository`: `WeatherRepository(...)`

`PixelWeatherApp.onCreate()` 初始化 `container` 后立即调用：
1. `WeatherNotificationHelper.ensureChannels(this)`
2. `WeatherSyncWorker.syncSchedule(this)`

### 2.3 页面导航与权限模型

- **单 Activity 多页面**：`MainActivity` 订阅 `MainViewModel.uiState`，通过枚举 `AppScreen { HOME, MAP, SETTINGS }` 切换界面，无 Navigation Compose 路由栈。
  - 从 `MAP` 或 `HOME` 跳到 `SETTINGS` 会记录 `prevScreen`，通过 `navigateBackFromSettings()` 与系统返回键 `BackHandler` 回到上一页。
  - 在 `SETTINGS` 修改 `homeDefaultCity`、`dataSource`、`qweatherHost/Key` 或重置设置时设置 `forceReloadOnReturn = true`，返回 `HOME` 或切到 `MAP` 时自动重新拉取。
- **动态权限**：
  - 定位权限：`ACCESS_FINE_LOCATION` + `ACCESS_COARSE_LOCATION`（`MainActivity.locationPermissionLauncher`），授权后触发 `viewModel.triggerGpsLocate(silent = false)`。
  - 通知权限：Android 13+ (`Build.VERSION_CODES.TIRAMISU`) 请求 `POST_NOTIFICATIONS`（`MainActivity.notificationPermissionLauncher`），授权后执行挂起的 `pendingNotifAction`。

---

## 3. 完整代码与资源索引

### 3.1 Kotlin 源码索引（共 33 个文件，位于 `android/app/src/main/java/com/pixel/meteo/`）

#### 应用入口、小组件与后台同步（根目录 `com.pixel.meteo`）

| 文件 | 核心类/对象 | 主要职责 |
| --- | --- | --- |
| `PixelWeatherApp.kt` | `AppContainer`, `PixelWeatherApp` | 全局单例依赖装配、创建通知渠道、调度 WorkManager |
| `MainActivity.kt` | `MainActivity` | `installSplashScreen()`、`enableEdgeToEdge()`、权限请求与 Compose 根视图 |
| `WeatherClockWidgetProvider.kt` | `WeatherClockWidgetProvider` | 4×2 像素天气时钟小组件，兼任统一刷新入口 `updateAllWidgetTypes()` 与 `fetchWeatherAsync()` |
| `WeatherCompactWidgetProvider.kt` | `WeatherCompactWidgetProvider` | 2×2 极简实况方块小组件 |
| `WeatherForecastWidgetProvider.kt` | `WeatherForecastWidgetProvider` | 4×2 未来 5 日趋势小组件 |
| `WeatherNotificationHelper.kt` | `WeatherNotificationHelper` | 3 个通知渠道管理，常驻状态栏、灾害预警、3h 防骚扰临雨提醒、早晚通勤简报与测试通知 |
| `WeatherSyncWorker.kt` | `WeatherSyncWorker` | `CoroutineWorker`，30 分钟周期后台同步（仅在存在小组件或开启任意通知时入队） |
| `NotificationRefreshReceiver.kt` | `NotificationRefreshReceiver` | 响应常驻通知栏「刷新天气」按钮广播 `com.pixel.meteo.ACTION_NOTIF_REFRESH` |

#### 核心基础设施（`core/`）

| 文件 | 核心类/对象 | 主要职责 |
| --- | --- | --- |
| `core/designsystem/PixelTheme.kt` | `PixelColors`, `PixelWeatherTheme`, `PixelCard`, `PixelInsetBox`, `PixelButton`, `PixelSectionHeader`, `PixelStatusPill`, `PixelToastBanner` | 16-bit 严格零圆角像素 UI 原语、硬偏移阴影与内斜角高光边框 |
| `core/pixel/PixelIcons.kt` | `PixelIcons`, `PixelIcon`, `MiniLightPhaseIcon` | 36+ 枚 16×16 字符矩阵图标、4 枚 8×8 昼夜相图标与内存位图缓存 |
| `core/feedback/PixelFeedback.kt` | `PixelFeedback`, `HapticStyle`, `SfxType` | `VibrationEffect` 触觉反馈 + `AudioTrack` 实时方波/三角波 8-bit 音效合成 |
| `core/format/WeatherFormatter.kt` | `WeatherFormatter` | 温度/风速/时间制式格式化、`shortCityName()`（智能提取区/县/县级市短名） |
| `core/location/NativeLocationHelper.kt` | `NativeLocationHelper`, `NativeLocationResult` | 多 Provider 并发定位（Fused/Network/GPS）+ 系统原生 `Geocoder` 逆地理编码 |

#### 领域模型与天文/气象计算（`domain/`）

| 文件 | 核心类/对象 | 主要职责 |
| --- | --- | --- |
| `domain/model/WeatherModels.kt` | `UserSettings`, `SavedCity`, `CityLocation`, `GeoInfo`, `WeatherSnapshot`, `HourlySlice`, `DailyForecastItem`, `WeatherExtras`, `CachedWeatherEntry`, `ReverseGeocodeResult`, `WindGrid`, 各配置枚举 | 全局不可变数据模型（含 `@Serializable` 定义） |
| `domain/calc/WeatherUtils.kt` | `WeatherUtils` | 太阳直射点与高度角、晨昏线光相、日出日落、月相、体感/露点/UV 估算、AQI/UV 元数据、RPG 状态 Buff 生成、CMA/MET/和风天气码转 WMO、腾讯风力/风向解析 |

#### 数据层与网络适配（`data/`）

| 文件 | 核心类/对象 | 主要职责 |
| --- | --- | --- |
| `data/city/BuiltinCities.kt` | `BuiltinCities`, `BuiltinCityEntry`, `MapTileConfig` | ~76 个国内外内置城市库（支持中文/拼音别名搜索）、`findBuiltinChinaCity` 与 `findBuiltinChinaCityByName`、高德/Esri/OSM 瓦片配置 |
| `data/local/WeatherPrefsStore.kt` | `WeatherPrefsStore` | 基于 `pixel_meteo_widget_prefs` 的设置持久化（JSON + 旧版标量双写）、收藏城市列表、最多 12 城市离线缓存、小组件/通知快照读写 |
| `data/remote/HttpClient.kt` | `HttpClient` 及内部 JSON 扩展 | OkHttp 客户端（默认 8s 超时，支持单次覆盖）与安全 `JsonElement` 扩展 |
| `data/remote/GeocodingApi.kt` | `GeocodingApi` | 统一城市搜索 + 逆地理编码（和风 / 原生 Geocoder / BigDataCloud / Nominatim / 内置兜底） |
| `data/remote/QqWeatherApi.kt` | `QqWeatherApi` | 腾讯天气 `wis.qq.com` 适配（支持 `county` 区县查询与市级 `air|index` 静默补拉，海外自动回退挪威气象） |
| `data/remote/MetNoWeatherApi.kt` | `MetNoWeatherApi` | 挪威气象 `api.met.no` 全球免 Key 适配 |
| `data/remote/QWeatherApi.kt` | `QWeatherApi` | 和风天气 v7 适配（并发拉取 `now/24h/7d/warning/air/minutely`） |
| `data/remote/OpenMeteoApi.kt` | `OpenMeteoApi` | Open-Meteo 适配（实况/预报/15 分钟降水/美标 AQI/地图 5×4 风场网格/城市批量温度） |
| `data/remote/WeatherSnapshotBuilder.kt` | `WeatherSnapshotBuilder`, `RawHourlyArrays` | 统一构建 `WeatherSnapshot`（补齐 UV/露点/AQI 标签、24h 光照切片、2h 短临降水兜底） |
| `data/repository/WeatherRepository.kt` | `WeatherRepository`, `BackgroundSyncResult` | 数据源路由与降级策略、搜索/逆地理解析代理、地图城市批拉、后台同步 |

#### 界面层（`ui/`）

| 文件 | 核心类/对象 | 主要职责 |
| --- | --- | --- |
| `ui/MainViewModel.kt` | `MainViewModel`, `MainUiState`, `AppScreen`, `WidgetTab` | 全局唯一状态源与业务调度中心 |
| `ui/home/HomeScreen.kt` | `HomeScreen` 等内部 Composable | 主页（顶栏、搜索与快捷城市、Hero 横滑区、预警横幅、2h 短临、RPG Buff、24h、7日、天象、8 项扩展指标、城市管理弹窗） |
| `ui/home/PixelSkyCanvas.kt` | `PixelSkyCanvas` | 1/4 逻辑像素天空背景引擎（Bayer 4×4 抖动渐变、太阳/月相、星空、云朵、雨雪闪电） |
| `ui/map/MapScreen.kt` | `MapScreen` 等内部 Composable | 交互地图（瓦片渲染、双指缩放/平移/点选、城市温度气泡、顶部 HUD、底部 24h 时间轴与 7 日条） |
| `ui/map/MapTileManager.kt` | `MapTileManager` | 瓦片异步下载、112 格 `LruCache`、主备瓦片源自动容灾（高德 ↔ Esri） |
| `ui/map/MapWeatherFxLayer.kt` | `MapWeatherFxLayer` | 地图离屏 Bayer 晨昏线光照、双线性插值 140 风场粒子流线（RK2 积分）、降水/闪电与雷达脉冲环 |
| `ui/map/WebMercatorProjection.kt` | `WebMercatorProjection`, `MapBounds`, `ScreenPoint`, `GeoPoint` | Web Mercator 坐标正反变换与跨 ±180° 经线视野计算 |
| `ui/settings/SettingsScreen.kt` | `SettingsScreen` 等内部 Composable | 默认城市、单位制式、4 数据源与和风配置、底图源、定位/帧率/反馈、3 款小组件实时预览与 Pin、4 类通知开关 |

### 3.2 关键资源与配置文件（`android/app/src/main/`）

- `AndroidManifest.xml`：声明权限 `INTERNET`、`ACCESS_NETWORK_STATE`、`ACCESS_COARSE_LOCATION`、`ACCESS_FINE_LOCATION`、`POST_NOTIFICATIONS`、`VIBRATE`；注册 `MainActivity`（`singleTask`）、3 个 `AppWidgetProvider`、`NotificationRefreshReceiver` 和 `FileProvider`。
- `res/font/`：`zpix.ttf`（中文像素字体）、`press_start_2p.ttf`（英文/数字大号像素字体）。
- `res/layout/`：`widget_weather_clock.xml`、`widget_weather_compact.xml`、`widget_weather_forecast.xml`。
- `res/xml/` & `res/xml-v31/`：三款小组件的 `AppWidgetProviderInfo` 配置与 `file_paths.xml`。
- `res/drawable/`：11 个小组件用 `ic_pixel_*.xml` 矢量天气图标、`ic_pixel_refresh.xml`、`widget_pixel_bg*.xml`（4 套主题背景）、`splash.png`。

### 3.3 单元测试套件（`android/app/src/test/java/com/pixel/meteo/`，共 20 个 JVM 用例）

- `BuiltinCitiesTest.kt`（4 cases）：国内/海外城市匹配、`findBuiltinChinaCityByName` 不跨城误匹配、中文/拼音搜索、海外城市格式化。
- `GeocodingApiTest.kt`（4 cases）：中文地址行解析、BigDataCloud `adminLevel` 层级解析、Nominatim 中国 `display_name` 区县分离、`nativeGeocoder` 直出测试。
- `PixelIconsTest.kt`（2 cases）：校验全部 16×16 图标及 8×8 光相图标尺寸与调色板字符合法性。
- `WeatherFormatterTest.kt`（3 cases）：摄氏/华氏、5 种风速单位、12/24h 时钟及区县/县级市 `shortCityName`。
- `WeatherUtilsTest.kt`（5 cases）：CMA/MET/和风天气码映射、风级、太阳高度/光相/日出日落、月相/体感/露点/UV、RPG Buff 与 AQI。
- `WebMercatorProjectionTest.kt`（2 cases）：经纬度↔屏幕正反变换精度（`< 0.001°`）与跨 180° 经线视野判断。

---

## 4. 核心数据模型与全局状态

### 4.1 领域模型与枚举（`domain/model/WeatherModels.kt`）

- **配置枚举**：
  - `DataSource`：`QQ("qq", "腾讯天气")`、`METNO("metno", "挪威气象")`、`QWEATHER("qweather", "和风天气")`、`OPENMETEO("openmeteo", "Open-Meteo")`
  - `TempUnit`：`C` / `F`
  - `WindUnit`：`KMH` / `MS` / `MPH` / `KN` / `BFT`（蒲福风级）
  - `TimeFormat`：`H24("24h")` / `H12("12h")`
  - `MapTileSource`：`AMAP` / `ESRI` / `OSM`
  - `FpsMode`：`FPS60(16ms)` / `FPS30(33ms)` / `FPS15(66ms)` / `STATIC(0ms)`
  - `WidgetTheme`：`CLASSIC` / `TRANSLUCENT` / `CLEAR` / `GAMEBOY`
  - `LightPhase`：`DAY` / `DAWN` / `DUSK` / `NIGHT`；`PrecipKind`：`NONE` / `DRIZZLE` / `RAIN` / `SNOW` / `THUNDER`
- **位置与用户配置**：
  - `GeoInfo(province, city, district, street)`
  - `CityLocation(name, lat, lon, zoom, geo)`
  - `SavedCity(id, name, lat, lon, isGps, geo)`
  - `UserSettings`：默认 `homeDefaultCity` 与 `mapDefaultCity` 均为北京市 `(39.9042, 116.4074)`，`dataSource = DataSource.QQ`，`mapTileSource = MapTileSource.AMAP`，`autoGps = false`，`fpsMode = FpsMode.FPS30`，`hapticsEnabled = true`，`sfxEnabled = false`，`notifAlerts = true`（其余通知默认 `false`）。
- **气象快照**：
  - `WeatherSnapshot(sourceName, utcOffsetSeconds, current, hourlySlices, daily, extras)`
  - `HourlySlice`：包含第 0 项 `isLive = true` 及后续最多 23 项逐小时切片，已预计算 `solarAltDeg`、`lightPhase`、`daylight`、`isOvercast`、`sunriseStr`、`sunsetStr`。
  - `WeatherExtras`：`aqi / pm25 / pm10 / aqiName`、`uvIndex / uvEstimated`、`pressure`、`visibility`、`dewPoint`、`alerts`、`minutely`（8 个 15 分钟格，共 2 小时）、`lifeIndices`。

### 4.2 全局状态与并发控制（`ui/MainViewModel.kt`）

`MainUiState` 集中托管主页、地图与设置页的所有状态：
- **核心防乱序机制**：`MainViewModel.weatherReqSeq` 单调递增；`loadCoordinates(...)` 取消前一次 `weatherJob` 后发起请求，仅当 `seq == weatherReqSeq` 时提交成功/失败状态，避免快速切城或点选地图时旧响应覆盖新位置。
- **异步防抖任务**：`homeSearchJob`（260ms）、`mapSearchJob`（260ms）、`settingsHomeSearchJob`（280ms）、`settingsMapSearchJob`（280ms）、`mapIdleJob`（350ms）、`timelineJob`（850ms 轮播步进）、`toastJob`（2400ms 自动消失）。

---

## 5. 核心业务链路详解

### 5.1 链路一：多数据源气象拉取、降级与缓存

```mermaid
flowchart LR
    Load["loadCoordinates(lat, lon, name, geo)"] --> Cache{"读缓存 (exact 或 0.03度内)"}
    Cache -- 命中 --> RenderCache["秒开渲染缓存 + 状态标示缓存年龄"]
    Cache -- 未命中 --> Loading["显示同步中"]
    RenderCache --> Fetch["WeatherRepository.fetchForecast"]
    Loading --> Fetch

    Fetch --> Route{"settings.dataSource"}
    Route -- QQ --> QQApi["QqWeatherApi (失败则兜底 MetNo)"]
    Route -- METNO --> MetApi["MetNoWeatherApi"]
    Route -- QWEATHER --> QWApi["QWeatherApi (失败回退 QQ -> MetNo)"]
    Route -- OPENMETEO --> OMApi["OpenMeteoApi (失败则兜底 MetNo)"]

    QQApi & MetApi & QWApi & OMApi --> SaveCache["写入缓存 (最多12城市) & 若为homeDefaultCity同步小组件/通知"]
```

- **缓存键**：`WeatherPrefsStore.makeCacheKey` 生成 `"${dataSource.code}:%.2f,%.2f"`；若精确键未命中，同一 `dataSource` 下允许 `abs(lat) < 0.03 && abs(lon) < 0.03`（约 3.3 km）模糊命中，防止跨区县串缓存。

### 5.2 链路二：GPS 定位与区县级逆地理编码闭环

1. **冷启动或手动触发**：
   - `MainViewModel.init` 先秒开 `homeDefaultCity`；若 `settings.autoGps && locationHelper.hasLocationPermission()`，延迟 450ms 静默调用 `triggerGpsLocate(silent = true)`。
   - 用户点击顶栏或城市管理弹窗的定位按钮 → `MainActivity.requestGpsWithPermission()` 检查/申请权限 → `viewModel.triggerGpsLocate(silent = false)`。
2. **定位获取（`NativeLocationHelper.getCurrentLocation`）**：
   - 优先使用 **2 分钟内且精度 `<= 500m`** 的 `lastKnownLocation`。
   - 无合格缓存时，在 8 秒总超时内并发请求已启用的 `FUSED_PROVIDER`（API 31+）、`NETWORK_PROVIDER`、`GPS_PROVIDER`（仅当具备 `ACCESS_FINE_LOCATION` 时）：
     - 任一 Provider 返回精度 `<= 250m` 立即采纳并取消其余请求；
     - 若先到达较粗坐标，最多再等 `2000ms` 看是否有更精确结果；
     - 全部失败时回退最新 `lastKnownLocation`。
3. **逆地理编码（`GeocodingApi.reverseGeocodeDetailed`）**：
   - 优先级：**和风 `/geo/v2/city/lookup`**（仅选和风源且已配 Host/Key 时） → **Android 原生 `Geocoder.reverseGeocodeNative`**（优先国内 ROM 本地/系统服务，含 API 33+ `GeocodeListener` 与中文地址行正则兜底 `parseChineseAddressLine`） → 若 `city` 或 `district` 仍为空，请求 **BigDataCloud**（按 `adminLevel` 4/5/6/7+ 解析省/地级市/区县或县级市/街道） → 若仍缺失，请求 **Nominatim**（对中国地址逆序解析 `display_name`，准确拆分如 `杭州市` + `西湖区`、`苏州市` + `昆山市`、`郑州市` + `中牟县`） → 最终兜底 `BuiltinCities.findNearestBuiltinCity`。
4. **区县级天气匹配与展示**：
   - `QqWeatherApi.fetchNormalized` 在已有 `resolvedGeo` 时调用 `BuiltinCities.findBuiltinChinaCityByName`（不做跨城坐标兜底，避免非内置城市如 `潍坊市` 被附近城市覆盖），并优先请求 `wis.qq.com/weather/common?...&county=<区县>`；若区县数据缺少 `air`/`index`，自动补拉市级 `air|index`。
   - `MainViewModel.triggerGpsLocate` 始终把 `isGps = true` 槽位置于 `savedCities[0]`；若开启 `autoGps`，同步更新 `settings.homeDefaultCity`、桌面小组件与常驻通知。
   - `HomeHeroSection` 在 `geo.district` 与 `geo.city` 均非空时主标题显示 `"${geo.city} · ${geo.district}"`，副标题显示街道（或 `"GPS · 街道"`）；快捷标签与小组件通过 `WeatherFormatter.shortCityName` 提取区/县/县级市短名。

### 5.3 链路三：Web Mercator 原生气象地图引擎

- **坐标投影（`WebMercatorProjection`）**：以逻辑像素 `baseTilePx = 256.dp` 计算世界像素尺寸 `baseTilePx * 2^zoom`，支持跨 ±180° 经线最短水平距离计算与 `visibleBounds()`。
- **瓦片加载（`MapTileManager`）**：`BuiltinCities.MAP_TILE_CONFIGS` 中三套底图均配置 `tileSize = 512, zoomOffset = -1`；下载时通过 `inFlight` 去重、内存 `LruCache(112)` 缓存，主源失败自动容灾回退（`AMAP -> ESRI` 或 `ESRI/OSM -> AMAP`），通过 `tileRevision: StateFlow<Long>` 驱动 `MapTileCanvas` 重绘。
- **特效层（`MapWeatherFxLayer`）**：
  - `lightBitmap`：按 `gridW/2 × gridH/2` 降采样计算太阳高度角正弦，结合 4×4 `MAP_BAYER4` 有序抖动生成昼/拂晓/黄昏/夜间遮罩与夜空闪烁星点。
  - 风场粒子（140 个）：若数据源为 `DataSource.OPENMETEO`，`onMapCameraIdle` 拉取 5×4 `WindGrid` 并双线性插值到屏幕粗网格（其他数据源采用当前风速/风向均匀场）；粒子采用 2 阶中点法（RK2）积分步进，维护长度为 6 (`TRAIL_CAP`) 的拖尾与随机 14% 箭头标记，按 4 档风速着色。
  - 降水粒子（95 个）：支持雨/毛毛雨/雪/雷暴闪电折线及落地水花；无降水时在选定点周围绘制扩缩雷达脉冲环。

### 5.4 链路四：动态像素天空引擎（`PixelSkyCanvas`）

- 将画布按 `pixelScale = 4` 降采样为网格（最小 `96×160`），背景通过 `BAYER4` 4×4 有序抖动在 3 段色带间生成像素渐变，并绘制太阳或实时月相阴影圆盘。
- 使用 `lifecycleOwner.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED)` 驱动动画协程，切后台、离开主页或选择 `FpsMode.STATIC` 时自动停止刷新以省电。

### 5.5 链路五：桌面小组件与后台同步/通知

- **数据双写（`WeatherPrefsStore`）**：`saveSettings` 同时写入完整 JSON（`app_settings_json_v1`）与扁平标量 Key（`city_name`, `lat`, `lon`, `temp_unit`, `wind_unit`, `time_format`, `widget_theme`, `data_source`, `qq_province/city/county`, `notif_*`），供 `AppWidgetProvider` 和 `WeatherNotificationHelper` 零开销读取。
- **小组件家族**：
  - `WeatherClockWidgetProvider`（4×2，支持高度 `< 80dp` 紧凑字号自适应）
  - `WeatherCompactWidgetProvider`（2×2）
  - `WeatherForecastWidgetProvider`（4×2 未来 5 日趋势）
  - 均支持 `classic / translucent / clear / gameboy` 4 种背景 drawable 主题，点击根布局拉起 `MainActivity`，点击刷新按钮发送 `WeatherClockWidgetProvider.ACTION_WIDGET_REFRESH` 广播触发 `repo.syncBackgroundWeather()`。
- **后台同步与通知**：
  - `WeatherSyncWorker.syncSchedule`：仅当至少存在 1 个小组件或至少开启 1 项通知时，调度 30 分钟周期 `PeriodicWorkRequest`（要求联网 `NetworkType.CONNECTED`）。
  - `WeatherNotificationHelper`：创建 `pixel_meteo_ongoing`、`pixel_meteo_alerts`、`pixel_meteo_briefing` 3 个渠道；预警按 `"$city:$alertTitle"` 去重；降雨提醒每 3 小时最多触发一次；早晚简报分别在 7–9 点与 19–21 点每天各触发一次。

---

## 6. 像素设计系统与交互规范

- **视觉硬性规范**：
  1. **严格零圆角**：所有容器、按钮、滑块、进度条一律使用 `RectangleShape`，禁止使用 `RoundedCornerShape`。
  2. **硬偏移阴影与斜角边框**：卡片与按钮使用 `drawBehind` 绘制硬阴影（`PixelColors.ShadowHard`）与 1.5–2dp 外轮廓（`PixelColors.BorderOutline`），卡片内部绘制上左高光 + 下右暗部斜角线。
  3. **像素字体**：中文与常规文本使用 `ZpixFont`，大号数字与时钟使用 `PressStartFont`。
  4. **无插值缩放**：所有 `ImageBitmap` 绘制必须指定 `filterQuality = FilterQuality.None`。
- **核心色板（`PixelColors`）**：底色 `BgCanvas (#0B0E17)` / `BgPanel (#1E2436)` / `BgInset (#131826)`；强调色 `AccentGold (#F2C14E)` / `AccentCyan (#5EC2B7)` / `AccentGreen (#84D97C)` / `AccentBlue (#5B8FD9)` / `AccentCoral (#E06C65)` / `AccentViolet (#A77BD6)` / `AccentOrange (#E89C4A)`。
- **像素图标**：`PixelIcons.ICONS_16X16` 以 16 个长度 16 的字符串定义位图（`.` 为透明，颜色字符查 `PixelIcons.PALETTE`），小组件因 `RemoteViews` 限制使用 `res/drawable/ic_pixel_*.xml` 矢量资源。
- **多感官反馈**：按钮点击、城市切换、刷新与告警分别触发 `PixelFeedback.triggerHaptic(...)` 与 `PixelFeedback.playSfx(...)`（`AudioTrack.MODE_STATIC` 实时合成 PCM，节流 35ms）。

---

## 7. 常见开发任务修改指南

### 7.1 新增一个气象数据源
1. 在 `domain/model/WeatherModels.kt` 的 `DataSource` 枚举新增枚举项（附 `@SerialName`）。
2. 在 `data/remote/` 新建 `<Source>Api.kt`，将远程响应映射为 `CurrentWeather`、`RawHourlyArrays`、`DailyForecastItem`、`WeatherExtras`，最终调用 `WeatherSnapshotBuilder.buildSnapshot(...)` 输出标准化 `WeatherSnapshot`。
3. 在 `PixelWeatherApp.kt` 的 `AppContainer` 中实例化该 API 并传入 `WeatherRepository`。
4. 在 `WeatherRepository.kt` 的 `fetchForecast` 与 `fetchExactSourceForecast` 补全 `when (settings.dataSource)` 分支及兜底策略。
5. 在 `SettingsScreen.kt` 的数据源 `SegmentedSettingRow` 与 `dsHint` 说明文案中添加选项。

### 7.2 新增 16×16 像素图标
1. 在 `core/pixel/PixelIcons.kt` 的 `ICONS_16X16` 中新增条目，**必须保证 16 行 × 每行 16 字符**，且字符仅限 `.` 或 `PixelIcons.PALETTE` 中已定义的键（`Y/O/W/L/D/B/C/G/R/K/V`）。
2. 运行 `.\gradlew.bat testDebugUnitTest`，`PixelIconsTest` 会自动校验所有图标尺寸与字符合法性。
3. 若该图标需在桌面小组件（`RemoteViews`）使用，还需在 `res/drawable/` 新增对应 `ic_pixel_*.xml` 并在 `WeatherPrefsStore.getWeatherIconRes` 中映射。

### 7.3 在设置页新增一个持久化开关或选项
1. 在 `domain/model/WeatherModels.kt` 的 `UserSettings` 中添加带默认值的属性（保证旧版 JSON 反序列化向后兼容）。
2. 如小组件或后台 Worker 需直接读取，在 `WeatherPrefsStore.kt` 中补充对应 `KEY_*` 的双写与 getter。
3. 在 `SettingsScreen.kt` 使用 `ToggleSettingRow` 或 `SegmentedSettingRow`，通过 `viewModel.updateSettings { it.copy(...) }` 更新（若影响主页天气/城市则传 `reloadOnReturn = true`，影响小组件传 `forceWidgetRefresh = true`）。

### 7.4 新增主页卡片或扩展指标
1. 若涉及新气象字段，先扩展 `WeatherExtras` / `HourlySlice` / `DailyForecastItem`（带默认值），并在各数据源 API 或 `WeatherSnapshotBuilder` 中填充。
2. 在 `ui/home/HomeScreen.kt` 中以 `PixelCard` + `PixelSectionHeader` 组合新增 Composable，遵循零圆角与 `ZpixFont` 规范。
3. 交互状态（如展开态）放入 `MainUiState` 并在 `MainViewModel` 暴露对应方法，配合 `haptic()` / `sfx()`。

### 7.5 调整定位、逆地理编码或城市短名展示
- 定位超时、精度阈值或 Provider 优先级 → 修改 `NativeLocationHelper.kt`。
- 地址解析与第三方接口回退顺序 → 修改 `GeocodingApi.kt`（纯解析逻辑写在 `companion object` 以便在 `GeocodingApiTest.kt` 覆盖单测）。
- 快捷标签与小组件城市短名裁剪规则 → 修改 `WeatherFormatter.shortCityName` 并同步更新 `WeatherFormatterTest.kt`。

---

## 8. 已知约束、常见坑点与测试规范

1. **Windows 中文路径构建配置**：`android/gradle.properties` 开启了 `android.overridePathCheck=true`，不要移除，否则在中文用户名路径下 AGP 会报错中止。
2. **R8 / ProGuard 混淆约束**：Release 构建开启了混淆，`proguard-rules.pro` 显式保留了 `com.pixel.meteo.domain.model.**` 的 `kotlinx.serialization` 序列化器及枚举，以及 `WeatherSyncWorker` 构造函数。新增 `@Serializable` 模型必须放在 `com.pixel.meteo.domain.model` 包下，否则需同步更新 `proguard-rules.pro`。
3. **Android API 级别兼容边界**：项目 `minSdk = 29`，使用高版本系统 API 必须做版本判断：
   - `Build.VERSION_CODES.R` (30)：`LocationManager.getCurrentLocation`
   - `Build.VERSION_CODES.S` (31)：`LocationManager.FUSED_PROVIDER`、`VibratorManager`
   - `Build.VERSION_CODES.TIRAMISU` (33)：`Geocoder.GeocodeListener`、`Manifest.permission.POST_NOTIFICATIONS`
4. **`QqWeatherApi` 城市匹配切勿误用坐标兜底**：当已有 `resolvedGeo` 时必须使用 `BuiltinCities.findBuiltinChinaCityByName(...)`。若错误调用带坐标兜底的 `findBuiltinChinaCity(lat, lon, city)`，非内置地级市（如 `潍坊市`）会被替换为 2.5° 内的邻近内置城市，导致区县天气查询失败。
5. **地图真实风场限制**：`MainViewModel.onMapCameraIdle` 仅在 `settings.dataSource == DataSource.OPENMETEO` 时拉取 `WindGrid` 网格；其他数据源下地图风场粒子使用当前选中时刻的单点风速/风向均匀场。
6. **小组件与通知跟踪目标**：后台同步 `WeatherRepository.syncBackgroundWeather()` 读取的是 `settings.homeDefaultCity`（而非临时浏览的城市）。只有当用户开启「启动时自动 GPS 定位 (`autoGps`)」时，GPS 定位结果才会自动同步覆盖 `homeDefaultCity`。
7. **JVM 单元测试约束**：`app/src/test/` 为纯 JVM 单测（无 Robolectric / Android Mock 框架）。编写新单测时应将纯算法、文本解析、坐标投影与格式化逻辑放在纯 Kotlin 对象或伴生对象中，避免直接依赖 `android.content.Context` 或 `android.location.*`。
