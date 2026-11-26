package com.pixel.meteo.data.remote

import com.pixel.meteo.domain.calc.WeatherUtils
import com.pixel.meteo.domain.model.AlertLevel
import com.pixel.meteo.domain.model.CurrentWeather
import com.pixel.meteo.domain.model.DailyForecastItem
import com.pixel.meteo.domain.model.MinutelyBin
import com.pixel.meteo.domain.model.MinutelyForecast
import com.pixel.meteo.domain.model.UserSettings
import com.pixel.meteo.domain.model.WeatherAlert
import com.pixel.meteo.domain.model.WeatherExtras
import com.pixel.meteo.domain.model.WeatherSnapshot
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import java.io.IOException
import java.util.Locale
import kotlin.math.max
import kotlin.math.roundToInt

class QWeatherApi(private val httpClient: HttpClient) {

    suspend fun fetchNormalized(lat: Double, lon: Double, settings: UserSettings): WeatherSnapshot = coroutineScope {
        val host = settings.qweatherHost
            .replace(Regex("^https?://", RegexOption.IGNORE_CASE), "")
            .trimEnd('/')
        val key = settings.qweatherKey.trim()
        if (host.isEmpty() || key.isEmpty()) {
            throw IOException("请先在设置中配置和风天气 Host 与 API Key")
        }

        val loc = String.format(Locale.US, "%.2f,%.2f", lon, lat)
        val headers = mapOf("X-QW-Api-Key" to key)

        val nowDeferred = async { httpClient.getJsonObject("https://$host/v7/weather/now?location=$loc&lang=zh", headers) }
        val h24Deferred = async { runCatching { httpClient.getJsonObject("https://$host/v7/weather/24h?location=$loc&lang=zh", headers) }.getOrNull() }
        val d7Deferred = async { runCatching { httpClient.getJsonObject("https://$host/v7/weather/7d?location=$loc&lang=zh", headers) }.getOrNull() }
        val warnDeferred = async { runCatching { httpClient.getJsonObject("https://$host/v7/warning/now?location=$loc&lang=zh", headers, 5000L) }.getOrNull() }
        val airDeferred = async { runCatching { httpClient.getJsonObject("https://$host/v7/air/now?location=$loc&lang=zh", headers, 5000L) }.getOrNull() }
        val minDeferred = async { runCatching { httpClient.getJsonObject("https://$host/v7/minutely/5m?location=$loc&lang=zh", headers, 5000L) }.getOrNull() }

        val nowJson = nowDeferred.await()
        val nowObj = nowJson["now"].asObjOrNull()
        if (nowJson["code"].strOrNull() != "200" || nowObj == null) {
            throw IOException("和风天气返回错误码: ${nowJson["code"].strOrNull() ?: "未知"}")
        }

        val utcOffset = WeatherUtils.estimateUtcOffsetSeconds(lon, lat)
        val nowIso = nowObj["obsTime"].strOrNull()?.take(16)?.takeIf { it.length == 16 }
            ?: WeatherUtils.formatLocalIso(System.currentTimeMillis(), utcOffset)
        val curTemp = nowObj["temp"].strOrNull()?.toDoubleOrNull() ?: 0.0
        val curApp = nowObj["feelsLike"].strOrNull()?.toDoubleOrNull() ?: curTemp
        val curHum = nowObj["humidity"].strOrNull()?.toDoubleOrNull() ?: 50.0
        val curWind = nowObj["windSpeed"].strOrNull()?.toDoubleOrNull() ?: 8.0
        val curDir = nowObj["wind360"].strOrNull()?.toDoubleOrNull() ?: 0.0
        val curPrecip = nowObj["precip"].strOrNull()?.toDoubleOrNull() ?: 0.0
        val curCode = WeatherUtils.qweatherIconToWmo(nowObj["icon"].strOrNull())
        val curHour = nowIso.drop(11).take(2).toIntOrNull() ?: 12
        val curIsDay = if (curHour in 6..17) 1 else 0

        val hArr = h24Deferred.await()?.get("hourly").asArrOrNull().orEmpty()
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

        for (el in hArr) {
            val hItem = el.asObjOrNull() ?: continue
            val iso = hItem["fxTime"].strOrNull()?.take(16).orEmpty()
            val t = hItem["temp"].strOrNull()?.toDoubleOrNull() ?: curTemp
            val hum = hItem["humidity"].strOrNull()?.toDoubleOrNull() ?: curHum
            val wk = hItem["windSpeed"].strOrNull()?.toDoubleOrNull() ?: curWind
            val wd = hItem["wind360"].strOrNull()?.toDoubleOrNull() ?: curDir
            val p = hItem["precip"].strOrNull()?.toDoubleOrNull() ?: 0.0
            val pop = hItem["pop"].strOrNull()?.toDoubleOrNull() ?: 0.0
            val wmo = WeatherUtils.qweatherIconToWmo(hItem["icon"].strOrNull())
            val hh = iso.drop(11).take(2).toIntOrNull() ?: 12
            hTime += iso
            hTemp += t
            hHum += hum
            hApp += WeatherUtils.calcApparentTemp(t, hum, wk)
            hProb += pop
            hPrecip += p
            hRain += if (wmo == 71) 0.0 else p
            hSnow += if (wmo == 71) p else 0.0
            hCode += wmo
            hWind += wk
            hDir += wd
            hIsDay += if (hh in 6..17) 1 else 0
        }

        val dArr = d7Deferred.await()?.get("daily").asArrOrNull().orEmpty()
        val daily = dArr.take(7).mapNotNull { el ->
            val d = el.asObjOrNull() ?: return@mapNotNull null
            val fxDate = d["fxDate"].strOrNull().orEmpty()
            val wmo = WeatherUtils.qweatherIconToWmo(d["iconDay"].strOrNull())
            val sr = d["sunrise"].strOrNull().orEmpty().ifEmpty { "06:30" }
            val ss = d["sunset"].strOrNull().orEmpty().ifEmpty { "18:00" }
            DailyForecastItem(
                date = fxDate,
                weatherCode = wmo,
                tempMax = d["tempMax"].strOrNull()?.toDoubleOrNull() ?: curTemp,
                tempMin = d["tempMin"].strOrNull()?.toDoubleOrNull() ?: curTemp,
                precipProbMax = when {
                    wmo >= 61 -> 65.0
                    wmo >= 51 -> 40.0
                    else -> 10.0
                },
                windSpeedMax = d["windSpeedDay"].strOrNull()?.toDoubleOrNull() ?: 12.0,
                sunrise = "${fxDate}T$sr",
                sunset = "${fxDate}T$ss",
                uvIndexMax = d["uvIndex"].strOrNull()?.toDoubleOrNull()
            )
        }

        val warnJson = warnDeferred.await()
        val alerts = if (warnJson?.get("code").strOrNull() == "200") {
            warnJson?.get("warning").asArrOrNull()?.mapNotNull { el ->
                val w = el.asObjOrNull() ?: return@mapNotNull null
                val title = w["title"].strOrNull()
                    ?: "${w["typeName"].strOrNull() ?: "气象"}${w["level"].strOrNull().orEmpty()}预警"
                WeatherAlert(
                    title = title,
                    level = AlertLevel.fromRaw(w["severityColor"].strOrNull() ?: w["level"].strOrNull()),
                    detail = w["text"].strOrNull() ?: "请注意防范相关气象变化。",
                    time = w["pubTime"].strOrNull().orEmpty()
                )
            }.orEmpty()
        } else {
            emptyList()
        }

        val airJson = airDeferred.await()
        val airNow = if (airJson?.get("code").strOrNull() == "200") airJson?.get("now").asObjOrNull() else null

        val minJson = minDeferred.await()
        val minArr = if (minJson?.get("code").strOrNull() == "200") minJson?.get("minutely").asArrOrNull() else null
        val minutely = if (minArr != null && minArr.isNotEmpty()) {
            val bins = (0 until 8).map { g ->
                var maxP = 0.0
                for (k in g * 3 until minOf(g * 3 + 3, minArr.size)) {
                    val p = minArr[k].asObjOrNull()?.get("precip")?.strOrNull()?.toDoubleOrNull() ?: 0.0
                    maxP = max(maxP, p)
                }
                val mm = (maxP * 100.0).roundToInt() / 100.0
                MinutelyBin(
                    label = "${(g + 1) * 15}分",
                    precipMm = mm,
                    prob = if (maxP > 0.05) 75 else 5
                )
            }
            val hasRain = bins.any { it.precipMm > 0.02 } || curPrecip > 0.05
            val summary = minJson?.get("summary").strOrNull()
                ?: if (hasRain) "未来 2 小时存在降水" else "未来 2 小时无降水"
            MinutelyForecast(hasRain = hasRain, summary = summary, bins = bins)
        } else {
            null
        }

        val current = CurrentWeather(
            time = nowIso,
            temperature2m = curTemp,
            relativeHumidity2m = curHum,
            apparentTemperature = curApp,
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

        val firstUv = daily.firstOrNull()?.uvIndexMax
        val extras = WeatherExtras(
            aqi = airNow?.get("aqi")?.strOrNull()?.toIntOrNull(),
            aqiName = airNow?.get("category").strOrNull().orEmpty(),
            pm25 = airNow?.get("pm2p5")?.strOrNull()?.toDoubleOrNull(),
            pm10 = airNow?.get("pm10")?.strOrNull()?.toDoubleOrNull(),
            uvIndex = firstUv,
            uvEstimated = firstUv == null,
            pressure = nowObj["pressure"].strOrNull()?.toDoubleOrNull()?.roundToInt(),
            visibility = nowObj["vis"].strOrNull()?.toDoubleOrNull(),
            dewPoint = nowObj["dew"].strOrNull()?.toDoubleOrNull(),
            alerts = alerts,
            minutely = minutely
        )

        WeatherSnapshotBuilder.buildSnapshot(
            sourceName = "和风天气",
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
