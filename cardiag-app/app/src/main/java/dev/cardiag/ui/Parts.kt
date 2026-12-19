package dev.cardiag.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** The small pieces every screen shares. Sizes are those of the approved drawings. */
val Headline = TextStyle(fontFamily = BarlowCondensed, fontWeight = FontWeight.SemiBold, fontSize = 33.sp, lineHeight = 36.sp, lineBreak = LineBreak.Heading)
val Title = TextStyle(fontFamily = BarlowCondensed, fontWeight = FontWeight.SemiBold, fontSize = 26.sp, lineHeight = 29.sp)
val Number = TextStyle(fontFamily = BarlowCondensed, fontWeight = FontWeight.SemiBold, fontSize = 36.sp, lineHeight = 38.sp, fontFeatureSettings = "tnum")
val Body = TextStyle(fontFamily = Barlow, fontSize = 16.sp, lineHeight = 23.sp, fontFeatureSettings = "tnum")
val Strong = Body.copy(fontWeight = FontWeight.SemiBold)
val Small = Body.copy(fontSize = 15.sp, lineHeight = 21.sp)

val Square = RoundedCornerShape(4.dp)

/** The status at the top: a square, filled when something is on, and words. */
@Composable
fun StatusMark(text: String, fill: Color?, modifier: Modifier = Modifier) {
    val paper = LocalPaper.current
    Row(modifier, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Box(Modifier.size(10.dp).background(fill ?: Color.Transparent).border(1.5.dp, fill ?: paper.ink))
        Text(text, style = Small.copy(fontWeight = FontWeight.Medium), color = paper.ink)
    }
}

@Composable
fun InkButton(onClick: () -> Unit, modifier: Modifier = Modifier, content: @Composable RowScope.() -> Unit) {
    val paper = LocalPaper.current
    Button(
        onClick, modifier.heightIn(min = 72.dp), shape = Square,
        colors = ButtonDefaults.buttonColors(containerColor = paper.ink, contentColor = paper.paper),
        border = BorderStroke(0.dp, paper.ink), content = content,
    )
}

@Composable
fun ButtonText(text: String) = Text(text, style = Strong.copy(fontSize = 20.sp, lineHeight = 24.sp), textAlign = TextAlign.Center)

@Composable
fun Rule(strong: Boolean = false) {
    val paper = LocalPaper.current
    Spacer(Modifier.fillMaxWidth().heightIn(min = 1.dp, max = 1.dp).background(if (strong) paper.ink else paper.rule))
}
