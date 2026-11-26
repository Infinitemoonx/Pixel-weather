// =========================================================================
// 核心气象数据调度器：离线缓存秒开、后台静默更新、状态同步与原生桥接同步
// =========================================================================
import {
  formatSyncTime,
  shortCityName,
  state,
} from "./state.js";
import {
  fetchNormalizedForecast,
  reverseGeocodeDetailed,
} from "./api.js";
import {
  findCityIndex,
  getCachedWeather,
  setCachedWeather,
} from "./storage.js";
import {
  buildWidgetDailySummaryJson,
  syncWidgetToNative,
} from "./native-bridge.js";
import {
  computeSliceLighting,
  formatCoords,
  formatRelativeAge,
  getAqiMeta,
  parseOpenMeteoLocalToUtcMs,
} from "./weather-utils.js";

const hooks = {
  renderHomeView: () => {},
  renderHomeQuickCities: () => {},
  updateLocationPin: () => {},
  refreshCityTempLabels: () => {},
  renderHourlyTimelineBars: () => {},
  renderDailyForecast: () => {},
  applyActiveHourState: () => {},
  renderWidgetPreview: () => {},
  getMapZoom: () => 5,
};

export function registerWeatherViewHooks(newHooks) {
  Object.assign(hooks, newHooks);
}

export function setApiStatus(mode, text) {
  const pills = [
    document.getElementById("api-status-pill"),
    document.getElementById("home-net-status"),
  ];
  pills.forEach((pill) => {
    if (!pill) return;
    pill.classList.remove("is-loading", "is-error");
    if (mode === "loading") pill.classList.add("is-loading");
    if (mode === "error") pill.classList.add("is-error");
    pill.textContent = text;
  });
}

export function refreshSyncStatusText() {
  if (state.isFromCache && state.cacheSavedAt) {
    setApiStatus(
      "loading",
      `◌ 缓存 ${formatRelativeAge(state.cacheSavedAt)}`
    );
    return;
  }
  if (state.lastSyncDate) {
    state.lastSyncTimeStr = formatSyncTime(state.lastSyncDate);
    setApiStatus(
      "ok",
      `● ${state.activeSourceLabel || "实时联网"} ${state.lastSyncTimeStr}`
    );
  }
}

export async function fetchLightweightWidgetWeather(lat, lon, cityName = "") {
  try {
    const norm = await fetchNormalizedForecast(lat, lon, cityName);
    const cur = norm?.current;
    if (!cur) return null;
    const extras = norm.extras || {};
    const firstAlert = extras.alerts?.[0];
    return {
      lat,
      lon,
      tempC: cur.temperature_2m,
      tempMaxC: norm.daily?.temperature_2m_max?.[0] ?? cur.temperature_2m,
      tempMinC: norm.daily?.temperature_2m_min?.[0] ?? cur.temperature_2m,
      weatherCode: cur.weather_code,
      isDay: cur.is_day,
      windKmh: cur.wind_speed_10m,
      aqi: extras.aqi,
      aqiName: extras.aqiName || (Number.isFinite(extras.aqi) ? getAqiMeta(extras.aqi).label : ""),
      dailySummaryJson: buildWidgetDailySummaryJson(norm.daily),
      alertTitle: firstAlert ? firstAlert.title : "",
      alertLevel: firstAlert ? firstAlert.level : "",
      rainSoonText: extras.minutely?.hasRain ? extras.minutely.summary : "",
      ts: Date.now(),
    };
  } catch {
    return null;
  }
}

function applyNormalizedDataToState(data, lat, lon, { fromCache = false, savedAt = null } = {}) {
  state.activeSourceLabel = data.sourceName || "实时联网";
  state.isFromCache = fromCache;
  state.cacheSavedAt = savedAt;
  state.utcOffsetSeconds = data.utc_offset_seconds || 0;
  state.dailySun = {
    time: data.daily?.time || [],
    sunrise: data.daily?.sunrise || [],
    sunset: data.daily?.sunset || [],
  };

  const lookupSunTimes = (isoTime) => {
    const dayKey = (isoTime || "").slice(0, 10);
    const idx = state.dailySun.time.indexOf(dayKey);
    const sr = state.dailySun.sunrise[idx >= 0 ? idx : 0] || "";
    const ss = state.dailySun.sunset[idx >= 0 ? idx : 0] || "";
    return {
      sunriseStr: sr ? sr.slice(11, 16) : "--:--",
      sunsetStr: ss ? ss.slice(11, 16) : "--:--",
    };
  };

  const cur = data.current;
  const h = data.hourly;
  const curHourPrefix = (cur.time || "").slice(0, 13);
  let startIdx = h.time.findIndex((t) => t.slice(0, 13) === curHourPrefix);
  if (startIdx < 0) startIdx = 0;

  const slices = [];
  const curUtcMs = parseOpenMeteoLocalToUtcMs(cur.time, state.utcOffsetSeconds);
  const curLight = computeSliceLighting(curUtcMs, lat, lon, cur.weather_code);
  const curSun = lookupSunTimes(cur.time);
  slices.push({
    isLive: true,
    offset: 0,
    time: cur.time,
    utcMs: curUtcMs,
    sunriseStr: curSun.sunriseStr,
    sunsetStr: curSun.sunsetStr,
    ...curLight,
    label: "LIVE 实时",
    temp: cur.temperature_2m,
    apparent: cur.apparent_temperature,
    humidity: cur.relative_humidity_2m,
    weatherCode: cur.weather_code,
    isDay: cur.is_day,
    windSpeed: cur.wind_speed_10m,
    windDir: cur.wind_direction_10m,
    precip: cur.precipitation || 0,
    rain: (cur.rain || 0) + (cur.showers || 0),
    snowfall: cur.snowfall || 0,
    precipProb: h.precipitation_probability?.[startIdx] ?? 0,
  });

  for (let offset = 1; offset < 24; offset++) {
    const i = startIdx + offset;
    if (i >= h.time.length) break;
    const hUtcMs = parseOpenMeteoLocalToUtcMs(h.time[i], state.utcOffsetSeconds);
    const hLight = computeSliceLighting(hUtcMs, lat, lon, h.weather_code[i]);
    const hSun = lookupSunTimes(h.time[i]);
    slices.push({
      isLive: false,
      offset,
      time: h.time[i],
      utcMs: hUtcMs,
      sunriseStr: hSun.sunriseStr,
      sunsetStr: hSun.sunsetStr,
      ...hLight,
      label: `${h.time[i].slice(11, 16)} (+${offset}h)`,
      temp: h.temperature_2m[i],
      apparent: h.apparent_temperature[i],
      humidity: h.relative_humidity_2m[i],
      weatherCode: h.weather_code[i],
      isDay: h.is_day?.[i] ?? (hLight.lightPhase === "night" ? 0 : 1),
      windSpeed: h.wind_speed_10m[i],
      windDir: h.wind_direction_10m[i],
      precip: h.precipitation[i] || 0,
      rain: h.rain[i] || 0,
      snowfall: h.snowfall[i] || 0,
      precipProb: h.precipitation_probability?.[i] ?? 0,
    });
  }

  state.hourlySlices = slices;
  state.dailyData = data.daily;
  state.weatherExtras = data.extras || {
    aqi: null,
    pm25: null,
    pm10: null,
    aqiName: "",
    uvIndex: null,
    uvEstimated: false,
    pressure: null,
    visibility: null,
    dewPoint: null,
    alerts: [],
    minutely: null,
    lifeIndices: [],
  };
  state.selectedHourIdx = 0;

  if (!fromCache) {
    state.lastSyncDate = new Date();
    state.lastSyncTimeStr = formatSyncTime(state.lastSyncDate);
  }

  const slider = document.getElementById("timeline-slider");
  if (slider) {
    slider.max = Math.max(0, slices.length - 1);
    slider.value = 0;
  }

  hooks.renderHourlyTimelineBars();
  hooks.renderDailyForecast();
  hooks.applyActiveHourState(0);
  hooks.renderHomeView();
  hooks.renderHomeQuickCities();
}

export async function selectCoordinates(
  lat,
  lon,
  knownName = null,
  modeOverride = null,
  options = {}
) {
  const { stopTimelineFn = null, forceNetwork = false, geoInfo = null } = options;
  const ownerMode = modeOverride || (state.viewMode === "map" ? "map" : "home");
  state.lat = lat;
  state.lon = lon;
  state.selectedHourIdx = 0;
  state.expandedDailyIdx = null;
  state.activeBuffId = null;
  if (stopTimelineFn) stopTimelineFn();

  const savedIdx = findCityIndex(state.savedCities, lat, lon);
  const resolvedGeo =
    geoInfo ||
    (savedIdx >= 0 ? state.savedCities[savedIdx]?.geo : null) ||
    (Math.abs(lat - state.settings.homeDefaultCity.lat) < 0.08 &&
    Math.abs(lon - state.settings.homeDefaultCity.lon) < 0.08
      ? state.settings.homeDefaultCity.geo
      : null);

  const headerCoords = document.getElementById("header-coords");
  if (headerCoords) headerCoords.textContent = formatCoords(lat, lon);
  hooks.updateLocationPin(lat, lon, null);
  if (state.layers.temp && state.cityWeatherCache.size > 0) {
    hooks.refreshCityTempLabels();
  }

  const currentSeq = ++state.weatherReqSeq;
  let activeGeo = resolvedGeo;
  if (knownName) {
    state.locationName = knownName;
    const locNameEl = document.getElementById("location-name");
    const heroCityEl = document.getElementById("hero-city");
    if (locNameEl) locNameEl.textContent = knownName;
    if (heroCityEl) heroCityEl.textContent = knownName;
  } else {
    state.locationName = `坐标 ${formatCoords(lat, lon)}`;
    const locNameEl = document.getElementById("location-name");
    const heroCityEl = document.getElementById("hero-city");
    if (locNameEl) locNameEl.textContent = state.locationName;
    if (heroCityEl) heroCityEl.textContent = state.locationName;
    reverseGeocodeDetailed(lat, lon).then((detail) => {
      if (detail?.displayName && currentSeq === state.weatherReqSeq) {
        state.locationName = detail.displayName;
        activeGeo = detail;
        if (locNameEl) locNameEl.textContent = detail.displayName;
        if (heroCityEl) heroCityEl.textContent = detail.displayName;
        if (ownerMode === "map") {
          state.mapLocation.name = detail.displayName;
        } else {
          state.homeLocation.name = detail.displayName;
        }
        hooks.renderHomeQuickCities();
      }
    });
  }

  if (ownerMode === "map") {
    state.mapLocation = {
      name: state.locationName,
      lat,
      lon,
      zoom: hooks.getMapZoom() || state.mapLocation.zoom || 5,
    };
  } else {
    state.homeLocation = {
      name: state.locationName,
      lat,
      lon,
      ...(activeGeo ? { geo: activeGeo } : {}),
    };
  }
  hooks.renderHomeQuickCities();

  // 1) 优先尝试命中本地快照缓存，实现离线/冷启动 0ms 秒开
  const cachedEntry = getCachedWeather(lat, lon, state.settings.dataSource);
  if (cachedEntry && cachedEntry.snapshot && !forceNetwork) {
    applyNormalizedDataToState(cachedEntry.snapshot, lat, lon, {
      fromCache: true,
      savedAt: cachedEntry.savedAt,
    });
    setApiStatus(
      "loading",
      `◌ 缓存(${formatRelativeAge(cachedEntry.savedAt)}) · 同步中`
    );
  } else {
    setApiStatus("loading", "◌ 同步气象中");
  }

  // 2) 后台拉取最新数据并覆盖刷新
  try {
    const data = await fetchNormalizedForecast(
      lat,
      lon,
      knownName || state.locationName,
      activeGeo
    );
    if (currentSeq !== state.weatherReqSeq) return;

    setCachedWeather(
      lat,
      lon,
      state.settings.dataSource,
      data,
      shortCityName(state.locationName)
    );
    applyNormalizedDataToState(data, lat, lon, {
      fromCache: false,
      savedAt: Date.now(),
    });
    setApiStatus("ok", `● ${state.activeSourceLabel} ${state.lastSyncTimeStr}`);

    const cur = data.current;
    const extras = data.extras || {};
    const firstAlert = extras.alerts?.[0];
    if (
      Math.abs(lat - state.settings.homeDefaultCity.lat) < 0.05 &&
      Math.abs(lon - state.settings.homeDefaultCity.lon) < 0.05
    ) {
      state.widgetWeatherCache = {
        lat: state.settings.homeDefaultCity.lat,
        lon: state.settings.homeDefaultCity.lon,
        tempC: cur.temperature_2m,
        tempMaxC: data.daily?.temperature_2m_max?.[0] ?? cur.temperature_2m,
        tempMinC: data.daily?.temperature_2m_min?.[0] ?? cur.temperature_2m,
        weatherCode: cur.weather_code,
        isDay: cur.is_day,
        windKmh: cur.wind_speed_10m,
        aqi: extras.aqi,
        aqiName: extras.aqiName || (Number.isFinite(extras.aqi) ? getAqiMeta(extras.aqi).label : ""),
        dailySummaryJson: buildWidgetDailySummaryJson(data.daily),
        alertTitle: firstAlert ? firstAlert.title : "",
        alertLevel: firstAlert ? firstAlert.level : "",
        rainSoonText: extras.minutely?.hasRain ? extras.minutely.summary : "",
        ts: Date.now(),
      };
      syncWidgetToNative(false, fetchLightweightWidgetWeather);
      if (state.viewMode === "settings") {
        hooks.renderWidgetPreview();
      }
    }
  } catch (err) {
    if (currentSeq !== state.weatherReqSeq) return;
    console.error("气象数据获取失败:", err);
    if (cachedEntry && cachedEntry.snapshot) {
      setApiStatus(
        "error",
        `✕ 离线 · 缓存(${formatRelativeAge(cachedEntry.savedAt)})`
      );
      return;
    }
    const msg = navigator.onLine ? "✕ 接口异常" : "✕ 网络离线";
    setApiStatus("error", msg);
    const detailErr =
      err && err.message && err.message.includes("和风")
        ? err.message
        : "气象接口暂不可用，请在设置中切换数据源后重试";
    const curDesc = document.getElementById("current-desc");
    const heroDesc = document.getElementById("hero-desc");
    if (curDesc) curDesc.textContent = detailErr;
    if (heroDesc) heroDesc.textContent = detailErr;
  }
}
