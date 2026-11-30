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
  if(kind=="PLAY"&&p.getBoolean("play_armed",false)){
   val daily=p.getBoolean("daily",false)
   p.edit().putBoolean("play_armed",daily).apply()
   if(daily&&!scheduleMusic(c,"PLAY",p.getInt("play_hour",20),p.getInt("play_minute",0)))p.edit().putBoolean("play_armed",false).apply()
   runCatching{c.startForegroundService(Intent(c,AutoMusicService::class.java).setAction("PLAY"))}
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
 private var player:MediaPlayer?=null
 private var session:MediaSession?=null
 private var tracks=emptyList<String>()
 private var index=0
 private var loop=0
 override fun onBind(i:Intent?):IBinder?=null
 override fun onStartCommand(i:Intent?,flags:Int,id:Int):Int{
  if(i?.action=="STOP"){stopSelf();return START_NOT_STICKY}
  val nm=getSystemService(NotificationManager::class.java)
  nm.createNotificationChannel(NotificationChannel("auto_music","Auto Music",NotificationManager.IMPORTANCE_LOW))
  val stop=PendingIntent.getService(this,84,Intent(this,AutoMusicService::class.java).setAction("STOP"),PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
  startForeground(84,Notification.Builder(this,"auto_music").setSmallIcon(android.R.drawable.ic_media_play).setContentTitle("Kai Soundgood · Auto Music").addAction(Notification.Action.Builder(null,"Stop",stop).build()).build())
  val p=musicPrefs(this)
  tracks=(p.getString("tracks","")?:"").lines().filter{it.isNotBlank()}.let{if(p.getBoolean("shuffle",false))it.shuffled() else it}
  loop=p.getInt("loop",0);index=0
  session?.release()
  session=MediaSession(this,"KaiAutoMusic").apply{setCallback(object:MediaSession.Callback(){override fun onPause(){player?.pause();state(false)};override fun onPlay(){player?.start();state(true)};override fun onStop(){stopSelf()};override fun onSkipToNext(){next()}});isActive=true}
  play()
  return START_NOT_STICKY
 }
 private fun state(playing:Boolean){session?.setPlaybackState(PlaybackState.Builder().setActions(PlaybackState.ACTION_PLAY or PlaybackState.ACTION_PAUSE or PlaybackState.ACTION_PLAY_PAUSE or PlaybackState.ACTION_STOP or PlaybackState.ACTION_SKIP_TO_NEXT).setState(if(playing)PlaybackState.STATE_PLAYING else PlaybackState.STATE_PAUSED,0,if(playing)1f else 0f).build())}
 private fun next(){index++;if(index>=tracks.size){if(loop==2)index=0 else{stopSelf();return}};play()}
 private fun play(){
  player?.release();player=null
  if(tracks.isEmpty()){stopSelf();return}
  try{player=MediaPlayer().apply{setAudioAttributes(android.media.AudioAttributes.Builder().setUsage(android.media.AudioAttributes.USAGE_MEDIA).setContentType(android.media.AudioAttributes.CONTENT_TYPE_MUSIC).build());setDataSource(this@AutoMusicService,Uri.parse(tracks[index]));isLooping=loop==1;setOnCompletionListener{next()};setOnErrorListener{_,_,_->stopSelf();true};setOnPreparedListener{it.start();state(true)};prepareAsync()}}catch(e:Exception){stopSelf()}
 }
 override fun onDestroy(){player?.release();session?.release();super.onDestroy()}
}
@Composable internal fun AutoMusicDialog(c:Context,onClose:()->Unit){
 val p=remember{musicPrefs(c)}
 var tracks by remember{mutableStateOf((p.getString("tracks","")?:"").lines().filter{it.isNotBlank()})}
 var loop by remember{mutableStateOf(p.getInt("loop",0))}
 var shuffle by remember{mutableStateOf(p.getBoolean("shuffle",false))}
 var message by remember{mutableStateOf("")}
 var daily by remember{mutableStateOf(p.getBoolean("daily",false))}
 var playlistName by remember{mutableStateOf("Default")}
 var savedNames by remember{mutableStateOf(p.getStringSet("playlist_names",emptySet())?.sorted()?:emptyList())}
 val picker=rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()){uris->
  tracks=uris.mapNotNull{u->runCatching{c.contentResolver.takePersistableUriPermission(u,Intent.FLAG_GRANT_READ_URI_PERMISSION);u.toString()}.getOrNull()}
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
    tracks=found.sortedBy{it.first.lowercase()}.map{it.second};p.edit().putString("tracks",tracks.joinToString("\n")).apply();message="Folder: ${tracks.size} tracks"
   }.onFailure{message="Cannot read folder"}
  }
 }
 fun pickTime(kind:String){val now=Calendar.getInstance();TimePickerDialog(c,{_,h,m->
  if(kind=="PLAY"&&tracks.isEmpty()){message="เลือกเพลงก่อน"}else if(scheduleMusic(c,kind,h,m)){p.edit().putBoolean(if(kind=="PLAY")"play_armed" else "open_armed",true).putInt(if(kind=="PLAY")"play_hour" else "open_hour",h).putInt(if(kind=="PLAY")"play_minute" else "open_minute",m).apply();message=kind+" "+String.format(java.util.Locale.US,"%02d:%02d",h,m)}else message="กรุณาอนุญาต Alarms & reminders ใน Android Settings"
 },now.get(Calendar.HOUR_OF_DAY),now.get(Calendar.MINUTE),true).show()}
 AlertDialog(onDismissRequest=onClose,title={Text("Auto Music")},text={Column(Modifier.verticalScroll(rememberScrollState())){
  TextButton(onClick={picker.launch(arrayOf("audio/*","video/mp4"))}){Text("เลือกไฟล์เพลง · ${tracks.size}")}
  TextButton(onClick={folder.launch(null)}){Text("เลือกโฟลเดอร์เพลง")}
  OutlinedTextField(value=playlistName,onValueChange={playlistName=it.take(60)},label={Text("Playlist name")},singleLine=true)
  TextButton(enabled=tracks.isNotEmpty()&&playlistName.isNotBlank(),onClick={val name=playlistName.trim();savedNames=(savedNames+name).distinct().sorted();p.edit().putStringSet("playlist_names",savedNames.toSet()).putString("playlist:"+name,tracks.joinToString("\n")).apply();message="Saved: "+name}){Text("บันทึก Playlist")}
  savedNames.forEach{name->TextButton(onClick={tracks=(p.getString("playlist:"+name,"")?:"").lines().filter{it.isNotBlank()};playlistName=name;p.edit().putString("tracks",tracks.joinToString("\n")).apply();message="Loaded: "+name}){Text("Load · "+name)}}
  Row{listOf("ไม่วน","วนเพลงเดียว","วนทั้งหมด").forEachIndexed{i,label->TextButton(onClick={loop=i;p.edit().putInt("loop",i).apply()}){Text(if(loop==i)"● $label" else label)}}}
  Row{Checkbox(checked=shuffle,onCheckedChange={shuffle=it;p.edit().putBoolean("shuffle",it).apply()});Text("สุ่มเพลง")}
  Row{TextButton(enabled=tracks.isNotEmpty(),onClick={c.startForegroundService(Intent(c,AutoMusicService::class.java).setAction("PLAY"))}){Text("PLAY")};TextButton(onClick={c.stopService(Intent(c,AutoMusicService::class.java))}){Text("STOP")}}
  Row{Checkbox(checked=daily,onCheckedChange={daily=it;p.edit().putBoolean("daily",it).apply()});Text("เล่นซ้ำทุกวัน")}
  TextButton(onClick={pickTime("PLAY")}){Text("ตั้งเวลาเล่นเพลง")}
  TextButton(onClick={pickTime("OPEN")}){Text("ตั้งเวลาแจ้งเตือนเปิดแอป")}
  TextButton(onClick={val a=c.getSystemService(AlarmManager::class.java);listOf("PLAY","OPEN").forEach{a.cancel(musicAlarm(c,it))};p.edit().putBoolean("play_armed",false).putBoolean("open_armed",false).apply();message="ยกเลิกเวลาแล้ว"}){Text("ยกเลิกเวลา")}
  Text(message)
 }},confirmButton={TextButton(onClick=onClose){Text("Close")}})
}
