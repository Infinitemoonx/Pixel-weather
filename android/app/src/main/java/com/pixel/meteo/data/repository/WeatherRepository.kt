package com.pixel.meteo.data.repository

import com.pixel.meteo.data.local.WeatherPrefsStore
import com.pixel.meteo.data.remote.GeocodingApi
import com.pixel.meteo.data.remote.MetNoWeatherApi
import com.pixel.meteo.data.remote.OpenMeteoApi
import com.pixel.meteo.data.remote.QWeatherApi
import com.pixel.meteo.data.remote.QqWeatherApi
import com.pixel.meteo.domain.model.CachedWeatherEntry
import com.pixel.meteo.domain.model.CityLocation
import com.pixel.meteo.domain.model.CitySearchResult
import com.pixel.meteo.domain.model.CityTempSummary
import com.pixel.meteo.domain.model.DataSource
import com.pixel.meteo.domain.model.GeoInfo
import com.pixel.meteo.domain.model.ReverseGeocodeResult
import com.pixel.meteo.domain.model.UserSettings
import com.pixel.meteo.domain.model.WeatherSnapshot
import com.pixel.meteo.domain.model.WindGrid

data class BackgroundSyncResult(
    val updated: Boolean,
    val alertTitle: String = "",
    val alertLevel: String = "",
    val rainSoonText: String = ""
)

class WeatherRepository(
    val prefsStore: WeatherPrefsStore,
    private val geocodingApi: GeocodingApi,
    private val qqWeatherApi: QqWeatherApi,
    private val metNoWeatherApi: MetNoWeatherApi,
    private val qWeatherApi: QWeatherApi,
    private val openMeteoApi: OpenMeteoApi
) {

    fun getCachedSnapshot(lat: Double, lon: Double, dataSource: DataSource): CachedWeatherEntry? =
        prefsStore.getCachedWeather(lat, lon, dataSource)

    fun getAnyCachedSummary(lat: Double, lon: Double): CachedWeatherEntry? =
        prefsStore.getAnyCachedSummary(lat, lon)

    suspend fun fetchForecast(
        lat: Double,
        lon: Double,
        knownName: String = "",
        geoInfo: GeoInfo? = null,
        settings: UserSettings = prefsStore.loadSettings()
    ): WeatherSnapshot {
        val snapshot = when (settings.dataSource) {
            DataSource.QQ -> runCatching {
                qqWeatherApi.fetchNormalized(lat, lon, knownName, geoInfo, settings)
            }.getOrElse {
                metNoWeatherApi.fetchNormalized(lat, lon, "挪威气象(兜底)")
            }

            DataSource.METNO -> metNoWeatherApi.fetchNormalized(lat, lon, "挪威气象")

            DataSource.QWEATHER -> runCatching {
                qWeatherApi.fetchNormalized(lat, lon, settings)
            }.recoverCatching {
                qqWeatherApi.fetchNormalized(lat, lon, knownName, geoInfo, settings)
            }.getOrElse {
                metNoWeatherApi.fetchNormalized(lat, lon, "挪威气象(兜底)")
            }

            DataSource.OPENMETEO -> runCatching {
                openMeteoApi.fetchNormalized(lat, lon)
            }.getOrElse {
                metNoWeatherApi.fetchNormalized(lat, lon, "挪威气象(兜底)")
            }
        }

        prefsStore.setCachedWeather(lat, lon, settings.dataSource, snapshot, knownName)
        return snapshot
    }

    suspend fun fetchExactSourceForecast(
        lat: Double,
        lon: Double,
        knownName: String = "",
        geoInfo: GeoInfo? = null,
        settings: UserSettings = prefsStore.loadSettings()
    ): WeatherSnapshot {
        val snapshot = when (settings.dataSource) {
            DataSource.QQ -> qqWeatherApi.fetchNormalized(lat, lon, knownName, geoInfo, settings)
            DataSource.METNO -> metNoWeatherApi.fetchNormalized(lat, lon, "挪威气象")
            DataSource.QWEATHER -> qWeatherApi.fetchNormalized(lat, lon, settings)
            DataSource.OPENMETEO -> openMeteoApi.fetchNormalized(lat, lon)
        }
        prefsStore.setCachedWeather(lat, lon, settings.dataSource, snapshot, knownName)
        return snapshot
    }

    suspend fun searchCities(
        query: String,
        settings: UserSettings = prefsStore.loadSettings()
    ): List<CitySearchResult> = geocodingApi.unifiedCitySearch(query, settings)

    suspend fun reverseGeocode(
        lat: Double,
        lon: Double,
        settings: UserSettings = prefsStore.loadSettings()
    ): ReverseGeocodeResult? = geocodingApi.reverseGeocodeDetailed(lat, lon, settings)

    suspend fun fetchWindGrid(
        latMin: Double,
        latMax: Double,
        lonMin: Double,
        lonMax: Double,
        hourOffset: Int = 0
    ): WindGrid = openMeteoApi.fetchWindGrid(latMin, latMax, lonMin, lonMax, hourOffset)

    suspend fun fetchCityTemps(
        cities: List<CityLocation>,
        settings: UserSettings = prefsStore.loadSettings()
    ): Map<String, CityTempSummary> {
        if (cities.isEmpty()) return emptyMap()
        if (settings.dataSource == DataSource.OPENMETEO) {
            return runCatching { openMeteoApi.fetchCitiesBatchCurrent(cities) }.getOrDefault(emptyMap())
        }
        val now = System.currentTimeMillis()
        val out = mutableMapOf<String, CityTempSummary>()
        for (city in cities.take(5)) {
            runCatching {
                val snap = fetchForecast(city.lat, city.lon, city.name, city.geo, settings)
                out[city.name] = CityTempSummary(
                    name = city.name,
                    lat = city.lat,
                    lon = city.lon,
                    tempC = snap.current.temperature2m,
                    weatherCode = snap.current.weatherCode,
                    isDay = snap.current.isDay,
                    fetchedAtMs = now
                )
            }
        }
        return out
    }

    suspend fun syncBackgroundWeather(): BackgroundSyncResult {
        val settings = prefsStore.loadSettings()
        val home = settings.homeDefaultCity
        return try {
            val snapshot = fetchForecast(
                lat = home.lat,
                lon = home.lon,
                knownName = home.name,
                geoInfo = home.geo,
                settings = settings
            )
            prefsStore.saveWeatherForWidget(snapshot)
            val firstAlert = snapshot.extras.alerts.firstOrNull()
            val rainSoonText = if (snapshot.extras.minutely?.hasRain == true) {
                snapshot.extras.minutely.summary
            } else if (snapshot.current.weatherCode >= 51) {
                "当前正在降水，外出请携带雨具"
            } else {
                ""
            }
            BackgroundSyncResult(
                updated = true,
                alertTitle = firstAlert?.title.orEmpty(),
                alertLevel = firstAlert?.level?.code.orEmpty(),
                rainSoonText = rainSoonText
            )
        } catch (_: Exception) {
            BackgroundSyncResult(updated = false)
        }
    }
}
