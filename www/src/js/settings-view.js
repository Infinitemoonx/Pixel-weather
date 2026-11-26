// =========================================================================
// 系统设置视图：默认城市、数据源、定位、3款小组件家族预览与主题、通知推送、性能与音效
// =========================================================================
import { QUICK_CITIES } from "./config.js";
import { renderPixelSvg } from "./icons.js";
import {
  formatTemp,
  formatWindSpeed,
  getTempUnitSymbol,
  renderWindLegendScale,
  shortCityName,
  state,
} from "./state.js";
import { cloneDefaultSettings, persistSavedCities } from "./storage.js";
import { unifiedCitySearch } from "./api.js";
import {
  playPixelSfx,
  requestPinWidgetNative,
  saveAndSyncSettings,
  syncWidgetToNative,
  triggerHaptic,
  triggerNativeTestNotification,
  updateNativeNotifications,
} from "./native-bridge.js";
import {
  formatCoords,
  formatDayLabel,
  getTempColor,
  getWeatherMeta,
} from "./weather-utils.js";
import {
  fetchLightweightWidgetWeather,
  refreshSyncStatusText,
} from "./weather-controller.js";
import { applyMapTileLayer } from "./map-view.js";
import { triggerGpsLocate } from "./home-view.js";
import { switchViewMode } from "./router.js";

let settingsToastTimer = null;
export function showSettingsToast(msg) {
  const el = document.getElementById("settings-toast");
  if (!el) return;
  el.textContent = msg;
  el.classList.add("is-open");
  clearTimeout(settingsToastTimer);
  settingsToastTimer = setTimeout(() => {
    el.classList.remove("is-open");
  }, 2400);
}

function updateWidgetClockPreviewText() {
  const timeEl = document.getElementById("wp-time");
  const ampmEl = document.getElementById("wp-ampm");
  const dateEl = document.getElementById("wp-date");
  if (!timeEl || !ampmEl || !dateEl) return;

  const now = new Date();
  const h24 = now.getHours();
  const m = String(now.getMinutes()).padStart(2, "0");

  if (state.settings.timeFormat === "12h") {
    const h12 = h24 % 12 === 0 ? 12 : h24 % 12;
    timeEl.textContent = `${String(h12).padStart(2, "0")}:${m}`;
    ampmEl.textContent = h24 >= 12 ? "PM" : "AM";
    ampmEl.style.display = "inline";
  } else {
    timeEl.textContent = `${String(h24).padStart(2, "0")}:${m}`;
    ampmEl.style.display = "none";
  }

  const weekNames = [
    "星期日",
    "星期一",
    "星期二",
    "星期三",
    "星期四",
    "星期五",
    "星期六",
  ];
  const mm = String(now.getMonth() + 1).padStart(2, "0");
  const dd = String(now.getDate()).padStart(2, "0");
  dateEl.textContent = `${mm}月${dd}日 ${weekNames[now.getDay()]}`;
}

export function renderWidgetPreview() {
  updateWidgetClockPreviewText();
  const homeDef = state.settings.homeDefaultCity;
  const cache =
    state.widgetWeatherCache &&
    Math.abs(state.widgetWeatherCache.lat - homeDef.lat) < 0.05 &&
    Math.abs(state.widgetWeatherCache.lon - homeDef.lon) < 0.05
      ? state.widgetWeatherCache
      : null;

  const shortName = shortCityName(homeDef.name);
  const theme = state.settings.widgetTheme || "classic";
  const tab = state.activeWidgetTab || "clock";

  const clockFrame = document.getElementById("widget-preview-clock");
  const compactFrame = document.getElementById("widget-preview-compact");
  const forecastFrame = document.getElementById("widget-preview-forecast");
  const specBadge = document.getElementById("widget-spec-badge");

  [clockFrame, compactFrame, forecastFrame].forEach((el) => {
    if (el) el.dataset.widgetTheme = theme;
  });
  if (clockFrame) clockFrame.style.display = tab === "clock" ? "flex" : "none";
  if (compactFrame) compactFrame.style.display = tab === "compact" ? "flex" : "none";
  if (forecastFrame) forecastFrame.style.display = tab === "forecast" ? "flex" : "none";

  if (specBadge) {
    const specs = {
      clock: "4×2 像素天气时钟 · 实时时间/星期/温度/风力",
      compact: "2×2 极简实况方块 · 城市/像素图标/温度/高低",
      forecast: "4×2 未来5日趋势 · 当日实况 + 未来5天高低温度",
    };
    specBadge.textContent = specs[tab] || specs.clock;
  }

  document.querySelectorAll("[data-widget-tab]").forEach((btn) => {
    const active = btn.dataset.widgetTab === tab;
    btn.classList.toggle("is-active", active);
    btn.setAttribute("aria-pressed", String(active));
  });

  // 1) Clock preview
  const iconEl = document.getElementById("wp-icon");
  const tempEl = document.getElementById("wp-temp");
  const descEl = document.getElementById("wp-desc");
  const cityRangeEl = document.getElementById("wp-city-range");

  // 2) Compact 2x2 preview
  const wcCity = document.getElementById("wc-city");
  const wcIcon = document.getElementById("wc-icon");
  const wcTemp = document.getElementById("wc-temp");
  const wcDesc = document.getElementById("wc-desc");
  const wcRange = document.getElementById("wc-range");

  // 3) Forecast 5d preview
  const wfCity = document.getElementById("wf-city");
  const wfTemp = document.getElementById("wf-temp");
  const wfDays = document.getElementById("wf-days-grid");

  if (cache) {
    const meta = getWeatherMeta(cache.weatherCode, cache.isDay);
    const tStr = formatTemp(cache.tempC, 0, true);
    const tColor = getTempColor(Math.round(cache.tempC));
    const rangeTxt = `${formatTemp(cache.tempMinC, 0, false)}/${formatTemp(
      cache.tempMaxC,
      0,
      false
    )}`;

    if (iconEl) iconEl.innerHTML = renderPixelSvg(meta.icon, 32);
    if (tempEl) {
      tempEl.textContent = tStr;
      tempEl.style.color = tColor;
    }
    if (descEl) descEl.textContent = `${meta.label} · ${formatWindSpeed(cache.windKmh)}`;
    if (cityRangeEl) cityRangeEl.textContent = `${shortName} · ${rangeTxt}`;

    if (wcCity) wcCity.textContent = shortName;
    if (wcIcon) wcIcon.innerHTML = renderPixelSvg(meta.icon, 34);
    if (wcTemp) {
      wcTemp.textContent = formatTemp(cache.tempC, 0, false);
      wcTemp.style.color = tColor;
    }
    if (wcDesc) wcDesc.textContent = meta.label;
    if (wcRange) wcRange.textContent = rangeTxt;

    if (wfCity) wfCity.textContent = `${shortName} · ${meta.label}`;
    if (wfTemp) {
      wfTemp.textContent = tStr;
      wfTemp.style.color = tColor;
    }
    if (wfDays) {
      let arr = [];
      try {
        arr = JSON.parse(cache.dailySummaryJson || "[]");
      } catch {
        arr = [];
      }
      if (!arr.length && state.dailyData?.time) {
        arr = state.dailyData.time.slice(0, 5).map((ds, i) => ({
          dayLabel: formatDayLabel(ds, i),
          weatherCode: state.dailyData.weather_code[i],
          minC: state.dailyData.temperature_2m_min[i],
          maxC: state.dailyData.temperature_2m_max[i],
        }));
      }
      wfDays.innerHTML = (arr.length ? arr : Array(5).fill({ dayLabel: "--", weatherCode: 2, minC: 15, maxC: 24 }))
        .slice(0, 5)
        .map((d) => {
          const dMeta = getWeatherMeta(d.weatherCode ?? 2, 1);
          return `
            <div class="wf-day-col">
              <span>${d.dayLabel}</span>
              ${renderPixelSvg(dMeta.icon, 20)}
              <span style="color: var(--accent-gold)">${formatTemp(d.maxC, 0, false)}</span>
              <span style="color: var(--accent-cyan)">${formatTemp(d.minC, 0, false)}</span>
            </div>
          `;
        })
        .join("");
    }
  } else {
    if (iconEl) iconEl.innerHTML = renderPixelSvg("clear-day", 32);
    if (tempEl) {
      tempEl.textContent = `--${getTempUnitSymbol()}`;
      tempEl.style.color = "var(--accent-gold)";
    }
    if (descEl) descEl.textContent = "等待同步实时天气";
    if (cityRangeEl) cityRangeEl.textContent = `${shortName} · --/--`;

    if (wcCity) wcCity.textContent = shortName;
    if (wcIcon) wcIcon.innerHTML = renderPixelSvg("clear-day", 34);
    if (wcTemp) wcTemp.textContent = "--°";
    if (wcDesc) wcDesc.textContent = "同步中";
    if (wcRange) wcRange.textContent = "--/--";
    if (wfCity) wfCity.textContent = shortName;
    if (wfTemp) wfTemp.textContent = `--${getTempUnitSymbol()}`;
    if (wfDays) {
      wfDays.innerHTML = Array(5)
        .fill(0)
        .map(
          (_, i) => `
          <div class="wf-day-col">
            <span>+${i}d</span>
            ${renderPixelSvg("cloudy", 20)}
            <span>--°</span>
            <span>--°</span>
          </div>`
        )
        .join("");
    }
  }
}

export function startSettingsClock() {
  stopSettingsClock();
  updateWidgetClockPreviewText();
  state.settingsClockTimerId = setInterval(updateWidgetClockPreviewText, 1000);
}

export function stopSettingsClock() {
  if (state.settingsClockTimerId) {
    clearInterval(state.settingsClockTimerId);
    state.settingsClockTimerId = null;
  }
}

function renderSettingsCityBox(targetKind) {
  const city =
    targetKind === "home"
      ? state.settings.homeDefaultCity
      : state.settings.mapDefaultCity;
  const curEl = document.getElementById(
    targetKind === "home"
      ? "settings-home-city-current"
      : "settings-map-city-current"
  );
  if (curEl) {
    curEl.innerHTML = `<span>★ ${city.name}</span><span class="settings-city-coords">${formatCoords(
      city.lat,
      city.lon
    )}</span>`;
  }

  const quickBox = document.getElementById(
    targetKind === "home"
      ? "settings-home-quick-cities"
      : "settings-map-quick-cities"
  );
  if (quickBox) {
    quickBox.innerHTML = QUICK_CITIES.map((c) => {
      const isMatch =
        Math.abs(c.lat - city.lat) < 0.25 && Math.abs(c.lon - city.lon) < 0.25;
      return `<button type="button" class="quick-city-btn ${
        isMatch ? "is-active" : ""
      }" data-lat="${c.lat}" data-lon="${c.lon}" data-name="${c.name}">${
        c.name
      }</button>`;
    }).join("");

    quickBox.querySelectorAll(".quick-city-btn").forEach((btn) => {
      btn.addEventListener("click", () => {
        triggerHaptic("light");
        playPixelSfx("click");
        applyDefaultCitySelection(targetKind, {
          name: btn.dataset.name,
          lat: Number(btn.dataset.lat),
          lon: Number(btn.dataset.lon),
        });
      });
    });
  }
}

function applyDefaultCitySelection(targetKind, cityObj) {
  if (targetKind === "home") {
    state.settings.homeDefaultCity = {
      name: cityObj.name,
      lat: cityObj.lat,
      lon: cityObj.lon,
    };
    state.homeLocation = { ...state.settings.homeDefaultCity };
    state.widgetWeatherCache = null;
    saveAndSyncSettings(true, fetchLightweightWidgetWeather);
    renderSettingsView();
    showSettingsToast(`已设置主页默认城市: ${cityObj.name}`);
  } else {
    state.settings.mapDefaultCity = {
      name: cityObj.name,
      lat: cityObj.lat,
      lon: cityObj.lon,
      zoom: cityObj.zoom || state.settings.mapDefaultCity.zoom || 5,
    };
    state.mapLocation = { ...state.settings.mapDefaultCity };
    saveAndSyncSettings(false, fetchLightweightWidgetWeather);
    renderSettingsView();
    showSettingsToast(`已设置地图默认城市: ${cityObj.name}`);
  }
}

export function renderSettingsView() {
  renderSettingsCityBox("home");
  renderSettingsCityBox("map");

  document.querySelectorAll("[data-setting]").forEach((btn) => {
    const key = btn.dataset.setting;
    const val = btn.dataset.value;
    const active = String(state.settings[key]) === val;
    btn.classList.toggle("is-active", active);
    btn.setAttribute("aria-pressed", String(active));
  });

  document.querySelectorAll("[data-toggle-setting]").forEach((btn) => {
    const key = btn.dataset.toggleSetting;
    const active = Boolean(state.settings[key]);
    btn.classList.toggle("is-active", active);
    btn.setAttribute("aria-pressed", String(active));
    btn.textContent = active ? "已开启" : "已关闭";
  });

  const dsHints = {
    qq: "腾讯天气：中国大陆免 Key 直连，支持国内城市实况、AQI、预警、24 小时与 7 日预报（海外自动回退挪威气象）。",
    metno: "挪威气象 (MET Norway)：全球免 Key 直连，覆盖全球经纬度与逐小时/7日预报，大陆通常可直连。",
    qweather: "和风天气：国内专业高精度气象源，支持分钟级降雨/预警/AQI（需填写个人免费版 Host 与 Key）。",
    openmeteo: "Open-Meteo：国际开源全能气象源（支持风场网格、15分钟降水与全球 AQI），部分大陆网络可能无法直连。",
  };
  const dsHintEl = document.getElementById("settings-datasource-hint");
  if (dsHintEl) {
    dsHintEl.textContent = dsHints[state.settings.dataSource] || dsHints.qq;
  }

  const qwBox = document.getElementById("settings-qweather-box");
  if (qwBox) {
    qwBox.style.display =
      state.settings.dataSource === "qweather" ? "flex" : "none";
  }
  const qwHostEl = document.getElementById("settings-qweather-host");
  const qwKeyEl = document.getElementById("settings-qweather-key");
  if (qwHostEl && document.activeElement !== qwHostEl) {
    qwHostEl.value = state.settings.qweatherHost || "";
  }
  if (qwKeyEl && document.activeElement !== qwKeyEl) {
    qwKeyEl.value = state.settings.qweatherKey || "";
  }

  renderWidgetPreview();

  const homeDef = state.settings.homeDefaultCity;
  const cacheValid =
    state.widgetWeatherCache &&
    Math.abs(state.widgetWeatherCache.lat - homeDef.lat) < 0.05 &&
    Math.abs(state.widgetWeatherCache.lon - homeDef.lon) < 0.05;
  if (!cacheValid) {
    syncWidgetToNative(true, fetchLightweightWidgetWeather).then(() => {
      if (state.viewMode === "settings") renderWidgetPreview();
    });
  }
}

function bindSettingsCitySearch(targetKind) {
  const form = document.getElementById(
    targetKind === "home" ? "settings-home-city-form" : "settings-map-city-form"
  );
  const input = document.getElementById(
    targetKind === "home" ? "settings-home-city-input" : "settings-map-city-input"
  );
  const dropdown = document.getElementById(
    targetKind === "home"
      ? "settings-home-city-dropdown"
      : "settings-map-city-dropdown"
  );
  if (!form || !input || !dropdown) return;
  let timer = null;

  async function runSearch(query) {
    const q = query.trim();
    if (!q) {
      dropdown.classList.remove("is-open");
      dropdown.innerHTML = "";
      return [];
    }
    try {
      const results = await unifiedCitySearch(q);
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
              <span>${r.name}</span>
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
          dropdown.classList.remove("is-open");
          input.value = "";
          triggerHaptic("light");
          applyDefaultCitySelection(targetKind, {
            name: displayName,
            lat: item.latitude,
            lon: item.longitude,
          });
        });
      });
      return results;
    } catch {
      dropdown.innerHTML = `<div class="search-result-item"><span>搜索服务暂时不可用</span></div>`;
      dropdown.classList.add("is-open");
      return [];
    }
  }

  input.addEventListener("input", () => {
    clearTimeout(timer);
    if (!input.value.trim()) {
      dropdown.classList.remove("is-open");
      return;
    }
    timer = setTimeout(() => runSearch(input.value), 280);
  });

  form.addEventListener("submit", async (e) => {
    e.preventDefault();
    const results = await runSearch(input.value);
    if (results.length > 0) {
      const item = results[0];
      const displayName =
        item.country && item.country !== "中国" && item.name !== item.country
          ? `${item.name} · ${item.country}`
          : item.name;
      dropdown.classList.remove("is-open");
      input.value = "";
      applyDefaultCitySelection(targetKind, {
        name: displayName,
        lat: item.latitude,
        lon: item.longitude,
      });
    }
  });
}

export function initSettingsViewBindings() {
  bindSettingsCitySearch("home");
  bindSettingsCitySearch("map");

  document.addEventListener("click", (e) => {
    if (
      !e.target.closest("#settings-home-city-form") &&
      !e.target.closest("#settings-home-city-dropdown")
    ) {
      document
        .getElementById("settings-home-city-dropdown")
        ?.classList.remove("is-open");
    }
    if (
      !e.target.closest("#settings-map-city-form") &&
      !e.target.closest("#settings-map-city-dropdown")
    ) {
      document
        .getElementById("settings-map-city-dropdown")
        ?.classList.remove("is-open");
    }
  });

  document
    .getElementById("btn-home-city-use-current")
    ?.addEventListener("click", () => {
      const src =
        state.prevViewMode === "map" ? state.mapLocation : state.homeLocation;
      triggerHaptic("light");
      applyDefaultCitySelection("home", {
        name: src.name,
        lat: src.lat,
        lon: src.lon,
      });
    });

  document
    .getElementById("btn-map-city-use-current")
    ?.addEventListener("click", () => {
      const src =
        state.prevViewMode === "map" ? state.mapLocation : state.homeLocation;
      triggerHaptic("light");
      applyDefaultCitySelection("map", {
        name: src.name,
        lat: src.lat,
        lon: src.lon,
        zoom: src.zoom || 5,
      });
    });

  document
    .getElementById("btn-map-city-sync-home")
    ?.addEventListener("click", () => {
      const homeDef = state.settings.homeDefaultCity;
      triggerHaptic("light");
      applyDefaultCitySelection("map", {
        name: homeDef.name,
        lat: homeDef.lat,
        lon: homeDef.lon,
        zoom: state.settings.mapDefaultCity.zoom || 5,
      });
    });

  // 分段设置按钮
  document.querySelectorAll("[data-setting]").forEach((btn) => {
    btn.addEventListener("click", () => {
      const key = btn.dataset.setting;
      const val = btn.dataset.value;
      if (!key || !val || state.settings[key] === val) return;
      state.settings[key] = val;
      triggerHaptic("light");
      playPixelSfx("click");

      if (key === "dataSource") {
        state.widgetWeatherCache = null;
        state.cityWeatherCache.clear();
        state.forceReloadOnReturn = true;
        saveAndSyncSettings(true, fetchLightweightWidgetWeather);
        renderSettingsView();
        showSettingsToast("已切换数据源，返回界面将自动刷新");
        return;
      }

      if (key === "mapTileSource") {
        saveAndSyncSettings(false, fetchLightweightWidgetWeather);
        renderSettingsView();
        applyMapTileLayer(val);
        showSettingsToast("已切换地图底图源");
        return;
      }

      if (key === "widgetTheme") {
        saveAndSyncSettings(false, fetchLightweightWidgetWeather);
        renderSettingsView();
        showSettingsToast("已更新小组件像素主题");
        return;
      }

      if (key === "fpsMode") {
        saveAndSyncSettings(false, fetchLightweightWidgetWeather);
        renderSettingsView();
        showSettingsToast("已更新动画帧率模式");
        return;
      }

      saveAndSyncSettings(false, fetchLightweightWidgetWeather);
      renderSettingsView();
      renderWindLegendScale();
      refreshSyncStatusText();
      showSettingsToast("设置已保存并生效");
    });
  });

  // 布尔开关按钮
  document.querySelectorAll("[data-toggle-setting]").forEach((btn) => {
    btn.addEventListener("click", async () => {
      const key = btn.dataset.toggleSetting;
      if (!key) return;
      state.settings[key] = !state.settings[key];
      triggerHaptic("light");
      if (key === "sfxEnabled" && state.settings.sfxEnabled) {
        playPixelSfx("refresh");
      } else {
        playPixelSfx("click");
      }

      saveAndSyncSettings(false, fetchLightweightWidgetWeather);
      renderSettingsView();

      if (key.startsWith("notif")) {
        const res = await updateNativeNotifications();
        if (res.isNative) {
          showSettingsToast("通知栏与后台提醒规则已同步");
        } else {
          showSettingsToast("已保存设置（常驻通知与后台提醒在 Android App 中生效）");
        }
      } else if (key === "autoGps" && state.settings.autoGps) {
        showSettingsToast("已开启启动自动 GPS 定位");
      } else {
        showSettingsToast("设置已更新");
      }
    });
  });

  // 3款小组件 Tab 切换
  document.querySelectorAll("[data-widget-tab]").forEach((btn) => {
    btn.addEventListener("click", () => {
      state.activeWidgetTab = btn.dataset.widgetTab || "clock";
      triggerHaptic("light");
      playPixelSfx("click");
      renderWidgetPreview();
    });
  });

  document
    .getElementById("btn-save-qweather")
    ?.addEventListener("click", async () => {
      const host = (
        document.getElementById("settings-qweather-host")?.value || ""
      )
        .trim()
        .replace(/^https?:\/\//i, "")
        .replace(/\/+$/, "");
      const key = (
        document.getElementById("settings-qweather-key")?.value || ""
      ).trim();
      state.settings.qweatherHost = host;
      state.settings.qweatherKey = key;
      state.widgetWeatherCache = null;
      state.cityWeatherCache.clear();
      state.forceReloadOnReturn = true;
      triggerHaptic("light");
      await saveAndSyncSettings(true, fetchLightweightWidgetWeather);
      renderSettingsView();
      showSettingsToast(
        host && key ? "和风天气配置已保存并尝试同步" : "请填写完整的 Host 和 API Key"
      );
    });

  document
    .getElementById("btn-pin-widget")
    ?.addEventListener("click", async () => {
      triggerHaptic("medium");
      playPixelSfx("click");
      await syncWidgetToNative(true, fetchLightweightWidgetWeather);
      const res = await requestPinWidgetNative(state.activeWidgetTab || "clock");
      if (!res.isNative) {
        showSettingsToast("当前为网页预览模式，请在 Android App 中添加桌面小组件");
        return;
      }
      if (res.requested) {
        showSettingsToast("已唤起系统添加小组件窗口，请确认添加到桌面");
      } else {
        showSettingsToast("请长按手机桌面空白处 → 小组件 → 选择「像素天气」");
      }
    });

  document
    .getElementById("btn-sync-widget")
    ?.addEventListener("click", async () => {
      triggerHaptic("light");
      const res = await syncWidgetToNative(true, fetchLightweightWidgetWeather);
      renderWidgetPreview();
      if (res.isNative && res.synced) {
        playPixelSfx("refresh");
        showSettingsToast(
          res.widgetCount > 0
            ? `已同步最新天气与设置至 ${res.widgetCount} 个桌面小组件`
            : "已同步设置（桌面暂未添加小组件）"
        );
      } else {
        showSettingsToast("已刷新本地小组件预览（安装 APK 后可同步至手机桌面）");
      }
    });

  document
    .getElementById("btn-test-gps")
    ?.addEventListener("click", async () => {
      await triggerGpsLocate(false);
    });

  document
    .getElementById("btn-test-notification")
    ?.addEventListener("click", async () => {
      triggerHaptic("light");
      await syncWidgetToNative(true, fetchLightweightWidgetWeather);
      await updateNativeNotifications();
      const res = await triggerNativeTestNotification();
      if (res.isNative && res.ok) {
        playPixelSfx("refresh");
        showSettingsToast("已发送测试天气通知，请下拉系统通知栏查看");
      } else if (res.isNative) {
        showSettingsToast("通知发送未成功，请确认系统已授予通知权限");
      } else {
        showSettingsToast("系统通知栏与 WorkManager 仅在 Android App 中可用");
      }
    });

  document
    .getElementById("btn-settings-reset")
    ?.addEventListener("click", () => {
      state.settings = cloneDefaultSettings();
      state.homeLocation = { ...state.settings.homeDefaultCity };
      state.mapLocation = { ...state.settings.mapDefaultCity };
      state.widgetWeatherCache = null;
      state.cityWeatherCache.clear();
      state.forceReloadOnReturn = true;
      persistSavedCities(state.savedCities);
      triggerHaptic("medium");
      playPixelSfx("click");
      saveAndSyncSettings(true, fetchLightweightWidgetWeather);
      applyMapTileLayer(state.settings.mapTileSource);
      renderSettingsView();
      renderWindLegendScale();
      refreshSyncStatusText();
      updateNativeNotifications();
      showSettingsToast("已恢复全部默认设置");
    });

  document
    .getElementById("btn-settings-back")
    ?.addEventListener("click", () => {
      triggerHaptic("light");
      playPixelSfx("switch");
      const target = state.prevViewMode === "map" ? "map" : "home";
      switchViewMode(target);
    });
}
