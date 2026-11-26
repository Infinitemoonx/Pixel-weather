# 像素天气 (Pixel Weather)

一款复古像素风的跨平台天气应用，融合了动态像素天空画布、交互式全球气象地图与多数据源实时预报，支持 Web 端直接运行以及通过 Capacitor 打包为 Android 原生应用。

---

## ✨ 主要特性

- **双模式界面切换**
  - **主页模式**：参考 iOS 天气布局的像素风单页看板，支持下拉刷新、GPS 定位、收藏城市管理与个性化设置。
  - **地图模式**：基于 Leaflet 1.9.4 与 Canvas 的全局交互式气象地图，支持风场粒子动画与多城市天气概览。
- **动态像素天空背景**：根据当前时间（昼夜/日出日落）与天气状况，通过 HTML5 Canvas 实时渲染像素风天空、云层与降水粒子效果。
- **多数据源气象适配**：支持聚合/切换多种气象数据源（Open-Meteo、和风天气、挪威气象局 Met.no、腾讯气象等），提供逐小时、逐日预报、空气质量（AQI）、紫外线、露点温度、短时降水趋势及预警信息。
- **内置城市索引与地理编码**：内置中国主要城市与全球热门城市索引，支持中英文/拼音模糊搜索及逆地理编码定位。
- **Android 原生支持**：基于 Capacitor 6 构建 Android 工程，支持原生网络请求桥接与桌面小组件（Widget）扩展。

---

## 🛠️ 技术栈

- **前端核心**：原生 HTML5 / CSS3 / ES Modules（零构建工具依赖）
- **图形与字体**：HTML5 Canvas、`DotGothic16` & `Press Start 2P` 像素字体
- **地图引擎**：[Leaflet 1.9.4](https://leafletjs.com/)
- **跨平台容器**：[Capacitor 6](https://capacitorjs.com/) (`@capacitor/core`, `@capacitor/android`)

---

## 📁 目录结构

```text
weather/
├── index.html               # 应用主入口页面
├── capacitor.config.json    # Capacitor 配置 (appId: com.pixel.meteo)
├── package.json             # 依赖与构建脚本
├── scripts/
│   ├── sync-web.mjs         # 同步 Web 资源到 www/ 目录
│   └── gen-icons.mjs        # 生成应用图标脚本
├── src/
│   ├── js/
│   │   ├── main.js          # 应用启动入口
│   │   ├── api.js           # 多数据源气象接口与城市搜索
│   │   ├── config.js        # API 配置与内置城市库
│   │   ├── state.js         # 全局状态管理
│   │   ├── storage.js       # 本地持久化存储
│   │   ├── router.js        # 视图与模式切换路由
│   │   ├── home-view.js     # 主页视图渲染
│   │   ├── map-view.js      # 地图视图渲染
│   │   ├── settings-view.js # 设置视图渲染
│   │   ├── canvas-sky.js    # 像素天空动态画布
│   │   ├── canvas-map.js    # 地图风场/气象粒子画布
│   │   ├── icons.js         # 像素风 SVG/Canvas 图标
│   │   ├── weather-controller.js # 气象数据刷新与调度
│   │   ├── weather-utils.js # 气象计算与 WMO 代码转换
│   │   └── native-bridge.js # Capacitor 原生桥接与小组件通信
│   └── styles/              # 模块化像素风样式表
├── www/                     # 同步后的 Web 静态产物目录
└── android/                 # Capacitor Android 原生工程
```

---

## 🚀 快速开始

### 1. 安装依赖

```bash
npm install
```

### 2. 本地 Web 预览

由于项目采用原生 ES Modules，请使用任意本地静态服务器打开项目根目录（例如 VS Code Live Server 或 `npx serve`）：

```bash
npx serve .
```

### 3. 同步资源并构建 Android 应用

```bash
# 将 Web 资源同步到 www/ 并更新 Android 工程
npm run cap:sync

# 在 Android Studio 中打开工程
npm run android:open
```

生成应用图标：

```bash
npm run gen:icons
```

---

## 📄 开源协议

ISC License
