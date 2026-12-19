package dev.cardiag.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Text sizes of the reference page, website/page.html. */
val Number = TextStyle(fontFamily = BarlowCondensed, fontWeight = FontWeight.SemiBold, fontSize = 36.sp, lineHeight = 36.sp, fontFeatureSettings = "tnum")
val Body = TextStyle(fontFamily = Barlow, fontSize = 15.sp, lineHeight = 22.5.sp, fontFeatureSettings = "tnum")
val Strong = Body.copy(fontWeight = FontWeight.SemiBold)
val Unit14 = Body.copy(fontSize = 14.sp, lineHeight = 21.sp)
val Tab16 = Body.copy(fontSize = 16.sp, lineHeight = 24.sp)
val Row17 = Body.copy(fontSize = 17.sp, lineHeight = 25.5.sp, fontWeight = FontWeight.SemiBold)
val Button20 = Body.copy(fontSize = 20.sp, lineHeight = 24.sp, fontWeight = FontWeight.SemiBold)

val Square = RoundedCornerShape(4.dp)

/** The status at the top: a square, filled when something is on, and words. */
@Composable
fun StatusMark(text: String, fill: Color?, ink: Color, modifier: Modifier = Modifier) {
    Row(modifier, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Box(Modifier.size(10.dp).background(fill ?: Color.Transparent).border(1.5.dp, fill ?: ink))
        Text(text, style = Body.copy(fontWeight = FontWeight.Medium), color = ink)
    }
}
