package com.pixel.meteo

import com.pixel.meteo.data.city.BuiltinCities
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BuiltinCitiesTest {

    @Test
    fun `findBuiltinChinaCity matches domestic cities and rejects overseas`() {
        val bj = BuiltinCities.findBuiltinChinaCity(39.9042, 116.4074, "北京市")
        assertNotNull(bj)
        assertEquals("北京市", bj?.city)

        val shByCoord = BuiltinCities.findBuiltinChinaCity(31.23, 121.47, "")
        assertNotNull(shByCoord)
        assertEquals("上海市", shByCoord?.city)

        val london = BuiltinCities.findBuiltinChinaCity(51.5074, -0.1278, "伦敦")
        assertNull(london)
    }

    @Test
    fun `searchBuiltinCities supports chinese and pinyin aliases`() {
        val byPinyin = BuiltinCities.searchBuiltinCities("bj")
        assertTrue(byPinyin.any { it.name == "北京市" })

        val byChinese = BuiltinCities.searchBuiltinCities("杭州")
        assertTrue(byChinese.any { it.name == "杭州" && it.qqProvince == "浙江省" })

        val tokyo = BuiltinCities.searchBuiltinCities("tokyo")
        assertTrue(tokyo.any { it.name == "东京" })
    }

    @Test
    fun `findBuiltinChinaCityByName does not fall back to nearby cities`() {
        assertNull(BuiltinCities.findBuiltinChinaCityByName("潍坊市"))
        val hz = BuiltinCities.findBuiltinChinaCityByName("杭州市")
        assertNotNull(hz)
        assertEquals("浙江省", hz?.province)
        assertEquals("杭州市", hz?.city)
    }

    @Test
    fun `findNearestBuiltinCity formats foreign city with country`() {
        val nearTokyo = BuiltinCities.findNearestBuiltinCity(35.68, 139.65)
        assertEquals("东京 · 日本", nearTokyo)
    }
}
