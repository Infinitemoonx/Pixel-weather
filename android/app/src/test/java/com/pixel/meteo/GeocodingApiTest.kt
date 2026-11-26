package com.pixel.meteo

import com.pixel.meteo.data.remote.GeocodingApi
import com.pixel.meteo.data.remote.HttpClient
import com.pixel.meteo.domain.model.ReverseGeocodeResult
import com.pixel.meteo.domain.model.UserSettings
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test

class GeocodingApiTest {

    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    @Test
    fun `parseChineseAddressLine extracts district and street for municipality and provinces`() {
        val bj = GeocodingApi.parseChineseAddressLine("中国北京市海淀区紫竹院街道")
        assertEquals("北京市", bj.province)
        assertEquals("北京市", bj.city)
        assertEquals("海淀区", bj.district)
        assertEquals("紫竹院街道", bj.street)

        val hz = GeocodingApi.parseChineseAddressLine("中国浙江省杭州市西湖区北山街道")
        assertEquals("浙江省", hz.province)
        assertEquals("杭州市", hz.city)
        assertEquals("西湖区", hz.district)
        assertEquals("北山街道", hz.street)

        val ks = GeocodingApi.parseChineseAddressLine("中国江苏省苏州市昆山市玉山镇")
        assertEquals("江苏省", ks.province)
        assertEquals("苏州市", ks.city)
        assertEquals("昆山市", ks.district)
        assertEquals("玉山镇", ks.street)
    }

    @Test
    fun `parseBigDataCloudResponse extracts adminLevel hierarchy accurately`() {
        val bjObj = json.parseToJsonElement(
            """
            {
              "countryName": "中华人民共和国",
              "principalSubdivision": "北京市",
              "city": "北京市",
              "locality": "朝阳区",
              "localityInfo": {
                "administrative": [
                  {"name": "中华人民共和国", "adminLevel": 2},
                  {"name": "北京市", "adminLevel": 4},
                  {"name": "朝阳区", "adminLevel": 6}
                ]
              }
            }
            """.trimIndent()
        ).jsonObject
        val (bjRes, bjCountry) = GeocodingApi.parseBigDataCloudResponse(bjObj)
        assertEquals("中华人民共和国", bjCountry)
        assertEquals("北京市", bjRes.city)
        assertEquals("朝阳区", bjRes.district)
        assertEquals("北京市 · 朝阳区", bjRes.displayName)

        val cqObj = json.parseToJsonElement(
            """
            {
              "countryName": "中华人民共和国",
              "principalSubdivision": "重庆市",
              "city": "两江新区",
              "locality": "两江新区",
              "localityInfo": {
                "administrative": [
                  {"name": "中华人民共和国", "adminLevel": 2},
                  {"name": "重庆市", "adminLevel": 4},
                  {"name": "两江新区", "adminLevel": 6},
                  {"name": "两路街道", "adminLevel": 8}
                ]
              }
            }
            """.trimIndent()
        ).jsonObject
        val (cqRes, _) = GeocodingApi.parseBigDataCloudResponse(cqObj)
        assertEquals("重庆市", cqRes.province)
        assertEquals("重庆市", cqRes.city)
        assertEquals("两江新区", cqRes.district)
        assertEquals("两路街道", cqRes.street)
        assertEquals("重庆市 · 两江新区 · 两路街道", cqRes.displayName)

        val ksObj = json.parseToJsonElement(
            """
            {
              "countryName": "中华人民共和国",
              "principalSubdivision": "江苏省",
              "city": "苏州市",
              "locality": "昆山市",
              "localityInfo": {
                "administrative": [
                  {"name": "中华人民共和国", "adminLevel": 2},
                  {"name": "江苏省", "adminLevel": 4},
                  {"name": "苏州市", "adminLevel": 5},
                  {"name": "昆山市", "adminLevel": 6},
                  {"name": "玉山镇", "adminLevel": 8}
                ]
              }
            }
            """.trimIndent()
        ).jsonObject
        val (ksRes, _) = GeocodingApi.parseBigDataCloudResponse(ksObj)
        assertEquals("苏州市", ksRes.city)
        assertEquals("昆山市", ksRes.district)
        assertEquals("玉山镇", ksRes.street)
    }

    @Test
    fun `parseNominatimResponse extracts China prefecture city and district from display_name`() {
        val bjObj = json.parseToJsonElement(
            """
            {
              "display_name": "长春桥路, 海淀街道, 海淀区, 北京市, 100872, 中国",
              "address": {
                "road": "长春桥路",
                "suburb": "海淀街道",
                "city": "海淀区",
                "country": "中国",
                "country_code": "cn"
              }
            }
            """.trimIndent()
        ).jsonObject
        val (bjRes, _) = GeocodingApi.parseNominatimResponse(bjObj)
        assertEquals("北京市", bjRes.province)
        assertEquals("北京市", bjRes.city)
        assertEquals("海淀区", bjRes.district)
        assertEquals("海淀街道", bjRes.street)

        val hzObj = json.parseToJsonElement(
            """
            {
              "display_name": "栖霞岭路, 白沙泉, 北山街道, 西湖区, 杭州市, 浙江省, 310007, 中国",
              "address": {
                "road": "栖霞岭路",
                "suburb": "北山街道",
                "city": "西湖区",
                "state": "浙江省",
                "country": "中国",
                "country_code": "cn"
              }
            }
            """.trimIndent()
        ).jsonObject
        val (hzRes, _) = GeocodingApi.parseNominatimResponse(hzObj)
        assertEquals("浙江省", hzRes.province)
        assertEquals("杭州市", hzRes.city)
        assertEquals("西湖区", hzRes.district)
        assertEquals("北山街道", hzRes.street)

        val ksObj = json.parseToJsonElement(
            """
            {
              "display_name": "前进中路, 玉山镇, 昆山市, 苏州市, 江苏省, 215300, 中国",
              "address": {
                "road": "前进中路",
                "town": "玉山镇",
                "city": "昆山市",
                "state": "江苏省",
                "country": "中国",
                "country_code": "cn"
              }
            }
            """.trimIndent()
        ).jsonObject
        val (ksRes, _) = GeocodingApi.parseNominatimResponse(ksObj)
        assertEquals("江苏省", ksRes.province)
        assertEquals("苏州市", ksRes.city)
        assertEquals("昆山市", ksRes.district)
        assertEquals("玉山镇", ksRes.street)

        val zmObj = json.parseToJsonElement(
            """
            {
              "display_name": "商都大道, 广惠街街道, 中牟县, 郑州市, 河南省, 中国",
              "address": {
                "road": "商都大道",
                "suburb": "广惠街街道",
                "city": "中牟县",
                "state": "河南省",
                "country": "中国",
                "country_code": "cn"
              }
            }
            """.trimIndent()
        ).jsonObject
        val (zmRes, _) = GeocodingApi.parseNominatimResponse(zmObj)
        assertEquals("河南省", zmRes.province)
        assertEquals("郑州市", zmRes.city)
        assertEquals("中牟县", zmRes.district)
        assertEquals("广惠街街道", zmRes.street)
    }

    @Test
    fun `reverseGeocodeDetailed uses nativeGeocoder district directly`() = runTest {
        val api = GeocodingApi(HttpClient()) { _, _ ->
            ReverseGeocodeResult(
                province = "山东省",
                city = "潍坊市",
                district = "奎文区",
                street = "东关街道",
                displayName = "潍坊市 · 奎文区 · 东关街道"
            )
        }
        val res = api.reverseGeocodeDetailed(36.71, 119.13, UserSettings())
        assertNotNull(res)
        assertEquals("山东省", res?.province)
        assertEquals("潍坊市", res?.city)
        assertEquals("奎文区", res?.district)
        assertEquals("东关街道", res?.street)
        assertEquals("潍坊市 · 奎文区 · 东关街道", res?.displayName)
    }
}
