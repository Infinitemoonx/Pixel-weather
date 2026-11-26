package com.pixel.meteo.data.city

import com.pixel.meteo.domain.model.CityLocation
import com.pixel.meteo.domain.model.CitySearchResult
import com.pixel.meteo.domain.model.MapTileSource
import kotlin.math.hypot

data class BuiltinCityEntry(
    val name: String,
    val province: String,
    val city: String,
    val country: String,
    val lat: Double,
    val lon: Double,
    val aliases: String = ""
)

data class MapTileConfig(
    val urlTemplate: String,
    val subdomains: List<String>,
    val attribution: String,
    val tileSize: Int,
    val zoomOffset: Int,
    val maxNativeZoom: Int
)

object BuiltinCities {
    const val FORECAST_API = "https://api.open-meteo.com/v1/forecast"
    const val AIR_QUALITY_API = "https://air-quality-api.open-meteo.com/v1/air-quality"
    const val GEOCODING_API = "https://geocoding-api.open-meteo.com/v1/search"
    const val NOMINATIM_REVERSE_API = "https://nominatim.openstreetmap.org/reverse"

    const val WIND_GRID_COLS = 5
    const val WIND_GRID_ROWS = 4
    const val CITY_CACHE_TTL_MS = 10 * 60 * 1000L
    const val WIND_CACHE_TTL_MS = 10 * 60 * 1000L

    val DEFAULT_HOME_CITY = CityLocation(name = "北京市", lat = 39.9042, lon = 116.4074)
    val DEFAULT_MAP_CITY = CityLocation(name = "北京市", lat = 39.9042, lon = 116.4074, zoom = 5)

    val MAJOR_CITIES: List<CityLocation> = listOf(
        CityLocation("北京", 39.9042, 116.4074),
        CityLocation("天津", 39.0842, 117.2009),
        CityLocation("青岛", 36.0671, 120.3826),
        CityLocation("上海", 31.2304, 121.4737),
        CityLocation("广州", 23.1291, 113.2644),
        CityLocation("深圳", 22.5431, 114.0579),
        CityLocation("成都", 30.5728, 104.0668),
        CityLocation("重庆", 29.563, 106.5516),
        CityLocation("武汉", 30.5928, 114.3055),
        CityLocation("西安", 34.3416, 108.9398),
        CityLocation("杭州", 30.2741, 120.1551),
        CityLocation("南京", 32.0603, 118.7969),
        CityLocation("哈尔滨", 45.8038, 126.5349),
        CityLocation("沈阳", 41.8057, 123.4315),
        CityLocation("乌鲁木齐", 43.8256, 87.6168),
        CityLocation("拉萨", 29.65, 91.1),
        CityLocation("台北", 25.033, 121.5654),
        CityLocation("香港", 22.3193, 114.1694),
        CityLocation("东京", 35.6762, 139.6503),
        CityLocation("大阪", 34.6937, 135.5023),
        CityLocation("首尔", 37.5665, 126.978),
        CityLocation("曼谷", 13.7563, 100.5018),
        CityLocation("新加坡", 1.3521, 103.8198),
        CityLocation("新德里", 28.6139, 77.209),
        CityLocation("迪拜", 25.2048, 55.2708),
        CityLocation("莫斯科", 55.7558, 37.6173),
        CityLocation("伦敦", 51.5074, -0.1278),
        CityLocation("巴黎", 48.8566, 2.3522),
        CityLocation("柏林", 52.52, 13.405),
        CityLocation("罗马", 41.9028, 12.4964),
        CityLocation("纽约", 40.7128, -74.006),
        CityLocation("洛杉矶", 34.0522, -118.2437),
        CityLocation("芝加哥", 41.8781, -87.6298),
        CityLocation("多伦多", 43.6532, -79.3832),
        CityLocation("里约", -22.9068, -43.1729),
        CityLocation("开罗", 30.0444, 31.2357),
        CityLocation("悉尼", -33.8688, 151.2093),
        CityLocation("墨尔本", -37.8136, 144.9631)
    )

    val QUICK_CITIES: List<CityLocation> = listOf(
        CityLocation("北京", 39.9042, 116.4074),
        CityLocation("上海", 31.2304, 121.4737),
        CityLocation("天津", 39.0842, 117.2009),
        CityLocation("青岛", 36.0671, 120.3826),
        CityLocation("广州", 23.1291, 113.2644),
        CityLocation("深圳", 22.5431, 114.0579),
        CityLocation("成都", 30.5728, 104.0668),
        CityLocation("杭州", 30.2741, 120.1551),
        CityLocation("东京", 35.6762, 139.6503)
    )

    val BUILTIN_CITIES: List<BuiltinCityEntry> = listOf(
        BuiltinCityEntry("北京市", "北京市", "北京市", "中国", 39.9042, 116.4074, "beijing bj"),
        BuiltinCityEntry("上海市", "上海市", "上海市", "中国", 31.2304, 121.4737, "shanghai sh"),
        BuiltinCityEntry("天津市", "天津市", "天津市", "中国", 39.0842, 117.2009, "tianjin tj"),
        BuiltinCityEntry("重庆市", "重庆市", "重庆市", "中国", 29.563, 106.5516, "chongqing cq"),
        BuiltinCityEntry("广州", "广东省", "广州市", "中国", 23.1291, 113.2644, "guangzhou gz"),
        BuiltinCityEntry("深圳", "广东省", "深圳市", "中国", 22.5431, 114.0579, "shenzhen sz"),
        BuiltinCityEntry("杭州", "浙江省", "杭州市", "中国", 30.2741, 120.1551, "hangzhou hz"),
        BuiltinCityEntry("南京", "江苏省", "南京市", "中国", 32.0603, 118.7969, "nanjing nj"),
        BuiltinCityEntry("苏州", "江苏省", "苏州市", "中国", 31.2989, 120.5853, "suzhou"),
        BuiltinCityEntry("成都", "四川省", "成都市", "中国", 30.5728, 104.0668, "chengdu cd"),
        BuiltinCityEntry("武汉", "湖北省", "武汉市", "中国", 30.5928, 114.3055, "wuhan wh"),
        BuiltinCityEntry("西安", "陕西省", "西安市", "中国", 34.3416, 108.9398, "xian xa"),
        BuiltinCityEntry("青岛", "山东省", "青岛市", "中国", 36.0671, 120.3826, "qingdao qd"),
        BuiltinCityEntry("济南", "山东省", "济南市", "中国", 36.6512, 117.12, "jinan jn"),
        BuiltinCityEntry("烟台", "山东省", "烟台市", "中国", 37.4638, 121.4479, "yantai"),
        BuiltinCityEntry("威海", "山东省", "威海市", "中国", 37.5131, 122.1204, "weihai"),
        BuiltinCityEntry("大连", "辽宁省", "大连市", "中国", 38.914, 121.6147, "dalian dl"),
        BuiltinCityEntry("沈阳", "辽宁省", "沈阳市", "中国", 41.8057, 123.4315, "shenyang sy"),
        BuiltinCityEntry("哈尔滨", "黑龙江省", "哈尔滨市", "中国", 45.8038, 126.5349, "harbin hrb"),
        BuiltinCityEntry("长春", "吉林省", "长春市", "中国", 43.8171, 125.3235, "changchun cc"),
        BuiltinCityEntry("厦门", "福建省", "厦门市", "中国", 24.4798, 118.0894, "xiamen xm"),
        BuiltinCityEntry("福州", "福建省", "福州市", "中国", 26.0745, 119.2965, "fuzhou fz"),
        BuiltinCityEntry("泉州", "福建省", "泉州市", "中国", 24.8741, 118.6757, "quanzhou"),
        BuiltinCityEntry("长沙", "湖南省", "长沙市", "中国", 28.2282, 112.9388, "changsha cs"),
        BuiltinCityEntry("郑州", "河南省", "郑州市", "中国", 34.7466, 113.6253, "zhengzhou zz"),
        BuiltinCityEntry("洛阳", "河南省", "洛阳市", "中国", 34.6197, 112.454, "luoyang"),
        BuiltinCityEntry("合肥", "安徽省", "合肥市", "中国", 31.8206, 117.2272, "hefei hf"),
        BuiltinCityEntry("南昌", "江西省", "南昌市", "中国", 28.6829, 115.8582, "nanchang nc"),
        BuiltinCityEntry("石家庄", "河北省", "石家庄市", "中国", 38.0428, 114.5149, "shijiazhuang sjz"),
        BuiltinCityEntry("太原", "山西省", "太原市", "中国", 37.8706, 112.5489, "taiyuan ty"),
        BuiltinCityEntry("呼和浩特", "内蒙古自治区", "呼和浩特市", "中国", 40.8414, 111.7519, "hohhot hhht"),
        BuiltinCityEntry("南宁", "广西壮族自治区", "南宁市", "中国", 22.817, 108.3665, "nanning nn"),
        BuiltinCityEntry("桂林", "广西壮族自治区", "桂林市", "中国", 25.2736, 110.29, "guilin"),
        BuiltinCityEntry("海口", "海南省", "海口市", "中国", 20.044, 110.1983, "haikou hk"),
        BuiltinCityEntry("三亚", "海南省", "三亚市", "中国", 18.2528, 109.512, "sanya"),
        BuiltinCityEntry("昆明", "云南省", "昆明市", "中国", 24.8801, 102.8329, "kunming km"),
        BuiltinCityEntry("大理", "云南省", "大理白族自治州", "中国", 25.6065, 100.2676, "dali"),
        BuiltinCityEntry("丽江", "云南省", "丽江市", "中国", 26.855, 100.2278, "lijiang"),
        BuiltinCityEntry("贵阳", "贵州省", "贵阳市", "中国", 26.647, 106.6302, "guiyang gy"),
        BuiltinCityEntry("兰州", "甘肃省", "兰州市", "中国", 36.0611, 103.8343, "lanzhou lz"),
        BuiltinCityEntry("银川", "宁夏回族自治区", "银川市", "中国", 38.4872, 106.2309, "yinchuan yc"),
        BuiltinCityEntry("西宁", "青海省", "西宁市", "中国", 36.6171, 101.7782, "xining xn"),
        BuiltinCityEntry("乌鲁木齐", "新疆维吾尔自治区", "乌鲁木齐市", "中国", 43.8256, 87.6168, "urumqi wlmq"),
        BuiltinCityEntry("拉萨", "西藏自治区", "拉萨市", "中国", 29.65, 91.1, "lhasa ls"),
        BuiltinCityEntry("宁波", "浙江省", "宁波市", "中国", 29.8683, 121.544, "ningbo nb"),
        BuiltinCityEntry("温州", "浙江省", "温州市", "中国", 27.9943, 120.6994, "wenzhou wz"),
        BuiltinCityEntry("绍兴", "浙江省", "绍兴市", "中国", 30.0303, 120.5802, "shaoxing"),
        BuiltinCityEntry("嘉兴", "浙江省", "嘉兴市", "中国", 30.7468, 120.7555, "jiaxing"),
        BuiltinCityEntry("金华", "浙江省", "金华市", "中国", 29.0789, 119.6474, "jinhua"),
        BuiltinCityEntry("无锡", "江苏省", "无锡市", "中国", 31.4912, 120.3119, "wuxi wx"),
        BuiltinCityEntry("常州", "江苏省", "常州市", "中国", 31.8112, 119.9741, "changzhou"),
        BuiltinCityEntry("徐州", "江苏省", "徐州市", "中国", 34.2058, 117.2841, "xuzhou"),
        BuiltinCityEntry("扬州", "江苏省", "扬州市", "中国", 32.3942, 119.4129, "yangzhou"),
        BuiltinCityEntry("南通", "江苏省", "南通市", "中国", 31.9802, 120.8943, "nantong"),
        BuiltinCityEntry("佛山", "广东省", "佛山市", "中国", 23.0215, 113.1214, "foshan"),
        BuiltinCityEntry("东莞", "广东省", "东莞市", "中国", 23.0207, 113.7518, "dongguan"),
        BuiltinCityEntry("珠海", "广东省", "珠海市", "中国", 22.2707, 113.5767, "zhuhai"),
        BuiltinCityEntry("香港", "香港特别行政区", "香港", "中国", 22.3193, 114.1694, "hongkong hk"),
        BuiltinCityEntry("澳门", "澳门特别行政区", "澳门", "中国", 22.1987, 113.5439, "macau mo"),
        BuiltinCityEntry("台北", "台湾省", "台北市", "中国", 25.033, 121.5654, "taipei tb"),
        BuiltinCityEntry("高雄", "台湾省", "高雄市", "中国", 22.6273, 120.3014, "kaohsiung"),
        BuiltinCityEntry("东京", "东京都", "东京", "日本", 35.6762, 139.6503, "tokyo"),
        BuiltinCityEntry("大阪", "大阪府", "大阪", "日本", 34.6937, 135.5023, "osaka"),
        BuiltinCityEntry("首尔", "首尔", "首尔", "韩国", 37.5665, 126.978, "seoul"),
        BuiltinCityEntry("曼谷", "曼谷", "曼谷", "泰国", 13.7563, 100.5018, "bangkok"),
        BuiltinCityEntry("新加坡", "新加坡", "新加坡", "新加坡", 1.3521, 103.8198, "singapore sg"),
        BuiltinCityEntry("新德里", "德里", "新德里", "印度", 28.6139, 77.209, "new delhi"),
        BuiltinCityEntry("迪拜", "迪拜", "迪拜", "阿联酋", 25.2048, 55.2708, "dubai"),
        BuiltinCityEntry("莫斯科", "莫斯科", "莫斯科", "俄罗斯", 55.7558, 37.6173, "moscow"),
        BuiltinCityEntry("伦敦", "大伦敦", "伦敦", "英国", 51.5074, -0.1278, "london"),
        BuiltinCityEntry("巴黎", "法兰西岛", "巴黎", "法国", 48.8566, 2.3522, "paris"),
        BuiltinCityEntry("柏林", "柏林", "柏林", "德国", 52.52, 13.405, "berlin"),
        BuiltinCityEntry("罗马", "拉齐奥", "罗马", "意大利", 41.9028, 12.4964, "rome"),
        BuiltinCityEntry("纽约", "纽约州", "纽约", "美国", 40.7128, -74.006, "new york nyc"),
        BuiltinCityEntry("洛杉矶", "加利福尼亚", "洛杉矶", "美国", 34.0522, -118.2437, "los angeles la"),
        BuiltinCityEntry("芝加哥", "伊利诺伊", "芝加哥", "美国", 41.8781, -87.6298, "chicago"),
        BuiltinCityEntry("多伦多", "安大略", "多伦多", "加拿大", 43.6532, -79.3832, "toronto"),
        BuiltinCityEntry("里约", "里约热内卢", "里约", "巴西", -22.9068, -43.1729, "rio"),
        BuiltinCityEntry("开罗", "开罗", "开罗", "埃及", 30.0444, 31.2357, "cairo"),
        BuiltinCityEntry("悉尼", "新南威尔士", "悉尼", "澳大利亚", -33.8688, 151.2093, "sydney"),
        BuiltinCityEntry("墨尔本", "维多利亚", "墨尔本", "澳大利亚", -37.8136, 144.9631, "melbourne")
    )

    val MAP_TILE_CONFIGS: Map<MapTileSource, MapTileConfig> = mapOf(
        MapTileSource.AMAP to MapTileConfig(
            urlTemplate = "https://webrd0{s}.is.autonavi.com/appmaptile?lang=zh_cn&size=1&scale=1&style=8&x={x}&y={y}&z={z}",
            subdomains = listOf("1", "2", "3", "4"),
            attribution = "© 高德地图",
            tileSize = 512,
            zoomOffset = -1,
            maxNativeZoom = 18
        ),
        MapTileSource.ESRI to MapTileConfig(
            urlTemplate = "https://server.arcgisonline.com/ArcGIS/rest/services/World_Street_Map/MapServer/tile/{z}/{y}/{x}",
            subdomains = emptyList(),
            attribution = "© Esri",
            tileSize = 512,
            zoomOffset = -1,
            maxNativeZoom = 15
        ),
        MapTileSource.OSM to MapTileConfig(
            urlTemplate = "https://tile.openstreetmap.org/{z}/{x}/{y}.png",
            subdomains = emptyList(),
            attribution = "© OpenStreetMap",
            tileSize = 512,
            zoomOffset = -1,
            maxNativeZoom = 16
        )
    )

    private val SUFFIX_REGEX = Regex("[省市区县]$")

    fun normalizeCityToken(s: String?): String =
        s.orEmpty().trim().replace(SUFFIX_REGEX, "")

    fun findBuiltinChinaCityByName(knownName: String): BuiltinCityEntry? {
        if (knownName.isBlank()) return null
        val chinaCities = BUILTIN_CITIES.filter { it.country == "中国" }
        val rawFirst = knownName.split(" · ")[0].trim()
        val normFirst = normalizeCityToken(rawFirst)
        return chinaCities.firstOrNull { c ->
            normalizeCityToken(c.name) == normFirst ||
                normalizeCityToken(c.city) == normFirst ||
                c.name == rawFirst
        }
    }

    fun findBuiltinChinaCity(lat: Double, lon: Double, knownName: String = ""): BuiltinCityEntry? {
        findBuiltinChinaCityByName(knownName)?.let { return it }
        val chinaCities = BUILTIN_CITIES.filter { it.country == "中国" }
        if (lat in 18.0..54.0 && lon in 73.0..136.0) {
            var best: BuiltinCityEntry? = null
            var bestDist = Double.POSITIVE_INFINITY
            for (c in chinaCities) {
                val dist = hypot(lat - c.lat, lon - c.lon)
                if (dist < bestDist) {
                    bestDist = dist
                    best = c
                }
            }
            if (best != null && bestDist <= 2.5) return best
        }
        return null
    }

    fun findNearestBuiltinCity(lat: Double, lon: Double, maxDeg: Double = 1.2): String? {
        var best: BuiltinCityEntry? = null
        var bestDist = Double.POSITIVE_INFINITY
        for (c in BUILTIN_CITIES) {
            val dist = hypot(lat - c.lat, lon - c.lon)
            if (dist < bestDist) {
                bestDist = dist
                best = c
            }
        }
        if (best == null || bestDist > maxDeg) return null
        return if (best.country.isNotEmpty() && best.country != "中国") {
            "${best.name} · ${best.country}"
        } else {
            best.name
        }
    }

    fun searchBuiltinCities(query: String?): List<CitySearchResult> {
        val q = query.orEmpty().trim().lowercase()
        if (q.isEmpty()) return emptyList()
        val qNorm = normalizeCityToken(q)
        return BUILTIN_CITIES.asSequence()
            .filter { c ->
                val hay = "${c.name} ${c.city} ${c.province} ${c.country} ${c.aliases}".lowercase()
                q in hay || (qNorm.isNotEmpty() && qNorm in hay)
            }
            .take(8)
            .map { c ->
                CitySearchResult(
                    name = c.name,
                    admin1 = c.province,
                    country = c.country,
                    latitude = c.lat,
                    longitude = c.lon,
                    qqProvince = c.province,
                    qqCity = c.city
                )
            }
            .toList()
    }
}
