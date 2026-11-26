// =========================================================================
// 视图模式路由与全局动画生命周期管理
// =========================================================================
import { renderWindLegendScale, state } from "./state.js";
import {
  resizeSkyCanvas,
  startSkyAnimation,
  stopSkyAnimation,
} from "./canvas-sky.js";
import {
  resetMapCenterAnchor,
  resizeWeatherCanvas,
  startMapAnimation,
  stopMapAnimation,
} from "./canvas-map.js";
import {
  refreshSyncStatusText,
  selectCoordinates,
} from "./weather-controller.js";

const routerHooks = {
  renderHomeView: () => {},
  renderHomeQuickCities: () => {},
  renderSettingsView: () => {},
  startSettingsClock: () => {},
  stopSettingsClock: () => {},
  getMapInstance: () => null,
  stopTimelinePlay: () => {},
  refreshCityTempLabels: () => {},
  refreshWindFieldGrid: () => {},
  renderHourlyTimelineBars: () => {},
  renderDailyForecast: () => {},
  applyActiveHourState: () => {},
};

export function registerRouterHooks(newHooks) {
  Object.assign(routerHooks, newHooks);
}

export function stopAllAnimations() {
  stopMapAnimation();
  stopSkyAnimation();
}

export function ensureAnimationRunning() {
  if (document.hidden) return;
  if (state.viewMode === "home") {
    stopMapAnimation();
    startSkyAnimation();
  } else if (state.viewMode === "map") {
    stopSkyAnimation();
    startMapAnimation();
  } else {
    stopAllAnimations();
  }
}

export function switchViewMode(mode) {
  if (mode === "settings" && state.viewMode !== "settings") {
    state.prevViewMode = state.viewMode;
  }
  if (state.viewMode === "settings" && mode !== "settings") {
    routerHooks.stopSettingsClock();
  }

  state.viewMode = mode;
  document.body.dataset.mode = mode;

  if (mode === "settings") {
    routerHooks.stopTimelinePlay();
    stopAllAnimations();
    routerHooks.renderSettingsView();
    routerHooks.startSettingsClock();
    return;
  }

  const forceReload = Boolean(state.forceReloadOnReturn);
  state.forceReloadOnReturn = false;

  if (mode === "map") {
    ensureAnimationRunning();
    const map = routerHooks.getMapInstance();
    requestAnimationFrame(() => {
      if (map) {
        map.invalidateSize();
        map.setView(
          [state.mapLocation.lat, state.mapLocation.lon],
          state.mapLocation.zoom || 5,
          { animate: false }
        );
      }
      resizeWeatherCanvas();
      renderWindLegendScale();
      resetMapCenterAnchor();

      const needFetch =
        forceReload ||
        Math.abs(state.lat - state.mapLocation.lat) > 0.001 ||
        Math.abs(state.lon - state.mapLocation.lon) > 0.001 ||
        !state.hourlySlices.length;
      if (needFetch) {
        selectCoordinates(
          state.mapLocation.lat,
          state.mapLocation.lon,
          state.mapLocation.name,
          "map"
        );
      } else {
        state.locationName = state.mapLocation.name;
        const locEl = document.getElementById("location-name");
        if (locEl) locEl.textContent = state.locationName;
        routerHooks.renderHourlyTimelineBars();
        routerHooks.renderDailyForecast();
        routerHooks.applyActiveHourState(state.selectedHourIdx);
        refreshSyncStatusText();
      }
      routerHooks.refreshCityTempLabels();
      routerHooks.refreshWindFieldGrid();
    });
  } else {
    routerHooks.stopTimelinePlay();
    resizeSkyCanvas();
    ensureAnimationRunning();

    const needFetch =
      forceReload ||
      Math.abs(state.lat - state.homeLocation.lat) > 0.001 ||
      Math.abs(state.lon - state.homeLocation.lon) > 0.001 ||
      !state.hourlySlices.length;
    if (needFetch) {
      selectCoordinates(
        state.homeLocation.lat,
        state.homeLocation.lon,
        state.homeLocation.name,
        "home"
      );
    } else {
      state.locationName = state.homeLocation.name;
      routerHooks.renderHomeView();
      routerHooks.renderHomeQuickCities();
      refreshSyncStatusText();
    }
  }
}
