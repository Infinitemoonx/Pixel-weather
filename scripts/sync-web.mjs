import { cpSync, mkdirSync, readFileSync, rmSync, writeFileSync } from "node:fs";
import { resolve } from "node:path";

/**
 * 将根目录模块化网页 (index.html + src/) 同步至 Capacitor 的 www/ 目录，
 * 并将外部 CDN（Leaflet 与像素字体）替换为本地 ./assets/ 资源，实现 App 启动秒开。
 */
const rootHtmlPath = resolve("index.html");
const targetHtmlPath = resolve("www/index.html");
const rootSrcDir = resolve("src");
const targetSrcDir = resolve("www/src");

// 1. 同步 src/ 目录下全部 CSS & ES Module JS 至 www/src/
rmSync(targetSrcDir, { recursive: true, force: true });
mkdirSync(targetSrcDir, { recursive: true });
cpSync(rootSrcDir, targetSrcDir, { recursive: true });

// 2. 处理 www/index.html：移除 Google Fonts 外链，替换 Leaflet 为本地 ./assets/
let html = readFileSync(rootHtmlPath, "utf8");
html = html.replace(
  /\s*<!-- 像素风英文字体与日系\/中文字体回退 \(Google Fonts\) -->[\s\S]*?<link\s+href="https:\/\/fonts\.googleapis\.com\/css2[^"]*"\s+rel="stylesheet"\s*\/>/,
  ""
);
html = html.replace(
  /https:\/\/cdn\.jsdelivr\.net\/npm\/leaflet@1\.9\.4\/dist\/leaflet\.css/g,
  "./assets/leaflet.css"
);
html = html.replace(
  /https:\/\/cdn\.jsdelivr\.net\/npm\/leaflet@1\.9\.4\/dist\/leaflet\.js/g,
  "./assets/leaflet.js"
);
writeFileSync(targetHtmlPath, html, "utf8");

// 3. 处理 www/src/styles/base.css：本地字体位于 www/assets/*.woff2，相对路径为 ../../assets/
const targetBaseCssPath = resolve("www/src/styles/base.css");
let baseCss = readFileSync(targetBaseCssPath, "utf8");
baseCss = baseCss.replace(
  /@font-face\s*\{\s*font-family:\s*"Zpix";[\s\S]*?\}/,
  `@font-face {
  font-family: "Press Start 2P";
  src: url("../../assets/press-start-2p.woff2") format("woff2");
  font-weight: normal;
  font-style: normal;
  font-display: swap;
}

@font-face {
  font-family: "Zpix";
  src: url("../../assets/zpix.woff2") format("woff2");
  font-weight: normal;
  font-style: normal;
  font-display: swap;
}`
);
writeFileSync(targetBaseCssPath, baseCss, "utf8");

console.log("Synced modular localized web bundle ->", targetHtmlPath, "and", targetSrcDir);
