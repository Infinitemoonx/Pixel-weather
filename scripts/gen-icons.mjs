import { writeFileSync } from "node:fs";
import { resolve } from "node:path";
import { deflateSync } from "node:zlib";

/**
 * 纯 Node.js（零第三方依赖）生成“像素天气”16-bit 太阳+云朵 Android 启动图标
 */

// 16×16 像素图标网格
const ICON_GRID = [
  "....YY..........",
  "..Y.YY.Y........",
  "...YYYY.........",
  ".YYOOOOYY.......",
  "..YOYYOY..WWWW..",
  "...YYYY..WWWWWW.",
  "........WWWWWWWW",
  "......WWWWWWWWWW",
  ".....WWWWWWWWWWW",
  "....WWWWWWWWWWLL",
  "....WWWWWWLLLLLL",
  ".....LLLLLLLLLL.",
  "................",
  "..CC....CC...CC.",
  ".....CC....CC...",
  "................",
];

const PALETTE = {
  ".": null,
  Y: [242, 193, 78, 255],   // 暖金太阳
  O: [217, 146, 59, 255],   // 橙色描边
  W: [244, 241, 222, 255],  // 奶油白云
  L: [191, 200, 222, 255],  // 云影灰蓝
  C: [94, 194, 183, 255],   // 像素微风青
};

const BG = [30, 36, 54, 255];      // #1e2436
const BORDER = [68, 85, 125, 255]; // #44557d
const DARK = [9, 12, 20, 255];     // #090c14

// 标准 IEEE 802.3 CRC32
const CRC_TABLE = new Uint32Array(256);
for (let i = 0; i < 256; i++) {
  let c = i;
  for (let k = 0; k < 8; k++) {
    c = c & 1 ? 0xedb88320 ^ (c >>> 1) : c >>> 1;
  }
  CRC_TABLE[i] = c >>> 0;
}

function crc32(buf) {
  let c = 0xffffffff;
  for (let i = 0; i < buf.length; i++) {
    c = CRC_TABLE[(c ^ buf[i]) & 0xff] ^ (c >>> 8);
  }
  return (c ^ 0xffffffff) >>> 0;
}

function makeChunk(type, data) {
  const lenBuf = Buffer.alloc(4);
  lenBuf.writeUInt32BE(data.length, 0);
  const typeBuf = Buffer.from(type, "ascii");
  const crcInput = Buffer.concat([typeBuf, data]);
  const crcBuf = Buffer.alloc(4);
  crcBuf.writeUInt32BE(crc32(crcInput), 0);
  return Buffer.concat([lenBuf, typeBuf, data, crcBuf]);
}

function encodePngRgba(width, height, rgba) {
  const signature = Buffer.from([137, 80, 78, 71, 13, 10, 26, 10]);
  const ihdr = Buffer.alloc(13);
  ihdr.writeUInt32BE(width, 0);
  ihdr.writeUInt32BE(height, 4);
  ihdr[8] = 8; // bit depth
  ihdr[9] = 6; // RGBA
  ihdr[10] = 0;
  ihdr[11] = 0;
  ihdr[12] = 0;

  const stride = width * 4 + 1;
  const raw = Buffer.alloc(stride * height);
  for (let y = 0; y < height; y++) {
    const rowStart = y * stride;
    raw[rowStart] = 0; // filter none
    rgba.copy(raw, rowStart + 1, y * width * 4, (y + 1) * width * 4);
  }

  const compressed = deflateSync(raw, { level: 9 });
  return Buffer.concat([
    signature,
    makeChunk("IHDR", ihdr),
    makeChunk("IDAT", compressed),
    makeChunk("IEND", Buffer.alloc(0)),
  ]);
}

function setPixel(buf, size, x, y, rgba) {
  if (x < 0 || y < 0 || x >= size || y >= size || !rgba) return;
  const idx = (y * size + x) * 4;
  buf[idx] = rgba[0];
  buf[idx + 1] = rgba[1];
  buf[idx + 2] = rgba[2];
  buf[idx + 3] = rgba[3];
}

function drawGridSprite(buf, size, offsetX, offsetY, spriteSize) {
  for (let py = 0; py < spriteSize; py++) {
    const gy = Math.min(15, Math.floor((py * 16) / spriteSize));
    const row = ICON_GRID[gy];
    for (let px = 0; px < spriteSize; px++) {
      const gx = Math.min(15, Math.floor((px * 16) / spriteSize));
      const col = PALETTE[row[gx]];
      if (col) {
        setPixel(buf, size, offsetX + px, offsetY + py, col);
      }
    }
  }
}

function generateLauncherIcon(size, round = false) {
  const buf = Buffer.alloc(size * size * 4);
  const borderW = Math.max(2, Math.round(size * 0.06));
  const half = size / 2;
  const rSq = (half - 0.5) * (half - 0.5);
  const rInnerSq = (half - borderW - 0.5) * (half - borderW - 0.5);

  for (let y = 0; y < size; y++) {
    for (let x = 0; x < size; x++) {
      if (round) {
        const dx = x - half + 0.5;
        const dy = y - half + 0.5;
        const dSq = dx * dx + dy * dy;
        if (dSq > rSq) continue; // 透明圆角外区域
        if (dSq > rInnerSq) {
          setPixel(buf, size, x, y, BORDER);
          continue;
        }
      } else {
        if (x < 1 || y < 1 || x >= size - 1 || y >= size - 1) {
          setPixel(buf, size, x, y, DARK);
          continue;
        }
        if (
          x < borderW ||
          y < borderW ||
          x >= size - borderW ||
          y >= size - borderW
        ) {
          setPixel(buf, size, x, y, BORDER);
          continue;
        }
      }
      setPixel(buf, size, x, y, BG);
    }
  }

  const spriteSize = Math.round(size * 0.68);
  const offset = Math.round((size - spriteSize) / 2);
  drawGridSprite(buf, size, offset, offset, spriteSize);
  return encodePngRgba(size, size, buf);
}

function generateForegroundIcon(size) {
  const buf = Buffer.alloc(size * size * 4); // 全透明背景
  const spriteSize = Math.round(size * 0.56); // 处于 Adaptive Icon 66/108 安全区内
  const offset = Math.round((size - spriteSize) / 2);
  drawGridSprite(buf, size, offset, offset, spriteSize);
  return encodePngRgba(size, size, buf);
}

const DENSITIES = [
  { dir: "mipmap-mdpi", launcher: 48, foreground: 108 },
  { dir: "mipmap-hdpi", launcher: 72, foreground: 162 },
  { dir: "mipmap-xhdpi", launcher: 96, foreground: 216 },
  { dir: "mipmap-xxhdpi", launcher: 144, foreground: 324 },
  { dir: "mipmap-xxxhdpi", launcher: 192, foreground: 432 },
];

for (const d of DENSITIES) {
  const base = resolve("android/app/src/main/res", d.dir);
  writeFileSync(resolve(base, "ic_launcher.png"), generateLauncherIcon(d.launcher, false));
  writeFileSync(
    resolve(base, "ic_launcher_round.png"),
    generateLauncherIcon(d.launcher, true)
  );
  writeFileSync(
    resolve(base, "ic_launcher_foreground.png"),
    generateForegroundIcon(d.foreground)
  );
}

console.log("Generated pixel-art launcher icons for", DENSITIES.length, "densities.");
