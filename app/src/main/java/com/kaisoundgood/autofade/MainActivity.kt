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
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.Alignment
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
  val prefs = getSharedPreferences("fade_settings", MODE_PRIVATE)
  val audio = getSystemService(AudioManager::class.java)
  val sessions = getSystemService(MediaSessionManager::class.java)
  val component = ComponentName(this, MediaAccess::class.java)
  setContent {
   var clock by remember { mutableStateOf("00:00:00") }
   var thaiDate by remember { mutableStateOf("") }
   var options by remember { mutableStateOf(false) }
   var standby by remember { mutableStateOf(false) }
   var setup by remember { mutableStateOf(!prefs.getBoolean("setup_done",false)) }
   var exact by remember { mutableStateOf(false) }
   var notifications by remember { mutableStateOf(false) }
   var adminReady by remember { mutableStateOf(false) }
   var lockAfter by remember { mutableStateOf(prefs.getBoolean("lock",true)) }
   val admin = getSystemService(android.app.admin.DevicePolicyManager::class.java)
   val adminComponent = ComponentName(this, FadeAdmin::class.java)
   var volume by remember { mutableFloatStateOf(0f) }
   var song by remember { mutableStateOf("No media metadata") }
   var source by remember { mutableStateOf("—") }
   var playing by remember { mutableStateOf(false) }
   var allowed by remember { mutableStateOf(false) }
   var hour by remember { mutableIntStateOf(prefs.getInt("hour",4)) }
   var minute by remember { mutableIntStateOf(prefs.getInt("minute",0)) }
   var pulse by remember { mutableStateOf(true) }
   var repeatDaily by remember { mutableStateOf(prefs.getBoolean("repeat",false)) }
   var testMode by remember { mutableStateOf(false) }
   LaunchedEffect(Unit) { while(true) { pulse=!pulse; delay(450) } }
   LaunchedEffect(hour,minute,lockAfter,repeatDaily) { prefs.edit().putInt("hour",hour).putInt("minute",minute).putBoolean("lock",lockAfter).putBoolean("repeat",repeatDaily).apply() }
   var armedAt by remember { mutableLongStateOf(0L) }
   var fadeStatus by remember { mutableStateOf("IDLE") }
   var lastResult by remember { mutableStateOf("") }
   var countdown by remember { mutableStateOf("--:--:--") }
   fun arm(at:Long,test:Boolean) { if(!test && lockAfter && !admin.isAdminActive(adminComponent)){setup=true;return}; startForegroundService(Intent(this@MainActivity,FadeService::class.java).putExtra("target",at).putExtra("test",test).putExtra("repeat",repeatDaily).putExtra("lock",lockAfter)); armedAt=at; fadeStatus="ARMED" }
   val max = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC).toFloat().coerceAtLeast(1f)
   LaunchedEffect(Unit) {
    while(true) {
     val now = Calendar.getInstance()
     clock = SimpleDateFormat("HH:mm:ss", Locale.US).format(Date())
     thaiDate = SimpleDateFormat("EEEE d MMMM yyyy", Locale("th","TH")).format(Date())
     volume = audio.getStreamVolume(AudioManager.STREAM_MUSIC).toFloat()
     allowed = android.app.NotificationManager::class.java.let { getSystemService(it).isNotificationListenerAccessGranted(component) }
     exact = android.os.Build.VERSION.SDK_INT<31 || getSystemService(android.app.AlarmManager::class.java).canScheduleExactAlarms()
     notifications = getSystemService(android.app.NotificationManager::class.java).areNotificationsEnabled()
     adminReady = admin.isAdminActive(adminComponent)
     val active = runCatching { sessions.getActiveSessions(component) }.getOrDefault(emptyList())
     val media = active.firstOrNull { it.playbackState?.state == PlaybackState.STATE_PLAYING } ?: active.firstOrNull()
     playing = media?.playbackState?.state == PlaybackState.STATE_PLAYING
     song = media?.metadata?.getString(MediaMetadata.METADATA_KEY_TITLE) ?: "No media metadata"
     source = when(media?.packageName) { "com.google.android.youtube" -> "YouTube"; "com.google.android.apps.youtube.music" -> "YouTube Music"; null -> "—"; else -> media.packageName }
     val target = (now.clone() as Calendar).apply { set(Calendar.HOUR_OF_DAY,hour); set(Calendar.MINUTE,minute); set(Calendar.SECOND,0); set(Calendar.MILLISECOND,0); if(timeInMillis <= now.timeInMillis) add(Calendar.DAY_OF_YEAR,1) }
     lastResult=prefs.getString("last_result","") ?: ""
     armedAt=prefs.getLong("active_target",0L)
     fadeStatus=prefs.getString("active_status","IDLE") ?: "IDLE"
     val sec = ((if(armedAt>0L) armedAt else target.timeInMillis)-now.timeInMillis).coerceAtLeast(0L)/1000
     countdown = String.format(Locale.US,"%02d:%02d:%02d",sec/3600,sec/60%60,sec%60)
     delay(500)
    }
   }
   MaterialTheme(colorScheme = darkColorScheme(primary=Color(0xFF36D6BC), background=Color.Black, surface=Color(0xFF121C29))) {
    if(options) AlertDialog(onDismissRequest={options=false},title={Text("ตั้งค่า Kai Auto Fade")},text={Column { 
        Row(verticalAlignment=Alignment.CenterVertically) {
         Checkbox(enabled=armedAt==0L,checked=lockAfter,onCheckedChange={enabled -> lockAfter=enabled; if(enabled && !admin.isAdminActive(adminComponent)) startActivity(Intent(android.app.admin.DevicePolicyManager.ACTION_ADD_DEVICE_ADMIN).putExtra(android.app.admin.DevicePolicyManager.EXTRA_DEVICE_ADMIN,adminComponent))})
         Text("ล็อกหน้าจอหลังหยุดเพลง")
        }
        Row(verticalAlignment=Alignment.CenterVertically) { Checkbox(enabled=armedAt==0L,checked=repeatDaily,onCheckedChange={repeatDaily=it}); Text("ตั้งซ้ำทุกวัน") }
        Text("หลัง Fade: "+if(lockAfter) "ล็อกหน้าจอ" else "หยุดเพลงเท่านั้น",fontSize=12.sp)
        Text(if(lockAfter && !adminReady) "ต้องอนุญาต Device Admin ก่อนตั้งเวลา" else "ล็อกหน้าจอโดยไม่ต้อง Root",fontSize=12.sp)
        TextButton(onClick={if(android.os.Build.VERSION.SDK_INT>=31) startActivity(Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM,android.net.Uri.parse("package:"+packageName)))}) { Text(if(exact) "Exact Alarm พร้อม" else "เปิดสิทธิ์ Exact Alarm") }

 TextButton(onClick={options=false;setup=true}) { Text("ตรวจสอบสิทธิ์") }
 }},confirmButton={TextButton(onClick={options=false}) { Text("เสร็จสิ้น") }})
    Surface(Modifier.fillMaxSize(), color=MaterialTheme.colorScheme.background) {
     if(setup || !allowed) {
      Column(Modifier.fillMaxSize().padding(24.dp), verticalArrangement=Arrangement.Center) {
       Text("PERMISSION SETUP",fontSize=28.sp)
       Text("ตรวจสอบสิทธิ์ก่อนใช้งาน")
       Button(onClick={startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))}) { Text(if(allowed) "Media access ✓" else "อนุญาตอ่านข้อมูลเพลง") }
       TextButton(onClick={if(android.os.Build.VERSION.SDK_INT>=33) requestPermissions(arrayOf(android.Manifest.permission.POST_NOTIFICATIONS),42)}) { Text(if(notifications) "การแจ้งเตือน ✓" else "อนุญาตการแจ้งเตือน Timer") }
       TextButton(onClick={if(android.os.Build.VERSION.SDK_INT>=31) startActivity(Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM,android.net.Uri.parse("package:"+packageName)))}) { Text(if(exact) "Exact alarm ✓" else "อนุญาตตั้งเวลาที่แม่นยำ") }
       TextButton(onClick={startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))}) { Text("ตั้งค่าการทำงานเบื้องหลัง") }
       TextButton(onClick={startActivity(Intent(android.app.admin.DevicePolicyManager.ACTION_ADD_DEVICE_ADMIN).putExtra(android.app.admin.DevicePolicyManager.EXTRA_DEVICE_ADMIN,adminComponent))}) { Text(if(adminReady) "ล็อกหน้าจอ ✓" else "อนุญาตล็อกหน้าจอ") }
       Button(enabled=allowed && (!lockAfter || adminReady),onClick={prefs.edit().putBoolean("setup_done",true).apply();setup=false}) { Text("เข้าสู่หน้าหลัก") }
      }
     } else if(standby) {
      Column(Modifier.fillMaxSize().padding(12.dp),horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=Arrangement.Center) {
       Row(verticalAlignment=Alignment.CenterVertically) {
        Text(clock.take(2),fontSize=120.sp,fontWeight=FontWeight.Black,color=Color(0xFFDF65B6))
        Text(":",fontSize=90.sp,color=Color.Gray)
        Text(clock.drop(3).take(2),fontSize=120.sp,fontWeight=FontWeight.Black,color=Color(0xFFA58AFF))
        Text(":"+clock.takeLast(2),fontSize=64.sp,color=Color(0xFFDF65B6))
       }
       Text(thaiDate,fontSize=18.sp,color=Color.LightGray)
       PlayingStrip(source,playing,fadeStatus=="FADING",pulse)
       Text(if(armedAt>0L) "หยุดเพลงใน $countdown" else fadeStatus)
       TextButton(onClick={standby=false}) { Text("กลับหน้าควบคุม") }
      }
     } else {
      BoxWithConstraints(Modifier.fillMaxSize().padding(12.dp)) {
      val clockSize=(maxWidth.value*0.105f).coerceIn(42f,110f)
      Row(Modifier.fillMaxSize(), horizontalArrangement=Arrangement.spacedBy(16.dp)) {
       Column(Modifier.weight(1f), verticalArrangement=Arrangement.spacedBy(3.dp)) {
        Row(verticalAlignment=Alignment.CenterVertically) { Text("KAI AUTO FADE",color=MaterialTheme.colorScheme.primary,fontSize=18.sp); TextButton(onClick={options=true}) { Text("ตั้งค่า") } }
        Row(verticalAlignment=Alignment.CenterVertically) {
         Text(clock.take(2),fontSize=clockSize.sp,fontWeight=FontWeight.Black,color=Color(0xFFDF65B6),letterSpacing=(-3).sp)
         Text(":",fontSize=(clockSize*.7f).sp,fontWeight=FontWeight.Black,color=Color(0xFF999999))
         Text(clock.drop(3).take(2),fontSize=64.sp,fontWeight=FontWeight.Black,color=Color(0xFFA58AFF),letterSpacing=(-3).sp)
         Text(":"+clock.takeLast(2),fontSize=(clockSize*.38f).sp,fontWeight=FontWeight.Bold,color=Color(0xFFDF65B6))
        }
        Text(thaiDate,fontSize=13.sp,color=Color.LightGray)
        OutlinedButton(enabled=armedAt==0L,onClick={TimePickerDialog(this@MainActivity,{_,h,m -> hour=h;minute=m},hour,minute,true).show()}) { Text(String.format(Locale.US,"STOP AT  %02d:%02d",hour,minute)) }
        Text(if(armedAt>0L) countdown else "--:--:--",fontSize=32.sp,color=Color(0xFFFFBB64))
        Text(if(fadeStatus=="FADING") "FADING" else if(armedAt>0L) "TIMER ARMED" else fadeStatus)
        if(lastResult.isNotBlank()) Text("ล่าสุด: "+lastResult,fontSize=11.sp,maxLines=2)
        Button(onClick={ if(armedAt>0L) { startService(Intent(this@MainActivity,FadeService::class.java).setAction("CANCEL")); armedAt=0L; fadeStatus="CANCELLED" } else { testMode=false; arm(Calendar.getInstance().apply { set(Calendar.HOUR_OF_DAY,hour); set(Calendar.MINUTE,minute); set(Calendar.SECOND,0); set(Calendar.MILLISECOND,0); if(timeInMillis<=System.currentTimeMillis()) add(Calendar.DAY_OF_YEAR,1) }.timeInMillis,false) } }) { Text(if(armedAt>0L) "CANCEL TIMER" else "ARM TIMER") }
       }
       Column(Modifier.weight(1f), verticalArrangement=Arrangement.spacedBy(8.dp)) {
        Text("NOW PLAYING",color=MaterialTheme.colorScheme.primary)
        Text(song,fontSize=20.sp,maxLines=2)
        PlayingStrip(source,playing,fadeStatus=="FADING",pulse)
        Text("DEVICE MEDIA VOLUME  ${(volume/max*100).toInt()}%")
        Slider(enabled=fadeStatus!="FADING",value=volume,onValueChange={volume=it;audio.setStreamVolume(AudioManager.STREAM_MUSIC,it.toInt(),0)},valueRange=0f..max)
        
        Row { TextButton(onClick={standby=true}) { Text("StandBy") }; TextButton(onClick={if(armedAt==0L){testMode=true;arm(System.currentTimeMillis()+6000,true)}}) { Text("Test Fade") } }
        Text(if(lockAfter) "AUTO LOCK • ON" else "AUTO LOCK • OFF",fontSize=12.sp,color=Color(0xFFA58AFF))
        Text(if(repeatDaily) "REPEAT DAILY • ON" else "REPEAT DAILY • OFF",fontSize=12.sp,color=Color.LightGray)
        Text("6s FADE • Background",fontSize=12.sp)
       }
      }
      }
     }
    }
   }
  }
 }
}

@Composable
private fun PlayingStrip(source:String, playing:Boolean, fading:Boolean, pulse:Boolean) {
 val color = if(fading) Color(0xFFFFBB64) else if(playing) Color(0xFF36D6BC) else Color.Gray
 Row(Modifier.fillMaxWidth().background(color.copy(alpha=if((playing||fading)&&pulse) .22f else .07f),RoundedCornerShape(8.dp)).padding(8.dp),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(8.dp)) {
  Box(Modifier.width(5.dp).height(32.dp).background(color.copy(alpha=if((playing||fading)&& !pulse) .25f else 1f),RoundedCornerShape(3.dp)))
  Column(Modifier.weight(1f)) { Text(source,maxLines=1); Text(if(fading) "FADING" else if(playing) "PLAYING" else "STOPPED",color=color,fontSize=12.sp) }
  if(playing||fading) Row(horizontalArrangement=Arrangement.spacedBy(3.dp),verticalAlignment=Alignment.CenterVertically) { repeat(6) { i -> Box(Modifier.width(4.dp).height((if(pulse) 8+i*3 else 23-i*3).dp).background(color,RoundedCornerShape(2.dp))) } }
 }
}
