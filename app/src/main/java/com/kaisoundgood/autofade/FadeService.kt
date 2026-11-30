package com.kaisoundgood.autofade
import android.app.*
import android.content.*
import android.os.*
import android.media.AudioManager
import android.app.admin.DevicePolicyManager
import java.util.Calendar

class FadeService : Service() {
 private val handler=Handler(Looper.getMainLooper())
 private val prefs by lazy { getSharedPreferences("fade_settings",MODE_PRIVATE) }
 private val audio by lazy { getSystemService(AudioManager::class.java) }
 private var original:Int?=null
 private var begin=0L
 private var wake:PowerManager.WakeLock?=null
 private var target=0L
 private var test=false
 private var repeat=false
 private var lock=false
 private var mixerJob:Thread?=null
 @Volatile private var mixerCancelled=false
 private var mixerResult=""
 private var mixerEnabled=false
 private var mixerShutdown=false
 private var mixerPath="/dca/5/fader"
 override fun onBind(intent:Intent?)=null
 override fun onStartCommand(intent:Intent?,flags:Int,startId:Int):Int {
  if(intent?.action=="WAKE" && prefs.getLong("active_target",0L)<=0){stopSelf();return START_NOT_STICKY}
  if(intent?.action=="WAKE" && (original!=null || target>0L && prefs.getString("active_status","") in listOf("FADING","M32_SEQUENCE")))return START_STICKY
  if(intent?.action=="CANCEL"){cancel();return START_NOT_STICKY}
  if(intent?.action=="OVERTIME"){
   val old=prefs.getLong("active_target",0L)
   val minutes=intent.getIntExtra("minutes",0)
   if(minutes in listOf(5,10,15,30)&&old-System.currentTimeMillis()>15000L&&prefs.getString("active_status","")=="ARMED"&&original==null&&mixerJob?.isAlive!=true){
    val next=old+minutes*60000L
    KaiDailyReport.add(this,"OVERTIME","+$minutes min")
    if(!prefs.contains("daily_base_target"))prefs.edit().putLong("daily_base_target",old).commit()
    TimerAlarm.cancel(this)
    prefs.edit().putLong("active_target",next).commit()
    return onStartCommand(Intent(this,FadeService::class.java).setAction("WAKE"),flags,startId)
   }
   if(target<=0L)stopSelf()
   return START_NOT_STICKY
  }

  if(intent==null || intent.action=="WAKE"){
   val savedTarget=prefs.getLong("active_target",0L)
   val savedStatus=prefs.getString("active_status","")
   if(savedStatus in listOf("FADING","M32_SEQUENCE") || savedTarget<=0L || savedTarget<System.currentTimeMillis()-7000L){
    TimerAlarm.cancel(this);target=0L
    val reason=if(savedStatus in listOf("FADING","M32_SEQUENCE"))"FADE INTERRUPTED — manual check required" else "TIMER INTERRUPTED"
    prefs.edit().putString("last_result",reason).putLong("last_run",System.currentTimeMillis()).putInt("fade_progress",0).remove("fade_stage").commit()
    KaiDailyReport.add(this,"INTERRUPTED",reason);save(reason);stopSelf();return START_NOT_STICKY
   }
  }
  if(mixerJob?.isAlive==true)return START_STICKY
  mixerCancelled=false;mixerResult=""
  handler.removeCallbacksAndMessages(null)
  val request=intent?.takeUnless { it.action=="WAKE" }
  if(request!=null)prefs.edit().remove("daily_base_target").apply()
  target=request?.getLongExtra("target",0) ?: prefs.getLong("active_target",0L)
  test=request?.getBooleanExtra("test",false) ?: prefs.getBoolean("active_test",false)
  repeat=request?.getBooleanExtra("repeat",false) ?: prefs.getBoolean("active_repeat",false)
  lock=request?.getBooleanExtra("lock",false) ?: prefs.getBoolean("active_lock",false)
  mixerEnabled=if(request!=null) prefs.getBoolean("m32_fade",true) else prefs.getBoolean("active_m32_fade",false)
  mixerShutdown=if(request!=null) prefs.getBoolean("m32_shutdown",true) else prefs.getBoolean("active_m32_shutdown",false)
  mixerPath=(prefs.getString(if(request!=null) "m32_fader" else "active_m32_fader","/dca/5/fader") ?: "/dca/5/fader")
  prefs.edit().putBoolean("active_m32_fade",mixerEnabled).putBoolean("active_m32_shutdown",mixerShutdown).putString("active_m32_fader",mixerPath).apply()
  wake?.let { if(it.isHeld) it.release() }
  prefs.edit().putBoolean("active_test",test).putBoolean("active_repeat",repeat).putBoolean("active_lock",lock).apply()
  val nm=getSystemService(NotificationManager::class.java)
  nm.createNotificationChannel(NotificationChannel("timer","Kai Auto Fade timer",NotificationManager.IMPORTANCE_LOW))
  val open=PendingIntent.getActivity(this,1,Intent(this,MainActivity::class.java),PendingIntent.FLAG_IMMUTABLE)
  val stop=PendingIntent.getService(this,2,Intent(this,FadeService::class.java).setAction("CANCEL"),PendingIntent.FLAG_IMMUTABLE)
  startForeground(41,Notification.Builder(this,"timer").setSmallIcon(android.R.drawable.ic_media_pause).setContentTitle("Kai Auto Fade").setContentText("Timer armed • "+java.text.SimpleDateFormat("HH:mm",java.util.Locale.US).format(java.util.Date(target))).setWhen(target).setUsesChronometer(true).setChronometerCountDown(true).setContentIntent(open).addAction(Notification.Action.Builder(android.graphics.drawable.Icon.createWithResource(this,android.R.drawable.ic_menu_close_clear_cancel),"Cancel",stop).build()).setOngoing(true).build())
  save("ARMED")
  waitForTarget()
  return START_STICKY
 }
 private fun waitForTarget(){
  if(target-System.currentTimeMillis()>7000 && TimerAlarm.schedule(this,target)){stopSelf();return}
  wake=getSystemService(PowerManager::class.java).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK,"KaiAutoFade:timer").apply { acquire(if(target-System.currentTimeMillis()>7000)26*60*60*1000L else 30000L) }
  handler.post(tick)
 }
 private fun progress(stage:String,p:Float){prefs.edit().putString("fade_stage",stage).putInt("fade_progress",(p.coerceIn(0f,1f)*100).toInt()).apply()}
 private fun save(status:String){prefs.edit().putLong("active_target",target).putString("active_status",status).commit()}
 private val tick=object:Runnable{
  override fun run(){
   if(target<=0){cancel();return}
   if(target-System.currentTimeMillis()>6000){handler.postDelayed(this,500);return}
   if(original==null){original=audio.getStreamVolume(AudioManager.STREAM_MUSIC);begin=SystemClock.elapsedRealtime();progress("MUSIC",0f);save("FADING")}
   val p=((SystemClock.elapsedRealtime()-begin)/6000.0).coerceIn(0.0,1.0)
   progress("MUSIC",p.toFloat())
   runCatching { audio.setStreamVolume(AudioManager.STREAM_MUSIC,(original!!*(1-p*p*(3-2*p))).toInt(),0) }
   if(p<1){handler.postDelayed(this,50);return}
   runCatching { audio.dispatchMediaKeyEvent(android.view.KeyEvent(android.view.KeyEvent.ACTION_DOWN,android.view.KeyEvent.KEYCODE_MEDIA_PAUSE)); audio.dispatchMediaKeyEvent(android.view.KeyEvent(android.view.KeyEvent.ACTION_UP,android.view.KeyEvent.KEYCODE_MEDIA_PAUSE)) }
   AutoMusicService.pauseForFade()
   original=null
   handler.postDelayed({ startMixerSequence() },1000)
  }
 }
 private fun scheduledBandNow():String?{
  val cal=Calendar.getInstance()
  val minute=cal.get(Calendar.HOUR_OF_DAY)*60+cal.get(Calendar.MINUTE)
  if(minute<720)cal.add(Calendar.DAY_OF_YEAR,-1)
  val day=listOf("อา","จ","อ","พ","พฤ","ศ","ส")[cal.get(Calendar.DAY_OF_WEEK)-1]
  val key=java.text.SimpleDateFormat("yyyy-MM-dd",java.util.Locale.US).format(cal.time)
  val weekly=(prefs.getString("band_schedule",DEFAULT_BANDS)?:DEFAULT_BANDS).let{if(it.trim()==PREVIOUS_DEFAULT_BANDS.trim())DEFAULT_BANDS else it}
  val raw=if(prefs.getString("override_date","")==key)day+"\n"+(prefs.getString("override_text","")?:"") else weekly
  val now=if(minute<720)minute+1440 else minute
  return bandSlots(raw,day).firstOrNull{now>=it.start&&now<it.end}?.name
 }
 private fun startMixerSequence(){
  if(target<=0)return
  if(test || !mixerEnabled){finishFade();return}
  scheduledBandNow()?.let{mixerResult="M32 skipped: scheduled band active ($it)";finishFade();return}
  if(!AutoMusicService.pauseForFade()){mixerResult="M32 skipped: local playback pause failed";finishFade();return}
  if(audio.getStreamVolume(AudioManager.STREAM_MUSIC)!=0){mixerResult="M32 skipped: audio not stopped";finishFade();return}
  progress("FADER",0f)
  save("M32_SEQUENCE")
  val jobTarget=target
  mixerJob=Thread {
   val result=try {
    java.net.DatagramSocket().use { socket ->
     socket.connect(java.net.InetAddress.getByName("192.168.0.100"),10023);socket.soTimeout=700
     fun str(v:String):ByteArray {val b=(v+"\u0000").toByteArray();return b+ByteArray((4-b.size%4)%4)}
     fun send(path:String,tag:String="",value:ByteArray=ByteArray(0)){
      check(!mixerCancelled && !Thread.currentThread().isInterrupted)
      val bytes=str(path)+(if(tag.isEmpty()) ByteArray(0) else str(tag)+value)
      socket.send(java.net.DatagramPacket(bytes,bytes.size))
     }
     fun read(path:String,tag:String):java.nio.ByteBuffer{
      send(path)
      val p=java.net.DatagramPacket(ByteArray(1024),1024);socket.receive(p)
      val b=java.nio.ByteBuffer.wrap(p.data,0,p.length)
      fun field():String{val start=b.position();while(b.hasRemaining()&&b.get()!=0.toByte()){};val end=b.position()-1;b.position((b.position()+3) and -4);return String(p.data,start,end-start)}
      require(field()==path && field()==tag);return b
     }
     val path=mixerPath
     require(path.matches(Regex("""/(dca/[1-8]/fader|ch/(0[1-9]|[12][0-9]|3[0-2])/mix/fader|bus/(0[1-9]|1[0-6])/mix/fader|main/st/mix/fader)"""))){"Invalid fader target"}
     val start=read(path,",f").float;require(start in 0f..1f)
     val t=SystemClock.elapsedRealtime()
     while(true){
      val p=((SystemClock.elapsedRealtime()-t)/5000f).coerceIn(0f,1f)
      progress("FADER",p)
      send(path,",f",java.nio.ByteBuffer.allocate(4).putFloat(start*(1-p)).array())
      if(p>=1f)break
      Thread.sleep(50)
     }
     require(read(path,",f").float in 0f..0.001f)
     progress("VERIFY",1f)
     repeat(5){Thread.sleep(1000);require(read(path,",f").float in 0f..0.001f){"Fader moved or invalid readback"};require(scheduledBandNow()==null){"Scheduled band active"};require(audio.getStreamVolume(AudioManager.STREAM_MUSIC)==0){"Music volume restored"}}
     if(mixerShutdown){
      progress("SHUTDOWN",1f)
      val before=read("/-stat/lock",",i").int
      require(before==0){"M32 lock state $before"}
      require(scheduledBandNow()==null){"Scheduled band active"}
      require(read(path,",f").float in 0f..0.001f){"Fader moved"}
      require(audio.getStreamVolume(AudioManager.STREAM_MUSIC)==0){"Music volume restored"}
      send("/-stat/lock",",i",java.nio.ByteBuffer.allocate(4).putInt(2).array())
      Thread.sleep(500)
      val after=runCatching{read("/-stat/lock",",i").int}.getOrNull()
      if(after==2)"$path faded / shutdown state: 2" else "$path faded / SHUTDOWN UNCONFIRMED: "+(after?.toString() ?: "no reply")
     }else "$path faded / shutdown disabled"
    }
   } catch(e:Exception){"M32 aborted: "+(e.message?:"connection or verification failed")}
   handler.post { if(!mixerCancelled && target==jobTarget){mixerResult=result;finishFade()} }
  }.apply{start()}
 }
 private fun finishFade(){
   if(target<=0)return
   var result=if(audio.isMusicActive) "AUDIO ACTIVE / PAUSE UNCONFIRMED" else "NO ACTIVE AUDIO / PAUSE UNCONFIRMED"
   if(mixerResult.isNotEmpty())result+=" / "+mixerResult
   if(lock&&!test) { val admin=getSystemService(DevicePolicyManager::class.java); result=if(admin.isAdminActive(ComponentName(this@FadeService,FadeAdmin::class.java)) && runCatching { admin.lockNow() }.isSuccess) result+" / LOCK REQUESTED" else result+" / LOCK FAILED" }
   KaiDailyReport.add(this,if(test)"TEST" else "TIMER RESULT",result)
   prefs.edit().putString("last_result",result).putLong("last_run",System.currentTimeMillis()).apply()
   if(repeat&&!test){
    target=Calendar.getInstance().apply { timeInMillis=prefs.getLong("daily_base_target",target);add(Calendar.DAY_OF_YEAR,1);while(timeInMillis<=System.currentTimeMillis())add(Calendar.DAY_OF_YEAR,1) }.timeInMillis
    prefs.edit().remove("daily_base_target").apply()
    wake?.let { if(it.isHeld)it.release() }
    save("ARMED");waitForTarget()
   }else{target=0;save(result);stopSelf()}
 }
 private fun cancel(){KaiDailyReport.add(this,"CANCEL","Timer cancelled");prefs.edit().remove("daily_base_target").apply();mixerCancelled=true;mixerJob?.interrupt();TimerAlarm.cancel(this);handler.removeCallbacksAndMessages(null);original?.let { runCatching { audio.setStreamVolume(AudioManager.STREAM_MUSIC,it,0) } };original=null;target=0;save("CANCELLED");stopSelf()}
 override fun onDestroy(){mixerCancelled=true;mixerJob?.interrupt();handler.removeCallbacksAndMessages(null); original?.let { runCatching { audio.setStreamVolume(AudioManager.STREAM_MUSIC,it,0) } };wake?.let{if(it.isHeld)it.release()};super.onDestroy()}
}
