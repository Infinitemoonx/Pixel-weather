package com.pixel.meteo

import com.pixel.meteo.core.format.WeatherFormatter
import com.pixel.meteo.domain.model.TempUnit
import com.pixel.meteo.domain.model.TimeFormat
import com.pixel.meteo.domain.model.WindUnit
import org.junit.Assert.assertEquals
import org.junit.Test

class WeatherFormatterTest {

    @Test
    fun `temperature formatting supports celsius and fahrenheit`() {
        assertEquals("20°C", WeatherFormatter.formatTemp(20.0, TempUnit.C))
        assertEquals("68°F", WeatherFormatter.formatTemp(20.0, TempUnit.F))
        assertEquals("20°", WeatherFormatter.formatTemp(20.4, TempUnit.C, withUnit = false))
    }

    @Test
    fun `wind speed supports all five units`() {
        assertEquals("36 km/h", WeatherFormatter.formatWindSpeed(36.0, WindUnit.KMH))
        assertEquals("10.0 m/s", WeatherFormatter.formatWindSpeed(36.0, WindUnit.MS))
        assertEquals("22 mph", WeatherFormatter.formatWindSpeed(36.0, WindUnit.MPH))
        assertEquals("19 kt", WeatherFormatter.formatWindSpeed(36.0, WindUnit.KN))
        assertEquals("5级", WeatherFormatter.formatWindSpeed(36.0, WindUnit.BFT))
    }

    @Test
    fun `clock formatting and shortCityName handle districts`() {
        assertEquals("00:05", WeatherFormatter.formatClockHM(0, 5, TimeFormat.H24))
        assertEquals("12:05 AM", WeatherFormatter.formatClockHM(0, 5, TimeFormat.H12))
        assertEquals("1:30 PM", WeatherFormatter.formatClockHM(13, 30, TimeFormat.H12))

        assertEquals("海淀区", WeatherFormatter.shortCityName("北京市 · 海淀区 · 中关村"))
        assertEquals("海淀区", WeatherFormatter.shortCityName("北京市 · 海淀区 · 紫竹院街道"))
        assertEquals("昆山市", WeatherFormatter.shortCityName("苏州市 · 昆山市 · 玉山镇"))
        assertEquals("温岭市", WeatherFormatter.shortCityName("台州市 · 温岭市"))
        assertEquals("中牟县", WeatherFormatter.shortCityName("郑州市 · 中牟县 · 广惠街街道"))
        assertEquals("北京市", WeatherFormatter.shortCityName("北京市"))
        assertEquals("东京", WeatherFormatter.shortCityName("东京 · 日本"))
    }
}
