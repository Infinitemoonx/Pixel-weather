package com.pixel.meteo

import com.pixel.meteo.domain.calc.WeatherUtils
import com.pixel.meteo.domain.model.BuffKind
import com.pixel.meteo.domain.model.DailyForecastItem
import com.pixel.meteo.domain.model.HomeModuleId
import com.pixel.meteo.domain.model.HourlySlice
import com.pixel.meteo.domain.model.LightPhase
import com.pixel.meteo.domain.model.WeatherExtras
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class WeatherUtilsTest {

    @Test
    fun `cma metno qweather code mappings match js reference`() {
        assertEquals(0, WeatherUtils.cmaCodeToWmo("00"))
        assertEquals(2, WeatherUtils.cmaCodeToWmo("1"))
        assertEquals(95, WeatherUtils.cmaCodeToWmo("04"))
        assertEquals(71, WeatherUtils.cmaCodeToWmo("14"))
        assertEquals(65, WeatherUtils.cmaCodeToWmo("10"))
        assertEquals(45, WeatherUtils.cmaCodeToWmo("53"))

        assertEquals(0, WeatherUtils.metNoSymbolToWmo("clearsky_day"))
        assertEquals(2, WeatherUtils.metNoSymbolToWmo("partlycloudy_night"))
        assertEquals(95, WeatherUtils.metNoSymbolToWmo("heavyrainshowersandthunder_day"))
        assertEquals(71, WeatherUtils.metNoSymbolToWmo("lightsleet_night"))
        assertEquals(51, WeatherUtils.metNoSymbolToWmo("lightrain"))

        assertEquals(0, WeatherUtils.qweatherIconToWmo("100"))
        assertEquals(2, WeatherUtils.qweatherIconToWmo("102"))
        assertEquals(95, WeatherUtils.qweatherIconToWmo("302"))
        assertEquals(65, WeatherUtils.qweatherIconToWmo("310"))
        assertEquals(71, WeatherUtils.qweatherIconToWmo("401"))
        assertEquals(45, WeatherUtils.qweatherIconToWmo("501"))
    }

    @Test
    fun `wind beaufort and qq wind parsing work accurately`() {
        assertEquals(0, WeatherUtils.getWindBeaufortLevel(1.0))
        assertEquals(3, WeatherUtils.getWindBeaufortLevel(15.0))
        assertEquals(12, WeatherUtils.getWindBeaufortLevel(120.0))

        assertEquals(15.0, WeatherUtils.qqWindPowerToKmh("3级"), 0.01)
        assertEquals(24.0, WeatherUtils.qqWindPowerToKmh("3-4级"), 0.01)
        assertEquals(9.0, WeatherUtils.qqWindPowerToKmh("<=3级"), 0.01)
        assertEquals(180.0, WeatherUtils.qqWindDirToDeg("南风"), 0.01)
        assertEquals(315.0, WeatherUtils.qqWindDirToDeg("7"), 0.01)
    }

    @Test
    fun `solar lighting and sunrise sunset format are valid`() {
        assertEquals(LightPhase.DAY, WeatherUtils.classifyLightPhase(20.0, true))
        assertEquals(LightPhase.DAWN, WeatherUtils.classifyLightPhase(0.0, true))
        assertEquals(LightPhase.DUSK, WeatherUtils.classifyLightPhase(-3.0, false))
        assertEquals(LightPhase.NIGHT, WeatherUtils.classifyLightPhase(-12.0, false))

        val sun = WeatherUtils.calcSunriseSunset(39.9042, 116.4074, 28800, "2026-06-21")
        assertTrue(sun.sunrise.startsWith("2026-06-21T0"))
        assertTrue(sun.sunset.startsWith("2026-06-21T1"))
    }

    @Test
    fun `moon phase apparent temp dew point and uv estimation stay in range`() {
        val moon = WeatherUtils.calcMoonPhase(1767225600000L)
        assertTrue(moon.illumination in 0..100)
        assertTrue(moon.fraction in 0.0..1.0)

        val app = WeatherUtils.calcApparentTemp(25.0, 60.0, 10.0)
        assertTrue(app in 20.0..32.0)

        val dew = WeatherUtils.calcDewPoint(25.0, 60.0)
        assertTrue(dew in 15.0..18.5)

        assertEquals(0, WeatherUtils.estimateUvIndex(-5.0, 0))
        assertTrue(WeatherUtils.estimateUvIndex(60.0, 0) > WeatherUtils.estimateUvIndex(60.0, 65))
    }

    @Test
    fun `rpg buffs and aqi uv tiers trigger expected entries`() {
        assertEquals("优", WeatherUtils.getAqiMeta(35).label)
        assertEquals("轻度污染", WeatherUtils.getAqiMeta(120).label)
        assertEquals("很强", WeatherUtils.getUvMeta(9.0).label)

        val slice = HourlySlice(
            isLive = true,
            offset = 0,
            time = "2026-11-26T12:00",
            utcMs = 1795665600000L,
            sunriseStr = "07:05",
            sunsetStr = "16:55",
            solarAltDeg = 28.0,
            lightPhase = LightPhase.DAY,
            daylight = 1.0,
            isOvercast = false,
            label = "LIVE 实时",
            temp = 2.0,
            apparent = 0.0,
            humidity = 75.0,
            weatherCode = 61,
            isDay = 1,
            windSpeed = 42.0,
            windDir = 0.0,
            precip = 1.2,
            rain = 1.2,
            snowfall = 0.0,
            precipProb = 80.0
        )
        val daily = DailyForecastItem(
            date = "2026-11-26",
            weatherCode = 61,
            tempMax = 14.0,
            tempMin = 1.0,
            precipProbMax = 80.0,
            windSpeedMax = 42.0,
            sunrise = "2026-11-26T07:05",
            sunset = "2026-11-26T16:55"
        )
        val extras = WeatherExtras(aqi = 145, uvIndex = 7.0)
        val buffs = WeatherUtils.buildRpgBuffs(slice, daily, extras)

        assertTrue(buffs.any { it.id == "armor" && it.kind == BuffKind.WARN })
        assertTrue(buffs.any { it.id == "rain" && it.kind == BuffKind.WARN })
        assertTrue(buffs.any { it.id == "wind" && it.kind == BuffKind.DEBUFF })
        assertTrue(buffs.any { it.id == "uv" })
        assertTrue(buffs.any { it.id == "aqi" && it.kind == BuffKind.DEBUFF })
        assertTrue(buffs.any { it.id == "span" })
    }

    @Test
    fun `home module order normalize and move work reliably`() {
        assertEquals(HomeModuleId.DEFAULT_ORDER, HomeModuleId.normalizeOrder(emptyList()))

        val partial = listOf(HomeModuleId.DAILY, HomeModuleId.DAILY, HomeModuleId.ASTRO)
        assertEquals(
            listOf(
                HomeModuleId.DAILY,
                HomeModuleId.ASTRO,
                HomeModuleId.RPG_BUFFS,
                HomeModuleId.HOURLY,
                HomeModuleId.METRICS
            ),
            HomeModuleId.normalizeOrder(partial)
        )

        val movedDown = HomeModuleId.moveItem(HomeModuleId.DEFAULT_ORDER, 0, 2)
        assertEquals(
            listOf(
                HomeModuleId.HOURLY,
                HomeModuleId.DAILY,
                HomeModuleId.RPG_BUFFS,
                HomeModuleId.ASTRO,
                HomeModuleId.METRICS
            ),
            movedDown
        )

        val movedUp = HomeModuleId.moveItem(movedDown, 4, 1)
        assertEquals(
            listOf(
                HomeModuleId.HOURLY,
                HomeModuleId.METRICS,
                HomeModuleId.DAILY,
                HomeModuleId.RPG_BUFFS,
                HomeModuleId.ASTRO
            ),
            movedUp
        )

        assertEquals(HomeModuleId.DEFAULT_ORDER, HomeModuleId.moveItem(HomeModuleId.DEFAULT_ORDER, -1, 2))
        assertEquals(HomeModuleId.DEFAULT_ORDER, HomeModuleId.moveItem(HomeModuleId.DEFAULT_ORDER, 0, 9))
    }
}
