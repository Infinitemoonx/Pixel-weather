// =========================================================================
// 本地持久化：系统设置、收藏多城市列表、气象快照缓存 (离线秒开)
// =========================================================================
import { CONFIG } from "./config.js";

export const SETTINGS_STORAGE_KEY = "pixel_meteo_settings_v1";
export const SAVED_CITIES_KEY = "pixel_meteo_saved_cities_v1";
export const WEATHER_CACHE_KEY = "pixel_meteo_weather_cache_v2";
const MAX_CACHED_CITIES = 12;

export const DEFAULT_SETTINGS = {
  homeDefaultCity: {
    name: CONFIG.defaultLocation.name,
    lat: CONFIG.defaultLocation.lat,
    lon: CONFIG.defaultLocation.lon,
  },
  mapDefaultCity: {
    name: CONFIG.defaultLocation.name,
    lat: CONFIG.defaultLocation.lat,
    lon: CONFIG.defaultLocation.lon,
    zoom: CONFIG.defaultLocation.zoom,
  },
  tempUnit: "C",
  windUnit: "kmh",
  timeFormat: "24h",
  dataSource: "qq",
  mapTileSource: "amap",
  qweatherHost: "",
  qweatherKey: "",
  // 新增配置项
  autoGps: false,
  fpsMode: "30", // "30" | "60" | "15" | "static"
  hapticsEnabled: true,
  sfxEnabled: false,
  widgetTheme: "classic", // "classic" | "translucent" | "clear" | "gameboy"
  notifOngoing: false,
  notifAlerts: true,
  notifRain: false,
  notifBriefing: false,
};

export function sanitizeCityObj(raw, fallback, includeZoom = false) {
  if (!raw || typeof raw !== "object") return { ...fallback };
  const lat = Number(raw.lat);
  const lon = Number(raw.lon);
  const name =
    typeof raw.name === "string" && raw.name.trim()
      ? raw.name.trim()
      : fallback.name;
  if (!Number.isFinite(lat) || !Number.isFinite(lon)) return { ...fallback };
  const out = { name, lat, lon };
  if (raw.geo && typeof raw.geo === "object") {
    out.geo = {
      province: String(raw.geo.province || ""),
      city: String(raw.geo.city || ""),
      district: String(raw.geo.district || ""),
      street: String(raw.geo.street || ""),
    };
  }
  if (includeZoom) {
    const z = Number(raw.zoom);
    out.zoom = Number.isFinite(z) && z >= 2 && z <= 14 ? z : fallback.zoom || 5;
  }
  return out;
}

export function cloneDefaultSettings() {
  return {
    homeDefaultCity: { ...DEFAULT_SETTINGS.homeDefaultCity },
    mapDefaultCity: { ...DEFAULT_SETTINGS.mapDefaultCity },
    tempUnit: DEFAULT_SETTINGS.tempUnit,
    windUnit: DEFAULT_SETTINGS.windUnit,
    timeFormat: DEFAULT_SETTINGS.timeFormat,
    dataSource: DEFAULT_SETTINGS.dataSource,
    mapTileSource: DEFAULT_SETTINGS.mapTileSource,
    qweatherHost: DEFAULT_SETTINGS.qweatherHost,
    qweatherKey: DEFAULT_SETTINGS.qweatherKey,
    autoGps: DEFAULT_SETTINGS.autoGps,
    fpsMode: DEFAULT_SETTINGS.fpsMode,
    hapticsEnabled: DEFAULT_SETTINGS.hapticsEnabled,
    sfxEnabled: DEFAULT_SETTINGS.sfxEnabled,
    widgetTheme: DEFAULT_SETTINGS.widgetTheme,
    notifOngoing: DEFAULT_SETTINGS.notifOngoing,
    notifAlerts: DEFAULT_SETTINGS.notifAlerts,
    notifRain: DEFAULT_SETTINGS.notifRain,
    notifBriefing: DEFAULT_SETTINGS.notifBriefing,
  };
}

export function loadSettings() {
  try {
    const raw = localStorage.getItem(SETTINGS_STORAGE_KEY);
    if (!raw) return cloneDefaultSettings();
    const parsed = JSON.parse(raw);
    return {
      homeDefaultCity: sanitizeCityObj(
        parsed.homeDefaultCity,
        DEFAULT_SETTINGS.homeDefaultCity,
        false
      ),
      mapDefaultCity: sanitizeCityObj(
        parsed.mapDefaultCity,
        DEFAULT_SETTINGS.mapDefaultCity,
        true
      ),
      tempUnit: parsed.tempUnit === "F" ? "F" : "C",
      windUnit: ["kmh", "ms", "mph", "kn", "bft"].includes(parsed.windUnit)
        ? parsed.windUnit
        : "kmh",
      timeFormat: parsed.timeFormat === "12h" ? "12h" : "24h",
      dataSource: ["qq", "metno", "qweather", "openmeteo"].includes(parsed.dataSource)
        ? parsed.dataSource
        : DEFAULT_SETTINGS.dataSource,
      mapTileSource: ["amap", "esri", "osm"].includes(parsed.mapTileSource)
        ? parsed.mapTileSource
        : DEFAULT_SETTINGS.mapTileSource,
      qweatherHost:
        typeof parsed.qweatherHost === "string" ? parsed.qweatherHost.trim() : "",
      qweatherKey:
        typeof parsed.qweatherKey === "string" ? parsed.qweatherKey.trim() : "",
      autoGps: Boolean(parsed.autoGps),
      fpsMode: ["30", "60", "15", "static"].includes(parsed.fpsMode)
        ? parsed.fpsMode
        : "30",
      hapticsEnabled:
        parsed.hapticsEnabled === undefined ? true : Boolean(parsed.hapticsEnabled),
      sfxEnabled: Boolean(parsed.sfxEnabled),
      widgetTheme: ["classic", "translucent", "clear", "gameboy"].includes(
        parsed.widgetTheme
      )
        ? parsed.widgetTheme
        : "classic",
      notifOngoing: Boolean(parsed.notifOngoing),
      notifAlerts:
        parsed.notifAlerts === undefined ? true : Boolean(parsed.notifAlerts),
      notifRain: Boolean(parsed.notifRain),
      notifBriefing: Boolean(parsed.notifBriefing),
    };
  } catch {
    return cloneDefaultSettings();
  }
}

export function persistSettings(settings) {
  try {
    localStorage.setItem(SETTINGS_STORAGE_KEY, JSON.stringify(settings));
  } catch (err) {
    console.warn("保存设置失败:", err);
  }
}

// -------------------------------------------------------------------------
// 多城市收藏夹持久化
// -------------------------------------------------------------------------
export function makeCityId(lat, lon) {
  return `${Number(lat).toFixed(2)},${Number(lon).toFixed(2)}`;
}

export function loadSavedCities(homeDefaultCity) {
  const fallbackList = [
    {
      id: makeCityId(homeDefaultCity.lat, homeDefaultCity.lon),
      name: homeDefaultCity.name,
      lat: homeDefaultCity.lat,
      lon: homeDefaultCity.lon,
      isGps: false,
    },
    {
      id: makeCityId(31.2304, 121.4737),
      name: "上海市",
      lat: 31.2304,
      lon: 121.4737,
      isGps: false,
    },
    {
      id: makeCityId(23.1291, 113.2644),
      name: "广州",
      lat: 23.1291,
      lon: 113.2644,
      isGps: false,
    },
  ];
  try {
    const raw = localStorage.getItem(SAVED_CITIES_KEY);
    if (!raw) return dedupeCities(fallbackList);
    const arr = JSON.parse(raw);
    if (!Array.isArray(arr) || arr.length === 0) return dedupeCities(fallbackList);
    const cleaned = arr
      .filter((c) => c && Number.isFinite(Number(c.lat)) && Number.isFinite(Number(c.lon)))
      .map((c) => {
        const entry = {
          id: c.isGps ? "gps" : c.id || makeCityId(c.lat, c.lon),
          name: String(c.name || "未知城市"),
          lat: Number(c.lat),
          lon: Number(c.lon),
          isGps: Boolean(c.isGps),
        };
        if (c.geo && typeof c.geo === "object") {
          entry.geo = {
            province: String(c.geo.province || ""),
            city: String(c.geo.city || ""),
            district: String(c.geo.district || ""),
            street: String(c.geo.street || ""),
          };
        }
        return entry;
      });
    return cleaned.length ? dedupeCities(cleaned) : dedupeCities(fallbackList);
  } catch {
    return dedupeCities(fallbackList);
  }
}

function dedupeCities(list) {
  const out = [];
  for (const item of list) {
    const exists = out.some(
      (x) =>
        (item.isGps && x.isGps) ||
        (!item.isGps &&
          !x.isGps &&
          Math.abs(x.lat - item.lat) < 0.12 &&
          Math.abs(x.lon - item.lon) < 0.12)
    );
    if (!exists) out.push(item);
  }
  return out;
}

export function persistSavedCities(list) {
  try {
    localStorage.setItem(SAVED_CITIES_KEY, JSON.stringify(list));
  } catch (err) {
    console.warn("保存城市列表失败:", err);
  }
}

export function findCityIndex(list, lat, lon) {
  return list.findIndex(
    (c) => Math.abs(c.lat - lat) < 0.12 && Math.abs(c.lon - lon) < 0.12
  );
}

// -------------------------------------------------------------------------
// 气象快照缓存 (离线秒开)
// -------------------------------------------------------------------------
function readCacheStore() {
  try {
    const raw = localStorage.getItem(WEATHER_CACHE_KEY);
    if (!raw) return {};
    const parsed = JSON.parse(raw);
    return parsed && typeof parsed === "object" ? parsed : {};
  } catch {
    return {};
  }
}

function writeCacheStore(store) {
  try {
    const entries = Object.entries(store).sort(
      (a, b) => (b[1]?.savedAt || 0) - (a[1]?.savedAt || 0)
    );
    const trimmed = Object.fromEntries(entries.slice(0, MAX_CACHED_CITIES));
    localStorage.setItem(WEATHER_CACHE_KEY, JSON.stringify(trimmed));
  } catch (err) {
    console.warn("写入气象缓存失败:", err);
  }
}

export function makeCacheKey(lat, lon, dataSource) {
  return `${dataSource || "qq"}:${Number(lat).toFixed(2)},${Number(lon).toFixed(2)}`;
}

export function getCachedWeather(lat, lon, dataSource) {
  const store = readCacheStore();
  const exactKey = makeCacheKey(lat, lon, dataSource);
  if (store[exactKey]) return store[exactKey];
  // 允许约 0.15 度容差匹配（例如 GPS 微小漂移）
  const prefix = `${dataSource || "qq"}:`;
  for (const [k, val] of Object.entries(store)) {
    if (!k.startsWith(prefix) || !val) continue;
    if (Math.abs(val.lat - lat) < 0.15 && Math.abs(val.lon - lon) < 0.15) {
      return val;
    }
  }
  return null;
}

export function getAnyCachedSummary(lat, lon) {
  const store = readCacheStore();
  let best = null;
  for (const val of Object.values(store)) {
    if (!val || !val.snapshot) continue;
    if (Math.abs(val.lat - lat) < 0.18 && Math.abs(val.lon - lon) < 0.18) {
      if (!best || (val.savedAt || 0) > (best.savedAt || 0)) {
        best = val;
      }
    }
  }
  return best;
}

export function setCachedWeather(lat, lon, dataSource, snapshot, resolvedName = "") {
  const store = readCacheStore();
  const key = makeCacheKey(lat, lon, dataSource);
  store[key] = {
    lat,
    lon,
    dataSource,
    resolvedName,
    savedAt: Date.now(),
    snapshot,
  };
  writeCacheStore(store);
}
