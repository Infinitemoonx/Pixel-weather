package com.pixel.meteo

import android.app.Application
import com.pixel.meteo.core.feedback.PixelFeedback
import com.pixel.meteo.core.location.NativeLocationHelper
import com.pixel.meteo.data.local.WeatherPrefsStore
import com.pixel.meteo.data.remote.GeocodingApi
import com.pixel.meteo.data.remote.HttpClient
import com.pixel.meteo.data.remote.MetNoWeatherApi
import com.pixel.meteo.data.remote.OpenMeteoApi
import com.pixel.meteo.data.remote.QWeatherApi
import com.pixel.meteo.data.remote.QqWeatherApi
import com.pixel.meteo.data.repository.WeatherRepository
import com.pixel.meteo.ui.map.MapTileManager

class AppContainer(application: Application) {
    val httpClient = HttpClient()
    val prefsStore = WeatherPrefsStore(application)
    val pixelFeedback = PixelFeedback(application)
    val locationHelper = NativeLocationHelper(application)
    val mapTileManager = MapTileManager()
    val geocodingApi = GeocodingApi(httpClient, locationHelper::reverseGeocodeNative)
    val metNoWeatherApi = MetNoWeatherApi(httpClient)
    val qqWeatherApi = QqWeatherApi(httpClient, geocodingApi, metNoWeatherApi)
    val qWeatherApi = QWeatherApi(httpClient)
    val openMeteoApi = OpenMeteoApi(httpClient)
    val weatherRepository = WeatherRepository(
        prefsStore = prefsStore,
        geocodingApi = geocodingApi,
        qqWeatherApi = qqWeatherApi,
        metNoWeatherApi = metNoWeatherApi,
        qWeatherApi = qWeatherApi,
        openMeteoApi = openMeteoApi
    )
}

class PixelWeatherApp : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        WeatherNotificationHelper.ensureChannels(this)
        WeatherSyncWorker.syncSchedule(this)
    }
}
