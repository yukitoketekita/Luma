package io.github.yukitoketekita.luma

import android.app.*
import android.content.*
import android.content.pm.ServiceInfo
import android.os.*
import android.provider.Settings
import android.util.Log

internal const val CHANNEL="floating_controls"
internal const val NOTICE=801
internal const val RESIDENT="keep.resident"
internal const val BOOT="keep.boot"
internal const val HIDE="keep.hide"

internal fun Context.accessGranted():Boolean {
    val target=ComponentName(this,Light::class.java)
    return Settings.Secure.getString(contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES)
        .orEmpty().split(':').any { ComponentName.unflattenFromString(it)==target }
}

internal fun Context.noticeAllowed():Boolean {
    val manager=getSystemService(NotificationManager::class.java)
    return manager.areNotificationsEnabled() &&
        manager.getNotificationChannel(CHANNEL)?.importance!=NotificationManager.IMPORTANCE_NONE
}

internal fun Context.syncResident() {
    val intent=Intent(this,Resident::class.java)
    if(!prefs.getBoolean(RESIDENT,false) || !accessGranted()) {
        stopService(intent)
        return
    }
    if(Resident.running) {
        Resident.update()
        return
    }
    try {
        startForegroundService(intent)
    } catch (e:RuntimeException) {
        Log.w("Luma","Foreground start declined by system",e)
        Resident.failed=true
    }
}

class Restore:BroadcastReceiver() {
    override fun onReceive(context:Context,intent:Intent) {
        if(restoreRequested(intent.action==Intent.ACTION_BOOT_COMPLETED,
                intent.action==Intent.ACTION_MY_PACKAGE_REPLACED,
                context.prefs.getBoolean(RESIDENT,false),context.prefs.getBoolean(BOOT,true))) {
            context.syncResident()
        }
    }
}

class Resident:Service(), SharedPreferences.OnSharedPreferenceChangeListener {
    companion object {
        private var current:Resident?=null
        val running get()=current!=null
        var failed=false
        var changed:(()->Unit)?=null
        fun update() { current?.publish() }
    }
    override fun onBind(intent:Intent?)=null
    private fun notification():Notification {
        val manager=getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(NotificationChannel(CHANNEL,
            t("悬浮键控制","Floating controls","フローティング操作"),NotificationManager.IMPORTANCE_LOW).apply {
            setShowBadge(false);enableVibration(false);setSound(null,null)
        })
        val flags=PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        val settings=PendingIntent.getActivity(this,0,Intent(this,MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP),flags)
        fun action(id:Int,name:String,command:String):Notification.Action {
            val intent=Intent(this,Resident::class.java).setAction(command)
            return Notification.Action.Builder(null,name,PendingIntent.getService(this,id,intent,flags)).build()
        }
        val visible=prefs.getBoolean("enabled",true)
        val state=when {
            !Light.connected -> t("等待无障碍服务连接","Waiting for accessibility","ユーザー補助の接続待ち")
            !visible -> t("悬浮键已暂停","Button paused","一時停止中")
            !Light.attached -> t("悬浮键未显示，点击检查","Button unavailable. Tap to check","表示できません。タップして確認")
            else -> t("悬浮键运行中","Floating button active","動作中")
        }
        return Notification.Builder(this,CHANNEL)
            .setSmallIcon(R.drawable.status_snow)
            .setContentTitle(applicationInfo.loadLabel(packageManager))
            .setContentText(state).setContentIntent(settings).setOnlyAlertOnce(true)
            .setShowWhen(false).setOngoing(true).setCategory(Notification.CATEGORY_SERVICE)
            .apply {
                if(Build.VERSION.SDK_INT>=31) setForegroundServiceBehavior(Notification.FOREGROUND_SERVICE_IMMEDIATE)
                if(Light.connected) addAction(if(visible) action(1,t("暂停","Pause","一時停止"),"pause")
                    else action(2,t("恢复","Resume","再開"),"resume"))
                addAction(action(3,t("停止常驻","Stop service","常駐を停止"),"stop"))
            }.build()
    }
    private var lastState:Triple<Boolean,Boolean,Boolean>?=null
    private fun state()=Triple(Light.connected,Light.attached,prefs.getBoolean("enabled",true))
    private val accessObserver=object:android.database.ContentObserver(Handler(Looper.getMainLooper())) {
        override fun onChange(selfChange:Boolean) {
            if(!accessGranted()) stopSelf()
        }
    }
    private fun publish() {
        if(current!==this) return
        val now=state()
        if(now==lastState) return
        try {
            getSystemService(NotificationManager::class.java).notify(NOTICE,notification())
            lastState=now
        } catch(e:RuntimeException) {
            // Keep the existing foreground notification. Retry on the next state update.
            Log.w("Luma","Cannot refresh foreground controls",e)
        }
        changed?.invoke()
    }
    override fun onCreate() {
        super.onCreate()
        try {
            val note=notification()
            if(Build.VERSION.SDK_INT>=34)
                startForeground(NOTICE,note,ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
            else startForeground(NOTICE,note)
            contentResolver.registerContentObserver(
                Settings.Secure.getUriFor(Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES),false,accessObserver)
            lastState=state()
            current=this
            failed=false
            prefs.registerOnSharedPreferenceChangeListener(this)
            changed?.invoke()
        } catch(e:RuntimeException) {
            failed=true
            Log.w("Luma","Cannot start foreground controls",e)
            changed?.invoke()
            stopSelf()
        }
    }
    override fun onStartCommand(intent:Intent?,flags:Int,startId:Int):Int {
        if(current!==this || !prefs.getBoolean(RESIDENT,false) || !accessGranted() || intent?.action=="stop") {
            if(intent?.action=="stop") prefs.edit().putBoolean(RESIDENT,false).apply()
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
            return START_NOT_STICKY
        }
        when(intent?.action) {
            "pause" -> prefs.edit().putBoolean("enabled",false).apply()
            "resume" -> prefs.edit().putBoolean("enabled",true).apply()
        }
        publish()
        return START_STICKY
    }
    override fun onSharedPreferenceChanged(p:SharedPreferences?,key:String?) {
        if(key=="enabled") publish()
    }
    override fun onDestroy() {
        contentResolver.unregisterContentObserver(accessObserver)
        prefs.unregisterOnSharedPreferenceChangeListener(this)
        if(current===this) current=null
        stopForeground(STOP_FOREGROUND_REMOVE)
        changed?.invoke()
        super.onDestroy()
    }
}
