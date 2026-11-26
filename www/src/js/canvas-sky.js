// =========================================================================
// 主界面动态像素天空背景引擎 (<canvas id="sky-canvas">) + 帧率节能控制
// =========================================================================
import { state } from "./state.js";
import { calcMoonPhase, getWeatherMeta } from "./weather-utils.js";

const BAYER4 = [
  0, 8, 2, 10,
  12, 4, 14, 6,
  3, 11, 1, 9,
  15, 7, 13, 5,
];

const PIXEL_CLOUD_SPRITE = [
  ".....WWWWWW.....",
  "...WWWWWWWWWW...",
  "..WWWWWWWWWWWW..",
  ".WWWWWWLLLLWWWW.",
  "WWWWLLLLLLLLWWWW",
  "DDLLLLLLLLLLLLDD",
  ".DDDDDDDDDDDDDD.",
];

const skyCanvas = document.getElementById("sky-canvas");
const skyCtx = skyCanvas.getContext("2d", { alpha: false });
const skyBgCanvas = document.createElement("canvas");
const skyBgCtx = skyBgCanvas.getContext("2d");

export const skyState = {
  width: 0,
  height: 0,
  pixelScale: 3,
  rafId: null,
  lastFrameMs: performance.now(),
  lastDrawMs: 0,
  bgDirty: true,
  lightPhase: "day",
  weatherCode: 0,
  windSpeed: 10,
  clouds: [],
  stars: [],
  drops: [],
  lightningFlash: 0,
};

function initSkyEntities() {
  const w = skyState.width;
  const h = skyState.height;
  skyState.stars = [];
  for (let i = 0; i < 64; i++) {
    skyState.stars.push({
      x: Math.floor(Math.random() * w),
      y: Math.floor(Math.random() * Math.max(20, h * 0.62)),
      phase: Math.random() * Math.PI * 2,
      color: i % 4 === 0 ? "#9aa8c7" : "#f4f1de",
    });
  }

  skyState.clouds = [];
  for (let i = 0; i < 8; i++) {
    skyState.clouds.push({
      x: Math.random() * (w + 40) - 20,
      y: Math.floor(14 + Math.random() * Math.max(30, h * 0.42)),
      scale: i % 3 === 0 ? 2 : 1,
      speed: 4 + Math.random() * 6,
    });
  }

  skyState.drops = [];
  for (let i = 0; i < 75; i++) {
    skyState.drops.push({
      x: Math.random() * w,
      y: Math.random() * h,
      len: 3 + (i % 3),
      speed: 0.8 + Math.random() * 0.45,
      phase: Math.random() * Math.PI * 2,
    });
  }
}

export function resizeSkyCanvas() {
  const isCompact = window.innerWidth <= 640;
  skyState.pixelScale = isCompact ? 4 : 3;
  const w = Math.max(120, Math.ceil(window.innerWidth / skyState.pixelScale));
  const h = Math.max(160, Math.ceil(window.innerHeight / skyState.pixelScale));
  skyState.width = w;
  skyState.height = h;
  skyCanvas.width = w;
  skyCanvas.height = h;
  skyBgCanvas.width = w;
  skyBgCanvas.height = h;
  skyCtx.imageSmoothingEnabled = false;
  skyState.bgDirty = true;
  initSkyEntities();
  if (state.settings.fpsMode === "static") {
    renderStaticSkyFrame();
  }
}

function getSkyPaletteForState(phase, weatherCode) {
  const isStorm =
    weatherCode >= 51 ||
    weatherCode === 3 ||
    weatherCode === 45 ||
    weatherCode === 48;
  if (phase === "night") {
    return {
      bands: [
        [8, 12, 28],
        [15, 24, 52],
        [24, 38, 76],
      ],
      celestial: "moon",
      cloudColors: { W: "#7b89ad", L: "#4e5c82", D: "#2a3554" },
    };
  }
  if (phase === "dawn") {
    return {
      bands: [
        [45, 42, 92],
        [138, 88, 110],
        [232, 156, 74],
      ],
      celestial: isStorm ? "none" : "sun-low",
      cloudColors: { W: "#f6c486", L: "#d48a72", D: "#7d546d" },
    };
  }
  if (phase === "dusk") {
    return {
      bands: [
        [36, 30, 74],
        [138, 62, 88],
        [217, 100, 89],
      ],
      celestial: isStorm ? "none" : "sun-low",
      cloudColors: { W: "#f3a69e", L: "#b85c6b", D: "#5f3554" },
    };
  }
  if (isStorm) {
    return {
      bands: [
        [38, 48, 70],
        [58, 72, 98],
        [82, 98, 126],
      ],
      celestial: "none",
      cloudColors: { W: "#b4bfd6", L: "#7f8da8", D: "#4a5670" },
    };
  }
  return {
    bands: [
      [32, 82, 176],
      [56, 126, 218],
      [116, 186, 242],
    ],
    celestial: "sun-high",
    cloudColors: { W: "#f4f1de", L: "#d1dcf0", D: "#8da4c9" },
  };
}

function renderSkyBackdrop() {
  const w = skyState.width;
  const h = skyState.height;
  if (!w || !h) return;

  const pal = getSkyPaletteForState(skyState.lightPhase, skyState.weatherCode);
  const img = skyBgCtx.createImageData(w, h);
  const data = img.data;
  const bands = pal.bands;

  for (let y = 0; y < h; y++) {
    const ny = y / Math.max(1, h - 1);
    const seg = ny < 0.5 ? 0 : 1;
    const localT = ny < 0.5 ? ny * 2 : (ny - 0.5) * 2;
    const cA = bands[seg];
    const cB = bands[seg + 1];
    const bayerRow = (y & 3) * 4;

    for (let x = 0; x < w; x++) {
      const threshold = (BAYER4[bayerRow + (x & 3)] + 0.5) / 16;
      const col = localT > threshold ? cB : cA;
      const idx = (y * w + x) * 4;
      data[idx] = col[0];
      data[idx + 1] = col[1];
      data[idx + 2] = col[2];
      data[idx + 3] = 255;
    }
  }
  skyBgCtx.putImageData(img, 0, 0);

  if (pal.celestial === "sun-high" || pal.celestial === "sun-low") {
    const cx = Math.round(w * 0.78);
    const cy =
      pal.celestial === "sun-high" ? Math.round(h * 0.16) : Math.round(h * 0.54);
    const r = 9;
    for (let dy = -r - 1; dy <= r + 1; dy++) {
      for (let dx = -r - 1; dx <= r + 1; dx++) {
        const dist = dx * dx + dy * dy;
        if (dist <= (r + 1) * (r + 1)) {
          skyBgCtx.fillStyle = dist <= (r - 2) * (r - 2) ? "#fff1b8" : "#f2c14e";
          skyBgCtx.fillRect(cx + dx, cy + dy, 1, 1);
        }
      }
    }
  } else if (pal.celestial === "moon") {
    const cx = Math.round(w * 0.78);
    const cy = Math.round(h * 0.16);
    const r = 8;
    const moon = calcMoonPhase(new Date());
    const phaseCos = Math.cos(moon.fraction * Math.PI * 2);
    for (let dy = -r; dy <= r; dy++) {
      const maxX = Math.sqrt(Math.max(0, r * r - dy * dy));
      for (let dx = -r; dx <= r; dx++) {
        if (dx * dx + dy * dy > r * r) continue;
        // 真实月相明暗分界线像素近似
        const lit =
          moon.fraction <= 0.5
            ? dx >= phaseCos * maxX
            : dx <= -phaseCos * maxX;
        if (lit) {
          skyBgCtx.fillStyle = "#f2c14e";
          skyBgCtx.fillRect(cx + dx, cy + dy, 1, 1);
        } else if (moon.fraction > 0.04 && moon.fraction < 0.96) {
          skyBgCtx.fillStyle = "rgba(74, 88, 126, 0.35)";
          skyBgCtx.fillRect(cx + dx, cy + dy, 1, 1);
        }
      }
    }
  }

  skyState.bgDirty = false;
}

function drawPixelCloud(cx, cy, scale, colors) {
  const x0 = Math.round(cx);
  const y0 = Math.round(cy);
  for (let r = 0; r < PIXEL_CLOUD_SPRITE.length; r++) {
    const row = PIXEL_CLOUD_SPRITE[r];
    for (let c = 0; c < row.length; c++) {
      const ch = row[c];
      if (ch === ".") continue;
      skyCtx.fillStyle = colors[ch];
      skyCtx.fillRect(x0 + c * scale, y0 + r * scale, scale, scale);
    }
  }
}

function drawSkyFrame(dt, tSec, animateMotion = true) {
  if (skyState.bgDirty) {
    renderSkyBackdrop();
  }
  skyCtx.drawImage(skyBgCanvas, 0, 0);

  const w = skyState.width;
  const h = skyState.height;
  const code = skyState.weatherCode;
  const pal = getSkyPaletteForState(skyState.lightPhase, code);
  const meta = getWeatherMeta(code, skyState.lightPhase !== "night" ? 1 : 0);

  if (skyState.lightPhase === "night" && code <= 2) {
    for (let i = 0; i < skyState.stars.length; i++) {
      const st = skyState.stars[i];
      const twinkle = animateMotion
        ? 0.35 + 0.65 * Math.sin(tSec * 2.1 + st.phase)
        : 0.75;
      skyCtx.globalAlpha = twinkle * 0.85;
      skyCtx.fillStyle = st.color;
      skyCtx.fillRect(st.x, st.y, 1, 1);
    }
    skyCtx.globalAlpha = 1;
  }

  let cloudCount = 3;
  if (code === 0) cloudCount = 2;
  else if (code === 1 || code === 2) cloudCount = 4;
  else cloudCount = skyState.clouds.length;

  const windBoost = 0.6 + Math.min(2.5, skyState.windSpeed / 16);
  skyCtx.globalAlpha = code === 0 ? 0.72 : 0.9;
  for (let i = 0; i < cloudCount; i++) {
    const cl = skyState.clouds[i];
    if (animateMotion) {
      cl.x += cl.speed * windBoost * dt;
      if (cl.x > w + 12) {
        cl.x = -16 * cl.scale - 6;
      }
    }
    drawPixelCloud(cl.x, cl.y, cl.scale, pal.cloudColors);
  }
  skyCtx.globalAlpha = 1;

  if (code === 45 || code === 48) {
    skyCtx.fillStyle = "#bfc8de";
    skyCtx.globalAlpha = 0.28;
    for (let i = 0; i < 6; i++) {
      const fy = Math.round(h * 0.25 + i * 16);
      const fx = Math.round(((tSec * (8 + i * 2)) % (w + 60)) - 60);
      skyCtx.fillRect(fx, fy, 46, 2);
    }
    skyCtx.globalAlpha = 1;
  }

  if (!animateMotion) return;

  const kind = meta.precipKind;
  if (kind === "snow") {
    skyCtx.fillStyle = "#f4f1de";
    skyCtx.globalAlpha = 0.88;
    for (let i = 0; i < skyState.drops.length; i++) {
      const d = skyState.drops[i];
      d.y += 22 * d.speed * dt;
      d.x += Math.sin(tSec * 2 + d.phase) * 12 * dt;
      if (d.y > h) {
        d.y = -3;
        d.x = Math.random() * w;
      }
      const px = Math.round(d.x);
      const py = Math.round(d.y);
      skyCtx.fillRect(px, py, 1, 1);
      if (i % 4 === 0) {
        skyCtx.fillRect(px - 1, py, 1, 1);
        skyCtx.fillRect(px + 1, py, 1, 1);
      }
    }
    skyCtx.globalAlpha = 1;
  } else if (kind !== "none") {
    const rSpeed = kind === "drizzle" ? 95 : 155;
    skyCtx.fillStyle = kind === "thunder" ? "#a77bd6" : "#7eb0f2";
    skyCtx.globalAlpha = 0.82;
    for (let i = 0; i < skyState.drops.length; i++) {
      const d = skyState.drops[i];
      d.y += rSpeed * d.speed * dt;
      d.x += 22 * dt;
      if (d.y > h) {
        d.y = -5;
        d.x = Math.random() * w;
      }
      if (d.x > w) d.x -= w;
      const px = Math.round(d.x);
      const py = Math.round(d.y);
      for (let s = 0; s < d.len; s++) {
        skyCtx.fillRect(px + (s >> 1), py + s, 1, 1);
      }
    }
    if (kind === "thunder") {
      if (skyState.lightningFlash <= 0 && Math.random() < 0.008) {
        skyState.lightningFlash = 0.14;
      }
      if (skyState.lightningFlash > 0) {
        skyState.lightningFlash -= dt;
        skyCtx.globalAlpha = 0.22;
        skyCtx.fillStyle = "#f2c14e";
        skyCtx.fillRect(0, 0, w, h);
      }
    }
    skyCtx.globalAlpha = 1;
  }
}

export function renderStaticSkyFrame() {
  drawSkyFrame(0, 0, false);
}

function animateSkyCanvas(now) {
  if (document.hidden || state.viewMode !== "home") {
    skyState.rafId = null;
    return;
  }

  const mode = state.settings.fpsMode || "30";
  if (mode === "static") {
    renderStaticSkyFrame();
    skyState.rafId = null;
    return;
  }

  const targetFps = mode === "60" ? 60 : mode === "15" ? 15 : 30;
  const minInterval = 1000 / targetFps;
  if (targetFps < 60 && now - skyState.lastDrawMs < minInterval - 1.5) {
    skyState.rafId = requestAnimationFrame(animateSkyCanvas);
    return;
  }

  const dt = Math.min(0.08, (now - skyState.lastFrameMs) / 1000);
  skyState.lastFrameMs = now;
  skyState.lastDrawMs = now;
  drawSkyFrame(dt, now * 0.001, true);

  skyState.rafId = requestAnimationFrame(animateSkyCanvas);
}

export function startSkyAnimation() {
  if (document.hidden) return;
  if (state.settings.fpsMode === "static") {
    stopSkyAnimation();
    renderStaticSkyFrame();
    return;
  }
  if (skyState.rafId === null) {
    skyState.lastFrameMs = performance.now();
    skyState.lastDrawMs = 0;
    skyState.rafId = requestAnimationFrame(animateSkyCanvas);
  }
}

export function stopSkyAnimation() {
  if (skyState.rafId !== null) {
    cancelAnimationFrame(skyState.rafId);
    skyState.rafId = null;
  }
}

export function syncSkyStateFromSlice(slice) {
  if (!slice) return;
  const lightPhase = slice.lightPhase || (slice.isDay ? "day" : "night");
  skyState.lightPhase = lightPhase;
  skyState.weatherCode = slice.weatherCode;
  skyState.windSpeed = slice.windSpeed;
  skyState.bgDirty = true;
  if (state.settings.fpsMode === "static" && state.viewMode === "home") {
    renderStaticSkyFrame();
  }
}
