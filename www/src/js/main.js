// =========================================================================
// 应用主入口：模块装配、静态像素图标初始化、生命周期绑定与冷启动加载
// =========================================================================
import { renderPixelSvg } from "./icons.js";
import {
  renderWindLegendScale,
  state,
  syncResetButtonTitle,
} from "./state.js";
import { resizeSkyCanvas } from "./canvas-sky.js";
import { resizeWeatherCanvas } from "./canvas-map.js";
import {
  fetchLightweightWidgetWeather,
  registerWeatherViewHooks,
  selectCoordinates,
  setApiStatus,
} from "./weather-controller.js";
import {
  ensureAnimationRunning,
  registerRouterHooks,
  stopAllAnimations,
} from "./router.js";
import {
  applyActiveHourState,
  initMapViewBindings,
  map,
  refreshCityTempLabels,
  refreshWindFieldGrid,
  renderDailyForecast,
  renderHourlyTimelineBars,
  stopTimelinePlay,
  updateLocationPin,
} from "./map-view.js";
import {
  initHomeViewBindings,
  renderHomeQuickCities,
  renderHomeView,
  triggerGpsLocate,
} from "./home-view.js";
import {
  initSettingsViewBindings,
  renderSettingsView,
  renderWidgetPreview,
  startSettingsClock,
  stopSettingsClock,
} from "./settings-view.js";
import {
  syncWidgetToNative,
  updateNativeNotifications,
} from "./native-bridge.js";

function mountStaticPixelIcons() {
  const iconMap = {
    "icon-search": ["search", 16],
    "icon-home-search": ["search", 16],
    "icon-map-mode": ["map-icon", 15],
    "icon-home-mode": ["home-icon", 14],
    "icon-home-settings": ["settings", 13],
    "icon-map-settings": ["settings", 12],
    "icon-settings-title": ["settings", 16],
    "icon-home-gps": ["gps", 13],
    "icon-home-cities": ["cities", 13],
    "wind-vane-wrap": ["wind-vane", 16],
    "home-wind-vane": ["wind-vane", 18],
    "icon-metric-apparent": ["thermometer", 16],
    "icon-metric-humidity": ["droplet", 16],
    "icon-metric-wind": ["wind-vane", 16],
    "icon-metric-precip": ["umbrella", 16],
    "icon-metric-aqi": ["aqi", 16],
    "icon-metric-uv": ["uv", 16],
    "icon-metric-pressure": ["pressure", 16],
    "icon-metric-vis": ["eye", 16],
  };

  for (const [id, [name, size]] of Object.entries(iconMap)) {
    const el = document.getElementById(id);
    if (el) el.innerHTML = renderPixelSvg(name, size);
  }
}

function wireDependencies() {
  registerWeatherViewHooks({
    renderHomeView,
    renderHomeQuickCities,
    updateLocationPin,
    refreshCityTempLabels,
    renderHourlyTimelineBars,
    renderDailyForecast,
    applyActiveHourState,
    renderWidgetPreview,
    getMapZoom: () => (map.getZoom ? map.getZoom() : 5),
  });

  registerRouterHooks({
    renderHomeView,
    renderHomeQuickCities,
    renderSettingsView,
    startSettingsClock,
    stopSettingsClock,
    getMapInstance: () => map,
    stopTimelinePlay,
    refreshCityTempLabels,
    refreshWindFieldGrid,
    renderHourlyTimelineBars,
    renderDailyForecast,
    applyActiveHourState,
  });
}

function bootstrap() {
  wireDependencies();
  mountStaticPixelIcons();

  initHomeViewBindings();
  initMapViewBindings();
  initSettingsViewBindings();

  document.addEventListener("visibilitychange", () => {
    if (document.hidden) {
      stopAllAnimations();
    } else {
      ensureAnimationRunning();
    }
  });

  let resizeDebounceTimer = null;
  window.addEventListener("resize", () => {
    clearTimeout(resizeDebounceTimer);
    resizeDebounceTimer = setTimeout(() => {
      if (state.viewMode === "home") {
        resizeSkyCanvas();
      } else if (state.viewMode === "map") {
        resizeWeatherCanvas();
      }
    }, 120);
  });

  window.addEventListener("online", () => {
    setApiStatus("loading", "◌ 恢复联网，同步中");
    selectCoordinates(
      state.lat,
      state.lon,
      state.locationName,
      state.viewMode === "map" ? "map" : "home"
    );
  });

  window.addEventListener("offline", () => {
    setApiStatus("error", "✕ 网络离线");
  });

  syncResetButtonTitle();
  renderWindLegendScale();
  resizeSkyCanvas();
  renderHomeQuickCities();
  ensureAnimationRunning();

  // 冷启动：先以默认城市秒开渲染（若有缓存立即上屏），若开启 autoGps 则后台自动定位更新
  const homeDef = state.settings.homeDefaultCity;
  selectCoordinates(homeDef.lat, homeDef.lon, homeDef.name, "home");
  syncWidgetToNative(false, fetchLightweightWidgetWeather);
  updateNativeNotifications();

  if (state.settings.autoGps) {
    setTimeout(() => {
      triggerGpsLocate(true);
    }, 450);
  }
}

bootstrap();
