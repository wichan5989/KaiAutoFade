package com.kaisoundgood.autofade
import android.app.*
import android.content.*
import android.os.Build

object TimerAlarm {
 private fun pending(c:Context)=PendingIntent.getBroadcast(c,81,Intent(c,TimerReceiver::class.java),PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
 fun schedule(c:Context,target:Long):Boolean {
  val a=c.getSystemService(AlarmManager::class.java)
  if(Build.VERSION.SDK_INT>=31 && !a.canScheduleExactAlarms()) return false
  return runCatching { a.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP,(target-6000).coerceAtLeast(System.currentTimeMillis()),pending(c));true }.getOrDefault(false)
 }
 fun cancel(c:Context){c.getSystemService(AlarmManager::class.java).cancel(pending(c))}
}
class TimerReceiver:BroadcastReceiver(){
 override fun onReceive(c:Context,i:Intent){
  val p=c.getSharedPreferences("fade_settings",Context.MODE_PRIVATE)
  val t=p.getLong("active_target",0)
  if(t<=0 || p.getString("active_status","")!="ARMED")return
  if(i.action==Intent.ACTION_BOOT_COMPLETED){
   if(t<=System.currentTimeMillis() || p.getBoolean("active_test",false)){p.edit().putLong("active_target",0).putString("active_status","TIMER INTERRUPTED").apply();return}
   if(!TimerAlarm.schedule(c,t))p.edit().putLong("active_target",0).putString("active_status","EXACT ALARM REQUIRED").apply()
   return
  }
  if(t-System.currentTimeMillis()>7000)return
  runCatching { c.startForegroundService(Intent(c,FadeService::class.java).setAction("WAKE")) }.onFailure { p.edit().putLong("active_target",0).putString("active_status","TIMER INTERRUPTED").apply() }
 }
}
