package com.kaisoundgood.autofade
import java.net.*
import java.nio.*
import kotlin.math.*
import androidx.compose.animation.core.animateFloat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.isActive
import android.media.AudioRecord
import android.media.AudioFormat
import android.media.MediaRecorder
import androidx.compose.ui.platform.LocalContext
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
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
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.Alignment
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.Canvas
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.foundation.clickable
import androidx.compose.ui.draw.clip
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
  KaiDiagnostics.install(applicationContext)
  window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
  val prefs = getSharedPreferences("fade_settings", MODE_PRIVATE)
  val audio = getSystemService(AudioManager::class.java)
  setContent {
   var animatedLogo by remember { mutableStateOf(prefs.getBoolean("animated_logo",true)) }
   var logoRevision by remember { mutableIntStateOf(0) }
   val logoFile=java.io.File(filesDir,"kai_logo.gif")
   val logoPicker=rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()){uri->
    if(uri!=null){runCatching{contentResolver.openInputStream(uri)?.use{input->logoFile.outputStream().use{input.copyTo(it)}}};logoRevision++}
   }
   LaunchedEffect(animatedLogo){prefs.edit().putBoolean("animated_logo",animatedLogo).apply()}
   var bandSchedule by remember { mutableStateOf((prefs.getString("band_schedule",DEFAULT_BANDS) ?: DEFAULT_BANDS).let{if(it.trim()==PREVIOUS_DEFAULT_BANDS.trim())DEFAULT_BANDS else it}) }
   var bandEditor by remember { mutableStateOf(false) }
   var bandDraft by remember { mutableStateOf("") }
   LaunchedEffect(bandSchedule){prefs.edit().putString("band_schedule",bandSchedule).apply()}
   var overrideDate by remember { mutableStateOf(prefs.getString("override_date","")?:"") }
   var overrideText by remember { mutableStateOf(prefs.getString("override_text","")?:"") }
   var overrideEditor by remember { mutableStateOf(false) }
   var overrideDraft by remember { mutableStateOf("") }
   var overrideError by remember { mutableStateOf("") }
   val night=Calendar.getInstance().apply{if(get(Calendar.HOUR_OF_DAY)<12)add(Calendar.DAY_OF_YEAR,-1)}
   val nightKey=SimpleDateFormat("yyyy-MM-dd",Locale.US).format(night.time)
   val nightDay=listOf("อา","จ","อ","พ","พฤ","ศ","ส")[night.get(Calendar.DAY_OF_WEEK)-1]
   val manualShowStarts=remember { mutableStateMapOf<String,Int>() }
   val manualShowPauses=remember { mutableStateMapOf<String,Int>() }
   val effectiveSchedule=if(overrideDate==nightKey)nightDay+"\n"+overrideText else bandSchedule
   LaunchedEffect(nightKey){if(overrideDate.isNotEmpty()&&overrideDate!=nightKey){overrideDate="";overrideText="";prefs.edit().remove("override_date").remove("override_text").apply()}}

   var clockStyle by remember { mutableIntStateOf(prefs.getInt("clock_style",0)) }
   var fadeSeconds by remember { mutableIntStateOf(prefs.getInt("shortcut_seconds",5)) }
   var shortcutJob by remember { mutableStateOf<Job?>(null) }
   var fbFlash by remember { mutableStateOf(prefs.getBoolean("fb_flash",false)) }
   var fadeFlash by remember { mutableStateOf(prefs.getBoolean("fade_flash",true)) }
   var fbAlert by remember { mutableStateOf(false) }
   var fadeUp by remember { mutableStateOf(false) }
   var shortcutProgress by remember { mutableIntStateOf(0) }
   var timerProgress by remember { mutableIntStateOf(0) }
   var timerStage by remember { mutableStateOf("MUSIC") }
   var shortcutActive by remember { mutableStateOf(false) }
   val scope=rememberCoroutineScope()
   var clock by remember { mutableStateOf("00:00:00") }
   var thaiDate by remember { mutableStateOf("") }
   var resetConfirm by remember { mutableStateOf(false) }
   var diagnosticsOpen by remember { mutableStateOf(false) }
   var diagnosticsText by remember { mutableStateOf("") }

   var singleAlertColor by remember { mutableStateOf(prefs.getBoolean("single_alert_color",false)) }
   var alertColorIndex by remember { mutableIntStateOf(prefs.getInt("alert_color_index",0).coerceIn(0,6)) }
   val alertPalette=listOf(Color(0xFF36D65A),Color.Yellow,Color.Red,Color.Cyan,Color(0xFFFF9800),Color.Magenta,Color.White)
   LaunchedEffect(singleAlertColor,alertColorIndex){prefs.edit().putBoolean("single_alert_color",singleAlertColor).putInt("alert_color_index",alertColorIndex).apply()}
   var alertEnabled by remember { mutableStateOf(prefs.getBoolean("alert_enabled",true)) }
   var alertWidth by remember { mutableFloatStateOf(prefs.getFloat("alert_width",4f)) }
   var alertSpeed by remember { mutableFloatStateOf(prefs.getFloat("alert_speed",1f)) }
   var alertBrightness by remember { mutableFloatStateOf(prefs.getFloat("alert_brightness",.55f)) }
   var alertStyle by remember { mutableIntStateOf(prefs.getInt("alert_style",0)) }
   var alertPosition by remember { mutableIntStateOf(prefs.getInt("alert_position",0)) }
   LaunchedEffect(alertEnabled,alertWidth,alertSpeed,alertBrightness,alertStyle,alertPosition){prefs.edit().putBoolean("alert_enabled",alertEnabled).putFloat("alert_width",alertWidth).putFloat("alert_speed",alertSpeed).putFloat("alert_brightness",alertBrightness).putInt("alert_style",alertStyle).putInt("alert_position",alertPosition).apply()}
   var playingFlash by remember { mutableStateOf(prefs.getBoolean("playing_flash",true)) }
   var options by remember { mutableStateOf(false) }
   var autoMusicOpen by remember { mutableStateOf(false) }
   var reportOpen by remember { mutableStateOf(false) }
   var rtaPage by remember { mutableStateOf(prefs.getBoolean("rta_page",false)) }
   LaunchedEffect(rtaPage,playingFlash){prefs.edit().putBoolean("rta_page",rtaPage).putBoolean("playing_flash",playingFlash).apply()}
   var standby by remember { mutableStateOf(false) }
   var setup by remember { mutableStateOf(!prefs.getBoolean("setup_done",false)) }
   var exact by remember { mutableStateOf(false) }
   var notifications by remember { mutableStateOf(false) }
   var adminReady by remember { mutableStateOf(false) }
   var timerSettings by remember { mutableStateOf(false) }
   var m32Fade by remember { mutableStateOf(prefs.getBoolean("m32_fade",true)) }
   var m32Fader by remember { mutableStateOf(prefs.getString("m32_fader","/dca/5/fader") ?: "/dca/5/fader") }
   var m32Shutdown by remember { mutableStateOf(prefs.getBoolean("m32_shutdown",true)) }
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
   var backupMessage by remember { mutableStateOf("") }
   var restoreData by remember { mutableStateOf<String?>(null) }
   fun backupIdle()=prefs.getLong("active_target",0L)==0L&&!shortcutActive&&prefs.getString("active_status","") !in listOf("FADING","M32_SEQUENCE")
   val backupPicker=rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")){uri->
    if(uri!=null)backupMessage=runCatching{val data=org.json.JSONObject().put("format","KaiAutoFade").put("version",1)
     for(group in listOf("fade_settings","rta_settings")){val obj=org.json.JSONObject();getSharedPreferences(group,MODE_PRIVATE).all.forEach{(k,v)->if(k in backupKeys(group))obj.put(k,v)};data.put(group,obj)}
     requireNotNull(contentResolver.openOutputStream(uri,"wt")).use{it.write(data.toString(2).toByteArray(Charsets.UTF_8))};"Backup saved"
    }.getOrElse{"Backup failed: "+it.message}
   }
   val restorePicker=rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()){uri->
    if(uri!=null)runCatching{require(backupIdle());val bytes=requireNotNull(contentResolver.openInputStream(uri)).use{java.io.ByteArrayOutputStream().let{out->val buf=ByteArray(4096);while(true){val n=it.read(buf);if(n<0)break;require(out.size()+n<=262144);out.write(buf,0,n)};out.toByteArray()}};require(bytes.size<=262144);val raw=String(bytes,Charsets.UTF_8);validateKaiBackup(raw);restoreData=raw}.onFailure{backupMessage="Restore failed: "+it.message}
   }
   fun arm(at:Long,test:Boolean) { if(!test && lockAfter && !admin.isAdminActive(adminComponent)){setup=true;return}; startForegroundService(Intent(this@MainActivity,FadeService::class.java).putExtra("target",at).putExtra("test",test).putExtra("repeat",repeatDaily).putExtra("lock",lockAfter)); armedAt=at; fadeStatus="ARMED" }
   var dailyConfirm by remember { mutableStateOf(false) }
   if(dailyConfirm) AlertDialog(onDismissRequest={dailyConfirm=false},title={Text("Daily Auto Arm")},text={Text("ตั้ง Timer ซ้ำทุกวันตามเวลาที่เลือก รวมถึง Fade M32 และ Shutdown หากเปิดไว้ กด Cancel เพื่อหยุดการตั้งซ้ำ")},confirmButton={TextButton(onClick={
    dailyConfirm=false
    if(backupIdle()&&armedAt==0L){
     val now=Calendar.getInstance()
     val next=(now.clone() as Calendar).apply{set(Calendar.HOUR_OF_DAY,hour);set(Calendar.MINUTE,minute);set(Calendar.SECOND,0);set(Calendar.MILLISECOND,0);if(timeInMillis-now.timeInMillis<15000L)add(Calendar.DAY_OF_YEAR,1)}
     if(lockAfter&&!admin.isAdminActive(adminComponent)){setup=true}else{
      repeatDaily=true;prefs.edit().putBoolean("repeat",true).commit()
      startForegroundService(Intent(this@MainActivity,FadeService::class.java).putExtra("target",next.timeInMillis).putExtra("test",false).putExtra("repeat",true).putExtra("lock",lockAfter))
      armedAt=next.timeInMillis;fadeStatus="ARMED";timerSettings=false
     }
    }
   }){Text("Arm daily")}},dismissButton={TextButton(onClick={dailyConfirm=false}){Text("Cancel")}})
   fun mediaToggle() {
    if(fadeStatus=="FADING") return
    val key=if(playing) android.view.KeyEvent.KEYCODE_MEDIA_PAUSE else android.view.KeyEvent.KEYCODE_MEDIA_PLAY
    audio.dispatchMediaKeyEvent(android.view.KeyEvent(android.view.KeyEvent.ACTION_DOWN,key))
    audio.dispatchMediaKeyEvent(android.view.KeyEvent(android.view.KeyEvent.ACTION_UP,key))
   }
   val max = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC).toFloat().coerceAtLeast(1f)
   fun shortcut(percent:Int) {
    if(armedAt>0L || fadeStatus=="FADING") return
    fadeUp=percent>0
    shortcutJob?.cancel()
    shortcutJob=scope.launch {
     shortcutProgress=0
     shortcutActive=true
     val from=audio.getStreamVolume(AudioManager.STREAM_MUSIC)
     val to=(max*percent/100f).roundToInt()
     val start=android.os.SystemClock.elapsedRealtime()
     try {
      while(true) {
       val p=((android.os.SystemClock.elapsedRealtime()-start)/(fadeSeconds*1000f)).coerceIn(0f,1f)
       shortcutProgress=(p*100).toInt()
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
     timerProgress=prefs.getInt("fade_progress",0)
     timerStage=prefs.getString("fade_stage","MUSIC") ?: "MUSIC"
     fadeStatus=prefs.getString("active_status","IDLE") ?: "IDLE"
     val sec = ((if(armedAt>0L) armedAt else target.timeInMillis)-now.timeInMillis).coerceAtLeast(0L)/1000
     countdown = String.format(Locale.US,"%02d:%02d:%02d",sec/3600,sec/60%60,sec%60)
     delay(500)
    }
   }
   MaterialTheme(colorScheme = darkColorScheme(primary=Color(0xFF36D6BC), background=Color.Black, surface=Color(0xFF121C29))) {
    if(timerSettings) AlertDialog(onDismissRequest={timerSettings=false},title={Text("ตั้งเวลาปิดเพลง / M32")},text={Column(Modifier.verticalScroll(rememberScrollState())){
      if(armedAt>0L){
       Text("Band Overtime · "+SimpleDateFormat("HH:mm",Locale.US).format(Date(armedAt)))
       Row { listOf(5,10,15,30).forEach{minutes->TextButton(enabled=fadeStatus=="ARMED"&&armedAt-System.currentTimeMillis()>15000L,onClick={startForegroundService(Intent(this@MainActivity,FadeService::class.java).setAction("OVERTIME").putExtra("minutes",minutes));timerSettings=false}){Text("+$minutes")}} }
       Text("เลื่อนเฉพาะรอบนี้ · นาที",fontSize=11.sp)
      }else{
      TextButton(onClick={TimePickerDialog(this@MainActivity,{_,h,m->hour=h;minute=m},hour,minute,true).show()}){Text(String.format(Locale.US,"%02d:%02d",hour,minute))}
      Row(verticalAlignment=Alignment.CenterVertically){Checkbox(checked=m32Fade,onCheckedChange={m32Fade=it;prefs.edit().putBoolean("m32_fade",it).apply()});Text("Fade M32 หลังหยุดเพลง")}
      val choices=(1..8).map{"DCA "+it to "/dca/$it/fader"}+(1..32).map{"CH "+it to "/ch/"+it.toString().padStart(2,'0')+"/mix/fader"}+(1..16).map{"BUS "+it to "/bus/"+it.toString().padStart(2,'0')+"/mix/fader"}+listOf("Main LR" to "/main/st/mix/fader")
      var expanded by remember { mutableStateOf(false) }
      Box { OutlinedButton(enabled=m32Fade,onClick={expanded=true}){Text(choices.firstOrNull{it.second==m32Fader}?.first ?: "DCA 5")}
       DropdownMenu(expanded=expanded,onDismissRequest={expanded=false}){choices.forEach{(label,path)->DropdownMenuItem(text={Text(label)},onClick={m32Fader=path;prefs.edit().putString("m32_fader",path).apply();expanded=false})}}
      }
      Text("Fade 5 วินาที / รอ 5 วินาที")
      Row(verticalAlignment=Alignment.CenterVertically){Checkbox(checked=m32Shutdown,enabled=m32Fade,onCheckedChange={m32Shutdown=it;prefs.edit().putBoolean("m32_shutdown",it).apply()});Text("ขอ Shutdown M32")}
      Text("Shutdown ยังไม่ยืนยันจากเครื่องจริง",fontSize=12.sp)
      TextButton(enabled=armedAt==0L&&!shortcutActive,onClick={dailyConfirm=true;timerSettings=false}){Text("Daily Auto Arm · ตั้งซ้ำทุกวัน")}
      }
    }},confirmButton={TextButton(onClick={timerSettings=false}){Text("เสร็จสิ้น")}})
    if(backupMessage.isNotEmpty())AlertDialog(onDismissRequest={backupMessage=""},title={Text("Backup / Restore")},text={Text(backupMessage)},confirmButton={TextButton(onClick={backupMessage=""}){Text("OK")}})
    restoreData?.let{raw->AlertDialog(onDismissRequest={restoreData=null},title={Text("Restore Settings")},text={Text("แทนที่การตั้งค่าแอปจากไฟล์ ไม่กู้คืน Timer ที่กำลังทำงาน และปิด EQ WRITE เพื่อความปลอดภัย")},confirmButton={TextButton(onClick={
     restoreData=null
     if(backupIdle())runCatching{val data=validateKaiBackup(raw);for(group in listOf("fade_settings","rta_settings")){val editor=getSharedPreferences(group,MODE_PRIVATE).edit();backupKeys(group).forEach{editor.remove(it)};val obj=data.getJSONObject(group);obj.keys().forEach{k->if(k in backupKeys(group)){when(val v=obj.get(k)){is Boolean->editor.putBoolean(k,v);is String->editor.putString(k,v);is Number->if(k in backupFloatKeys)editor.putFloat(k,v.toFloat())else editor.putInt(k,v.toInt())}}};if(group=="rta_settings")editor.putBoolean("write_wanted",false);check(editor.commit())};recreate()}.onFailure{backupMessage="Restore failed: "+it.message}
    }){Text("Restore")}},dismissButton={TextButton(onClick={restoreData=null}){Text("Cancel")}})}
    if(diagnosticsOpen)AlertDialog(onDismissRequest={diagnosticsOpen=false},title={Text("Diagnostics")},text={Column(Modifier.heightIn(max=260.dp).verticalScroll(rememberScrollState())){Text(diagnosticsText,fontSize=11.sp)}},confirmButton={TextButton(onClick={val clipboard=getSystemService(android.content.ClipboardManager::class.java);clipboard.setPrimaryClip(android.content.ClipData.newPlainText("Kai diagnostics",diagnosticsText))}){Text("Copy")}},dismissButton={Row{TextButton(onClick={KaiDiagnostics.clear(this@MainActivity);diagnosticsText="No crash log"}){Text("Clear")};TextButton(onClick={diagnosticsOpen=false}){Text("Done")}}})
    if(resetConfirm) AlertDialog(onDismissRequest={resetConfirm=false},title={Text("คืนค่าเริ่มต้น")},text={Text("ล้างการตั้งค่าแอปเท่านั้น ไม่เปลี่ยนค่า EQ บน M32")},confirmButton={TextButton(onClick={if(armedAt==0L&&!shortcutActive){prefs.edit().clear().putBoolean("setup_done",true).commit();getSharedPreferences("rta_settings",MODE_PRIVATE).edit().clear().commit();recreate()};resetConfirm=false}){Text("รีเซ็ต")}},dismissButton={TextButton(onClick={resetConfirm=false}){Text("ยกเลิก")}})
    if(autoMusicOpen) AutoMusicDialog(this@MainActivity){autoMusicOpen=false}
    if(reportOpen) DailyReportDialog(this@MainActivity){reportOpen=false}
    if(overrideEditor) AlertDialog(onDismissRequest={overrideEditor=false},title={Text("Schedule Override · "+nightKey)},text={Column(Modifier.verticalScroll(rememberScrollState())){
     Text("เฉพาะคืนนี้ ถึงเที่ยงวันถัดไป · ไม่เปลี่ยน Timer")
     OutlinedTextField(value=overrideDraft,onValueChange={overrideDraft=it;overrideError=""},modifier=Modifier.fillMaxWidth().height(180.dp),label={Text("22.00-23.30 ชื่อวง")})
     if(overrideError.isNotEmpty())Text(overrideError,color=Color.Red)
     TextButton(onClick={overrideDate="";overrideText="";prefs.edit().remove("override_date").remove("override_text").commit();overrideEditor=false}){Text("กลับไปใช้ตารางประจำ")}
    }},confirmButton={TextButton(onClick={
     val lines=overrideDraft.lines().map{it.trim()}.filter{it.isNotEmpty()}
     val pattern=Regex("""^([01]?\d|2[0-3])[.:]([0-5]\d)\s*[-–]\s*([01]?\d|2[0-3])[.:]([0-5]\d)\s+.+$""")
     val slots=bandSlots(nightDay+"\n"+lines.joinToString("\n"),nightDay)
     if(lines.size>8||lines.any{!pattern.matches(it)}||slots.size!=lines.size||slots.zipWithNext().any{it.first.end>it.second.start})overrideError="ตรวจสอบเวลา รูปแบบ และช่วงเวลาที่ซ้อนกัน (สูงสุด 8 วง)"
     else{overrideDate=nightKey;overrideText=lines.joinToString("\n");prefs.edit().putString("override_date",overrideDate).putString("override_text",overrideText).commit();overrideEditor=false}
    }){Text("ใช้เฉพาะคืนนี้")}},dismissButton={TextButton(onClick={overrideEditor=false}){Text("ยกเลิก")}})
    if(bandEditor) AlertDialog(onDismissRequest={bandEditor=false},title={Text("Live Band Schedule")},text={OutlinedTextField(value=bandDraft,onValueChange={bandDraft=it},modifier=Modifier.fillMaxWidth().height(300.dp),label={Text("ตารางวงรายสัปดาห์")})},confirmButton={TextButton(onClick={bandSchedule=bandDraft;bandEditor=false}){Text("บันทึก")}},dismissButton={TextButton(onClick={bandEditor=false}){Text("ยกเลิก")}})
    if(options) androidx.compose.ui.window.Dialog(onDismissRequest={options=false},properties=androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth=false)){
     Surface(Modifier.fillMaxSize().padding(8.dp),shape=RoundedCornerShape(12.dp)){
      Column(Modifier.fillMaxSize().padding(12.dp)){
       Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically){Text("ตั้งค่า Kai Auto Fade",fontWeight=FontWeight.Bold,modifier=Modifier.weight(1f));TextButton(onClick={options=false}){Text("เสร็จสิ้น")}}
       Row(Modifier.weight(1f).fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(12.dp)){
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState())){
         Text("เปิด / ปิด",fontWeight=FontWeight.Bold)
        Row(verticalAlignment=Alignment.CenterVertically){Checkbox(checked=fbFlash,onCheckedChange={fbFlash=it;prefs.edit().putBoolean("fb_flash",it).apply()});Text("FB Flash")}
        Row(verticalAlignment=Alignment.CenterVertically){Checkbox(checked=fadeFlash,onCheckedChange={fadeFlash=it;prefs.edit().putBoolean("fade_flash",it).apply()});Text("Fade Flash")}
        Row(verticalAlignment=Alignment.CenterVertically){Checkbox(checked=playingFlash,onCheckedChange={playingFlash=it});Text("Playing Flash")}
        Row(verticalAlignment=Alignment.CenterVertically){Checkbox(checked=animatedLogo,onCheckedChange={animatedLogo=it});Text("Animated Logo")}
        Row(verticalAlignment=Alignment.CenterVertically){Checkbox(checked=alertEnabled,onCheckedChange={alertEnabled=it});Text("เปิดการแจ้งเตือนด้วยแสง")}
        Row(verticalAlignment=Alignment.CenterVertically) {
         Checkbox(enabled=armedAt==0L,checked=lockAfter,onCheckedChange={enabled -> lockAfter=enabled; if(enabled && !admin.isAdminActive(adminComponent)) startActivity(Intent(android.app.admin.DevicePolicyManager.ACTION_ADD_DEVICE_ADMIN).putExtra(android.app.admin.DevicePolicyManager.EXTRA_DEVICE_ADMIN,adminComponent))})
         Text("ล็อกหน้าจอหลังหยุดเพลง")
        }
        Row(verticalAlignment=Alignment.CenterVertically) { Checkbox(enabled=armedAt==0L,checked=repeatDaily,onCheckedChange={repeatDaily=it}); Text("ตั้งซ้ำทุกวัน") }
        Text("หลัง Fade: "+if(lockAfter) "ล็อกหน้าจอ" else "หยุดเพลงเท่านั้น",fontSize=12.sp)
        Text(if(lockAfter && !adminReady) "ต้องอนุญาต Device Admin ก่อนตั้งเวลา" else "ล็อกหน้าจอโดยไม่ต้อง Root",fontSize=12.sp)
        }
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState())){
         Text("ปรับระดับ",fontWeight=FontWeight.Bold)
        Text("ขนาดเส้น "+alertWidth.toInt()+" dp")
        Slider(value=alertWidth,onValueChange={alertWidth=it},valueRange=1f..12f)
        Text(String.format(Locale.US,"ความถี่ %.1f Hz",alertSpeed))
        Slider(value=alertSpeed,onValueChange={alertSpeed=it},valueRange=.25f..2f)
        Text("ความสว่าง "+(alertBrightness*100).toInt()+"%")
        Slider(value=alertBrightness,onValueChange={alertBrightness=it},valueRange=.1f..1f)
        Text("ระยะเวลา Fade ปุ่มลัด: "+fadeSeconds+" วินาที")
        Slider(value=fadeSeconds.toFloat(),onValueChange={fadeSeconds=it.roundToInt();prefs.edit().putInt("shortcut_seconds",fadeSeconds).apply()},valueRange=1f..15f,steps=13)
        }
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState())){
         Text("รูปแบบ",fontWeight=FontWeight.Bold)
         KaiSettingChoice("สี",listOf("Auto Color","Single Color"),if(singleAlertColor)1 else 0){singleAlertColor=it==1}
        if(singleAlertColor) Row(verticalAlignment=Alignment.CenterVertically){alertPalette.forEachIndexed{i,c->Box(Modifier.size(32.dp).padding(3.dp).background(c,RoundedCornerShape(6.dp)).border(if(alertColorIndex==i)3.dp else 1.dp,if(alertColorIndex==i)Color.White else Color.Gray,RoundedCornerShape(6.dp)).clickable{alertColorIndex=i})}}
         KaiSettingChoice("รูปแบบแสง",listOf("ไล่แสงนุ่ม","เส้นคงที่","ขอบเรือง"),alertStyle){alertStyle=it}
         KaiSettingChoice("ตำแหน่ง",listOf("รอบจอ","ด้านบน","ด้านล่าง","ซ้ายและขวา","มุมทั้งสี่"),alertPosition){alertPosition=it}
         KaiSettingChoice("นาฬิกา",listOf("Modern Bold","Digital LED","Minimal","Flip style"),clockStyle){clockStyle=it;prefs.edit().putInt("clock_style",it).apply()}
        }
        Column(Modifier.weight(1.25f).verticalScroll(rememberScrollState())){
         Text("เครื่องมือ / สิทธิ์",fontWeight=FontWeight.Bold)
        TextButton(onClick={diagnosticsText=KaiDiagnostics.read(this@MainActivity);diagnosticsOpen=true}){Text("Crash Log / Diagnostics")}
        TextButton(onClick={backupPicker.launch("KaiAutoFade-settings.json")}){Text("Backup Settings")}
        TextButton(enabled=armedAt==0L&&!shortcutActive,onClick={if(backupIdle())restorePicker.launch(arrayOf("application/json","text/plain"))}){Text("Restore Settings")}
        TextButton(enabled=armedAt==0L&&!shortcutActive,onClick={resetConfirm=true}){Text("คืนค่าเริ่มต้นของแอป",color=Color(0xFFFFBB64))}
        TextButton(onClick={logoPicker.launch(arrayOf("image/gif"))}){Text(if(logoFile.exists()) "เปลี่ยนไฟล์ GIF โลโก้" else "เลือกไฟล์ GIF โลโก้ (ยังไม่ได้เลือก)")}
        TextButton(onClick={options=false;reportOpen=true}){Text("Daily Report")}
        TextButton(onClick={bandDraft=bandSchedule;options=false;bandEditor=true}){Text("แก้ไขตารางวง / Live Band Schedule")}
        TextButton(onClick={overrideDraft=if(overrideDate==nightKey)overrideText else bandSlots(bandSchedule,nightDay).joinToString("\n"){it.time+" "+it.name};overrideError="";options=false;overrideEditor=true}){Text(if(overrideDate==nightKey)"Schedule Override · ACTIVE" else "Schedule Override · คืนนี้")}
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
        }
       }
      }
     }
    }
    Box(Modifier.fillMaxSize()){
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
       val clockSize=minOf(maxWidth.value*0.145f,maxHeight.value*(if(rtaPage) .085f else .28f)).coerceAtLeast(24f)
       val compact=maxHeight.value<420f
       val space=if(compact || rtaPage) 4.dp else 12.dp
       Column(Modifier.fillMaxSize(),verticalArrangement=Arrangement.spacedBy(space)) {
        Box(Modifier.fillMaxWidth().height(if(compact || rtaPage) 54.dp else 76.dp)) {
         Text(thaiDate,modifier=Modifier.align(Alignment.CenterStart).fillMaxWidth(.30f).padding(start=12.dp),fontSize=if(compact||rtaPage) 14.sp else 18.sp,color=Color.LightGray,maxLines=2)
         Column(Modifier.align(Alignment.Center),horizontalAlignment=Alignment.CenterHorizontally) {
          if(logoFile.exists() && logoRevision>=0 && android.os.Build.VERSION.SDK_INT>=28){
           key(logoRevision,animatedLogo){KaiGifLogo(logoFile,animatedLogo,Modifier.height(if(compact||rtaPage)54.dp else 76.dp).width(150.dp))}
          }else{
          Text("KAI SOUNDGOOD",style=TextStyle(brush=Brush.verticalGradient(listOf(Color.White,Color(0xFF829DBB),Color.White)),fontWeight=FontWeight.Black,fontStyle=FontStyle.Italic,letterSpacing=1.5.sp,fontSize=if(compact || rtaPage) 32.sp else 48.sp),maxLines=1)

          }
         }
         Row(Modifier.align(Alignment.CenterEnd),verticalAlignment=Alignment.CenterVertically) {
          if(!rtaPage)TextButton(onClick={autoMusicOpen=true}){Text("MUSIC")}
          TextButton(onClick={rtaPage=!rtaPage;standby=false}) { Text(if(rtaPage) "HOME" else "+ RTA") }
          TextButton(onClick={standby=!standby}) { Text(if(standby) "หน้าหลัก" else "StandBy") }
          TextButton(onClick={options=true}) { Text("ตั้งค่า") }
         }
        }
        Row(Modifier.fillMaxWidth().then(if(!rtaPage)Modifier.weight(1f) else Modifier),horizontalArrangement=Arrangement.spacedBy(8.dp),verticalAlignment=Alignment.CenterVertically){
        Column(Modifier.weight(if(rtaPage&&!standby)2.1f else 1f),verticalArrangement=Arrangement.spacedBy(5.dp)){
        Column(Modifier.fillMaxWidth().then(if(rtaPage) Modifier.height((clockSize*1.5f+26f).dp) else Modifier.weight(1f)),horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=Arrangement.Center) {
         val tint=when(clockStyle){0->Color(0xFF70E8FF);1->Color(0xFF36D6BC);2->Color.White;else->Color(0xFFE4F5FF)}
         Box(Modifier.fillMaxWidth().then(if(clockStyle==0) Modifier.background(Brush.verticalGradient(listOf(Color(0xFF0D1522),Color.Black)),RoundedCornerShape(24.dp)).border(1.dp,Color(0xFF26384B),RoundedCornerShape(24.dp)) else Modifier).padding(4.dp),contentAlignment=Alignment.Center) {
          Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically){
          BandSchedulePanel(effectiveSchedule,clock,false,Modifier.weight(1f),manualShowStarts,manualShowPauses)
          Box(Modifier.weight(1.05f),contentAlignment=Alignment.Center){
          if(clockStyle==0) BoxWithConstraints(Modifier.fillMaxWidth(),contentAlignment=Alignment.Center) {
           val density=androidx.compose.ui.platform.LocalDensity.current
           val fs=with(density) { minOf(maxWidth.value*.183f,clockSize*1.05f).dp.toSp() }
           Text(clock,style=TextStyle(fontFamily=androidx.compose.ui.text.font.FontFamily.SansSerif,fontWeight=FontWeight.Black,fontSize=fs,letterSpacing=(-1).sp,fontFeatureSettings="tnum",color=Color(0xFFF4F8FF)),maxLines=1,softWrap=false)
          } else if(clockStyle==1) NeonClock(clock,Modifier.fillMaxWidth().height((clockSize*.86f).dp),false)
          else if(clockStyle==3) Row(horizontalArrangement=Arrangement.spacedBy(4.dp),verticalAlignment=Alignment.CenterVertically) {
           clock.split(":").forEachIndexed { i,part ->
            if(i>0) Text(":",fontSize=(clockSize*.75f).sp,color=tint)
            Text(part,Modifier.background(Color(0xFF202A38),RoundedCornerShape(8.dp)).padding(horizontal=4.dp),fontSize=(clockSize*.82f).sp,fontWeight=FontWeight.Black,fontFamily=androidx.compose.ui.text.font.FontFamily.Monospace,color=tint,maxLines=1)
           }
          } else Text(clock,fontSize=(clockSize*.82f).sp,fontWeight=if(clockStyle==2) FontWeight.Light else FontWeight.Black,fontFamily=androidx.compose.ui.text.font.FontFamily.Monospace,color=tint,maxLines=1,softWrap=false)
          }
          BandSchedulePanel(effectiveSchedule,clock,true,Modifier.weight(.65f),manualShowStarts,manualShowPauses,true)
          }
         }

         if(standby) {
          Text(if(armedAt>0L) "หยุดเพลงใน "+countdown else "ยังไม่ได้ตั้งเวลา",fontSize=24.sp,color=Color(0xFFFFBB64))
          Text(if(playing) "PLAYING" else "NO ACTIVE AUDIO",color=if(playing) Color(0xFF36D6BC) else Color.Gray)
         }
        }
        if(!standby) Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(12.dp)) {
         listOf(0,100).forEach { percent ->
          val accent=if(percent==0) Color(0xFFFF5278) else Color(0xFF36D6BC)
          val enabled=armedAt==0L && fadeStatus!="FADING"
          val shape=RoundedCornerShape(18.dp)
          Row(Modifier.weight(1f).clip(shape).background(Brush.verticalGradient(listOf(accent.copy(alpha=.40f),Color(0xFF080B13),accent.copy(alpha=.20f)))).border(2.dp,accent.copy(alpha=if(enabled) 1f else .3f),shape).clickable(enabled=enabled){shortcut(percent)}.padding(horizontal=12.dp,vertical=if(compact || rtaPage) 3.dp else 10.dp),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.Center) {
           Text(if(percent==0) "≪" else "≫",color=accent,fontSize=30.sp,fontWeight=FontWeight.Black)
           Spacer(Modifier.width(12.dp))
           Column(horizontalAlignment=Alignment.CenterHorizontally) {
            Text(if(percent==0) "FADE OUT 0%" else "FADE IN 100%",color=Color.White,fontSize=if(compact || rtaPage) 18.sp else 26.sp,fontWeight=FontWeight.Black,fontStyle=FontStyle.Italic)
            Text(if(percent==0) "ค่อย ๆ ลดเสียง" else "ค่อย ๆ เพิ่มเสียง",color=accent,fontSize=11.sp)
           }
          }
         }
        }
        }
        if(rtaPage&&!standby) BandSchedulePanel(effectiveSchedule,clock,true,Modifier.weight(1f),manualShowStarts,manualShowPauses,false)
        }
        if(!standby && rtaPage) {
         Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically) {
          TextButton(enabled=armedAt==0L||fadeStatus=="ARMED",onClick={timerSettings=true}){Text(String.format(Locale.US,"%02d:%02d",hour,minute))}
          TextButton(enabled=!shortcutActive,onClick={if(armedAt>0L){startService(Intent(this@MainActivity,FadeService::class.java).setAction("CANCEL"));armedAt=0L;fadeStatus="CANCELLED"}else arm(Calendar.getInstance().apply{set(Calendar.HOUR_OF_DAY,hour);set(Calendar.MINUTE,minute);set(Calendar.SECOND,0);set(Calendar.MILLISECOND,0);if(timeInMillis<=System.currentTimeMillis())add(Calendar.DAY_OF_YEAR,1)}.timeInMillis,false)}){Text(if(armedAt>0L)"ยกเลิก Timer" else "เริ่ม Timer")}
          Text(if(armedAt>0L)countdown else "--:--:--",color=Color(0xFFFFBB64),fontSize=14.sp)
          Spacer(Modifier.width(8.dp))
          Row(Modifier.background(if(playing) Color(0xFF123D32) else Color(0xFF252A33),RoundedCornerShape(8.dp)).padding(horizontal=6.dp),verticalAlignment=Alignment.CenterVertically) {
           Box(Modifier.size(9.dp).background(if(playing && pulse) Color(0xFF36D6BC) else Color.DarkGray,RoundedCornerShape(50)))
           Spacer(Modifier.width(5.dp))
           Text(if(playing)"PLAYING" else "NO AUDIO",color=if(playing)Color(0xFF36D6BC) else Color.LightGray,fontSize=11.sp,fontWeight=FontWeight.Bold)
           TextButton(enabled=fadeStatus!="FADING",onClick={mediaToggle()}){Text(if(playing)"Ⅱ PAUSE" else "▶ PLAY",color=if(playing)Color(0xFFFFBB64) else Color(0xFF36D6BC),fontWeight=FontWeight.Bold)}
          }
          Slider(value=volume,onValueChange={volume=it;audio.setStreamVolume(AudioManager.STREAM_MUSIC,it.toInt(),0)},valueRange=0f..max,enabled=!shortcutActive&&fadeStatus!="FADING",modifier=Modifier.weight(1f))
          Text((volume/max*100).toInt().toString()+"%",fontSize=12.sp)
          TextButton(enabled=armedAt==0L,onClick={lockAfter=!lockAfter;if(lockAfter&&!adminReady)setup=true}){Text(if(lockAfter)"LOCK ON" else "LOCK OFF",fontSize=10.sp)}
         }
         RtaMonitor(Modifier.fillMaxWidth().weight(1f),fbFlash,{fbFlash=it;prefs.edit().putBoolean("fb_flash",it).apply()},{fbAlert=it})
        }
        if(!standby && !rtaPage) Row(Modifier.fillMaxWidth().weight(1f),horizontalArrangement=Arrangement.spacedBy(12.dp)) {
         Column(Modifier.weight(1f).fillMaxHeight().background(Brush.verticalGradient(listOf(Color(0xFF19283D),Color(0xFF080C16),Color(0xFF102035))),RoundedCornerShape(20.dp)).border(1.dp,Color(0xFF356A9B),RoundedCornerShape(20.dp)).padding(12.dp),verticalArrangement=Arrangement.SpaceEvenly) {
          Text("ตั้งเวลาหยุดเพลง",color=Color.LightGray,fontSize=14.sp)
          Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically) {
           OutlinedButton(enabled=armedAt==0L||fadeStatus=="ARMED",onClick={timerSettings=true}) { Text(String.format(Locale.US,"%02d:%02d",hour,minute),fontSize=20.sp) }
           Spacer(Modifier.weight(1f))
           Text(if(armedAt>0L) countdown else "--:--:--",fontSize=22.sp,color=Color(0xFFFFBB64),fontFamily=androidx.compose.ui.text.font.FontFamily.Monospace)
          }
          Text(if(shortcutActive) "FADE $shortcutProgress%" else if(fadeStatus=="M32_SEQUENCE") "$timerStage $timerProgress%" else if(fadeStatus=="FADING") "MUSIC $timerProgress%" else if(armedAt>0L) "ตั้งเวลาแล้ว" else "พร้อมตั้งเวลา",fontSize=13.sp)
          Button(enabled=!shortcutActive,modifier=Modifier.fillMaxWidth(),colors=ButtonDefaults.buttonColors(containerColor=if(armedAt>0L) Color(0xFF8D3950) else Color(0xFF36D6BC)),onClick={
           if(armedAt>0L){startService(Intent(this@MainActivity,FadeService::class.java).setAction("CANCEL"));armedAt=0L;fadeStatus="CANCELLED"}
           else arm(Calendar.getInstance().apply { set(Calendar.HOUR_OF_DAY,hour);set(Calendar.MINUTE,minute);set(Calendar.SECOND,0);set(Calendar.MILLISECOND,0);if(timeInMillis<=System.currentTimeMillis())add(Calendar.DAY_OF_YEAR,1) }.timeInMillis,false)
          }) { Text(if(armedAt>0L) "ยกเลิก Timer" else "เริ่มตั้งเวลา") }
         }
         Column(Modifier.weight(1f).fillMaxHeight().background(Brush.verticalGradient(listOf(Color(0xFF19283D),Color(0xFF080C16),Color(0xFF102035))),RoundedCornerShape(20.dp)).border(1.dp,Color(0xFF356A9B),RoundedCornerShape(20.dp)).padding(12.dp),verticalArrangement=Arrangement.SpaceEvenly) {
          Row(verticalAlignment=Alignment.CenterVertically){ Box(Modifier.weight(1f)){PlayingStrip(if(shortcutActive)"FADE $shortcutProgress%" else if(fadeStatus=="FADING"||fadeStatus=="M32_SEQUENCE")"$timerStage $timerProgress%" else source,playing,fadeStatus=="FADING" || fadeStatus=="M32_SEQUENCE" || shortcutActive,pulse)}; TextButton(enabled=fadeStatus!="FADING",onClick={mediaToggle()}){Text(if(playing)"PAUSE" else "PLAY")} }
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
    val alertColor=when{fadeFlash&&fadeStatus=="M32_SEQUENCE"->Color(0xFFFF9800);fadeFlash&&fadeStatus=="FADING"->Color.Red;fadeFlash&&shortcutActive->if(fadeUp)Color(0xFF36D6BC) else Color.Red;fbFlash&&fbAlert&&rtaPage&&!standby->Color.Yellow;playingFlash&&playing->Color(0xFF36D65A);else->null}
    if(alertEnabled)alertColor?.let{ScreenPulse(if(singleAlertColor)alertPalette[alertColorIndex] else it,alertWidth,if(shortcutActive||fadeStatus=="FADING"||fadeStatus=="M32_SEQUENCE") (alertSpeed*1.5f).coerceAtMost(2f) else alertSpeed,alertBrightness,alertStyle,alertPosition)}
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

@Composable
private fun NeonClock(clock:String, modifier:Modifier, glow:Boolean) {
 Canvas(modifier) {
  val unit=minOf(size.width/760f,size.height/120f)
  val ox=(size.width-760f*unit)/2f
  val oy=(size.height-120f*unit)/2f
  val masks=listOf("abcdef","bc","abdeg","abcdg","bcfg","acdfg","acdefg","abc","abcdefg","abcdfg")
  val segments=listOf(
   floatArrayOf(13f,3f,67f,3f,75f,10f,67f,17f,13f,17f,5f,10f),
   floatArrayOf(70f,20f,78f,12f,78f,49f,70f,57f,64f,49f,64f,26f),
   floatArrayOf(70f,63f,78f,71f,78f,108f,70f,116f,64f,108f,64f,71f),
   floatArrayOf(13f,103f,67f,103f,75f,110f,67f,117f,13f,117f,5f,110f),
   floatArrayOf(10f,63f,16f,71f,16f,108f,8f,116f,2f,108f,2f,71f),
   floatArrayOf(8f,12f,16f,20f,16f,49f,8f,57f,2f,49f,2f,20f),
   floatArrayOf(13f,53f,67f,53f,75f,60f,67f,67f,13f,67f,5f,60f)
  )
  var x=56f
  clock.forEachIndexed { index,ch ->
   val tint=if(index>=6 && glow) Color(0xFFE66AFF) else Color(0xFF46CFFF)
   if(ch==':') {
    for(y in listOf(38f,82f)) {
     val center=Offset(ox+(x+12f)*unit,oy+y*unit)
     if(glow) drawCircle(tint.copy(alpha=.22f),12f*unit,center)
     drawCircle(tint,6f*unit,center)
    }
    x+=40f
   } else {
    val mask=masks.getOrElse(ch.digitToIntOrNull()?:0){masks[0]}
    segments.forEachIndexed { i,pts ->
     val path=Path()
     for(j in pts.indices step 2) {
      val px=ox+(x+pts[j]+(120f-pts[j+1])*.12f)*unit
      val py=oy+pts[j+1]*unit
      if(j==0) path.moveTo(px,py) else path.lineTo(px,py)
     }
     path.close()
     if(('a'+i) in mask) {
      if(glow) for(w in listOf(13f,8f,4f)) drawPath(path,tint.copy(alpha=.10f),style=Stroke(w*unit))
      drawPath(path,Brush.verticalGradient(listOf(Color.White,tint,Color.White),startY=oy,endY=oy+120f*unit))
     } else drawPath(path,tint.copy(alpha=.055f))
    }
    x+=92f
   }
  }
 }
}

class M32SpectrumProbe(ip:String) : java.io.Closeable {
 private val socket=DatagramSocket().apply { connect(InetAddress.getByName(ip),10023);soTimeout=40;receiveBufferSize=32768 }
 private val packet=DatagramPacket(ByteArray(4096),4096)
 private fun str(s:String):ByteArray {val b=(s+"\u0000").toByteArray(Charsets.UTF_8);return b+ByteArray((4-b.size%4)%4)}
 var sourceLabel:String="UNKNOWN"
  private set
 fun subscribe() {
  val query=str("/-stat/rtasource");socket.send(DatagramPacket(query,query.size))
  for(path in listOf("/meters/15")) {
   val b=str("/meters")+str(",s")+str(path)
   socket.send(DatagramPacket(b,b.size))
  }
 }
 fun read():List<Float>? {
  val p=packet;p.length=p.data.size
  try {socket.receive(p)} catch(e:SocketTimeoutException){return null}
  return try {
   val b=ByteBuffer.wrap(p.data,0,p.length).order(ByteOrder.BIG_ENDIAN)
   fun readStr():String {val start=b.position();while(b.hasRemaining()&&b.get()!=0.toByte()){};val end=b.position()-1;require(end>=start&&p.data[end]==0.toByte());b.position((b.position()+3) and -4);return String(p.data,start,end-start,Charsets.UTF_8)}
   val path=readStr()
   if(path=="/-stat/rtasource") {
    require(readStr()==",i");val raw=b.int
    val post=raw in 98..170;val n=if(post) raw-98 else raw
    sourceLabel=when(n){in 0..31->"CH ${n+1}";in 32..39->"AUX ${n-31}";in 40..47->"FX RETURN ${n-39}";in 48..63->"BUS ${n-47}";in 64..69->"MATRIX ${n-63}";70->"LR";71->"MONO";72->"MONITOR";else->"UNKNOWN ($raw)"}+if(post) " POST" else " PRE"
    return null
   }
   require(path=="/meters/15");require(readStr()==",b")
   val len=b.int;require(len>=4&&len<=b.remaining());b.order(ByteOrder.LITTLE_ENDIAN)
   val count=b.int
   require(len==204 && count==50 && b.remaining()>=200)
   List(100) { (b.short.toInt()/256f).also { require(it<=0f) } }
  } catch(e:Exception){null}
 }
 override fun close(){socket.close()}
}

enum class CaptureKind { ANDROID_MIC, USB_INTERFACE, MIXER_RTA_VERIFIED }
data class AudioFrame(val pcm: ShortArray, val sampleRate: Int, val timestampMs: Long, val source: CaptureKind)
data class SpectrumFrame(val binsDbfs: DoubleArray, val binHz: Double, val timestampMs: Long, val source: CaptureKind)
class RtaAudioPipeline(private val fftSize:Int=4096) {
 init { require(fftSize in 256..16384 && fftSize.countOneBits()==1) }
 fun process(frame: AudioFrame):SpectrumFrame? {
  if(frame.sampleRate !in 8000..192000 || frame.pcm.size<fftSize) return null
  val re=DoubleArray(fftSize);val im=DoubleArray(fftSize)
  for(i in 0 until fftSize) re[i]=frame.pcm[i]/32768.0*(0.5-0.5*cos(2*PI*i/(fftSize-1)))
  var j=0
  for(i in 1 until fftSize){var bit=fftSize shr 1;while(j and bit !=0){j=j xor bit;bit=bit shr 1};j=j xor bit;if(i<j){val tmp=re[i];re[i]=re[j];re[j]=tmp}}
  var len=2
  while(len<=fftSize){val theta=-2*PI/len;val wr=cos(theta);val wi=sin(theta)
   for(start in 0 until fftSize step len){var cr=1.0;var ci=0.0
    for(k in 0 until len/2){val a=start+k;val b=a+len/2;val tr=cr*re[b]-ci*im[b];val ti=cr*im[b]+ci*re[b];re[b]=re[a]-tr;im[b]=im[a]-ti;re[a]+=tr;im[a]+=ti;val nr=cr*wr-ci*wi;ci=cr*wi+ci*wr;cr=nr}
   };len=len shl 1
  }
  val bins=DoubleArray(fftSize/2+1){i->20*log10(max(1e-12,hypot(re[i],im[i])/(fftSize*0.25)))}
  return SpectrumFrame(bins,frame.sampleRate.toDouble()/fftSize,frame.timestampMs,frame.source)
 }
}

enum class RtaMode { BAR, LINE, AREA, SPECTROGRAM }
enum class RtaStyle { PIXEL_LED, SMOOTH }

private val cyan=Color(0xFF13BFF2)
private val green=Color(0xFF34D87A)
private val yellow=Color(0xFFF3E35B)
private val orange=Color(0xFFFF9738)
private val red=Color(0xFFF04445)
private fun heat(db:Float, floor:Float):Color {
 val t=((db-floor)/(0f-floor)).coerceIn(0f,1f)
 val stops=listOf(cyan,green,yellow,orange,red)
 val scaled=t*4
 val index=scaled.toInt().coerceIn(0,3)
 return androidx.compose.ui.graphics.lerp(stops[index],stops[index+1],scaled-index)
}

@Composable fun RtaDisplay(levels:List<Float>, history:List<List<Float>>, mode:RtaMode, floorDb:Float, style:RtaStyle, modifier:Modifier=Modifier, peakHoldSetting:String="Off", decaySetting:String="40 dB/sec") {
 val decayRate=decaySetting.substringBefore(" ").toFloatOrNull() ?: 40f
 var displayLevels by remember { mutableStateOf(List(31) { -120f }) }
 var peakLevels by remember { mutableStateOf(List(31) { -120f }) }
 var peakTimes by remember { mutableStateOf(List(31) { 0L }) }
 var lastUpdate by remember { mutableLongStateOf(0L) }
 LaunchedEffect(levels,peakHoldSetting,decaySetting) {
  val now=android.os.SystemClock.elapsedRealtime()
  val dt=if(lastUpdate==0L) 0f else ((now-lastUpdate).coerceIn(0L,1000L))/1000f
  lastUpdate=now
  val next=List(31) { i ->
   val input=levels.getOrElse(i) { -120f }
   if(dt==0f) input else max(input,displayLevels[i]-decayRate*dt)
  }
  displayLevels=next
  val holdMs=when(peakHoldSetting) {"1 sec"->1000L;"3 sec"->3000L;"Inf."->Long.MAX_VALUE;else->0L}
  val updatedTimes=peakTimes.toMutableList()
  val updatedPeaks=peakLevels.toMutableList()
  for(i in 0 until 31) {
   val current=next[i]
   if(current>=updatedPeaks[i] || now-updatedTimes[i]>=holdMs) {
    updatedPeaks[i]=current
    updatedTimes[i]=now
   }
  }
  peakLevels=updatedPeaks
  peakTimes=updatedTimes
 }
 Canvas(modifier.background(Color(0xFF151B21),RoundedCornerShape(8.dp))) {
  val count=31; val dx=size.width/count; val height=size.height
  for(i in 0..4) {
   val y=i*height/4
   drawLine(Color(0xFF34404A),Offset(0f,y),Offset(size.width,y),1f)
  }
  fun y(db:Float)=height*(1f-((db-floorDb)/(0f-floorDb)).coerceIn(0f,1f))
  val led = style == RtaStyle.PIXEL_LED
  val ledRows = 24
  val cellHeight = height / ledRows
  fun drawLedColumn(index:Int, level:Float, alpha:Float=1f) {
   val fraction=((level-floorDb)/(-floorDb)).coerceIn(0f,1f)
   for(j in 0 until ledRows) {
    val t=(j+.5f)/ledRows
    if(t <= fraction) {
     drawRect(heat(floorDb+t*(-floorDb),floorDb).copy(alpha=alpha),
      Offset(index*dx+dx*.12f,height-(j+1)*cellHeight+1.5f),
      androidx.compose.ui.geometry.Size(dx*.76f,(cellHeight-3f).coerceAtLeast(1f)))
    }
   }
  }
  when(mode) {
   RtaMode.BAR -> for(i in 0 until min(count,displayLevels.size)) {
    if(led) drawLedColumn(i,displayLevels[i]) else {
     val yy=y(displayLevels[i]); val barHeight=(height-yy).coerceAtLeast(0f)
     val steps=1
     for(j in 0 until steps) {
      val top=yy+barHeight*j/steps
      val bottom=yy+barHeight*(j+1)/steps
      val db=floorDb+(1f-top/height)*(-floorDb)
      drawRect(Brush.verticalGradient(listOf(heat(displayLevels[i],floorDb),cyan),startY=yy,endY=height.coerceAtLeast(yy+1f)),Offset(i*dx+dx*.12f,top),
       androidx.compose.ui.geometry.Size(dx*.76f,bottom-top+1f))
     }
    }
   }
   RtaMode.LINE, RtaMode.AREA -> {
    val points=displayLevels.take(count).mapIndexed { i,v -> Offset((i+.5f)*dx,y(v)) }
    if(mode==RtaMode.AREA) {
     if(led) for(i in 0 until min(count,levels.size)) drawLedColumn(i,displayLevels[i],.7f)
     else for(i in points.indices) {
      val p=points[i]; val steps=48
      for(j in 0 until steps) {
       val top=p.y+(height-p.y)*j/steps
       val bottom=p.y+(height-p.y)*(j+1)/steps
       val db=floorDb+(1f-top/height)*(-floorDb)
       drawRect(heat(db,floorDb).copy(alpha=.55f),Offset(i*dx,top),
        androidx.compose.ui.geometry.Size(dx+1f,bottom-top+1f))
      }
     }
    }
    if(led) {
     // Discrete pixel points rather than a continuous line.
     for(i in points.indices) {
      val p=points[i]
      val snapped=(p.y/cellHeight).toInt().coerceIn(0,ledRows-1)*cellHeight
      drawRect(heat(displayLevels[i],floorDb),Offset(p.x-dx*.28f,snapped+1.5f),
       androidx.compose.ui.geometry.Size(dx*.56f,(cellHeight-3f).coerceAtLeast(1f)))
     }
    } else for(i in 1 until points.size) {
     val a=points[i-1]; val b=points[i]
     for(j in 0 until 12) {
      val t=j/12f; val u=(j+1)/12f
      val p=Offset(a.x+(b.x-a.x)*t,a.y+(b.y-a.y)*t)
      val q=Offset(a.x+(b.x-a.x)*u,a.y+(b.y-a.y)*u)
      val db=floorDb+(1f-((p.y+q.y)/2)/height)*(-floorDb)
      drawLine(heat(db,floorDb),p,q,3f)
     }
    }
   }
   RtaMode.SPECTROGRAM -> {
    val rows=((history.size+max(1,history.size/100)-1)/max(1,history.size/100)).coerceAtLeast(1)
    history.filterIndexed { index,_ -> index % max(1,history.size/100)==0 }.let { visible -> visible.forEachIndexed { row, frame ->
     frame.take(count).forEachIndexed { i,db ->
      val gap=if(led) 1.5f else 0f
      drawRect(heat(db,floorDb),Offset(i*dx+gap,row*height/rows+gap),
       androidx.compose.ui.geometry.Size((dx-gap*2+1).coerceAtLeast(1f),
        (height/rows-gap*2+1).coerceAtLeast(1f)))
     }
    }
   } }
  }
  if(peakHoldSetting!="Off" && mode!=RtaMode.SPECTROGRAM) {
   for(i in 0 until min(count,peakLevels.size)) {
    val yy=y(peakLevels[i])
    drawLine(Color(0xFFFFC46A),Offset(i*dx+dx*.24f,yy),Offset(i*dx+dx*.76f,yy),2f)
   }
  }

 }
}


private val bandHz=listOf(20,25,31,40,50,63,80,100,125,160,200,250,315,400,500,630,800,1000,1250,1600,2000,2500,3150,4000,5000,6300,8000,10000,12500,16000,20000)
@Composable private fun RtaMonitor(modifier:Modifier,fbFlash:Boolean,onFbFlash:(Boolean)->Unit,onFbAlert:(Boolean)->Unit) {
 val context=LocalContext.current
 val rp=remember{context.getSharedPreferences("rta_settings",0)}
 var micGranted by remember { mutableStateOf(context.checkSelfPermission(android.Manifest.permission.RECORD_AUDIO)==android.content.pm.PackageManager.PERMISSION_GRANTED) }
 val permission=rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()){micGranted=it}
 var mixer by remember { mutableStateOf(rp.getBoolean("mixer",true)) }
 var ip by remember { mutableStateOf(rp.getString("ip","192.168.0.100") ?: "192.168.0.100") }
 var activeIp by remember { mutableStateOf(ip) }
 var mode by remember { mutableStateOf(runCatching{RtaMode.valueOf(rp.getString("mode","AREA") ?: "AREA")}.getOrDefault(RtaMode.AREA)) }
 var geq by remember { mutableStateOf(rp.getBoolean("geq",true)) }
 var settingsOpen by remember { mutableStateOf(false) }
 var meterOpen by remember { mutableStateOf(false) }
 var latencyMs by remember { mutableLongStateOf(-1L) }
 var latencySamples by remember { mutableStateOf(emptyList<Long>()) }

 var averaging by remember { mutableIntStateOf(rp.getInt("averaging",0)) }
 var peakHold by remember { mutableIntStateOf(rp.getInt("peakHold",3000)) }
 var peakMenu by remember { mutableStateOf(false) }
 var peakReset by remember { mutableIntStateOf(0) }
 val peakLabels=listOf("Off","Inf.","4 sec","3 sec","2 sec","1 sec","0.5 sec")
 val peakTimes=listOf(0,-1,4000,3000,2000,1000,500)
 val averagingNow by rememberUpdatedState(averaging)
 var offset by remember { mutableFloatStateOf(rp.getFloat("offset",20f)) }
 var rack by remember { mutableIntStateOf(rp.getInt("rack",7)) }
 var bank by remember { mutableIntStateOf(rp.getInt("bank",0)) }
 var gains by remember(rack,bank,activeIp) { mutableStateOf<List<Float>?>(null) }
 var online by remember(rack,bank,activeIp) { mutableStateOf(false) }
 var fbEnabled by remember { mutableStateOf(rp.getBoolean("fbEnabled",false)) }
 var fbLabels by remember { mutableStateOf(rp.getBoolean("fb_labels",true)) }
 var fbHeight by remember { mutableFloatStateOf(rp.getFloat("fb_height",.55f).coerceIn(.1f,1f)) }
 LaunchedEffect(fbLabels,fbHeight){rp.edit().putBoolean("fb_labels",fbLabels).putFloat("fb_height",fbHeight).apply()}
 var fbSensitivity by remember { mutableFloatStateOf(rp.getFloat("fbSensitivity",7f)) }
 val fbSensitivityNow by rememberUpdatedState(fbSensitivity)
 var peq by remember { mutableStateOf(rp.getBoolean("peq",false)) }
 var mixBus by remember { mutableIntStateOf(rp.getInt("mixBus",1)) }
 var compareOpen by remember { mutableStateOf(false) }
 var compareA by remember(activeIp,rack,bank,mixBus,peq){mutableStateOf<List<Float>?>(null)}
 var peqSnapshot by remember(activeIp,mixBus){mutableStateOf<List<Float>?>(null)}
 var peqHistoryRequest by remember { mutableIntStateOf(0) }
 var peqHistoryAction by remember { mutableIntStateOf(0) }
 var peqLive by remember(activeIp,mixBus,peq,mixer) { mutableStateOf(false) }
 var fbGain by remember { mutableFloatStateOf(rp.getFloat("fbGain",0f)) }
 val fbGainNow by rememberUpdatedState(fbGain)
 var fbBands by remember { mutableStateOf(emptyList<Int>()) }
 var fbStrength by remember { mutableStateOf(List(31){0f}) }
 var fbRaw by remember { mutableStateOf(emptyList<Float>()) }
 var fbAt by remember { mutableLongStateOf(0L) }
 LaunchedEffect(fbEnabled,fbBands){onFbAlert(fbEnabled&&fbBands.isNotEmpty())}
 DisposableEffect(Unit){onDispose{onFbAlert(false)}}
 var eqStatus by remember { mutableStateOf("GEQ: Sync required") }
 var pending by remember { mutableStateOf<Pair<Int,Float>?>(null) }
 var writeWanted by remember { mutableStateOf(rp.getBoolean("write_wanted",false)) }
 var confirmed by remember { mutableStateOf(false) }
 LaunchedEffect(writeWanted){rp.edit().putBoolean("write_wanted",writeWanted).apply()}
 LaunchedEffect(writeWanted,online,peqLive,peq,mixer){confirmed=writeWanted&&mixer&&(if(peq)peqLive else online)}
 val eqScope=rememberCoroutineScope()
 var syncRequest by remember { mutableIntStateOf(0) }
 var geqUndo by remember(rack,bank,activeIp){mutableStateOf(emptyList<Triple<Int,Float,Float>>())}
 var geqRedo by remember(rack,bank,activeIp){mutableStateOf(emptyList<Triple<Int,Float,Float>>())}
 var dragBefore by remember(rack,bank,activeIp){mutableStateOf<List<Float>?>(null)}
 var dragActive by remember { mutableStateOf(false) }
 var lastEdit by remember { mutableLongStateOf(0L) }
 val edits=remember(rack,bank,mixer,syncRequest,activeIp,confirmed,online,peq){kotlinx.coroutines.channels.Channel<Pair<Int,Float>>(kotlinx.coroutines.channels.Channel.CONFLATED)}
 LaunchedEffect(rack,bank,mixer,syncRequest,activeIp,peq){
  online=false;if(!peq)confirmed=false;pending=null;dragActive=false;lastEdit=0L
  if(peq)return@LaunchedEffect
  if(!mixer){eqStatus="GEQ: select M32";return@LaunchedEffect}
  eqStatus="GEQ: syncing..."
  val r=rack;val b=bank;val host=activeIp
  var failures=0
  while(isActive){
   if(!dragActive && android.os.SystemClock.elapsedRealtime()-lastEdit>350){
    val started=lastEdit
    val result=withContext(Dispatchers.IO){runCatching{readGeq(r,b,host)}}
    if(!dragActive && started==lastEdit){
     if(result.isSuccess){gains=result.getOrNull();online=true;failures=0;eqStatus="GEQ LIVE"}
     else {failures++;eqStatus="GEQ HOLD · retry $failures";online=false;if(!peq)confirmed=false}
    }
   }
   delay(if(failures>0)(500L*failures.coerceAtMost(6)) else 350L)
  }
 }
 LaunchedEffect(edits,confirmed,peq,online){
  if(!confirmed || !mixer || peq || !online)return@LaunchedEffect
  val r=rack;val b=bank;val host=activeIp
  try {
   withContext(Dispatchers.IO){
    DatagramSocket().use { socket ->
     socket.connect(InetAddress.getByName(host),10023);socket.soTimeout=350;geqCheck(socket,r,b)
     for(edit in edits){
      val path=geqPath(r,b,edit.first)
      val expected=(edit.second.coerceIn(-15f,15f)+15f)/30f
      geqSend(socket,path,expected)
      delay(40)
      geqSend(socket,path)
      val(tag,reply)=geqReply(socket,path)
      require(tag==",f")
      val actual=reply.float
      require(actual in 0f..1f && kotlin.math.abs(actual-expected)<=0.018f){"GEQ readback differs"}
      withContext(Dispatchers.Main){eqStatus="GEQ WRITE OK"}
     }
    }
   }
  } catch(e:kotlinx.coroutines.CancellationException){throw e} catch(e:Exception){writeWanted=false;online=false;confirmed=false;eqStatus="GEQ verify failed · LOCK"}
 }
 val modeNow by rememberUpdatedState(mode)
 val geqNow by rememberUpdatedState(geq)
 val historyBuffer=remember { ArrayDeque<List<Float>>() }
 var style by remember { mutableStateOf(runCatching{RtaStyle.valueOf(rp.getString("style","SMOOTH") ?: "SMOOTH")}.getOrDefault(RtaStyle.SMOOTH)) }
 var floor by remember { mutableFloatStateOf(rp.getFloat("floor",-80f)) }
 var frozen by remember { mutableStateOf(false) }
 var seconds by remember { mutableIntStateOf(rp.getInt("seconds",30)) }
 var levels by remember { mutableStateOf(List(31){-120f}) }
 var history by remember { mutableStateOf(emptyList<List<Float>>()) }
 var status by remember { mutableStateOf("Connecting") }
 var fbHistoryOpen by remember { mutableStateOf(false) }
 var fbCounts by remember { mutableStateOf(List(31){0}) }
 val fbTimeline=remember(mixer,activeIp){ArrayDeque<List<Float>>()}
 var fbTimelineView by remember(mixer,activeIp){mutableStateOf(emptyList<List<Float>>())}
 LaunchedEffect(mixer,activeIp,fbEnabled){
  while(isActive){
   if(fbEnabled){
    val fresh=android.os.SystemClock.elapsedRealtime()-fbAt<=500L
    fbTimeline.addLast(if(fresh)fbStrength.toList() else List(31){-1f})
    while(fbTimeline.size>300)fbTimeline.removeFirst()
    if(fbHistoryOpen)fbTimelineView=fbTimeline.toList()
   }
   delay(200)
  }
 }
 LaunchedEffect(fbHistoryOpen){if(fbHistoryOpen)fbTimelineView=fbTimeline.toList()}

 var previousRed by remember { mutableStateOf(emptySet<Int>()) }
 var reference by remember(mixer,activeIp){mutableStateOf<List<Float>?>(null)}
 var targetCurve by remember { mutableIntStateOf(rp.getInt("target_curve",0).coerceIn(0,3)) }
 var targetLevel by remember { mutableFloatStateOf(rp.getFloat("target_level",-40f).coerceIn(-100f,0f)) }
 LaunchedEffect(targetCurve,targetLevel){rp.edit().putInt("target_curve",targetCurve).putFloat("target_level",targetLevel).apply()}

 LaunchedEffect(fbStrength,fbEnabled){
  val red=if(fbEnabled)fbStrength.indices.filter{fbStrength[it]>=.85f}.toSet() else emptySet()
  val fresh=red-previousRed
  if(fresh.isNotEmpty()){fbCounts=fbCounts.mapIndexed{i,n->if(i in fresh)n+1 else n};KaiDailyReport.add(context,"FB",fresh.sorted().joinToString(", "){bandHz[it].toString()+" Hz"})}
  previousRed=red
 }

 var smartFb by remember { mutableStateOf(rp.getBoolean("smart_fb",true)) }
 LaunchedEffect(smartFb){rp.edit().putBoolean("smart_fb",smartFb).apply()}
 LaunchedEffect(fbEnabled,mixer,activeIp,smartFb){
  val scores=FloatArray(31)
  val held=LongArray(31)
  val previous=FloatArray(31){-120f}
  val peakIndex=IntArray(31){-1}
  val stableMs=LongArray(31)
  val trend=FloatArray(31)
  val risk=FloatArray(31)
  var lastFrame=0L
  while(isActive){
   if(!fbEnabled){fbBands=emptyList();fbStrength=List(31){0f};break}
   val now=android.os.SystemClock.elapsedRealtime()
   val raw=fbRaw
   if(now-fbAt>500){
    if(scores.any{it!=0f}||fbBands.isNotEmpty()){scores.fill(0f);fbBands=emptyList();fbStrength=scores.toList()}
    held.fill(0L);previous.fill(-120f);peakIndex.fill(-1);stableMs.fill(0L);trend.fill(0f);risk.fill(0f);fbStrength=List(31){0f};lastFrame=0L
   }else if(fbAt!=lastFrame&&raw.size>=31){
    val dt=if(lastFrame==0L)50L else (fbAt-lastFrame).coerceIn(1L,150L)
    lastFrame=fbAt
    val target=FloatArray(31)
    val peaks=FloatArray(31){-120f}
    val indices=IntArray(31){-1}
    val noise=if(smartFb)raw.sorted()[raw.size/2] else -120f
    for(i in 2 until raw.size-2){
     val v=raw[i]
     val base=(raw[i-2]+raw[i-1]+raw[i+1]+raw[i+2])/4f
     val prominence=v-base
     if(v+fbGainNow> -75f&&v>=raw[i-1]&&v>=raw[i+1]){
      val band=(i.toFloat()/(raw.size-1)*30).roundToInt().coerceIn(0,30)
      val adaptive=if(smartFb)((noise+65f)*.08f).coerceIn(0f,3f)else 0f
      val growth=if(smartFb&&previous[band]>-119f)((v-previous[band])*.025f).coerceIn(0f,.12f)else 0f
      val strength=(((prominence-fbSensitivityNow*.35f-adaptive)/12f)+growth).coerceIn(0f,1f)
      if(strength>target[band]){target[band]=strength;peaks[band]=v;indices[band]=i}
     }
    }
    for(i in 0..30){
     val idx=indices[i]
     val stationary=idx>=0&&peakIndex[i]>=0&&kotlin.math.abs(idx-peakIndex[i])<=1
     stableMs[i]=if(stationary)(stableMs[i]+dt).coerceAtMost(2000L)else 0L
     if(smartFb&&idx>=0){
      // Spectrum indices represent logarithmic frequency from 20 Hz to 20 kHz.
      val octave=((raw.size-1)*kotlin.math.log10(2.0)/3.0).roundToInt()
      val lower=idx-octave
      if(lower>=2&&lower<raw.size-2&&stableMs[i]<700L){
       val fundamental=raw[lower]
       val local=(raw[lower-2]+raw[lower+2])/2f
       if(fundamental-local>5f&&fundamental>=peaks[i]-6f)target[i]*=.82f
      }
      if(!stationary&&peakIndex[i]>=0)target[i]*=.85f
     }
     val slope=if(stationary&&previous[i]>-119f&&peaks[i]>-119f)((peaks[i]-previous[i])*1000f/dt.toFloat()).coerceIn(-40f,40f)else 0f
     val trendAlpha=(1.0-kotlin.math.exp(-dt/220.0)).toFloat()
     trend[i]=if(stationary)trend[i]+(slope-trend[i])*trendAlpha else 0f
     val predicted=if(smartFb&&stationary&&stableMs[i]>=150L&&target[i]>.35f&&trend[i]>3f)(target[i]+(trend[i]/40f).coerceIn(0f,.25f)).coerceAtMost(.79f)else 0f
     risk[i]=if(predicted>risk[i])predicted else max(predicted,risk[i]*(1f-trendAlpha))
     peakIndex[i]=idx
     val tau=if(target[i]>scores[i])85.0 else 250.0
     val alpha=(1.0-kotlin.math.exp(-dt/tau)).toFloat()
     scores[i]+=(target[i]-scores[i])*alpha
     held[i]=if(scores[i]>.65f&&target[i]>.45f)(held[i]+dt).coerceAtMost(2000L) else 0L
     previous[i]=peaks[i]
    }
    val threshold=if(smartFb)350L else 250L
    fbBands=(0..30).filter{held[it]>=threshold&&(!smartFb||stableMs[it]>=200L)}.sortedByDescending{scores[it]}.take(5)
    fbStrength=scores.mapIndexed{i,v->if(i in fbBands)max(.85f,v) else min(.79f,max(v,risk[i]))}
   }
   delay(50)
  }
 }
 val freezeNow by rememberUpdatedState(frozen)
 val secondsNow by rememberUpdatedState(seconds)
 LaunchedEffect(settingsOpen,mixer,activeIp){
  latencyMs=-1L;latencySamples=emptyList()
  if(!settingsOpen||!mixer)return@LaunchedEffect
  while(isActive){
   val sample=withContext(Dispatchers.IO){
    runCatching{DatagramSocket().use{socket->
     socket.connect(InetAddress.getByName(activeIp),10023);socket.soTimeout=600
     val path="/-stat/lock"
     val start=android.os.SystemClock.elapsedRealtimeNanos()
     geqSend(socket,path);val(tag,reply)=geqReply(socket,path);require(tag==",i");reply.int
     (android.os.SystemClock.elapsedRealtimeNanos()-start)/1000000L
    }}.getOrDefault(-1L)
   }
   latencyMs=sample;latencySamples=(latencySamples+sample).takeLast(20)
   delay(2000)
  }
 }
 LaunchedEffect(mixer,activeIp,micGranted) {
  levels=List(31){-120f};history=emptyList();historyBuffer.clear();status="Connecting"
  try {
   withContext(Dispatchers.IO) {
    var lastPublish=0L
    var lastHistory=0L
    suspend fun publish(values:List<Float>,label:String,raw:List<Float> = values) { withContext(Dispatchers.Main) {
     val now=android.os.SystemClock.elapsedRealtime()
     if(status!=label)status=label
     if(!freezeNow){
      fbRaw=raw;fbAt=now
      if(now-lastPublish>=33){
       val dt=if(lastPublish==0L)50L else (now-lastPublish).coerceIn(1L,500L)
       lastPublish=now
       val alpha=if(averagingNow==0)1f else (1.0-kotlin.math.exp(-dt.toDouble()/averagingNow)).toFloat()
       levels=values.mapIndexed{i,v->levels[i]+alpha*(v-levels[i])}
       if(modeNow==RtaMode.SPECTROGRAM&&now-lastHistory>=50){
        lastHistory=now;historyBuffer.addLast(values);while(historyBuffer.size>secondsNow*20)historyBuffer.removeFirst();history=historyBuffer.toList()
       }
      }
     }
    } }
    if(mixer) {
     var retry=0
     while(isActive){
      try {
     M32SpectrumProbe(activeIp).use { probe ->
      var last=0L
      var lastDraw=0L
      var lastData=android.os.SystemClock.elapsedRealtime()
      while(isActive) {
       val now=android.os.SystemClock.elapsedRealtime()
       if(now-last>=1000){probe.subscribe();last=now}
       val bins=probe.read()
       if(bins!=null) {
        lastData=android.os.SystemClock.elapsedRealtime();retry=0
        if(lastData-lastDraw<16)continue
        lastDraw=lastData
        val values=bandHz.map { hz ->
         val center=log10(hz/20.0)/3*99
         val lo=(center-1.5).toInt().coerceIn(0,99)
         val hi=ceil(center+1.5).toInt().coerceIn(lo,99)
         (lo..hi).maxOf { bins[it] }
        }
        publish(values,"M32 "+probe.sourceLabel+" · approximate bands",bins.map{it.toFloat()})
       } else if(now-lastData>3000){throw java.io.IOException("RTA timeout")} else if(now-lastData>1500 && now-lastDraw>500) {lastDraw=now;withContext(Dispatchers.Main){status="M32 "+probe.sourceLabel+" · waiting for RTA"}}
      }
     }
      }catch(e:kotlinx.coroutines.CancellationException){throw e}
      catch(e:Exception){
       retry=(retry+1).coerceAtMost(6)
       withContext(Dispatchers.Main){fbRaw=emptyList();fbAt=0L;status="M32 RTA · reconnecting ($retry)"}
       delay(500L*retry)
      }
     }
    } else if(micGranted) {
     val rate=48000
     val n=4096
     val rec=AudioRecord(MediaRecorder.AudioSource.MIC,rate,AudioFormat.CHANNEL_IN_MONO,AudioFormat.ENCODING_PCM_16BIT,maxOf(n*2,AudioRecord.getMinBufferSize(rate,AudioFormat.CHANNEL_IN_MONO,AudioFormat.ENCODING_PCM_16BIT)))
     try {
      rec.startRecording()
      val pcm=ShortArray(n);val fft=RtaAudioPipeline(n)
      while(isActive) {
       var count=0
       while(count<n && isActive){val got=rec.read(pcm,count,n-count);if(got<=0)break;count+=got}
       if(count!=n){delay(10);continue}
       val frame=fft.process(AudioFrame(pcm,rate,System.currentTimeMillis(),CaptureKind.ANDROID_MIC))?:continue
       val values=bandHz.map { hz ->
        val lo=ceil(hz/1.122/frame.binHz).toInt().coerceIn(1,frame.binsDbfs.lastIndex)
        val hi=kotlin.math.floor(hz*1.122/frame.binHz).toInt().coerceIn(lo,frame.binsDbfs.lastIndex)
        (lo..hi).maxOf{frame.binsDbfs[it]}.toFloat().coerceIn(-120f,0f)
       }
       publish(values,"MIC · dBFS")
      }
     } finally {runCatching{rec.stop()};rec.release()}
    } else withContext(Dispatchers.Main){status="Microphone permission required"}
   }
  } catch(e:kotlinx.coroutines.CancellationException){throw e} catch(e:Exception){status="RTA unavailable: "+(e.message?:"error")}
 }

 LaunchedEffect(mixer,ip,geq,averaging,peakHold,offset,rack,bank,fbEnabled,fbSensitivity,peq,mixBus,fbGain,floor,seconds,activeIp,mode,style){rp.edit().putBoolean("mixer",mixer).putString("ip",activeIp).putBoolean("geq",geq).putInt("averaging",averaging).putInt("peakHold",peakHold).putFloat("offset",offset).putInt("rack",rack).putInt("bank",bank).putBoolean("fbEnabled",fbEnabled).putFloat("fbSensitivity",fbSensitivity).putBoolean("peq",peq).putInt("mixBus",mixBus).putFloat("fbGain",fbGain).putFloat("floor",floor).putInt("seconds",seconds).putString("mode",mode.name).putString("style",style.name).apply()}
 Column(modifier.background(Color(0xFF101923),RoundedCornerShape(12.dp)).padding(6.dp)) {
  Row(verticalAlignment=Alignment.CenterVertically) {
   TextButton(onClick={settingsOpen=true}){Text("⚙ Settings")}
   TextButton(onClick={peq=!peq;confirmed=false;writeWanted=false}){Text(if(peq)"PEQ" else "GEQ")}
   if(peq){var menu by remember{mutableStateOf(false)};Box{TextButton(onClick={menu=true}){Text("Mix $mixBus")};DropdownMenu(expanded=menu,onDismissRequest={menu=false}){(1..16).forEach{n->DropdownMenuItem(text={Text("Mix $n")},onClick={mixBus=n;confirmed=false;writeWanted=false;peqLive=false;menu=false})}}}}
   Text(if(geq)"Rack "+rack+" "+if(bank==0)"A" else "B" else mode.name,fontSize=12.sp)
   Spacer(Modifier.width(8.dp))
   OffsetKnob(offset,label="RTA"){offset=it}
   OffsetKnob(fbGain,label="FB",minimum=-20f,maximum=60f,tint=Color(0xFFFFD54F)){fbGain=it}
   OffsetKnob(fbHeight*100,label="Height",minimum=10f,maximum=100f,tint=Color(0xFFFF9800),unit="%"){fbHeight=it/100f}
   TextButton(onClick={peakMenu=true}){Text("Peak: "+peakLabels[peakTimes.indexOf(peakHold)],fontSize=11.sp)}
   TextButton(onClick={syncRequest++}){Text("Sync",fontSize=11.sp)}
   TextButton(onClick={fbEnabled=!fbEnabled}){Text(if(fbEnabled)"FB "+fbBands.size else "FB OFF",color=if(fbEnabled)Color.Yellow else Color.Gray,fontSize=11.sp)}
   TextButton(onClick={onFbFlash(!fbFlash)}){Text(if(fbFlash)"FLASH ON" else "FLASH OFF",fontSize=10.sp)}
   TextButton(enabled=mixer&&(if(peq)peqLive else online&&gains!=null),onClick={writeWanted=!writeWanted;confirmed=writeWanted}){Text(if(confirmed)"WRITE ON" else "LOCK",color=if(confirmed)Color(0xFF36D6BC) else Color(0xFFFFBB64),fontSize=11.sp)}
   Text(eqStatus,modifier=Modifier.weight(.65f),fontSize=10.sp,maxLines=1)
   val connected=mixer&&status.startsWith("M32 ")&&status.contains("approximate bands")
   Text(if(!mixer)"● MIC" else if(connected)"● M32 ONLINE" else "● M32 OFFLINE",modifier=Modifier.weight(.85f),color=if(connected)Color(0xFF36D6BC) else if(mixer)Color(0xFFFF6666) else Color.LightGray,fontWeight=FontWeight.Bold,fontSize=11.sp,maxLines=1)
   TextButton(onClick={frozen=!frozen}){Text(if(frozen)"Resume" else "Freeze")}
  }
  if(settingsOpen) androidx.compose.ui.window.Dialog(onDismissRequest={settingsOpen=false},properties=androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth=false)){
   Surface(Modifier.fillMaxSize().padding(8.dp),shape=RoundedCornerShape(12.dp)){
    Column(Modifier.fillMaxSize().padding(10.dp)){
     Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically){Text("RTA Settings",fontWeight=FontWeight.Bold,modifier=Modifier.weight(1f));TextButton(onClick={settingsOpen=false}){Text("Done")}}
     Row(Modifier.weight(1f).fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(10.dp)){
      Column(Modifier.weight(1f).verticalScroll(rememberScrollState())){
       Text("เปิด / ปิด",fontWeight=FontWeight.Bold)
    Row(verticalAlignment=Alignment.CenterVertically){Checkbox(checked=fbLabels,onCheckedChange={fbLabels=it});Text("FB Labels (Red only)")}
    Row(verticalAlignment=Alignment.CenterVertically){Checkbox(checked=smartFb,onCheckedChange={smartFb=it});Text("Adaptive FB Detection")}
    Text("Connection: "+status+" / "+if(peq){if(peqLive)"PEQ LIVE" else "PEQ HOLD"}else eqStatus)
    if(mixer){
     val valid=latencySamples.filter{it>=0}
     val quality=when{latencySamples.isEmpty()->"Measuring";latencyMs<0->"No reply";latencyMs<=30->"Good";latencyMs<=100->"Moderate";else->"High latency"}
     Text("OSC RTT: "+(if(latencyMs>=0)"$latencyMs ms" else "—")+" · "+quality)
     if(latencySamples.isNotEmpty())Text("Avg: "+(if(valid.isEmpty())"—" else "${valid.average().roundToInt()} ms")+" / Timeout: ${latencySamples.count{it<0}}/${latencySamples.size}",fontSize=11.sp)
    }
      }
      Column(Modifier.weight(1f).verticalScroll(rememberScrollState())){
       Text("ปรับระดับ",fontWeight=FontWeight.Bold)
    Text("FB Line Height: "+(fbHeight*100).toInt()+"%")
    Slider(value=fbHeight,onValueChange={fbHeight=it},valueRange=.1f..1f)
    Text("FB sensitivity: "+fbSensitivity.toInt()+" dB prominence")
    Slider(value=fbSensitivity,onValueChange={fbSensitivity=it},valueRange=2f..12f)
    Text("Range "+floor.toInt()+" dB")
    Slider(value=floor,onValueChange={floor=it},valueRange=-120f..-30f)
    if(targetCurve!=0){
     Text("Target at 1 kHz: "+targetLevel.toInt()+" dB (display reference)")
     Slider(value=targetLevel,onValueChange={targetLevel=it},valueRange=-100f..0f)
     Text("Illustrative shape · use calibrated measurement for SPL",fontSize=11.sp)
    }
      }
      Column(Modifier.weight(1f).verticalScroll(rememberScrollState())){
       Text("เลือกค่า",fontWeight=FontWeight.Bold)
       KaiSettingChoice("Source",listOf("MIC","M32 Follow"),if(mixer)1 else 0){mixer=it==1;if(!mixer&&!micGranted)permission.launch(android.Manifest.permission.RECORD_AUDIO)}
       KaiSettingChoice("Target Curve",listOf("Off","Flat","Gentle","Bass tilt"),targetCurve){targetCurve=it;if(it!=0)reference=null}
       val averages=listOf(0,100,200,500,1000,1500,2000)
       KaiSettingChoice("Averaging",averages.map{if(it==0)"None" else "$it ms"},averages.indexOf(averaging)){averaging=averages[it]}
       KaiSettingChoice("Graph",RtaMode.entries.map{it.name},mode.ordinal){mode=RtaMode.entries[it];geq=true}
       KaiSettingChoice("History",listOf("10s","30s","60s"),listOf(10,30,60).indexOf(seconds)){seconds=listOf(10,30,60)[it]}
       KaiSettingChoice("Bar style",listOf("SMOOTH","PIXEL LED"),if(style==RtaStyle.SMOOTH)0 else 1){style=if(it==0)RtaStyle.SMOOTH else RtaStyle.PIXEL_LED}
    Row { TextButton(onClick={geq=true}){Text("31 Band GEQ")};TextButton(onClick={rack=if(rack==8)1 else rack+1}){Text("Rack "+rack)};TextButton(onClick={bank=1-bank}){Text(if(bank==0)"A" else "B")} }
      }
      Column(Modifier.weight(1f).verticalScroll(rememberScrollState())){
       Text("เครื่องมือ",fontWeight=FontWeight.Bold)
    TextButton(onClick={fbHistoryOpen=true}){Text("FB History / Assist")}
    TextButton(onClick={meterOpen=true}){Text("Multi Meter Monitor")}
    TextButton(onClick={targetCurve=0;reference=levels.toList()}){Text("Capture RTA Reference")}
    if(reference!=null)TextButton(onClick={reference=null}){Text("Clear RTA Reference")}
    TextButton(onClick={peakReset++}){Text("Reset Peaks")}
    Text(eqStatus)
    if(peq) Row{TextButton(enabled=confirmed&&peqLive,onClick={peqHistoryAction=-1;peqHistoryRequest++}){Text("PEQ Undo")};TextButton(enabled=confirmed&&peqLive,onClick={peqHistoryAction=1;peqHistoryRequest++}){Text("PEQ Redo")}}
    TextButton(onClick={compareOpen=true}){Text("EQ Compare A/B")}
    Row{TextButton(enabled=!peq&&confirmed&&online&&geqUndo.isNotEmpty(),onClick={val e=geqUndo.last();if(gains?.getOrNull(e.first)?.let{kotlin.math.abs(it-e.third)<.2f}==true){lastEdit=android.os.SystemClock.elapsedRealtime();gains=gains?.toMutableList()?.apply{set(e.first,e.second)};edits.trySend(e.first to e.second);geqUndo=geqUndo.dropLast(1);geqRedo=geqRedo+e}else{eqStatus="Undo blocked: mixer value changed"}}){Text("Undo")};TextButton(enabled=!peq&&confirmed&&online&&geqRedo.isNotEmpty(),onClick={val e=geqRedo.last();if(gains?.getOrNull(e.first)?.let{kotlin.math.abs(it-e.second)<.2f}==true){lastEdit=android.os.SystemClock.elapsedRealtime();gains=gains?.toMutableList()?.apply{set(e.first,e.third)};edits.trySend(e.first to e.third);geqRedo=geqRedo.dropLast(1);geqUndo=geqUndo+e}else{eqStatus="Redo blocked: mixer value changed"}}){Text("Redo")}}
       TextButton(onClick={historyBuffer.clear();history=emptyList()}){Text("Clear History")}
      }
     }
    }
   }
  }
  if(meterOpen) MultiMeterDialog(activeIp,mixer){meterOpen=false}
  if(fbHistoryOpen) AlertDialog(onDismissRequest={fbHistoryOpen=false},title={Text("FB History / Smart Assist")},text={
   Column(Modifier.verticalScroll(rememberScrollState())){
    Text("Manual advice only · no EQ writes",color=Color(0xFFFFBB64))
    Text(if(peq)"PEQ · Mix $mixBus" else "GEQ · Rack $rack / "+if(bank==0)"A" else "B")
    val ready=mixer&&(if(peq)peqLive else online)
    val fresh=fbEnabled&&!frozen&&android.os.SystemClock.elapsedRealtime()-fbAt<=500L
    if(!ready)Text("EQ not live · verify target before adjusting")
    if(!fresh)Text("No fresh FB data")
    else if(fbBands.isEmpty())Text("No persistent FB candidates")
    else fbBands.take(5).forEach{i->
     val hz=bandHz[i]
     val score=fbStrength.getOrElse(i){0f}
     val cut=if(score>=.95f)3 else if(score>=.90f)2 else 1
     Text("$hz Hz · persistent candidate",color=Color(0xFFFFBB64))
     if(peq){
      Text("Bell · approx. $hz Hz · -$cut dB · Q 6")
      Text("Check actual peak and available PEQ band first",fontSize=11.sp)
     }else{
      val current=if(ready)gains?.getOrNull(i)else null
      val next=current?.let{(it-cut).coerceAtLeast(-15f)}
      Text(if(current!=null&&next!=null)String.format(java.util.Locale.US,"Gain %.1f → %.1f dB",current,next)else "Try -$cut dB relative to current gain")
     }
     Text("Listen and recheck RTA before another cut",fontSize=11.sp)
     HorizontalDivider()
    }
    Text("FB confidence history · last 60 s")
    Canvas(Modifier.fillMaxWidth().height(150.dp)){
     val rows=fbTimelineView
     val cw=size.width/31f;val rh=size.height/300f
     drawRect(Color(0xFF101923))
     rows.forEachIndexed{j,row->
      val y=size.height-(rows.size-j)*rh
      row.forEachIndexed{i,v->
       val c=when{v<0f->Color(0xFF30343A);v>=.85f->Color.Red;v>=.60f->Color(0xFFFF9800);v>=.025f->Color.Yellow.copy(alpha=v.coerceIn(.12f,1f));else->Color.Transparent}
       if(c!=Color.Transparent)drawRect(c,Offset(i*cw,y),androidx.compose.ui.geometry.Size(cw,rh))
      }
     }
    }
    Text("20 Hz       100       1k       10k       20k",fontSize=10.sp)
    Text("Newest at bottom · gray = no fresh data",fontSize=11.sp)
    TextButton(onClick={fbTimeline.clear();fbTimelineView=emptyList()}){Text("Clear FB timeline")}
    Text("Red events · current session")
    fbCounts.indices.filter{fbCounts[it]>0}.sortedByDescending{fbCounts[it]}.forEach{i->Text("${bandHz[i]} Hz · ${fbCounts[i]} events")}
    if(fbCounts.all{it==0})Text("No red events")
    TextButton(onClick={fbCounts=List(31){0}}){Text("Clear history")}
   }
  },confirmButton={TextButton(onClick={fbHistoryOpen=false}){Text("Close")}})
  if(compareOpen){
   val b=if(peq)peqSnapshot else gains
   val ready=if(peq)peqLive else online
   AlertDialog(onDismissRequest={compareOpen=false},title={Text("EQ Compare A/B · Read only")},text={Column(Modifier.verticalScroll(rememberScrollState())){
    Text(if(peq)"Mix "+mixBus else "Rack "+rack+" / "+if(bank==0)"A" else "B")
    TextButton(enabled=ready&&b!=null,onClick={compareA=b?.toList()}){Text("Capture A")}
    TextButton(onClick={compareA=null}){Text("Clear A")}
    val a=compareA
    if(a!=null&&b!=null&&a.size==b.size){
     Canvas(Modifier.fillMaxWidth().height(120.dp)){
      drawLine(Color.Gray,Offset(0f,size.height/2),Offset(size.width,size.height/2))
      fun plot(v:List<Float>,c:Color){
       val p=Path()
       for(i in 0..240){val x=i/240f;val db=if(peq){(0..5).sumOf{j->val d=(x-v[j*3])*ln(1000f);val q=10.0.pow(1.0-2.0*v[j*3+2]);((v[j*3+1]*30-15)/(1+4*q*q*sinh(d)*sinh(d))).toDouble()}.toFloat()}else{val f=x*30;val j=f.toInt().coerceIn(0,30);v[j]+(v[(j+1).coerceAtMost(30)]-v[j])*(f-j)}
        val y=size.height*(.5f-db/30f).coerceIn(0f,1f);if(i==0)p.moveTo(x*size.width,y)else p.lineTo(x*size.width,y)}
       drawPath(p,c,style=Stroke(2.dp.toPx()))
      }
      plot(a,Color.Cyan);plot(b,Color.Yellow)
     }
     Text("A = Cyan / B = Yellow (current)")
     if(!ready)Text("HOLD · last received values")
    }else Text("Capture A before adjusting EQ.")
   }},confirmButton={TextButton(onClick={compareOpen=false}){Text("Close")}})
  }
  if(peakMenu) AlertDialog(onDismissRequest={peakMenu=false},title={Text("Peak Hold")},text={
   Column(Modifier.verticalScroll(rememberScrollState())) {
    peakTimes.forEachIndexed { i,t ->
     OutlinedButton(onClick={peakHold=t;peakReset++;peakMenu=false},modifier=Modifier.fillMaxWidth(),border=androidx.compose.foundation.BorderStroke(1.dp,if(peakHold==t)Color(0xFF57D84C) else Color.Gray)){Text(peakLabels[i])}
    }
   }
  },confirmButton={TextButton(onClick={peakMenu=false}){Text("Close")}})
  if(peq){
   PeqPanel(activeIp,mixBus,mixer,confirmed,{confirmed=false},{peqLive=it},levels.map{it+offset},floor,offset,peakHold,peakReset,if(fbEnabled)fbStrength else emptyList(),fbLabels,fbHeight,(if(targetCurve==0)reference?.map{it+offset} else bandHz.map{hz->val oct=log2(hz/1000f);targetLevel+when(targetCurve){2->(-oct*1.0f).coerceIn(-8f,6f);3->(-oct*1.5f).coerceIn(-10f,9f);else->0f}}),peqHistoryRequest,peqHistoryAction,{peqSnapshot=it},Modifier.fillMaxWidth().weight(1f))
  } else if(geq) {
   val g=gains
   GeqCanvas(levels.map{it+offset},g?:List(31){0f},floor,mode,history,offset,peakHold,peakReset,mixer,Modifier.fillMaxWidth().weight(1f),confirmed&&online&&g!=null&&mixer,fbBands=if(fbEnabled)fbStrength else emptyList(),fbLabels=fbLabels,fbHeight=fbHeight,reference=(if(targetCurve==0)reference?.map{it+offset} else bandHz.map{hz->val oct=log2(hz/1000f);targetLevel+when(targetCurve){2->(-oct*1.0f).coerceIn(-8f,6f);3->(-oct*1.5f).coerceIn(-10f,9f);else->0f}}),onDragState={if(it){dragBefore=gains?.toList()}else{val before=dragBefore;val after=gains;if(before!=null&&after!=null){val changes=before.indices.filter{kotlin.math.abs(before[it]-after[it])>.01f}.map{Triple(it,before[it],after[it])};if(changes.isNotEmpty()){geqUndo=(geqUndo+changes).takeLast(50);geqRedo=emptyList()}};dragBefore=null};dragActive=it;lastEdit=android.os.SystemClock.elapsedRealtime()}){i,v->
    if(confirmed && online && mixer){
     lastEdit=android.os.SystemClock.elapsedRealtime()
     if(!dragActive){val old=gains?.getOrNull(i);if(old!=null&&kotlin.math.abs(old-v)>.01f){geqUndo=(geqUndo+Triple(i,old,v)).takeLast(50);geqRedo=emptyList()}}
     gains=gains?.toMutableList()?.apply{set(i,v)}
     edits.trySend(i to v)
    }
   }
   pending?.let { (i,v) -> AlertDialog(onDismissRequest={pending=null},title={Text("Rack "+rack+" · "+bandHz[i]+" Hz")},text={Text("Set "+v+" dB?")},confirmButton={TextButton(onClick={pending=null;val r=rack;val b=bank;eqScope.launch {val result=withContext(Dispatchers.IO){runCatching{writeGeq(r,b,i,v);readGeq(r,b)}.getOrNull()};if(r==rack&&b==bank){gains=result;confirmed=false}}}){Text("Apply")}},dismissButton={TextButton(onClick={pending=null}){Text("Cancel")}}) }
  } else RtaDisplay(levels.map{it+offset},history,mode,floor,style,Modifier.fillMaxWidth().weight(1f),peakHoldSetting="1 sec")
  Row(Modifier.fillMaxWidth()){bandHz.forEach { hz -> Text(if(hz>=1000)(hz/1000f).toString().removeSuffix(".0")+"k" else hz.toString(),Modifier.weight(1f),fontSize=7.sp,maxLines=1,textAlign=TextAlign.Center) }}

 }
}

private fun geqPacket(path:String,value:Float?=null):ByteArray {
 fun str(x:String):ByteArray {val b=(x+"\u0000").toByteArray();return b+ByteArray((4-b.size%4)%4)}
 return str(path)+(if(value==null) byteArrayOf() else str(",f")+ByteBuffer.allocate(4).putFloat(value).array())
}
private fun geqPath(r:Int,b:Int,i:Int)=String.format(Locale.US,"/fx/%d/par/%02d",r,b*32+i+1)
private fun geqSend(socket:DatagramSocket,path:String,value:Float?=null){val bytes=geqPacket(path,value);socket.send(DatagramPacket(bytes,bytes.size))}
private fun geqReply(socket:DatagramSocket,path:String):Pair<String,ByteBuffer>{
 val deadline=System.currentTimeMillis()+1000
 while(System.currentTimeMillis()<deadline){
 val p=DatagramPacket(ByteArray(4096),4096);socket.receive(p)
 val buf=ByteBuffer.wrap(p.data,0,p.length)
 fun str():String{val start=buf.position();while(buf.hasRemaining()&&buf.get()!=0.toByte()){};val end=buf.position()-1;buf.position((buf.position()+3) and -4);return String(p.data,start,end-start)}
 val a=str();val t=str();if(a==path)return t to buf
 };error("No response")
}
private fun geqCheck(socket:DatagramSocket,r:Int,b:Int) {
 val path="/fx/"+r+"/type";geqSend(socket,path);val (tag,buf)=geqReply(socket,path)
 val type=when(tag){
 ",i"->{val id=buf.int-(if(r<=4)28 else 0);listOf("GEQ2","GEQ","TEQ2","TEQ").getOrNull(id)?:error("Unsupported FX type "+id)}
 ",s"->{val name=ByteArray(buf.remaining());buf.get(name);String(name).substringBefore('\u0000')}
 else->error("Unsupported FX reply "+tag)
 }
 require(type in listOf("GEQ2","TEQ2","GEQ","TEQ") && (b==0||type.endsWith("2"))){"Not a compatible GEQ"}
}
private fun readGeq(r:Int,b:Int,host:String="192.168.0.100"):List<Float> = DatagramSocket().use { socket ->
 socket.connect(InetAddress.getByName(host),10023);socket.soTimeout=500;geqCheck(socket,r,b)
 List(31){i->val p=geqPath(r,b,i);var value:Float?=null;repeat(3){if(value==null){value=runCatching{geqSend(socket,p);val(t,buf)=geqReply(socket,p);require(t==",f");val f=buf.float;require(f in 0f..1f);f*30f-15f}.getOrNull()}};value?:error("Missing band "+i)}
}
private fun writeGeq(r:Int,b:Int,i:Int,v:Float){DatagramSocket().use{socket->
 socket.connect(InetAddress.getByName("192.168.0.100"),10023);socket.soTimeout=350;geqCheck(socket,r,b);geqSend(socket,geqPath(r,b,i),(v.coerceIn(-15f,15f)+15f)/30f)
}}
@Composable private fun GeqCanvas(levels:List<Float>,gains:List<Float>,floor:Float,mode:RtaMode,history:List<List<Float>>,offset:Float,peakHold:Int,peakReset:Int,mixer:Boolean,modifier:Modifier,enabled:Boolean,fbBands:List<Float>,fbLabels:Boolean,fbHeight:Float,reference:List<Float>?,onDragState:(Boolean)->Unit,onSet:(Int,Float)->Unit){
 val dragState by rememberUpdatedState(onDragState)
 val callback by rememberUpdatedState(onSet)
 val currentGains by rememberUpdatedState(gains)
 val peaks=remember(peakHold,peakReset,mixer){FloatArray(31){Float.NEGATIVE_INFINITY}}
 val peakAt=remember(peakHold,peakReset,mixer){LongArray(31)}
 var dragBand by remember { mutableIntStateOf(-1) }
 var dragValue by remember { mutableFloatStateOf(0f) }
 var inspectBand by remember { mutableIntStateOf(-1) }
 Box(modifier){
 Canvas(Modifier.fillMaxSize().background(Color(0xFF15171A)).pointerInput(enabled){
  detectTapGestures(onPress={p->inspectBand=(p.x/size.width*31).toInt().coerceIn(0,30);tryAwaitRelease();inspectBand=-1},onDoubleTap={p->
   val band=(p.x/size.width*31).toInt().coerceIn(0,30)
   val y=size.height*(15f-currentGains[band])/30f
   if(enabled && kotlin.math.abs(p.y-y)<=24.dp.toPx()) callback(band,0f)
  })
 }.pointerInput(enabled){if(enabled){var band=0;var v=0f;detectDragGestures(onDragStart={p->band=(p.x/size.width*31).toInt().coerceIn(0,30);v=(15f-30f*p.y/size.height).coerceIn(-15f,15f);dragBand=band;dragValue=v;dragState(true);callback(band,(v*2).roundToInt()/2f)},onDragEnd={callback(band,(v*2).roundToInt()/2f);dragBand=-1;dragState(false)},onDragCancel={dragBand=-1;dragState(false)}){change,_->v=(15f-30f*change.position.y/size.height).coerceIn(-15f,15f);dragValue=v;callback(band,(v*2).roundToInt()/2f);change.consume()}}}){
 val dx=size.width/31;val h=size.height
 val path=Path();path.moveTo(0f,h)
 levels.forEachIndexed{i,db->path.lineTo((i+.5f)*dx,h*(1-((db-floor)/(-floor)).coerceIn(0f,1f)))}
 when(mode){
 RtaMode.AREA->{path.lineTo(size.width,h);path.close();drawPath(path,Color(0xFF66696D))}
 RtaMode.LINE->{val line=Path();levels.forEachIndexed{i,db->val y=h*(1-((db-floor)/(-floor)).coerceIn(0f,1f));if(i==0)line.moveTo(dx*.5f,y)else line.lineTo((i+.5f)*dx,y)};drawPath(line,Color.Cyan,style=Stroke(2f))}
 RtaMode.BAR->levels.forEachIndexed{i,db->val y=h*(1-((db-floor)/(-floor)).coerceIn(0f,1f));drawRect(heat(db,floor),Offset(i*dx+dx*.1f,y),Size(dx*.8f,h-y))}
 RtaMode.SPECTROGRAM->{val stride=max(1,(history.size+79)/80);val rows=history.filterIndexed{i,_->i%stride==0};val rh=h/rows.size.coerceAtLeast(1);rows.forEachIndexed{j,row->row.forEachIndexed{i,db->drawRect(heat(db+offset,floor),Offset(i*dx,j*rh),Size(dx+1,rh+1))}}}
 }
 drawRtaReference(reference,floor,false)
 for(j in 0..6){val y=h*j/6;drawLine(Color.Gray.copy(alpha=.35f),Offset(0f,y),Offset(size.width,y))}
 drawLine(Color(0xFFE0E0E0),Offset(0f,h/2),Offset(size.width,h/2),1.5.dp.toPx())
 for(i in gains.indices){val x=(i+.5f)*dx;drawLine(Color(0xFF090A0B),Offset(x,0f),Offset(x,h),3f)}
 drawFbMarkers(fbBands,levels,floor,false,fbLabels,fbHeight)
 gains.forEachIndexed{i,g->val x=(i+.5f)*dx;val y=h*(15f-(if(i==dragBand)dragValue else g))/30f;drawRect(Brush.verticalGradient(listOf(Color.LightGray,Color.DarkGray,Color.LightGray),startY=y-8.dp.toPx(),endY=y+8.dp.toPx()),Offset(x-dx*.28f,y-8.dp.toPx()),Size(dx*.56f,16.dp.toPx()))}
 if(peakHold!=0 && mode!=RtaMode.SPECTROGRAM){
  val now=android.os.SystemClock.elapsedRealtime()
  levels.forEachIndexed{i,db->
   val raw=db-offset
   if(raw>=peaks[i] || (peakHold>0 && now-peakAt[i]>=peakHold)){peaks[i]=raw;peakAt[i]=now}
   val y=h*(1-((peaks[i]+offset-floor)/(-floor)).coerceIn(0f,1f))
   drawLine(Color.White,Offset((i+.30f)*dx,y),Offset((i+.70f)*dx,y),1.5.dp.toPx())
  }
 }

 }
 val selected=if(dragBand>=0)dragBand else inspectBand
 if(selected>=0){val value=if(dragBand>=0)dragValue else gains[selected];Text(String.format(Locale.US,"%s Hz / %+.1f dB",bandHz[selected],value),Modifier.align(Alignment.TopCenter).background(Color(0xEE101923),RoundedCornerShape(6.dp)).padding(8.dp),color=Color.White,fontSize=14.sp)}
 }
}
@Composable private fun OffsetKnob(value:Float,label:String="Offset",minimum:Float=-10f,maximum:Float=60f,tint:Color=Color(0xFF36D6BC),unit:String=" dB",onChange:(Float)->Unit){
 val current by rememberUpdatedState(value)
 val callback by rememberUpdatedState(onChange)
 Column(horizontalAlignment=Alignment.CenterHorizontally,modifier=Modifier.width(62.dp)){
 Canvas(Modifier.size(34.dp).pointerInput(minimum,maximum){var v=0f;detectDragGestures(onDragStart={v=current}){change,delta->v=(v+(delta.x-delta.y)*.35f).coerceIn(minimum,maximum);callback(v);change.consume()}}){
  val radius=size.minDimension*.43f
  drawCircle(Color(0xFF303A46),radius)
  drawArc(tint,135f,270f*((value-minimum)/(maximum-minimum)),false,topLeft=Offset(center.x-radius,center.y-radius),size=Size(radius*2,radius*2),style=Stroke(2.dp.toPx()))
  val a=(135f+270f*((value-minimum)/(maximum-minimum)))*PI/180
  drawLine(Color.White,center,Offset(center.x+cos(a).toFloat()*radius*.8f,center.y+sin(a).toFloat()*radius*.8f),2.dp.toPx())
 }
 Text(label+" "+value.toInt()+unit,fontSize=9.sp,maxLines=1)
 }
}


@Composable private fun PeqPanel(host:String,bus:Int,mixer:Boolean,unlocked:Boolean,onLock:()->Unit,onLive:(Boolean)->Unit,levels:List<Float>,floor:Float,offset:Float,peakHold:Int,peakReset:Int,fb:List<Float>,fbLabels:Boolean,fbHeight:Float,reference:List<Float>?,historyRequest:Int,historyAction:Int,onSnapshot:(List<Float>?)->Unit,modifier:Modifier){
 val peaks=remember(peakHold,peakReset,mixer,host){FloatArray(31){Float.NEGATIVE_INFINITY}}
 val peakAt=remember(peakHold,peakReset,mixer,host){LongArray(31)}
 val root=String.format(Locale.US,"/bus/%02d/eq",bus)
 var values by remember(host,bus){mutableStateOf<List<Float>?>(null)}
 LaunchedEffect(values){onSnapshot(values)}
 var live by remember(host,bus,mixer){mutableStateOf(false)}
 LaunchedEffect(live){onLive(live);if(!live)onLock()}
 var editing by remember(host,bus){mutableStateOf(false)}
 var writeStatus by remember(host,bus){mutableStateOf("")}
 var selected by remember(host,bus){mutableIntStateOf(0)}
 var lastEdit by remember(host,bus){mutableLongStateOf(0L)}
 val fields=listOf("f","g","q")
 val queue=remember(host,bus,unlocked,live,mixer){kotlinx.coroutines.channels.Channel<Pair<Int,List<Float>>>(kotlinx.coroutines.channels.Channel.CONFLATED)}
 val colors=listOf(Color.Cyan,Color.Magenta,Color(0xFFDFC96A),Color(0xFFFFA000),Color(0xFFEF5350),Color(0xFF66BB6A))
 fun q(n:Float)=10.0.pow(1.0-2.0*n).toFloat()
 LaunchedEffect(host,bus,mixer){
  var failures=0
  while(isActive){
   if(mixer&&!editing&&android.os.SystemClock.elapsedRealtime()-lastEdit>500){
    val stamp=lastEdit
    val result=withContext(Dispatchers.IO){runCatching{DatagramSocket().use{socket->
     socket.connect(InetAddress.getByName(host),10023);socket.soTimeout=500
     List(18){i->val p="$root/${i/3+1}/${fields[i%3]}";geqSend(socket,p);val(t,b)=geqReply(socket,p);require(t==",f");b.float.also{require(it in 0f..1f)}}
    }}.getOrNull()}
    if(!editing&&stamp==lastEdit){if(result!=null){values=result;live=true;failures=0}else{failures++;live=false;onLock()}}
   }
   delay(if(failures>0)500L*failures.coerceAtMost(6) else 500L)
  }
 }
 LaunchedEffect(host,bus,mixer,unlocked,live,queue){
  if(!mixer||!unlocked||!live)return@LaunchedEffect
  try{withContext(Dispatchers.IO){DatagramSocket().use{socket->
   socket.connect(InetAddress.getByName(host),10023);socket.soTimeout=500
   for((band,v) in queue){
    fields.forEachIndexed{j,f->geqSend(socket,"$root/${band+1}/$f",v[j])}
    delay(40)
    if(true){
     val actual=fields.map{f->val p="$root/${band+1}/$f";geqSend(socket,p);val(t,b)=geqReply(socket,p);require(t==",f");b.float}
     require(actual.indices.all{actual[it] in 0f..1f && kotlin.math.abs(actual[it]-v[it])<0.025f}){"PEQ readback differs"}
     withContext(Dispatchers.Main){writeStatus="WRITE OK"}
    }
   }
  }}}catch(e:kotlinx.coroutines.CancellationException){throw e}catch(e:Exception){writeStatus="VERIFY FAILED";onLock();live=false}
 }
 var tapAt by remember(host,bus,unlocked,live){mutableLongStateOf(0L)}
 var tapBand by remember(host,bus,unlocked,live){mutableIntStateOf(-1)}
 var undo by remember(host,bus){mutableStateOf(emptyList<Triple<Int,List<Float>,List<Float>>>())}
 var redo by remember(host,bus){mutableStateOf(emptyList<Triple<Int,List<Float>,List<Float>>>())}
 var handled by remember(host,bus){mutableIntStateOf(historyRequest)}
 fun record(band:Int,before:List<Float>,after:List<Float>){
  val b=before.subList(band*3,band*3+3).toList();val n=after.subList(band*3,band*3+3).toList()
  if(b!=n){undo=(undo+Triple(band,b,n)).takeLast(50);redo=emptyList()}
 }
 LaunchedEffect(historyRequest){
  if(handled==historyRequest)return@LaunchedEffect
  handled=historyRequest
  if(!mixer||!live||!unlocked||editing)return@LaunchedEffect
  val e=(if(historyAction<0)undo else redo).lastOrNull()?:return@LaunchedEffect
  val v=values?:return@LaunchedEffect
  val expected=if(historyAction<0)e.third else e.second
  val target=if(historyAction<0)e.second else e.third
  if(expected.indices.any{kotlin.math.abs(v[e.first*3+it]-expected[it])>.025f}){writeStatus="History blocked: value changed";return@LaunchedEffect}
  val next=v.toMutableList();target.forEachIndexed{i,f->next[e.first*3+i]=f}
  lastEdit=android.os.SystemClock.elapsedRealtime();values=next;queue.trySend(e.first to target)
  if(historyAction<0){undo=undo.dropLast(1);redo=redo+e}else{redo=redo.dropLast(1);undo=undo+e}
 }
 val current by rememberUpdatedState(values)
 val canWrite by rememberUpdatedState(mixer&&live&&unlocked)
 Box(modifier){
  Canvas(Modifier.fillMaxSize().background(Color(0xFF15171A)).pointerInput(host,bus,mixer,unlocked,live,queue){
   awaitEachGesture {
    val down=awaitFirstDown(requireUnconsumed=false)
    val v=current
    if(v!=null){
     val nearest=(0..5).minByOrNull{i->val x=v[i*3]*size.width;val y=(1-v[i*3+1])*size.height;(Offset(x,y)-down.position).getDistance()}?:0
     val distance=(Offset(v[nearest*3]*size.width,(1-v[nearest*3+1])*size.height)-down.position).getDistance()
     selected=nearest
     val band=selected
     var moved=false
     var multiTouch=false
     val downAt=android.os.SystemClock.elapsedRealtime()
     var previous=down.position
     var span=0f
     try{
      do{
       val event=awaitPointerEvent()
       val pressed=event.changes.filter{it.pressed}
       if(pressed.size>=2)multiTouch=true
       if(pressed.isNotEmpty()&&canWrite){
        val next=current?.toMutableList()?:v.toMutableList()
        if(pressed.size>=2){
         val d=(pressed[0].position-pressed[1].position).getDistance()
         if(span>0f&&d>0f){next[band*3+2]=(next[band*3+2]+(ln(d/span)/ln(100f))).coerceIn(0f,1f);moved=true}
         span=d;previous=pressed[0].position
        }else{
         val pos=pressed[0].position
         if(span==0f&&(pos-previous).getDistance()>0.5f){next[band*3]=(next[band*3]+(pos.x-previous.x)/size.width).coerceIn(0f,1f);next[band*3+1]=(next[band*3+1]-(pos.y-previous.y)/size.height).coerceIn(0f,1f);moved=true}
         previous=pos;span=0f
        }
        if(moved){editing=true;lastEdit=android.os.SystemClock.elapsedRealtime();values=next;queue.trySend(band to next.subList(band*3,band*3+3).toList());event.changes.forEach{it.consume()}}
       }
      }while(event.changes.any{it.pressed})
      if(moved)values?.let{record(band,v,it)}
      val now=android.os.SystemClock.elapsedRealtime()
      if(!moved&&!multiTouch&&canWrite&&distance<32.dp.toPx()&&now-downAt<250){
       if(tapBand==band&&now-tapAt in 1L..350L){
        val next=(current?:v).toMutableList();next[band*3+1]=.5f
        record(band,current?:v,next)
        lastEdit=now;values=next;queue.trySend(band to next.subList(band*3,band*3+3).toList());tapAt=0L;tapBand=-1
       }else{tapAt=now;tapBand=band}
      }else{tapAt=0L;tapBand=-1}
     }finally{editing=false;lastEdit=android.os.SystemClock.elapsedRealtime()}
    }
   }
  }){
   val dx=size.width/31;val h=size.height;val w=size.width
   val p=Path();p.moveTo(0f,h);levels.forEachIndexed{i,v->p.lineTo((i+.5f)*dx,h*(1-((v-floor)/(-floor)).coerceIn(0f,1f)))};p.lineTo(w,h);p.close();drawPath(p,Color(0xFF656970))
   for(i in 0..6){val y=h*i/6;drawLine(Color.Gray.copy(alpha=.4f),Offset(0f,y),Offset(w,y))}
   bandHz.forEach{hz->val x=(log10(hz/20.0)/3*w).toFloat();drawLine(Color.Gray.copy(alpha=.3f),Offset(x,0f),Offset(x,h))}
   drawRtaReference(reference,floor,true)
   drawFbMarkers(fb,levels,floor,true,fbLabels,fbHeight)
   drawLine(Color(0xFFE0E0E0),Offset(0f,h/2),Offset(w,h/2),1.5.dp.toPx())
   values?.let{v->
    fun response(i:Int,x:Float):Float{val delta=(x-v[i*3])*ln(1000f);val width=q(v[i*3+2]).coerceAtLeast(.1f);return (v[i*3+1]*30-15)/(1+4*width*width*sinh(delta)*sinh(delta))}
    fun y(db:Float)=h*(.5f-db/30f)
    for(i in 0..5){val curve=Path();curve.moveTo(0f,h/2);for(k in 0..240){val x=k/240f;curve.lineTo(x*w,y(response(i,x)))};curve.lineTo(w,h/2);curve.close();drawPath(curve,colors[i].copy(alpha=.24f))}
    val total=Path();for(k in 0..240){val x=k/240f;val yy=y((0..5).sumOf{response(it,x).toDouble()}.toFloat());if(k==0)total.moveTo(0f,yy)else total.lineTo(x*w,yy)};drawPath(total,Color(0xFFFFD54F),style=Stroke(2.dp.toPx()))
    for(i in 0..5){val point=Offset(v[i*3]*w,(1-v[i*3+1])*h);drawCircle(colors[i],9.dp.toPx(),point);if(i==selected)drawCircle(Color.White,13.dp.toPx(),point,style=Stroke(2.dp.toPx()))}
   }
   if(peakHold!=0){
    val now=android.os.SystemClock.elapsedRealtime()
    levels.forEachIndexed{i,db->
     val raw=db-offset
     if(raw>=peaks[i] || (peakHold>0 && now-peakAt[i]>=peakHold)){peaks[i]=raw;peakAt[i]=now}
     val y=h*(1-((peaks[i]+offset-floor)/(-floor)).coerceIn(0f,1f))
     drawLine(Color.White,Offset((i+.30f)*dx,y),Offset((i+.70f)*dx,y),1.5.dp.toPx())
    }
   }
  }
  Row(Modifier.align(Alignment.TopStart).background(Color(0xCC101923)),verticalAlignment=Alignment.CenterVertically){
   Text("PEQ",fontSize=11.sp)
   Text(if(live)"LIVE $writeStatus" else "HOLD",fontSize=10.sp)
  }
  values?.let{v->val i=selected*3;Text(String.format(Locale.US,"Band %d  |  %.0f Hz  |  %+.1f dB  |  Q %.2f",selected+1,20*1000.0.pow(v[i].toDouble()),v[i+1]*30-15,q(v[i+2])),Modifier.align(Alignment.TopEnd).background(Color(0xCC101923)).padding(8.dp),fontSize=12.sp)}
 }
}

@Composable private fun ScreenPulse(color:Color,width:Float,speed:Float,brightness:Float,style:Int,position:Int){
 val transition=androidx.compose.animation.core.rememberInfiniteTransition(label="screen alert")
 val alpha by transition.animateFloat(initialValue=.15f,targetValue=1f,animationSpec=androidx.compose.animation.core.infiniteRepeatable(animation=androidx.compose.animation.core.tween((500f/speed.coerceIn(.25f,2f)).toInt()),repeatMode=androidx.compose.animation.core.RepeatMode.Reverse),label="alert")
 Canvas(Modifier.fillMaxSize()){
  val c=color.copy(alpha=brightness*(if(style==1)1f else alpha))
  val w=width.dp.toPx()
  val x=w/2;val y=w/2;val right=size.width-x;val bottom=size.height-y
  fun edge(a:Offset,b:Offset){if(style==2)drawLine(c.copy(alpha=c.alpha*.18f),a,b,w*2.5f);drawLine(c,a,b,w)}
  if(position==0||position==1)edge(Offset(x,y),Offset(right,y))
  if(position==0||position==2)edge(Offset(x,bottom),Offset(right,bottom))
  if(position==0||position==3){edge(Offset(x,y),Offset(x,bottom));edge(Offset(right,y),Offset(right,bottom))}
  if(position==4){val l=24.dp.toPx();for(xx in listOf(x,right))for(yy in listOf(y,bottom)){edge(Offset(xx,yy),Offset(xx+if(xx==x)l else -l,yy));edge(Offset(xx,yy),Offset(xx,yy+if(yy==y)l else -l))}}
 }
}

private fun DrawScope.drawFbMarkers(scores:List<Float>,levels:List<Float>,floor:Float,logAxis:Boolean,labels:Boolean,height:Float){
 val h=size.height;val w=size.width
 val paint=android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply{textSize=11.dp.toPx();textAlign=android.graphics.Paint.Align.CENTER}
 scores.forEachIndexed{i,v->
  if(v>.025f&&i in levels.indices&&i in bandHz.indices){
   val hz=bandHz[i]
   val x=if(logAxis)(log10(hz/20.0)/3*w).toFloat() else (i+.5f)*w/31
   val color=when{v>=.85f->Color(0xFFEF4444);v>=.60f->Color(0xFFF97316);else->Color(0xFFEAB308)}
   val strong=v>=.35f
   val y=h-h*height.coerceIn(.1f,1f)*v.coerceIn(0f,1f)
   drawLine(color,Offset(x,h),Offset(x,y),if(strong)2.dp.toPx() else 1.5.dp.toPx())
   if(labels&&v>=.85f){
    val label=if(hz>=1000)String.format(Locale.US,"%g kHz",hz/1000.0).replace(Regex("0+ kHz$")," kHz").replace(". kHz"," kHz") else "$hz Hz"
    val bw=(paint.measureText(label)+12.dp.toPx()).coerceAtMost(w)
    val cx=x.coerceIn(bw/2,w-bw/2)
    val bh=19.dp.toPx()
    drawRoundRect(color,Offset(cx-bw/2,(y-bh).coerceAtLeast(0f)),Size(bw,bh),androidx.compose.ui.geometry.CornerRadius(4.dp.toPx()))
    paint.color=if(v>=.60f)android.graphics.Color.WHITE else android.graphics.Color.BLACK
    drawContext.canvas.nativeCanvas.drawText(label,cx,(y-bh).coerceAtLeast(0f)+14.dp.toPx(),paint)
   }
  }
 }
}

internal const val PREVIOUS_DEFAULT_BANDS = """อา
22.30-00.00 2017
00.30-02.00 All My Eye
02.30-04.00 Volume 9

จ
22.30-00.00 Upper
00.30-02.00 Whats up
02.30-04.00 Downtown

อ
20.30-22.00 โฟลค
22.30-00.00 Whats up
00.30-02.00 All MyEye
02.30-04.00 Men 4 Rent

พ
22.30-00.00 Ada
00.30-02.00 Donut
02.30-04.00 Absolute

พฤ
22.30-00.00 Acacias
00.30-02.00 Nine
02.30-04.00 2017

ศ
22.30-00.00 Donut
00.30-02.00 Men 4 Rent
02.30-04.00 All Night

ส
22.30-00.00 Impirate
00.30-02.00 Nine
02.30-04.00 Eazypass"""
internal const val DEFAULT_BANDS = """อา
22.00-23.30 Give
00.30-02.00 All My Eye
02.30-04.00 Volume 9

จ
22.00-23.30 aui
00.30-02.00 Whats up
02.30-04.00 Downtown

อ
22.00-23.30 UP
00.30-02.00 All MyEye
02.30-04.00 Men 4 Rent

พ
22.00-23.30 Jack
00.30-02.00 Donut
02.30-04.00 Absolute

พฤ
22.00-23.30 EST
00.30-02.00 Nine
02.30-04.00 2017

ศ
22.30-00.00 Donut
00.30-02.00 Men 4 Rent
02.30-04.00 All Night

ส
22.30-00.00 Impirate
00.30-02.00 Nine
02.30-04.00 Eazypass"""
internal data class BandSlot(val time:String,val name:String,val start:Int,val end:Int)
internal fun bandSlots(raw:String,day:String):List<BandSlot>{
 var section=""
 val result=mutableListOf<BandSlot>()
 val pattern=Regex("""^(\d{1,2})[.:](\d{2})\s*[-–]\s*(\d{1,2})[.:](\d{2})\s+(.+)$""")
 raw.lines().forEach{line->
 val t=line.trim()
 if(t in listOf("อา","จ","อ","พ","พฤ","ศ","ส"))section=t
 else if(section==day){pattern.matchEntire(t)?.let{m->
 val (a,b,c,d,name)=m.destructured
 fun minute(h:String,n:String):Int{val v=h.toInt()*60+n.toInt();return if(v<720)v+1440 else v}
 val start=minute(a,b);val end=minute(c,d)
 if(end>start)result.add(BandSlot("$a.$b-$c.$d",name.trim(),start,end))
 }}
 }
 return result.sortedBy{it.start}
}
@Composable private fun BandSchedulePanel(raw:String,clock:String,current:Boolean,modifier:Modifier,manualStarts:MutableMap<String,Int>,pauses:MutableMap<String,Int>,nameOnly:Boolean=false){
 val cal=Calendar.getInstance()
 val minute=cal.get(Calendar.HOUR_OF_DAY)*60+cal.get(Calendar.MINUTE)
 if(minute<720)cal.add(Calendar.DAY_OF_YEAR,-1)
 val day=listOf("อา","จ","อ","พ","พฤ","ศ","ส")[cal.get(Calendar.DAY_OF_WEEK)-1]
 val slots=remember(raw,day){bandSlots(raw,day)}
 val now=if(minute<720)minute+1440 else minute
 val nowSec=now*60+Calendar.getInstance().get(Calendar.SECOND)
 val dateKey=java.text.SimpleDateFormat("yyyyMMdd",Locale.US).format(cal.time)
 fun key(slot:BandSlot)=dateKey+"|"+slot.start+"|"+slot.name
 fun start(slot:BandSlot)=manualStarts[key(slot)]?:slot.start*60
 fun tick(slot:BandSlot)=pauses[key(slot)]?:nowSec
 fun end(slot:BandSlot)=start(slot)+(slot.end-slot.start)*60
 val active=slots.lastOrNull{tick(it)>=start(it)&&tick(it)<end(it)}
 val next=slots.firstOrNull{start(it)>nowSec}
 val shown=active?:next
 fun fmt(seconds:Int):String{val v=seconds.coerceAtLeast(0);return String.format(Locale.US,"%02d:%02d",v/60,v%60)}
 val green=Color(0xFF36D6BC)
 val yellow=Color(0xFFFFD54F)
 val pulse=clock.takeLast(2).toIntOrNull()?.rem(2)==0
 val frame=if(active!=null)Color(0xFFFF4058) else if(next!=null)Color(0xFFFF9800) else Color.Gray
 val panelModifier=if(current)modifier.padding(horizontal=3.dp).border(2.dp,frame.copy(alpha=if(shown!=null&&!pulse).22f else .95f),RoundedCornerShape(12.dp)).padding(horizontal=5.dp,vertical=5.dp) else modifier.padding(horizontal=6.dp)
 Column(panelModifier,horizontalAlignment=if(current)Alignment.CenterHorizontally else Alignment.Start){
 if(current){
 val status=if(active!=null)"SHOW" else if(next!=null)"STANDBY" else "END"
 val tint=if(active!=null)green else if(next!=null)yellow else Color.Gray
 Text(if(nameOnly)status else if(active!=null)"กำลังโชว์ (SHOW)" else if(next!=null)"สแตนบาย" else "END",fontSize=12.sp,color=frame,fontWeight=FontWeight.Bold)
 if(nameOnly){
 Text(shown?.name?:"จบการแสดง",fontSize=22.sp,fontWeight=FontWeight.ExtraBold,color=tint.copy(alpha=if(active!=null&&!pulse).65f else 1f),maxLines=1)
 Text(shown?.time?:"",fontSize=10.sp,color=Color.LightGray)
 }else{
 Row(Modifier.fillMaxWidth().padding(vertical=5.dp),horizontalArrangement=Arrangement.spacedBy(4.dp)){
 val values=listOf("เวลาโชว์" to (shown?.let{fmt((it.end-it.start)*60)}?:"--:--"),(if(active!=null)"เล่นไปแล้ว" else "สแตนบาย") to (if(active!=null)fmt(tick(active)-start(active)) else if(next!=null)fmt(start(next)-nowSec) else "--:--"),"เหลือเวลา" to (active?.let{fmt(end(it)-tick(it))}?:shown?.let{fmt((it.end-it.start)*60)}?:"--:--"))
 values.forEachIndexed{i,v->Column(Modifier.weight(1f),horizontalAlignment=Alignment.CenterHorizontally){Text(v.first,fontSize=10.sp,color=Color.LightGray,maxLines=1);Text(v.second,fontSize=22.sp,fontWeight=FontWeight.Black,color=listOf(Color.White,green,yellow)[i],maxLines=1);Text("นาที",fontSize=9.sp,color=Color.LightGray)}}
 }
 Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(3.dp)){
 val paused=shown!=null&&pauses.containsKey(key(shown))
 listOf("▶ เริ่มโชว์","Ⅱ "+if(paused)"เล่นต่อ" else "หยุด/พัก","↻ รีเซ็ต").forEachIndexed{i,label->
 val enabled=shown!=null&&(i!=1||active!=null)
 Box(Modifier.weight(1f).border(1.dp,if(i==0)green else Color(0xFF52799C),RoundedCornerShape(10.dp)).clickable(enabled=enabled){shown?.let{slot->val k=key(slot);when(i){0->{pauses.remove(k);manualStarts[k]=nowSec};1->{val p=pauses.remove(k);if(p==null)pauses[k]=nowSec else manualStarts[k]=start(slot)+nowSec-p};2->{pauses.remove(k);manualStarts.remove(k)}}}}.padding(vertical=6.dp),contentAlignment=Alignment.Center){Text(label,fontSize=10.sp,color=if(enabled)Color.White else Color.Gray,maxLines=1)}
 }
 }
 }
 }else{
 Text("LINE UP · $day",fontSize=10.sp,color=Color.Gray)
 slots.forEach{slot->
 val ended=tick(slot)>=end(slot)|| (active!=null&&slot.start<active.start)
 val showing=slot==active
 val status=if(showing)"SHOW" else if(ended)"END" else "STANDBY"
 val tint=if(showing)green else if(ended)Color.Gray else yellow
 Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically){
 Text(slot.time+"  "+slot.name,modifier=Modifier.weight(1f),fontSize=10.sp,color=tint,maxLines=1)
 Text(status,fontSize=9.sp,color=tint,fontWeight=FontWeight.Bold,maxLines=1)
 }
 }
 }
 }
}

@Composable private fun KaiGifLogo(file:java.io.File,animate:Boolean,modifier:Modifier){
 androidx.compose.ui.viewinterop.AndroidView(modifier=modifier,factory={ctx->
 android.widget.ImageView(ctx).apply{
 scaleType=android.widget.ImageView.ScaleType.FIT_CENTER
 if(android.os.Build.VERSION.SDK_INT>=28){runCatching{
 val d=android.graphics.ImageDecoder.decodeDrawable(android.graphics.ImageDecoder.createSource(file)){decoder,info,_->val w=info.size.width;val h=info.size.height;val ratio=minOf(1f,360f/w);decoder.setTargetSize((w*ratio).toInt().coerceAtLeast(1),(h*ratio).toInt().coerceAtLeast(1))}
 setImageDrawable(d)
 if(d is android.graphics.drawable.AnimatedImageDrawable){d.repeatCount=android.graphics.drawable.AnimatedImageDrawable.REPEAT_INFINITE;if(animate){post{d.start()}}}
 }}
 }
 },onRelease={view->(view.drawable as? android.graphics.drawable.Animatable)?.stop();view.setImageDrawable(null)})
}

private fun DrawScope.drawRtaReference(reference:List<Float>?,floor:Float,logAxis:Boolean){
 if(reference==null||reference.size!=31)return
 val p=Path();reference.forEachIndexed{i,v->val x=if(logAxis)(log10(bandHz[i]/20.0)/3*size.width).toFloat() else (i+.5f)*size.width/31;val y=size.height*(1-((v-floor)/(-floor)).coerceIn(0f,1f));if(i==0)p.moveTo(x,y)else p.lineTo(x,y)}
 drawPath(p,Color.Cyan.copy(alpha=.75f),style=Stroke(1.dp.toPx(),pathEffect=androidx.compose.ui.graphics.PathEffect.dashPathEffect(floatArrayOf(6.dp.toPx(),4.dp.toPx()))))
}

private val backupFloatKeys=setOf("alert_width","alert_speed","alert_brightness","fbHeight","fb_height","fbSensitivity","fbGain","offset","floor","target_level")
private val backupBooleanKeys=setOf("animated_logo","fb_flash","fade_flash","single_alert_color","alert_enabled","playing_flash","rta_page","m32_fade","m32_shutdown","lock","repeat","mixer","geq","fbEnabled","fb_labels","peq","smart_fb")
private val backupStringKeys=setOf("band_schedule","m32_fader","ip","mode","style")
private fun backupKeys(group:String)=if(group=="fade_settings")setOf("animated_logo","band_schedule","clock_style","shortcut_seconds","fb_flash","fade_flash","single_alert_color","alert_color_index","alert_enabled","alert_width","alert_speed","alert_brightness","alert_style","alert_position","playing_flash","rta_page","m32_fade","m32_fader","m32_shutdown","lock","hour","minute","repeat")else setOf("mixer","ip","geq","averaging","peakHold","offset","rack","bank","fbEnabled","fbSensitivity","fb_labels","fb_height","peq","mixBus","fbGain","floor","seconds","mode","style","smart_fb","target_curve","target_level")
private fun validateKaiBackup(raw:String):org.json.JSONObject{
 val data=org.json.JSONObject(raw);require(data.getString("format")=="KaiAutoFade"&&data.getInt("version")==1)
 for(group in listOf("fade_settings","rta_settings")){val obj=data.getJSONObject(group);obj.keys().forEach{k->if(k in backupKeys(group)){val v=obj.get(k);require(when(k){in backupBooleanKeys->v is Boolean;in backupStringKeys->v is String;else->v is Number&&v.toDouble().isFinite()});if(v is Number){val range=when(k){"hour"->0.0..23.0;"minute"->0.0..59.0;"rack"->1.0..8.0;"bank"->0.0..1.0;"mixBus"->1.0..16.0;"shortcut_seconds"->1.0..15.0;"alert_width"->1.0..12.0;"alert_speed"->.25..2.0;"alert_brightness","fb_height"->.1..1.0;"floor"->-120.0..-30.0;else->-10000.0..10000.0};require(v.toDouble() in range)}}}}
 return data
}

private object KaiDiagnostics {
 private var installed=false
 @Synchronized fun install(context:android.content.Context){
  if(installed)return
  installed=true
  val previous=Thread.getDefaultUncaughtExceptionHandler()
  Thread.setDefaultUncaughtExceptionHandler{thread,error->
   try{
    val file=java.io.File(context.filesDir,"kai_crash.log")
    val report=java.text.SimpleDateFormat("yyyy-MM-dd HH:mm:ss",java.util.Locale.US).format(java.util.Date())+" | Android "+android.os.Build.VERSION.SDK_INT+" | "+thread.name+"\n"+error.stackTraceToString().take(16000)+"\n"
    val old=if(file.exists())file.readText().takeLast(48000)else ""
    file.writeText((old+report).takeLast(64000))
   }catch(_:Throwable){}
   if(previous!=null)previous.uncaughtException(thread,error)else{android.os.Process.killProcess(android.os.Process.myPid());kotlin.system.exitProcess(10)}
  }
 }
 fun read(context:android.content.Context):String=runCatching{java.io.File(context.filesDir,"kai_crash.log").takeIf{it.exists()}?.readText()?.takeLast(64000)?:"No crash log"}.getOrDefault("Cannot read crash log")
 fun clear(context:android.content.Context){runCatching{java.io.File(context.filesDir,"kai_crash.log").delete()}}
}

@Composable private fun MultiMeterDialog(host:String,enabled:Boolean,onClose:()->Unit){
 var readings by remember(host){mutableStateOf(emptyList<Float>())}
 var status by remember(host){mutableStateOf("Waiting for meter data")}
 LaunchedEffect(host,enabled){
  if(!enabled){status="Select M32 RTA source first";return@LaunchedEffect}
  while(isActive){
   try{
    withContext(Dispatchers.IO){
     DatagramSocket().use{socket->
      socket.connect(InetAddress.getByName(host),10023);socket.soTimeout=250
      fun str(v:String):ByteArray{val b=(v+"\u0000").toByteArray(Charsets.UTF_8);return b+ByteArray((4-b.size%4)%4)}
      val request=str("/meters")+str(",s")+str("/meters/2")
      val packet=DatagramPacket(ByteArray(4096),4096)
      var subscribed=0L;var last=android.os.SystemClock.elapsedRealtime()
      while(isActive){
       val now=android.os.SystemClock.elapsedRealtime()
       if(now-subscribed>=1000L){socket.send(DatagramPacket(request,request.size));subscribed=now}
       packet.length=packet.data.size
       try{socket.receive(packet)}catch(e:SocketTimeoutException){
        if(now-last>1500L)withContext(Dispatchers.Main){readings=emptyList();status="No fresh meter data"}
        continue
       }
       val values=runCatching{
        val b=ByteBuffer.wrap(packet.data,0,packet.length).order(ByteOrder.BIG_ENDIAN)
        fun readStr():String{val start=b.position();while(b.hasRemaining()&&b.get()!=0.toByte()){};val end=b.position()-1;require(end>=start&&packet.data[end]==0.toByte());b.position((b.position()+3) and -4);return String(packet.data,start,end-start,Charsets.UTF_8)}
        require(readStr()=="/meters/2"&&readStr()==",b")
        val len=b.int;require(len>=8&&len<=b.remaining());b.order(ByteOrder.LITTLE_ENDIAN)
        val count=b.int;require(count in 1..128&&len==4+count*4)
        List(count){b.float.also{require(it.isFinite()&&it>=0f&&it<=16f)}.let{(20f*log10(it.coerceAtLeast(.000001f))).coerceIn(-120f,24f)}}
       }.getOrNull()
       if(values!=null){last=android.os.SystemClock.elapsedRealtime();withContext(Dispatchers.Main){readings=values;status="Live · /meters/2 · ${values.size} slots"};delay(80)}
       else if(now-last>1500L)withContext(Dispatchers.Main){readings=emptyList();status="Unsupported meter packet layout"}
      }
     }
    }
   }catch(e:kotlinx.coroutines.CancellationException){throw e}catch(e:Exception){readings=emptyList();status="Disconnected";delay(1000)}
  }
 }
 AlertDialog(onDismissRequest=onClose,title={Text("Multi Meter Monitor · diagnostic")},text={
  Column(Modifier.verticalScroll(rememberScrollState())){
   Text(status)
   Text("Read only · raw output meter slots; channel mapping requires verification",fontSize=11.sp)
   readings.forEachIndexed{i,db->
    Row(verticalAlignment=Alignment.CenterVertically){
     Text("Slot ${i+1}",modifier=Modifier.width(65.dp),fontSize=11.sp)
     Canvas(Modifier.weight(1f).height(9.dp)){
      drawRect(Color.DarkGray)
      drawRect(if(db>=-3f)Color.Red else if(db>=-12f)Color.Yellow else Color.Green,size=androidx.compose.ui.geometry.Size(size.width*((db+60f)/60f).coerceIn(0f,1f),size.height))
     }
     Text(String.format(java.util.Locale.US,"%5.1f",db),modifier=Modifier.width(48.dp),fontSize=11.sp)
    }
   }
   Text("Main / Bus / DCA labels pending hardware validation",fontSize=11.sp)
  }
 },confirmButton={TextButton(onClick=onClose){Text("Close")}})
}

internal object KaiDailyReport {
 @Synchronized fun add(context:android.content.Context,kind:String,detail:String){
  runCatching{
   val p=context.getSharedPreferences("daily_report",0)
   val day=dayKey()
   val old=if(p.getString("day","")==day)p.getString("events","")?:"" else ""
   val time=java.text.SimpleDateFormat("HH:mm:ss",java.util.Locale.US).format(java.util.Date())
   val line="$time | $kind | "+detail.replace('\n',' ').replace('\r',' ').take(400)
   p.edit().putString("day",day).putString("events",(old.lines().filter{it.isNotBlank()}+line).takeLast(300).joinToString("\n")).apply()
  }
 }
 private fun dayKey():String{val c=java.util.Calendar.getInstance();if(c.get(java.util.Calendar.HOUR_OF_DAY)<12)c.add(java.util.Calendar.DAY_OF_YEAR,-1);return java.text.SimpleDateFormat("yyyy-MM-dd",java.util.Locale.US).format(c.time)}
 @Synchronized fun read(context:android.content.Context):String{val p=context.getSharedPreferences("daily_report",0);return if(p.getString("day","")==dayKey())p.getString("events","")?:"" else ""}
}
@Composable private fun DailyReportDialog(context:android.content.Context,onClose:()->Unit){
 var report by remember{mutableStateOf(KaiDailyReport.read(context))}
 LaunchedEffect(Unit){while(isActive){report=KaiDailyReport.read(context);delay(1000)}}
 AlertDialog(onDismissRequest=onClose,title={Text("Daily Report · 12:00–12:00")},text={
  Column(Modifier.verticalScroll(rememberScrollState())){
   val rows=report.lines().filter{it.isNotBlank()}
   Text("Events: ${rows.size} · FB: ${rows.count{it.contains(" | FB | ")}}")
   if(rows.isEmpty())Text("No events this workday")
   rows.asReversed().forEach{Text(it,fontSize=12.sp);HorizontalDivider()}
  }
 },confirmButton={TextButton(onClick=onClose){Text("Close")}},dismissButton={TextButton(enabled=report.isNotBlank(),onClick={val clip=context.getSystemService(android.content.ClipboardManager::class.java);clip.setPrimaryClip(android.content.ClipData.newPlainText("Kai Daily Report",report))}){Text("Copy")}})
}

@Composable private fun KaiSettingChoice(label:String,items:List<String>,selected:Int,onSelect:(Int)->Unit){var expanded by remember{mutableStateOf(false)};Text(label,fontSize=11.sp);Box{OutlinedButton(onClick={expanded=true},modifier=Modifier.fillMaxWidth()){Text(items.getOrElse(selected){items.first()},fontSize=12.sp)};DropdownMenu(expanded=expanded,onDismissRequest={expanded=false}){items.forEachIndexed{i,item->DropdownMenuItem(text={Text(item)},onClick={onSelect(i);expanded=false})}}}}
