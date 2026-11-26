// =========================================================================
// 主界面视图：多城市收藏与滑动切换、GPS定位、预警、短临降水、RPG指数、
// 可展开7日预报、像素太阳轨道/月相、2×4扩展气象指标、下拉刷新
// =========================================================================
import { renderMiniLightIcon, renderPixelSvg } from "./icons.js";
import {
  formatTemp,
  formatTimeStr,
  formatHourOnly,
  formatWindSpeed,
  shortCityName,
  state,
} from "./state.js";
import {
  findCityIndex,
  getAnyCachedSummary,
  makeCityId,
  persistSavedCities,
} from "./storage.js";
import {
  formatGeoDisplayName,
  reverseGeocodeDetailed,
  unifiedCitySearch,
} from "./api.js";
import {
  playPixelSfx,
  requestNativeLocation,
  saveAndSyncSettings,
  syncWidgetToNative,
  triggerHaptic,
} from "./native-bridge.js";
import {
  buildRpgBuffs,
  calcMoonPhase,
  formatCoords,
  formatDayLabel,
  getAqiMeta,
  getLightPhaseMeta,
  getTempColor,
  getUvMeta,
  getWeatherMeta,
  getWindBeaufortLevel,
  getWindDirectionText,
} from "./weather-utils.js";
import {
  fetchLightweightWidgetWeather,
  selectCoordinates,
} from "./weather-controller.js";
import { switchViewMode } from "./router.js";

function getApparentComfortNote(temp, apparent) {
  const diff = apparent - temp;
  if (diff <= -3) return "受风寒影响，体感偏凉";
  if (diff >= 3) return "受湿度/日照影响，体感偏闷";
  return "与实际气温相近";
}

function getHumidityNote(hum) {
  if (hum < 35) return "空气偏干燥，注意补水";
  if (hum <= 70) return "体感舒适湿度区间";
  return "空气较潮湿";
}

function showHomeBannerToast(msg) {
  const el = document.getElementById("settings-toast");
  if (!el) return;
  el.textContent = msg;
  el.classList.add("is-open");
  clearTimeout(window.__pixelHomeToastTimer);
  window.__pixelHomeToastTimer = setTimeout(() => {
    el.classList.remove("is-open");
  }, 2300);
}

export function isCurrentCitySaved() {
  return findCityIndex(state.savedCities, state.lat, state.lon) >= 0;
}

export function toggleFavoriteCurrentCity() {
  const idx = findCityIndex(state.savedCities, state.lat, state.lon);
  if (idx >= 0) {
    const target = state.savedCities[idx];
    if (target.isGps) {
      showHomeBannerToast("当前定位槽位已固定在列表首位");
      return;
    }
    if (state.savedCities.length <= 1) {
      showHomeBannerToast("至少保留 1 个常用城市");
      return;
    }
    state.savedCities.splice(idx, 1);
    persistSavedCities(state.savedCities);
    showHomeBannerToast(`已移除收藏: ${shortCityName(target.name)}`);
  } else {
    state.savedCities.push({
      id: makeCityId(state.lat, state.lon),
      name: state.locationName,
      lat: state.lat,
      lon: state.lon,
      isGps: false,
    });
    persistSavedCities(state.savedCities);
    showHomeBannerToast(`已收藏城市: ${shortCityName(state.locationName)}`);
  }
  triggerHaptic("light");
  playPixelSfx("click");
  renderHomeQuickCities();
  renderCityPagerAndStar();
  if (document.getElementById("city-manager-modal")?.classList.contains("is-open")) {
    renderCityManagerList();
  }
}

export function renderCityPagerAndStar() {
  const starBtn = document.getElementById("btn-hero-star");
  if (starBtn) {
    const saved = isCurrentCitySaved();
    starBtn.classList.toggle("is-saved", saved);
    starBtn.innerHTML = renderPixelSvg(saved ? "star" : "star-empty", 15);
    starBtn.title = saved ? "已收藏（点击移除）" : "收藏此城市到滑动列表";
  }

  const pagerEl = document.getElementById("home-city-pager");
  if (!pagerEl) return;
  const activeIdx = findCityIndex(state.savedCities, state.lat, state.lon);
  state.activeCityIndex = activeIdx >= 0 ? activeIdx : 0;

  pagerEl.innerHTML = state.savedCities
    .map((c, idx) => {
      const active = idx === state.activeCityIndex && activeIdx >= 0;
      return `<button type="button" class="pager-dot ${c.isGps ? "is-gps" : ""} ${
        active ? "is-active" : ""
      }" data-city-idx="${idx}" title="${c.isGps ? "当前定位: " : ""}${shortCityName(
        c.name
      )}" aria-label="切换到 ${shortCityName(c.name)}"></button>`;
    })
    .join("");

  pagerEl.querySelectorAll(".pager-dot").forEach((dot) => {
    dot.addEventListener("click", () => {
      const idx = Number(dot.dataset.cityIdx);
      const city = state.savedCities[idx];
      if (!city) return;
      triggerHaptic("light");
      playPixelSfx("switch");
      selectCoordinates(city.lat, city.lon, city.name, "home");
    });
  });
}

export function renderHomeQuickCities() {
  const box = document.getElementById("home-quick-cities");
  if (!box) return;

  const list = state.savedCities;
  box.innerHTML = list
    .map((c, idx) => {
      const active =
        Math.abs(c.lat - state.lat) < 0.12 && Math.abs(c.lon - state.lon) < 0.12;
      const prefix = c.isGps ? "◎ " : idx === 0 && !list[0]?.isGps ? "★ " : "";
      const cached = getAnyCachedSummary(c.lat, c.lon);
      const tempVal = cached?.snapshot?.current?.temperature_2m;
      const tempBadge = Number.isFinite(tempVal)
        ? `<span class="quick-city-temp">${formatTemp(tempVal, 0, false)}</span>`
        : "";
      return `<button type="button" class="quick-city-btn ${
        active ? "is-active" : ""
      }" data-idx="${idx}" data-lat="${c.lat}" data-lon="${c.lon}" data-name="${
        c.name
      }"><span>${prefix}${shortCityName(c.name)}</span>${tempBadge}</button>`;
    })
    .join("");

  box.querySelectorAll(".quick-city-btn").forEach((btn) => {
    btn.addEventListener("click", () => {
      const lat = Number(btn.dataset.lat);
      const lon = Number(btn.dataset.lon);
      const name = btn.dataset.name;
      triggerHaptic("light");
      playPixelSfx("switch");
      selectCoordinates(lat, lon, name, "home");
    });
  });

  renderCityPagerAndStar();
}

export async function triggerGpsLocate(silent = false) {
  const gpsBtn = document.getElementById("btn-home-gps");
  if (gpsBtn) gpsBtn.classList.add("is-active");
  if (!silent) {
    triggerHaptic("light");
    showHomeBannerToast("正在获取当前 GPS 位置...");
  }
  try {
    const loc = await requestNativeLocation();
    let geoInfo = {
      province: loc.province || "",
      city: loc.city || "",
      district: loc.district || "",
      street: loc.street || "",
    };

    // 若原生 Geocoder 未返回区县或街道（如国内无 GMS 设备），补充调用高精度在线逆地理编码
    if (!geoInfo.district || !geoInfo.street) {
      try {
        const detail = await reverseGeocodeDetailed(loc.lat, loc.lon);
        if (detail) {
          geoInfo = {
            province: geoInfo.province || detail.province || "",
            city: geoInfo.city || detail.city || "",
            district: geoInfo.district || detail.district || "",
            street: geoInfo.street || detail.street || "",
          };
        }
      } catch {
        // 保留已有字段
      }
    }

    let name = formatGeoDisplayName(geoInfo) || loc.cityName;
    if (!name) {
      name = `我的位置 (${formatCoords(loc.lat, loc.lon)})`;
    }
    state.gpsLocation = { name, lat: loc.lat, lon: loc.lon, geo: geoInfo };

    const gpsEntry = {
      id: "gps",
      name,
      lat: loc.lat,
      lon: loc.lon,
      geo: geoInfo,
      isGps: true,
    };
    const withoutOldGps = state.savedCities.filter((c) => !c.isGps);
    state.savedCities = [gpsEntry, ...withoutOldGps];
    persistSavedCities(state.savedCities);

    if (state.settings.autoGps) {
      state.settings.homeDefaultCity = {
        name,
        lat: loc.lat,
        lon: loc.lon,
        geo: geoInfo,
      };
      saveAndSyncSettings(false, fetchLightweightWidgetWeather);
    }

    await selectCoordinates(loc.lat, loc.lon, name, "home", { geoInfo });
    if (!silent) {
      playPixelSfx("refresh");
      showHomeBannerToast(`定位成功: ${name}`);
    }
  } catch (err) {
    if (!silent) {
      showHomeBannerToast(err?.message || "定位失败，请检查定位权限");
    }
  } finally {
    if (gpsBtn) gpsBtn.classList.remove("is-active");
  }
}

function renderAlertsBanner() {
  const banner = document.getElementById("home-alert-banner");
  const titleEl = document.getElementById("home-alert-title");
  const detailEl = document.getElementById("home-alert-detail");
  const iconEl = document.getElementById("home-alert-icon");
  if (!banner || !titleEl || !detailEl || !iconEl) return;

  const alerts = state.weatherExtras?.alerts || [];
  if (!alerts.length) {
    banner.style.display = "none";
    banner.classList.remove("is-expanded");
    return;
  }

  const first = alerts[0];
  banner.style.display = "flex";
  banner.dataset.level = first.level || "yellow";
  iconEl.innerHTML = renderPixelSvg("alert", 16);
  titleEl.textContent =
    alerts.length > 1 ? `${first.title} (+${alerts.length - 1})` : first.title;
  detailEl.innerHTML = alerts
    .map(
      (a) =>
        `<div style="margin-bottom:4px"><strong>▸ ${a.title}</strong>${
          a.time ? ` (${a.time})` : ""
        }<br/>${a.detail}</div>`
    )
    .join("");
}

function renderMinutelyCard() {
  const card = document.getElementById("home-minutely-card");
  const summaryEl = document.getElementById("minutely-summary");
  const barsEl = document.getElementById("minutely-bars");
  if (!card || !summaryEl || !barsEl) return;

  const minutely = state.weatherExtras?.minutely;
  if (!minutely || !minutely.hasRain || !Array.isArray(minutely.bins)) {
    card.style.display = "none";
    return;
  }

  card.style.display = "flex";
  summaryEl.textContent = minutely.summary || "未来 2 小时降水趋势";
  const maxMm = Math.max(1.5, ...minutely.bins.map((b) => b.precipMm || 0));

  barsEl.innerHTML = minutely.bins
    .map((b) => {
      const pct = Math.max(
        10,
        Math.min(100, Math.round(((b.precipMm || 0) / maxMm) * 100))
      );
      const isHeavy = (b.precipMm || 0) >= 1.5;
      return `
        <div class="minutely-col" title="${b.label}: ${b.precipMm}mm">
          <div class="minutely-bar ${isHeavy ? "is-heavy" : ""}" style="height: ${pct}%"></div>
          <span class="minutely-label">${b.label}</span>
        </div>
      `;
    })
    .join("");
}

function renderRpgBuffsBar(cur) {
  const rowEl = document.getElementById("home-rpg-buffs");
  const detailEl = document.getElementById("home-rpg-buff-detail");
  if (!rowEl || !detailEl) return;

  const d = state.dailyData;
  const dailyInfo =
    d && d.temperature_2m_max && d.temperature_2m_min
      ? { max: d.temperature_2m_max[0], min: d.temperature_2m_min[0] }
      : null;

  const buffs = buildRpgBuffs(cur, dailyInfo, state.weatherExtras);
  if (!buffs.length) {
    rowEl.innerHTML = "";
    detailEl.style.display = "none";
    return;
  }

  if (!state.activeBuffId || !buffs.some((b) => b.id === state.activeBuffId)) {
    state.activeBuffId = buffs[0].id;
  }

  rowEl.innerHTML = buffs
    .map(
      (b) => `
      <button
        type="button"
        class="rpg-buff-chip ${b.id === state.activeBuffId ? "is-selected" : ""}"
        data-buff-id="${b.id}"
        data-kind="${b.kind}"
      >
        ${renderPixelSvg(b.icon, 13)}
        <span>${b.tag}</span>
      </button>
    `
    )
    .join("");

  const activeBuff = buffs.find((b) => b.id === state.activeBuffId) || buffs[0];
  detailEl.style.display = "block";
  detailEl.textContent = `▸ ${activeBuff.detail}`;

  rowEl.querySelectorAll(".rpg-buff-chip").forEach((btn) => {
    btn.addEventListener("click", () => {
      state.activeBuffId = btn.dataset.buffId;
      triggerHaptic("light");
      playPixelSfx("click");
      renderRpgBuffsBar(cur);
    });
  });
}

function parseHHMMToMinutes(str) {
  if (!str || !str.includes(":")) return null;
  const [h, m] = str.split(":").map(Number);
  if (!Number.isFinite(h) || !Number.isFinite(m)) return null;
  return h * 60 + m;
}

function renderAstroCard(cur) {
  const sunArcEl = document.getElementById("astro-sun-arc");
  const sunTimesEl = document.getElementById("astro-sun-times");
  const daylightEl = document.getElementById("astro-daylight-len");
  const moonBoxEl = document.getElementById("astro-moon-box");
  if (!sunArcEl || !sunTimesEl || !daylightEl || !moonBoxEl) return;

  const srMin = parseHHMMToMinutes(cur.sunriseStr) ?? 390;
  const ssMin = parseHHMMToMinutes(cur.sunsetStr) ?? 1080;
  const curHHMM = (cur.time || "").slice(11, 16);
  const nowMin = parseHHMMToMinutes(curHHMM) ?? 720;

  const dayLenMin = Math.max(60, ssMin - srMin);
  const progress = Math.max(0, Math.min(1, (nowMin - srMin) / dayLenMin));
  const isSunUp = nowMin >= srMin && nowMin <= ssMin;

  // 像素阶梯抛物线坐标 (viewBox 160x64, 地平线 y=50)
  const xStart = 14;
  const xEnd = 146;
  const yHorizon = 50;
  const yPeak = 10;

  const pts = [];
  for (let i = 0; i <= 16; i++) {
    const t = i / 16;
    const x = Math.round(xStart + (xEnd - xStart) * t);
    const y = Math.round(yHorizon - 4 * t * (1 - t) * (yHorizon - yPeak));
    pts.push({ x, y });
  }

  const sunX = Math.round(xStart + (xEnd - xStart) * progress);
  const sunY = Math.round(
    yHorizon - 4 * progress * (1 - progress) * (yHorizon - yPeak)
  );

  const trackDots = pts
    .map(
      (p) =>
        `<rect x="${p.x - 1}" y="${p.y - 1}" width="3" height="3" fill="${
          p.x <= sunX && isSunUp ? "#f2c14e" : "#44557d"
        }" />`
    )
    .join("");

  const sunMarker = isSunUp
    ? `<rect x="${sunX - 4}" y="${sunY - 4}" width="8" height="8" fill="#d9923b" />
       <rect x="${sunX - 3}" y="${sunY - 3}" width="6" height="6" fill="#f2c14e" />
       <rect x="${sunX - 1}" y="${sunY - 1}" width="2" height="2" fill="#fff1b8" />`
    : `<rect x="${sunX - 2}" y="${yHorizon - 2}" width="4" height="4" fill="#7c93d6" />`;

  sunArcEl.innerHTML = `
    <svg width="160" height="64" viewBox="0 0 160 64" shape-rendering="crispEdges" aria-hidden="true">
      <rect x="6" y="${yHorizon}" width="148" height="2" fill="#44557d" />
      ${trackDots}
      ${sunMarker}
    </svg>
  `;

  sunTimesEl.textContent = `日出 ${formatTimeStr(cur.sunriseStr)} · 日落 ${formatTimeStr(
    cur.sunsetStr
  )}`;
  const lenH = Math.floor(dayLenMin / 60);
  const lenM = dayLenMin % 60;
  daylightEl.textContent = `昼长 ${lenH}小时${lenM}分`;

  const moon = calcMoonPhase(new Date());
  moonBoxEl.innerHTML = `
    ${renderPixelSvg(moon.icon, 40)}
    <div class="astro-moon-meta">
      <div class="astro-moon-name">${moon.name}</div>
      <div class="astro-moon-sub">月面照明 ${moon.illumination}%</div>
      <div class="astro-moon-sub">月龄 ${moon.ageDays} 天</div>
    </div>
  `;
}

function renderExtendedMetrics(cur) {
  const extras = state.weatherExtras || {};

  // 1-4 基础指标
  document.getElementById("metric-apparent-val").textContent = formatTemp(
    cur.apparent,
    1,
    true
  );
  document.getElementById("metric-apparent-sub").textContent =
    getApparentComfortNote(cur.temp, cur.apparent);

  const hum = Math.round(cur.humidity);
  document.getElementById("metric-humidity-val").textContent = `${hum}%`;
  const filledSegs = Math.round(hum / 10);
  document.getElementById("metric-humidity-bar").innerHTML = Array.from(
    { length: 10 },
    (_, i) => `<span class="humidity-seg ${i < filledSegs ? "is-filled" : ""}"></span>`
  ).join("");
  document.getElementById("metric-humidity-sub").textContent = getHumidityNote(hum);

  const beaufort = getWindBeaufortLevel(cur.windSpeed);
  document.getElementById("metric-wind-val").textContent = formatWindSpeed(
    cur.windSpeed
  );
  document.getElementById(
    "home-wind-vane"
  ).style.transform = `rotate(${Math.round(cur.windDir)}deg)`;
  document.getElementById("metric-wind-sub").textContent =
    state.settings.windUnit === "bft"
      ? `${getWindDirectionText(cur.windDir)} · ${Math.round(cur.windSpeed)} km/h`
      : `${getWindDirectionText(cur.windDir)} · ${beaufort}级风`;

  document.getElementById("metric-precip-val").textContent = `${Math.round(
    cur.precipProb ?? 0
  )}%`;
  document.getElementById(
    "metric-precip-sub"
  ).textContent = `当前降水量 ${cur.precip.toFixed(1)} mm`;

  // 5. AQI 空气质量
  const aqiValEl = document.getElementById("metric-aqi-val");
  const aqiBarEl = document.getElementById("metric-aqi-bar");
  const aqiSubEl = document.getElementById("metric-aqi-sub");
  if (aqiValEl && aqiBarEl && aqiSubEl) {
    const aqiMeta = getAqiMeta(extras.aqi);
    aqiValEl.textContent = Number.isFinite(extras.aqi)
      ? `${Math.round(extras.aqi)} ${extras.aqiName || aqiMeta.label}`
      : "-- 暂无";
    aqiValEl.style.color = aqiMeta.color;
    const tierColors = ["#84d97c", "#f2c14e", "#e89c4a", "#e06c65", "#a77bd6", "#d6456b"];
    aqiBarEl.innerHTML = tierColors
      .map(
        (col, idx) =>
          `<span class="aqi-seg ${
            aqiMeta.tier > 0 && idx < aqiMeta.tier ? "is-active" : ""
          }" style="background: ${col}"></span>`
      )
      .join("");
    const pmParts = [];
    if (Number.isFinite(extras.pm25)) pmParts.push(`PM2.5 ${Math.round(extras.pm25)}`);
    if (Number.isFinite(extras.pm10)) pmParts.push(`PM10 ${Math.round(extras.pm10)}`);
    aqiSubEl.textContent = pmParts.length ? pmParts.join(" · ") : aqiMeta.advice;
  }

  // 6. UV 紫外线
  const uvValEl = document.getElementById("metric-uv-val");
  const uvBarEl = document.getElementById("metric-uv-bar");
  const uvSubEl = document.getElementById("metric-uv-sub");
  if (uvValEl && uvBarEl && uvSubEl) {
    const uvNum = Number.isFinite(extras.uvIndex) ? Math.round(extras.uvIndex) : 0;
    const uvMeta = getUvMeta(uvNum);
    uvValEl.textContent = `${uvNum} ${uvMeta.label}`;
    uvValEl.style.color = uvMeta.color;
    uvBarEl.innerHTML = Array.from(
      { length: 5 },
      (_, idx) =>
        `<span class="uv-seg ${idx < uvMeta.tier ? "is-filled" : ""}" style="${
          idx < uvMeta.tier ? `background: ${uvMeta.color}` : ""
        }"></span>`
    ).join("");
    uvSubEl.textContent = extras.uvEstimated
      ? `${uvMeta.advice} (太阳高度估算)`
      : uvMeta.advice;
  }

  // 7. 气压
  const pValEl = document.getElementById("metric-pressure-val");
  const pSubEl = document.getElementById("metric-pressure-sub");
  if (pValEl && pSubEl) {
    if (Number.isFinite(extras.pressure)) {
      const p = Math.round(extras.pressure);
      pValEl.textContent = `${p} hPa`;
      pSubEl.textContent =
        p >= 1020 ? "偏高气压 · 天气较稳定" : p <= 1002 ? "偏低气压 · 留意天气变化" : "标准海平面气压区间";
    } else {
      pValEl.textContent = "-- hPa";
      pSubEl.textContent = "当前数据源未返回实时气压";
    }
  }

  // 8. 能见度 & 露点
  const visValEl = document.getElementById("metric-vis-val");
  const visSubEl = document.getElementById("metric-vis-sub");
  if (visValEl && visSubEl) {
    const dewStr = Number.isFinite(extras.dewPoint)
      ? `露点 ${formatTemp(extras.dewPoint, 1, true)}`
      : "露点 --";
    if (Number.isFinite(extras.visibility)) {
      visValEl.textContent = `${extras.visibility} km`;
      visSubEl.textContent = `${dewStr} · ${
        extras.visibility >= 10 ? "视野通透" : "注意视线变化"
      }`;
    } else {
      visValEl.textContent = formatTemp(extras.dewPoint ?? cur.temp, 1, true);
      visSubEl.textContent = `当前露点温度 · ${
        (extras.dewPoint ?? 10) >= 18 ? "空气偏闷热" : "体感干爽"
      }`;
    }
  }
}

export function renderHomeView() {
  const cur = state.hourlySlices[0];
  const d = state.dailyData;
  if (!cur) return;

  const meta = getWeatherMeta(cur.weatherCode, cur.isDay);
  const lightPhase = cur.lightPhase || (cur.isDay ? "day" : "night");
  const lightMeta = getLightPhaseMeta(lightPhase);

  // 1) Hero 实况区
  document.getElementById("hero-city").textContent = state.locationName;
  document.getElementById("hero-icon").innerHTML = renderPixelSvg(meta.icon, 52);
  const roundedNow = Math.round(cur.temp);
  const heroTempEl = document.getElementById("hero-temp");
  heroTempEl.textContent = formatTemp(cur.temp, 0, false);
  heroTempEl.style.color = getTempColor(roundedNow);
  document.getElementById("hero-desc").textContent = meta.label;

  if (d && d.temperature_2m_max && d.temperature_2m_min) {
    const hiStr = formatTemp(d.temperature_2m_max[0], 0, true);
    const loStr = formatTemp(d.temperature_2m_min[0], 0, true);
    document.getElementById("hero-range").textContent = `最高 ${hiStr} · 最低 ${loStr}`;
  }
  document.getElementById(
    "hero-sun"
  ).innerHTML = `${renderMiniLightIcon(lightPhase)} <span>${
    lightMeta.label
  } · 日出 ${formatTimeStr(cur.sunriseStr)} / 日落 ${formatTimeStr(
    cur.sunsetStr
  )}</span>`;

  renderCityPagerAndStar();
  renderAlertsBanner();
  renderMinutelyCard();
  renderRpgBuffsBar(cur);

  // 2) 逐小时横向滚动条
  const hourlyListEl = document.getElementById("home-hourly-list");
  hourlyListEl.innerHTML = state.hourlySlices
    .map((s, idx) => {
      const hMeta = getWeatherMeta(s.weatherCode, s.isDay);
      const timeText =
        idx === 0 ? "现在" : formatHourOnly(Number(s.time.slice(11, 13)));
      const tStr = formatTemp(s.temp, 0, false);
      return `
        <div class="ios-hour-item ${idx === 0 ? "is-now" : ""}">
          <span class="ios-hour-time">${timeText}</span>
          ${renderPixelSvg(hMeta.icon, 24)}
          <span class="ios-hour-temp">${tStr}</span>
        </div>
      `;
    })
    .join("");

  // 3) 未来 7 日可展开列表
  const dailyListEl = document.getElementById("home-daily-list");
  if (d && d.time) {
    const weekMin = Math.min(...d.temperature_2m_min);
    const weekMax = Math.max(...d.temperature_2m_max);
    const weekSpan = Math.max(1, weekMax - weekMin);
    const nowPct = Math.max(
      2,
      Math.min(98, Math.round(((cur.temp - weekMin) / weekSpan) * 100))
    );

    dailyListEl.innerHTML = d.time
      .map((dateStr, idx) => {
        const dMeta = getWeatherMeta(d.weather_code[idx], 1);
        const loC = d.temperature_2m_min[idx];
        const hiC = d.temperature_2m_max[idx];
        const loStr = formatTemp(loC, 0, false);
        const hiStr = formatTemp(hiC, 0, false);
        const leftPct = Math.round(((Math.round(loC) - weekMin) / weekSpan) * 100);
        const widthPct = Math.max(
          10,
          Math.round(((Math.round(hiC) - Math.round(loC)) / weekSpan) * 100)
        );
        const nowDotHtml =
          idx === 0
            ? `<div class="ios-temp-now-dot" style="left: ${nowPct}%" title="当前 ${formatTemp(
                cur.temp,
                1,
                true
              )}"></div>`
            : "";

        const expanded = state.expandedDailyIdx === idx;
        const windMax = d.wind_speed_10m_max?.[idx] ?? cur.windSpeed;
        const rainProb = d.precipitation_probability_max?.[idx] ?? 0;
        const srStr = (d.sunrise?.[idx] || "").slice(11, 16);
        const ssStr = (d.sunset?.[idx] || "").slice(11, 16);
        const uvMax = d.uv_index_max?.[idx];

        return `
          <div class="ios-day-wrap ${idx === 0 ? "is-today" : ""} ${
          expanded ? "is-expanded" : ""
        }" data-day-idx="${idx}">
            <div class="ios-day-row">
              <span class="ios-day-name">${formatDayLabel(dateStr, idx)}</span>
              ${renderPixelSvg(dMeta.icon, 22)}
              <span class="ios-day-lo">${loStr}</span>
              <div class="ios-temp-track">
                <div class="ios-temp-fill" style="left: ${leftPct}%; width: ${Math.min(
          100 - leftPct,
          widthPct
        )}%"></div>
                ${nowDotHtml}
              </div>
              <span class="ios-day-hi">${hiStr}</span>
            </div>
            ${
              expanded
                ? `<div class="ios-day-detail">
                    <div class="ios-day-detail-item">天气: <strong>${dMeta.label} (${dateStr.slice(
                    5
                  )})</strong></div>
                    <div class="ios-day-detail-item">降水概率: <strong>${Math.round(
                      rainProb
                    )}%</strong></div>
                    <div class="ios-day-detail-item">最大风速: <strong>${formatWindSpeed(
                      windMax
                    )}</strong></div>
                    <div class="ios-day-detail-item">日出/日落: <strong>${formatTimeStr(
                      srStr
                    )} / ${formatTimeStr(ssStr)}</strong></div>
                    ${
                      Number.isFinite(uvMax)
                        ? `<div class="ios-day-detail-item">紫外线峰值: <strong>UV ${Math.round(
                            uvMax
                          )}</strong></div>`
                        : ""
                    }
                    <div class="ios-day-detail-item">温差跨度: <strong>${Math.round(
                      hiC - loC
                    )}°</strong></div>
                  </div>`
                : ""
            }
          </div>
        `;
      })
      .join("");

    dailyListEl.querySelectorAll(".ios-day-wrap").forEach((wrap) => {
      wrap.querySelector(".ios-day-row")?.addEventListener("click", () => {
        const idx = Number(wrap.dataset.dayIdx);
        state.expandedDailyIdx = state.expandedDailyIdx === idx ? null : idx;
        triggerHaptic("light");
        playPixelSfx("click");
        renderHomeView();
      });
    });
  }

  // 4) 天象卡 + 2×4 扩展指标
  renderAstroCard(cur);
  renderExtendedMetrics(cur);
}

// -------------------------------------------------------------------------
// 多城市管理弹窗
// -------------------------------------------------------------------------
export function renderCityManagerList() {
  const listEl = document.getElementById("city-manager-list");
  if (!listEl) return;

  listEl.innerHTML = state.savedCities
    .map((city, idx) => {
      const isCurrent =
        Math.abs(city.lat - state.lat) < 0.12 &&
        Math.abs(city.lon - state.lon) < 0.12;
      const cached = getAnyCachedSummary(city.lat, city.lon);
      const cur = cached?.snapshot?.current;
      const daily = cached?.snapshot?.daily;
      const extras = cached?.snapshot?.extras;
      const tempText = cur ? formatTemp(cur.temperature_2m, 0, true) : "--°";
      const meta = cur ? getWeatherMeta(cur.weather_code, cur.is_day) : null;
      const rangeStr =
        daily && daily.temperature_2m_max
          ? `${formatTemp(daily.temperature_2m_min[0], 0, false)}/${formatTemp(
              daily.temperature_2m_max[0],
              0,
              false
            )}`
          : "";
      const aqiStr = Number.isFinite(extras?.aqi)
        ? `AQI ${Math.round(extras.aqi)}`
        : "";
      const subParts = [meta?.label || "待同步", rangeStr, aqiStr].filter(Boolean);

      return `
        <div class="saved-city-card ${isCurrent ? "is-current" : ""}" data-city-idx="${idx}">
          <div class="saved-city-left">
            <div class="saved-city-name">
              <span>${shortCityName(city.name)}</span>
              ${city.isGps ? `<span class="saved-city-tag">GPS 定位</span>` : ""}
              ${
                !city.isGps &&
                Math.abs(city.lat - state.settings.homeDefaultCity.lat) < 0.12 &&
                Math.abs(city.lon - state.settings.homeDefaultCity.lon) < 0.12
                  ? `<span class="saved-city-tag">默认</span>`
                  : ""
              }
            </div>
            <div class="saved-city-sub">${subParts.join(" · ")}</div>
          </div>
          <div class="saved-city-right">
            ${meta ? renderPixelSvg(meta.icon, 26) : ""}
            <span class="saved-city-temp">${tempText}</span>
            ${
              !city.isGps && state.savedCities.length > 1
                ? `<button type="button" class="pixel-btn mini-btn is-warn city-remove-btn" data-remove-idx="${idx}" title="移除">✕</button>`
                : ""
            }
          </div>
        </div>
      `;
    })
    .join("");

  listEl.querySelectorAll(".saved-city-card").forEach((card) => {
    card.addEventListener("click", (e) => {
      if (e.target.closest(".city-remove-btn")) return;
      const idx = Number(card.dataset.cityIdx);
      const city = state.savedCities[idx];
      if (!city) return;
      document.getElementById("city-manager-modal")?.classList.remove("is-open");
      triggerHaptic("light");
      playPixelSfx("switch");
      selectCoordinates(city.lat, city.lon, city.name, "home");
    });
  });

  listEl.querySelectorAll(".city-remove-btn").forEach((btn) => {
    btn.addEventListener("click", (e) => {
      e.stopPropagation();
      const idx = Number(btn.dataset.removeIdx);
      const removed = state.savedCities[idx];
      if (!removed) return;
      state.savedCities.splice(idx, 1);
      persistSavedCities(state.savedCities);
      triggerHaptic("light");
      playPixelSfx("click");
      renderCityManagerList();
      renderHomeQuickCities();
      showHomeBannerToast(`已删除: ${shortCityName(removed.name)}`);
    });
  });
}

function initCityManagerModal() {
  const modal = document.getElementById("city-manager-modal");
  const openBtn = document.getElementById("btn-home-cities");
  const closeBtn = document.getElementById("btn-close-city-modal");
  const form = document.getElementById("city-modal-search-form");
  const input = document.getElementById("city-modal-search-input");
  const dropdown = document.getElementById("city-modal-search-dropdown");
  if (!modal || !openBtn || !closeBtn || !form || !input || !dropdown) return;

  let timer = null;
  const runModalSearch = async (q) => {
    const query = q.trim();
    if (!query) {
      dropdown.classList.remove("is-open");
      dropdown.innerHTML = "";
      return [];
    }
    try {
      const results = await unifiedCitySearch(query);
      if (!results.length) {
        dropdown.innerHTML = `<div class="search-result-item"><span>未找到匹配城市</span></div>`;
        dropdown.classList.add("is-open");
        return [];
      }
      dropdown.innerHTML = results
        .map((r, idx) => {
          const region = [r.admin1, r.country].filter(Boolean).join(" · ");
          return `
            <button type="button" class="search-result-item" data-idx="${idx}">
              <span>＋ ${r.name}</span>
              <span class="search-result-sub">${region}</span>
            </button>
          `;
        })
        .join("");
      dropdown.classList.add("is-open");
      dropdown.querySelectorAll(".search-result-item").forEach((btn) => {
        btn.addEventListener("click", () => {
          const item = results[Number(btn.dataset.idx)];
          if (!item) return;
          const displayName =
            item.country && item.country !== "中国" && item.name !== item.country
              ? `${item.name} · ${item.country}`
              : item.name;
          const exists = findCityIndex(state.savedCities, item.latitude, item.longitude);
          if (exists < 0) {
            state.savedCities.push({
              id: makeCityId(item.latitude, item.longitude),
              name: displayName,
              lat: item.latitude,
              lon: item.longitude,
              isGps: false,
            });
            persistSavedCities(state.savedCities);
          }
          input.value = "";
          dropdown.classList.remove("is-open");
          triggerHaptic("light");
          playPixelSfx("click");
          renderCityManagerList();
          renderHomeQuickCities();
          selectCoordinates(item.latitude, item.longitude, displayName, "home");
          modal.classList.remove("is-open");
        });
      });
      return results;
    } catch {
      return [];
    }
  };

  input.addEventListener("input", () => {
    clearTimeout(timer);
    if (!input.value.trim()) {
      dropdown.classList.remove("is-open");
      return;
    }
    timer = setTimeout(() => runModalSearch(input.value), 260);
  });

  form.addEventListener("submit", async (e) => {
    e.preventDefault();
    await runModalSearch(input.value);
  });

  openBtn.addEventListener("click", () => {
    triggerHaptic("light");
    playPixelSfx("click");
    renderCityManagerList();
    modal.classList.add("is-open");
  });

  closeBtn.addEventListener("click", () => {
    triggerHaptic("light");
    modal.classList.remove("is-open");
  });

  modal.addEventListener("click", (e) => {
    if (e.target === modal) modal.classList.remove("is-open");
  });
}

// -------------------------------------------------------------------------
// 主界面顶部下滑刷新 & 左右滑动切换城市手势
// -------------------------------------------------------------------------
export function initHomeGestures() {
  const scrollEl = document.getElementById("home-scroll");
  const containerEl = document.getElementById("home-container");
  const indicatorEl = document.getElementById("home-pulldown-refresh");
  const arrowEl = document.getElementById("pulldown-arrow");
  const textEl = document.getElementById("pulldown-text");
  if (!scrollEl || !containerEl || !indicatorEl || !arrowEl || !textEl) return;

  const TRIGGER_PX = 42;
  const SWIPE_THRESHOLD_PX = 56;
  let startX = 0;
  let startY = 0;
  let anchorY = 0;
  let gestureMode = "none"; // "none" | "pull" | "swipe"
  let ignoreHorizontal = false;
  let pullDist = 0;
  let swipeDx = 0;
  let hapticArmed = false;
  let isPullRefreshing = false;
  let wheelAccum = 0;
  let wheelResetTimer = null;

  function isAtTop() {
    return scrollEl.scrollTop <= 2;
  }

  function setIndicator(mode, customText = "") {
    indicatorEl.classList.remove("is-pulling", "is-ready", "is-loading", "is-done");
    if (mode === "pulling") {
      indicatorEl.classList.add("is-pulling");
      arrowEl.textContent = "▼";
      textEl.textContent = customText || "继续下滑刷新...";
    } else if (mode === "ready") {
      indicatorEl.classList.add("is-ready");
      arrowEl.textContent = "↻";
      textEl.textContent = customText || "松手立即刷新";
    } else if (mode === "loading") {
      indicatorEl.classList.add("is-loading");
      arrowEl.textContent = "◌";
      textEl.textContent = "正在同步实时气象...";
    } else if (mode === "done") {
      indicatorEl.classList.add("is-done");
      arrowEl.textContent = "✓";
      textEl.textContent = "气象数据已刷新";
    } else {
      arrowEl.textContent = "▼";
      textEl.textContent = "下滑刷新气象数据";
    }
  }

  async function triggerPullDownRefresh() {
    if (isPullRefreshing) return;
    isPullRefreshing = true;
    setIndicator("loading");
    try {
      await selectCoordinates(state.lat, state.lon, state.locationName, "home", {
        forceNetwork: true,
      });
      playPixelSfx("refresh");
      setIndicator("done");
    } catch {
      setIndicator("idle");
    }
    setTimeout(() => {
      isPullRefreshing = false;
      setIndicator("idle");
    }, 900);
  }

  scrollEl.addEventListener(
    "touchstart",
    (e) => {
      if (isPullRefreshing || e.touches.length !== 1) return;
      startX = e.touches[0].clientX;
      startY = e.touches[0].clientY;
      anchorY = startY;
      gestureMode = "none";
      pullDist = 0;
      swipeDx = 0;
      hapticArmed = false;
      containerEl.style.transition = "";
      ignoreHorizontal = Boolean(
        e.target.closest(
          ".ios-hourly-list, .home-quick-cities, .rpg-buffs-row, .minutely-bars, input, button"
        )
      );
    },
    { passive: true }
  );

  scrollEl.addEventListener(
    "touchmove",
    (e) => {
      if (isPullRefreshing || e.touches.length !== 1) return;
      const curX = e.touches[0].clientX;
      const curY = e.touches[0].clientY;
      const dx = curX - startX;
      const dy = curY - startY;

      if (gestureMode === "none") {
        if (
          !ignoreHorizontal &&
          state.savedCities.length > 1 &&
          Math.abs(dx) > 16 &&
          Math.abs(dx) > Math.abs(dy) * 1.4
        ) {
          gestureMode = "swipe";
          containerEl.classList.add("is-swiping");
        } else if (dy > 8 && isAtTop() && Math.abs(dy) > Math.abs(dx)) {
          gestureMode = "pull";
          anchorY = curY;
          containerEl.classList.add("is-pulling");
        } else {
          return;
        }
      }

      if (gestureMode === "swipe") {
        swipeDx = Math.max(-90, Math.min(90, dx * 0.45));
        containerEl.style.transform = `translateX(${Math.round(swipeDx)}px)`;
        return;
      }

      const delta = curY - anchorY;
      if (delta > 0) {
        if (e.cancelable) e.preventDefault();
        pullDist = Math.min(72, delta * 0.48);
        containerEl.style.transform = `translateY(${Math.round(pullDist * 0.35)}px)`;
        const ready = pullDist >= TRIGGER_PX;
        if (ready && !hapticArmed) {
          hapticArmed = true;
          triggerHaptic("medium");
        } else if (!ready) {
          hapticArmed = false;
        }
        setIndicator(ready ? "ready" : "pulling");
      } else {
        pullDist = 0;
        containerEl.style.transform = "";
        setIndicator("idle");
      }
    },
    { passive: false }
  );

  function finishTouchGesture() {
    if (gestureMode === "none" && pullDist === 0 && swipeDx === 0) return;
    const prevMode = gestureMode;
    gestureMode = "none";
    containerEl.classList.remove("is-pulling", "is-swiping");
    containerEl.style.transition = "transform 0.16s steps(4)";
    containerEl.style.transform = "";
    setTimeout(() => {
      containerEl.style.transition = "";
    }, 180);

    if (prevMode === "swipe") {
      const dx = swipeDx;
      swipeDx = 0;
      if (Math.abs(dx) >= SWIPE_THRESHOLD_PX * 0.45 && state.savedCities.length > 1) {
        const curIdx = findCityIndex(state.savedCities, state.lat, state.lon);
        const baseIdx = curIdx >= 0 ? curIdx : 0;
        const nextIdx =
          dx < 0
            ? (baseIdx + 1) % state.savedCities.length
            : (baseIdx - 1 + state.savedCities.length) % state.savedCities.length;
        const target = state.savedCities[nextIdx];
        if (target) {
          triggerHaptic("light");
          playPixelSfx("switch");
          selectCoordinates(target.lat, target.lon, target.name, "home");
        }
      }
      return;
    }

    const shouldRefresh = pullDist >= TRIGGER_PX && !isPullRefreshing;
    pullDist = 0;
    if (shouldRefresh) {
      triggerPullDownRefresh();
    } else if (!isPullRefreshing) {
      setIndicator("idle");
    }
  }

  scrollEl.addEventListener("touchend", finishTouchGesture, { passive: true });
  scrollEl.addEventListener("touchcancel", finishTouchGesture, { passive: true });

  scrollEl.addEventListener(
    "wheel",
    (e) => {
      if (isPullRefreshing || state.viewMode !== "home") return;
      if (e.deltaY < 0 && isAtTop()) {
        wheelAccum = Math.min(260, wheelAccum + -e.deltaY);
        clearTimeout(wheelResetTimer);
        if (wheelAccum >= 220) {
          wheelAccum = 0;
          triggerPullDownRefresh();
        } else {
          if (wheelAccum >= 60) {
            setIndicator("ready", "继续上滚触顶刷新...");
          }
          wheelResetTimer = setTimeout(() => {
            wheelAccum = 0;
            if (!isPullRefreshing) setIndicator("idle");
          }, 350);
        }
      } else if (e.deltaY > 0) {
        wheelAccum = 0;
      }
    },
    { passive: true }
  );
}

export function initHomeViewBindings() {
  const homeSearchInput = document.getElementById("home-search-input");
  const homeSearchDropdown = document.getElementById("home-search-dropdown");
  let homeSearchTimer = null;

  function selectHomeCityItem(item) {
    homeSearchDropdown.classList.remove("is-open");
    homeSearchInput.value = item.name;
    const displayName =
      item.country && item.country !== "中国" && item.name !== item.country
        ? `${item.name} · ${item.country}`
        : item.name;
    triggerHaptic("light");
    playPixelSfx("switch");
    selectCoordinates(item.latitude, item.longitude, displayName, "home");
  }

  async function searchHomeCities(query) {
    const q = query.trim();
    if (!q) {
      homeSearchDropdown.classList.remove("is-open");
      homeSearchDropdown.innerHTML = "";
      return [];
    }
    try {
      const results = await unifiedCitySearch(q);
      if (!results.length) {
        homeSearchDropdown.innerHTML = `<div class="search-result-item"><span>未找到匹配城市</span></div>`;
        homeSearchDropdown.classList.add("is-open");
        return [];
      }
      homeSearchDropdown.innerHTML = results
        .map((r, idx) => {
          const region = [r.admin1, r.country].filter(Boolean).join(" · ");
          return `
            <button type="button" class="search-result-item" data-idx="${idx}">
              <span>${r.name}</span>
              <span class="search-result-sub">${region}</span>
            </button>
          `;
        })
        .join("");
      homeSearchDropdown.classList.add("is-open");

      homeSearchDropdown
        .querySelectorAll(".search-result-item")
        .forEach((btn) => {
          btn.addEventListener("click", () => {
            const item = results[Number(btn.dataset.idx)];
            if (!item) return;
            selectHomeCityItem(item);
          });
        });
      return results;
    } catch (err) {
      console.warn("主页城市搜索失败:", err);
      homeSearchDropdown.innerHTML = `<div class="search-result-item"><span>搜索服务暂时不可用</span></div>`;
      homeSearchDropdown.classList.add("is-open");
      return [];
    }
  }

  homeSearchInput.addEventListener("input", () => {
    clearTimeout(homeSearchTimer);
    const val = homeSearchInput.value;
    if (!val.trim()) {
      homeSearchDropdown.classList.remove("is-open");
      return;
    }
    homeSearchTimer = setTimeout(() => searchHomeCities(val), 280);
  });

  document
    .getElementById("home-search-form")
    .addEventListener("submit", async (e) => {
      e.preventDefault();
      const results = await searchHomeCities(homeSearchInput.value);
      if (results.length > 0) {
        selectHomeCityItem(results[0]);
      }
    });

  document.addEventListener("click", (e) => {
    if (!e.target.closest(".home-search-card")) {
      homeSearchDropdown.classList.remove("is-open");
    }
  });

  document.getElementById("btn-to-map").addEventListener("click", () => {
    triggerHaptic("light");
    playPixelSfx("switch");
    switchViewMode("map");
  });

  document.getElementById("btn-home-settings").addEventListener("click", () => {
    triggerHaptic("light");
    playPixelSfx("click");
    switchViewMode("settings");
  });

  document.getElementById("btn-home-gps")?.addEventListener("click", () => {
    triggerGpsLocate(false);
  });

  document.getElementById("btn-hero-star")?.addEventListener("click", () => {
    toggleFavoriteCurrentCity();
  });

  document
    .getElementById("home-alert-banner")
    ?.addEventListener("click", (e) => {
      e.currentTarget.classList.toggle("is-expanded");
      triggerHaptic("light");
      playPixelSfx("click");
    });

  initCityManagerModal();
  initHomeGestures();
}
