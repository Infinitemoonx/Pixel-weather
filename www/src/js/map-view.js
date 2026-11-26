// =========================================================================
// 地图模式视图与交互：Leaflet 底图、城市温度标签、5×4风场采样、RPG底部面板
// =========================================================================
import {
  CONFIG,
  MAJOR_CITIES,
  MAP_TILE_CONFIGS,
} from "./config.js";
import { renderMiniLightIcon, renderPixelSvg } from "./icons.js";
import {
  formatHourOnly,
  formatSliceLabel,
  formatTemp,
  formatTimeStr,
  formatWindSpeed,
  state,
} from "./state.js";
import { fetchJsonUnified, playPixelSfx, triggerHaptic } from "./native-bridge.js";
import { fetchNormalizedForecast, unifiedCitySearch } from "./api.js";
import {
  formatDayLabel,
  getLightPhaseMeta,
  getTempColor,
  getWeatherMeta,
  getWindBeaufortLevel,
  getWindColor,
  getWindDirectionText,
  parseOpenMeteoLocalToUtcMs,
  windToUV,
  wrapLon180,
} from "./weather-utils.js";
import {
  fxState,
  initMapCanvas,
  syncMapFxFromSlice,
} from "./canvas-map.js";
import { syncSkyStateFromSlice } from "./canvas-sky.js";
import { selectCoordinates } from "./weather-controller.js";
import { switchViewMode } from "./router.js";

const L = window.L;

export const map = L.map("map", {
  center: [state.mapLocation.lat, state.mapLocation.lon],
  zoom: state.mapLocation.zoom || CONFIG.defaultLocation.zoom,
  minZoom: 2,
  maxZoom: 14,
  zoomControl: true,
  worldCopyJump: true,
});

initMapCanvas(map);

let tileLayer = null;
export function applyMapTileLayer(sourceKey) {
  const key = MAP_TILE_CONFIGS[sourceKey] ? sourceKey : "amap";
  const cfg = MAP_TILE_CONFIGS[key];
  if (tileLayer) {
    map.removeLayer(tileLayer);
  }
  let fallbackActivated = false;
  tileLayer = L.tileLayer(cfg.url, cfg.options).addTo(map);
  tileLayer.on("tileerror", () => {
    if (fallbackActivated) return;
    fallbackActivated = true;
    const nextFallback = key === "amap" ? "esri" : "amap";
    const fbCfg = MAP_TILE_CONFIGS[nextFallback];
    map.removeLayer(tileLayer);
    tileLayer = L.tileLayer(fbCfg.url, fbCfg.options).addTo(map);
  });
}
applyMapTileLayer(state.settings.mapTileSource);

state.cityMarkersLayer = L.layerGroup().addTo(map);

export function updateLocationPin(lat, lon, tempText = null) {
  const tagHtml =
    state.layers.temp && tempText !== null
      ? `<div class="pixel-pin-tag">${tempText}</div>`
      : "";
  const html = `
    <div class="pixel-pin-wrap">
      ${tagHtml}
      <div class="pixel-pin-sprite">${renderPixelSvg("pin", 24)}</div>
    </div>
  `;
  const icon = L.divIcon({
    className: "pixel-pin-marker",
    html,
    iconSize: [0, 0],
    iconAnchor: [0, 0],
  });

  if (state.pinMarker) {
    state.pinMarker.setLatLng([lat, lon]);
    state.pinMarker.setIcon(icon);
  } else {
    state.pinMarker = L.marker([lat, lon], {
      icon,
      zIndexOffset: 1000,
      interactive: false,
    }).addTo(map);
  }
}

export async function refreshCityTempLabels() {
  if (state.viewMode !== "map") return;
  if (!state.layers.temp) {
    state.cityMarkersLayer.clearLayers();
    return;
  }

  const bounds = map.getBounds();
  const visibleCities = MAJOR_CITIES.filter((c) =>
    bounds.contains([c.lat, c.lon])
  ).slice(0, 22);

  if (visibleCities.length === 0) {
    state.cityMarkersLayer.clearLayers();
    return;
  }

  const now = Date.now();
  const toFetch = visibleCities.filter((c) => {
    const cached = state.cityWeatherCache.get(c.name);
    return !cached || now - cached.ts > CONFIG.cityCacheTtlMs;
  });

  if (toFetch.length > 0) {
    const ds = state.settings.dataSource;
    if (ds === "openmeteo") {
      try {
        const lats = toFetch.map((c) => c.lat.toFixed(3)).join(",");
        const lons = toFetch.map((c) => c.lon.toFixed(3)).join(",");
        const url = `${CONFIG.forecastApi}?latitude=${lats}&longitude=${lons}&current=temperature_2m,weather_code,is_day`;
        const payload = await fetchJsonUnified(url);
        const list = Array.isArray(payload) ? payload : [payload];
        list.forEach((item, idx) => {
          const city = toFetch[idx];
          if (city && item && item.current) {
            state.cityWeatherCache.set(city.name, {
              ts: now,
              temp: item.current.temperature_2m,
              code: item.current.weather_code,
              isDay: item.current.is_day,
            });
          }
        });
      } catch (err) {
        console.warn("城市温度标签批量获取失败:", err);
      }
    } else {
      const batch = toFetch.slice(0, 5);
      await Promise.allSettled(
        batch.map(async (city) => {
          try {
            const norm = await fetchNormalizedForecast(city.lat, city.lon, city.name);
            if (norm && norm.current) {
              state.cityWeatherCache.set(city.name, {
                ts: now,
                temp: norm.current.temperature_2m,
                code: norm.current.weather_code,
                isDay: norm.current.is_day,
              });
            }
          } catch {
            // 静默跳过
          }
        })
      );
    }
  }

  renderCityTempMarkers(visibleCities);
}

function renderCityTempMarkers(visibleCities) {
  state.cityMarkersLayer.clearLayers();
  if (!state.layers.temp) return;

  visibleCities.forEach((city) => {
    if (
      Math.abs(city.lat - state.lat) < 0.35 &&
      Math.abs(city.lon - state.lon) < 0.35
    ) {
      return;
    }
    const cached = state.cityWeatherCache.get(city.name);
    if (!cached) return;
    const tempDisplay = formatTemp(cached.temp, 0, false);
    const color = getTempColor(Math.round(cached.temp));
    const badgeHtml = `
      <div class="city-temp-badge" title="点击查看 ${city.name} 天气">
        <span class="ct-name">${city.name}</span>
        <span class="ct-val" style="color: ${color}">${tempDisplay}</span>
      </div>
    `;
    const marker = L.marker([city.lat, city.lon], {
      icon: L.divIcon({
        className: "city-temp-marker",
        html: badgeHtml,
        iconSize: [0, 0],
        iconAnchor: [0, 0],
      }),
    });
    marker.on("click", (ev) => {
      L.DomEvent.stopPropagation(ev);
      triggerHaptic("light");
      selectCoordinates(city.lat, city.lon, city.name);
    });
    marker.addTo(state.cityMarkersLayer);
  });
}

export async function refreshWindFieldGrid() {
  if (state.viewMode !== "map" || !state.layers.wind) return;
  if (state.settings.dataSource !== "openmeteo") {
    state.activeWindGrid = null;
    fxState.windFieldDirty = true;
    return;
  }

  const bounds = map.getBounds();
  const sw = bounds.getSouthWest();
  const ne = bounds.getNorthEast();

  let rawWest = sw.lng;
  let rawEast = ne.lng;
  if (rawEast <= rawWest) rawEast += 360;
  const rawLonSpan = Math.min(360, Math.max(2, rawEast - rawWest));
  const latSpan = Math.max(2, ne.lat - sw.lat);

  const cols = CONFIG.windGridCols;
  const rows = CONFIG.windGridRows;
  const south = Math.max(-80, sw.lat - latSpan * 0.12);
  const north = Math.min(80, ne.lat + latSpan * 0.12);
  const lats = [];
  for (let r = 0; r < rows; r++) {
    lats.push(south + ((north - south) * r) / (rows - 1));
  }

  let isGlobal = rawLonSpan >= 320;
  let lons = [];
  if (isGlobal) {
    for (let c = 0; c < cols; c++) {
      lons.push(-144 + (360 * c) / cols);
    }
  } else {
    const padLon = rawLonSpan * 0.12;
    const west = rawWest - padLon;
    const east = rawEast + padLon;
    if (east - west >= 340) {
      isGlobal = true;
      for (let c = 0; c < cols; c++) {
        lons.push(-144 + (360 * c) / cols);
      }
    } else {
      for (let c = 0; c < cols; c++) {
        lons.push(west + ((east - west) * c) / (cols - 1));
      }
    }
  }

  const zoomBucket = Math.round(map.getZoom());
  const step = Math.max(0.5, rawLonSpan / 3);
  const cacheKey = isGlobal
    ? `global:${Math.round(south / 10)}:${Math.round(north / 10)}`
    : `${zoomBucket}:${Math.round(south / step)}:${Math.round(
        north / step
      )}:${Math.round(lons[0] / step)}:${Math.round(lons[cols - 1] / step)}`;

  const now = Date.now();
  const cached = state.windGridCache.get(cacheKey);
  if (cached && now - cached.ts < CONFIG.windCacheTtlMs) {
    state.activeWindGrid = cached;
    fxState.windFieldDirty = true;
    return;
  }

  if (state.windFetchAbort) {
    state.windFetchAbort.abort();
  }
  state.windFetchAbort = new AbortController();
  const reqSeq = ++state.windFetchSeq;

  const flatLats = [];
  const flatLons = [];
  for (let r = 0; r < rows; r++) {
    for (let c = 0; c < cols; c++) {
      flatLats.push(lats[r].toFixed(3));
      flatLons.push(wrapLon180(lons[c]).toFixed(3));
    }
  }

  const url = `${CONFIG.forecastApi}?latitude=${flatLats.join(
    ","
  )}&longitude=${flatLons.join(
    ","
  )}&current=wind_speed_10m,wind_direction_10m&hourly=wind_speed_10m,wind_direction_10m&forecast_days=2&timezone=GMT`;

  try {
    const res = await fetch(url, { signal: state.windFetchAbort.signal });
    if (!res.ok) throw new Error(`HTTP ${res.status}`);
    const payload = await res.json();
    if (reqSeq !== state.windFetchSeq) return;

    const list = Array.isArray(payload) ? payload : [payload];
    const points = list.map((item) => {
      const cur = item.current || {};
      const h = item.hourly || {
        time: [],
        wind_speed_10m: [],
        wind_direction_10m: [],
      };
      const curUV = windToUV(cur.wind_speed_10m ?? 0, cur.wind_direction_10m ?? 0);
      const n = h.time.length;
      const timesMs = new Float64Array(n);
      const uArr = new Float32Array(n);
      const vArr = new Float32Array(n);
      for (let i = 0; i < n; i++) {
        timesMs[i] = parseOpenMeteoLocalToUtcMs(h.time[i], 0);
        const uv = windToUV(h.wind_speed_10m[i], h.wind_direction_10m[i]);
        uArr[i] = uv.u;
        vArr[i] = uv.v;
      }
      return {
        curU: curUV.u,
        curV: curUV.v,
        timesMs,
        uArr,
        vArr,
      };
    });

    if (points.length !== cols * rows) {
      throw new Error("Wind grid point count mismatch");
    }

    const gridObj = {
      ts: now,
      cols,
      rows,
      isGlobal,
      lats,
      lons,
      points,
    };
    state.windGridCache.set(cacheKey, gridObj);
    state.activeWindGrid = gridObj;
    fxState.windFieldDirty = true;
  } catch (err) {
    if (err && err.name === "AbortError") return;
    if (reqSeq !== state.windFetchSeq) return;
    console.warn("空间风场网格获取失败，回退单点风场:", err);
  }
}

export function applyActiveHourState(idx) {
  const slice = state.hourlySlices[idx];
  if (!slice) return;
  state.selectedHourIdx = idx;

  const meta = getWeatherMeta(slice.weatherCode, slice.isDay);
  const roundedTemp = Math.round(slice.temp);
  const lightPhase = slice.lightPhase || (slice.isDay ? "day" : "night");
  const lightMeta = getLightPhaseMeta(lightPhase);

  document.body.dataset.lightPhase = lightPhase;
  document.body.classList.toggle("is-overcast", Boolean(slice.isOvercast));
  document.body.classList.toggle("light-off", !state.layers.light);

  updateLocationPin(state.lat, state.lon, formatTemp(slice.temp, 0, true));

  const badge = document.getElementById("active-time-badge");
  badge.textContent = formatSliceLabel(slice);
  badge.classList.toggle("is-forecast", !slice.isLive);
  badge.dataset.lightPhase = lightPhase;

  const lightTextEl = document.getElementById("light-status-text");
  if (state.layers.light) {
    lightTextEl.innerHTML = `${renderMiniLightIcon(lightPhase)} <span>${
      lightMeta.label
    } · 日出 ${formatTimeStr(slice.sunriseStr)} / 日落 ${formatTimeStr(
      slice.sunsetStr
    )}</span>`;
    lightTextEl.style.color = lightMeta.color;
  } else {
    lightTextEl.textContent = "光照: 已关闭联动";
    lightTextEl.style.color = "var(--text-dim)";
  }

  document.getElementById("btn-back-live").style.display = slice.isLive
    ? "none"
    : "inline-flex";

  document.getElementById("current-icon-box").innerHTML = renderPixelSvg(
    meta.icon,
    44
  );
  document.getElementById("current-temp").textContent = formatTemp(
    slice.temp,
    1,
    true
  );
  document.getElementById("current-temp").style.color = getTempColor(roundedTemp);
  document.getElementById("current-desc").textContent = meta.label;

  document.getElementById("stat-apparent").textContent = formatTemp(
    slice.apparent,
    1,
    true
  );
  document.getElementById("stat-humidity").textContent = `${Math.round(
    slice.humidity
  )}%`;

  const level = getWindBeaufortLevel(slice.windSpeed);
  document.getElementById("stat-wind-speed").textContent =
    state.settings.windUnit === "bft"
      ? `${level}级 (${Math.round(slice.windSpeed)}km/h)`
      : `${formatWindSpeed(slice.windSpeed)} (${level}级)`;
  document.getElementById("stat-wind-dir").textContent = getWindDirectionText(
    slice.windDir
  );
  document.getElementById("wind-vane-wrap").style.transform = `rotate(${Math.round(
    slice.windDir
  )}deg)`;

  document.getElementById("timeline-summary").textContent = slice.isLive
    ? `当前实时 · 降水 ${slice.precip.toFixed(1)}mm`
    : `${slice.time.slice(0, 10)} ${formatTimeStr(
        slice.time.slice(11, 16)
      )} · 降水概率 ${slice.precipProb}%`;

  document.querySelectorAll(".hour-bar-col").forEach((el, barIdx) => {
    el.classList.toggle("is-selected", barIdx === idx);
  });

  syncMapFxFromSlice(slice, meta);
  syncSkyStateFromSlice(slice);

  const legendWindEl = document.getElementById("legend-wind-speed");
  if (legendWindEl) {
    legendWindEl.textContent = `风速: ${formatWindSpeed(slice.windSpeed)}`;
    legendWindEl.style.color = getWindColor(slice.windSpeed, false);
  }

  const precipText = document.getElementById("precip-status-text");
  if (meta.precipKind === "none" && slice.precip <= 0) {
    precipText.textContent = "降水: 当前无降水 0.0mm";
    precipText.style.color = "var(--accent-cyan)";
  } else {
    precipText.textContent = `降水: ${meta.label} ${slice.precip.toFixed(1)}mm`;
    precipText.style.color = "var(--accent-gold)";
  }
}

export function renderHourlyTimelineBars() {
  const container = document.getElementById("hourly-bars");
  if (!state.hourlySlices.length) {
    container.innerHTML = "";
    return;
  }

  const temps = state.hourlySlices.map((s) => s.temp);
  const minT = Math.min(...temps);
  const maxT = Math.max(...temps);
  const span = Math.max(1, maxT - minT);

  container.innerHTML = state.hourlySlices
    .map((s, idx) => {
      const pct = Math.round(18 + ((s.temp - minT) / span) * 78);
      const color = getTempColor(s.temp);
      const lp = s.lightPhase || (s.isDay ? "day" : "night");
      const lpLabel = getLightPhaseMeta(lp).label;
      return `
        <div
          class="hour-bar-col ${idx === state.selectedHourIdx ? "is-selected" : ""}"
          data-hour-idx="${idx}"
          title="${formatSliceLabel(s)} (${lpLabel}): ${formatTemp(s.temp, 1, true)}"
        >
          <div class="hour-bar-fill" style="height: ${pct}%; background: ${color}"></div>
          <div class="hour-bar-light" data-light="${lp}"></div>
        </div>
      `;
    })
    .join("");

  container.querySelectorAll(".hour-bar-col").forEach((col) => {
    col.addEventListener("click", () => {
      const idx = Number(col.dataset.hourIdx);
      document.getElementById("timeline-slider").value = idx;
      triggerHaptic("tick");
      applyActiveHourState(idx);
    });
  });

  const ticksEl = document.getElementById("timeline-ticks");
  const pick = (i) =>
    state.hourlySlices[i]
      ? i === 0
        ? "实时"
        : formatHourOnly(Number(state.hourlySlices[i].time.slice(11, 13)))
      : "";
  ticksEl.innerHTML = [0, 6, 12, 18, state.hourlySlices.length - 1]
    .map((i) => `<span>${pick(i)}</span>`)
    .join("");
}

export function renderDailyForecast() {
  const grid = document.getElementById("daily-grid");
  const d = state.dailyData;
  if (!d || !d.time) {
    grid.innerHTML = "";
    return;
  }

  const weekMin = Math.min(...d.temperature_2m_min);
  const weekMax = Math.max(...d.temperature_2m_max);
  const weekSpan = Math.max(1, weekMax - weekMin);

  grid.innerHTML = d.time
    .map((dateStr, idx) => {
      const meta = getWeatherMeta(d.weather_code[idx], 1);
      const loC = d.temperature_2m_min[idx];
      const hiC = d.temperature_2m_max[idx];
      const loStr = formatTemp(loC, 0, false);
      const hiStr = formatTemp(hiC, 0, false);
      const rainProb = d.precipitation_probability_max?.[idx] ?? 0;
      const leftPct = Math.round(((Math.round(loC) - weekMin) / weekSpan) * 100);
      const widthPct = Math.max(
        12,
        Math.round(((Math.round(hiC) - Math.round(loC)) / weekSpan) * 100)
      );

      return `
        <div class="day-card ${idx === 0 ? "is-today" : ""}" title="${dateStr} ${meta.label}">
          <div class="day-label">${formatDayLabel(dateStr, idx)}</div>
          <div class="day-date">${dateStr.slice(5)}</div>
          <div class="day-icon">${renderPixelSvg(meta.icon, 28)}</div>
          <div class="day-temps">
            <span class="temp-lo">${loStr}</span>
            <span>/</span>
            <span class="temp-hi">${hiStr}</span>
          </div>
          <div class="day-range-track">
            <div class="day-range-fill" style="left: ${leftPct}%; width: ${Math.min(
        100 - leftPct,
        widthPct
      )}%"></div>
          </div>
          <div class="day-rain">
            <svg width="8" height="10" viewBox="0 0 8 10" shape-rendering="crispEdges" style="vertical-align: -1px;" aria-hidden="true">
              <rect x="3" y="0" width="2" height="2" fill="#5b8fd9"/>
              <rect x="2" y="2" width="4" height="2" fill="#5b8fd9"/>
              <rect x="1" y="4" width="6" height="3" fill="#5b8fd9"/>
              <rect x="2" y="5" width="1" height="2" fill="#f4f1de"/>
              <rect x="2" y="7" width="4" height="2" fill="#5b8fd9"/>
            </svg>
            ${rainProb}%
          </div>
        </div>
      `;
    })
    .join("");
}

export function stopTimelinePlay() {
  if (state.playTimerId) {
    clearInterval(state.playTimerId);
    state.playTimerId = null;
  }
  state.isPlayingTimeline = false;
  const playBtn = document.getElementById("btn-play-timeline");
  if (playBtn) playBtn.textContent = "▶";
}

export function initMapViewBindings() {
  map.on("click", (e) => {
    const wrapped = e.latlng.wrap();
    triggerHaptic("light");
    selectCoordinates(wrapped.lat, wrapped.lng, null);
  });

  let boundsDebounceTimer = null;
  let windGridDebounceTimer = null;
  map.on("moveend", () => {
    if (state.viewMode !== "map") return;
    if (state.layers.temp) {
      clearTimeout(boundsDebounceTimer);
      boundsDebounceTimer = setTimeout(refreshCityTempLabels, 320);
    }
    if (state.layers.wind) {
      clearTimeout(windGridDebounceTimer);
      windGridDebounceTimer = setTimeout(refreshWindFieldGrid, 380);
    }
  });

  const searchInput = document.getElementById("search-input");
  const searchDropdown = document.getElementById("search-dropdown");
  let searchTimer = null;

  function flyToSearchedCity(item) {
    searchDropdown.classList.remove("is-open");
    searchInput.value = item.name;
    const displayName =
      item.country && item.name !== item.country
        ? `${item.name} · ${item.country}`
        : item.name;
    map.flyTo([item.latitude, item.longitude], 9, { duration: 1.4 });
    selectCoordinates(item.latitude, item.longitude, displayName, "map");
  }

  function renderSearchResults(results) {
    if (!results.length) {
      searchDropdown.innerHTML = `<div class="search-result-item"><span>未找到匹配城市</span></div>`;
      searchDropdown.classList.add("is-open");
      return;
    }
    searchDropdown.innerHTML = results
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
    searchDropdown.classList.add("is-open");

    searchDropdown.querySelectorAll(".search-result-item").forEach((btn) => {
      btn.addEventListener("click", () => {
        const item = results[Number(btn.dataset.idx)];
        if (!item) return;
        triggerHaptic("light");
        flyToSearchedCity(item);
      });
    });
  }

  async function searchCities(query) {
    const q = query.trim();
    if (!q) {
      searchDropdown.classList.remove("is-open");
      searchDropdown.innerHTML = "";
      return [];
    }
    try {
      const results = await unifiedCitySearch(q);
      renderSearchResults(results);
      return results;
    } catch (err) {
      console.warn("城市搜索失败:", err);
      searchDropdown.innerHTML = `<div class="search-result-item"><span>搜索服务暂时不可用</span></div>`;
      searchDropdown.classList.add("is-open");
      return [];
    }
  }

  searchInput.addEventListener("input", () => {
    clearTimeout(searchTimer);
    const val = searchInput.value;
    if (!val.trim()) {
      searchDropdown.classList.remove("is-open");
      return;
    }
    searchTimer = setTimeout(() => searchCities(val), 280);
  });

  document.getElementById("search-form").addEventListener("submit", async (e) => {
    e.preventDefault();
    const results = await searchCities(searchInput.value);
    if (results.length > 0) {
      flyToSearchedCity(results[0]);
    }
  });

  document.addEventListener("click", (e) => {
    if (!e.target.closest(".hud-top-left")) {
      searchDropdown.classList.remove("is-open");
    }
  });

  document.getElementById("btn-reset-loc").addEventListener("click", () => {
    const def = state.settings.mapDefaultCity;
    searchInput.value = "";
    searchDropdown.classList.remove("is-open");
    triggerHaptic("light");
    playPixelSfx("switch");
    map.flyTo([def.lat, def.lon], def.zoom || 5, { duration: 1.2 });
    selectCoordinates(def.lat, def.lon, def.name, "map");
  });

  function bindLayerToggle(btnId, layerKey, onToggle) {
    const btn = document.getElementById(btnId);
    btn.addEventListener("click", () => {
      state.layers[layerKey] = !state.layers[layerKey];
      const active = state.layers[layerKey];
      btn.classList.toggle("is-active", active);
      btn.setAttribute("aria-pressed", String(active));
      triggerHaptic("light");
      playPixelSfx("click");
      if (onToggle) onToggle(active);
    });
  }

  bindLayerToggle("toggle-temp", "temp", () => {
    refreshCityTempLabels();
    const slice = state.hourlySlices[state.selectedHourIdx];
    updateLocationPin(
      state.lat,
      state.lon,
      slice ? formatTemp(slice.temp, 0, true) : null
    );
  });
  bindLayerToggle("toggle-wind", "wind", (active) => {
    if (active) {
      fxState.windFieldDirty = true;
      refreshWindFieldGrid();
    }
  });
  bindLayerToggle("toggle-precip", "precip");
  bindLayerToggle("toggle-light", "light", (active) => {
    document.body.classList.toggle("light-off", !active);
    fxState.lightDirty = true;
    if (state.hourlySlices.length) {
      applyActiveHourState(state.selectedHourIdx);
    }
  });

  const timelineSlider = document.getElementById("timeline-slider");
  let lastSliderStep = -1;
  timelineSlider.addEventListener("input", () => {
    stopTimelinePlay();
    const val = Number(timelineSlider.value);
    if (val !== lastSliderStep) {
      lastSliderStep = val;
      triggerHaptic("tick");
    }
    applyActiveHourState(val);
  });

  document.getElementById("btn-play-timeline").addEventListener("click", () => {
    triggerHaptic("light");
    playPixelSfx("click");
    if (state.isPlayingTimeline) {
      stopTimelinePlay();
      return;
    }
    if (!state.hourlySlices.length) return;
    state.isPlayingTimeline = true;
    document.getElementById("btn-play-timeline").textContent = "❚❚";
    state.playTimerId = setInterval(() => {
      const next = (state.selectedHourIdx + 1) % state.hourlySlices.length;
      timelineSlider.value = next;
      applyActiveHourState(next);
    }, 950);
  });

  document.getElementById("btn-back-live").addEventListener("click", () => {
    stopTimelinePlay();
    timelineSlider.value = 0;
    triggerHaptic("light");
    applyActiveHourState(0);
  });

  document.getElementById("btn-collapse").addEventListener("click", () => {
    const panel = document.getElementById("rpg-panel");
    const collapsed = panel.classList.toggle("is-collapsed");
    document.getElementById("btn-collapse").textContent = collapsed ? "[+]" : "[-]";
    triggerHaptic("light");
    playPixelSfx("click");
  });

  document.getElementById("btn-to-home").addEventListener("click", () => {
    triggerHaptic("light");
    playPixelSfx("switch");
    switchViewMode("home");
  });

  document.getElementById("btn-map-settings").addEventListener("click", () => {
    triggerHaptic("light");
    playPixelSfx("click");
    switchViewMode("settings");
  });
}
