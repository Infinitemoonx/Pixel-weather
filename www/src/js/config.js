// =========================================================================
// 配置常量、内置城市索引与地图底图配置
// =========================================================================

export const CONFIG = {
  defaultLocation: {
    name: "北京市",
    lat: 39.9042,
    lon: 116.4074,
    zoom: 5,
  },
  pixelScale: 2,
  windParticleCount: 240,
  windGridCols: 5,
  windGridRows: 4,
  forecastApi: "https://api.open-meteo.com/v1/forecast",
  airQualityApi: "https://air-quality-api.open-meteo.com/v1/air-quality",
  geocodingApi: "https://geocoding-api.open-meteo.com/v1/search",
  nominatimReverseApi: "https://nominatim.openstreetmap.org/reverse",
  cityCacheTtlMs: 10 * 60 * 1000,
  windCacheTtlMs: 10 * 60 * 1000,
};

export const MAJOR_CITIES = [
  { name: "北京", lat: 39.9042, lon: 116.4074 },
  { name: "天津", lat: 39.0842, lon: 117.2009 },
  { name: "青岛", lat: 36.0671, lon: 120.3826 },
  { name: "上海", lat: 31.2304, lon: 121.4737 },
  { name: "广州", lat: 23.1291, lon: 113.2644 },
  { name: "深圳", lat: 22.5431, lon: 114.0579 },
  { name: "成都", lat: 30.5728, lon: 104.0668 },
  { name: "重庆", lat: 29.563, lon: 106.5516 },
  { name: "武汉", lat: 30.5928, lon: 114.3055 },
  { name: "西安", lat: 34.3416, lon: 108.9398 },
  { name: "杭州", lat: 30.2741, lon: 120.1551 },
  { name: "南京", lat: 32.0603, lon: 118.7969 },
  { name: "哈尔滨", lat: 45.8038, lon: 126.5349 },
  { name: "沈阳", lat: 41.8057, lon: 123.4315 },
  { name: "乌鲁木齐", lat: 43.8256, lon: 87.6168 },
  { name: "拉萨", lat: 29.65, lon: 91.1 },
  { name: "台北", lat: 25.033, lon: 121.5654 },
  { name: "香港", lat: 22.3193, lon: 114.1694 },
  { name: "东京", lat: 35.6762, lon: 139.6503 },
  { name: "大阪", lat: 34.6937, lon: 135.5023 },
  { name: "首尔", lat: 37.5665, lon: 126.978 },
  { name: "曼谷", lat: 13.7563, lon: 100.5018 },
  { name: "新加坡", lat: 1.3521, lon: 103.8198 },
  { name: "新德里", lat: 28.6139, lon: 77.209 },
  { name: "迪拜", lat: 25.2048, lon: 55.2708 },
  { name: "莫斯科", lat: 55.7558, lon: 37.6173 },
  { name: "伦敦", lat: 51.5074, lon: -0.1278 },
  { name: "巴黎", lat: 48.8566, lon: 2.3522 },
  { name: "柏林", lat: 52.52, lon: 13.405 },
  { name: "罗马", lat: 41.9028, lon: 12.4964 },
  { name: "纽约", lat: 40.7128, lon: -74.006 },
  { name: "洛杉矶", lat: 34.0522, lon: -118.2437 },
  { name: "芝加哥", lat: 41.8781, lon: -87.6298 },
  { name: "多伦多", lat: 43.6532, lon: -79.3832 },
  { name: "里约", lat: -22.9068, lon: -43.1729 },
  { name: "开罗", lat: 30.0444, lon: 31.2357 },
  { name: "悉尼", lat: -33.8688, lon: 151.2093 },
  { name: "墨尔本", lat: -37.8136, lon: 144.9631 },
];

export const QUICK_CITIES = [
  { name: "北京", lat: 39.9042, lon: 116.4074 },
  { name: "上海", lat: 31.2304, lon: 121.4737 },
  { name: "天津", lat: 39.0842, lon: 117.2009 },
  { name: "青岛", lat: 36.0671, lon: 120.3826 },
  { name: "广州", lat: 23.1291, lon: 113.2644 },
  { name: "深圳", lat: 22.5431, lon: 114.0579 },
  { name: "成都", lat: 30.5728, lon: 104.0668 },
  { name: "杭州", lat: 30.2741, lon: 120.1551 },
  { name: "东京", lat: 35.6762, lon: 139.6503 },
];

export const BUILTIN_CITIES = [
  { name: "北京市", province: "北京市", city: "北京市", country: "中国", lat: 39.9042, lon: 116.4074, aliases: "beijing bj" },
  { name: "上海市", province: "上海市", city: "上海市", country: "中国", lat: 31.2304, lon: 121.4737, aliases: "shanghai sh" },
  { name: "天津市", province: "天津市", city: "天津市", country: "中国", lat: 39.0842, lon: 117.2009, aliases: "tianjin tj" },
  { name: "重庆市", province: "重庆市", city: "重庆市", country: "中国", lat: 29.563, lon: 106.5516, aliases: "chongqing cq" },
  { name: "广州", province: "广东省", city: "广州市", country: "中国", lat: 23.1291, lon: 113.2644, aliases: "guangzhou gz" },
  { name: "深圳", province: "广东省", city: "深圳市", country: "中国", lat: 22.5431, lon: 114.0579, aliases: "shenzhen sz" },
  { name: "杭州", province: "浙江省", city: "杭州市", country: "中国", lat: 30.2741, lon: 120.1551, aliases: "hangzhou hz" },
  { name: "南京", province: "江苏省", city: "南京市", country: "中国", lat: 32.0603, lon: 118.7969, aliases: "nanjing nj" },
  { name: "苏州", province: "江苏省", city: "苏州市", country: "中国", lat: 31.2989, lon: 120.5853, aliases: "suzhou" },
  { name: "成都", province: "四川省", city: "成都市", country: "中国", lat: 30.5728, lon: 104.0668, aliases: "chengdu cd" },
  { name: "武汉", province: "湖北省", city: "武汉市", country: "中国", lat: 30.5928, lon: 114.3055, aliases: "wuhan wh" },
  { name: "西安", province: "陕西省", city: "西安市", country: "中国", lat: 34.3416, lon: 108.9398, aliases: "xian xa" },
  { name: "青岛", province: "山东省", city: "青岛市", country: "中国", lat: 36.0671, lon: 120.3826, aliases: "qingdao qd" },
  { name: "济南", province: "山东省", city: "济南市", country: "中国", lat: 36.6512, lon: 117.12, aliases: "jinan jn" },
  { name: "烟台", province: "山东省", city: "烟台市", country: "中国", lat: 37.4638, lon: 121.4479, aliases: "yantai" },
  { name: "威海", province: "山东省", city: "威海市", country: "中国", lat: 37.5131, lon: 122.1204, aliases: "weihai" },
  { name: "大连", province: "辽宁省", city: "大连市", country: "中国", lat: 38.914, lon: 121.6147, aliases: "dalian dl" },
  { name: "沈阳", province: "辽宁省", city: "沈阳市", country: "中国", lat: 41.8057, lon: 123.4315, aliases: "shenyang sy" },
  { name: "哈尔滨", province: "黑龙江省", city: "哈尔滨市", country: "中国", lat: 45.8038, lon: 126.5349, aliases: "harbin hrb" },
  { name: "长春", province: "吉林省", city: "长春市", country: "中国", lat: 43.8171, lon: 125.3235, aliases: "changchun cc" },
  { name: "厦门", province: "福建省", city: "厦门市", country: "中国", lat: 24.4798, lon: 118.0894, aliases: "xiamen xm" },
  { name: "福州", province: "福建省", city: "福州市", country: "中国", lat: 26.0745, lon: 119.2965, aliases: "fuzhou fz" },
  { name: "泉州", province: "福建省", city: "泉州市", country: "中国", lat: 24.8741, lon: 118.6757, aliases: "quanzhou" },
  { name: "长沙", province: "湖南省", city: "长沙市", country: "中国", lat: 28.2282, lon: 112.9388, aliases: "changsha cs" },
  { name: "郑州", province: "河南省", city: "郑州市", country: "中国", lat: 34.7466, lon: 113.6253, aliases: "zhengzhou zz" },
  { name: "洛阳", province: "河南省", city: "洛阳市", country: "中国", lat: 34.6197, lon: 112.454, aliases: "luoyang" },
  { name: "合肥", province: "安徽省", city: "合肥市", country: "中国", lat: 31.8206, lon: 117.2272, aliases: "hefei hf" },
  { name: "南昌", province: "江西省", city: "南昌市", country: "中国", lat: 28.6829, lon: 115.8582, aliases: "nanchang nc" },
  { name: "石家庄", province: "河北省", city: "石家庄市", country: "中国", lat: 38.0428, lon: 114.5149, aliases: "shijiazhuang sjz" },
  { name: "太原", province: "山西省", city: "太原市", country: "中国", lat: 37.8706, lon: 112.5489, aliases: "taiyuan ty" },
  { name: "呼和浩特", province: "内蒙古自治区", city: "呼和浩特市", country: "中国", lat: 40.8414, lon: 111.7519, aliases: "hohhot hhht" },
  { name: "南宁", province: "广西壮族自治区", city: "南宁市", country: "中国", lat: 22.817, lon: 108.3665, aliases: "nanning nn" },
  { name: "桂林", province: "广西壮族自治区", city: "桂林市", country: "中国", lat: 25.2736, lon: 110.29, aliases: "guilin" },
  { name: "海口", province: "海南省", city: "海口市", country: "中国", lat: 20.044, lon: 110.1983, aliases: "haikou hk" },
  { name: "三亚", province: "海南省", city: "三亚市", country: "中国", lat: 18.2528, lon: 109.512, aliases: "sanya" },
  { name: "昆明", province: "云南省", city: "昆明市", country: "中国", lat: 24.8801, lon: 102.8329, aliases: "kunming km" },
  { name: "大理", province: "云南省", city: "大理白族自治州", country: "中国", lat: 25.6065, lon: 100.2676, aliases: "dali" },
  { name: "丽江", province: "云南省", city: "丽江市", country: "中国", lat: 26.855, lon: 100.2278, aliases: "lijiang" },
  { name: "贵阳", province: "贵州省", city: "贵阳市", country: "中国", lat: 26.647, lon: 106.6302, aliases: "guiyang gy" },
  { name: "兰州", province: "甘肃省", city: "兰州市", country: "中国", lat: 36.0611, lon: 103.8343, aliases: "lanzhou lz" },
  { name: "银川", province: "宁夏回族自治区", city: "银川市", country: "中国", lat: 38.4872, lon: 106.2309, aliases: "yinchuan yc" },
  { name: "西宁", province: "青海省", city: "西宁市", country: "中国", lat: 36.6171, lon: 101.7782, aliases: "xining xn" },
  { name: "乌鲁木齐", province: "新疆维吾尔自治区", city: "乌鲁木齐市", country: "中国", lat: 43.8256, lon: 87.6168, aliases: "urumqi wlmq" },
  { name: "拉萨", province: "西藏自治区", city: "拉萨市", country: "中国", lat: 29.65, lon: 91.1, aliases: "lhasa ls" },
  { name: "宁波", province: "浙江省", city: "宁波市", country: "中国", lat: 29.8683, lon: 121.544, aliases: "ningbo nb" },
  { name: "温州", province: "浙江省", city: "温州市", country: "中国", lat: 27.9943, lon: 120.6994, aliases: "wenzhou wz" },
  { name: "绍兴", province: "浙江省", city: "绍兴市", country: "中国", lat: 30.0303, lon: 120.5802, aliases: "shaoxing" },
  { name: "嘉兴", province: "浙江省", city: "嘉兴市", country: "中国", lat: 30.7468, lon: 120.7555, aliases: "jiaxing" },
  { name: "金华", province: "浙江省", city: "金华市", country: "中国", lat: 29.0789, lon: 119.6474, aliases: "jinhua" },
  { name: "无锡", province: "江苏省", city: "无锡市", country: "中国", lat: 31.4912, lon: 120.3119, aliases: "wuxi wx" },
  { name: "常州", province: "江苏省", city: "常州市", country: "中国", lat: 31.8112, lon: 119.9741, aliases: "changzhou" },
  { name: "徐州", province: "江苏省", city: "徐州市", country: "中国", lat: 34.2058, lon: 117.2841, aliases: "xuzhou" },
  { name: "扬州", province: "江苏省", city: "扬州市", country: "中国", lat: 32.3942, lon: 119.4129, aliases: "yangzhou" },
  { name: "南通", province: "江苏省", city: "南通市", country: "中国", lat: 31.9802, lon: 120.8943, aliases: "nantong" },
  { name: "佛山", province: "广东省", city: "佛山市", country: "中国", lat: 23.0215, lon: 113.1214, aliases: "foshan" },
  { name: "东莞", province: "广东省", city: "东莞市", country: "中国", lat: 23.0207, lon: 113.7518, aliases: "dongguan" },
  { name: "珠海", province: "广东省", city: "珠海市", country: "中国", lat: 22.2707, lon: 113.5767, aliases: "zhuhai" },
  { name: "香港", province: "香港特别行政区", city: "香港", country: "中国", lat: 22.3193, lon: 114.1694, aliases: "hongkong hk" },
  { name: "澳门", province: "澳门特别行政区", city: "澳门", country: "中国", lat: 22.1987, lon: 113.5439, aliases: "macau mo" },
  { name: "台北", province: "台湾省", city: "台北市", country: "中国", lat: 25.033, lon: 121.5654, aliases: "taipei tb" },
  { name: "高雄", province: "台湾省", city: "高雄市", country: "中国", lat: 22.6273, lon: 120.3014, aliases: "kaohsiung" },
  { name: "东京", province: "东京都", city: "东京", country: "日本", lat: 35.6762, lon: 139.6503, aliases: "tokyo" },
  { name: "大阪", province: "大阪府", city: "大阪", country: "日本", lat: 34.6937, lon: 135.5023, aliases: "osaka" },
  { name: "首尔", province: "首尔", city: "首尔", country: "韩国", lat: 37.5665, lon: 126.978, aliases: "seoul" },
  { name: "曼谷", province: "曼谷", city: "曼谷", country: "泰国", lat: 13.7563, lon: 100.5018, aliases: "bangkok" },
  { name: "新加坡", province: "新加坡", city: "新加坡", country: "新加坡", lat: 1.3521, lon: 103.8198, aliases: "singapore sg" },
  { name: "新德里", province: "德里", city: "新德里", country: "印度", lat: 28.6139, lon: 77.209, aliases: "new delhi" },
  { name: "迪拜", province: "迪拜", city: "迪拜", country: "阿联酋", lat: 25.2048, lon: 55.2708, aliases: "dubai" },
  { name: "莫斯科", province: "莫斯科", city: "莫斯科", country: "俄罗斯", lat: 55.7558, lon: 37.6173, aliases: "moscow" },
  { name: "伦敦", province: "大伦敦", city: "伦敦", country: "英国", lat: 51.5074, lon: -0.1278, aliases: "london" },
  { name: "巴黎", province: "法兰西岛", city: "巴黎", country: "法国", lat: 48.8566, lon: 2.3522, aliases: "paris" },
  { name: "柏林", province: "柏林", city: "柏林", country: "德国", lat: 52.52, lon: 13.405, aliases: "berlin" },
  { name: "罗马", province: "拉齐奥", city: "罗马", country: "意大利", lat: 41.9028, lon: 12.4964, aliases: "rome" },
  { name: "纽约", province: "纽约州", city: "纽约", country: "美国", lat: 40.7128, lon: -74.006, aliases: "new york nyc" },
  { name: "洛杉矶", province: "加利福尼亚", city: "洛杉矶", country: "美国", lat: 34.0522, lon: -118.2437, aliases: "los angeles la" },
  { name: "芝加哥", province: "伊利诺伊", city: "芝加哥", country: "美国", lat: 41.8781, lon: -87.6298, aliases: "chicago" },
  { name: "多伦多", province: "安大略", city: "多伦多", country: "加拿大", lat: 43.6532, lon: -79.3832, aliases: "toronto" },
  { name: "里约", province: "里约热内卢", city: "里约", country: "巴西", lat: -22.9068, lon: -43.1729, aliases: "rio" },
  { name: "开罗", province: "开罗", city: "开罗", country: "埃及", lat: 30.0444, lon: 31.2357, aliases: "cairo" },
  { name: "悉尼", province: "新南威尔士", city: "悉尼", country: "澳大利亚", lat: -33.8688, lon: 151.2093, aliases: "sydney" },
  { name: "墨尔本", province: "维多利亚", city: "墨尔本", country: "澳大利亚", lat: -37.8136, lon: 144.9631, aliases: "melbourne" },
];

export const MAP_TILE_CONFIGS = {
  amap: {
    url: "https://webrd0{s}.is.autonavi.com/appmaptile?lang=zh_cn&size=1&scale=1&style=8&x={x}&y={y}&z={z}",
    options: {
      subdomains: ["1", "2", "3", "4"],
      attribution: "&copy; 高德地图",
      tileSize: 512,
      zoomOffset: -1,
      maxNativeZoom: 18,
    },
  },
  esri: {
    url: "https://server.arcgisonline.com/ArcGIS/rest/services/World_Street_Map/MapServer/tile/{z}/{y}/{x}",
    options: {
      attribution: "&copy; Esri",
      tileSize: 512,
      zoomOffset: -1,
      maxNativeZoom: 15,
    },
  },
  osm: {
    url: "https://tile.openstreetmap.org/{z}/{x}/{y}.png",
    options: {
      attribution: "&copy; OpenStreetMap",
      tileSize: 512,
      zoomOffset: -1,
      maxNativeZoom: 16,
    },
  },
};

export function normalizeCityToken(s) {
  return (s || "").trim().replace(/[省市区县]$/, "");
}

export function findBuiltinChinaCity(lat, lon, knownName = "") {
  const chinaCities = BUILTIN_CITIES.filter((c) => c.country === "中国");
  if (knownName) {
    const rawFirst = knownName.split(" · ")[0].trim();
    const normFirst = normalizeCityToken(rawFirst);
    const byName = chinaCities.find(
      (c) =>
        normalizeCityToken(c.name) === normFirst ||
        normalizeCityToken(c.city) === normFirst ||
        c.name === rawFirst
    );
    if (byName) return byName;
  }
  if (lat >= 18 && lat <= 54 && lon >= 73 && lon <= 136) {
    let best = null;
    let bestDist = Infinity;
    for (const c of chinaCities) {
      const dist = Math.hypot(lat - c.lat, lon - c.lon);
      if (dist < bestDist) {
        bestDist = dist;
        best = c;
      }
    }
    if (best && bestDist <= 2.5) return best;
  }
  return null;
}

export function findNearestBuiltinCity(lat, lon, maxDeg = 1.2) {
  let best = null;
  let bestDist = Infinity;
  for (const c of BUILTIN_CITIES) {
    const dist = Math.hypot(lat - c.lat, lon - c.lon);
    if (dist < bestDist) {
      bestDist = dist;
      best = c;
    }
  }
  if (!best || bestDist > maxDeg) return null;
  return best.country && best.country !== "中国"
    ? `${best.name} · ${best.country}`
    : best.name;
}

export function searchBuiltinCities(query) {
  const q = (query || "").trim().toLowerCase();
  if (!q) return [];
  const qNorm = normalizeCityToken(q);
  return BUILTIN_CITIES.filter((c) => {
    const hay = `${c.name} ${c.city} ${c.province} ${c.country} ${c.aliases || ""}`.toLowerCase();
    return hay.includes(q) || (qNorm && hay.includes(qNorm));
  })
    .slice(0, 8)
    .map((c) => ({
      name: c.name,
      admin1: c.province,
      country: c.country,
      latitude: c.lat,
      longitude: c.lon,
      qqProvince: c.province,
      qqCity: c.city,
    }));
}
