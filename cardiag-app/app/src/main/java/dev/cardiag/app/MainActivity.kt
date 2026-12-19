package dev.cardiag.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material3.Text
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.cardiag.ui.BarlowCondensed
import dev.cardiag.ui.CardiagTheme
import dev.cardiag.ui.LocalPaper
import dev.cardiag.ui.paperBackground

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        setContent {
            CardiagTheme {
                Box(Modifier.fillMaxSize().paperBackground().safeDrawingPadding().padding(22.dp)) {
                    Text("Cardiag", color = LocalPaper.current.ink, fontFamily = BarlowCondensed, fontWeight = FontWeight.SemiBold, fontSize = 26.sp)
                }
            }
        }
    }
}
