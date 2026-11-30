package com.kaisoundgood.autofade

import android.app.*
import android.content.*
import android.media.MediaPlayer
import android.media.session.MediaSession
import android.media.session.PlaybackState
import android.net.Uri
import android.os.IBinder
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.delay
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import java.util.Calendar

private fun musicPrefs(c:Context)=c.getSharedPreferences("auto_music",0)
private fun musicAlarm(c:Context,kind:String):PendingIntent=PendingIntent.getBroadcast(c,if(kind=="PLAY")81 else 82,Intent(c,AutoMusicReceiver::class.java).setAction(kind),PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
private fun scheduleMusic(c:Context,kind:String,h:Int,m:Int):Boolean{
 val a=c.getSystemService(AlarmManager::class.java)
 if(android.os.Build.VERSION.SDK_INT>=31&&!a.canScheduleExactAlarms())return false
 val t=Calendar.getInstance().apply{set(Calendar.HOUR_OF_DAY,h);set(Calendar.MINUTE,m);set(Calendar.SECOND,0);set(Calendar.MILLISECOND,0);if(timeInMillis<=System.currentTimeMillis())add(Calendar.DAY_OF_YEAR,1)}
 return runCatching{a.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP,t.timeInMillis,musicAlarm(c,kind));true}.getOrDefault(false)
}
class AutoMusicReceiver:BroadcastReceiver(){
 override fun onReceive(c:Context,i:Intent){
  val p=musicPrefs(c)
  val kind=i.action
  if(kind==Intent.ACTION_BOOT_COMPLETED){p.edit().putString("boot_result","Boot received · "+java.text.SimpleDateFormat("HH:mm:ss",java.util.Locale.US).format(java.util.Date())).apply();if(p.getBoolean("boot_mode",false)){val launch=Intent(c,MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);runCatching{c.startActivity(launch)};runCatching{val n=c.getSystemService(NotificationManager::class.java);n.createNotificationChannel(NotificationChannel("music_open","Open Kai Soundgood",NotificationManager.IMPORTANCE_HIGH));n.notify(83,Notification.Builder(c,"music_open").setSmallIcon(android.R.drawable.ic_media_play).setContentTitle("Kai Auto Fade · Boot ready").setContentText("แตะเพื่อเปิดหน้าควบคุม").setContentIntent(PendingIntent.getActivity(c,83,launch,PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)).setAutoCancel(true).build())}};for(k in listOf("PLAY","OPEN")){val prefix=k.lowercase();if(p.getBoolean(prefix+"_armed",false)){if(!scheduleMusic(c,k,p.getInt(prefix+"_hour",20),p.getInt(prefix+"_minute",0)))p.edit().putBoolean(prefix+"_armed",false).apply()}};return}
  if(kind=="PLAY"&&p.getBoolean("play_armed",false)){
   val daily=p.getBoolean("daily",false)
   p.edit().putBoolean("play_armed",daily).apply()
   if(daily&&!scheduleMusic(c,"PLAY",p.getInt("play_hour",20),p.getInt("play_minute",0)))p.edit().putBoolean("play_armed",false).apply()
   runCatching{c.startForegroundService(Intent(c,AutoMusicService::class.java).setAction("SCHEDULED_PLAY"))}
  }else if(kind=="OPEN"&&p.getBoolean("open_armed",false)){
   p.edit().putBoolean("open_armed",false).apply()
   val n=c.getSystemService(NotificationManager::class.java)
   n.createNotificationChannel(NotificationChannel("music_open","Open Kai Soundgood",NotificationManager.IMPORTANCE_HIGH))
   val pi=PendingIntent.getActivity(c,83,Intent(c,MainActivity::class.java),PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
   n.notify(83,Notification.Builder(c,"music_open").setSmallIcon(android.R.drawable.ic_media_play).setContentTitle("Kai Soundgood · เวลาเปิดแอป").setContentText("แตะเพื่อเปิดแอป").setContentIntent(pi).setAutoCancel(true).build())
  }
 }
}
class AutoMusicService:Service(){
 companion object {
  @Volatile internal var active:AutoMusicService?=null
  internal fun pauseForFade():Boolean {val service=active?:return true;return service.pauseSafely()}
 }
 @Volatile private var fadePaused=false
 @Volatile private var raiseGeneration=0
 private var raisePending=false
 private fun raiseFader(){val p=musicPrefs(this);val path=p.getString("armed_up_path","/dca/6/fader")?:"";val db=p.getFloat("armed_up_db",-15f).coerceIn(-60f,0f);val generation=++raiseGeneration;val target=when{db>=-10f->(db+30f)/40f;db>=-30f->(db+50f)/80f;else->(db+70f)/160f};Thread{val result=runCatching{require(path.matches(Regex("""/(dca/[1-8]/fader|ch/(0[1-9]|[12][0-9]|3[0-2])/mix/fader|bus/(0[1-9]|1[0-6])/mix/fader|main/st/mix/fader)""")));java.net.DatagramSocket().use{sock->sock.connect(java.net.InetAddress.getByName("192.168.0.100"),10023);sock.soTimeout=700;fun str(v:String):ByteArray{val b=(v+"\u0000").toByteArray();return b+ByteArray((4-b.size%4)%4)};fun send(addr:String,v:Float?=null){val b=str(addr)+(if(v==null)byteArrayOf() else str(",f")+java.nio.ByteBuffer.allocate(4).putFloat(v).array());sock.send(java.net.DatagramPacket(b,b.size))};fun read(addr:String,tag:String):java.nio.ByteBuffer{send(addr);val packet=java.net.DatagramPacket(ByteArray(1024),1024);sock.receive(packet);val b=java.nio.ByteBuffer.wrap(packet.data,0,packet.length);fun field():String{val start=b.position();while(b.hasRemaining()&&b.get()!=0.toByte()){};val end=b.position()-1;b.position((b.position()+3) and -4);return String(packet.data,start,end-start)};require(field()==addr&&field()==tag);return b};var ready=false;for(attempt in 0..5){check(!fadePaused&&generation==raiseGeneration);check(getSharedPreferences("fade_settings",0).getString("active_status","") !in listOf("FADING","M32_SEQUENCE"));val lock=runCatching{read("/-stat/lock",",i").int}.getOrNull();if(lock!=null){require(lock==0){"Mixer locked"};ready=true;break};if(attempt<5)Thread.sleep(5000)};require(ready){"M32 offline"};val start=read(path,",f").float;require(start in 0f..1f);if(start>=target)return@use;val begin=android.os.SystemClock.elapsedRealtime();while(true){check(!fadePaused&&generation==raiseGeneration);check(getSharedPreferences("fade_settings",0).getString("active_status","") !in listOf("FADING","M32_SEQUENCE"));val f=((android.os.SystemClock.elapsedRealtime()-begin)/5000f).coerceIn(0f,1f);send(path,start+(target-start)*f);if(f>=1f)break;Thread.sleep(50)};require(kotlin.math.abs(read(path,",f").float-target)<.005f){"Readback mismatch"}};"M32 FADER UP OK"}.getOrElse{"M32 UP FAILED: "+(it.message?:"connection")};p.edit().putString("up_result",result).apply()}.start()}

 private fun pauseSafely():Boolean {fadePaused=true;raisePending=false;raiseGeneration++;return runCatching{val p=player;if(p!=null&&p.isPlaying)p.pause();state(false);p?.isPlaying!=true}.getOrDefault(false)}
 private var player:MediaPlayer?=null
 private var session:MediaSession?=null
 private var tracks=emptyList<String>()
 private var index=0
 private var loop=0
 private var failed=0
 private val handler=android.os.Handler(android.os.Looper.getMainLooper())
 private val tick=object:Runnable{override fun run(){val a=player;runCatching{musicPrefs(this@AutoMusicService).edit().putInt("position",a?.currentPosition?:0).putInt("duration",a?.duration?:0).apply()};handler.postDelayed(this,500)}}
 override fun onBind(i:Intent?):IBinder?=null
 override fun onStartCommand(i:Intent?,flags:Int,id:Int):Int{
  if(i?.action in listOf("PAUSE","NEXT","PREV","SEEK")&&player==null){stopSelf();return START_NOT_STICKY}
  if(i?.action=="PAUSE"){runCatching{player?.pause()};state(false);return START_NOT_STICKY}
  if(i?.action=="RESUME"&&player!=null){fadePaused=false;runCatching{player?.start();state(true)};return START_NOT_STICKY}
  if(i?.action=="NEXT"&&player!=null){next();return START_NOT_STICKY}
  if(i?.action=="PREV"&&player!=null){index=(index-1).coerceAtLeast(0);play();return START_NOT_STICKY}
  if(i?.action=="SEEK"&&player!=null){runCatching{player?.seekTo(i.getIntExtra("ms",0))};return START_NOT_STICKY}
  if(i?.action=="STOP"){stopSelf();return START_NOT_STICKY}
  active=this;fadePaused=false;raiseGeneration++;raisePending=i?.action=="SCHEDULED_PLAY"&&musicPrefs(this).getBoolean("armed_up",false)
  if(i?.action=="SCHEDULED_PLAY"&&getSharedPreferences("fade_settings",0).getString("active_status","") in listOf("FADING","M32_SEQUENCE")){stopSelf();return START_NOT_STICKY}
  val nm=getSystemService(NotificationManager::class.java)
  nm.createNotificationChannel(NotificationChannel("auto_music","Auto Music",NotificationManager.IMPORTANCE_LOW))
  val stop=PendingIntent.getService(this,84,Intent(this,AutoMusicService::class.java).setAction("STOP"),PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
  startForeground(84,Notification.Builder(this,"auto_music").setSmallIcon(android.R.drawable.ic_media_play).setContentTitle("Kai Soundgood · Auto Music").addAction(Notification.Action.Builder(null,"Stop",stop).build()).build())
  val p=musicPrefs(this)
  if(i?.action=="SCHEDULED_PLAY"&&p.getBoolean("boot_mode",false)){val audio=getSystemService(android.media.AudioManager::class.java);val percent=p.getInt("boot_volume",100).coerceIn(0,100);runCatching{audio.setStreamVolume(android.media.AudioManager.STREAM_MUSIC,(audio.getStreamMaxVolume(android.media.AudioManager.STREAM_MUSIC)*percent/100f).toInt(),0)};p.edit().putString("boot_result","Scheduled playback · volume "+percent+"%").apply()}
  tracks=(p.getString("tracks","")?:"").lines().filter{it.isNotBlank()}.let{if(p.getBoolean("shuffle",false))it.shuffled() else it}
  loop=p.getInt("loop",0);index=if(i?.action=="SELECT")tracks.indexOf(i.getStringExtra("uri")).coerceAtLeast(0) else 0
  p.edit().remove("manual_next").putString("play_order",tracks.joinToString("\n")).apply()
  failed=0;handler.removeCallbacks(tick);handler.post(tick)
  session?.release()
  session=MediaSession(this,"KaiAutoMusic").apply{setCallback(object:MediaSession.Callback(){override fun onPause(){runCatching{player?.pause();state(false)}};override fun onPlay(){if(!fadePaused)runCatching{player?.start();state(true)}};override fun onStop(){stopSelf()};override fun onSkipToNext(){next()}});isActive=true}
  play()
  return START_NOT_STICKY
 }
 private fun state(playing:Boolean){musicPrefs(this).edit().putBoolean("playing",playing).apply();session?.setPlaybackState(PlaybackState.Builder().setActions(PlaybackState.ACTION_PLAY or PlaybackState.ACTION_PAUSE or PlaybackState.ACTION_PLAY_PAUSE or PlaybackState.ACTION_STOP or PlaybackState.ACTION_SKIP_TO_NEXT).setState(if(playing)PlaybackState.STATE_PLAYING else PlaybackState.STATE_PAUSED,0,if(playing)1f else 0f).build())}
 private fun next(){if(fadePaused)return;val active=tracks.getOrNull(index);if(!musicPrefs(this).getBoolean("shuffle",false)){val updated=(musicPrefs(this).getString("tracks","")?:"").lines().filter{it.isNotBlank()};if(active in updated){tracks=updated;index=tracks.indexOf(active)}};loop=musicPrefs(this).getInt("loop",0);if(musicPrefs(this).getBoolean("stop_after",false)){musicPrefs(this).edit().putBoolean("stop_after",false).apply();stopSelf();return};val manual=musicPrefs(this).getString("manual_next","");musicPrefs(this).edit().remove("manual_next").apply();val chosen=tracks.indexOf(manual);if(chosen>=0&&chosen!=index){index=chosen;play();return};index++;if(index>=tracks.size){if(loop==2)index=0 else{stopSelf();return}};play()}
 private fun play(){
  player?.release();player=null
  if(tracks.isEmpty()){stopSelf();return}
  musicPrefs(this).edit().putString("current",tracks[index]).putString("next",if(loop==1)tracks[index] else tracks.getOrNull(index+1)?:if(loop==2)tracks.first() else "").putString("play_order",tracks.joinToString("\n")).apply()
  try{player=MediaPlayer().apply{setAudioAttributes(android.media.AudioAttributes.Builder().setUsage(android.media.AudioAttributes.USAGE_MEDIA).setContentType(android.media.AudioAttributes.CONTENT_TYPE_MUSIC).build());setDataSource(this@AutoMusicService,Uri.parse(tracks[index]));isLooping=false;setOnCompletionListener{loop=musicPrefs(this@AutoMusicService).getInt("loop",0);if(loop==1&&musicPrefs(this@AutoMusicService).getString("manual_next","").isNullOrEmpty()&&!musicPrefs(this@AutoMusicService).getBoolean("stop_after",false))play() else next()};setOnErrorListener{_,_,_->skipBad();true};setOnPreparedListener{failed=0;musicPrefs(this@AutoMusicService).edit().putInt("audio_session",it.audioSessionId).apply();if(!fadePaused){it.start();state(true);if(raisePending){raisePending=false;raiseFader()}}else state(false)};prepareAsync()}}catch(e:Exception){skipBad()}
 }
 private fun skipBad(){failed++;if(failed>=tracks.size){stopSelf();return};index=(index+1)%tracks.size;handler.post{play()}}
 override fun onDestroy(){raiseGeneration++;if(active===this)active=null;handler.removeCallbacksAndMessages(null);state(false);musicPrefs(this).edit().remove("current").remove("next").remove("manual_next").remove("play_order").remove("audio_session").putInt("position",0).putInt("duration",0).apply();player?.release();session?.release();super.onDestroy()}
}
@Composable internal fun AutoMusicDialog(c:Context,onClose:()->Unit){
 val p=remember{musicPrefs(c)}
 var tracks by remember{mutableStateOf((p.getString("tracks","")?:"").lines().filter{it.isNotBlank()})}
 var loop by remember{mutableStateOf(p.getInt("loop",0))}
 var shuffle by remember{mutableStateOf(p.getBoolean("shuffle",false))}
 var up by remember{mutableStateOf(p.getBoolean("up",false))};var upPath by remember{mutableStateOf(p.getString("up_path","/dca/6/fader")?:"/dca/6/fader")};var upDb by remember{mutableStateOf(p.getFloat("up_db",-15f))};var upMenu by remember{mutableStateOf(false)}
 val targets=(1..8).map{"DCA $it" to "/dca/$it/fader"}+(1..32).map{"CH $it" to String.format(java.util.Locale.US,"/ch/%02d/mix/fader",it)}+(1..16).map{"BUS $it" to String.format(java.util.Locale.US,"/bus/%02d/mix/fader",it)}+listOf("Main LR" to "/main/st/mix/fader")
 var bootMode by remember{mutableStateOf(p.getBoolean("boot_mode",false))};var bootVolume by remember{mutableStateOf(p.getInt("boot_volume",100).toFloat())}
 var timerOpen by remember{mutableStateOf(false)};var playlistOpen by remember{mutableStateOf(false)};var addOpen by remember{mutableStateOf(false)}
 var message by remember{mutableStateOf("")}
 var daily by remember{mutableStateOf(p.getBoolean("daily",false))}
 var playlistName by remember{mutableStateOf("Default")}
 var savedNames by remember{mutableStateOf<List<String>>(p.getStringSet("playlist_names",emptySet<String>())?.sorted()?:emptyList<String>())}
 val picker=rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()){uris->
  tracks=(tracks+uris.mapNotNull{u->runCatching{c.contentResolver.takePersistableUriPermission(u,Intent.FLAG_GRANT_READ_URI_PERMISSION);u.toString()}.getOrNull()}).distinct()
  p.edit().putString("tracks",tracks.joinToString("\n")).apply()
 }
 val folder=rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()){uri->
  if(uri!=null){
   runCatching{
    c.contentResolver.takePersistableUriPermission(uri,Intent.FLAG_GRANT_READ_URI_PERMISSION)
    val root=android.provider.DocumentsContract.getTreeDocumentId(uri)
    val children=android.provider.DocumentsContract.buildChildDocumentsUriUsingTree(uri,root)
    val found=mutableListOf<Pair<String,String>>()
    c.contentResolver.query(children,arrayOf(android.provider.DocumentsContract.Document.COLUMN_DOCUMENT_ID,android.provider.DocumentsContract.Document.COLUMN_DISPLAY_NAME,android.provider.DocumentsContract.Document.COLUMN_MIME_TYPE),null,null,null)?.use{cur->
     while(cur.moveToNext()&&found.size<2000){val name=cur.getString(1)?:"";val mime=cur.getString(2)?:"";if(mime.startsWith("audio/")||mime=="video/mp4"||name.substringAfterLast('.').lowercase() in listOf("mp3","wav","mp4","m4a","flac","ogg"))found.add(name to android.provider.DocumentsContract.buildDocumentUriUsingTree(uri,cur.getString(0)).toString())}
    }
    tracks=(tracks+found.sortedBy{it.first.lowercase()}.map{it.second}).distinct();p.edit().putString("tracks",tracks.joinToString("\n")).apply();message="เพิ่มจากโฟลเดอร์แล้ว: ${tracks.size} เพลง"
   }.onFailure{message="ไม่สามารถอ่านโฟลเดอร์ได้"}
  }
 }
 fun pickTime(kind:String){val now=Calendar.getInstance();TimePickerDialog(c,{_,h,m->
  if(kind=="PLAY"&&tracks.isEmpty()){message="เลือกเพลงก่อน"}else if(scheduleMusic(c,kind,h,m)){p.edit().putBoolean(if(kind=="PLAY")"play_armed" else "open_armed",true).putInt(if(kind=="PLAY")"play_hour" else "open_hour",h).putInt(if(kind=="PLAY")"play_minute" else "open_minute",m).apply();if(kind=="PLAY")p.edit().putBoolean("armed_up",up).putString("armed_up_path",upPath).putFloat("armed_up_db",upDb).apply();message=kind+" "+String.format(java.util.Locale.US,"%02d:%02d",h,m)}else message="กรุณาอนุญาต Alarms & reminders ใน Android Settings"
 },now.get(Calendar.HOUR_OF_DAY),now.get(Calendar.MINUTE),true).show()}
 var audioSession by remember{mutableStateOf(-1)};var beat by remember{mutableStateOf(0f)}
 var order by remember{mutableStateOf<List<String>>(emptyList())};var manualNext by remember{mutableStateOf("")}
 var current by remember{mutableStateOf("")};var next by remember{mutableStateOf("")};var playing by remember{mutableStateOf(false)};var pos by remember{mutableStateOf(0)};var dur by remember{mutableStateOf(0)};var stopAfter by remember{mutableStateOf(p.getBoolean("stop_after",false))}
 LaunchedEffect(Unit){while(true){audioSession=p.getInt("audio_session",-1);order=(p.getString("play_order","")?:"").lines().filter{it.isNotBlank()};manualNext=p.getString("manual_next","")?:"";current=p.getString("current","")?:"";next=p.getString("next","")?:"";playing=p.getBoolean("playing",false);pos=p.getInt("position",0);dur=p.getInt("duration",0);stopAfter=p.getBoolean("stop_after",false);delay(500)}}
 LaunchedEffect(playing,audioSession){beat=0f;if(playing&&audioSession>0&&c.checkSelfPermission(android.Manifest.permission.RECORD_AUDIO)==android.content.pm.PackageManager.PERMISSION_GRANTED){var viz:android.media.audiofx.Visualizer?=null;try{val v=android.media.audiofx.Visualizer(audioSession);viz=v;v.captureSize=android.media.audiofx.Visualizer.getCaptureSizeRange()[1];v.scalingMode=android.media.audiofx.Visualizer.SCALING_MODE_AS_PLAYED;v.enabled=true;val fft=ByteArray(v.captureSize);var avg=0f;while(true){if(v.getFft(fft)==0){val hz=v.samplingRate/1000f/fft.size;var sum=0f;var n=0;for(k in 1 until fft.size/2){if(k*hz>180)break;if(k*hz>=35){sum+=kotlin.math.hypot(fft[2*k].toFloat(),fft[2*k+1].toFloat());n++}};val bass=sum/n.coerceAtLeast(1);avg=avg*.94f+bass*.06f;beat=maxOf(beat*.78f,((bass-avg)/(avg*.7f+3)).coerceIn(0f,1f))};delay(80)}}catch(e:kotlinx.coroutines.CancellationException){throw e}catch(e:Exception){}finally{runCatching{viz?.release()};beat=0f}}}
 fun send(action:String,uri:String?=null){val i=Intent(c,AutoMusicService::class.java).setAction(action);if(uri!=null)i.putExtra("uri",uri);if(action=="PLAY"||action=="SELECT")c.startForegroundService(i) else c.startService(i)}
 fun name(u:String):String=runCatching{c.contentResolver.query(Uri.parse(u),arrayOf(android.provider.OpenableColumns.DISPLAY_NAME),null,null,null)?.use{if(it.moveToFirst())it.getString(0) else null}}.getOrNull()?:Uri.parse(u).lastPathSegment.orEmpty()
 var names by remember{mutableStateOf<Map<String,String>>(emptyMap())}
 LaunchedEffect(tracks){names=kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO){tracks.associateWith{ name(it) }}}
 Dialog(onDismissRequest=onClose,properties=DialogProperties(usePlatformDefaultWidth=false)){Surface(Modifier.fillMaxSize(),color=Color(0xFF0B111A)){Column(Modifier.padding(12.dp),verticalArrangement=Arrangement.spacedBy(8.dp)){
 Row(Modifier.fillMaxWidth(),verticalAlignment=androidx.compose.ui.Alignment.CenterVertically,horizontalArrangement=Arrangement.SpaceBetween){Column{Text("KAI SOUNDGOOD",color=Color(0xFF36D6BC),fontSize=12.sp);Text("เครื่องเล่นเพลงออฟไลน์",fontSize=20.sp)};OutlinedButton(onClick=onClose){Text("⌂  หน้าหลัก")}}
 Row(Modifier.weight(1f),horizontalArrangement=Arrangement.spacedBy(12.dp)){Column(Modifier.weight(1f).background(Color(0xFF151F2C),androidx.compose.foundation.shape.RoundedCornerShape(14.dp)).padding(14.dp).verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(8.dp)){
 Text(if(playing)"● กำลังเล่นเพลง" else if(current.isNotBlank())"Ⅱ พักเพลง" else "● พร้อมเล่น",modifier=Modifier.fillMaxWidth().background(if(playing)Color(0.04f,0.30f+beat*.45f,0.22f+beat*.25f) else Color(0xFF303746),androidx.compose.foundation.shape.RoundedCornerShape(8.dp)).padding(10.dp),color=Color.White,fontSize=17.sp)
 Text(if(current.isBlank())"ยังไม่ได้เลือกเพลง" else names[current]?:current.substringAfterLast("/"),fontSize=23.sp,maxLines=2)
 Text("เพลงถัดไป",fontSize=12.sp,color=Color.Gray)
 Text((names[manualNext.ifBlank{next}]?:manualNext.ifBlank{next}.substringAfterLast("/")).ifBlank{"—"},maxLines=2,color=Color.LightGray)
 Slider(value=pos.toFloat().coerceIn(0f,dur.coerceAtLeast(1).toFloat()),onValueChange={pos=it.toInt()},onValueChangeFinished={if(dur>0)c.startService(Intent(c,AutoMusicService::class.java).setAction("SEEK").putExtra("ms",pos))},valueRange=0f..dur.coerceAtLeast(1).toFloat())
 Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween){Text(String.format(java.util.Locale.US,"%02d:%02d",pos/60000,pos/1000%60));Text(String.format(java.util.Locale.US,"%02d:%02d",dur/60000,dur/1000%60))}
 Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(8.dp),verticalAlignment=androidx.compose.ui.Alignment.CenterVertically){
 OutlinedButton(onClick={send("PREV")},modifier=Modifier.weight(1f).height(56.dp)){Text("⏮",fontSize=26.sp)}
 Button(onClick={send(if(playing)"PAUSE" else if(current.isNotEmpty())"RESUME" else "PLAY")},modifier=Modifier.weight(2f).height(64.dp),colors=ButtonDefaults.buttonColors(containerColor=Color(0xFF167D70))){Text(if(playing)"Ⅱ  พัก" else "▶  เล่น",fontSize=20.sp,color=Color.White)}
 OutlinedButton(onClick={send("NEXT")},modifier=Modifier.weight(1f).height(56.dp)){Text("⏭",fontSize=26.sp)}
 }
 Row(verticalAlignment=androidx.compose.ui.Alignment.CenterVertically){Switch(checked=stopAfter,onCheckedChange={stopAfter=it;p.edit().putBoolean("stop_after",it).apply()});Spacer(Modifier.width(8.dp));Text("หยุดเมื่อเพลงนี้จบ")}
 Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(5.dp)){
 FilterChip(selected=shuffle,onClick={shuffle=!shuffle;p.edit().putBoolean("shuffle",shuffle).apply()},label={Text("สุ่มเพลง")})
 FilterChip(selected=loop!=0,onClick={loop=(loop+1)%3;p.edit().putInt("loop",loop).apply()},label={Text(listOf("ไม่วน","วนเพลงเดียว","วนทั้งหมด")[loop])})
 OutlinedButton(onClick={c.stopService(Intent(c,AutoMusicService::class.java))}){Text("■ หยุด")}
 }
 OutlinedButton(onClick={timerOpen=true},modifier=Modifier.fillMaxWidth()){Text(if(p.getBoolean("play_armed",false))String.format(java.util.Locale.US,"ตั้งเล่นเพลง %02d:%02d",p.getInt("play_hour",20),p.getInt("play_minute",0)) else "◷ ตั้งเวลาเล่นเพลง")}
 Text(message,fontSize=12.sp)
 }
 val rowPx=with(LocalDensity.current){48.dp.toPx()}
 val latestTracks by rememberUpdatedState(tracks)
 Column(Modifier.weight(1f).background(Color(0xFF151F2C),androidx.compose.foundation.shape.RoundedCornerShape(14.dp)).padding(10.dp)){Row(Modifier.fillMaxWidth(),verticalAlignment=androidx.compose.ui.Alignment.CenterVertically){Text("รายการเพลง · "+tracks.size,Modifier.weight(1f),fontSize=17.sp);TextButton(onClick={addOpen=true}){Text("+ เพิ่มเพลง")};TextButton(onClick={playlistOpen=true}){Text("จัดการรายการ")}};LazyColumn(Modifier.weight(1f)){itemsIndexed(if(shuffle&&order.isNotEmpty())order else tracks,key={_,u->u}){idx,u->Row(Modifier.fillMaxWidth().height(48.dp).background(if(u==current)Color(0xFF176B68) else if(u==manualNext.ifBlank{next})Color(0xFF34465A) else if(idx%2==0)Color(0xFF1C2938) else Color.Transparent,androidx.compose.foundation.shape.RoundedCornerShape(6.dp)),verticalAlignment=androidx.compose.ui.Alignment.CenterVertically){Text("☰",Modifier.padding(8.dp).pointerInput(u,shuffle){if(!shuffle){var dy=0f;detectDragGesturesAfterLongPress(onDragStart={dy=0f},onDragEnd={val list=latestTracks.toMutableList();val from=list.indexOf(u);if(from>=0){val to=(from+(dy/rowPx).toInt()).coerceIn(0,list.lastIndex);if(to!=from){list.removeAt(from);list.add(to,u);tracks=list;p.edit().putString("tracks",list.joinToString("\n")).apply()}}}){change,amount->change.consume();dy+=amount.y}}});Text((if(u==current)"▶ " else if(u==manualNext.ifBlank{next})"ถัดไป · " else "${idx+1}. ")+(names[u]?:u),Modifier.weight(1f).padding(8.dp),maxLines=1);TextButton(enabled=idx>0&&!shuffle,onClick={val list=tracks.toMutableList();java.util.Collections.swap(list,idx,idx-1);tracks=list;p.edit().putString("tracks",tracks.joinToString("\n")).apply()}){Text("↑")};TextButton(enabled=idx<tracks.lastIndex&&!shuffle,onClick={val list=tracks.toMutableList();java.util.Collections.swap(list,idx,idx+1);tracks=list;p.edit().putString("tracks",tracks.joinToString("\n")).apply()}){Text("↓")};TextButton(enabled=current.isNotBlank()&&u!=current&&u in (if(order.isNotEmpty())order else tracks),onClick={manualNext=if(manualNext==u)"" else u;p.edit().putString("manual_next",manualNext).apply()}){Text(if(manualNext==u)"✓ คิว" else "คิว")};TextButton(onClick={send("SELECT",u)}){Text("▶",fontSize=20.sp,color=Color(0xFF36D6BC))}}}}}
 }
 }}}
 if(addOpen)AlertDialog(onDismissRequest={addOpen=false},title={Text("เพิ่มเพลง")},text={Column{TextButton(onClick={addOpen=false;picker.launch(arrayOf("audio/*","video/mp4"))}){Text("ไฟล์เพลง")};TextButton(onClick={addOpen=false;folder.launch(null)}){Text("โฟลเดอร์เพลง")}}},confirmButton={TextButton(onClick={addOpen=false}){Text("ปิด")}})
 if(playlistOpen)AlertDialog(onDismissRequest={playlistOpen=false},title={Text("จัดการรายการเพลง")},text={Column(Modifier.verticalScroll(rememberScrollState())){OutlinedTextField(value=playlistName,onValueChange={playlistName=it.take(60)},label={Text("ชื่อรายการเพลง")},singleLine=true);TextButton(enabled=tracks.isNotEmpty()&&playlistName.isNotBlank(),onClick={val n=playlistName.trim();savedNames=(savedNames+n).distinct().sorted();p.edit().putStringSet("playlist_names",savedNames.toSet()).putString("playlist:"+n,tracks.joinToString("\n")).apply();message="บันทึกแล้ว: "+n}){Text("บันทึก")};savedNames.forEach{n->TextButton(onClick={c.stopService(Intent(c,AutoMusicService::class.java));tracks=(p.getString("playlist:"+n,"")?:"").lines().filter{it.isNotBlank()}.distinct();playlistName=n;p.edit().putString("tracks",tracks.joinToString("\n")).apply();playlistOpen=false}){Text("โหลด · "+n)}}}},confirmButton={TextButton(onClick={playlistOpen=false}){Text("ปิด")}})
 if(timerOpen)AlertDialog(onDismissRequest={timerOpen=false},title={Text("ตั้งเวลาเล่นเพลง")},text={Column(Modifier.verticalScroll(rememberScrollState())){Row{Checkbox(checked=bootMode,onCheckedChange={bootMode=it;p.edit().putBoolean("boot_mode",it).apply()});Text("Auto Boot Mode")};if(bootMode){Text("ระดับเสียงเครื่องเมื่อเริ่มเพลง: "+bootVolume.toInt()+"%");Slider(value=bootVolume,onValueChange={bootVolume=it;p.edit().putInt("boot_volume",it.toInt()).apply()},valueRange=0f..100f,steps=19);Text(p.getString("boot_result","รอเปิดเครื่องใหม่")?:"");Text("เปิดหน้าแอปหลัง Boot หาก Android อนุญาต")};Row{Checkbox(checked=up,onCheckedChange={up=it;p.edit().putBoolean("up",it).apply()});Text("เพิ่มระดับเฟดเดอร์ M32 อัตโนมัติ")};if(up){Box{TextButton(onClick={upMenu=true}){Text(targets.firstOrNull{it.second==upPath}?.first?:"DCA 6")};DropdownMenu(expanded=upMenu,onDismissRequest={upMenu=false}){targets.forEach{(label,path)->DropdownMenuItem(text={Text(label)},onClick={upPath=path;p.edit().putString("up_path",path).apply();upMenu=false})}}};Text("ระดับเป้าหมาย: "+upDb.toInt()+" dB");Slider(value=upDb,onValueChange={upDb=it.toInt().toFloat();p.edit().putFloat("up_db",upDb).apply()},valueRange=-60f..0f,steps=59);Text("เพิ่มเสียงใน 5 วินาที · ตั้งเวลาใหม่เพื่อยืนยันค่า")};Row{Checkbox(checked=daily,onCheckedChange={daily=it;p.edit().putBoolean("daily",it).apply()});Text("เล่นซ้ำทุกวัน")};TextButton(onClick={timerOpen=false;pickTime("PLAY")}){Text("ตั้งเวลาเล่นเพลง")};TextButton(onClick={timerOpen=false;pickTime("OPEN")}){Text("ตั้งเวลาแจ้งเตือนเปิดแอป")};TextButton(onClick={val a=c.getSystemService(AlarmManager::class.java);listOf("PLAY","OPEN").forEach{a.cancel(musicAlarm(c,it))};p.edit().putBoolean("play_armed",false).putBoolean("open_armed",false).apply();message="ยกเลิกเวลาแล้ว";timerOpen=false}){Text("ยกเลิกเวลา")}}},confirmButton={TextButton(onClick={timerOpen=false}){Text("ปิด")}})

}
