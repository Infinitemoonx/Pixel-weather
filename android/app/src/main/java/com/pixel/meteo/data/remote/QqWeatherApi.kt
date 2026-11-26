package com.pixel.meteo.data.remote

import com.pixel.meteo.data.city.BuiltinCities
import com.pixel.meteo.domain.calc.WeatherUtils
import com.pixel.meteo.domain.model.AlertLevel
import com.pixel.meteo.domain.model.CurrentWeather
import com.pixel.meteo.domain.model.DailyForecastItem
import com.pixel.meteo.domain.model.GeoInfo
import com.pixel.meteo.domain.model.LifeIndex
import com.pixel.meteo.domain.model.SunriseSunset
import com.pixel.meteo.domain.model.UserSettings
import com.pixel.meteo.domain.model.WeatherAlert
import com.pixel.meteo.domain.model.WeatherExtras
import com.pixel.meteo.domain.model.WeatherSnapshot
import kotlinx.serialization.json.JsonObject
import java.io.IOException
import java.net.URLEncoder
import java.nio.charset.StandardCharsets

class QqWeatherApi(
    private val httpClient: HttpClient,
    private val geocodingApi: GeocodingApi,
    private val metNoApi: MetNoWeatherApi
) {

    private data class QqLocationMatch(
        val province: String,
        val city: String,
        val county: String
    )

    private fun enc(s: String): String = URLEncoder.encode(s, StandardCharsets.UTF_8.name())

    suspend fun fetchNormalized(
        lat: Double,
        lon: Double,
        knownName: String = "",
        geoInfo: GeoInfo? = null,
        settings: UserSettings
    ): WeatherSnapshot {
        var resolvedGeo = geoInfo
        val isInChina = lat in 18.0..54.0 && lon in 73.0..136.0
        val nameParts = knownName.split(Regex("\\s*·\\s*")).map { it.trim() }.filter { it.isNotEmpty() }

        if (isInChina &&
            (resolvedGeo == null || resolvedGeo.district.isEmpty()) &&
            (knownName.isEmpty() || knownName.startsWith("坐标"))
        ) {
            resolvedGeo = runCatching {
                geocodingApi.reverseGeocodeDetailed(lat, lon, settings)?.toGeoInfo()
            }.getOrNull()
        }

        var matched: QqLocationMatch? = null
        if (resolvedGeo != null && (resolvedGeo.province.isNotEmpty() || resolvedGeo.city.isNotEmpty())) {
            val prov = resolvedGeo.province.ifEmpty { resolvedGeo.city }
            val city = resolvedGeo.city.ifEmpty { resolvedGeo.province }
            val county = resolvedGeo.district
            val builtinByCity = BuiltinCities.findBuiltinChinaCityByName(city)
            val builtin = builtinByCity ?: if (city == prov) BuiltinCities.findBuiltinChinaCityByName(prov) else null
            matched = QqLocationMatch(
                province = builtin?.province ?: prov,
                city = builtin?.city ?: city,
                county = county
            )
        }

        if (matched == null) {
            val baseCity = BuiltinCities.findBuiltinChinaCity(lat, lon, knownName)
            val parsedCounty = nameParts.drop(1).firstOrNull { Regex("(区|县|旗)$").containsMatchIn(it) }.orEmpty()
            if (baseCity != null) {
                matched = QqLocationMatch(
                    province = baseCity.province,
                    city = baseCity.city,
                    county = parsedCounty
                )
            }
        }

        if (matched == null &&
            knownName.isNotEmpty() &&
            Regex("[\\u4e00-\\u9fa5]").containsMatchIn(knownName) &&
            !knownName.startsWith("坐标")
        ) {
            try {
                val cleanName = BuiltinCities.normalizeCityToken(knownName.split(" · ")[0])
                val likeJson = httpClient.getJsonObject(
                    url = "https://wis.qq.com/city/like?source=pc&city=${enc(cleanName)}",
                    timeoutMs = 5000L
                )
                val firstEntry = likeJson["data"].asObjOrNull()?.values?.firstOrNull()?.strOrNull()
                if (!firstEntry.isNullOrEmpty()) {
                    val parts = firstEntry.split(",").map { it.trim() }
                    if (parts.size >= 2) {
                        matched = QqLocationMatch(parts[0], parts[1], parts.getOrNull(2).orEmpty())
                    }
                }
            } catch (_: Exception) {
                // ignore
            }
        }

        if (matched == null) {
            return metNoApi.fetchNormalized(lat, lon, "挪威气象(海外)")
        }

        fun buildQqUrl(useCounty: Boolean): String {
            val sb = StringBuilder(
                "https://wis.qq.com/weather/common?source=pc&weather_type=" +
                    enc("observe|forecast_1h|forecast_24h|rise|air|alarm|index") +
                    "&province=" + enc(matched.province) +
                    "&city=" + enc(matched.city)
            )
            if (useCounty && matched.county.isNotEmpty()) {
                sb.append("&county=").append(enc(matched.county))
            }
            return sb.toString()
        }

        var json: JsonObject? = null
        if (matched.county.isNotEmpty()) {
            json = runCatching {
                val candidate = httpClient.getJsonObject(buildQqUrl(true))
                val ok = candidate["status"].intOrNull() == 200 &&
                    candidate["data"].asObjOrNull()?.get("observe").asObjOrNull()?.get("degree").strOrNull() != null
                if (ok) candidate else null
            }.getOrNull()
        }
        if (json == null) {
            json = httpClient.getJsonObject(buildQqUrl(false))
        }

        if (json["status"].intOrNull() != 200) {
            throw IOException("腾讯天气返回数据异常")
        }
        var dataObj = json["data"].asObjOrNull() ?: throw IOException("腾讯天气返回为空")
        val obs = dataObj["observe"].asObjOrNull() ?: throw IOException("腾讯天气缺少 observe")
        val curTemp = obs["degree"].strOrNull()?.toDoubleOrNull()
            ?: obs["degree"].dblOrNull()
            ?: throw IOException("腾讯天气温度缺失")

        // 区县查询时 data.air / data.index 可能为 null，静默补拉市级 air|index
        var airObj = dataObj["air"].asObjOrNull()
        var indexObj = dataObj["index"].asObjOrNull()
        if (matched.county.isNotEmpty() && (airObj == null || indexObj == null)) {
            runCatching {
                val extraUrl = "https://wis.qq.com/weather/common?source=pc&weather_type=" +
                    enc("air|index") +
                    "&province=" + enc(matched.province) +
                    "&city=" + enc(matched.city)
                val extraJson = httpClient.getJsonObject(extraUrl, timeoutMs = 4500L)
                if (extraJson["status"].intOrNull() == 200) {
                    val extraData = extraJson["data"].asObjOrNull()
                    if (airObj == null) airObj = extraData?.get("air").asObjOrNull()
                    if (indexObj == null) indexObj = extraData?.get("index").asObjOrNull()
                }
            }
        }

        val utcOffset = 28800
        val nowIso = WeatherUtils.formatLocalIso(System.currentTimeMillis(), utcOffset)
        val todayStr = nowIso.take(10)

        val curHum = obs["humidity"].strOrNull()?.toDoubleOrNull() ?: obs["humidity"].dblOrNull() ?: 50.0
        val curPrecip = obs["precipitation"].strOrNull()?.toDoubleOrNull() ?: obs["precipitation"].dblOrNull() ?: 0.0
        val curCode = WeatherUtils.cmaCodeToWmo(obs["weather_code"].strOrNull())
        val curWind = WeatherUtils.qqWindPowerToKmh(obs["wind_power"].strOrNull())
        val curDir = WeatherUtils.qqWindDirToDeg(
            obs["wind_direction_name"].strOrNull() ?: obs["wind_direction"].strOrNull()
        )
        val curHour = nowIso.drop(11).take(2).toIntOrNull() ?: 12
        val curIsDay = if (curHour in 6..17) 1 else 0

        val riseMap = mutableMapOf<String, SunriseSunset>()
        dataObj["rise"].asObjOrNull()?.values?.forEach { el ->
            val r = el.asObjOrNull() ?: return@forEach
            val t = r["time"].strOrNull().orEmpty()
            if (t.length == 8) {
                val dKey = "${t.substring(0, 4)}-${t.substring(4, 6)}-${t.substring(6, 8)}"
                val sr = r["sunrise"].strOrNull().orEmpty().ifEmpty { "06:30" }
                val ss = r["sunset"].strOrNull().orEmpty().ifEmpty { "18:00" }
                riseMap[dKey] = SunriseSunset("${dKey}T$sr", "${dKey}T$ss")
            }
        }

        val f1hObj = dataObj["forecast_1h"].asObjOrNull()
        val f1hList = f1hObj?.entries
            ?.sortedBy { it.key.toIntOrNull() ?: Int.MAX_VALUE }
            ?.mapNotNull { it.value.asObjOrNull() }
            ?.filter { (it["update_time"].strOrNull()?.length ?: 0) >= 12 }
            .orEmpty()
            .take(26)

        val hTime = mutableListOf<String>()
        val hTemp = mutableListOf<Double>()
        val hHum = mutableListOf<Double>()
        val hApp = mutableListOf<Double>()
        val hProb = mutableListOf<Double>()
        val hPrecip = mutableListOf<Double>()
        val hRain = mutableListOf<Double>()
        val hSnow = mutableListOf<Double>()
        val hCode = mutableListOf<Int>()
        val hWind = mutableListOf<Double>()
        val hDir = mutableListOf<Double>()
        val hIsDay = mutableListOf<Int>()

        for (item in f1hList) {
            val ut = item["update_time"].strOrNull() ?: continue
            val iso = "${ut.substring(0, 4)}-${ut.substring(4, 6)}-${ut.substring(6, 8)}T${ut.substring(8, 10)}:${ut.substring(10, 12)}"
            val t = item["degree"].strOrNull()?.toDoubleOrNull() ?: item["degree"].dblOrNull() ?: curTemp
            val wmo = WeatherUtils.cmaCodeToWmo(item["weather_code"].strOrNull())
            val wk = WeatherUtils.qqWindPowerToKmh(item["wind_power"].strOrNull())
            val wd = WeatherUtils.qqWindDirToDeg(item["wind_direction"].strOrNull())
            val hh = ut.substring(8, 10).toIntOrNull() ?: 12
            val isD = if (hh in 6..17) 1 else 0
            val prob = when {
                wmo >= 61 -> 65.0
                wmo >= 51 -> 45.0
                wmo == 3 -> 15.0
                else -> 5.0
            }
            val estP = when {
                wmo >= 65 -> 2.5
                wmo >= 61 -> 1.0
                wmo >= 51 -> 0.3
                else -> 0.0
            }
            hTime += iso
            hTemp += t
            hHum += curHum
            hApp += WeatherUtils.calcApparentTemp(t, curHum, wk)
            hProb += prob
            hPrecip += estP
            hRain += if (wmo == 71) 0.0 else estP
            hSnow += if (wmo == 71) estP else 0.0
            hCode += wmo
            hWind += wk
            hDir += wd
            hIsDay += isD
        }

        if (hTime.isEmpty()) {
            hTime += nowIso
            hTemp += curTemp
            hHum += curHum
            hApp += WeatherUtils.calcApparentTemp(curTemp, curHum, curWind)
            hProb += 0.0
            hPrecip += curPrecip
            hRain += curPrecip
            hSnow += 0.0
            hCode += curCode
            hWind += curWind
            hDir += curDir
            hIsDay += curIsDay
        }

        val f24All = dataObj["forecast_24h"].asObjOrNull()?.entries
            ?.sortedBy { it.key.toIntOrNull() ?: Int.MAX_VALUE }
            ?.mapNotNull { it.value.asObjOrNull() }
            ?.filter { !it["time"].strOrNull().isNullOrEmpty() }
            .orEmpty()
        var f24 = f24All.filter { (it["time"].strOrNull().orEmpty()) >= todayStr }.take(7)
        if (f24.isEmpty()) {
            f24 = f24All.drop(1).take(7)
        }

        val daily = f24.map { dItem ->
            val dateStr = dItem["time"].strOrNull().orEmpty()
            val wmo = WeatherUtils.cmaCodeToWmo(
                dItem["day_weather_code"].strOrNull() ?: dItem["night_weather_code"].strOrNull()
            )
            val dMax = dItem["max_degree"].strOrNull()?.toDoubleOrNull() ?: dItem["max_degree"].dblOrNull() ?: curTemp
            val dMin = dItem["min_degree"].strOrNull()?.toDoubleOrNull() ?: dItem["min_degree"].dblOrNull() ?: curTemp
            val sun = riseMap[dateStr] ?: WeatherUtils.calcSunriseSunset(lat, lon, utcOffset, dateStr)
            DailyForecastItem(
                date = dateStr,
                weatherCode = wmo,
                tempMax = dMax,
                tempMin = dMin,
                precipProbMax = when {
                    wmo >= 61 -> 65.0
                    wmo >= 51 -> 45.0
                    wmo == 3 -> 15.0
                    else -> 5.0
                },
                windSpeedMax = WeatherUtils.qqWindPowerToKmh(dItem["day_wind_power"].strOrNull()),
                sunrise = sun.sunrise,
                sunset = sun.sunset
            )
        }

        val aqiVal = airObj?.get("aqi")?.intOrNull() ?: airObj?.get("aqi")?.strOrNull()?.toIntOrNull()
        val pm25Val = (airObj?.get("pm2.5") ?: airObj?.get("pm25"))?.let { it.dblOrNull() ?: it.strOrNull()?.toDoubleOrNull() }
        val pm10Val = airObj?.get("pm10")?.let { it.dblOrNull() ?: it.strOrNull()?.toDoubleOrNull() }

        val alarmEl = dataObj["alarm"]
        val alarmEntries = alarmEl.asArrOrNull()?.mapNotNull { it.asObjOrNull() }
            ?: alarmEl.asObjOrNull()?.values?.mapNotNull { it.asObjOrNull() }
            ?: emptyList()
        val alerts = alarmEntries.mapNotNull { al ->
            val titleParts = listOfNotNull(
                al["province"].strOrNull()?.takeIf { it.isNotEmpty() },
                al["city"].strOrNull()?.takeIf { it.isNotEmpty() },
                al["type_name"].strOrNull()?.takeIf { it.isNotEmpty() },
                al["level_name"].strOrNull()?.takeIf { it.isNotEmpty() }
            ).joinToString(" ")
            val detail = al["detail"].strOrNull() ?: al["content"].strOrNull()
            if (titleParts.isEmpty() && detail.isNullOrEmpty()) {
                null
            } else {
                WeatherAlert(
                    title = if (titleParts.isNotEmpty()) "${titleParts}预警" else "气象灾害预警",
                    level = AlertLevel.fromRaw(al["level_name"].strOrNull() ?: al["level_code"].strOrNull()),
                    detail = detail ?: "请注意防范相关气象变化。",
                    time = al["update_time"].strOrNull().orEmpty()
                )
            }
        }

        val lifeIndices = indexObj?.values?.mapNotNull { el ->
            val obj = el.asObjOrNull() ?: return@mapNotNull null
            val nm = obj["name"].strOrNull()?.takeIf { it.isNotEmpty() } ?: return@mapNotNull null
            val info = obj["info"].strOrNull()?.takeIf { it.isNotEmpty() } ?: return@mapNotNull null
            LifeIndex(name = nm, info = info, detail = obj["detail"].strOrNull().orEmpty())
        }?.take(6).orEmpty()

        val pressureVal = obs["pressure"].strOrNull()?.toDoubleOrNull() ?: obs["pressure"].dblOrNull()

        val current = CurrentWeather(
            time = hTime.firstOrNull() ?: nowIso,
            temperature2m = curTemp,
            relativeHumidity2m = curHum,
            apparentTemperature = WeatherUtils.calcApparentTemp(curTemp, curHum, curWind),
            isDay = curIsDay,
            precipitation = curPrecip,
            rain = if (curCode == 71) 0.0 else curPrecip,
            showers = 0.0,
            snowfall = if (curCode == 71) curPrecip else 0.0,
            weatherCode = curCode,
            windSpeed10m = curWind,
            windDirection10m = curDir
        )

        val hourly = RawHourlyArrays(
            time = hTime, temp = hTemp, humidity = hHum, apparent = hApp,
            precipProb = hProb, precip = hPrecip, rain = hRain, snowfall = hSnow,
            weatherCode = hCode, windSpeed = hWind, windDir = hDir, isDay = hIsDay
        )

        val extras = WeatherExtras(
            aqi = aqiVal,
            aqiName = airObj?.get("aqi_name").strOrNull().orEmpty(),
            pm25 = pm25Val,
            pm10 = pm10Val,
            pressure = pressureVal?.takeIf { it > 500.0 }?.toInt(),
            alerts = alerts,
            lifeIndices = lifeIndices
        )

        return WeatherSnapshotBuilder.buildSnapshot(
            sourceName = "腾讯天气",
            utcOffsetSeconds = utcOffset,
            lat = lat,
            lon = lon,
            current = current,
            hourly = hourly,
            daily = daily,
            extras = extras
        )
    }
}
