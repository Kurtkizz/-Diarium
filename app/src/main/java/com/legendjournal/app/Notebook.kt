package com.legendjournal.app

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.ceil

private val Paper = Color(0xFFFBF3DC)
private val Ink = Color(0xFF2A2A3A)
private val Rule = Color(0xFFADC3DA)
private val Margin = Color(0xFFD9707A)

/** A ruled page. The paper stays cream in every color theme. */
@Composable fun NotebookPage(value: String, onChange: (String) -> Unit, modifier: Modifier) {
    val line = with(LocalDensity.current) { ceil(32.sp.toPx()) }
    val height = with(LocalDensity.current) { line.toSp() }
    val style = TextStyle(color = Ink, fontFamily = FontFamily.Serif, fontSize = 18.sp, lineHeight = height,
        platformStyle = PlatformTextStyle(includeFontPadding = false),
        lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None))
    BoxWithConstraints(modifier.clip(RoundedCornerShape(12.dp)).background(Paper)) {
        val page = maxHeight
        BasicTextField(value, onChange, Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
            textStyle = style, cursorBrush = SolidColor(Ink),
            decorationBox = { field ->
                Box(Modifier.fillMaxWidth().heightIn(min = page).drawBehind {
                    var y = 12.dp.toPx() + line
                    while (y < size.height) { drawLine(Rule, Offset(0f, y), Offset(size.width, y), 1.dp.toPx()); y += line }
                    drawLine(Margin, Offset(40.dp.toPx(), 0f), Offset(40.dp.toPx(), size.height), 2.dp.toPx())
                }.padding(start = 52.dp, end = 12.dp, top = 12.dp, bottom = 12.dp)) {
                    if (value.isEmpty()) Text("Dear journal…", style = style.copy(color = Ink.copy(alpha = 0.4f)))
                    field()
                }
            })
    }
}
