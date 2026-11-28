package com.kaisoundgood.autofade
import android.os.Bundle
import android.content.ComponentName
import android.content.Intent
import android.provider.Settings
import android.media.AudioManager
import android.app.TimePickerDialog
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.background
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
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
import kotlinx.coroutines.launch
import kotlinx.coroutines.Job
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.foundation.border
import kotlin.math.roundToInt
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
  setContent {
   var clockStyle by remember { mutableIntStateOf(prefs.getInt("clock_style",0)) }
   var fadeSeconds by remember { mutableIntStateOf(prefs.getInt("shortcut_seconds",5)) }
   var shortcutJob by remember { mutableStateOf<Job?>(null) }
   var shortcutActive by remember { mutableStateOf(false) }
   val scope=rememberCoroutineScope()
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
   fun shortcut(percent:Int) {
    if(armedAt>0L || fadeStatus=="FADING") return
    shortcutJob?.cancel()
    shortcutJob=scope.launch {
     shortcutActive=true
     val from=audio.getStreamVolume(AudioManager.STREAM_MUSIC)
     val to=(max*percent/100f).roundToInt()
     val start=android.os.SystemClock.elapsedRealtime()
     try {
      while(true) {
       val p=((android.os.SystemClock.elapsedRealtime()-start)/(fadeSeconds*1000f)).coerceIn(0f,1f)
       val next=(from+(to-from)*p*p*(3-2*p)).roundToInt()
       audio.setStreamVolume(AudioManager.STREAM_MUSIC,next,0)
       volume=next.toFloat()
       if(p>=1f) break
       delay(40)
      }
     } finally { shortcutActive=false }
    }
   }
   LaunchedEffect(Unit) {
    while(true) {
     val now = Calendar.getInstance()
     clock = SimpleDateFormat("HH:mm:ss", Locale.US).format(Date())
     thaiDate = SimpleDateFormat("EEEE d MMMM yyyy", Locale.forLanguageTag("th-TH-u-ca-buddhist")).format(Date())
     volume = audio.getStreamVolume(AudioManager.STREAM_MUSIC).toFloat()
     exact = android.os.Build.VERSION.SDK_INT<31 || getSystemService(android.app.AlarmManager::class.java).canScheduleExactAlarms()
     notifications = getSystemService(android.app.NotificationManager::class.java).areNotificationsEnabled()
     adminReady = admin.isAdminActive(adminComponent)
     playing = audio.isMusicActive
     song = "สถานะเสียงของเครื่อง"
     source = "MEDIA AUDIO"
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
    if(options) AlertDialog(onDismissRequest={options=false},title={Text("ตั้งค่า Kai Auto Fade")},text={Column(Modifier.verticalScroll(rememberScrollState())) { 
        Text("รูปแบบนาฬิกา")
        listOf("Neon","Digital","Minimal","Flip style").forEachIndexed { i,name ->
         Row(verticalAlignment=Alignment.CenterVertically) {
          RadioButton(selected=clockStyle==i,onClick={clockStyle=i;prefs.edit().putInt("clock_style",i).apply()})
          Text(name)
         }
        }
        Text("ระยะเวลา Fade ปุ่มลัด: "+fadeSeconds+" วินาที")
        Slider(value=fadeSeconds.toFloat(),onValueChange={fadeSeconds=it.roundToInt();prefs.edit().putInt("shortcut_seconds",fadeSeconds).apply()},valueRange=1f..15f,steps=13)
        Row(verticalAlignment=Alignment.CenterVertically) {
         Checkbox(enabled=armedAt==0L,checked=lockAfter,onCheckedChange={enabled -> lockAfter=enabled; if(enabled && !admin.isAdminActive(adminComponent)) startActivity(Intent(android.app.admin.DevicePolicyManager.ACTION_ADD_DEVICE_ADMIN).putExtra(android.app.admin.DevicePolicyManager.EXTRA_DEVICE_ADMIN,adminComponent))})
         Text("ล็อกหน้าจอหลังหยุดเพลง")
        }
        Row(verticalAlignment=Alignment.CenterVertically) { Checkbox(enabled=armedAt==0L,checked=repeatDaily,onCheckedChange={repeatDaily=it}); Text("ตั้งซ้ำทุกวัน") }
        Text("หลัง Fade: "+if(lockAfter) "ล็อกหน้าจอ" else "หยุดเพลงเท่านั้น",fontSize=12.sp)
        Text(if(lockAfter && !adminReady) "ต้องอนุญาต Device Admin ก่อนตั้งเวลา" else "ล็อกหน้าจอโดยไม่ต้อง Root",fontSize=12.sp)
        TextButton(onClick={if(android.os.Build.VERSION.SDK_INT>=31) startActivity(Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM,android.net.Uri.parse("package:"+packageName)))}) { Text(if(exact) "Exact Alarm พร้อม" else "เปิดสิทธิ์ Exact Alarm") }

 TextButton(enabled=armedAt==0L,onClick={if(admin.isAdminActive(adminComponent)) admin.lockNow() else {options=false;setup=true}}) { Text("ทดสอบล็อกหน้าจอ") }
 TextButton(enabled=armedAt==0L,onClick={
  if(admin.isAdminActive(adminComponent)) admin.removeActiveAdmin(adminComponent)
  lockAfter=false
 }) { Text("ยกเลิกสิทธิ์ผู้ดูแลอุปกรณ์") }
 TextButton(enabled=armedAt==0L,onClick={
  if(admin.isAdminActive(adminComponent)) admin.removeActiveAdmin(adminComponent)
  lockAfter=false
  options=false
  startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,android.net.Uri.parse("package:"+packageName)))
 }) { Text("ถอนการติดตั้ง (เปิดข้อมูลแอป)") }
 TextButton(onClick={options=false;setup=true}) { Text("ตรวจสอบสิทธิ์") }
 }},confirmButton={TextButton(onClick={options=false}) { Text("เสร็จสิ้น") }})
    Surface(Modifier.fillMaxSize(), color=MaterialTheme.colorScheme.background) {
     if(setup) {
      Column(Modifier.fillMaxSize().padding(24.dp), verticalArrangement=Arrangement.Center) {
       Text("PERMISSION SETUP",fontSize=28.sp)
       Text("ตรวจสอบสิทธิ์ก่อนใช้งาน")
       TextButton(onClick={if(android.os.Build.VERSION.SDK_INT>=33) requestPermissions(arrayOf(android.Manifest.permission.POST_NOTIFICATIONS),42)}) { Text(if(notifications) "การแจ้งเตือน ✓" else "อนุญาตการแจ้งเตือน Timer") }
       TextButton(onClick={if(android.os.Build.VERSION.SDK_INT>=31) startActivity(Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM,android.net.Uri.parse("package:"+packageName)))}) { Text(if(exact) "Exact alarm ✓" else "อนุญาตตั้งเวลาที่แม่นยำ") }
       TextButton(onClick={startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))}) { Text("ตั้งค่าการทำงานเบื้องหลัง") }
       TextButton(onClick={startActivity(Intent(android.app.admin.DevicePolicyManager.ACTION_ADD_DEVICE_ADMIN).putExtra(android.app.admin.DevicePolicyManager.EXTRA_DEVICE_ADMIN,adminComponent))}) { Text(if(adminReady) "ล็อกหน้าจอ ✓" else "อนุญาตล็อกหน้าจอ") }
       Button(enabled=(!lockAfter || adminReady),onClick={prefs.edit().putBoolean("setup_done",true).apply();setup=false}) { Text("เข้าสู่หน้าหลัก") }
      }
     } else {
      BoxWithConstraints(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing).padding(16.dp)) {
       val clockSize=minOf(maxWidth.value*0.145f,maxHeight.value*0.28f).coerceAtLeast(24f)
       val compact=maxHeight.value<420f
       val space=if(compact) 4.dp else 12.dp
       Column(Modifier.fillMaxSize(),verticalArrangement=Arrangement.spacedBy(space)) {
        Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically) {
         Column(Modifier.weight(1f)) {
          Text("KAI SOUNDGOOD",color=Color(0xFFE4F5FF),fontWeight=FontWeight.Black,fontStyle=FontStyle.Italic,fontSize=if(compact) 22.sp else 32.sp,maxLines=1)
          Text("A U T O  F A D E",color=Color(0xFF36D6BC),fontWeight=FontWeight.Bold,fontSize=12.sp)
         }
         TextButton(onClick={standby=!standby}) { Text(if(standby) "หน้าหลัก" else "StandBy") }
         TextButton(onClick={options=true}) { Text("ตั้งค่า") }
        }
        Column(Modifier.fillMaxWidth().weight(1f),horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=Arrangement.Center) {
         val tint=when(clockStyle){0->Color(0xFF70E8FF);1->Color(0xFF36D6BC);2->Color.White;else->Color(0xFFE4F5FF)}
         Box(Modifier.fillMaxWidth().then(if(clockStyle==0) Modifier.border(2.dp,Brush.horizontalGradient(listOf(Color.Cyan,Color(0xFFB946FF))),RoundedCornerShape(24.dp)) else Modifier).padding(4.dp),contentAlignment=Alignment.Center) {
          if(clockStyle==3) Row(horizontalArrangement=Arrangement.spacedBy(4.dp),verticalAlignment=Alignment.CenterVertically) {
           clock.split(":").forEachIndexed { i,part ->
            if(i>0) Text(":",fontSize=(clockSize*.75f).sp,color=tint)
            Text(part,Modifier.background(Color(0xFF202A38),RoundedCornerShape(8.dp)).padding(horizontal=4.dp),fontSize=(clockSize*.82f).sp,fontWeight=FontWeight.Black,fontFamily=androidx.compose.ui.text.font.FontFamily.Monospace,color=tint,maxLines=1)
           }
          } else Text(clock,fontSize=(clockSize*.82f).sp,fontWeight=if(clockStyle==2) FontWeight.Light else FontWeight.Black,fontFamily=androidx.compose.ui.text.font.FontFamily.Monospace,color=tint,maxLines=1,softWrap=false)
         }
         Text(thaiDate,fontSize=if(compact) 14.sp else 20.sp,color=Color.LightGray)
         if(standby) {
          Text(if(armedAt>0L) "หยุดเพลงใน "+countdown else "ยังไม่ได้ตั้งเวลา",fontSize=24.sp,color=Color(0xFFFFBB64))
          Text(if(playing) "PLAYING" else "NO ACTIVE AUDIO",color=if(playing) Color(0xFF36D6BC) else Color.Gray)
         }
        }
        if(!standby) Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(12.dp)) {
         listOf(0,100).forEach { percent ->
          val accent=if(percent==0) Color(0xFFFF5278) else Color(0xFF36D6BC)
          OutlinedButton(modifier=Modifier.weight(1f),enabled=armedAt==0L && fadeStatus!="FADING",onClick={shortcut(percent)},colors=ButtonDefaults.outlinedButtonColors(contentColor=accent)) {
           Text(if(percent==0) "FADE OUT 0%" else "FADE IN 100%",fontSize=if(compact) 16.sp else 24.sp,fontWeight=FontWeight.Black)
          }
         }
        }
        if(!standby) Row(Modifier.fillMaxWidth().weight(1f),horizontalArrangement=Arrangement.spacedBy(12.dp)) {
         Column(Modifier.weight(1f).fillMaxHeight().background(Color(0xFF14141D),RoundedCornerShape(20.dp)).padding(12.dp),verticalArrangement=Arrangement.SpaceEvenly) {
          Text("ตั้งเวลาหยุดเพลง",color=Color.LightGray,fontSize=14.sp)
          Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically) {
           OutlinedButton(enabled=armedAt==0L,onClick={TimePickerDialog(this@MainActivity,{_,h,m -> hour=h;minute=m},hour,minute,true).show()}) { Text(String.format(Locale.US,"%02d:%02d",hour,minute),fontSize=20.sp) }
           Spacer(Modifier.weight(1f))
           Text(if(armedAt>0L) countdown else "--:--:--",fontSize=22.sp,color=Color(0xFFFFBB64),fontFamily=androidx.compose.ui.text.font.FontFamily.Monospace)
          }
          Text(if(fadeStatus=="FADING") "กำลังลดเสียง" else if(armedAt>0L) "ตั้งเวลาแล้ว" else "พร้อมตั้งเวลา",fontSize=13.sp)
          Button(enabled=!shortcutActive,modifier=Modifier.fillMaxWidth(),colors=ButtonDefaults.buttonColors(containerColor=if(armedAt>0L) Color(0xFF8D3950) else Color(0xFF36D6BC)),onClick={
           if(armedAt>0L){startService(Intent(this@MainActivity,FadeService::class.java).setAction("CANCEL"));armedAt=0L;fadeStatus="CANCELLED"}
           else arm(Calendar.getInstance().apply { set(Calendar.HOUR_OF_DAY,hour);set(Calendar.MINUTE,minute);set(Calendar.SECOND,0);set(Calendar.MILLISECOND,0);if(timeInMillis<=System.currentTimeMillis())add(Calendar.DAY_OF_YEAR,1) }.timeInMillis,false)
          }) { Text(if(armedAt>0L) "ยกเลิก Timer" else "เริ่มตั้งเวลา") }
         }
         Column(Modifier.weight(1f).fillMaxHeight().background(Color(0xFF14141D),RoundedCornerShape(20.dp)).padding(12.dp),verticalArrangement=Arrangement.SpaceEvenly) {
          PlayingStrip(source,playing,fadeStatus=="FADING" || shortcutActive,pulse)
          Text("ระดับเสียง  "+(volume/max*100).toInt()+"%",fontSize=14.sp)
          Slider(enabled=fadeStatus!="FADING" && !shortcutActive,value=volume,onValueChange={volume=it;audio.setStreamVolume(AudioManager.STREAM_MUSIC,it.toInt(),0)},valueRange=0f..max)
          Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically) {
           Text(if(lockAfter) "AUTO LOCK ON" else "AUTO LOCK OFF",fontSize=12.sp,color=Color(0xFFA58AFF))
           Spacer(Modifier.weight(1f))
           TextButton(enabled=armedAt==0L && !shortcutActive,onClick={arm(System.currentTimeMillis()+6000,true)}) { Text("Test Fade") }
          }
         }
        }
        Text(if(lastResult.isNotBlank()) "ล่าสุด: "+lastResult else "FADE 6s  •  "+if(repeatDaily) "REPEAT DAILY" else "ONE TIME",fontSize=12.sp,color=Color.Gray,maxLines=1)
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
  Column(Modifier.weight(1f)) { Text(source,maxLines=1); Text(if(fading) "FADING" else if(playing) "PLAYING" else "NO ACTIVE AUDIO",color=color,fontSize=12.sp) }
  if(playing||fading) Row(horizontalArrangement=Arrangement.spacedBy(3.dp),verticalAlignment=Alignment.CenterVertically) { repeat(6) { i -> Box(Modifier.width(4.dp).height((if(pulse) 8+i*3 else 23-i*3).dp).background(color,RoundedCornerShape(2.dp))) } }
 }
}
