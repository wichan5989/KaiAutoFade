package com.kaisoundgood.autofade
import android.os.Bundle
import android.content.ComponentName
import android.content.Intent
import android.provider.Settings
import android.media.AudioManager
import android.media.MediaMetadata
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.app.TimePickerDialog
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Calendar
import java.util.Locale

class MainActivity : ComponentActivity() {
 override fun onCreate(savedInstanceState: Bundle?) {
  super.onCreate(savedInstanceState)
  window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
  val audio = getSystemService(AudioManager::class.java)
  val sessions = getSystemService(MediaSessionManager::class.java)
  val component = ComponentName(this, MediaAccess::class.java)
  setContent {
   var clock by remember { mutableStateOf("") }
   var volume by remember { mutableFloatStateOf(0f) }
   var song by remember { mutableStateOf("No media metadata") }
   var source by remember { mutableStateOf("—") }
   var playing by remember { mutableStateOf(false) }
   var allowed by remember { mutableStateOf(false) }
   var hour by remember { mutableIntStateOf(4) }
   var minute by remember { mutableIntStateOf(0) }
   var countdown by remember { mutableStateOf("--:--:--") }
   val max = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC).toFloat().coerceAtLeast(1f)
   LaunchedEffect(Unit) {
    while(true) {
     val now = Calendar.getInstance()
     clock = SimpleDateFormat("HH:mm:ss", Locale.US).format(Date())
     volume = audio.getStreamVolume(AudioManager.STREAM_MUSIC).toFloat()
     allowed = android.app.NotificationManager::class.java.let { getSystemService(it).isNotificationListenerAccessGranted(component) }
     val active = runCatching { sessions.getActiveSessions(component) }.getOrDefault(emptyList())
     val media = active.firstOrNull { it.playbackState?.state == PlaybackState.STATE_PLAYING } ?: active.firstOrNull()
     playing = media?.playbackState?.state == PlaybackState.STATE_PLAYING
     song = media?.metadata?.getString(MediaMetadata.METADATA_KEY_TITLE) ?: "No media metadata"
     source = when(media?.packageName) { "com.google.android.youtube" -> "YouTube"; "com.google.android.apps.youtube.music" -> "YouTube Music"; null -> "—"; else -> media.packageName }
     val target = (now.clone() as Calendar).apply { set(Calendar.HOUR_OF_DAY,hour); set(Calendar.MINUTE,minute); set(Calendar.SECOND,0); set(Calendar.MILLISECOND,0); if(timeInMillis <= now.timeInMillis) add(Calendar.DAY_OF_YEAR,1) }
     val sec = (target.timeInMillis-now.timeInMillis)/1000
     countdown = String.format(Locale.US,"%02d:%02d:%02d",sec/3600,sec/60%60,sec%60)
     delay(500)
    }
   }
   MaterialTheme(colorScheme = darkColorScheme(primary=Color(0xFF36D6BC), background=Color(0xFF090E16), surface=Color(0xFF121C29))) {
    Surface(Modifier.fillMaxSize(), color=MaterialTheme.colorScheme.background) {
     if(!allowed) {
      Column(Modifier.fillMaxSize().padding(24.dp), verticalArrangement=Arrangement.Center) {
       Text("PERMISSION SETUP",fontSize=28.sp)
       Text("Allow notification access to read active music sessions.")
       Button(onClick={startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))}) { Text("Grant media access") }
      }
     } else {
      Row(Modifier.fillMaxSize().padding(16.dp), horizontalArrangement=Arrangement.spacedBy(16.dp)) {
       Column(Modifier.weight(1f), verticalArrangement=Arrangement.spacedBy(8.dp)) {
        Text("KAI AUTO FADE",color=MaterialTheme.colorScheme.primary,fontSize=20.sp)
        Text(clock,fontSize=56.sp)
        Text("LOCAL TIME")
        OutlinedButton(onClick={TimePickerDialog(this@MainActivity,{_,h,m -> hour=h;minute=m},hour,minute,true).show()}) { Text(String.format(Locale.US,"STOP AT  %02d:%02d",hour,minute)) }
        Text(countdown,fontSize=32.sp,color=Color(0xFFFFBB64))
        Text("COUNTDOWN PREVIEW • TIMER NOT ARMED")
       }
       Column(Modifier.weight(1f), verticalArrangement=Arrangement.spacedBy(8.dp)) {
        Text("NOW PLAYING",color=MaterialTheme.colorScheme.primary)
        Text(song,fontSize=24.sp,maxLines=2)
        Text(source)
        Text(if(playing) "● PLAYING" else "■ NOT PLAYING",color=if(playing) Color(0xFF36D6BC) else Color.Gray)
        Text("DEVICE MEDIA VOLUME  ${(volume/max*100).toInt()}%")
        Slider(value=volume,onValueChange={volume=it;audio.setStreamVolume(AudioManager.STREAM_MUSIC,it.toInt(),0)},valueRange=0f..max)
        Text("Per-app volume unavailable for local media")
        Text("Fade and shutdown engine pending")
       }
      }
     }
    }
   }
  }
 }
}
