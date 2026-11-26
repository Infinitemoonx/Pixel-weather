package com.pixel.meteo.core.location

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Address
import android.location.Geocoder
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Build
import android.os.CancellationSignal
import android.os.Looper
import androidx.core.content.ContextCompat
import com.pixel.meteo.data.remote.GeocodingApi
import com.pixel.meteo.domain.model.ReverseGeocodeResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.util.Locale
import kotlin.coroutines.resume

data class NativeLocationResult(
    val lat: Double,
    val lon: Double,
    val accuracy: Float
)

class NativeLocationHelper(context: Context) {
    private val appContext = context.applicationContext

    fun hasLocationPermission(): Boolean {
        return hasFineLocationPermission() || ContextCompat.checkSelfPermission(
            appContext,
            Manifest.permission.ACCESS_COARSE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
    }

    fun hasFineLocationPermission(): Boolean {
        return ContextCompat.checkSelfPermission(
            appContext,
            Manifest.permission.ACCESS_FINE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
    }

    @SuppressLint("MissingPermission")
    suspend fun getCurrentLocation(timeoutMs: Long = 8000L): NativeLocationResult? {
        if (!hasLocationPermission()) return null
        val lm = appContext.getSystemService(Context.LOCATION_SERVICE) as? LocationManager ?: return null

        val now = System.currentTimeMillis()
        val hasFine = hasFineLocationPermission()

        val allKnownProviders = buildList {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                add(LocationManager.FUSED_PROVIDER)
            }
            if (hasFine) {
                add(LocationManager.GPS_PROVIDER)
            }
            add(LocationManager.NETWORK_PROVIDER)
            add(LocationManager.PASSIVE_PROVIDER)
        }

        // 1) 优先取 2 分钟内且精度 <= 500m 的较新缓存位置
        var bestCached: Location? = null
        for (p in allKnownProviders) {
            val loc = runCatching { lm.getLastKnownLocation(p) }.getOrNull() ?: continue
            val accOk = !loc.hasAccuracy() || loc.accuracy <= 500f
            if (now - loc.time <= 120_000L && accOk) {
                if (bestCached == null || effectiveAccuracy(loc) < effectiveAccuracy(bestCached)) {
                    bestCached = loc
                }
            }
        }
        if (bestCached != null) {
            return NativeLocationResult(bestCached.latitude, bestCached.longitude, bestCached.accuracy)
        }

        val candidateProviders = buildList {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                add(LocationManager.FUSED_PROVIDER)
            }
            add(LocationManager.NETWORK_PROVIDER)
            if (hasFine) {
                add(LocationManager.GPS_PROVIDER)
            }
        }.filter { runCatching { lm.isProviderEnabled(it) }.getOrDefault(false) }

        val fresh = if (candidateProviders.isNotEmpty()) {
            queryProvidersConcurrently(lm, candidateProviders, timeoutMs)
        } else {
            null
        }
        if (fresh != null) {
            return NativeLocationResult(fresh.latitude, fresh.longitude, fresh.accuracy)
        }

        // 2) 若超时或无启用 provider，则兜底任意可用 lastKnownLocation（时间相近时优先高精度）
        var fallback: Location? = null
        for (p in allKnownProviders) {
            val loc = runCatching { lm.getLastKnownLocation(p) }.getOrNull() ?: continue
            if (fallback == null) {
                fallback = loc
            } else {
                val timeDiff = loc.time - fallback.time
                if (timeDiff > 60_000L || (kotlin.math.abs(timeDiff) <= 60_000L && effectiveAccuracy(loc) < effectiveAccuracy(fallback))) {
                    fallback = loc
                }
            }
        }
        return fallback?.let { NativeLocationResult(it.latitude, it.longitude, it.accuracy) }
    }

    private fun effectiveAccuracy(loc: Location): Float =
        if (loc.hasAccuracy()) loc.accuracy else Float.MAX_VALUE

    @SuppressLint("MissingPermission")
    private suspend fun queryProvidersConcurrently(
        lm: LocationManager,
        providers: List<String>,
        timeoutMs: Long
    ): Location? = withTimeoutOrNull(timeoutMs) {
        coroutineScope {
            val channel = Channel<Location?>(providers.size)
            val jobs = mutableListOf<Job>()
            for (provider in providers) {
                jobs += launch {
                    val loc = runCatching { requestSingleLocation(lm, provider) }.getOrNull()
                    channel.trySend(loc)
                }
            }

            var bestFresh: Location? = null
            var remaining = providers.size
            val totalDeadline = System.currentTimeMillis() + timeoutMs
            var graceDeadline: Long? = null

            while (remaining > 0) {
                val now = System.currentTimeMillis()
                val waitLimit = if (graceDeadline != null) {
                    (minOf(graceDeadline, totalDeadline) - now).coerceAtLeast(1L)
                } else {
                    (totalDeadline - now).coerceAtLeast(1L)
                }

                val received = if (graceDeadline != null) {
                    var timedOut = false
                    val v = withTimeoutOrNull(waitLimit) { channel.receive() }
                    if (v == null && graceDeadline <= System.currentTimeMillis()) {
                        timedOut = true
                    }
                    if (timedOut) break
                    v
                } else {
                    channel.receive()
                }
                remaining--

                if (received != null) {
                    if (bestFresh == null || effectiveAccuracy(received) < effectiveAccuracy(bestFresh)) {
                        bestFresh = received
                    }
                    if (received.hasAccuracy() && received.accuracy <= 250f) {
                        break
                    }
                    if (graceDeadline == null && remaining > 0) {
                        graceDeadline = System.currentTimeMillis() + 2000L
                    }
                }
            }

            jobs.forEach { it.cancel() }
            channel.close()
            bestFresh
        }
    }

    @SuppressLint("MissingPermission")
    private suspend fun requestSingleLocation(
        lm: LocationManager,
        provider: String
    ): Location? = suspendCancellableCoroutine { cont ->
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val signal = CancellationSignal()
            cont.invokeOnCancellation { signal.cancel() }
            try {
                lm.getCurrentLocation(
                    provider,
                    signal,
                    appContext.mainExecutor
                ) { location ->
                    if (cont.isActive) cont.resume(location)
                }
            } catch (_: SecurityException) {
                if (cont.isActive) cont.resume(null)
            } catch (_: Exception) {
                if (cont.isActive) cont.resume(null)
            }
        } else {
            val listener = object : LocationListener {
                override fun onLocationChanged(location: Location) {
                    runCatching { lm.removeUpdates(this) }
                    if (cont.isActive) cont.resume(location)
                }

                @Deprecated("Deprecated in API 29")
                override fun onStatusChanged(p: String?, status: Int, extras: android.os.Bundle?) {}
                override fun onProviderEnabled(p: String) {}
                override fun onProviderDisabled(p: String) {}
            }
            cont.invokeOnCancellation { runCatching { lm.removeUpdates(listener) } }
            try {
                @Suppress("DEPRECATION")
                lm.requestSingleUpdate(provider, listener, Looper.getMainLooper())
            } catch (_: SecurityException) {
                if (cont.isActive) cont.resume(null)
            } catch (_: Exception) {
                if (cont.isActive) cont.resume(null)
            }
        }
    }

    suspend fun reverseGeocodeNative(
        lat: Double,
        lon: Double,
        timeoutMs: Long = 4000L
    ): ReverseGeocodeResult? {
        if (!Geocoder.isPresent()) return null
        val geocoder = Geocoder(appContext, Locale.SIMPLIFIED_CHINESE)

        val addresses: List<Address>? = withTimeoutOrNull(timeoutMs) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                suspendCancellableCoroutine { cont ->
                    try {
                        geocoder.getFromLocation(lat, lon, 3, object : Geocoder.GeocodeListener {
                            override fun onGeocode(results: MutableList<Address>) {
                                if (cont.isActive) cont.resume(results)
                            }

                            override fun onError(errorMessage: String?) {
                                if (cont.isActive) cont.resume(null)
                            }
                        })
                    } catch (_: Exception) {
                        if (cont.isActive) cont.resume(null)
                    }
                }
            } else {
                withContext(Dispatchers.IO) {
                    runCatching {
                        @Suppress("DEPRECATION")
                        geocoder.getFromLocation(lat, lon, 3)
                    }.getOrNull()
                }
            }
        }

        val addr = addresses
            ?.firstOrNull { !it.subLocality.isNullOrBlank() }
            ?: addresses?.firstOrNull()
            ?: return null

        val country = addr.countryName?.trim().orEmpty()
        var province = addr.adminArea?.trim().orEmpty()
        var city = addr.locality?.trim().orEmpty()
        var district = addr.subLocality?.trim().orEmpty()
            .ifEmpty { addr.subAdminArea?.trim().orEmpty() }

        val thoroughfare = addr.thoroughfare?.trim().orEmpty()
        val feature = addr.featureName?.trim().orEmpty()
        var street = when {
            thoroughfare.isNotEmpty() -> thoroughfare
            feature.isNotEmpty() &&
                !Regex("^\\d+$").matches(feature) &&
                feature != district &&
                feature != city &&
                feature != province -> feature
            else -> ""
        }

        // 直辖市在部分 ROM 上 locality 为空或误填成区县
        val isMunicipality = Regex("^(北京|上海|天津|重庆)市?$").matches(province)
        if (isMunicipality) {
            if (city.isNotEmpty() && city != province && Regex("(区|县|新区)$").containsMatchIn(city)) {
                if (district.isEmpty()) district = city
                city = province
            } else if (city.isEmpty()) {
                city = province
            }
        } else if (city.isEmpty() && province.isNotEmpty()) {
            city = province
        }

        if (district.isEmpty() || city.isEmpty()) {
            val line = addr.getAddressLine(0)?.trim().orEmpty()
            if (line.isNotEmpty()) {
                val parsed = GeocodingApi.parseChineseAddressLine(line)
                if (province.isEmpty()) province = parsed.province
                if (city.isEmpty() || (city == province && parsed.city.isNotEmpty())) city = parsed.city
                if (district.isEmpty()) district = parsed.district
                if (street.isEmpty()) street = parsed.street
            }
        }

        var displayName = GeocodingApi.formatGeoDisplayName(province, city, district, street)
        if (displayName.isNotEmpty() &&
            country.isNotEmpty() &&
            !Regex("中国|中华人民共和国").containsMatchIn(country) &&
            country !in displayName
        ) {
            displayName = "$displayName · $country"
        }

        return if (displayName.isNotEmpty()) {
            ReverseGeocodeResult(
                province = province,
                city = city,
                district = district,
                street = street,
                displayName = displayName
            )
        } else {
            null
        }
    }
}
