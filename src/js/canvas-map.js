// =========================================================================
// Windy 风格 HTML5 Canvas 像素晨昏线光照 + 风场粒子 & 降水动效引擎
// =========================================================================
import { CONFIG } from "./config.js";
import { state } from "./state.js";
import {
  DEG2RAD,
  getSubsolarPoint,
  windToUV,
} from "./weather-utils.js";

const canvas = document.getElementById("weather-canvas");
const ctx = canvas.getContext("2d", { alpha: true });

const lightCanvas = document.createElement("canvas");
const lightCtx = lightCanvas.getContext("2d");
let lightImageData = null;
let lightU32 = null;

const IS_LITTLE_ENDIAN =
  new Uint8Array(new Uint32Array([0x11223344]).buffer)[0] === 0x44;
function packRGBA(r, g, b, a) {
  return IS_LITTLE_ENDIAN
    ? ((a << 24) | (b << 16) | (g << 8) | r) >>> 0
    : ((r << 24) | (g << 16) | (b << 8) | a) >>> 0;
}

const COLOR_CLEAR_U32 = 0;
const COLOR_NIGHT_U32 = packRGBA(9, 14, 38, 138);
const COLOR_DAWN_DEEP_U32 = packRGBA(232, 156, 74, 68);
const COLOR_DUSK_DEEP_U32 = packRGBA(168, 78, 118, 84);
const COLOR_DAWN_SOFT_U32 = packRGBA(232, 156, 74, 62);
const COLOR_DUSK_SOFT_U32 = packRGBA(217, 100, 89, 70);

const BAYER4 = [
  0, 8, 2, 10,
  12, 4, 14, 6,
  3, 11, 1, 9,
  15, 7, 13, 5,
];

const TRAIL_CAP = 6;
const WIND_COLORS_NIGHT = ["#5ec2b7", "#84d97c", "#f2c14e", "#e06c65"];
const WIND_COLORS_DAY = ["#0f7a72", "#2f8f46", "#d4821c", "#c94038"];

function getWindTierIndex(kmh) {
  if (kmh < 12) return 0;
  if (kmh < 28) return 1;
  if (kmh < 48) return 2;
  return 3;
}

let mapRef = null;
let lastMapCenterPx = null;

export const fxState = {
  width: 0,
  height: 0,
  activePixelScale: CONFIG.pixelScale,
  activeParticleCount: CONFIG.windParticleCount,
  particles: [],
  drops: [],
  splashes: [],
  stars: [],
  visibleStars: [],
  termRowSinLat: null,
  termRowCosLat: null,
  termColCosDiff: null,
  termColSinDiff: null,
  lightningFlash: 0,
  lightningBolt: null,
  windSpeed: 15,
  windDirDeg: 45,
  windCellPx: 8,
  windFieldCols: 0,
  windFieldRows: 0,
  windUField: null,
  windVField: null,
  windFieldDirty: true,
  precipKind: "none",
  precipIntensity: 0,
  activeUtcMs: Date.now(),
  daylight: 1,
  lightPhase: "day",
  isOvercast: false,
  lightDirty: true,
  lastFrameMs: performance.now(),
  lastDrawMs: 0,
  rafId: null,
};

export function initMapCanvas(mapInstance) {
  mapRef = mapInstance;

  mapRef.on("move", () => {
    fxState.lightDirty = true;
    fxState.windFieldDirty = true;
    const centerPx = mapRef.latLngToContainerPoint(mapRef.getCenter());
    if (lastMapCenterPx) {
      const dx = (centerPx.x - lastMapCenterPx.x) / fxState.activePixelScale;
      const dy = (centerPx.y - lastMapCenterPx.y) / fxState.activePixelScale;
      for (const p of fxState.particles) {
        p.x -= dx;
        p.y -= dy;
        p.trailLen = 0;
        p.trailHead = 0;
      }
    }
    lastMapCenterPx = centerPx;
    if (state.settings.fpsMode === "static" && state.viewMode === "map") {
      renderMapWeatherFrame(0, performance.now() * 0.001, false);
    }
  });

  mapRef.on("zoom", () => {
    fxState.lightDirty = true;
    fxState.windFieldDirty = true;
  });

  mapRef.on("moveend", () => {
    fxState.lightDirty = true;
    fxState.windFieldDirty = true;
    lastMapCenterPx = mapRef.latLngToContainerPoint(mapRef.getCenter());
    if (state.settings.fpsMode === "static" && state.viewMode === "map") {
      renderMapWeatherFrame(0, performance.now() * 0.001, false);
    }
  });
}

export function resetMapCenterAnchor() {
  if (mapRef) {
    lastMapCenterPx = mapRef.latLngToContainerPoint(mapRef.getCenter());
  }
}

function initNightStars() {
  fxState.stars = [];
  fxState.visibleStars = [];
  const count = window.innerWidth <= 640 ? 70 : 110;
  for (let i = 0; i < count; i++) {
    fxState.stars.push({
      x: Math.floor(Math.random() * fxState.width),
      y: Math.floor(Math.random() * fxState.height),
      phase: Math.random() * Math.PI * 2,
      color: i % 5 === 0 ? "#9aa8c7" : "#f4f1de",
      nightFactor: 0,
    });
  }
}

function resetWindParticle(p, randomAge = false) {
  p.x = Math.random() * fxState.width;
  p.y = Math.random() * fxState.height;
  p.age = randomAge ? Math.floor(Math.random() * 60) : 0;
  p.maxAge = 42 + Math.floor(Math.random() * 48);
  p.trailHead = 0;
  p.trailLen = 0;
  p.speedFactor = 0.78 + Math.random() * 0.45;
  p.isArrowHead = Math.random() < 0.14;
}

function createWindParticle(randomAge = false) {
  const p = {
    x: 0,
    y: 0,
    age: 0,
    maxAge: 60,
    trailX: new Int16Array(TRAIL_CAP),
    trailY: new Int16Array(TRAIL_CAP),
    trailHead: 0,
    trailLen: 0,
    tier: 0,
    vx: 0,
    vy: 0,
    speedFactor: 1,
    isArrowHead: false,
  };
  resetWindParticle(p, randomAge);
  return p;
}

function initWindParticles() {
  fxState.particles = [];
  for (let i = 0; i < fxState.activeParticleCount; i++) {
    fxState.particles.push(createWindParticle(true));
  }
}

function initPrecipDrops() {
  fxState.drops = [];
  fxState.splashes = [];
  const count = 95;
  for (let i = 0; i < count; i++) {
    fxState.drops.push({
      x: Math.random() * fxState.width,
      y: Math.random() * fxState.height,
      len: 3 + Math.floor(Math.random() * 4),
      speed: 0.8 + Math.random() * 0.5,
      phase: Math.random() * Math.PI * 2,
    });
  }
}

export function resizeWeatherCanvas() {
  const isCompact = window.innerWidth <= 640;
  fxState.activePixelScale = isCompact ? 3 : CONFIG.pixelScale;
  fxState.activeParticleCount = isCompact ? 130 : CONFIG.windParticleCount;

  const w = Math.max(140, Math.ceil(window.innerWidth / fxState.activePixelScale));
  const h = Math.max(120, Math.ceil(window.innerHeight / fxState.activePixelScale));
  fxState.width = w;
  fxState.height = h;
  canvas.width = w;
  canvas.height = h;
  lightCanvas.width = w;
  lightCanvas.height = h;
  lightImageData = lightCtx.createImageData(w, h);
  lightU32 = new Uint32Array(lightImageData.data.buffer);
  fxState.lightDirty = true;

  const tCols = Math.ceil(w / 2);
  const tRows = Math.ceil(h / 2);
  fxState.termRowSinLat = new Float32Array(tRows);
  fxState.termRowCosLat = new Float32Array(tRows);
  fxState.termColCosDiff = new Float32Array(tCols);
  fxState.termColSinDiff = new Float32Array(tCols);

  fxState.windFieldCols = Math.ceil(w / fxState.windCellPx) + 1;
  fxState.windFieldRows = Math.ceil(h / fxState.windCellPx) + 1;
  const cellTotal = fxState.windFieldCols * fxState.windFieldRows;
  fxState.windUField = new Float32Array(cellTotal);
  fxState.windVField = new Float32Array(cellTotal);
  fxState.windFieldDirty = true;

  ctx.imageSmoothingEnabled = false;
  initWindParticles();
  initPrecipDrops();
  initNightStars();
}

function renderSolarTerminatorLayer() {
  if (!lightImageData || !lightU32 || !mapRef) return;
  const w = fxState.width;
  const h = fxState.height;
  const scale = fxState.activePixelScale;
  const subsolar = getSubsolarPoint(fxState.activeUtcMs);

  const cols = Math.ceil(w / 2);
  const rows = Math.ceil(h / 2);
  const rowSinLat = fxState.termRowSinLat;
  const rowCosLat = fxState.termRowCosLat;
  const colCosDiff = fxState.termColCosDiff;
  const colSinDiff = fxState.termColSinDiff;

  for (let r = 0; r < rows; r++) {
    const py = (r * 2 + 1) * scale;
    const lat = mapRef.containerPointToLatLng([0, py]).lat * DEG2RAD;
    rowSinLat[r] = Math.sin(lat);
    rowCosLat[r] = Math.cos(lat);
  }

  for (let c = 0; c < cols; c++) {
    const px = (c * 2 + 1) * scale;
    const lon = mapRef.containerPointToLatLng([px, 0]).lng * DEG2RAD;
    const dLon = lon - subsolar.subLonRad;
    colCosDiff[c] = Math.cos(dLon);
    colSinDiff[c] = Math.sin(dLon);
  }

  for (let r = 0; r < rows; r++) {
    const sLat = rowSinLat[r] * subsolar.sinDecl;
    const cLat = rowCosLat[r] * subsolar.cosDecl;
    const y0 = r * 2;
    const bayerRow = (r & 3) * 4;
    const rowOff0 = y0 * w;
    const hasRow1 = y0 + 1 < h;
    const rowOff1 = rowOff0 + w;

    for (let c = 0; c < cols; c++) {
      const sinAlt = sLat + cLat * colCosDiff[c];
      const bayer = (BAYER4[bayerRow + (c & 3)] + 0.5) / 16;
      const isMorningSide = colSinDiff[c] < 0;

      let colorU32 = COLOR_CLEAR_U32;
      if (sinAlt <= -0.2) {
        colorU32 = COLOR_NIGHT_U32;
      } else if (sinAlt <= -0.08) {
        const t = (sinAlt + 0.2) / 0.12;
        colorU32 =
          t < bayer
            ? COLOR_NIGHT_U32
            : isMorningSide
            ? COLOR_DAWN_DEEP_U32
            : COLOR_DUSK_DEEP_U32;
      } else if (sinAlt <= 0.14) {
        const t = (sinAlt + 0.08) / 0.22;
        if (t < bayer) {
          colorU32 = isMorningSide ? COLOR_DAWN_SOFT_U32 : COLOR_DUSK_SOFT_U32;
        }
      }

      const x0 = c * 2;
      const hasCol1 = x0 + 1 < w;
      lightU32[rowOff0 + x0] = colorU32;
      if (hasCol1) lightU32[rowOff0 + x0 + 1] = colorU32;
      if (hasRow1) {
        lightU32[rowOff1 + x0] = colorU32;
        if (hasCol1) lightU32[rowOff1 + x0 + 1] = colorU32;
      }
    }
  }

  lightCtx.putImageData(lightImageData, 0, 0);

  const vis = fxState.visibleStars;
  vis.length = 0;
  for (let i = 0; i < fxState.stars.length; i++) {
    const st = fxState.stars[i];
    const sr = Math.min(rows - 1, st.y >> 1);
    const sc = Math.min(cols - 1, st.x >> 1);
    const sinAlt =
      rowSinLat[sr] * subsolar.sinDecl +
      rowCosLat[sr] * subsolar.cosDecl * colCosDiff[sc];
    if (sinAlt <= -0.1) {
      st.nightFactor = Math.min(1, (-0.1 - sinAlt) / 0.14);
      vis.push(st);
    }
  }

  fxState.lightDirty = false;
}

function drawNightStars(tSec) {
  if (fxState.isOvercast) return;
  const vis = fxState.visibleStars;
  const len = vis.length;
  if (len === 0) return;

  for (let i = 0; i < len; i++) {
    const st = vis[i];
    const twinkle = 0.45 + 0.55 * Math.sin(tSec * 2.2 + st.phase);
    ctx.globalAlpha = st.nightFactor * twinkle * 0.65;
    ctx.fillStyle = st.color;
    ctx.fillRect(st.x, st.y, 1, 1);
  }
  ctx.globalAlpha = 1;
}

function evalGridPointUV(pt, utcMs, useLiveCurrent) {
  if (useLiveCurrent || !pt.timesMs.length) {
    return { u: pt.curU, v: pt.curV };
  }
  const times = pt.timesMs;
  const n = times.length;
  if (utcMs <= times[0]) return { u: pt.uArr[0], v: pt.vArr[0] };
  if (utcMs >= times[n - 1]) return { u: pt.uArr[n - 1], v: pt.vArr[n - 1] };

  for (let i = 0; i < n - 1; i++) {
    if (utcMs <= times[i + 1]) {
      const alpha = (utcMs - times[i]) / Math.max(1, times[i + 1] - times[i]);
      return {
        u: pt.uArr[i] + (pt.uArr[i + 1] - pt.uArr[i]) * alpha,
        v: pt.vArr[i] + (pt.vArr[i + 1] - pt.vArr[i]) * alpha,
      };
    }
  }
  return { u: pt.uArr[n - 1], v: pt.vArr[n - 1] };
}

function rebuildScreenWindField() {
  const cols = fxState.windFieldCols;
  const rows = fxState.windFieldRows;
  const uField = fxState.windUField;
  const vField = fxState.windVField;
  if (!uField || !vField || cols < 2 || rows < 2) return;

  const grid = state.activeWindGrid;
  if (!grid || !mapRef) {
    const fallback = windToUV(fxState.windSpeed, fxState.windDirDeg);
    uField.fill(fallback.u);
    vField.fill(fallback.v);
    fxState.windFieldDirty = false;
    return;
  }

  const gCols = grid.cols;
  const gRows = grid.rows;
  const useLive = state.selectedHourIdx === 0;
  const utcMs = fxState.activeUtcMs;

  const ptU = new Float32Array(grid.points.length);
  const ptV = new Float32Array(grid.points.length);
  for (let i = 0; i < grid.points.length; i++) {
    const uv = evalGridPointUV(grid.points[i], utcMs, useLive);
    ptU[i] = uv.u;
    ptV[i] = uv.v;
  }

  const scale = fxState.activePixelScale;
  const rowLat = new Float64Array(rows);
  for (let r = 0; r < rows; r++) {
    rowLat[r] = mapRef.containerPointToLatLng([
      0,
      r * fxState.windCellPx * scale,
    ]).lat;
  }
  const colLon = new Float64Array(cols);
  for (let c = 0; c < cols; c++) {
    colLon[c] = mapRef.containerPointToLatLng([
      c * fxState.windCellPx * scale,
      0,
    ]).lng;
  }

  const latMin = grid.lats[0];
  const latMax = grid.lats[gRows - 1];
  const latSpan = Math.max(1e-6, latMax - latMin);
  const lonMin = grid.lons[0];
  const lonMax = grid.lons[gCols - 1];
  const lonSpan = Math.max(1e-6, lonMax - lonMin);
  const midLon = (lonMin + lonMax) * 0.5;

  for (let r = 0; r < rows; r++) {
    const clampedLat = Math.max(latMin, Math.min(latMax, rowLat[r]));
    const fy = ((clampedLat - latMin) / latSpan) * (gRows - 1);
    const r0 = Math.min(gRows - 2, Math.floor(fy));
    const r1 = r0 + 1;
    const ty = fy - r0;

    for (let c = 0; c < cols; c++) {
      let c0, c1, tx;
      if (grid.isGlobal) {
        const wLon = lonMin + ((((colLon[c] - lonMin) % 360) + 360) % 360);
        const fx = ((wLon - lonMin) / 360) * gCols;
        c0 = Math.floor(fx) % gCols;
        c1 = (c0 + 1) % gCols;
        tx = fx - Math.floor(fx);
      } else {
        const shiftedLon =
          midLon + ((((colLon[c] - midLon + 180) % 360) + 360) % 360) - 180;
        const clampedLon = Math.max(lonMin, Math.min(lonMax, shiftedLon));
        const fx = ((clampedLon - lonMin) / lonSpan) * (gCols - 1);
        c0 = Math.min(gCols - 2, Math.floor(fx));
        c1 = c0 + 1;
        tx = fx - c0;
      }

      const i00 = r0 * gCols + c0;
      const i10 = r0 * gCols + c1;
      const i01 = r1 * gCols + c0;
      const i11 = r1 * gCols + c1;

      const uTop = ptU[i00] + (ptU[i10] - ptU[i00]) * tx;
      const uBot = ptU[i01] + (ptU[i11] - ptU[i01]) * tx;
      const vTop = ptV[i00] + (ptV[i10] - ptV[i00]) * tx;
      const vBot = ptV[i01] + (ptV[i11] - ptV[i01]) * tx;

      const idx = r * cols + c;
      uField[idx] = uTop + (uBot - uTop) * ty;
      vField[idx] = vTop + (vBot - vTop) * ty;
    }
  }

  fxState.windFieldDirty = false;
}

const _windSample1 = { u: 0, v: 0, speed: 0 };
const _windSample2 = { u: 0, v: 0, speed: 0 };

function sampleScreenWind(x, y, out) {
  const cols = fxState.windFieldCols;
  const rows = fxState.windFieldRows;
  const fx = Math.max(0, Math.min(cols - 1.001, x / fxState.windCellPx));
  const fy = Math.max(0, Math.min(rows - 1.001, y / fxState.windCellPx));
  const c0 = Math.floor(fx);
  const r0 = Math.floor(fy);
  const tx = fx - c0;
  const ty = fy - r0;

  const i00 = r0 * cols + c0;
  const i10 = i00 + 1;
  const i01 = i00 + cols;
  const i11 = i01 + 1;

  const uArr = fxState.windUField;
  const vArr = fxState.windVField;
  const uTop = uArr[i00] + (uArr[i10] - uArr[i00]) * tx;
  const uBot = uArr[i01] + (uArr[i11] - uArr[i01]) * tx;
  const vTop = vArr[i00] + (vArr[i10] - vArr[i00]) * tx;
  const vBot = vArr[i01] + (vArr[i11] - vArr[i01]) * tx;

  const u = uTop + (uBot - uTop) * ty;
  const v = vTop + (vBot - vTop) * ty;
  out.u = u;
  out.v = v;
  out.speed = Math.hypot(u, v);
  return out;
}

function updateAndDrawWind(dt) {
  const w = fxState.width;
  const h = fxState.height;
  const isDayBright = !state.layers.light || fxState.daylight > 0.45;
  const palette = isDayBright ? WIND_COLORS_DAY : WIND_COLORS_NIGHT;
  const particles = fxState.particles;
  const count = particles.length;

  for (let i = 0; i < count; i++) {
    const p = particles[i];
    p.age++;
    if (
      p.age > p.maxAge ||
      p.x < -10 ||
      p.x > w + 10 ||
      p.y < -10 ||
      p.y > h + 10
    ) {
      resetWindParticle(p, false);
      continue;
    }

    const s1 = sampleScreenWind(p.x, p.y, _windSample1);
    const pxSpd1 = Math.max(12, Math.min(115, 8 + s1.speed * 1.55));
    const scale1 = (pxSpd1 / Math.max(0.05, s1.speed)) * p.speedFactor;
    const vx1 = s1.u * scale1;
    const vy1 = -s1.v * scale1;

    const s2 = sampleScreenWind(
      p.x + vx1 * dt * 0.5,
      p.y + vy1 * dt * 0.5,
      _windSample2
    );
    const pxSpd2 = Math.max(12, Math.min(115, 8 + s2.speed * 1.55));
    const scale2 = (pxSpd2 / Math.max(0.05, s2.speed)) * p.speedFactor;
    const vx2 = s2.u * scale2;
    const vy2 = -s2.v * scale2;

    p.vx = vx2;
    p.vy = vy2;
    p.tier = getWindTierIndex(s2.speed);

    p.trailX[p.trailHead] = Math.round(p.x);
    p.trailY[p.trailHead] = Math.round(p.y);
    p.trailHead = (p.trailHead + 1) % TRAIL_CAP;
    if (p.trailLen < TRAIL_CAP) p.trailLen++;

    p.x += vx2 * dt;
    p.y += vy2 * dt;
  }

  if (isDayBright) {
    ctx.fillStyle = "#090c14";
    ctx.globalAlpha = 0.42;
    for (let i = 0; i < count; i++) {
      const p = particles[i];
      const len = p.trailLen;
      if (len === 0) continue;
      const start = (p.trailHead - len + TRAIL_CAP) % TRAIL_CAP;
      for (let j = 0; j < len; j++) {
        const idx = (start + j) % TRAIL_CAP;
        ctx.fillRect(p.trailX[idx] + 1, p.trailY[idx] + 1, 1, 1);
      }
      ctx.fillRect(Math.round(p.x) + 1, Math.round(p.y) + 1, 1, 1);
    }
  }

  const trailBaseAlpha = isDayBright ? 0.88 : 0.75;
  for (let tier = 0; tier < 4; tier++) {
    ctx.fillStyle = palette[tier];
    for (let i = 0; i < count; i++) {
      const p = particles[i];
      if (p.tier !== tier) continue;
      const len = p.trailLen;
      if (len === 0) continue;
      const start = (p.trailHead - len + TRAIL_CAP) % TRAIL_CAP;
      for (let j = 0; j < len; j++) {
        const idx = (start + j) % TRAIL_CAP;
        ctx.globalAlpha = ((j + 1) / (len + 1)) * trailBaseAlpha;
        ctx.fillRect(p.trailX[idx], p.trailY[idx], 1, 1);
      }
      if (p.isArrowHead && len >= 2) {
        const angle = Math.atan2(p.vy, p.vx);
        const hx = Math.round(p.x);
        const hy = Math.round(p.y);
        const backX = Math.round(-Math.cos(angle) * 2);
        const backY = Math.round(-Math.sin(angle) * 2);
        const perpX = Math.round(-Math.sin(angle));
        const perpY = Math.round(Math.cos(angle));
        ctx.globalAlpha = 0.92;
        ctx.fillRect(hx + backX + perpX, hy + backY + perpY, 1, 1);
        ctx.fillRect(hx + backX - perpX, hy + backY - perpY, 1, 1);
      }
    }
  }

  ctx.globalAlpha = 0.95;
  ctx.fillStyle = isDayBright ? "#ffffff" : "#f4f1de";
  for (let i = 0; i < count; i++) {
    const p = particles[i];
    if (p.trailLen === 0) continue;
    ctx.fillRect(Math.round(p.x), Math.round(p.y), 1, 1);
  }
  ctx.globalAlpha = 1;
}

function updateAndDrawPrecip(dt, tSec) {
  const w = fxState.width;
  const h = fxState.height;
  const kind = fxState.precipKind;

  if (kind === "none") {
    if (!mapRef) return;
    const pt = mapRef.latLngToContainerPoint([state.lat, state.lon]);
    const cx = Math.round(pt.x / fxState.activePixelScale);
    const cy = Math.round(pt.y / fxState.activePixelScale);
    const radius = Math.round(12 + ((tSec * 22) % 34));
    const steps = 28;
    ctx.fillStyle = "#5ec2b7";
    ctx.globalAlpha = Math.max(0.12, 0.55 - radius / 70);
    for (let s = 0; s < steps; s++) {
      const a = (s / steps) * Math.PI * 2;
      const rx = Math.round(cx + Math.cos(a) * radius);
      const ry = Math.round(cy + Math.sin(a) * radius);
      ctx.fillRect(rx, ry, 1, 1);
    }
    ctx.globalAlpha = 1;
    return;
  }

  const activeRatio = Math.min(1, 0.35 + fxState.precipIntensity * 0.16);
  const activeCount = Math.floor(fxState.drops.length * activeRatio);
  const windTilt = Math.max(
    -1.2,
    Math.min(
      1.2,
      (fxState.windSpeed / 40) *
        Math.sin(((fxState.windDirDeg + 180 - 90) * Math.PI) / 180)
    )
  );

  if (kind === "snow") {
    ctx.fillStyle = "#f4f1de";
    for (let i = 0; i < activeCount; i++) {
      const d = fxState.drops[i];
      d.y += 28 * d.speed * dt;
      d.x += (Math.sin(tSec * 2 + d.phase) * 14 + windTilt * 18) * dt;
      if (d.y > h) {
        d.y = -3;
        d.x = Math.random() * w;
      }
      if (d.x < 0) d.x += w;
      if (d.x > w) d.x -= w;
      const px = Math.round(d.x);
      const py = Math.round(d.y);
      ctx.globalAlpha = 0.85;
      if (i % 4 === 0) {
        ctx.fillRect(px, py, 1, 1);
        ctx.fillRect(px - 1, py, 1, 1);
        ctx.fillRect(px + 1, py, 1, 1);
        ctx.fillRect(px, py - 1, 1, 1);
        ctx.fillRect(px, py + 1, 1, 1);
      } else {
        ctx.fillRect(px, py, 1, 1);
      }
    }
    ctx.globalAlpha = 1;
    return;
  }

  const rainSpeed = kind === "drizzle" ? 115 : 195;
  const rainColor = kind === "thunder" ? "#a77bd6" : "#5b8fd9";
  for (let i = 0; i < activeCount; i++) {
    const d = fxState.drops[i];
    d.y += rainSpeed * d.speed * dt;
    d.x += windTilt * 55 * dt;

    if (d.y > h) {
      if (Math.random() < 0.35 && fxState.splashes.length < 30) {
        fxState.splashes.push({
          x: Math.round(d.x),
          y: h - 3 - Math.floor(Math.random() * 14),
          life: 0.22,
        });
      }
      d.y = -6;
      d.x = Math.random() * w;
    }
    if (d.x < 0) d.x += w;
    if (d.x > w) d.x -= w;

    const px = Math.round(d.x);
    const py = Math.round(d.y);
    const streakLen = kind === "drizzle" ? 2 : d.len;
    ctx.globalAlpha = kind === "drizzle" ? 0.65 : 0.85;
    ctx.fillStyle = rainColor;
    for (let s = 0; s < streakLen; s++) {
      ctx.fillRect(Math.round(px + s * windTilt * 0.35), py + s, 1, 1);
    }
    ctx.fillStyle = "#f4f1de";
    ctx.fillRect(px, py + streakLen, 1, 1);
  }

  for (let i = fxState.splashes.length - 1; i >= 0; i--) {
    const sp = fxState.splashes[i];
    sp.life -= dt;
    if (sp.life <= 0) {
      fxState.splashes.splice(i, 1);
      continue;
    }
    ctx.globalAlpha = 0.7;
    ctx.fillStyle = "#9ec3f5";
    ctx.fillRect(sp.x - 1, sp.y, 1, 1);
    ctx.fillRect(sp.x + 1, sp.y, 1, 1);
    ctx.fillRect(sp.x, sp.y - 1, 1, 1);
  }

  if (kind === "thunder") {
    if (fxState.lightningFlash <= 0 && Math.random() < 0.008) {
      fxState.lightningFlash = 0.16;
      const bx = Math.round(w * (0.2 + Math.random() * 0.6));
      fxState.lightningBolt = [
        [bx, 0],
        [bx - 4, 18],
        [bx + 3, 24],
        [bx - 5, 48],
        [bx + 2, 62],
      ];
    }
    if (fxState.lightningFlash > 0) {
      fxState.lightningFlash -= dt;
      ctx.globalAlpha = 0.16;
      ctx.fillStyle = "#f2c14e";
      ctx.fillRect(0, 0, w, h);

      if (fxState.lightningBolt) {
        ctx.globalAlpha = 0.95;
        ctx.fillStyle = "#f2c14e";
        for (let b = 0; b < fxState.lightningBolt.length - 1; b++) {
          const [x1, y1] = fxState.lightningBolt[b];
          const [x2, y2] = fxState.lightningBolt[b + 1];
          const steps = Math.max(Math.abs(x2 - x1), Math.abs(y2 - y1));
          for (let s = 0; s <= steps; s++) {
            const lx = Math.round(x1 + ((x2 - x1) * s) / steps);
            const ly = Math.round(y1 + ((y2 - y1) * s) / steps);
            ctx.fillRect(lx, ly, 2, 2);
          }
        }
      }
    }
  }

  ctx.globalAlpha = 1;
}

function renderMapWeatherFrame(dt, tSec, animateMotion = true) {
  ctx.clearRect(0, 0, fxState.width, fxState.height);

  if (state.layers.light) {
    if (fxState.lightDirty) {
      renderSolarTerminatorLayer();
    }
    ctx.drawImage(lightCanvas, 0, 0);
    drawNightStars(tSec);
  }

  if (!animateMotion) return;

  if (state.layers.wind) {
    if (fxState.windFieldDirty) {
      rebuildScreenWindField();
    }
    updateAndDrawWind(dt);
  }

  if (state.layers.precip) {
    updateAndDrawPrecip(dt, tSec);
  }
}

function animateWeatherCanvas(now) {
  if (document.hidden || state.viewMode !== "map") {
    fxState.rafId = null;
    return;
  }

  const mode = state.settings.fpsMode || "30";
  if (mode === "static") {
    renderMapWeatherFrame(0, now * 0.001, false);
    fxState.rafId = null;
    return;
  }

  const targetFps = mode === "60" ? 60 : mode === "15" ? 15 : 30;
  const minInterval = 1000 / targetFps;
  if (targetFps < 60 && now - fxState.lastDrawMs < minInterval - 1.5) {
    fxState.rafId = requestAnimationFrame(animateWeatherCanvas);
    return;
  }

  const dt = Math.min(0.08, (now - fxState.lastFrameMs) / 1000);
  fxState.lastFrameMs = now;
  fxState.lastDrawMs = now;
  renderMapWeatherFrame(dt, now * 0.001, true);

  fxState.rafId = requestAnimationFrame(animateWeatherCanvas);
}

export function startMapAnimation() {
  if (document.hidden) return;
  if (state.settings.fpsMode === "static") {
    stopMapAnimation();
    renderMapWeatherFrame(0, performance.now() * 0.001, false);
    return;
  }
  if (fxState.rafId === null) {
    fxState.lastFrameMs = performance.now();
    fxState.lastDrawMs = 0;
    fxState.rafId = requestAnimationFrame(animateWeatherCanvas);
  }
}

export function stopMapAnimation() {
  if (fxState.rafId !== null) {
    cancelAnimationFrame(fxState.rafId);
    fxState.rafId = null;
  }
}

export function syncMapFxFromSlice(slice, meta) {
  if (!slice) return;
  const lightPhase = slice.lightPhase || (slice.isDay ? "day" : "night");
  fxState.windSpeed = slice.windSpeed;
  fxState.windDirDeg = slice.windDir;
  fxState.precipKind = meta.precipKind;
  fxState.precipIntensity = Math.max(
    slice.precip,
    slice.rain,
    slice.snowfall,
    meta.precipKind === "none" ? 0 : 1.2
  );
  fxState.activeUtcMs = slice.utcMs || Date.now();
  fxState.daylight = slice.daylight ?? (slice.isDay ? 1 : 0);
  fxState.lightPhase = lightPhase;
  fxState.isOvercast = Boolean(slice.isOvercast);
  fxState.lightDirty = true;
  fxState.windFieldDirty = true;
  if (state.settings.fpsMode === "static" && state.viewMode === "map") {
    renderMapWeatherFrame(0, performance.now() * 0.001, false);
  }
}
