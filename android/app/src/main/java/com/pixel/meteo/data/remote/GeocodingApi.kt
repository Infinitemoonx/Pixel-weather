package com.pixel.meteo.data.remote

import com.pixel.meteo.core.format.WeatherFormatter
import com.pixel.meteo.data.city.BuiltinCities
import com.pixel.meteo.domain.model.CitySearchResult
import com.pixel.meteo.domain.model.DataSource
import com.pixel.meteo.domain.model.GeoInfo
import com.pixel.meteo.domain.model.ReverseGeocodeResult
import com.pixel.meteo.domain.model.UserSettings
import kotlinx.serialization.json.JsonObject
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.util.Locale
import kotlin.math.hypot

class GeocodingApi(
    private val httpClient: HttpClient,
    private val nativeGeocoder: (suspend (Double, Double) -> ReverseGeocodeResult?)? = null
) {

    private fun enc(s: String): String = URLEncoder.encode(s, StandardCharsets.UTF_8.name())

    fun formatGeoDisplayName(province: String, city: String, district: String, street: String): String =
        Companion.formatGeoDisplayName(province, city, district, street)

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

        // 1) 优先使用系统原生 Geocoder（无需海外请求，国内 ROM 支持良好）
        val native = runCatching { nativeGeocoder?.invoke(lat, lon) }.getOrNull()
        if (native != null) {
            province = native.province
            city = native.city
            district = native.district
            street = native.street
            if (native.displayName.contains(" · ")) {
                val last = native.displayName.substringAfterLast(" · ").trim()
                if (last.isNotEmpty() && last != province && last != city && last != district && last != street) {
                    country = last
                }
            }
        }

        // 2) 若尚未拿到城市或区县，使用 BigDataCloud 免 Key 逆地理编码补齐
        if (city.isEmpty() || district.isEmpty()) {
            try {
                val bdcUrl = String.format(
                    Locale.US,
                    "https://api.bigdatacloud.net/data/reverse-geocode-client?latitude=%.5f&longitude=%.5f&localityLanguage=zh-Hans",
                    lat,
                    lon
                )
                val bdc = httpClient.getJsonObject(bdcUrl, timeoutMs = 6000L)
                val (res, bdcCountry) = parseBigDataCloudResponse(bdc)
                if (country.isEmpty()) country = bdcCountry
                if (province.isEmpty()) province = res.province
                if (city.isEmpty() || (city == province && res.city.isNotEmpty() && res.city != province)) {
                    city = res.city
                }
                if (district.isEmpty()) district = res.district
                if (street.isEmpty()) street = res.street
            } catch (_: Exception) {
                // fallback Nominatim
            }
        }

        // 3) 若尚未拿到城市或区县，使用 Nominatim 补齐
        if (city.isEmpty() || district.isEmpty()) {
            try {
                val url = String.format(
                    Locale.US,
                    "%s?format=jsonv2&lat=%.5f&lon=%.5f&zoom=16&accept-language=zh-CN",
                    BuiltinCities.NOMINATIM_REVERSE_API,
                    lat,
                    lon
                )
                val data = httpClient.getJsonObject(url, timeoutMs = 5000L)
                val (res, nomCountry) = parseNominatimResponse(data)
                if (country.isEmpty()) country = nomCountry
                if (province.isEmpty()) province = res.province
                if (city.isEmpty() || (city == province && res.city.isNotEmpty() && res.city != province)) {
                    city = res.city
                }
                if (district.isEmpty()) district = res.district
                if (street.isEmpty()) street = res.street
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

    companion object {
        private val MUNICIPALITY_REGEX = Regex("^(北京|上海|天津|重庆)市?$")
        private val DISTRICT_SUFFIX_REGEX = Regex("(区|县|旗|新区|自治县|自治旗|特区|林区)$")
        private val CHINA_COUNTRY_REGEX = Regex("^(中国|中华人民共和国)$")

        fun formatGeoDisplayName(province: String, city: String, district: String, street: String): String {
            val parts = mutableListOf<String>()
            val base = city.ifEmpty { province }
            if (base.isNotEmpty()) parts += base
            if (district.isNotEmpty() && district != base) parts += district
            if (street.isNotEmpty() && street != district && street != base) parts += street
            return parts.joinToString(" · ")
        }

        internal fun parseChineseAddressLine(addressLine: String): GeoInfo {
            var s = addressLine.trim()
                .replace(Regex("^(中华人民共和国|中国)[\\s,，]*"), "")
                .trim()
            if (s.isEmpty()) return GeoInfo()

            // 1) 直辖市：北京市海淀区紫竹院街道...
            val muniMatch = Regex("^(北京|上海|天津|重庆)市?").find(s)
            if (muniMatch != null) {
                val muni = "${muniMatch.groupValues[1]}市"
                val rest = s.substring(muniMatch.range.last + 1).trimStart(' ', ',', '，')
                val distMatch = Regex("^([^省市区县旗盟\\s,，]{1,8}?(?:新区|自治县|自治旗|区|县|旗|市))").find(rest)
                val district = distMatch?.groupValues?.get(1).orEmpty()
                val afterDist = if (distMatch != null) rest.substring(distMatch.range.last + 1) else rest
                val streetMatch = Regex("^([^省市区县旗\\s,，]{1,12}?(?:街道|镇|乡|苏木))").find(afterDist)
                val street = streetMatch?.groupValues?.get(1).orEmpty()
                return GeoInfo(province = muni, city = muni, district = district, street = street)
            }

            // 2) 省 / 自治区 / 特别行政区
            val provMatch = Regex("^([^省市区县\\s,，]{2,10}?(?:省|自治区|特别行政区))").find(s)
            val province = provMatch?.groupValues?.get(1).orEmpty()
            var rest = if (provMatch != null) s.substring(provMatch.range.last + 1).trimStart(' ', ',', '，') else s

            val cityMatch = Regex("^([^省市盟\\s,，]{1,12}?(?:自治州|地区|盟|市))").find(rest)
            val city = cityMatch?.groupValues?.get(1).orEmpty()
            if (cityMatch != null) {
                rest = rest.substring(cityMatch.range.last + 1).trimStart(' ', ',', '，')
            }

            val distMatch = Regex("^([^省市区县旗\\s,，]{1,14}?(?:新区|自治县|自治旗|区|县|旗|市))").find(rest)
            val district = distMatch?.groupValues?.get(1).orEmpty().takeIf { it != city } ?: ""
            if (distMatch != null && district.isNotEmpty()) {
                rest = rest.substring(distMatch.range.last + 1).trimStart(' ', ',', '，')
            }

            val streetMatch = Regex("^([^省市区县旗\\s,，]{1,12}?(?:街道|镇|乡|苏木))").find(rest)
            val street = streetMatch?.groupValues?.get(1).orEmpty()

            return GeoInfo(
                province = province,
                city = city.ifEmpty { province },
                district = district,
                street = street
            )
        }

        internal fun parseBigDataCloudResponse(bdc: JsonObject): Pair<ReverseGeocodeResult, String> {
            val country = bdc["countryName"].strOrNull()?.trim().orEmpty()
            val principalSub = bdc["principalSubdivision"].strOrNull()?.trim().orEmpty()
            val bdcCity = bdc["city"].strOrNull()?.trim().orEmpty()
            val locality = bdc["locality"].strOrNull()?.trim().orEmpty()

            var admProvince = ""
            var admCity = ""
            var admDistrict = ""
            var admStreet = ""

            val admins = bdc["localityInfo"].asObjOrNull()?.get("administrative").asArrOrNull()
            if (admins != null) {
                for (el in admins) {
                    val obj = el.asObjOrNull() ?: continue
                    val nm = obj["name"].strOrNull()?.trim().orEmpty()
                    val level = obj["adminLevel"].intOrNull() ?: continue
                    if (nm.isEmpty() || nm == country || CHINA_COUNTRY_REGEX.matches(nm)) continue
                    when (level) {
                        4 -> if (admProvince.isEmpty()) admProvince = nm
                        5 -> if (admCity.isEmpty()) admCity = nm
                        6 -> if (admDistrict.isEmpty()) admDistrict = nm
                        else -> if (level >= 7) admStreet = nm
                    }
                }
            }

            val province = principalSub.ifEmpty { admProvince }
            val isMuni = MUNICIPALITY_REGEX.matches(province)
            val city = when {
                admCity.isNotEmpty() -> admCity
                isMuni -> province
                bdcCity.isNotEmpty() && !DISTRICT_SUFFIX_REGEX.containsMatchIn(bdcCity) -> bdcCity
                else -> province
            }
            val district = when {
                admDistrict.isNotEmpty() && admDistrict != city -> admDistrict
                locality.isNotEmpty() && locality != city && locality != province -> locality
                bdcCity.isNotEmpty() && bdcCity != city && bdcCity != province -> bdcCity
                else -> ""
            }
            val street = admStreet.takeIf {
                it.isNotEmpty() && it != province && it != city && it != district
            }.orEmpty()

            val displayName = formatGeoDisplayName(province, city, district, street)
            return ReverseGeocodeResult(province, city, district, street, displayName) to country
        }

        internal fun parseNominatimResponse(data: JsonObject): Pair<ReverseGeocodeResult, String> {
            val addr = data["address"].asObjOrNull()
            val country = addr?.get("country").strOrNull()?.trim().orEmpty()
            val countryCode = addr?.get("country_code").strOrNull()?.trim()?.lowercase().orEmpty()
            val isChina = countryCode == "cn" || CHINA_COUNTRY_REGEX.containsMatchIn(country) || "中国" in country

            var province = addr?.get("state").strOrNull()?.trim()
                ?: addr?.get("province").strOrNull()?.trim().orEmpty()
            var city = ""
            var district = ""
            var street = ""

            if (isChina) {
                val rawDisplay = data["display_name"].strOrNull().orEmpty()
                val tokens = rawDisplay.split(",")
                    .map { it.trim() }
                    .filter { it.isNotEmpty() && !CHINA_COUNTRY_REGEX.matches(it) && !Regex("^\\d{4,6}$").matches(it) }
                    .asReversed()

                for (tok in tokens) {
                    if (province.isEmpty() && (MUNICIPALITY_REGEX.matches(tok) || Regex("(省|自治区|特别行政区)$").containsMatchIn(tok))) {
                        province = tok
                        continue
                    }
                    if (MUNICIPALITY_REGEX.matches(tok)) {
                        if (province.isEmpty()) province = tok
                        if (city.isEmpty()) city = tok
                        continue
                    }
                    if (province.isNotEmpty() && MUNICIPALITY_REGEX.matches(province) && city.isEmpty()) {
                        city = province
                    }
                    if (city.isEmpty() && Regex("(市|自治州|地区|盟)$").containsMatchIn(tok) && tok != province) {
                        city = tok
                        continue
                    }
                    if (district.isEmpty() && Regex("(区|县|旗|新区|自治县|自治旗|市)$").containsMatchIn(tok) && tok != province && tok != city) {
                        district = tok
                        continue
                    }
                    if (street.isEmpty() && Regex("(街道|镇|乡|苏木)$").containsMatchIn(tok) && tok != district && tok != city) {
                        street = tok
                    }
                }
            }

            if (addr != null) {
                val rawAddrCity = addr["city"].strOrNull()?.trim().orEmpty()
                if (city.isEmpty()) {
                    if (isChina && DISTRICT_SUFFIX_REGEX.containsMatchIn(rawAddrCity)) {
                        if (district.isEmpty()) district = rawAddrCity
                    } else {
                        city = rawAddrCity.ifEmpty {
                            addr["town"].strOrNull()?.trim().orEmpty()
                        }
                    }
                }
                if (district.isEmpty()) {
                    district = addr["city_district"].strOrNull()?.trim()
                        ?: addr["district"].strOrNull()?.trim()
                        ?: addr["county"].strOrNull()?.trim()
                        ?: if (isChina && DISTRICT_SUFFIX_REGEX.containsMatchIn(rawAddrCity) && rawAddrCity != city) rawAddrCity else ""
                }
                if (city.isEmpty()) {
                    city = province.ifEmpty { country }
                }
                if (street.isEmpty()) {
                    street = addr["suburb"].strOrNull()?.trim()
                        ?: addr["neighbourhood"].strOrNull()?.trim()
                        ?: addr["town"].strOrNull()?.trim()?.takeIf { it != city && it != district }
                        ?: addr["road"].strOrNull()?.trim()
                        ?: addr["village"].strOrNull()?.trim()
                        ?: ""
                }
            }

            val displayName = formatGeoDisplayName(province, city, district, street)
            return ReverseGeocodeResult(province, city, district, street, displayName) to country
        }
    }
}
