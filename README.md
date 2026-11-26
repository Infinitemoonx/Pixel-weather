# 像素天气 (Pixel Weather)

一款纯原生 **Kotlin + Jetpack Compose** 构建的复古 16-bit 像素风 Android 天气应用（最低支持 Android 10 / API 29），融合动态像素天空画布、原生交互气象地图与风场粒子引擎、多数据源实时预报以及三款桌面小组件家族。

---

## ✨ 主要特性

- **纯原生 Jetpack Compose 像素设计系统**
  - 严格零圆角、硬偏移阴影与阶梯高光边框，内置 `Zpix` 与 `Press Start 2P` 像素字体与 36 枚 16×16 像素矩阵图标。
- **动态像素天空 & 主页模式**
  - Bayer 4×4 有序抖动渐变天空、实时太阳/月相、闪烁星空、随风速漂移的像素云与雨雪闪电粒子，支持 `60 / 30 / 15 / 静止` 帧率调节与生命周期自动停帧省电。
  - 支持下拉刷新、原生 GPS 定位、多城市收藏与左右手势切换、气象预警横幅、2 小时 15 分钟粒度短临降水柱图、RPG 天气状态 Buff、24 小时逐小时预报、可展开 7 日预报、天象太阳轨道/月相以及 2×4 扩展指标。
- **原生交互气象地图模式**
  - 基于 Web Mercator 栅格瓦片引擎（支持高德 / Esri / OSM 自动容灾回退），叠加像素晨昏线光照、5×4 视野风场双线性插值 140 粒子流线、降水脉冲环与 24 小时交互时间轴。
- **多数据源实时适配与离线秒开**
  - 支持 **腾讯天气 / 挪威气象 (MET Norway) / 和风天气 / Open-Meteo** 四大数据源切换与自动降级兜底，最多缓存 12 个城市实现离线秒开。
- **桌面小组件家族与后台通知**
  - 提供 4×2 像素天气时钟、2×2 极简实况、4×2 未来 5 日趋势 3 款小组件（支持经典 / 半透 / 透明 / GameBoy 四套主题预览与一键固定桌面），以及 `WorkManager` 定时后台同步、常驻通知栏、灾害预警、临雨提醒与早晚简报。

---

## 🛠️ 技术栈

- **语言与构建**：Kotlin 2.3 + Gradle Kotlin DSL + Version Catalog（`android/gradle/libs.versions.toml`）
- **UI 框架**：Jetpack Compose + Material3 + Compose Canvas
- **架构与并发**：MVVM + Repository、`Coroutines` & `StateFlow`
- **网络与序列化**：OkHttp 4 + `kotlinx.serialization`
- **后台与定位**：`WorkManager` (`CoroutineWorker`) + 原生 `LocationManager` + `AudioTrack` 8-bit 合成音效

---

## 📁 目录结构

```text
weather/
├── README.md
├── TECHNICAL_DOC.md                    # 面向开发者与 Agent 的完整技术开发指南
└── android/
    ├── build.gradle.kts
    ├── settings.gradle.kts
    ├── gradle/libs.versions.toml
    └── app/src/
        ├── main/java/com/pixel/meteo/
        │   ├── PixelWeatherApp.kt              # Application 与 AppContainer 依赖装配
        │   ├── MainActivity.kt                 # 单 Activity 入口与权限协调
        │   ├── core/
        │   │   ├── designsystem/               # PixelTheme、配色、像素边框/按钮原语
        │   │   ├── pixel/                      # 16×16 像素图标矩阵与缓存渲染器
        │   │   ├── feedback/                   # 原生震动与 8-bit 掌机音效合成
        │   │   ├── format/                     # 单位、时间制式与短城名格式化
        │   │   └── location/                   # 原生 GPS/网络定位封装
        │   ├── domain/
        │   │   ├── model/                      # 气象、城市、设置、图层不可变模型
        │   │   └── calc/                       # 天文晨昏线、月相、RPG Buff、WMO 映射
        │   ├── data/
        │   │   ├── city/                       # 内置城市库与地图瓦片配置
        │   │   ├── local/                      # 统一 SharedPreferences 与离线缓存仓库
        │   │   ├── remote/                     # 腾讯/挪威/和风/Open-Meteo/地理编码适配
        │   │   └── repository/                 # 数据源路由、自动降级与后台同步
        │   ├── ui/
        │   │   ├── MainViewModel.kt            # 全局单向数据流与页面状态管理
        │   │   ├── home/                       # 主页界面与 PixelSkyCanvas 天空引擎
        │   │   ├── map/                        # Web Mercator 地图、粒子/晨昏线引擎与视图
        │   │   └── settings/                   # 系统设置、小组件实时预览与通知管理
        │   ├── WeatherClockWidgetProvider.kt   # 4×2 像素天气时钟小组件
        │   ├── WeatherCompactWidgetProvider.kt # 2×2 极简实况小组件
        │   ├── WeatherForecastWidgetProvider.kt# 4×2 5日趋势小组件
        │   ├── WeatherNotificationHelper.kt    # 常驻/预警/临雨/简报通知管理
        │   ├── WeatherSyncWorker.kt            # WorkManager 后台定时同步
        │   └── NotificationRefreshReceiver.kt  # 通知栏快捷刷新广播接收器
        └── test/java/com/pixel/meteo/          # JVM 单元测试套件
```

---

## 📚 技术文档

如需快速了解架构全貌、核心业务链路、数据模型与修改规范，请直接参阅 [TECHNICAL_DOC.md](./TECHNICAL_DOC.md)。

---

## 🚀 构建与测试

在 `android/` 目录下执行：

```bash
# 运行全部 JVM 单元测试并构建 Debug APK
./gradlew testDebugUnitTest assembleDebug
```

或使用 Android Studio 直接打开 `android/` 目录运行。
