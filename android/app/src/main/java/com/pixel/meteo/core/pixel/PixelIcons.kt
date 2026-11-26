package com.pixel.meteo.core.pixel

import android.graphics.Bitmap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import com.pixel.meteo.domain.model.LightPhase
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.roundToInt

object PixelIcons {
    val PALETTE: Map<Char, Int> = mapOf(
        'Y' to 0xFFF2C14E.toInt(),
        'O' to 0xFFD9923B.toInt(),
        'W' to 0xFFF4F1DE.toInt(),
        'L' to 0xFFBFC8DE.toInt(),
        'D' to 0xFF7482A3.toInt(),
        'B' to 0xFF5B8FD9.toInt(),
        'C' to 0xFF5EC2B7.toInt(),
        'G' to 0xFF84D97C.toInt(),
        'R' to 0xFFE06C65.toInt(),
        'K' to 0xFF090C14.toInt(),
        'V' to 0xFFA77BD6.toInt()
    )

    val ICONS_16X16: Map<String, List<String>> = mapOf(
        "clear-day" to listOf(
            ".......YY.......",
            "..Y....YY....Y..",
            "...Y........Y...",
            ".....YYYYYY.....",
            "....YOOOOOOY....",
            ".Y.YOOYYYYOOY.Y.",
            "...YOYYYYYYOY...",
            "YY.YOYYYYYYOY.YY",
            "YY.YOYYYYYYOY.YY",
            "...YOYYYYYYOY...",
            ".Y.YOOYYYYOOY.Y.",
            "....YOOOOOOY....",
            ".....YYYYYY.....",
            "...Y........Y...",
            "..Y....YY....Y..",
            ".......YY......."
        ),
        "clear-night" to listOf(
            "................",
            "......YYYY......",
            "....YYYYY.......",
            "...YYYYY.....Y..",
            "..YYYYY.........",
            "..YYYY......W...",
            ".YYYYY..........",
            ".YYYYY..........",
            ".YYYYY.......Y..",
            "..YYYY..........",
            "..YYYYY.........",
            "...YYYYYY.......",
            "....YYYYYYYY....",
            "......YYYYY.....",
            "................",
            "................"
        ),
        "partly-cloudy" to listOf(
            "....YY..........",
            "..Y.YY.Y........",
            "...YYYY.........",
            ".YYOOOOYY.......",
            "..YOYYOY..WWWW..",
            "...YYYY..WWWWWW.",
            "........WWWWWWWW",
            "......WWWWWWWWWW",
            ".....WWWWWWWWWWW",
            "....WWWWWWWWWWLL",
            "....WWWWWWLLLLLL",
            ".....LLLLLLLLLL.",
            "................",
            "................",
            "................",
            "................"
        ),
        "partly-cloudy-night" to listOf(
            "....YYY.........",
            "..YYYY..........",
            ".YYYY........W..",
            ".YYYY...........",
            ".YYYY.....WWWW..",
            "..YYYYY..WWWWWW.",
            "....YYYYWWWWWWWW",
            "......WWWWWWWWWW",
            ".....WWWWWWWWWWW",
            "....WWWWWWWWWWLL",
            "....WWWWWWLLLLLL",
            ".....LLLLLLLLLL.",
            "................",
            "................",
            "................",
            "................"
        ),
        "cloudy" to listOf(
            "................",
            "................",
            ".....WWWWWW.....",
            "...WWWWWWWWWW...",
            "..WWWWWWWWWWWW..",
            ".WWWWWWWWWWWWWW.",
            ".WWWWWWLLLLWWWW.",
            "WWWWLLLLLLLLWWWW",
            "WWWLLLLLLLLLLWWW",
            "DDLLLLLLLLLLLLDD",
            "DDDDDDDDDDDDDDDD",
            ".DDDDDDDDDDDDDD.",
            "................",
            "................",
            "................",
            "................"
        ),
        "fog" to listOf(
            "................",
            "................",
            "....WWWWWWWW....",
            "..WWWWWWWWWWWW..",
            ".WWWWLLLLLLWWWW.",
            "..LLLLLLLLLLLL..",
            "................",
            ".LLLLLLLLLLLLLL.",
            "................",
            "..DDDDDDDDDDDD..",
            "................",
            ".LLLLLLLLLLLLLL.",
            "................",
            "...DDDDDDDDDD...",
            "................",
            "................"
        ),
        "drizzle" to listOf(
            ".....WWWWWW.....",
            "...WWWWWWWWWW...",
            "..WWWWWWWWWWWW..",
            ".WWWWWWWWWWWWWW.",
            ".WWWLLLLLLLLWWW.",
            "..DDDDDDDDDDDD..",
            "................",
            "...B......B.....",
            "..B......B......",
            ".....B......B...",
            "....B......B....",
            "................",
            "..B......B......",
            ".B......B.......",
            "................",
            "................"
        ),
        "rain" to listOf(
            "....WWWWWWWW....",
            "..WWWWWWWWWWWW..",
            ".WWWWWWWWWWWWWW.",
            ".DDDDLLLLLLDDDD.",
            "..DDDDDDDDDDDD..",
            "................",
            "..BB...BB...BB..",
            ".BB...BB...BB...",
            "....BB...BB...BB",
            "...BB...BB...BB.",
            "................",
            ".BB...BB...BB...",
            "BB...BB...BB....",
            "................",
            "................",
            "................"
        ),
        "thunderstorm" to listOf(
            "....DDDDDDDD....",
            "..DDDDDDDDDDDD..",
            ".DDDDVVVVVVDDDD.",
            ".DDDDDDDDDDDDDD.",
            "..DDDDDDDDDDDD..",
            ".......YYY......",
            "......YYY.......",
            ".....YYYYYY.....",
            ".......YYY......",
            "..BB..YYY..BB...",
            ".BB..YY...BB....",
            "....YY..........",
            "...Y......BB....",
            ".........BB.....",
            "................",
            "................"
        ),
        "snow" to listOf(
            "....WWWWWWWW....",
            "..WWWWWWWWWWWW..",
            ".WWWWLLLLLLWWWW.",
            "..LLLLLLLLLLLL..",
            "................",
            "...W...W....W...",
            "..WWW.....WWW...",
            "...W.......W....",
            "......W.........",
            ".....WWW....W...",
            "..W...W....WWW..",
            ".WWW........W...",
            "..W....W........",
            "......WWW.......",
            ".......W........",
            "................"
        ),
        "wind-vane" to listOf(
            ".......KK.......",
            "......KCCK......",
            ".....KCCCCK.....",
            "....KCCWWCCK....",
            "...KCCWWWWCCK...",
            "..KCCWWKKWWCCK..",
            ".KCCWWK..KWWCCK.",
            ".KKKKK.CC.KKKKK.",
            "......KCCK......",
            "......KCCK......",
            "......KCCK......",
            "......KCCK......",
            ".....KCCCCK.....",
            "....KCCKKCCK....",
            "....KK....KK....",
            "................"
        ),
        "search" to listOf(
            "................",
            "....CCCCCC......",
            "..CCWWWWWWCC....",
            ".CW........WC...",
            ".CW........WC...",
            ".CW........WC...",
            "..CC......CC....",
            "....CCCCCC......",
            ".........CC.....",
            "..........CC....",
            "...........CC...",
            "............CC..",
            ".............CC.",
            "................",
            "................",
            "................"
        ),
        "pin" to listOf(
            "....KKKKKKKK....",
            "..KKRRRRRRRRKK..",
            ".KRRRRWWWWWRRRK.",
            ".KRRRWWKKKWRRRK.",
            "KRRRRWK..KWRRRRK",
            "KRRRRWK..KWRRRRK",
            "KRRRRWWKKWRRRRRK",
            "KRRRRRWWWWWRRRRK",
            ".KRRRRRRRRRRRRK.",
            ".KRRRRRRRRRRRRK.",
            "..KKRRRRRRRRKK..",
            "...KRRRRRRRRK...",
            "....KRRRRRRK....",
            ".....KRRRRK.....",
            "......KRRK......",
            ".......KK......."
        ),
        "thermometer" to listOf(
            "......KKKK......",
            ".....KWWWWK.....",
            ".....KWWRWK.....",
            ".....KWWRWK.....",
            ".....KWWRWK..OO.",
            ".....KWWRWK.....",
            ".....KWWRWK..OO.",
            ".....KWWRWK.....",
            "....KWWWRWWK....",
            "...KWWRRRRRWK...",
            "...KWRRRRRRWK...",
            "...KWRRWWRRWK...",
            "...KWRRRRRRWK...",
            "....KRRRRRRK....",
            ".....KKKKKK.....",
            "................"
        ),
        "droplet" to listOf(
            ".......KK.......",
            "......KBBK......",
            ".....KBBBBK.....",
            "....KBBBBBBK....",
            "....KBBWWBBK....",
            "...KBBWBBBBBK...",
            "...KBBWBBBBBK...",
            "..KBBBWBBBBBBK..",
            "..KBBBBBBBBBBK..",
            "..KBBBBBBBBBBK..",
            "..KBBBBBBBBBBK..",
            "...KBBBBBBBBK...",
            "....KBBBBBBK....",
            ".....KKKKKK.....",
            "................",
            "................"
        ),
        "umbrella" to listOf(
            ".......KK.......",
            "....KKKBBKKK....",
            "..KKBBBBBBBBKK..",
            ".KBBBCCCCCCBBBK.",
            "KBBBBCCCCCCBBBBK",
            "KBBBBCCCCCCBBBBK",
            "KKKKKKKKKKKKKKKK",
            ".......KK.......",
            ".......KK.......",
            ".......KK.......",
            ".......KK.......",
            ".......KK.......",
            ".......KK..KK...",
            ".......KKKKKK...",
            "........KKKK....",
            "................"
        ),
        "map-icon" to listOf(
            "................",
            ".KKKK.KKKK.KKKK.",
            "KCCCCKGGGGKCCCCK",
            "KCCCCKYYYYKCCCCK",
            "KCCGGKYYYYKBBCCK",
            "KGGGGKGGGGKBBBBK",
            "KGGYYKGGGGKBBBBK",
            "KYYYYKCCGGKBBCCK",
            "KCCCCKCCCCKCCCCK",
            "KCCCCKCCCCKCCCCK",
            "KCCBBKCCCCKGGCCK",
            "KBBBBKCCGGKGGGGK",
            "KBBBBKGGGGKGGGGK",
            ".KKKK.KKKK.KKKK.",
            "................",
            "................"
        ),
        "home-icon" to listOf(
            ".......KK.......",
            "......KRRK......",
            ".....KRRRRK.....",
            "....KRRRRRRK....",
            "...KRRRRRRRRK...",
            "..KRRRRRRRRRRK..",
            ".KRRRRWWWWWRRRK.",
            "KRRRRWWWWWWWRRRK",
            "..KWWWWWWWWWWK..",
            "..KWWWKKKKWWWK..",
            "..KWWWKYYKWWWK..",
            "..KWWWKYYKWWWK..",
            "..KWWWKYYKWWWK..",
            "..KKKKKKKKKKKK..",
            "................",
            "................"
        ),
        "settings" to listOf(
            "......KKKK......",
            ".....KLLLLK.....",
            "..KK.KLWWLK.KK..",
            ".KLLKKLWWLKKLLK.",
            ".KLWWLKKKKLWWLK.",
            "..KKLKCCCCKLKK..",
            ".KKLKCWWWWCKLKK.",
            "KLLKCWWKKWWCKLLK",
            "KLLKCWWKKWWCKLLK",
            ".KKLKCWWWWCKLKK.",
            "..KKLKCCCCKLKK..",
            ".KLWWLKKKKLWWLK.",
            ".KLLKKLWWLKKLLK.",
            "..KK.KLWWLK.KK..",
            ".....KLLLLK.....",
            "......KKKK......"
        ),
        "clock" to listOf(
            "....KKKKKKKK....",
            "..KKWWWWWWWWKK..",
            ".KWWCCCCCCCCWWK.",
            ".KWCWWWWWWWWCWK.",
            "KWCWWWWKKWWWWCWK",
            "KWCWWWWKKWWWWCWK",
            "KWCWWWWKKWWWWCWK",
            "KWCWWWWKKKKKWCWK",
            "KWCWWWWWWWWWWCWK",
            "KWCWWWWWWWWWWCWK",
            ".KWCWWWWWWWWCWK.",
            ".KWWCCCCCCCCWWK.",
            "..KKWWWWWWWWKK..",
            "....KKKKKKKK....",
            "................",
            "................"
        ),
        "gps" to listOf(
            ".......KK.......",
            "......KCCK......",
            "....KKCCCCKK....",
            "...KCCWWWWCCK...",
            "..KCWWKKKKWWCK..",
            "..KCWKCCCCKWCK..",
            ".KCWKCWWWWCKWCK.",
            "KKCWKCWWWWCKWCKK",
            "KKCWKCWWWWCKWCKK",
            ".KCWKCWWWWCKWCK.",
            "..KCWKCCCCKWCK..",
            "..KCWWKKKKWWCK..",
            "...KCCWWWWCCK...",
            "....KKCCCCKK....",
            "......KCCK......",
            ".......KK......."
        ),
        "star" to listOf(
            ".......KK.......",
            "......KYYK......",
            "......KYYK......",
            ".....KYYYYK.....",
            ".KKKKYYYYYYKKKK.",
            "KYYYYYYYYYYYYYYK",
            ".KYYYYYYYYYYYYK.",
            "..KYYYYWWYYYYK..",
            "...KYYYYYYYYK...",
            "...KYYYYYYYYK...",
            "..KYYYYKKYYYYK..",
            "..KYYYK..KYYYK..",
            ".KYYKK....KKYYK.",
            ".KKK........KKK.",
            "................",
            "................"
        ),
        "star-empty" to listOf(
            ".......KK.......",
            "......KLLK......",
            "......K..K......",
            ".....KL..LK.....",
            ".KKKKL....LKKKK.",
            "KLLLL......LLLLK",
            ".KL..........LK.",
            "..KL........LK..",
            "...KL......LK...",
            "...KL......LK...",
            "..KL...KK...LK..",
            "..KLLKK..KKLLK..",
            ".KLLK......KLLK.",
            ".KKK........KKK.",
            "................",
            "................"
        ),
        "cities" to listOf(
            "................",
            "....KKKK........",
            "....KLLK.KKKK...",
            "..KKKLLKKKCCK...",
            "..KWWLLWWKCCK...",
            "..KWKLLKWKCKCK..",
            "..KWWLLWWKCCK...",
            "..KWKLLKWKCKCK..",
            "KKKKKLLKKKCCKKKK",
            "KDDDKLLKDDCCKDDK",
            "KDWDKLLKDWCCKDWK",
            "KDDDKLLKDDCCKDDK",
            "KDWDKLLKDWCCKDWK",
            "KKKKKKKKKKKKKKKK",
            "................",
            "................"
        ),
        "alert" to listOf(
            ".......KK.......",
            "......KRRK......",
            ".....KRRRRK.....",
            ".....KRYYRK.....",
            "....KRRYYRRK....",
            "....KRRYYRRK....",
            "...KRRRYYRRRK...",
            "...KRRRYYRRRK...",
            "..KRRRRYYRRRRK..",
            "..KRRRRYYRRRRK..",
            ".KRRRRRRRRRRRRK.",
            ".KRRRRRYYRRRRRK.",
            "KRRRRRRYYRRRRRRK",
            "KRRRRRRRRRRRRRRK",
            ".KKKKKKKKKKKKKK.",
            "................"
        ),
        "aqi" to listOf(
            "................",
            ".....KKKKKK.....",
            "...KKGGGGGGKK...",
            "..KGGGGWWGGGGK..",
            ".KGGGGWGGGGGGGK.",
            ".KGGGWGGGGGGGGK.",
            "KGGGGGCCCCCCGGGK",
            "KGGGGCCCCCCCCGGK",
            "KGGGGCCCCCCCCGGK",
            ".KGGGGCCCCCCGGK.",
            ".KGGGGGGGGGGGGK.",
            "..KGGGGGGGGGGK..",
            "...KKGGGGGGKK...",
            ".....KKKKKK.....",
            "................",
            "................"
        ),
        "uv" to listOf(
            ".......YY.......",
            "..Y....YY....Y..",
            "...Y..YYYY..Y...",
            "....YYOOOOYY....",
            "...YOOYYYYOOY...",
            "..YOYYVVVVYYOY..",
            "YYOYVVVVVVVVYOYY",
            "YYOYVVVVVVVVYOYY",
            "..YOYYVVVVYYOY..",
            "...YOOYYYYOOY...",
            "....YYOOOOYY....",
            "...Y..YYYY..Y...",
            "..Y....YY....Y..",
            ".......YY.......",
            "................",
            "................"
        ),
        "pressure" to listOf(
            "....KKKKKKKK....",
            "..KKCCCCCCCCKK..",
            ".KCCWWWWWWWWCCK.",
            ".KCWWWWWWWWWWCK.",
            "KCWWWKWWWWKWWWCK",
            "KCWWWWWWWWWWWWCK",
            "KCWKWWWRRWWKWKCK",
            "KCWWWWWRRWWWWWCK",
            "KCWWWWWRWWWWWWCK",
            "KCWWWKWWWWKWWWCK",
            ".KCWWWWWWWWWWCK.",
            ".KCCWWWWWWWWCCK.",
            "..KKCCCCCCCCKK..",
            "....KKKKKKKK....",
            "................",
            "................"
        ),
        "eye" to listOf(
            "................",
            "................",
            "....KKKKKKKK....",
            "..KKWWWWWWWWKK..",
            ".KWWCCCCCCCCWWK.",
            "KWWCCCWWWWCCCWWK",
            "KWCCCWWKKWWCCCWK",
            "KWCCCWWKKWWCCCWK",
            "KWWCCCWWWWCCCWWK",
            ".KWWCCCCCCCCWWK.",
            "..KKWWWWWWWWKK..",
            "....KKKKKKKK....",
            "................",
            "................",
            "................",
            "................"
        ),
        "bell" to listOf(
            ".......KK.......",
            "......KYYK......",
            "....KKYYYYKK....",
            "...KYYYYYYYYK...",
            "...KYYWWYYYYK...",
            "..KYYYWWYYYYYK..",
            "..KYYYYYYYYYYK..",
            "..KYYYYYYYYYYK..",
            "..KYYYYYYYYYYK..",
            ".KYYYYYYYYYYYYK.",
            ".KOOOOOOOOOOOOK.",
            "KKKKKKKKKKKKKKKK",
            "......KYYK......",
            ".......KK.......",
            "................",
            "................"
        ),
        "shirt" to listOf(
            "................",
            "..KKKK....KKKK..",
            ".KCCCCKKKKCCCCK.",
            "KCCCCCCKKCCCCCCK",
            "KCCWWCCCCCCWWCCK",
            "KCC..CCCCCC..CCK",
            ".KK..CCCCCC..KK.",
            ".....CCCCCC.....",
            ".....CCCCCC.....",
            ".....CCCCCC.....",
            ".....CCCCCC.....",
            ".....CCCCCC.....",
            ".....CCCCCC.....",
            ".....KKKKKK.....",
            "................",
            "................"
        ),
        "shield" to listOf(
            ".......KK.......",
            "..KKKKKKKKKKKK..",
            ".KCCCCCCCCCCCCK.",
            ".KCWWWWWWCCCCCK.",
            ".KCWWWWWWWWCCCK.",
            ".KCWWGGGGWWCCCK.",
            ".KCWWGGGGWWCCCK.",
            "..KCWGGGGWCCCK..",
            "..KCCGGGGCCCCK..",
            "...KCCCCCCCCK...",
            "...KCCCCCCCCK...",
            "....KCCCCCCK....",
            ".....KCCCCK.....",
            "......KCCK......",
            ".......KK.......",
            "................"
        ),
        "moon-new" to listOf(
            "....KKKKKKKK....",
            "..KKDDDDDDDDKK..",
            ".KDDDDDDDDDDDDK.",
            ".KDDDDDDDDDDDDK.",
            "KDDDDDDDDDDDDDDK",
            "KDDDDDDDDDDDDDDK",
            "KDDDDDDDDDDDDDDK",
            "KDDDDDDDDDDDDDDK",
            "KDDDDDDDDDDDDDDK",
            "KDDDDDDDDDDDDDDK",
            ".KDDDDDDDDDDDDK.",
            ".KDDDDDDDDDDDDK.",
            "..KKDDDDDDDDKK..",
            "....KKKKKKKK....",
            "................",
            "................"
        ),
        "moon-waxing" to listOf(
            "....KKKKKKKK....",
            "..KKDDDDYYYYKK..",
            ".KDDDDDDYYYYYYK.",
            ".KDDDDDYYYYYYYK.",
            "KDDDDDDYYYYYYYYK",
            "KDDDDDDYYYYYYYYK",
            "KDDDDDDYYYYYYYYK",
            "KDDDDDDYYYYYYYYK",
            "KDDDDDDYYYYYYYYK",
            "KDDDDDDYYYYYYYYK",
            ".KDDDDDYYYYYYYK.",
            ".KDDDDDDYYYYYYK.",
            "..KKDDDDYYYYKK..",
            "....KKKKKKKK....",
            "................",
            "................"
        ),
        "moon-full" to listOf(
            "....KKKKKKKK....",
            "..KKYYYYYYYYKK..",
            ".KYYYYWWWWYYYYK.",
            ".KYYYWYYYYWYYYK.",
            "KYYYYYYYYYYYYYYK",
            "KYYYYYYOOYYYYYYK",
            "KYYYYYOOOOYYYYYK",
            "KYYYYYYYYYYYYYYK",
            "KYYYOOYYYYYYOOYK",
            "KYYYYYYYYYYYYYYK",
            ".KYYYYYYYYYYYYK.",
            ".KYYYYYYYYYYYYK.",
            "..KKYYYYYYYYKK..",
            "....KKKKKKKK....",
            "................",
            "................"
        ),
        "moon-waning" to listOf(
            "....KKKKKKKK....",
            "..KKYYYYDDDDKK..",
            ".KYYYYYYDDDDDDK.",
            ".KYYYYYYYDDDDDK.",
            "KYYYYYYYYDDDDDDK",
            "KYYYYYYYYDDDDDDK",
            "KYYYYYYYYDDDDDDK",
            "KYYYYYYYYDDDDDDK",
            "KYYYYYYYYDDDDDDK",
            "KYYYYYYYYDDDDDDK",
            ".KYYYYYYYDDDDDK.",
            ".KYYYYYYDDDDDDK.",
            "..KKYYYYDDDDKK..",
            "....KKKKKKKK....",
            "................",
            "................"
        )
    )

    val MINI_LIGHT_8X8: Map<LightPhase, List<String>> = mapOf(
        LightPhase.DAY to listOf(
            "...YY...",
            ".Y.YY.Y.",
            "..YYYY..",
            "YYYYYYYY",
            "YYYYYYYY",
            "..YYYY..",
            ".Y.YY.Y.",
            "...YY..."
        ),
        LightPhase.DAWN to listOf(
            "........",
            "...OO...",
            ".O.YY.O.",
            "..YYYY..",
            "OOYYYYOO",
            "CCCCCCCC",
            ".BBBBBB.",
            "........"
        ),
        LightPhase.DUSK to listOf(
            "........",
            "...RR...",
            ".R.OO.R.",
            "..OOOO..",
            "RROOOORR",
            "VVVVVVVV",
            ".DDDDDD.",
            "........"
        ),
        LightPhase.NIGHT to listOf(
            "....YY..",
            "..YYYY..",
            ".YYY....",
            ".YYY..W.",
            ".YYY....",
            "..YYYY..",
            "....YYY.",
            "........"
        )
    )

    private val bitmapCache = ConcurrentHashMap<String, ImageBitmap>()

    fun getIconBitmap(iconName: String): ImageBitmap =
        bitmapCache.getOrPut("16:$iconName") {
            val grid = ICONS_16X16[iconName] ?: ICONS_16X16.getValue("cloudy")
            rasterizeGrid(grid, 16, 16)
        }

    fun getMiniLightBitmap(phase: LightPhase): ImageBitmap =
        bitmapCache.getOrPut("8:${phase.code}") {
            val grid = MINI_LIGHT_8X8[phase] ?: MINI_LIGHT_8X8.getValue(LightPhase.DAY)
            rasterizeGrid(grid, 8, 8)
        }

    private fun rasterizeGrid(grid: List<String>, w: Int, h: Int): ImageBitmap {
        val pixels = IntArray(w * h)
        for (y in 0 until minOf(h, grid.size)) {
            val row = grid[y]
            for (x in 0 until minOf(w, row.length)) {
                pixels[y * w + x] = PALETTE[row[x]] ?: 0
            }
        }
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        bmp.setPixels(pixels, 0, w, 0, 0, w, h)
        return bmp.asImageBitmap()
    }
}

@Composable
fun PixelIcon(
    name: String,
    size: Dp,
    modifier: Modifier = Modifier,
    rotationDegrees: Float = 0f
) {
    val bmp = remember(name) { PixelIcons.getIconBitmap(name) }
    Canvas(modifier = modifier.size(size)) {
        val dstSize = IntSize(this.size.width.roundToInt(), this.size.height.roundToInt())
        if (rotationDegrees != 0f) {
            rotate(degrees = rotationDegrees) {
                drawImage(
                    image = bmp,
                    dstSize = dstSize,
                    filterQuality = FilterQuality.None
                )
            }
        } else {
            drawImage(
                image = bmp,
                dstSize = dstSize,
                filterQuality = FilterQuality.None
            )
        }
    }
}

@Composable
fun MiniLightPhaseIcon(
    phase: LightPhase,
    size: Dp,
    modifier: Modifier = Modifier
) {
    val bmp = remember(phase) { PixelIcons.getMiniLightBitmap(phase) }
    Canvas(modifier = modifier.size(size)) {
        drawImage(
            image = bmp,
            dstSize = IntSize(this.size.width.roundToInt(), this.size.height.roundToInt()),
            filterQuality = FilterQuality.None
        )
    }
}
