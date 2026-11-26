package com.pixel.meteo.domain.calc

import com.pixel.meteo.domain.model.AqiMeta
import com.pixel.meteo.domain.model.BuffKind
import com.pixel.meteo.domain.model.DailyForecastItem
import com.pixel.meteo.domain.model.HourlySlice
import com.pixel.meteo.domain.model.LightPhase
import com.pixel.meteo.domain.model.LightPhaseMeta
import com.pixel.meteo.domain.model.MoonPhaseInfo
import com.pixel.meteo.domain.model.PrecipKind
import com.pixel.meteo.domain.model.RpgBuff
import com.pixel.meteo.domain.model.SliceLighting
import com.pixel.meteo.domain.model.SolarAltitudeInfo
import com.pixel.meteo.domain.model.SubsolarPoint
import com.pixel.meteo.domain.model.SunriseSunset
import com.pixel.meteo.domain.model.UvMeta
import com.pixel.meteo.domain.model.WeatherExtras
import com.pixel.meteo.domain.model.WeatherMeta
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneOffset
import java.util.Locale
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

object WeatherUtils {
    const val DEG2RAD: Double = PI / 180.0
    const val RAD2DEG: Double = 180.0 / PI

    private val WIND_DIRS = arrayOf(
        "北风", "东北偏北", "东北风", "东北偏东",
        "东风", "东南偏东", "东南风", "东南偏南",
        "南风", "西南偏南", "西南风", "西南偏西",
        "西风", "西北偏西", "西北风", "西北偏北"
    )

    private val BEAUFORT_THRESHOLDS = intArrayOf(1, 5, 11, 19, 28, 38, 49, 61, 74, 88, 102, 117)
    private val QQ_KMH_BY_BEAUFORT = doubleArrayOf(1.0, 4.0, 9.0, 15.0, 24.0, 33.0, 44.0, 55.0, 68.0, 81.0, 95.0, 110.0, 125.0)
    private val WEEK_NAMES_SHORT = arrayOf("周日", "周一", "周二", "周三", "周四", "周五", "周六")

    fun getWeatherMeta(code: Int, isDay: Int = 1): WeatherMeta = when {
        code == 0 -> WeatherMeta(
            label = if (isDay != 0) "晴朗" else "晴夜",
            icon = if (isDay != 0) "clear-day" else "clear-night",
            precipKind = PrecipKind.NONE
        )
        code == 1 || code == 2 -> WeatherMeta(
            label = if (isDay != 0) "少云转多云" else "夜间少云",
            icon = if (isDay != 0) "partly-cloudy" else "partly-cloudy-night",
            precipKind = PrecipKind.NONE
        )
        code == 3 -> WeatherMeta("阴天", "cloudy", PrecipKind.NONE)
        code == 45 || code == 48 -> WeatherMeta("雾 / 冻雾", "fog", PrecipKind.NONE)
        code in 51..57 -> WeatherMeta("毛毛雨", "drizzle", PrecipKind.DRIZZLE)
        code in 61..67 || code in 80..82 -> WeatherMeta(
            label = if (code == 65 || code == 82) "强降雨" else "降雨",
            icon = "rain",
            precipKind = PrecipKind.RAIN
        )
        code in 71..77 || code == 85 || code == 86 -> WeatherMeta("降雪", "snow", PrecipKind.SNOW)
        code in 95..99 -> WeatherMeta("雷暴", "thunderstorm", PrecipKind.THUNDER)
        else -> WeatherMeta("多云", "cloudy", PrecipKind.NONE)
    }

    fun formatCoords(lat: Double, lon: Double): String {
        val latStr = String.format(Locale.US, "%.2f°%s", abs(lat), if (lat >= 0) "N" else "S")
        val lonStr = String.format(Locale.US, "%.2f°%s", abs(lon), if (lon >= 0) "E" else "W")
        return "$latStr, $lonStr"
    }

    fun getWindDirectionText(deg: Double): String {
        val norm = ((deg % 360.0) + 360.0) % 360.0
        val idx = (norm / 22.5).roundToInt() % 16
        return WIND_DIRS[idx]
    }

    fun getWindBeaufortLevel(kmh: Double): Int {
        for (i in BEAUFORT_THRESHOLDS.indices) {
            if (kmh <= BEAUFORT_THRESHOLDS[i]) return i
        }
        return 12
    }

    fun getTempColorInt(tempC: Double): Int = when {
        tempC <= 0.0 -> 0xFF5EC2B7.toInt()
        tempC <= 14.0 -> 0xFF84D97C.toInt()
        tempC <= 26.0 -> 0xFFF2C14E.toInt()
        else -> 0xFFE06C65.toInt()
    }

    fun getWindColorInt(kmh: Double, isDaylight: Boolean = false): Int = if (isDaylight) {
        when {
            kmh < 12.0 -> 0xFF0F7A72.toInt()
            kmh < 28.0 -> 0xFF2F8F46.toInt()
            kmh < 48.0 -> 0xFFD4821C.toInt()
            else -> 0xFFC94038.toInt()
        }
    } else {
        when {
            kmh < 12.0 -> 0xFF5EC2B7.toInt()
            kmh < 28.0 -> 0xFF84D97C.toInt()
            kmh < 48.0 -> 0xFFF2C14E.toInt()
            else -> 0xFFE06C65.toInt()
        }
    }

    fun windToUV(speedKmh: Double, dirDeg: Double): Pair<Double, Double> {
        val rad = dirDeg * DEG2RAD
        return (-speedKmh * sin(rad)) to (-speedKmh * cos(rad))
    }

    fun wrapLon180(lon: Double): Double = ((((lon + 180.0) % 360.0) + 360.0) % 360.0) - 180.0

    fun parseLocalIsoToUtcMs(isoLocal: String?, utcOffsetSeconds: Int = 0): Long {
        if (isoLocal.isNullOrBlank() || isoLocal.length < 16) return System.currentTimeMillis()
        return try {
            val ldt = LocalDateTime.parse(isoLocal.substring(0, 16))
            ldt.toInstant(ZoneOffset.UTC).toEpochMilli() - utcOffsetSeconds * 1000L
        } catch (_: Exception) {
            System.currentTimeMillis()
        }
    }

    fun getSubsolarPoint(utcMs: Long): SubsolarPoint {
        val zdt = Instant.ofEpochMilli(utcMs).atZone(ZoneOffset.UTC)
        val dayOfYear = zdt.dayOfYear
        val utcHours = zdt.hour + zdt.minute / 60.0 + zdt.second / 3600.0
        val declRad = -23.44 * DEG2RAD * cos((2.0 * PI / 365.0) * (dayOfYear + 10))
        val bRad = (2.0 * PI / 365.0) * (dayOfYear - 81)
        val eotMin = 9.87 * sin(2.0 * bRad) - 7.53 * cos(bRad) - 1.5 * sin(bRad)
        val subLonDeg = (((12.0 - utcHours - eotMin / 60.0) * 15.0 + 540.0) % 360.0) - 180.0
        return SubsolarPoint(
            declRad = declRad,
            sinDecl = sin(declRad),
            cosDecl = cos(declRad),
            subLonDeg = subLonDeg,
            subLonRad = subLonDeg * DEG2RAD
        )
    }

    fun getSolarAltitudeInfo(latDeg: Double, lonDeg: Double, subsolar: SubsolarPoint): SolarAltitudeInfo {
        val latRad = latDeg * DEG2RAD
        val lonRad = lonDeg * DEG2RAD
        val dLon = lonRad - subsolar.subLonRad
        val sinAlt = (sin(latRad) * subsolar.sinDecl + cos(latRad) * subsolar.cosDecl * cos(dLon))
            .coerceIn(-1.0, 1.0)
        return SolarAltitudeInfo(
            sinAlt = sinAlt,
            altDeg = asin(sinAlt) * RAD2DEG,
            isMorning = sin(dLon) < 0.0
        )
    }

    fun classifyLightPhase(altDeg: Double, isMorning: Boolean): LightPhase = when {
        altDeg > 8.0 -> LightPhase.DAY
        altDeg >= -6.0 -> if (isMorning) LightPhase.DAWN else LightPhase.DUSK
        else -> LightPhase.NIGHT
    }

    fun getOvercastDimFactor(weatherCode: Int): Double = when {
        weatherCode == 3 || weatherCode in 51..57 -> 0.65
        weatherCode >= 61 -> 0.85
        weatherCode == 1 || weatherCode == 2 || weatherCode == 45 || weatherCode == 48 -> 0.35
        else -> 0.0
    }

    fun computeSliceLighting(utcMs: Long, lat: Double, lon: Double, weatherCode: Int): SliceLighting {
        val subsolar = getSubsolarPoint(utcMs)
        val (altDeg, isMorning) = getSolarAltitudeInfo(lat, lon, subsolar).let { it.altDeg to it.isMorning }
        val lightPhase = classifyLightPhase(altDeg, isMorning)
        val rawDaylight = ((altDeg + 10.0) / 30.0).coerceIn(0.0, 1.0)
        val daylight = (rawDaylight * 8.0).roundToInt() / 8.0
        val overcastDim = getOvercastDimFactor(weatherCode)
        return SliceLighting(
            solarAltDeg = altDeg,
            lightPhase = lightPhase,
            daylight = daylight,
            isOvercast = overcastDim >= 0.6
        )
    }

    fun getLightPhaseMeta(phase: LightPhase): LightPhaseMeta = when (phase) {
        LightPhase.DAY -> LightPhaseMeta("白昼", 0xFFF2C14E.toInt())
        LightPhase.DAWN -> LightPhaseMeta("拂晓", 0xFFE89C4A.toInt())
        LightPhase.DUSK -> LightPhaseMeta("黄昏", 0xFFD96459.toInt())
        LightPhase.NIGHT -> LightPhaseMeta("夜间", 0xFF8BA4F2.toInt())
    }

    fun formatDayLabel(dateStr: String, index: Int): String {
        if (index == 0) return "今天"
        if (index == 1) return "明天"
        return try {
            val ld = LocalDate.parse(dateStr)
            val idx = ld.dayOfWeek.value % 7 // Sunday = 7 % 7 = 0
            WEEK_NAMES_SHORT[idx]
        } catch (_: Exception) {
            "+${index}d"
        }
    }

    fun calcApparentTemp(tempC: Double, humidityPct: Double, windKmh: Double): Double {
        val rh = humidityPct.coerceIn(0.0, 100.0)
        val ws = windKmh / 3.6
        val e = (rh / 100.0) * 6.105 * kotlin.math.exp((17.27 * tempC) / (237.7 + tempC))
        val raw = tempC + 0.33 * e - 0.7 * ws - 4.0
        return (raw * 10.0).roundToInt() / 10.0
    }

    fun calcDewPoint(tempC: Double, humidityPct: Double): Double {
        val rh = humidityPct.coerceIn(1.0, 100.0)
        val a = 17.27
        val b = 237.7
        val alpha = (a * tempC) / (b + tempC) + ln(rh / 100.0)
        val raw = (b * alpha) / (a - alpha)
        return (raw * 10.0).roundToInt() / 10.0
    }

    fun estimateUvIndex(solarAltDeg: Double, weatherCode: Int): Int {
        if (!solarAltDeg.isFinite() || solarAltDeg <= 0.0) return 0
        var base = sin(solarAltDeg * DEG2RAD) * 10.5
        when {
            weatherCode >= 61 -> base *= 0.25
            weatherCode == 3 || weatherCode == 45 || weatherCode == 48 -> base *= 0.42
            weatherCode == 1 || weatherCode == 2 -> base *= 0.75
        }
        return base.roundToInt().coerceIn(0, 12)
    }

    fun calcMoonPhase(utcMs: Long = System.currentTimeMillis()): MoonPhaseInfo {
        val synodic = 29.53058867
        val refUtc = 947182440000L // 2000-01-06T18:14:00Z
        val days = (utcMs - refUtc) / 86400000.0
        val cycle = ((days % synodic) + synodic) % synodic
        val frac = cycle / synodic
        val illum = (((1.0 - cos(frac * PI * 2.0)) / 2.0) * 100.0).roundToInt()
        val (name, icon) = when {
            frac < 0.04 || frac >= 0.96 -> "新月" to "moon-new"
            frac < 0.22 -> "蛾眉月" to "moon-waxing"
            frac < 0.28 -> "上弦月" to "moon-waxing"
            frac < 0.46 -> "盈凸月" to "moon-waxing"
            frac < 0.54 -> "满月" to "moon-full"
            frac < 0.72 -> "亏凸月" to "moon-waning"
            frac < 0.78 -> "下弦月" to "moon-waning"
            else -> "残月" to "moon-waning"
        }
        return MoonPhaseInfo(
            ageDays = (cycle * 10.0).roundToInt() / 10.0,
            illumination = illum,
            fraction = frac,
            name = name,
            icon = icon
        )
    }

    fun getAqiMeta(aqi: Int?): AqiMeta {
        if (aqi == null || aqi < 0) {
            return AqiMeta(0, "暂无", 0xFF9AA8C7.toInt(), "当前数据源未提供空气质量读数")
        }
        return when {
            aqi <= 50 -> AqiMeta(1, "优", 0xFF84D97C.toInt(), "空气清新，适合户外活动与开窗通风")
            aqi <= 100 -> AqiMeta(2, "良", 0xFFF2C14E.toInt(), "空气质量可接受，敏感人群适度减少剧烈运动")
            aqi <= 150 -> AqiMeta(3, "轻度污染", 0xFFE89C4A.toInt(), "易感人群建议外出佩戴口罩")
            aqi <= 200 -> AqiMeta(4, "中度污染", 0xFFE06C65.toInt(), "减少长时间户外高强度运动")
            aqi <= 300 -> AqiMeta(5, "重度污染", 0xFFA77BD6.toInt(), "建议关闭门窗并开启空气净化")
            else -> AqiMeta(6, "严重污染", 0xFFD6456B.toInt(), "尽量避免外出，全员做好防护")
        }
    }

    fun getUvMeta(uv: Double?): UvMeta {
        val v = (uv ?: 0.0).roundToInt().coerceAtLeast(0)
        return when {
            v <= 2 -> UvMeta(1, "最弱", 0xFF84D97C.toInt(), "无需特殊防晒，放心出行")
            v <= 5 -> UvMeta(2, "中等", 0xFFF2C14E.toInt(), "午间出行建议涂抹防晒或戴遮阳帽")
            v <= 7 -> UvMeta(3, "强", 0xFFE89C4A.toInt(), "避免正午暴晒，建议 SPF30+ 防晒")
            v <= 10 -> UvMeta(4, "很强", 0xFFE06C65.toInt(), "务必采取太阳镜、遮阳伞与防晒霜")
            else -> UvMeta(5, "极强", 0xFFA77BD6.toInt(), "紫外线爆表，尽量待在室内或阴凉处")
        }
    }

    fun buildRpgBuffs(
        slice: HourlySlice?,
        dailyInfo: DailyForecastItem?,
        extras: WeatherExtras?
    ): List<RpgBuff> {
        if (slice == null) return emptyList()
        val buffs = mutableListOf<RpgBuff>()
        val app = slice.apparent
        val wind = slice.windSpeed
        val rainProb = slice.precipProb
        val code = slice.weatherCode
        val aqi = extras?.aqi
        val uv = extras?.uvIndex ?: 0.0

        // 1. 装备/穿衣建议
        buffs += when {
            app <= 5.0 -> RpgBuff(
                id = "armor",
                tag = "[装备: 羽绒重甲]",
                kind = BuffKind.WARN,
                icon = "shirt",
                detail = "体感 ${app.roundToInt()}°C 寒冷，建议厚羽绒服 + 保暖内搭 + 围巾护颈。"
            )
            app <= 15.0 -> RpgBuff(
                id = "armor",
                tag = "[装备: 风衣/夹克]",
                kind = BuffKind.NEUTRAL,
                icon = "shirt",
                detail = "体感 ${app.roundToInt()}°C 偏凉，适合卫衣、针织衫叠穿防风外套。"
            )
            app <= 26.0 -> RpgBuff(
                id = "armor",
                tag = "[装备: 轻便长袖]",
                kind = BuffKind.BUFF,
                icon = "shirt",
                detail = "体感 ${app.roundToInt()}°C 舒适宜人，单穿长袖或短袖配薄衫即可。"
            )
            else -> RpgBuff(
                id = "armor",
                tag = "[!高温耐力消耗]",
                kind = BuffKind.DEBUFF,
                icon = "thermometer",
                detail = "体感达 ${app.roundToInt()}°C，宜穿透气浅色短袖并及时补充水分电解质。"
            )
        }

        // 2. 降水/带伞
        buffs += when {
            code >= 95 -> RpgBuff(
                id = "rain",
                tag = "[!雷暴警戒]",
                kind = BuffKind.DEBUFF,
                icon = "thunderstorm",
                detail = "存在雷暴活动风险，出行远离空旷高地与大树，尽量乘坐室内交通。"
            )
            code >= 51 || rainProb >= 45.0 || slice.precip > 0.1 -> RpgBuff(
                id = "rain",
                tag = "[+携带雨具]",
                kind = BuffKind.WARN,
                icon = "umbrella",
                detail = "降水概率 ${rainProb.roundToInt()}%，包内常备折叠伞或防水外套，防湿滑减速。"
            )
            else -> RpgBuff(
                id = "rain",
                tag = "[+干燥无雨]",
                kind = BuffKind.BUFF,
                icon = "clear-day",
                detail = "近期无明显降水干扰，适合通勤骑行、户外跑图或洗车晾晒。"
            )
        }

        // 3. 风力状态
        val bft = getWindBeaufortLevel(wind)
        if (bft >= 6) {
            buffs += RpgBuff(
                id = "wind",
                tag = "[!强风减速 Lv.$bft]",
                kind = BuffKind.DEBUFF,
                icon = "wind-vane",
                detail = "阵风可达 $bft 级，骑行逆风阻力大，注意高空坠物与广告牌。"
            )
        } else if (bft >= 4) {
            buffs += RpgBuff(
                id = "wind",
                tag = "[微风拂面 Lv.$bft]",
                kind = BuffKind.NEUTRAL,
                icon = "wind-vane",
                detail = "风力 $bft 级，体感略带风感，早晚注意防风。"
            )
        }

        // 4. UV 防晒
        if (uv >= 6.0) {
            buffs += RpgBuff(
                id = "uv",
                tag = "[!光敏防晒 UV${uv.roundToInt()}]",
                kind = BuffKind.WARN,
                icon = "uv",
                detail = "紫外线强度高，暴晒容易触发晒伤 Debuff，请装备墨镜与防晒霜。"
            )
        }

        // 5. AQI 呼吸护盾
        if (aqi != null) {
            val aqiInfo = getAqiMeta(aqi)
            if (aqi <= 50) {
                buffs += RpgBuff(
                    id = "aqi",
                    tag = "[+清新呼吸 $aqi]",
                    kind = BuffKind.BUFF,
                    icon = "aqi",
                    detail = "AQI $aqi (${aqiInfo.label})，肺部回复速率 +20%，极佳户外呼吸环境。"
                )
            } else if (aqi > 100) {
                buffs += RpgBuff(
                    id = "aqi",
                    tag = "[!佩戴口罩 AQI$aqi]",
                    kind = BuffKind.DEBUFF,
                    icon = "shield",
                    detail = "当前空气${aqiInfo.label}，建议装备防护口罩并缩短户外停留时间。"
                )
            }
        }

        // 6. 温差预警
        if (dailyInfo != null) {
            val span = (dailyInfo.tempMax - dailyInfo.tempMin).roundToInt()
            if (span >= 11) {
                buffs += RpgBuff(
                    id = "span",
                    tag = "[昼夜温差 ${span}°]",
                    kind = BuffKind.WARN,
                    icon = "thermometer",
                    detail = "今日温差达 ${span}°C，早晚寒凉午间回暖，建议洋葱式穿衣法灵活增减。"
                )
            }
        }

        val lifeIndices = extras?.lifeIndices.orEmpty()
        if (lifeIndices.isNotEmpty() && buffs.isNotEmpty()) {
            val firstTips = lifeIndices.take(2).joinToString(" · ") { "${it.name}:${it.info}" }
            if (firstTips.isNotEmpty()) {
                buffs[0] = buffs[0].copy(detail = "${buffs[0].detail} ($firstTips)")
            }
        }

        return buffs
    }

    fun formatRelativeAge(timestampMs: Long, nowMs: Long = System.currentTimeMillis()): String {
        val diffSec = max(0L, (nowMs - timestampMs) / 1000L)
        if (diffSec < 60L) return "刚刚"
        val mins = diffSec / 60L
        if (mins < 60L) return "${mins}分钟前"
        val hrs = mins / 60L
        if (hrs < 24L) return "${hrs}小时前"
        return "${hrs / 24L}天前"
    }

    fun estimateUtcOffsetSeconds(lon: Double, lat: Double): Int {
        if (lat in 18.0..54.0 && lon in 73.0..136.0) return 28800
        return (lon / 15.0).roundToInt() * 3600
    }

    fun formatLocalIso(utcMs: Long, utcOffsetSec: Int): String {
        val zdt = Instant.ofEpochMilli(utcMs + utcOffsetSec * 1000L).atZone(ZoneOffset.UTC)
        return String.format(
            Locale.US,
            "%04d-%02d-%02dT%02d:%02d",
            zdt.year,
            zdt.monthValue,
            zdt.dayOfMonth,
            zdt.hour,
            zdt.minute
        )
    }

    fun calcSunriseSunset(lat: Double, lon: Double, utcOffsetSec: Int, dateStr: String): SunriseSunset {
        val ld = try {
            LocalDate.parse(dateStr)
        } catch (_: Exception) {
            LocalDate.now(ZoneOffset.UTC)
        }
        val doy = ld.dayOfYear
        val decl = -23.44 * DEG2RAD * cos((2.0 * PI / 365.0) * (doy + 10))
        val bRad = (2.0 * PI / 365.0) * (doy - 81)
        val eotMin = 9.87 * sin(2.0 * bRad) - 7.53 * cos(bRad) - 1.5 * sin(bRad)
        val latRad = lat.coerceIn(-65.0, 65.0) * DEG2RAD
        val cosH0 = ((sin(-0.833 * DEG2RAD) - sin(latRad) * sin(decl)) / (cos(latRad) * cos(decl)))
            .coerceIn(-0.98, 0.98)
        val halfDayMin = acos(cosH0) * RAD2DEG * 4.0
        val solarNoonMin = 720.0 - 4.0 * lon - eotMin + utcOffsetSec / 60.0

        fun fmtMin(totalMin: Double): String {
            val norm = ((totalMin.roundToInt() % 1440) + 1440) % 1440
            val hh = norm / 60
            val mm = norm % 60
            return String.format(Locale.US, "%sT%02d:%02d", dateStr, hh, mm)
        }

        return SunriseSunset(
            sunrise = fmtMin(solarNoonMin - halfDayMin),
            sunset = fmtMin(solarNoonMin + halfDayMin)
        )
    }

    fun cmaCodeToWmo(codeStr: String?): Int {
        val raw = codeStr?.trim().orEmpty().ifEmpty { "01" }
        val c = if (raw.length == 1) "0$raw" else raw
        return when (c) {
            "00" -> 0
            "01" -> 2
            "02" -> 3
            "03" -> 80
            "04", "05" -> 95
            "06", "13", "14", "15", "16", "17", "26", "27", "28" -> 71
            "07", "21" -> 61
            "08", "22" -> 63
            "09", "10", "11", "12", "23", "24", "25" -> 65
            "19" -> 66
            "18", "20", "29", "30", "31", "32", "49", "53", "54", "55", "56", "57", "58" -> 45
            else -> 2
        }
    }

    fun qqWindPowerToKmh(powerStr: String?): Double {
        val s = powerStr.orEmpty().trim().replace("级", "")
        if (s.isEmpty()) return 9.0
        var level = 2
        try {
            when {
                "-" in s -> {
                    val parts = s.split("-")
                    val a = parts[0].replace(Regex("[^0-9]"), "").toInt()
                    val b = parts[1].replace(Regex("[^0-9]"), "").toInt()
                    level = ((a + b) / 2.0).roundToInt()
                }
                s.startsWith("<") || s.startsWith("≤") -> {
                    val v = s.replace(Regex("[^0-9]"), "").toInt()
                    level = max(1, v - 1)
                }
                else -> {
                    level = s.replace(Regex("[^0-9]"), "").toInt()
                }
            }
        } catch (_: Exception) {
            level = 2
        }
        level = level.coerceIn(0, QQ_KMH_BY_BEAUFORT.lastIndex)
        return QQ_KMH_BY_BEAUFORT[level]
    }

    fun qqWindDirToDeg(dirNameOrCode: String?): Double {
        val s = dirNameOrCode.orEmpty().trim()
        val mapByName = mapOf(
            "无持续风向" to 0.0,
            "东北风" to 45.0,
            "东风" to 90.0,
            "东南风" to 135.0,
            "南风" to 180.0,
            "西南风" to 225.0,
            "西风" to 270.0,
            "西北风" to 315.0,
            "北风" to 0.0
        )
        mapByName[s]?.let { return it }
        val byCode = doubleArrayOf(0.0, 45.0, 90.0, 135.0, 180.0, 225.0, 270.0, 315.0, 0.0, 0.0)
        val codeNum = s.toIntOrNull()
        if (codeNum != null && codeNum in byCode.indices) {
            return byCode[codeNum]
        }
        return 0.0
    }

    fun metNoSymbolToWmo(sym: String?): Int {
        val s = sym.orEmpty()
            .lowercase(Locale.US)
            .replace(Regex("_(day|night|polartwilight)$"), "")
        return when {
            s == "clearsky" -> 0
            s == "fair" || s == "partlycloudy" -> 2
            s == "cloudy" -> 3
            s == "fog" -> 45
            "thunder" in s -> 95
            "snow" in s || "sleet" in s -> 71
            s.startsWith("heavyrain") -> 65
            s.startsWith("lightrain") -> 51
            "rain" in s -> 61
            else -> 2
        }
    }

    fun qweatherIconToWmo(iconStr: String?): Int {
        val code = iconStr?.trim()?.toIntOrNull() ?: return 2
        return when {
            code == 100 || code == 150 -> 0
            code in 101..103 || code in 151..153 -> 2
            code == 104 || code == 154 -> 3
            code in listOf(300, 301, 350, 351) -> 80
            code in 302..304 -> 95
            code == 305 || code == 309 -> 51
            code in listOf(306, 314, 315, 399) -> 61
            code in listOf(307, 308, 310, 311, 312, 316, 317, 318) -> 65
            code in 400..499 -> 71
            code in 500..515 -> 45
            else -> 2
        }
    }
}
