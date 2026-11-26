package com.pixel.meteo.data.remote

import com.pixel.meteo.core.format.WeatherFormatter
import com.pixel.meteo.data.city.BuiltinCities
import com.pixel.meteo.domain.model.CitySearchResult
import com.pixel.meteo.domain.model.DataSource
import com.pixel.meteo.domain.model.ReverseGeocodeResult
import com.pixel.meteo.domain.model.UserSettings
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.util.Locale
import kotlin.math.hypot

class GeocodingApi(private val httpClient: HttpClient) {

    private fun enc(s: String): String = URLEncoder.encode(s, StandardCharsets.UTF_8.name())

    fun formatGeoDisplayName(province: String, city: String, district: String, street: String): String {
        val parts = mutableListOf<String>()
        val base = city.ifEmpty { province }
        if (base.isNotEmpty()) parts += base
        if (district.isNotEmpty() && district != base) parts += district
        if (street.isNotEmpty() && street != district && street != base) parts += street
        return parts.joinToString(" · ")
    }

    suspend fun unifiedCitySearch(query: String, settings: UserSettings): List<CitySearchResult> {
        val q = query.trim()
        if (q.isEmpty()) return emptyList()

        val localMatches = BuiltinCities.searchBuiltinCities(q)
        val merged = localMatches.toMutableList()
        val seenKeys = localMatches.map { c ->
            String.format(Locale.US, "%s:%.1f:%.1f", WeatherFormatter.shortCityName(c.name), c.latitude, c.longitude)
        }.toMutableSet()

        fun pushUnique(item: CitySearchResult) {
            if (item.name.isBlank() || !item.latitude.isFinite() || !item.longitude.isFinite()) return
            val dup = merged.any { m ->
                BuiltinCities.normalizeCityToken(m.name) == BuiltinCities.normalizeCityToken(item.name) &&
                    hypot(m.latitude - item.latitude, m.longitude - item.longitude) < 0.35
            }
            val key = String.format(
                Locale.US,
                "%s:%.1f:%.1f",
                WeatherFormatter.shortCityName(item.name),
                item.latitude,
                item.longitude
            )
            if (!dup && seenKeys.add(key)) {
                merged += item
            }
        }

        try {
            when {
                settings.dataSource == DataSource.QWEATHER &&
                    settings.qweatherHost.isNotBlank() &&
                    settings.qweatherKey.isNotBlank() -> {
                    val host = settings.qweatherHost
                        .replace(Regex("^https?://", RegexOption.IGNORE_CASE), "")
                        .trimEnd('/')
                    val url = "https://$host/geo/v2/city/lookup?location=${enc(q)}&number=6&lang=zh"
                    val json = httpClient.getJsonObject(
                        url = url,
                        headers = mapOf("X-QW-Api-Key" to settings.qweatherKey.trim()),
                        timeoutMs = 4500L
                    )
                    if (json["code"].strOrNull() == "200") {
                        json["location"].asArrOrNull()?.forEach { el ->
                            val loc = el.asObjOrNull() ?: return@forEach
                            val name = loc["name"].strOrNull() ?: return@forEach
                            val lat = loc["lat"].strOrNull()?.toDoubleOrNull() ?: loc["lat"].dblOrNull() ?: return@forEach
                            val lon = loc["lon"].strOrNull()?.toDoubleOrNull() ?: loc["lon"].dblOrNull() ?: return@forEach
                            pushUnique(
                                CitySearchResult(
                                    name = name,
                                    admin1 = loc["adm1"].strOrNull().orEmpty(),
                                    country = loc["country"].strOrNull().orEmpty(),
                                    latitude = lat,
                                    longitude = lon
                                )
                            )
                        }
                    }
                }
                settings.dataSource == DataSource.QQ -> {
                    val url = "https://wis.qq.com/city/like?source=pc&city=${enc(q)}"
                    val json = httpClient.getJsonObject(url, timeoutMs = 4000L)
                    json["data"].asObjOrNull()?.values?.forEach { entryEl ->
                        val parts = entryEl.strOrNull().orEmpty().split(",").map { it.trim() }
                        val prov = parts.getOrNull(0).orEmpty()
                        val city = parts.getOrNull(1).orEmpty().ifEmpty { prov }
                        val county = parts.getOrNull(2).orEmpty()
                        val display = county.ifEmpty { city }
                        val known = BuiltinCities.findBuiltinChinaCity(35.0, 105.0, city)
                            ?: BuiltinCities.findBuiltinChinaCity(35.0, 105.0, prov)
                        if (known != null) {
                            pushUnique(
                                CitySearchResult(
                                    name = display,
                                    admin1 = prov,
                                    country = "中国",
                                    latitude = known.lat,
                                    longitude = known.lon,
                                    qqProvince = prov,
                                    qqCity = city
                                )
                            )
                        }
                    }
                }
                settings.dataSource == DataSource.OPENMETEO || merged.isEmpty() -> {
                    val url = "${BuiltinCities.GEOCODING_API}?name=${enc(q)}&count=6&language=zh&format=json"
                    val json = httpClient.getJsonObject(
                        url = url,
                        timeoutMs = if (settings.dataSource == DataSource.OPENMETEO) 5000L else 2500L
                    )
                    json["results"].asArrOrNull()?.forEach { el ->
                        val obj = el.asObjOrNull() ?: return@forEach
                        val name = obj["name"].strOrNull() ?: return@forEach
                        val lat = obj["latitude"].dblOrNull() ?: return@forEach
                        val lon = obj["longitude"].dblOrNull() ?: return@forEach
                        pushUnique(
                            CitySearchResult(
                                name = name,
                                admin1 = obj["admin1"].strOrNull().orEmpty(),
                                country = obj["country"].strOrNull().orEmpty(),
                                latitude = lat,
                                longitude = lon
                            )
                        )
                    }
                }
            }
        } catch (_: Exception) {
            // 保留本地匹配结果
        }

        return merged.take(8)
    }

    suspend fun reverseGeocodeDetailed(
        lat: Double,
        lon: Double,
        settings: UserSettings
    ): ReverseGeocodeResult? {
        if (settings.dataSource == DataSource.QWEATHER &&
            settings.qweatherHost.isNotBlank() &&
            settings.qweatherKey.isNotBlank()
        ) {
            try {
                val host = settings.qweatherHost
                    .replace(Regex("^https?://", RegexOption.IGNORE_CASE), "")
                    .trimEnd('/')
                val url = String.format(Locale.US, "https://%s/geo/v2/city/lookup?location=%.2f,%.2f&lang=zh", host, lon, lat)
                val data = httpClient.getJsonObject(
                    url = url,
                    headers = mapOf("X-QW-Api-Key" to settings.qweatherKey.trim()),
                    timeoutMs = 4000L
                )
                val loc = data["location"].asArrOrNull()?.firstOrNull().asObjOrNull()
                val name = loc?.get("name").strOrNull()
                if (loc != null && !name.isNullOrBlank()) {
                    val adm1 = loc["adm1"].strOrNull().orEmpty()
                    val adm2 = loc["adm2"].strOrNull().orEmpty()
                    val country = loc["country"].strOrNull().orEmpty()
                    val city = adm2.ifEmpty { name }
                    val district = if (name != adm2) name else ""
                    val displayName = if (country.isNotEmpty() && country != "中国") {
                        "$name · $country"
                    } else {
                        formatGeoDisplayName(adm1, city, district, "").ifEmpty { name }
                    }
                    return ReverseGeocodeResult(adm1, city, district, "", displayName)
                }
            } catch (_: Exception) {
                // fallback
            }
        }

        var province = ""
        var city = ""
        var district = ""
        var street = ""
        var country = ""

        // 1) BigDataCloud 免 Key 逆地理编码
        try {
            val bdcUrl = String.format(
                Locale.US,
                "https://api.bigdatacloud.net/data/reverse-geocode-client?latitude=%.5f&longitude=%.5f&localityLanguage=zh-Hans",
                lat,
                lon
            )
            val bdc = httpClient.getJsonObject(bdcUrl, timeoutMs = 4500L)
            country = bdc["countryName"].strOrNull().orEmpty()
            province = bdc["principalSubdivision"].strOrNull().orEmpty()
            city = bdc["city"].strOrNull().orEmpty().ifEmpty { province }
            val locality = bdc["locality"].strOrNull().orEmpty()
            if (locality.isNotEmpty() && locality != city) {
                district = locality
            }
            val admins = bdc["localityInfo"].asObjOrNull()?.get("administrative").asArrOrNull()
            if (admins != null) {
                for (i in admins.size - 1 downTo 0) {
                    val nm = admins[i].asObjOrNull()?.get("name").strOrNull()?.trim().orEmpty()
                    if (nm.isNotEmpty() &&
                        nm != country &&
                        nm != province &&
                        nm != city &&
                        nm != district &&
                        nm != "中华人民共和国" &&
                        nm != "中国"
                    ) {
                        street = nm
                        break
                    }
                }
            }
        } catch (_: Exception) {
            // fallback Nominatim
        }

        // 2) 若尚未拿到街道或区县，使用 Nominatim 补齐
        if (street.isEmpty() || district.isEmpty()) {
            try {
                val url = String.format(
                    Locale.US,
                    "%s?format=jsonv2&lat=%.5f&lon=%.5f&zoom=16&accept-language=zh-CN",
                    BuiltinCities.NOMINATIM_REVERSE_API,
                    lat,
                    lon
                )
                val data = httpClient.getJsonObject(url, timeoutMs = 3200L)
                val addr = data["address"].asObjOrNull()
                if (addr != null) {
                    if (country.isEmpty()) country = addr["country"].strOrNull().orEmpty()
                    if (province.isEmpty()) province = addr["state"].strOrNull() ?: addr["province"].strOrNull().orEmpty()
                    if (city.isEmpty()) {
                        city = addr["city"].strOrNull()
                            ?: addr["town"].strOrNull()
                            ?: addr["state"].strOrNull()
                            ?: addr["country"].strOrNull()
                            ?: ""
                    }
                    if (district.isEmpty()) {
                        district = addr["city_district"].strOrNull()
                            ?: addr["district"].strOrNull()
                            ?: addr["county"].strOrNull()
                            ?: ""
                    }
                    if (street.isEmpty()) {
                        street = addr["suburb"].strOrNull()
                            ?: addr["neighbourhood"].strOrNull()
                            ?: addr["road"].strOrNull()
                            ?: addr["village"].strOrNull()
                            ?: ""
                    }
                }
            } catch (_: Exception) {
                // ignore
            }
        }

        var displayName = formatGeoDisplayName(province, city, district, street)
        if (displayName.isNotEmpty() &&
            country.isNotEmpty() &&
            !Regex("中国|中华人民共和国").containsMatchIn(country) &&
            country !in displayName
        ) {
            displayName = "$displayName · $country"
        }
        if (displayName.isEmpty()) {
            displayName = BuiltinCities.findNearestBuiltinCity(lat, lon, 1.2).orEmpty()
        }
        return if (displayName.isNotEmpty()) {
            ReverseGeocodeResult(province, city, district, street, displayName)
        } else {
            null
        }
    }
}
