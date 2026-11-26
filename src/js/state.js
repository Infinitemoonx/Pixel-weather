// =========================================================================
// 全局应用状态管理 & 单位 / 时间制式格式化工具
// =========================================================================
import { CONFIG } from "./config.js";
import { loadSettings, loadSavedCities, persistSettings } from "./storage.js";
import { getWindBeaufortLevel } from "./weather-utils.js";

const initialSettings = loadSettings();
const initialSavedCities = loadSavedCities(initialSettings.homeDefaultCity);

export const state = {
  viewMode: "home", // "home" | "map" | "settings"
  prevViewMode: "home",
  settings: initialSettings,
  savedCities: initialSavedCities,
  activeCityIndex: 0,
  gpsLocation: null,
  homeLocation: { ...initialSettings.homeDefaultCity },
  mapLocation: { ...initialSettings.mapDefaultCity },
  lat: initialSettings.homeDefaultCity.lat,
  lon: initialSettings.homeDefaultCity.lon,
  locationName: initialSettings.homeDefaultCity.name,
  lastSyncDate: null,
  lastSyncTimeStr: "--:--",
  activeSourceLabel: "腾讯天气",
  isFromCache: false,
  cacheSavedAt: null,
  forceReloadOnReturn: false,
  widgetWeatherCache: null,
  activeWidgetTab: "clock", // "clock" | "compact" | "forecast"
  settingsClockTimerId: null,
  expandedDailyIdx: null,
  activeBuffId: null,
  layers: {
    temp: true,
    wind: true,
    precip: true,
    light: true,
  },
  utcOffsetSeconds: 0,
  dailySun: null,
  hourlySlices: [],
  dailyData: null,
  weatherExtras: {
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
  },
  selectedHourIdx: 0,
  isPlayingTimeline: false,
  playTimerId: null,
  cityWeatherCache: new Map(),
  cityMarkersLayer: null,
  pinMarker: null,
  windGridCache: new Map(),
  activeWindGrid: null,
  windFetchAbort: null,
  windFetchSeq: 0,
  weatherReqSeq: 0,
};

export function shortCityName(name) {
  if (!name) return CONFIG.defaultLocation.name;
  const parts = String(name)
    .trim()
    .split(/\s*·\s*/)
    .filter(Boolean);
  if (parts.length >= 2) {
    const districtPart = parts.find(
      (p, idx) => idx > 0 && /(区|县|旗|盟|自治州|街道|镇|乡)$/.test(p)
    );
    if (districtPart) return districtPart;
  }
  return parts[0] || CONFIG.defaultLocation.name;
}

export function syncResetButtonTitle() {
  const btn = document.getElementById("btn-reset-loc");
  if (btn && state?.settings?.mapDefaultCity) {
    btn.title = `回到地图默认城市 (${state.settings.mapDefaultCity.name})`;
  }
}

export function saveSettingsOnly() {
  persistSettings(state.settings);
  syncResetButtonTitle();
}

export function convertTemp(tempC) {
  if (!Number.isFinite(tempC)) return 0;
  return state.settings.tempUnit === "F" ? (tempC * 9) / 5 + 32 : tempC;
}

export function getTempUnitSymbol() {
  return state.settings.tempUnit === "F" ? "°F" : "°C";
}

export function formatTemp(tempC, decimals = 0, withUnit = true) {
  const val = convertTemp(tempC);
  const numStr = decimals > 0 ? val.toFixed(decimals) : String(Math.round(val));
  if (!withUnit) return `${numStr}°`;
  return `${numStr}${getTempUnitSymbol()}`;
}

export function formatWindSpeed(kmh) {
  const val = Number.isFinite(kmh) ? kmh : 0;
  switch (state.settings.windUnit) {
    case "ms":
      return `${(val / 3.6).toFixed(1)} m/s`;
    case "mph":
      return `${Math.round(val * 0.621371)} mph`;
    case "kn":
      return `${Math.round(val * 0.539957)} kt`;
    case "bft":
      return `${getWindBeaufortLevel(val)}级`;
    default:
      return `${Math.round(val)} km/h`;
  }
}

export function renderWindLegendScale() {
  const el = document.getElementById("legend-wind-scale");
  if (!el) return;
  const unit = state.settings.windUnit;
  const labelsByUnit = {
    kmh: ["<12", "28", "48", "48+"],
    ms: ["<3.3", "7.8", "13.3", "13.3+"],
    mph: ["<7", "17", "30", "30+"],
    kn: ["<6", "15", "26", "26+"],
    bft: ["≤2级", "4级", "6级", "7+级"],
  };
  const unitTitle =
    {
      kmh: "km/h",
      ms: "m/s",
      mph: "mph",
      kn: "kt",
      bft: "蒲福风级",
    }[unit] || "km/h";
  const labels = labelsByUnit[unit] || labelsByUnit.kmh;
  const colors = ["#5ec2b7", "#84d97c", "#f2c14e", "#e06c65"];
  el.title = `风速等级色标 (${unitTitle})`;
  el.innerHTML = labels
    .map(
      (lbl, i) =>
        `<span class="legend-tier"><span class="legend-swatch" style="background: ${colors[i]}"></span>${lbl}</span>`
    )
    .join("");
}

export function formatClockHM(hours, minutes) {
  const h = ((Number(hours) % 24) + 24) % 24;
  const m = String(Math.max(0, Math.min(59, Number(minutes) || 0))).padStart(
    2,
    "0"
  );
  if (state.settings.timeFormat === "12h") {
    const period = h >= 12 ? "PM" : "AM";
    const h12 = h % 12 === 0 ? 12 : h % 12;
    return `${h12}:${m} ${period}`;
  }
  return `${String(h).padStart(2, "0")}:${m}`;
}

export function formatTimeStr(hhmmStr) {
  if (!hhmmStr || typeof hhmmStr !== "string" || !hhmmStr.includes(":")) {
    return "--:--";
  }
  const [hh, mm] = hhmmStr.split(":").map(Number);
  if (!Number.isFinite(hh) || !Number.isFinite(mm)) return "--:--";
  return formatClockHM(hh, mm);
}

export function formatHourOnly(hourNum) {
  const h = ((Number(hourNum) % 24) + 24) % 24;
  if (state.settings.timeFormat === "12h") {
    const period = h >= 12 ? "PM" : "AM";
    const h12 = h % 12 === 0 ? 12 : h % 12;
    return `${h12}${period}`;
  }
  return `${String(h).padStart(2, "0")}:00`;
}

export function formatSliceLabel(slice) {
  if (!slice) return "LIVE 实时";
  if (slice.isLive) return "LIVE 实时";
  const hhmm = (slice.time || "").slice(11, 16);
  return `${formatTimeStr(hhmm)} (+${slice.offset}h)`;
}

export function formatSyncTime(dateObj) {
  if (!dateObj) return "--:--";
  return formatClockHM(dateObj.getHours(), dateObj.getMinutes());
}
