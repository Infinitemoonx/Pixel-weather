// =========================================================================
// 多数据源气象接口适配 (腾讯 / 挪威 / 和风 / Open-Meteo) + 增强决策字段 + 城市搜索
// =========================================================================
import {
  CONFIG,
  findBuiltinChinaCity,
  findNearestBuiltinCity,
  normalizeCityToken,
  searchBuiltinCities,
} from "./config.js";
import { state, shortCityName } from "./state.js";
import { fetchJsonUnified, getPixelWidgetPlugin } from "./native-bridge.js";
import {
  calcApparentTemp,
  calcDewPoint,
  calcSunriseSunset,
  cmaCodeToWmo,
  computeSliceLighting,
  estimateUtcOffsetSeconds,
  estimateUvIndex,
  formatLocalIso,
  getAqiMeta,
  metNoSymbolToWmo,
  parseOpenMeteoLocalToUtcMs,
  qqWindDirToDeg,
  qqWindPowerToKmh,
  qweatherIconToWmo,
} from "./weather-utils.js";

function normalizeAlertLevel(rawLevel) {
  const s = String(rawLevel || "").toLowerCase();
  if (s.includes("红") || s.includes("red")) return "red";
  if (s.includes("橙") || s.includes("orange")) return "orange";
  if (s.includes("黄") || s.includes("yellow")) return "yellow";
  if (s.includes("蓝") || s.includes("blue")) return "blue";
  return "yellow";
}

function buildFallbackMinutely(precipNow, hourlyPrecips, hourlyProbs, weatherCode) {
  const bins = [];
  for (let i = 0; i < 8; i++) {
    const hIdx = Math.floor(i / 4);
    const baseP = Number(hourlyPrecips?.[hIdx] ?? precipNow ?? 0);
    const prob = Number(hourlyProbs?.[hIdx] ?? 0);
    const jitter = i % 2 === 0 ? 1 : 0.82;
    const mm = Number((baseP * jitter).toFixed(2));
    bins.push({
      label: `${(i + 1) * 15}分`,
      precipMm: mm,
      prob,
    });
  }
  const hasAny =
    precipNow > 0.05 ||
    weatherCode >= 51 ||
    bins.some((b) => b.precipMm > 0.05 || b.prob >= 45);
  let summary = "未来 2 小时无明显降水";
  if (hasAny) {
    if (precipNow > 0.1 || weatherCode >= 51) {
      summary = "当前正在降水，未来 2 小时仍可能有持续雨雪";
    } else {
      summary = "未来 2 小时有较高降水可能，建议随身备伞";
    }
  }
  return { hasRain: hasAny, summary, bins };
}

function enrichNormalizedExtras(data, lat, lon) {
  const cur = data.current || {};
  const extras = data.extras || {};
  const utcOffset = data.utc_offset_seconds || estimateUtcOffsetSeconds(lon, lat);
  const curUtcMs = parseOpenMeteoLocalToUtcMs(cur.time, utcOffset);
  const light = computeSliceLighting(curUtcMs, lat, lon, cur.weather_code ?? 0);

  const dewPoint = Number.isFinite(extras.dewPoint)
    ? Number(extras.dewPoint.toFixed(1))
    : calcDewPoint(cur.temperature_2m ?? 0, cur.relative_humidity_2m ?? 50);

  let uvIndex = Number.isFinite(extras.uvIndex) ? Number(extras.uvIndex) : null;
  let uvEstimated = Boolean(extras.uvEstimated);
  if (!Number.isFinite(uvIndex)) {
    uvIndex = estimateUvIndex(light.solarAltDeg, cur.weather_code ?? 0);
    uvEstimated = true;
  }

  let aqi = Number.isFinite(extras.aqi) ? Math.round(extras.aqi) : null;
  const aqiName = extras.aqiName || (Number.isFinite(aqi) ? getAqiMeta(aqi).label : "");

  const minutely =
    extras.minutely ||
    buildFallbackMinutely(
      cur.precipitation ?? 0,
      data.hourly?.precipitation,
      data.hourly?.precipitation_probability,
      cur.weather_code ?? 0
    );

  data.extras = {
    aqi,
    pm25: Number.isFinite(extras.pm25) ? Number(extras.pm25) : null,
    pm10: Number.isFinite(extras.pm10) ? Number(extras.pm10) : null,
    aqiName,
    uvIndex,
    uvEstimated,
    pressure: Number.isFinite(extras.pressure) ? Math.round(extras.pressure) : null,
    visibility: Number.isFinite(extras.visibility) ? Number(extras.visibility) : null,
    dewPoint,
    alerts: Array.isArray(extras.alerts) ? extras.alerts : [],
    minutely,
    lifeIndices: Array.isArray(extras.lifeIndices) ? extras.lifeIndices : [],
  };
  return data;
}

export async function fetchOpenMeteoNormalized(lat, lon) {
  const params = new URLSearchParams({
    latitude: lat.toFixed(4),
    longitude: lon.toFixed(4),
    current: [
      "temperature_2m",
      "relative_humidity_2m",
      "apparent_temperature",
      "is_day",
      "precipitation",
      "rain",
      "showers",
      "snowfall",
      "weather_code",
      "wind_speed_10m",
      "wind_direction_10m",
      "surface_pressure",
      "visibility",
      "uv_index",
      "dew_point_2m",
    ].join(","),
    hourly: [
      "temperature_2m",
      "relative_humidity_2m",
      "apparent_temperature",
      "precipitation_probability",
      "precipitation",
      "rain",
      "snowfall",
      "weather_code",
      "wind_speed_10m",
      "wind_direction_10m",
      "is_day",
      "uv_index",
    ].join(","),
    daily: [
      "weather_code",
      "temperature_2m_max",
      "temperature_2m_min",
      "precipitation_probability_max",
      "wind_speed_10m_max",
      "sunrise",
      "sunset",
      "uv_index_max",
      "precipitation_sum",
    ].join(","),
    minutely_15: "precipitation",
    forecast_minutely_15: "8",
    forecast_days: "7",
    timezone: "auto",
  });

  const aqiUrl = `${CONFIG.airQualityApi}?latitude=${lat.toFixed(4)}&longitude=${lon.toFixed(
    4
  )}&current=us_aqi,pm2_5,pm10`;

  const [wxRes, aqiRes] = await Promise.allSettled([
    fetchJsonUnified(`${CONFIG.forecastApi}?${params.toString()}`),
    fetchJsonUnified(aqiUrl, {}, 5000),
  ]);

  if (wxRes.status !== "fulfilled" || !wxRes.value?.current) {
    throw wxRes.reason || new Error("Open-Meteo 返回为空");
  }
  const data = wxRes.value;
  const cur = data.current;
  const aqiCur = aqiRes.status === "fulfilled" ? aqiRes.value?.current : null;

  let minutely = null;
  const m15 = data.minutely_15;
  if (m15 && Array.isArray(m15.precipitation) && m15.precipitation.length > 0) {
    const bins = m15.precipitation.slice(0, 8).map((val, idx) => ({
      label: `${(idx + 1) * 15}分`,
      precipMm: Number((Number(val) || 0).toFixed(2)),
      prob: val > 0.05 ? 70 : 10,
    }));
    const total = bins.reduce((acc, b) => acc + b.precipMm, 0);
    const hasRain = total > 0.08 || (cur.precipitation ?? 0) > 0.05;
    let summary = "未来 2 小时无明显降水";
    if (hasRain) {
      const firstWet = bins.findIndex((b) => b.precipMm > 0.05);
      summary =
        firstWet === 0
          ? `未来 2 小时有持续降水（累计约 ${total.toFixed(1)}mm）`
          : firstWet > 0
          ? `预计约 ${firstWet * 15} 分钟后开始降水`
          : "未来 2 小时可能有零星降水";
    }
    minutely = { hasRain, summary, bins };
  }

  data.sourceName = "Open-Meteo";
  data.extras = {
    aqi: Number.isFinite(aqiCur?.us_aqi) ? aqiCur.us_aqi : null,
    pm25: Number.isFinite(aqiCur?.pm2_5) ? aqiCur.pm2_5 : null,
    pm10: Number.isFinite(aqiCur?.pm10) ? aqiCur.pm10 : null,
    uvIndex: Number.isFinite(cur.uv_index) ? cur.uv_index : null,
    uvEstimated: false,
    pressure: Number.isFinite(cur.surface_pressure) ? cur.surface_pressure : null,
    visibility: Number.isFinite(cur.visibility)
      ? Number((cur.visibility / 1000).toFixed(1))
      : null,
    dewPoint: Number.isFinite(cur.dew_point_2m) ? cur.dew_point_2m : null,
    minutely,
  };
  return enrichNormalizedExtras(data, lat, lon);
}

export async function fetchMetNoNormalized(lat, lon, sourceLabel = "挪威气象") {
  const url = `https://api.met.no/weatherapi/locationforecast/2.0/compact?lat=${lat.toFixed(
    4
  )}&lon=${lon.toFixed(4)}`;
  const json = await fetchJsonUnified(url, {
    "User-Agent": "PixelMeteoApp/1.0 (https://github.com/pixel-meteo)",
  });
  const ts = json?.properties?.timeseries;
  if (!Array.isArray(ts) || ts.length === 0) {
    throw new Error("MET Norway 返回为空");
  }

  const utcOffset = estimateUtcOffsetSeconds(lon, lat);
  const parseEntry = (entry) => {
    const utcMs = Date.parse(entry.time);
    const inst = entry.data?.instant?.details || {};
    const n1 = entry.data?.next_1_hours;
    const n6 = entry.data?.next_6_hours;
    const sym = n1?.summary?.symbol_code || n6?.summary?.symbol_code || "cloudy";
    const wmo = metNoSymbolToWmo(sym);
    const precip =
      n1?.details?.precipitation_amount ??
      (n6?.details?.precipitation_amount
        ? n6.details.precipitation_amount / 6
        : 0);
    const temp = inst.air_temperature ?? 0;
    const hum = inst.relative_humidity ?? 50;
    const windKmh = Number(((inst.wind_speed ?? 0) * 3.6).toFixed(1));
    const windDir = inst.wind_from_direction ?? 0;
    const localIso = formatLocalIso(utcMs, utcOffset);
    const hourNum = Number(localIso.slice(11, 13));
    const isDay = sym.includes("_night")
      ? 0
      : sym.includes("_day")
      ? 1
      : hourNum >= 6 && hourNum < 18
      ? 1
      : 0;
    return {
      utcMs,
      localIso,
      temp,
      hum,
      apparent: calcApparentTemp(temp, hum, windKmh),
      wmo,
      isDay,
      windKmh,
      windDir,
      pressure: inst.air_pressure_at_sea_level ?? null,
      dewPoint: inst.dew_point_temperature ?? null,
      uvIndex: inst.uliolet_index_clear_sky ?? inst.ultraviolet_index_clear_sky ?? null,
      precip: Number(precip || 0),
      precipProb:
        precip > 0.1
          ? Math.min(95, Math.round(35 + precip * 18))
          : wmo >= 3
          ? 15
          : 5,
    };
  };

  const parsed = ts.map(parseEntry);
  const cur = parsed[0];

  const hTime = [];
  const hTemp = [];
  const hHum = [];
  const hApp = [];
  const hProb = [];
  const hPrecip = [];
  const hRain = [];
  const hSnow = [];
  const hCode = [];
  const hWind = [];
  const hDir = [];
  const hIsDay = [];

  for (let i = 0; i < Math.min(26, parsed.length); i++) {
    const p = parsed[i];
    hTime.push(p.localIso);
    hTemp.push(p.temp);
    hHum.push(p.hum);
    hApp.push(p.apparent);
    hProb.push(p.precipProb);
    hPrecip.push(p.precip);
    hRain.push(p.wmo === 71 ? 0 : p.precip);
    hSnow.push(p.wmo === 71 ? p.precip : 0);
    hCode.push(p.wmo);
    hWind.push(p.windKmh);
    hDir.push(p.windDir);
    hIsDay.push(p.isDay);
  }

  const dayMap = new Map();
  for (const p of parsed) {
    const dateKey = p.localIso.slice(0, 10);
    if (!dayMap.has(dateKey)) {
      dayMap.set(dateKey, []);
    }
    dayMap.get(dateKey).push(p);
  }

  const dTime = [];
  const dCode = [];
  const dMax = [];
  const dMin = [];
  const dProb = [];
  const dWind = [];
  const dSunrise = [];
  const dSunset = [];

  for (const [dateKey, items] of Array.from(dayMap.entries()).slice(0, 7)) {
    dTime.push(dateKey);
    dMax.push(Math.max(...items.map((x) => x.temp)));
    dMin.push(Math.min(...items.map((x) => x.temp)));
    dProb.push(Math.max(...items.map((x) => x.precipProb)));
    dWind.push(Math.max(...items.map((x) => x.windKmh)));
    const midItem =
      items.find((x) => Number(x.localIso.slice(11, 13)) >= 12) || items[0];
    dCode.push(midItem.wmo);
    const sun = calcSunriseSunset(lat, lon, utcOffset, dateKey);
    dSunrise.push(sun.sunrise);
    dSunset.push(sun.sunset);
  }

  return enrichNormalizedExtras(
    {
      sourceName: sourceLabel,
      utc_offset_seconds: utcOffset,
      current: {
        time: cur.localIso,
        temperature_2m: cur.temp,
        relative_humidity_2m: cur.hum,
        apparent_temperature: cur.apparent,
        is_day: cur.isDay,
        precipitation: cur.precip,
        rain: cur.wmo === 71 ? 0 : cur.precip,
        showers: 0,
        snowfall: cur.wmo === 71 ? cur.precip : 0,
        weather_code: cur.wmo,
        wind_speed_10m: cur.windKmh,
        wind_direction_10m: cur.windDir,
      },
      hourly: {
        time: hTime,
        temperature_2m: hTemp,
        relative_humidity_2m: hHum,
        apparent_temperature: hApp,
        precipitation_probability: hProb,
        precipitation: hPrecip,
        rain: hRain,
        snowfall: hSnow,
        weather_code: hCode,
        wind_speed_10m: hWind,
        wind_direction_10m: hDir,
        is_day: hIsDay,
      },
      daily: {
        time: dTime,
        weather_code: dCode,
        temperature_2m_max: dMax,
        temperature_2m_min: dMin,
        precipitation_probability_max: dProb,
        wind_speed_10m_max: dWind,
        sunrise: dSunrise,
        sunset: dSunset,
      },
      extras: {
        pressure: cur.pressure,
        dewPoint: cur.dewPoint,
        uvIndex: cur.uvIndex,
        uvEstimated: !Number.isFinite(cur.uvIndex),
      },
    },
    lat,
    lon
  );
}

export async function fetchQqNormalized(lat, lon, knownName = "", geoInfo = null) {
  const plugin = getPixelWidgetPlugin();
  if (!plugin || typeof plugin.httpGet !== "function") {
    return await fetchMetNoNormalized(lat, lon, "挪威气象(网页)");
  }

  let resolvedGeo = geoInfo;
  const isInChina = lat >= 18 && lat <= 54 && lon >= 73 && lon <= 136;
  const nameParts = String(knownName || "")
    .split(/\s*·\s*/)
    .map((s) => s.trim())
    .filter(Boolean);

  if (
    isInChina &&
    (!resolvedGeo || !resolvedGeo.district) &&
    (!knownName || knownName.startsWith("坐标"))
  ) {
    try {
      resolvedGeo = await reverseGeocodeDetailed(lat, lon);
    } catch {
      // ignore
    }
  }

  let matched = null;
  if (resolvedGeo && (resolvedGeo.province || resolvedGeo.city)) {
    const prov = resolvedGeo.province || resolvedGeo.city;
    const city = resolvedGeo.city || resolvedGeo.province;
    const county = resolvedGeo.district || "";
    const builtin = findBuiltinChinaCity(lat, lon, city) || findBuiltinChinaCity(lat, lon, prov);
    matched = {
      province: builtin?.province || prov,
      city: builtin?.city || city,
      county,
    };
  }

  if (!matched) {
    const baseCity = findBuiltinChinaCity(lat, lon, knownName);
    const parsedCounty = nameParts.find((p, i) => i > 0 && /(区|县|旗)$/.test(p)) || "";
    if (baseCity) {
      matched = {
        province: baseCity.province,
        city: baseCity.city,
        county: parsedCounty || baseCity.county || "",
      };
    }
  }

  if (
    !matched &&
    knownName &&
    /[\u4e00-\u9fa5]/.test(knownName) &&
    !knownName.startsWith("坐标")
  ) {
    try {
      const cleanName = normalizeCityToken(knownName.split(" · ")[0]);
      const likeJson = await fetchJsonUnified(
        `https://wis.qq.com/city/like?source=pc&city=${encodeURIComponent(cleanName)}`,
        {},
        5000
      );
      const entries = Object.values(likeJson?.data || {});
      if (entries.length > 0) {
        const parts = String(entries[0]).split(",").map((s) => s.trim());
        if (parts.length >= 2) {
          matched = { province: parts[0], city: parts[1], county: parts[2] || "" };
        }
      }
    } catch {
      // 忽略模糊匹配失败
    }
  }

  if (!matched) {
    return await fetchMetNoNormalized(lat, lon, "挪威气象(海外)");
  }

  const buildQqUrl = (useCounty) => {
    const qqParams = new URLSearchParams({
      source: "pc",
      weather_type: "observe|forecast_1h|forecast_24h|rise|air|alarm|index",
      province: matched.province,
      city: matched.city,
    });
    if (useCounty && matched.county) {
      qqParams.set("county", matched.county);
    }
    return `https://wis.qq.com/weather/common?${qqParams.toString()}`;
  };

  let json = null;
  if (matched.county) {
    try {
      const candidate = await fetchJsonUnified(buildQqUrl(true));
      if (candidate?.status === 200 && candidate?.data?.observe?.degree !== undefined) {
        json = candidate;
      }
    } catch {
      json = null;
    }
  }
  if (!json) {
    json = await fetchJsonUnified(buildQqUrl(false));
  }

  if (
    json?.status !== 200 ||
    !json?.data?.observe ||
    json.data.observe.degree === undefined
  ) {
    throw new Error("腾讯天气返回数据异常");
  }

  // 区县查询时 data.air / data.index 可能为 null，静默补拉市级 air|index
  if (matched.county && (!json.data.air || !json.data.index)) {
    try {
      const cityExtraParams = new URLSearchParams({
        source: "pc",
        weather_type: "air|index",
        province: matched.province,
        city: matched.city,
      });
      const extraJson = await fetchJsonUnified(
        `https://wis.qq.com/weather/common?${cityExtraParams.toString()}`,
        {},
        4500
      );
      if (extraJson?.status === 200 && extraJson?.data) {
        if (!json.data.air && extraJson.data.air) json.data.air = extraJson.data.air;
        if (!json.data.index && extraJson.data.index) json.data.index = extraJson.data.index;
      }
    } catch {
      // 忽略补拉失败
    }
  }

  const obs = json.data.observe;
  const utcOffset = 28800;
  const nowIso = formatLocalIso(Date.now(), utcOffset);
  const todayStr = nowIso.slice(0, 10);

  const curTemp = Number(obs.degree);
  const curHum = Number(obs.humidity ?? 50);
  const curPrecip = Number(obs.precipitation ?? 0);
  const curCode = cmaCodeToWmo(obs.weather_code);
  const curWind = qqWindPowerToKmh(obs.wind_power);
  const curDir = qqWindDirToDeg(obs.wind_direction_name || obs.wind_direction);
  const curHour = Number(nowIso.slice(11, 13));
  const curIsDay = curHour >= 6 && curHour < 18 ? 1 : 0;

  const riseMap = new Map();
  Object.values(json.data.rise || {}).forEach((r) => {
    if (r && r.time && r.time.length === 8) {
      const dKey = `${r.time.slice(0, 4)}-${r.time.slice(4, 6)}-${r.time.slice(6, 8)}`;
      riseMap.set(dKey, {
        sunrise: `${dKey}T${r.sunrise || "06:30"}`,
        sunset: `${dKey}T${r.sunset || "18:00"}`,
      });
    }
  });

  const f1hRaw = Object.keys(json.data.forecast_1h || {})
    .sort((a, b) => Number(a) - Number(b))
    .map((k) => json.data.forecast_1h[k])
    .filter((x) => x && x.update_time && x.update_time.length >= 12);

  const hTime = [];
  const hTemp = [];
  const hHum = [];
  const hApp = [];
  const hProb = [];
  const hPrecip = [];
  const hRain = [];
  const hSnow = [];
  const hCode = [];
  const hWind = [];
  const hDir = [];
  const hIsDay = [];

  for (const item of f1hRaw.slice(0, 26)) {
    const ut = item.update_time;
    const iso = `${ut.slice(0, 4)}-${ut.slice(4, 6)}-${ut.slice(6, 8)}T${ut.slice(
      8,
      10
    )}:${ut.slice(10, 12)}`;
    const t = Number(item.degree ?? curTemp);
    const wmo = cmaCodeToWmo(item.weather_code);
    const wk = qqWindPowerToKmh(item.wind_power);
    const wd = qqWindDirToDeg(item.wind_direction);
    const hh = Number(ut.slice(8, 10));
    const isD = hh >= 6 && hh < 18 ? 1 : 0;
    const prob = wmo >= 61 ? 65 : wmo >= 51 ? 45 : wmo === 3 ? 15 : 5;
    const estP = wmo >= 65 ? 2.5 : wmo >= 61 ? 1.0 : wmo >= 51 ? 0.3 : 0;
    hTime.push(iso);
    hTemp.push(t);
    hHum.push(curHum);
    hApp.push(calcApparentTemp(t, curHum, wk));
    hProb.push(prob);
    hPrecip.push(estP);
    hRain.push(wmo === 71 ? 0 : estP);
    hSnow.push(wmo === 71 ? estP : 0);
    hCode.push(wmo);
    hWind.push(wk);
    hDir.push(wd);
    hIsDay.push(isD);
  }

  if (hTime.length === 0) {
    hTime.push(nowIso);
    hTemp.push(curTemp);
    hHum.push(curHum);
    hApp.push(calcApparentTemp(curTemp, curHum, curWind));
    hProb.push(0);
    hPrecip.push(curPrecip);
    hRain.push(curPrecip);
    hSnow.push(0);
    hCode.push(curCode);
    hWind.push(curWind);
    hDir.push(curDir);
    hIsDay.push(curIsDay);
  }

  const f24All = Object.keys(json.data.forecast_24h || {})
    .sort((a, b) => Number(a) - Number(b))
    .map((k) => json.data.forecast_24h[k])
    .filter((x) => x && x.time);
  let f24 = f24All.filter((x) => x.time >= todayStr).slice(0, 7);
  if (f24.length === 0) {
    f24 = f24All.slice(1, 8);
  }

  const dTime = [];
  const dCode = [];
  const dMax = [];
  const dMin = [];
  const dProb = [];
  const dWind = [];
  const dSunrise = [];
  const dSunset = [];

  for (const dItem of f24) {
    const wmo = cmaCodeToWmo(dItem.day_weather_code || dItem.night_weather_code);
    dTime.push(dItem.time);
    dCode.push(wmo);
    dMax.push(Number(dItem.max_degree ?? curTemp));
    dMin.push(Number(dItem.min_degree ?? curTemp));
    dProb.push(wmo >= 61 ? 65 : wmo >= 51 ? 45 : wmo === 3 ? 15 : 5);
    dWind.push(qqWindPowerToKmh(dItem.day_wind_power));
    const sun =
      riseMap.get(dItem.time) || calcSunriseSunset(lat, lon, utcOffset, dItem.time);
    dSunrise.push(sun.sunrise);
    dSunset.push(sun.sunset);
  }

  // 解析空气质量 air / 预警 alarm / 生活指数 index
  const airObj = json.data.air || {};
  const aqiVal = Number(airObj.aqi);
  const pm25Val = Number(airObj["pm2.5"] ?? airObj.pm25);
  const pm10Val = Number(airObj.pm10);

  const alarmRaw = json.data.alarm;
  const alerts = [];
  const alarmEntries = Array.isArray(alarmRaw)
    ? alarmRaw
    : alarmRaw && typeof alarmRaw === "object"
    ? Object.values(alarmRaw)
    : [];
  for (const al of alarmEntries) {
    if (!al || typeof al !== "object") continue;
    const title = [al.province, al.city, al.type_name, al.level_name]
      .filter(Boolean)
      .join(" ");
    if (!title && !al.detail) continue;
    alerts.push({
      title: title ? `${title}预警` : "气象灾害预警",
      level: normalizeAlertLevel(al.level_name || al.level_code),
      detail: al.detail || al.content || "请注意防范相关气象变化。",
      time: al.update_time || "",
    });
  }

  const indexObj = json.data.index || {};
  const lifeIndices = Object.values(indexObj)
    .filter((x) => x && typeof x === "object" && x.name && x.info)
    .slice(0, 6)
    .map((x) => ({
      name: x.name,
      info: x.info,
      detail: x.detail || "",
    }));

  const pressureVal = Number(obs.pressure);

  return enrichNormalizedExtras(
    {
      sourceName: "腾讯天气",
      utc_offset_seconds: utcOffset,
      current: {
        time: hTime[0] || nowIso,
        temperature_2m: curTemp,
        relative_humidity_2m: curHum,
        apparent_temperature: calcApparentTemp(curTemp, curHum, curWind),
        is_day: curIsDay,
        precipitation: curPrecip,
        rain: curCode === 71 ? 0 : curPrecip,
        showers: 0,
        snowfall: curCode === 71 ? curPrecip : 0,
        weather_code: curCode,
        wind_speed_10m: curWind,
        wind_direction_10m: curDir,
      },
      hourly: {
        time: hTime,
        temperature_2m: hTemp,
        relative_humidity_2m: hHum,
        apparent_temperature: hApp,
        precipitation_probability: hProb,
        precipitation: hPrecip,
        rain: hRain,
        snowfall: hSnow,
        weather_code: hCode,
        wind_speed_10m: hWind,
        wind_direction_10m: hDir,
        is_day: hIsDay,
      },
      daily: {
        time: dTime,
        weather_code: dCode,
        temperature_2m_max: dMax,
        temperature_2m_min: dMin,
        precipitation_probability_max: dProb,
        wind_speed_10m_max: dWind,
        sunrise: dSunrise,
        sunset: dSunset,
      },
      extras: {
        aqi: Number.isFinite(aqiVal) ? aqiVal : null,
        aqiName: airObj.aqi_name || "",
        pm25: Number.isFinite(pm25Val) ? pm25Val : null,
        pm10: Number.isFinite(pm10Val) ? pm10Val : null,
        pressure: Number.isFinite(pressureVal) && pressureVal > 500 ? pressureVal : null,
        alerts,
        lifeIndices,
      },
    },
    lat,
    lon
  );
}

export async function fetchQWeatherNormalized(lat, lon) {
  const host = (state.settings.qweatherHost || "")
    .replace(/^https?:\/\//i, "")
    .replace(/\/+$/, "");
  const key = (state.settings.qweatherKey || "").trim();
  if (!host || !key) {
    throw new Error("请先在设置中配置和风天气 Host 与 API Key");
  }

  const loc = `${lon.toFixed(2)},${lat.toFixed(2)}`;
  const headers = { "X-QW-Api-Key": key };
  const [nowRes, h24Res, d7Res, warnRes, airRes, minRes] = await Promise.allSettled([
    fetchJsonUnified(`https://${host}/v7/weather/now?location=${loc}&lang=zh`, headers),
    fetchJsonUnified(`https://${host}/v7/weather/24h?location=${loc}&lang=zh`, headers),
    fetchJsonUnified(`https://${host}/v7/weather/7d?location=${loc}&lang=zh`, headers),
    fetchJsonUnified(`https://${host}/v7/warning/now?location=${loc}&lang=zh`, headers, 5000),
    fetchJsonUnified(`https://${host}/v7/air/now?location=${loc}&lang=zh`, headers, 5000),
    fetchJsonUnified(`https://${host}/v7/minutely/5m?location=${loc}&lang=zh`, headers, 5000),
  ]);

  const nowJson = nowRes.status === "fulfilled" ? nowRes.value : null;
  if (nowJson?.code !== "200" || !nowJson?.now) {
    throw new Error(`和风天气返回错误码: ${nowJson?.code || "未知"}`);
  }
  const h24Json = h24Res.status === "fulfilled" ? h24Res.value : null;
  const d7Json = d7Res.status === "fulfilled" ? d7Res.value : null;

  const now = nowJson.now;
  const utcOffset = estimateUtcOffsetSeconds(lon, lat);
  const nowIso = (now.obsTime || "").slice(0, 16) || formatLocalIso(Date.now(), utcOffset);
  const curTemp = Number(now.temp);
  const curApp = Number(now.feelsLike ?? curTemp);
  const curHum = Number(now.humidity ?? 50);
  const curWind = Number(now.windSpeed ?? 8);
  const curDir = Number(now.wind360 ?? 0);
  const curPrecip = Number(now.precip ?? 0);
  const curCode = qweatherIconToWmo(now.icon);
  const curHour = Number(nowIso.slice(11, 13));
  const curIsDay = curHour >= 6 && curHour < 18 ? 1 : 0;

  const hourlyArr = Array.isArray(h24Json?.hourly) ? h24Json.hourly : [];
  const hTime = [];
  const hTemp = [];
  const hHum = [];
  const hApp = [];
  const hProb = [];
  const hPrecip = [];
  const hRain = [];
  const hSnow = [];
  const hCode = [];
  const hWind = [];
  const hDir = [];
  const hIsDay = [];

  for (const hItem of hourlyArr) {
    const iso = (hItem.fxTime || "").slice(0, 16);
    const t = Number(hItem.temp);
    const hum = Number(hItem.humidity ?? curHum);
    const wk = Number(hItem.windSpeed ?? curWind);
    const wd = Number(hItem.wind360 ?? curDir);
    const p = Number(hItem.precip ?? 0);
    const pop = Number(hItem.pop ?? 0);
    const wmo = qweatherIconToWmo(hItem.icon);
    const hh = Number(iso.slice(11, 13));
    hTime.push(iso);
    hTemp.push(t);
    hHum.push(hum);
    hApp.push(calcApparentTemp(t, hum, wk));
    hProb.push(pop);
    hPrecip.push(p);
    hRain.push(wmo === 71 ? 0 : p);
    hSnow.push(wmo === 71 ? p : 0);
    hCode.push(wmo);
    hWind.push(wk);
    hDir.push(wd);
    hIsDay.push(hh >= 6 && hh < 18 ? 1 : 0);
  }

  const dailyArr = Array.isArray(d7Json?.daily) ? d7Json.daily : [];
  const dTime = [];
  const dCode = [];
  const dMax = [];
  const dMin = [];
  const dProb = [];
  const dWind = [];
  const dSunrise = [];
  const dSunset = [];

  for (const dItem of dailyArr.slice(0, 7)) {
    const wmo = qweatherIconToWmo(dItem.iconDay);
    dTime.push(dItem.fxDate);
    dCode.push(wmo);
    dMax.push(Number(dItem.tempMax));
    dMin.push(Number(dItem.tempMin));
    dProb.push(wmo >= 61 ? 65 : wmo >= 51 ? 40 : 10);
    dWind.push(Number(dItem.windSpeedDay ?? 12));
    dSunrise.push(`${dItem.fxDate}T${dItem.sunrise || "06:30"}`);
    dSunset.push(`${dItem.fxDate}T${dItem.sunset || "18:00"}`);
  }

  const warnJson = warnRes.status === "fulfilled" ? warnRes.value : null;
  const alerts =
    warnJson?.code === "200" && Array.isArray(warnJson.warning)
      ? warnJson.warning.map((w) => ({
          title: w.title || `${w.typeName || "气象"}${w.level || ""}预警`,
          level: normalizeAlertLevel(w.severityColor || w.level),
          detail: w.text || "请注意防范相关气象变化。",
          time: w.pubTime || "",
        }))
      : [];

  const airJson = airRes.status === "fulfilled" ? airRes.value : null;
  const airNow = airJson?.code === "200" ? airJson.now : null;

  let minutely = null;
  const minJson = minRes.status === "fulfilled" ? minRes.value : null;
  if (minJson?.code === "200" && Array.isArray(minJson.minutely) && minJson.minutely.length) {
    const bins = [];
    for (let g = 0; g < 8; g++) {
      const sliceItems = minJson.minutely.slice(g * 3, g * 3 + 3);
      const maxP = sliceItems.reduce((m, x) => Math.max(m, Number(x.precip || 0)), 0);
      bins.push({
        label: `${(g + 1) * 15}分`,
        precipMm: Number(maxP.toFixed(2)),
        prob: maxP > 0.05 ? 75 : 5,
      });
    }
    const hasRain = bins.some((b) => b.precipMm > 0.02) || curPrecip > 0.05;
    minutely = {
      hasRain,
      summary: minJson.summary || (hasRain ? "未来 2 小时存在降水" : "未来 2 小时无降水"),
      bins,
    };
  }

  return enrichNormalizedExtras(
    {
      sourceName: "和风天气",
      utc_offset_seconds: utcOffset,
      current: {
        time: nowIso,
        temperature_2m: curTemp,
        relative_humidity_2m: curHum,
        apparent_temperature: curApp,
        is_day: curIsDay,
        precipitation: curPrecip,
        rain: curCode === 71 ? 0 : curPrecip,
        showers: 0,
        snowfall: curCode === 71 ? curPrecip : 0,
        weather_code: curCode,
        wind_speed_10m: curWind,
        wind_direction_10m: curDir,
      },
      hourly: {
        time: hTime,
        temperature_2m: hTemp,
        relative_humidity_2m: hHum,
        apparent_temperature: hApp,
        precipitation_probability: hProb,
        precipitation: hPrecip,
        rain: hRain,
        snowfall: hSnow,
        weather_code: hCode,
        wind_speed_10m: hWind,
        wind_direction_10m: hDir,
        is_day: hIsDay,
      },
      daily: {
        time: dTime,
        weather_code: dCode,
        temperature_2m_max: dMax,
        temperature_2m_min: dMin,
        precipitation_probability_max: dProb,
        wind_speed_10m_max: dWind,
        sunrise: dSunrise,
        sunset: dSunset,
      },
      extras: {
        aqi: airNow ? Number(airNow.aqi) : null,
        aqiName: airNow?.category || "",
        pm25: airNow ? Number(airNow.pm2p5) : null,
        pm10: airNow ? Number(airNow.pm10) : null,
        uvIndex: dailyArr[0]?.uvIndex ? Number(dailyArr[0].uvIndex) : null,
        uvEstimated: !dailyArr[0]?.uvIndex,
        pressure: Number.isFinite(Number(now.pressure)) ? Number(now.pressure) : null,
        visibility: Number.isFinite(Number(now.vis)) ? Number(now.vis) : null,
        dewPoint: Number.isFinite(Number(now.dew)) ? Number(now.dew) : null,
        alerts,
        minutely,
      },
    },
    lat,
    lon
  );
}

export async function fetchNormalizedForecast(lat, lon, knownName = "", geoInfo = null) {
  const ds = state.settings.dataSource;
  if (ds === "qq") {
    return await fetchQqNormalized(lat, lon, knownName, geoInfo);
  }
  if (ds === "metno") {
    return await fetchMetNoNormalized(lat, lon, "挪威气象");
  }
  if (ds === "qweather") {
    return await fetchQWeatherNormalized(lat, lon);
  }
  return await fetchOpenMeteoNormalized(lat, lon);
}

export async function unifiedCitySearch(query) {
  const q = (query || "").trim();
  if (!q) return [];

  const localMatches = searchBuiltinCities(q);
  const merged = [...localMatches];
  const seenKeys = new Set(
    localMatches.map(
      (c) => `${shortCityName(c.name)}:${c.latitude.toFixed(1)}:${c.longitude.toFixed(1)}`
    )
  );
  const pushUnique = (item) => {
    if (
      !item ||
      !item.name ||
      !Number.isFinite(item.latitude) ||
      !Number.isFinite(item.longitude)
    ) {
      return;
    }
    const dup = merged.some(
      (m) =>
        normalizeCityToken(m.name) === normalizeCityToken(item.name) &&
        Math.hypot(m.latitude - item.latitude, m.longitude - item.longitude) < 0.35
    );
    const key = `${shortCityName(item.name)}:${item.latitude.toFixed(
      1
    )}:${item.longitude.toFixed(1)}`;
    if (!dup && !seenKeys.has(key)) {
      seenKeys.add(key);
      merged.push(item);
    }
  };

  const ds = state.settings.dataSource;
  try {
    if (
      ds === "qweather" &&
      state.settings.qweatherHost &&
      state.settings.qweatherKey
    ) {
      const host = state.settings.qweatherHost
        .replace(/^https?:\/\//i, "")
        .replace(/\/+$/, "");
      const json = await fetchJsonUnified(
        `https://${host}/geo/v2/city/lookup?location=${encodeURIComponent(
          q
        )}&number=6&lang=zh`,
        { "X-QW-Api-Key": state.settings.qweatherKey.trim() },
        4500
      );
      if (json?.code === "200" && Array.isArray(json.location)) {
        json.location.forEach((loc) => {
          pushUnique({
            name: loc.name,
            admin1: loc.adm1 || "",
            country: loc.country || "",
            latitude: Number(loc.lat),
            longitude: Number(loc.lon),
          });
        });
      }
    } else if (ds === "qq" && getPixelWidgetPlugin()?.httpGet) {
      const json = await fetchJsonUnified(
        `https://wis.qq.com/city/like?source=pc&city=${encodeURIComponent(q)}`,
        {},
        4000
      );
      Object.values(json?.data || {}).forEach((entry) => {
        const parts = String(entry).split(",").map((s) => s.trim());
        const prov = parts[0] || "";
        const city = parts[1] || parts[0] || "";
        const county = parts[2] || "";
        const display = county || city;
        const known =
          findBuiltinChinaCity(35, 105, city) || findBuiltinChinaCity(35, 105, prov);
        if (known) {
          pushUnique({
            name: display,
            admin1: prov,
            country: "中国",
            latitude: known.lat,
            longitude: known.lon,
            qqProvince: prov,
            qqCity: city,
          });
        }
      });
    } else if (ds === "openmeteo" || merged.length === 0) {
      const url = `${CONFIG.geocodingApi}?name=${encodeURIComponent(
        q
      )}&count=6&language=zh&format=json`;
      const data = await fetchJsonUnified(url, {}, ds === "openmeteo" ? 5000 : 2500);
      (data?.results || []).forEach(pushUnique);
    }
  } catch {
    // 保留本地匹配结果
  }

  return merged.slice(0, 8);
}

export function formatGeoDisplayName(geo) {
  if (!geo) return "";
  const parts = [];
  const base = geo.city || geo.province || "";
  if (base) parts.push(base);
  if (geo.district && geo.district !== base) parts.push(geo.district);
  if (geo.street && geo.street !== geo.district && geo.street !== base) {
    parts.push(geo.street);
  }
  return parts.join(" · ");
}

export async function reverseGeocodeDetailed(lat, lon) {
  const ds = state.settings.dataSource;
  if (ds === "qweather" && state.settings.qweatherHost && state.settings.qweatherKey) {
    try {
      const host = state.settings.qweatherHost
        .replace(/^https?:\/\//i, "")
        .replace(/\/+$/, "");
      const url = `https://${host}/geo/v2/city/lookup?location=${lon.toFixed(
        2
      )},${lat.toFixed(2)}&lang=zh`;
      const data = await fetchJsonUnified(
        url,
        { "X-QW-Api-Key": state.settings.qweatherKey.trim() },
        4000
      );
      const loc = data?.location?.[0];
      if (loc?.name) {
        const geo = {
          province: loc.adm1 || "",
          city: loc.adm2 || loc.name,
          district: loc.name !== (loc.adm2 || "") ? loc.name : "",
          street: "",
        };
        const displayName =
          loc.country && loc.country !== "中国"
            ? `${loc.name} · ${loc.country}`
            : formatGeoDisplayName(geo) || loc.name;
        return { ...geo, displayName };
      }
    } catch {
      // 回退
    }
  }

  let geo = { province: "", city: "", district: "", street: "" };
  let country = "";

  // 1) BigDataCloud 免 Key 逆地理编码（含省/市/区县/街道层级，大陆可直连）
  try {
    const bdcUrl = `https://api.bigdatacloud.net/data/reverse-geocode-client?latitude=${lat.toFixed(
      5
    )}&longitude=${lon.toFixed(5)}&localityLanguage=zh-Hans`;
    const bdc = await fetchJsonUnified(bdcUrl, {}, 4500);
    if (bdc) {
      country = bdc.countryName || "";
      geo.province = bdc.principalSubdivision || "";
      geo.city = bdc.city || geo.province;
      geo.district =
        bdc.locality && bdc.locality !== geo.city ? bdc.locality : "";
      const admins = Array.isArray(bdc.localityInfo?.administrative)
        ? bdc.localityInfo.administrative
        : [];
      for (let i = admins.length - 1; i >= 0; i--) {
        const nm = String(admins[i]?.name || "").trim();
        if (
          nm &&
          nm !== country &&
          nm !== geo.province &&
          nm !== geo.city &&
          nm !== geo.district &&
          !/^中华人民共和国$|^中国$/.test(nm)
        ) {
          geo.street = nm;
          break;
        }
      }
    }
  } catch {
    // 回退 Nominatim
  }

  // 2) 若尚未拿到街道或区县，使用 Nominatim zoom=16 补齐街道/社区/道路
  if (!geo.street || !geo.district) {
    try {
      const url = `${CONFIG.nominatimReverseApi}?format=jsonv2&lat=${lat.toFixed(
        5
      )}&lon=${lon.toFixed(5)}&zoom=16&accept-language=zh-CN`;
      const data = await fetchJsonUnified(
        url,
        { "User-Agent": "PixelMeteoApp/1.0 (https://github.com/pixel-meteo)" },
        3200
      );
      const addr = data?.address || {};
      if (!country && addr.country) country = addr.country;
      if (!geo.province) geo.province = addr.state || addr.province || "";
      if (!geo.city) {
        geo.city = addr.city || addr.town || addr.state || addr.country || "";
      }
      if (!geo.district) {
        geo.district =
          addr.city_district || addr.district || addr.county || "";
      }
      if (!geo.street) {
        geo.street =
          addr.suburb || addr.neighbourhood || addr.road || addr.village || "";
      }
    } catch {
      // 忽略
    }
  }

  let displayName = formatGeoDisplayName(geo);
  if (displayName && country && !/中国|中华人民共和国/.test(country) && !displayName.includes(country)) {
    displayName = `${displayName} · ${country}`;
  }

  if (!displayName) {
    displayName = findNearestBuiltinCity(lat, lon, 1.2) || "";
  }
  return displayName ? { ...geo, displayName } : null;
}

export async function reverseGeocodeName(lat, lon) {
  const res = await reverseGeocodeDetailed(lat, lon);
  return res?.displayName || null;
}
