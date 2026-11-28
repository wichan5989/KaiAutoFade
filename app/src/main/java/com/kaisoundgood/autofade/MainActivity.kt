package com.kaisoundgood.autofade
import android.os.Bundle
import android.media.AudioManager
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class MainActivity : ComponentActivity() {
 override fun onCreate(savedInstanceState: Bundle?) {
  super.onCreate(savedInstanceState)
  window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
  val audio = getSystemService(AudioManager::class.java)
  setContent {
   var clock by remember { mutableStateOf("") }
   var volume by remember { mutableFloatStateOf(audio.getStreamVolume(AudioManager.STREAM_MUSIC).toFloat()) }
   val max = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC).toFloat()
   LaunchedEffect(Unit) { while(true) { clock = SimpleDateFormat("HH:mm:ss", Locale.US).format(Date()); volume = audio.getStreamVolume(AudioManager.STREAM_MUSIC).toFloat(); delay(500) } }
   MaterialTheme(colorScheme = darkColorScheme()) {
    Surface(modifier = Modifier.fillMaxSize()) {
     Row(Modifier.fillMaxSize().padding(24.dp), horizontalArrangement = Arrangement.spacedBy(24.dp)) {
      Column(Modifier.weight(1f)) {
       Text("KAI AUTO FADE", fontSize = 22.sp)
       Text(clock, fontSize = 64.sp)
       Text("LOCAL TIME")
       Text("Timer engine: not implemented")
      }
      Column(Modifier.weight(1f)) {
       Text("DEVICE MEDIA VOLUME")
       Text("${(volume / max.coerceAtLeast(1f) * 100).toInt()}%", fontSize = 32.sp)
       Slider(value = volume, onValueChange = { volume = it; audio.setStreamVolume(AudioManager.STREAM_MUSIC, it.toInt(), 0) }, valueRange = 0f..max.coerceAtLeast(1f))
       Text("Media session and fade engine pending")
      }
     }
    }
   }
  }
 }
}
