// =========================================================================
// Capacitor 原生桥接：HTTP代理、GPS定位、桌面小组件家族、通知推送、触觉与8-bit音效
// =========================================================================
import { state, saveSettingsOnly } from "./state.js";
import { findBuiltinChinaCity } from "./config.js";
import { formatDayLabel, getAqiMeta } from "./weather-utils.js";

export function getPixelWidgetPlugin() {
  return window.Capacitor &&
    window.Capacitor.Plugins &&
    window.Capacitor.Plugins.PixelWidget
    ? window.Capacitor.Plugins.PixelWidget
    : null;
}

export function isNativeAndroid() {
  return Boolean(getPixelWidgetPlugin());
}

export async function fetchJsonUnified(url, headers = {}, timeoutMs = 9000) {
  const plugin = getPixelWidgetPlugin();
  if (plugin && typeof plugin.httpGet === "function") {
    let timerId = null;
    const timeoutPromise = new Promise((_, reject) => {
      timerId = setTimeout(() => reject(new Error("Native HTTP timeout")), timeoutMs);
    });
    try {
      const res = await Promise.race([
        plugin.httpGet({ url, headers }),
        timeoutPromise,
      ]);
      if (!res || !res.ok) {
        throw new Error(`HTTP ${res ? res.status : "ERR"}`);
      }
      return JSON.parse(res.body);
    } finally {
      clearTimeout(timerId);
    }
  }

  const cleanHeaders = {};
  for (const [k, v] of Object.entries(headers || {})) {
    if (k.toLowerCase() !== "user-agent" && v) {
      cleanHeaders[k] = v;
    }
  }
  const ctrl = new AbortController();
  const timerId = setTimeout(() => ctrl.abort(), timeoutMs);
  try {
    const res = await fetch(url, { headers: cleanHeaders, signal: ctrl.signal });
    if (!res.ok) throw new Error(`HTTP ${res.status}`);
    return await res.json();
  } finally {
    clearTimeout(timerId);
  }
}

// -------------------------------------------------------------------------
// 触觉震动与 8-bit 掌机音效
// -------------------------------------------------------------------------
let sharedAudioCtx = null;
let lastSfxAt = 0;

export function triggerHaptic(style = "light") {
  if (!state.settings.hapticsEnabled) return;
  const plugin = getPixelWidgetPlugin();
  if (plugin && typeof plugin.vibrate === "function") {
    plugin.vibrate({ style }).catch(() => {});
    return;
  }
  if (navigator.vibrate) {
    const ms = style === "heavy" ? 28 : style === "medium" ? 18 : 10;
    try {
      navigator.vibrate(ms);
    } catch {
      // ignore
    }
  }
}

export function playPixelSfx(type = "click") {
  if (!state.settings.sfxEnabled) return;
  const nowMs = performance.now();
  if (nowMs - lastSfxAt < 35) return;
  lastSfxAt = nowMs;

  try {
    const AudioCtx = window.AudioContext || window.webkitAudioContext;
    if (!AudioCtx) return;
    if (!sharedAudioCtx) {
      sharedAudioCtx = new AudioCtx();
    }
    if (sharedAudioCtx.state === "suspended") {
      sharedAudioCtx.resume().catch(() => {});
    }
    const now = sharedAudioCtx.currentTime;
    const osc = sharedAudioCtx.createOscillator();
    const gain = sharedAudioCtx.createGain();
    osc.connect(gain);
    gain.connect(sharedAudioCtx.destination);

    if (type === "switch") {
      osc.type = "square";
      osc.frequency.setValueAtTime(520, now);
      osc.frequency.setValueAtTime(760, now + 0.035);
      gain.gain.setValueAtTime(0.035, now);
      gain.gain.exponentialRampToValueAtTime(0.001, now + 0.085);
      osc.start(now);
      osc.stop(now + 0.09);
    } else if (type === "refresh") {
      osc.type = "triangle";
      osc.frequency.setValueAtTime(587, now);
      osc.frequency.setValueAtTime(880, now + 0.05);
      gain.gain.setValueAtTime(0.05, now);
      gain.gain.exponentialRampToValueAtTime(0.001, now + 0.14);
      osc.start(now);
      osc.stop(now + 0.15);
    } else if (type === "alert") {
      osc.type = "square";
      osc.frequency.setValueAtTime(440, now);
      osc.frequency.setValueAtTime(330, now + 0.06);
      gain.gain.setValueAtTime(0.04, now);
      gain.gain.exponentialRampToValueAtTime(0.001, now + 0.15);
      osc.start(now);
      osc.stop(now + 0.16);
    } else {
      osc.type = "square";
      osc.frequency.setValueAtTime(680, now);
      gain.gain.setValueAtTime(0.025, now);
      gain.gain.exponentialRampToValueAtTime(0.001, now + 0.04);
      osc.start(now);
      osc.stop(now + 0.045);
    }
  } catch {
    // 忽略音频上下文异常
  }
}

// -------------------------------------------------------------------------
// GPS 定位
// -------------------------------------------------------------------------
export async function requestNativeLocation() {
  const plugin = getPixelWidgetPlugin();
  if (plugin && typeof plugin.getCurrentLocation === "function") {
    const res = await plugin.getCurrentLocation();
    if (!res || !Number.isFinite(Number(res.lat)) || !Number.isFinite(Number(res.lon))) {
      throw new Error("未获取到有效的 GPS 坐标");
    }
    return {
      lat: Number(res.lat),
      lon: Number(res.lon),
      cityName: res.cityName ? String(res.cityName).trim() : "",
      province: res.province ? String(res.province).trim() : "",
      city: res.city ? String(res.city).trim() : "",
      district: res.district ? String(res.district).trim() : "",
      street: res.street ? String(res.street).trim() : "",
      accuracy: Number(res.accuracy || 0),
    };
  }

  if (!navigator.geolocation) {
    throw new Error("当前浏览器不支持地理定位");
  }

  return await new Promise((resolve, reject) => {
    navigator.geolocation.getCurrentPosition(
      (pos) => {
        resolve({
          lat: pos.coords.latitude,
          lon: pos.coords.longitude,
          cityName: "",
          accuracy: pos.coords.accuracy || 0,
        });
      },
      (err) => {
        reject(new Error(err?.message || "定位权限被拒绝或获取超时"));
      },
      { enableHighAccuracy: false, timeout: 8000, maximumAge: 180000 }
    );
  });
}

// -------------------------------------------------------------------------
// 桌面小组件 & 通知同步
// -------------------------------------------------------------------------
export function buildWidgetDailySummaryJson(dailyData) {
  if (!dailyData || !Array.isArray(dailyData.time)) return "[]";
  const arr = dailyData.time.slice(0, 5).map((dateStr, idx) => ({
    dayLabel: formatDayLabel(dateStr, idx),
    weatherCode: Number(dailyData.weather_code?.[idx] ?? 2),
    minC: Math.round(Number(dailyData.temperature_2m_min?.[idx] ?? 0)),
    maxC: Math.round(Number(dailyData.temperature_2m_max?.[idx] ?? 0)),
  }));
  return JSON.stringify(arr);
}

export async function syncWidgetToNative(forceFetchIfMissing = false, fallbackFetcher = null) {
  const homeDef = state.settings.homeDefaultCity;
  let cache = state.widgetWeatherCache;
  const cacheMatches =
    cache &&
    Math.abs(cache.lat - homeDef.lat) < 0.05 &&
    Math.abs(cache.lon - homeDef.lon) < 0.05;

  if (!cacheMatches) {
    cache = null;
  }

  if (
    forceFetchIfMissing &&
    fallbackFetcher &&
    (!cache || Date.now() - cache.ts > 5 * 60 * 1000)
  ) {
    const fresh = await fallbackFetcher(homeDef.lat, homeDef.lon, homeDef.name);
    if (fresh) {
      state.widgetWeatherCache = fresh;
      cache = fresh;
    }
  }

  const qqCityObj = findBuiltinChinaCity(homeDef.lat, homeDef.lon, homeDef.name);
  const nameParts = String(homeDef.name || "")
    .split(/\s*·\s*/)
    .map((s) => s.trim())
    .filter(Boolean);
  const inferredDistrict =
    homeDef.geo?.district ||
    nameParts.find((p, i) => i > 0 && /(区|县|旗)$/.test(p)) ||
    "";
  const payload = {
    cityName: homeDef.name,
    lat: homeDef.lat,
    lon: homeDef.lon,
    tempUnit: state.settings.tempUnit,
    windUnit: state.settings.windUnit,
    timeFormat: state.settings.timeFormat,
    dataSource: state.settings.dataSource,
    widgetTheme: state.settings.widgetTheme || "classic",
    qweatherHost: state.settings.qweatherHost || "",
    qweatherKey: state.settings.qweatherKey || "",
    qqProvince: homeDef.geo?.province || qqCityObj?.province || "北京市",
    qqCity: homeDef.geo?.city || qqCityObj?.city || "北京市",
    qqCounty: inferredDistrict,
    notifOngoing: Boolean(state.settings.notifOngoing),
    notifAlerts: Boolean(state.settings.notifAlerts),
    notifRain: Boolean(state.settings.notifRain),
    notifBriefing: Boolean(state.settings.notifBriefing),
    hasWeather: Boolean(cache),
    fetchNow: Boolean(forceFetchIfMissing && !cache),
  };

  if (cache) {
    payload.tempC = cache.tempC;
    payload.tempMaxC = cache.tempMaxC;
    payload.tempMinC = cache.tempMinC;
    payload.weatherCode = cache.weatherCode;
    payload.isDay = cache.isDay;
    payload.windKmh = cache.windKmh;
    if (Number.isFinite(cache.aqi)) {
      payload.aqi = Math.round(cache.aqi);
      payload.aqiName = cache.aqiName || getAqiMeta(cache.aqi).label;
    }
    if (cache.dailySummaryJson) {
      payload.dailySummaryJson = cache.dailySummaryJson;
    }
    if (cache.alertTitle) {
      payload.alertTitle = cache.alertTitle;
      payload.alertLevel = cache.alertLevel || "yellow";
    }
    if (cache.rainSoonText) {
      payload.rainSoonText = cache.rainSoonText;
    }
  }

  const plugin = getPixelWidgetPlugin();
  if (!plugin || typeof plugin.syncWidgetData !== "function") {
    return { isNative: false, synced: false };
  }

  try {
    const res = await plugin.syncWidgetData(payload);
    return { isNative: true, synced: true, ...res };
  } catch (err) {
    console.warn("同步小组件数据失败:", err);
    return { isNative: true, synced: false };
  }
}

export async function requestPinWidgetNative(widgetType = "clock") {
  const plugin = getPixelWidgetPlugin();
  if (!plugin || typeof plugin.requestPinWidget !== "function") {
    return { supported: false, requested: false, isNative: false };
  }
  const res = await plugin.requestPinWidget({ widgetType });
  return { isNative: true, ...(res || {}) };
}

export async function updateNativeNotifications() {
  const plugin = getPixelWidgetPlugin();
  if (!plugin || typeof plugin.updateNotificationSettings !== "function") {
    return { isNative: false, ok: false };
  }
  return await plugin.updateNotificationSettings({
    notifOngoing: Boolean(state.settings.notifOngoing),
    notifAlerts: Boolean(state.settings.notifAlerts),
    notifRain: Boolean(state.settings.notifRain),
    notifBriefing: Boolean(state.settings.notifBriefing),
  });
}

export async function triggerNativeTestNotification() {
  const plugin = getPixelWidgetPlugin();
  if (!plugin || typeof plugin.triggerTestNotification !== "function") {
    return { isNative: false, ok: false };
  }
  return await plugin.triggerTestNotification();
}

export function saveAndSyncSettings(forceFetchIfMissing = false, fallbackFetcher = null) {
  saveSettingsOnly();
  return syncWidgetToNative(forceFetchIfMissing, fallbackFetcher);
}
