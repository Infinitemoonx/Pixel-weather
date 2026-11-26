package com.pixel.meteo.core.designsystem

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pixel.meteo.R

object PixelColors {
    val BgCanvas = Color(0xFF0B0E17)
    val BgPanel = Color(0xFF1E2436)
    val BgPanelAlt = Color(0xFF273047)
    val BgInset = Color(0xFF131826)
    val BgCardAlpha = Color(0xCC141A2C)
    val BorderOutline = Color(0xFF090C14)
    val BevelLight = Color(0xFF44557D)
    val BevelDark = Color(0xFF111522)
    val ShadowHard = Color(0xE0090C14)

    val TextMain = Color(0xFFF4F1DE)
    val TextMuted = Color(0xFF9AA8C7)
    val TextDim = Color(0xFF6C7A9C)

    val AccentGold = Color(0xFFF2C14E)
    val AccentCyan = Color(0xFF5EC2B7)
    val AccentGreen = Color(0xFF84D97C)
    val AccentBlue = Color(0xFF5B8FD9)
    val AccentCoral = Color(0xFFE06C65)
    val AccentViolet = Color(0xFFA77BD6)
    val AccentOrange = Color(0xFFE89C4A)

    val ActiveBg = Color(0xFF27444A)
    val WarnBg = Color(0xFF422B32)
}

val ZpixFont: FontFamily = FontFamily(Font(R.font.zpix))
val PressStartFont: FontFamily = FontFamily(Font(R.font.press_start_2p))

private val PixelColorScheme = darkColorScheme(
    primary = PixelColors.AccentGold,
    secondary = PixelColors.AccentCyan,
    background = PixelColors.BgCanvas,
    surface = PixelColors.BgPanel,
    onPrimary = PixelColors.BorderOutline,
    onSecondary = PixelColors.BorderOutline,
    onBackground = PixelColors.TextMain,
    onSurface = PixelColors.TextMain,
    error = PixelColors.AccentCoral
)

@Composable
fun PixelWeatherTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = PixelColorScheme,
        content = content
    )
}

/**
 * 16-bit 阶梯状硬阴影与内斜角像素卡片容器（严格零圆角）。
 */
@Composable
fun PixelCard(
    modifier: Modifier = Modifier,
    backgroundColor: Color = PixelColors.BgCardAlpha,
    borderColor: Color = PixelColors.BevelLight,
    shadowOffset: Dp = 5.dp,
    contentPadding: PaddingValues = PaddingValues(12.dp),
    content: @Composable ColumnScope.() -> Unit
) {
    Box(
        modifier = modifier.drawBehind {
            val s = shadowOffset.toPx()
            val out = 2.dp.toPx()
            drawRect(
                color = PixelColors.ShadowHard,
                topLeft = Offset(s, s),
                size = size
            )
            drawRect(
                color = PixelColors.BorderOutline,
                topLeft = Offset(-out, -out),
                size = Size(size.width + out * 2, size.height + out * 2)
            )
        }
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(backgroundColor, RectangleShape)
                .border(2.dp, borderColor, RectangleShape)
                .drawBehind {
                    val b = 2.dp.toPx()
                    // 内亮高光（上、左）
                    drawRect(
                        color = Color(0x2E7A92C7),
                        topLeft = Offset(b, b),
                        size = Size(size.width - b * 2, b)
                    )
                    drawRect(
                        color = Color(0x2E7A92C7),
                        topLeft = Offset(b, b),
                        size = Size(b, size.height - b * 2)
                    )
                    // 内暗阴影（下、右）
                    drawRect(
                        color = PixelColors.BevelDark,
                        topLeft = Offset(b, size.height - b * 2),
                        size = Size(size.width - b * 2, b)
                    )
                    drawRect(
                        color = PixelColors.BevelDark,
                        topLeft = Offset(size.width - b * 2, b),
                        size = Size(b, size.height - b * 2)
                    )
                }
                .padding(contentPadding),
            content = content
        )
    }
}

@Composable
fun PixelInsetBox(
    modifier: Modifier = Modifier,
    backgroundColor: Color = PixelColors.BgInset,
    borderColor: Color = PixelColors.BevelDark,
    contentPadding: PaddingValues = PaddingValues(8.dp),
    content: @Composable BoxScope.() -> Unit
) {
    Box(
        modifier = modifier
            .background(backgroundColor, RectangleShape)
            .border(2.dp, borderColor, RectangleShape)
            .drawBehind {
                val b = 2.dp.toPx()
                drawRect(
                    color = Color(0xFF070910),
                    topLeft = Offset(b, b),
                    size = Size(size.width - b * 2, b)
                )
                drawRect(
                    color = Color(0xFF2B3550),
                    topLeft = Offset(b, size.height - b * 2),
                    size = Size(size.width - b * 2, b)
                )
            }
            .padding(contentPadding),
        content = content
    )
}

@Composable
fun PixelButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    active: Boolean = false,
    warn: Boolean = false,
    compact: Boolean = false,
    enabled: Boolean = true,
    leadingIcon: (@Composable RowScope.() -> Unit)? = null,
    text: String? = null
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()

    val bgColor = when {
        !enabled -> PixelColors.BgInset
        warn -> PixelColors.WarnBg
        active -> PixelColors.ActiveBg
        else -> PixelColors.BgPanelAlt
    }
    val borderColor = when {
        !enabled -> PixelColors.BevelDark
        warn -> PixelColors.AccentCoral
        active -> PixelColors.AccentCyan
        else -> PixelColors.BevelLight
    }
    val textColor = when {
        !enabled -> PixelColors.TextDim
        active -> PixelColors.AccentGold
        else -> PixelColors.TextMain
    }

    val pressOffset = if (isPressed && enabled) 2.dp else 0.dp
    val hPad = if (compact) 8.dp else 10.dp
    val vPad = if (compact) 5.dp else 7.dp

    Box(
        modifier = modifier
            .offset(x = pressOffset, y = pressOffset)
            .drawBehind {
                val s = (if (isPressed && enabled) 1.dp else 3.dp).toPx()
                val out = 1.5.dp.toPx()
                drawRect(
                    color = PixelColors.ShadowHard,
                    topLeft = Offset(s, s),
                    size = size
                )
                drawRect(
                    color = PixelColors.BorderOutline,
                    topLeft = Offset(-out, -out),
                    size = Size(size.width + out * 2, size.height + out * 2)
                )
            }
            .background(bgColor, RectangleShape)
            .border(2.dp, borderColor, RectangleShape)
            .clickable(
                enabled = enabled,
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick
            )
            .padding(horizontal = hPad, vertical = vPad),
        contentAlignment = Alignment.Center
    ) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(5.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (leadingIcon != null) {
                leadingIcon()
            }
            if (!text.isNullOrEmpty()) {
                Text(
                    text = text,
                    fontFamily = ZpixFont,
                    fontSize = if (compact) 11.sp else 12.sp,
                    color = textColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
fun PixelSectionHeader(
    title: String,
    trailing: (@Composable () -> Unit)? = null
) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = title,
                fontFamily = ZpixFont,
                fontSize = 11.sp,
                color = PixelColors.AccentCyan
            )
            if (trailing != null) {
                trailing()
            }
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .background(Color(0x7344557D))
                .padding(top = 2.dp)
        )
    }
}

enum class StatusPillTone { OK, LOADING, ERROR }

@Composable
fun PixelStatusPill(
    text: String,
    tone: StatusPillTone,
    modifier: Modifier = Modifier
) {
    val textColor = when (tone) {
        StatusPillTone.OK -> PixelColors.AccentGreen
        StatusPillTone.LOADING -> PixelColors.AccentGold
        StatusPillTone.ERROR -> PixelColors.AccentCoral
    }
    Box(
        modifier = modifier
            .background(PixelColors.BgInset, RectangleShape)
            .border(2.dp, PixelColors.BevelDark, RectangleShape)
            .padding(horizontal = 7.dp, vertical = 3.dp)
    ) {
        Text(
            text = text,
            fontFamily = ZpixFont,
            fontSize = 10.sp,
            color = textColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
fun PixelToastBanner(
    message: String,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .drawBehind {
                val s = 4.dp.toPx()
                drawRect(color = PixelColors.ShadowHard, topLeft = Offset(s, s), size = size)
            }
            .background(PixelColors.BgPanelAlt, RectangleShape)
            .border(2.dp, PixelColors.AccentGold, RectangleShape)
            .padding(horizontal = 14.dp, vertical = 9.dp)
    ) {
        Text(
            text = message,
            fontFamily = ZpixFont,
            fontSize = 12.sp,
            color = PixelColors.TextMain
        )
    }
}
