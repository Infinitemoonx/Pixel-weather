// =========================================================================
// WMO 气象代码映射、天文光照/月相计算、AQI/UV/RPG Buff 与数据源转换工具
// =========================================================================

export const DEG2RAD = Math.PI / 180;
export const RAD2DEG = 180 / Math.PI;

export function getWeatherMeta(code, isDay = 1) {
  if (code === 0) {
    return {
      label: isDay ? "晴朗" : "晴夜",
      icon: isDay ? "clear-day" : "clear-night",
      precipKind: "none",
    };
  }
  if (code === 1 || code === 2) {
    return {
      label: isDay ? "少云转多云" : "夜间少云",
      icon: isDay ? "partly-cloudy" : "partly-cloudy-night",
      precipKind: "none",
    };
  }
  if (code === 3) {
    return { label: "阴天", icon: "cloudy", precipKind: "none" };
  }
  if (code === 45 || code === 48) {
    return { label: "雾 / 冻雾", icon: "fog", precipKind: "none" };
  }
  if (code >= 51 && code <= 57) {
    return { label: "毛毛雨", icon: "drizzle", precipKind: "drizzle" };
  }
  if ((code >= 61 && code <= 67) || (code >= 80 && code <= 82)) {
    const heavy = code === 65 || code === 82;
    return {
      label: heavy ? "强降雨" : "降雨",
      icon: "rain",
      precipKind: "rain",
    };
  }
  if ((code >= 71 && code <= 77) || code === 85 || code === 86) {
    return { label: "降雪", icon: "snow", precipKind: "snow" };
  }
  if (code >= 95 && code <= 99) {
    return { label: "雷暴", icon: "thunderstorm", precipKind: "thunder" };
  }
  return { label: "多云", icon: "cloudy", precipKind: "none" };
}

export function formatCoords(lat, lon) {
  const latStr = `${Math.abs(lat).toFixed(2)}°${lat >= 0 ? "N" : "S"}`;
  const lonStr = `${Math.abs(lon).toFixed(2)}°${lon >= 0 ? "E" : "W"}`;
  return `${latStr}, ${lonStr}`;
}

export function getWindDirectionText(deg) {
  const dirs = [
    "北风",
    "东北偏北",
    "东北风",
    "东北偏东",
    "东风",
    "东南偏东",
    "东南风",
    "东南偏南",
    "南风",
    "西南偏南",
    "西南风",
    "西南偏西",
    "西风",
    "西北偏西",
    "西北风",
    "西北偏北",
  ];
  const idx = Math.round((((deg % 360) + 360) % 360) / 22.5) % 16;
  return dirs[idx];
}

export function getWindBeaufortLevel(kmh) {
  const thresholds = [1, 5, 11, 19, 28, 38, 49, 61, 74, 88, 102, 117];
  for (let i = 0; i < thresholds.length; i++) {
    if (kmh <= thresholds[i]) return i;
  }
  return 12;
}

export function getTempColor(temp) {
  if (temp <= 0) return "#5ec2b7";
  if (temp <= 14) return "#84d97c";
  if (temp <= 26) return "#f2c14e";
  return "#e06c65";
}

export function getWindColor(kmh, isDaylight = false) {
  if (isDaylight) {
    if (kmh < 12) return "#0f7a72";
    if (kmh < 28) return "#2f8f46";
    if (kmh < 48) return "#d4821c";
    return "#c94038";
  }
  if (kmh < 12) return "#5ec2b7";
  if (kmh < 28) return "#84d97c";
  if (kmh < 48) return "#f2c14e";
  return "#e06c65";
}

export function windToUV(speedKmh, dirDeg) {
  const rad = (dirDeg || 0) * DEG2RAD;
  const spd = speedKmh || 0;
  return {
    u: -spd * Math.sin(rad),
    v: -spd * Math.cos(rad),
  };
}

export function wrapLon180(lon) {
  return ((((lon + 180) % 360) + 360) % 360) - 180;
}

export function parseOpenMeteoLocalToUtcMs(isoLocal, utcOffsetSeconds = 0) {
  if (!isoLocal || isoLocal.length < 16) return Date.now();
  const y = Number(isoLocal.slice(0, 4));
  const m = Number(isoLocal.slice(5, 7));
  const d = Number(isoLocal.slice(8, 10));
  const hh = Number(isoLocal.slice(11, 13));
  const mm = Number(isoLocal.slice(14, 16));
  return Date.UTC(y, m - 1, d, hh, mm, 0) - utcOffsetSeconds * 1000;
}

export function getSubsolarPoint(utcMs) {
  const dt = new Date(utcMs);
  const startOfYear = Date.UTC(dt.getUTCFullYear(), 0, 1, 0, 0, 0);
  const dayOfYear = Math.floor((utcMs - startOfYear) / 86400000) + 1;
  const utcHours =
    dt.getUTCHours() + dt.getUTCMinutes() / 60 + dt.getUTCSeconds() / 3600;

  const declRad =
    -23.44 * DEG2RAD * Math.cos(((2 * Math.PI) / 365) * (dayOfYear + 10));
  const bRad = ((2 * Math.PI) / 365) * (dayOfYear - 81);
  const eotMin =
    9.87 * Math.sin(2 * bRad) - 7.53 * Math.cos(bRad) - 1.5 * Math.sin(bRad);
  const subLonDeg = (((12 - utcHours - eotMin / 60) * 15 + 540) % 360) - 180;
  return {
    declRad,
    sinDecl: Math.sin(declRad),
    cosDecl: Math.cos(declRad),
    subLonDeg,
    subLonRad: subLonDeg * DEG2RAD,
  };
}

export function getSolarAltitudeInfo(latDeg, lonDeg, subsolar) {
  const latRad = latDeg * DEG2RAD;
  const lonRad = lonDeg * DEG2RAD;
  const dLon = lonRad - subsolar.subLonRad;
  const sinAlt = Math.max(
    -1,
    Math.min(
      1,
      Math.sin(latRad) * subsolar.sinDecl +
        Math.cos(latRad) * subsolar.cosDecl * Math.cos(dLon)
    )
  );
  return {
    sinAlt,
    altDeg: Math.asin(sinAlt) * RAD2DEG,
    isMorning: Math.sin(dLon) < 0,
  };
}

export function classifyLightPhase(altDeg, isMorning) {
  if (altDeg > 8) return "day";
  if (altDeg >= -6) return isMorning ? "dawn" : "dusk";
  return "night";
}

export function getOvercastDimFactor(weatherCode) {
  if (weatherCode === 3 || (weatherCode >= 51 && weatherCode <= 57)) return 0.65;
  if (weatherCode >= 61) return 0.85;
  if (
    weatherCode === 1 ||
    weatherCode === 2 ||
    weatherCode === 45 ||
    weatherCode === 48
  ) {
    return 0.35;
  }
  return 0;
}

export function computeSliceLighting(utcMs, lat, lon, weatherCode) {
  const subsolar = getSubsolarPoint(utcMs);
  const { altDeg, isMorning } = getSolarAltitudeInfo(lat, lon, subsolar);
  const lightPhase = classifyLightPhase(altDeg, isMorning);
  const rawDaylight = Math.max(0, Math.min(1, (altDeg + 10) / 30));
  const daylight = Math.round(rawDaylight * 8) / 8;
  const overcastDim = getOvercastDimFactor(weatherCode);
  return {
    solarAltDeg: altDeg,
    lightPhase,
    daylight,
    isOvercast: overcastDim >= 0.6,
  };
}

export function getLightPhaseMeta(phase) {
  const mapMeta = {
    day: { label: "白昼", color: "#f2c14e" },
    dawn: { label: "拂晓", color: "#e89c4a" },
    dusk: { label: "黄昏", color: "#d96459" },
    night: { label: "夜间", color: "#8ba4f2" },
  };
  return mapMeta[phase] || mapMeta.day;
}

export function formatDayLabel(dateStr, index) {
  if (index === 0) return "今天";
  if (index === 1) return "明天";
  const [y, m, d] = dateStr.split("-").map(Number);
  const dt = new Date(Date.UTC(y, m - 1, d));
  const names = ["周日", "周一", "周二", "周三", "周四", "周五", "周六"];
  return names[dt.getUTCDay()];
}

export function calcApparentTemp(tempC, humidityPct, windKmh) {
  const t = Number(tempC) || 0;
  const rh = Math.max(0, Math.min(100, Number(humidityPct) || 50));
  const ws = (Number(windKmh) || 0) / 3.6;
  const e = (rh / 100) * 6.105 * Math.exp((17.27 * t) / (237.7 + t));
  return Number((t + 0.33 * e - 0.7 * ws - 4.0).toFixed(1));
}

export function calcDewPoint(tempC, humidityPct) {
  const t = Number(tempC) || 0;
  const rh = Math.max(1, Math.min(100, Number(humidityPct) || 50));
  const a = 17.27;
  const b = 237.7;
  const alpha = (a * t) / (b + t) + Math.log(rh / 100);
  return Number(((b * alpha) / (a - alpha)).toFixed(1));
}

export function estimateUvIndex(solarAltDeg, weatherCode) {
  if (!Number.isFinite(solarAltDeg) || solarAltDeg <= 0) return 0;
  const sinAlt = Math.sin(solarAltDeg * DEG2RAD);
  let base = sinAlt * 10.5;
  if (weatherCode >= 61) base *= 0.25;
  else if (weatherCode === 3 || weatherCode === 45 || weatherCode === 48) base *= 0.42;
  else if (weatherCode === 1 || weatherCode === 2) base *= 0.75;
  return Math.max(0, Math.min(12, Math.round(base)));
}

export function calcMoonPhase(dateObj = new Date()) {
  const synodic = 29.53058867;
  const refUtc = Date.UTC(2000, 0, 6, 18, 14, 0);
  const days = (dateObj.getTime() - refUtc) / 86400000;
  const cycle = ((days % synodic) + synodic) % synodic;
  const frac = cycle / synodic;
  const illum = Math.round(((1 - Math.cos(frac * Math.PI * 2)) / 2) * 100);
  let name = "满月";
  let icon = "moon-full";
  if (frac < 0.04 || frac >= 0.96) {
    name = "新月";
    icon = "moon-new";
  } else if (frac < 0.22) {
    name = "蛾眉月";
    icon = "moon-waxing";
  } else if (frac < 0.28) {
    name = "上弦月";
    icon = "moon-waxing";
  } else if (frac < 0.46) {
    name = "盈凸月";
    icon = "moon-waxing";
  } else if (frac < 0.54) {
    name = "满月";
    icon = "moon-full";
  } else if (frac < 0.72) {
    name = "亏凸月";
    icon = "moon-waning";
  } else if (frac < 0.78) {
    name = "下弦月";
    icon = "moon-waning";
  } else {
    name = "残月";
    icon = "moon-waning";
  }
  return {
    ageDays: Number(cycle.toFixed(1)),
    illumination: illum,
    fraction: frac,
    name,
    icon,
  };
}

export function getAqiMeta(aqi) {
  if (!Number.isFinite(aqi) || aqi < 0) {
    return { tier: 0, label: "暂无", color: "#9aa8c7", advice: "当前数据源未提供空气质量读数" };
  }
  if (aqi <= 50) {
    return { tier: 1, label: "优", color: "#84d97c", advice: "空气清新，适合户外活动与开窗通风" };
  }
  if (aqi <= 100) {
    return { tier: 2, label: "良", color: "#f2c14e", advice: "空气质量可接受，敏感人群适度减少剧烈运动" };
  }
  if (aqi <= 150) {
    return { tier: 3, label: "轻度污染", color: "#e89c4a", advice: "易感人群建议外出佩戴口罩" };
  }
  if (aqi <= 200) {
    return { tier: 4, label: "中度污染", color: "#e06c65", advice: "减少长时间户外高强度运动" };
  }
  if (aqi <= 300) {
    return { tier: 5, label: "重度污染", color: "#a77bd6", advice: "建议关闭门窗并开启空气净化" };
  }
  return { tier: 6, label: "严重污染", color: "#d6456b", advice: "尽量避免外出，全员做好防护" };
}

export function getUvMeta(uv) {
  const val = Number.isFinite(uv) ? Math.max(0, Math.round(uv)) : 0;
  if (val <= 2) return { tier: 1, label: "最弱", color: "#84d97c", advice: "无需特殊防晒，放心出行" };
  if (val <= 5) return { tier: 2, label: "中等", color: "#f2c14e", advice: "午间出行建议涂抹防晒或戴遮阳帽" };
  if (val <= 7) return { tier: 3, label: "强", color: "#e89c4a", advice: "避免正午暴晒，建议 SPF30+ 防晒" };
  if (val <= 10) return { tier: 4, label: "很强", color: "#e06c65", advice: "务必采取太阳镜、遮阳伞与防晒霜" };
  return { tier: 5, label: "极强", color: "#a77bd6", advice: "紫外线爆表，尽量待在室内或阴凉处" };
}

export function buildRpgBuffs(slice, dailyInfo, extras) {
  if (!slice) return [];
  const buffs = [];
  const temp = Number(slice.temp ?? 20);
  const app = Number(slice.apparent ?? temp);
  const wind = Number(slice.windSpeed ?? 0);
  const rainProb = Number(slice.precipProb ?? 0);
  const code = Number(slice.weatherCode ?? 0);
  const aqi = extras?.aqi;
  const uv = Number(extras?.uvIndex ?? 0);

  // 1. 装备/穿衣建议
  if (app <= 5) {
    buffs.push({
      id: "armor",
      tag: "[装备: 羽绒重甲]",
      kind: "warn",
      icon: "shirt",
      detail: `体感 ${Math.round(app)}°C 寒冷，建议厚羽绒服 + 保暖内搭 + 围巾护颈。`,
    });
  } else if (app <= 15) {
    buffs.push({
      id: "armor",
      tag: "[装备: 风衣/夹克]",
      kind: "neutral",
      icon: "shirt",
      detail: `体感 ${Math.round(app)}°C 偏凉，适合卫衣、针织衫叠穿防风外套。`,
    });
  } else if (app <= 26) {
    buffs.push({
      id: "armor",
      tag: "[装备: 轻便长袖]",
      kind: "buff",
      icon: "shirt",
      detail: `体感 ${Math.round(app)}°C 舒适宜人，单穿长袖或短袖配薄衫即可。`,
    });
  } else {
    buffs.push({
      id: "armor",
      tag: "[!高温耐力消耗]",
      kind: "debuff",
      icon: "thermometer",
      detail: `体感达 ${Math.round(app)}°C，宜穿透气浅色短袖并及时补充水分电解质。`,
    });
  }

  // 2. 降水/带伞
  if (code >= 95) {
    buffs.push({
      id: "rain",
      tag: "[!雷暴警戒]",
      kind: "debuff",
      icon: "thunderstorm",
      detail: "存在雷暴活动风险，出行远离空旷高地与大树，尽量乘坐室内交通。",
    });
  } else if (code >= 51 || rainProb >= 45 || slice.precip > 0.1) {
    buffs.push({
      id: "rain",
      tag: "[+携带雨具]",
      kind: "warn",
      icon: "umbrella",
      detail: `降水概率 ${Math.round(rainProb)}%，包内常备折叠伞或防水外套，防湿滑减速。`,
    });
  } else {
    buffs.push({
      id: "rain",
      tag: "[+干燥无雨]",
      kind: "buff",
      icon: "clear-day",
      detail: "近期无明显降水干扰，适合通勤骑行、户外跑图或洗车晾晒。",
    });
  }

  // 3. 风力状态
  const bft = getWindBeaufortLevel(wind);
  if (bft >= 6) {
    buffs.push({
      id: "wind",
      tag: `[!强风减速 Lv.${bft}]`,
      kind: "debuff",
      icon: "wind-vane",
      detail: `阵风可达 ${bft} 级，骑行逆风阻力大，注意高空坠物与广告牌。`,
    });
  } else if (bft >= 4) {
    buffs.push({
      id: "wind",
      tag: `[微风拂面 Lv.${bft}]`,
      kind: "neutral",
      icon: "wind-vane",
      detail: `风力 ${bft} 级，体感略带风感，早晚注意防风。`,
    });
  }

  // 4. UV 防晒
  if (uv >= 6) {
    buffs.push({
      id: "uv",
      tag: `[!光敏防晒 UV${Math.round(uv)}]`,
      kind: "warn",
      icon: "uv",
      detail: "紫外线强度高，暴晒容易触发晒伤 Debuff，请装备墨镜与防晒霜。",
    });
  }

  // 5. AQI 呼吸护盾
  if (Number.isFinite(aqi)) {
    const aqiInfo = getAqiMeta(aqi);
    if (aqi <= 50) {
      buffs.push({
        id: "aqi",
        tag: `[+清新呼吸 ${Math.round(aqi)}]`,
        kind: "buff",
        icon: "aqi",
        detail: `AQI ${Math.round(aqi)} (${aqiInfo.label})，肺部回复速率 +20%，极佳户外呼吸环境。`,
      });
    } else if (aqi > 100) {
      buffs.push({
        id: "aqi",
        tag: `[!佩戴口罩 AQI${Math.round(aqi)}]`,
        kind: "debuff",
        icon: "shield",
        detail: `当前空气${aqiInfo.label}，建议装备防护口罩并缩短户外停留时间。`,
      });
    }
  }

  // 6. 温差预警
  if (dailyInfo && Number.isFinite(dailyInfo.max) && Number.isFinite(dailyInfo.min)) {
    const span = Math.round(dailyInfo.max - dailyInfo.min);
    if (span >= 11) {
      buffs.push({
        id: "span",
        tag: `[昼夜温差 ${span}°]`,
        kind: "warn",
        icon: "thermometer",
        detail: `今日温差达 ${span}°C，早晚寒凉午间回暖，建议洋葱式穿衣法灵活增减。`,
      });
    }
  }

  // 如果官方返回了额外生活指数摘要，附加说明
  if (Array.isArray(extras?.lifeIndices) && extras.lifeIndices.length > 0 && buffs[0]) {
    const firstTips = extras.lifeIndices
      .slice(0, 2)
      .map((x) => `${x.name}:${x.info}`)
      .join(" · ");
    if (firstTips) {
      buffs[0].detail += ` (${firstTips})`;
    }
  }

  return buffs;
}

export function formatRelativeAge(timestampMs) {
  if (!Number.isFinite(timestampMs)) return "未知";
  const diffSec = Math.max(0, Math.floor((Date.now() - timestampMs) / 1000));
  if (diffSec < 60) return "刚刚";
  const mins = Math.floor(diffSec / 60);
  if (mins < 60) return `${mins}分钟前`;
  const hrs = Math.floor(mins / 60);
  if (hrs < 24) return `${hrs}小时前`;
  return `${Math.floor(hrs / 24)}天前`;
}

export function estimateUtcOffsetSeconds(lon, lat) {
  if (lat >= 18 && lat <= 54 && lon >= 73 && lon <= 136) {
    return 28800;
  }
  return Math.round(lon / 15) * 3600;
}

export function formatLocalIso(utcMs, utcOffsetSec) {
  const d = new Date(utcMs + utcOffsetSec * 1000);
  const y = d.getUTCFullYear();
  const m = String(d.getUTCMonth() + 1).padStart(2, "0");
  const day = String(d.getUTCDate()).padStart(2, "0");
  const hh = String(d.getUTCHours()).padStart(2, "0");
  const mm = String(d.getUTCMinutes()).padStart(2, "0");
  return `${y}-${m}-${day}T${hh}:${mm}`;
}

export function calcSunriseSunset(lat, lon, utcOffsetSec, dateStr) {
  const [y, m, d] = dateStr.split("-").map(Number);
  const dayUtc = Date.UTC(y, m - 1, d, 0, 0, 0);
  const startYear = Date.UTC(y, 0, 1, 0, 0, 0);
  const doy = Math.floor((dayUtc - startYear) / 86400000) + 1;
  const decl = -23.44 * DEG2RAD * Math.cos(((2 * Math.PI) / 365) * (doy + 10));
  const bRad = ((2 * Math.PI) / 365) * (doy - 81);
  const eotMin =
    9.87 * Math.sin(2 * bRad) - 7.53 * Math.cos(bRad) - 1.5 * Math.sin(bRad);
  const latRad = Math.max(-65, Math.min(65, lat)) * DEG2RAD;
  const cosH0 = Math.max(
    -0.98,
    Math.min(
      0.98,
      (Math.sin(-0.833 * DEG2RAD) - Math.sin(latRad) * Math.sin(decl)) /
        (Math.cos(latRad) * Math.cos(decl))
    )
  );
  const halfDayMin = Math.acos(cosH0) * RAD2DEG * 4;
  const solarNoonMin = 720 - 4 * lon - eotMin + utcOffsetSec / 60;
  const fmtMin = (totalMin) => {
    const norm = ((Math.round(totalMin) % 1440) + 1440) % 1440;
    const hh = String(Math.floor(norm / 60)).padStart(2, "0");
    const mm = String(norm % 60).padStart(2, "0");
    return `${dateStr}T${hh}:${mm}`;
  };
  return {
    sunrise: fmtMin(solarNoonMin - halfDayMin),
    sunset: fmtMin(solarNoonMin + halfDayMin),
  };
}

export function cmaCodeToWmo(codeStr) {
  const c = String(codeStr || "01").trim().padStart(2, "0");
  if (c === "00") return 0;
  if (c === "01") return 2;
  if (c === "02") return 3;
  if (c === "03") return 80;
  if (c === "04" || c === "05") return 95;
  if (["06", "13", "14", "15", "16", "17", "26", "27", "28"].includes(c)) return 71;
  if (c === "07" || c === "21") return 61;
  if (c === "08" || c === "22") return 63;
  if (["09", "10", "11", "12", "23", "24", "25"].includes(c)) return 65;
  if (c === "19") return 66;
  if (
    ["18", "20", "29", "30", "31", "32", "49", "53", "54", "55", "56", "57", "58"].includes(c)
  ) {
    return 45;
  }
  return 2;
}

export function qqWindPowerToKmh(powerStr) {
  const kmhByBeaufort = [1, 4, 9, 15, 24, 33, 44, 55, 68, 81, 95, 110, 125];
  const s = String(powerStr || "").trim().replace(/级/g, "");
  let level = 2;
  if (s.includes("-")) {
    const parts = s.split("-");
    const a = parseInt(parts[0], 10);
    const b = parseInt(parts[1], 10);
    if (Number.isFinite(a) && Number.isFinite(b)) level = Math.round((a + b) / 2);
  } else if (s.startsWith("<") || s.startsWith("≤")) {
    const v = parseInt(s.slice(1), 10);
    if (Number.isFinite(v)) level = Math.max(1, v - 1);
  } else {
    const v = parseInt(s, 10);
    if (Number.isFinite(v)) level = v;
  }
  level = Math.max(0, Math.min(kmhByBeaufort.length - 1, level));
  return kmhByBeaufort[level];
}

export function qqWindDirToDeg(dirNameOrCode) {
  const s = String(dirNameOrCode || "").trim();
  const mapByName = {
    无持续风向: 0,
    东北风: 45,
    东风: 90,
    东南风: 135,
    南风: 180,
    西南风: 225,
    西风: 270,
    西北风: 315,
    北风: 0,
  };
  if (mapByName[s] !== undefined) return mapByName[s];
  const byCode = [0, 45, 90, 135, 180, 225, 270, 315, 0, 0];
  const codeNum = parseInt(s, 10);
  if (Number.isFinite(codeNum) && codeNum >= 0 && codeNum < byCode.length) {
    return byCode[codeNum];
  }
  return 0;
}

export function metNoSymbolToWmo(sym) {
  const s = String(sym || "")
    .toLowerCase()
    .replace(/_(day|night|polartwilight)$/, "");
  if (s === "clearsky") return 0;
  if (s === "fair" || s === "partlycloudy") return 2;
  if (s === "cloudy") return 3;
  if (s === "fog") return 45;
  if (s.includes("thunder")) return 95;
  if (s.includes("snow") || s.includes("sleet")) return 71;
  if (s.startsWith("heavyrain")) return 65;
  if (s.startsWith("lightrain")) return 51;
  if (s.includes("rain")) return 61;
  return 2;
}

export function qweatherIconToWmo(iconStr) {
  const code = parseInt(iconStr, 10);
  if (!Number.isFinite(code)) return 2;
  if (code === 100 || code === 150) return 0;
  if ((code >= 101 && code <= 103) || (code >= 151 && code <= 153)) return 2;
  if (code === 104 || code === 154) return 3;
  if ([300, 301, 350, 351].includes(code)) return 80;
  if (code >= 302 && code <= 304) return 95;
  if (code === 305 || code === 309) return 51;
  if ([306, 314, 315, 399].includes(code)) return 61;
  if ([307, 308, 310, 311, 312, 316, 317, 318].includes(code)) return 65;
  if (code >= 400 && code <= 499) return 71;
  if (code >= 500 && code <= 515) return 45;
  return 2;
}
