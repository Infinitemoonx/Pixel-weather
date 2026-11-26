package com.pixel.meteo.core.format

import com.pixel.meteo.domain.calc.WeatherUtils
import com.pixel.meteo.domain.model.HourlySlice
import com.pixel.meteo.domain.model.TempUnit
import com.pixel.meteo.domain.model.TimeFormat
import com.pixel.meteo.domain.model.WindUnit
import java.time.Instant
import java.time.ZoneId
import java.util.Locale
import kotlin.math.roundToInt

object WeatherFormatter {
    private val COUNTY_SUFFIX_REGEX = Regex("(区|县|旗|盟|自治州|特区|林区)$")
    private val TOWN_SUFFIX_REGEX = Regex("(街道|镇|乡|苏木)$")
    private val CJK_REGEX = Regex(".*[\\u4e00-\\u9fa5].*")

    fun shortCityName(name: String?): String {
        if (name.isNullOrBlank()) return "北京市"
        val parts = name.trim().split(Regex("\\s*·\\s*")).filter { it.isNotEmpty() }
        if (parts.size >= 2) {
            val countyPart = parts.drop(1).firstOrNull { COUNTY_SUFFIX_REGEX.containsMatchIn(it) }
            if (countyPart != null) return countyPart
            if (parts[1].endsWith("市")) return parts[1]
            val townPart = parts.drop(1).firstOrNull { TOWN_SUFFIX_REGEX.containsMatchIn(it) }
            if (townPart != null) return townPart
            val citySuffix = parts.drop(1).firstOrNull { CJK_REGEX.matches(it) }
            if (citySuffix != null && parts[0] == "中国") return citySuffix
        }
        return parts.firstOrNull() ?: "北京市"
    }

    fun convertTemp(tempC: Double, unit: TempUnit): Double {
        if (!tempC.isFinite()) return 0.0
        return if (unit == TempUnit.F) (tempC * 9.0) / 5.0 + 32.0 else tempC
    }

    fun getTempUnitSymbol(unit: TempUnit): String =
        if (unit == TempUnit.F) "°F" else "°C"

    fun formatTemp(
        tempC: Double,
        unit: TempUnit = TempUnit.C,
        decimals: Int = 0,
        withUnit: Boolean = true
    ): String {
        val v = convertTemp(tempC, unit)
        val numStr = if (decimals > 0) {
            String.format(Locale.US, "%.${decimals}f", v)
        } else {
            v.roundToInt().toString()
        }
        return if (withUnit) "$numStr${getTempUnitSymbol(unit)}" else "$numStr°"
    }

    fun formatWindSpeed(kmh: Double, unit: WindUnit = WindUnit.KMH): String {
        val v = if (kmh.isFinite()) kmh else 0.0
        return when (unit) {
            WindUnit.MS -> String.format(Locale.US, "%.1f m/s", v / 3.6)
            WindUnit.MPH -> "${(v * 0.621371).roundToInt()} mph"
            WindUnit.KN -> "${(v * 0.539957).roundToInt()} kt"
            WindUnit.BFT -> "${WeatherUtils.getWindBeaufortLevel(v)}级"
            WindUnit.KMH -> "${v.roundToInt()} km/h"
        }
    }

    fun formatClockHM(hours: Int, minutes: Int, timeFormat: TimeFormat = TimeFormat.H24): String {
        val h = ((hours % 24) + 24) % 24
        val m = minutes.coerceIn(0, 59)
        return if (timeFormat == TimeFormat.H12) {
            val period = if (h >= 12) "PM" else "AM"
            val h12 = if (h % 12 == 0) 12 else h % 12
            String.format(Locale.US, "%d:%02d %s", h12, m, period)
        } else {
            String.format(Locale.US, "%02d:%02d", h, m)
        }
    }

    fun formatTimeStr(hhmmStr: String?, timeFormat: TimeFormat = TimeFormat.H24): String {
        if (hhmmStr.isNullOrBlank() || ":" !in hhmmStr) return "--:--"
        val parts = hhmmStr.split(":")
        val hh = parts.getOrNull(0)?.toIntOrNull() ?: return "--:--"
        val mm = parts.getOrNull(1)?.toIntOrNull() ?: return "--:--"
        return formatClockHM(hh, mm, timeFormat)
    }

    fun formatHourOnly(hourNum: Int, timeFormat: TimeFormat = TimeFormat.H24): String {
        val h = ((hourNum % 24) + 24) % 24
        return if (timeFormat == TimeFormat.H12) {
            val period = if (h >= 12) "PM" else "AM"
            val h12 = if (h % 12 == 0) 12 else h % 12
            "$h12$period"
        } else {
            String.format(Locale.US, "%02d:00", h)
        }
    }

    fun formatSliceLabel(slice: HourlySlice?, timeFormat: TimeFormat = TimeFormat.H24): String {
        if (slice == null || slice.isLive) return "LIVE 实时"
        val hhmm = if (slice.time.length >= 16) slice.time.substring(11, 16) else "--:--"
        return "${formatTimeStr(hhmm, timeFormat)} (+${slice.offset}h)"
    }

    fun formatSyncTime(epochMs: Long?, timeFormat: TimeFormat = TimeFormat.H24): String {
        if (epochMs == null) return "--:--"
        val zdt = Instant.ofEpochMilli(epochMs).atZone(ZoneId.systemDefault())
        return formatClockHM(zdt.hour, zdt.minute, timeFormat)
    }
}
