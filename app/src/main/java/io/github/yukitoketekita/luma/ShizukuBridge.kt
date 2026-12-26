package io.github.yukitoketekita.luma

import android.content.*
import android.content.pm.PackageManager
import android.os.*
import rikka.shizuku.Shizuku
import java.util.concurrent.TimeUnit

private const val APP="io.github.yukitoketekita.luma.stable"
private const val TOKEN="$APP.BackgroundCheck"
private const val CHECK=1
private const val ALLOW=2
private const val DESTROY=16777115
private const val REQUEST=909

// Instantiated only by Shizuku. No client-supplied command, package or arguments.
class BackgroundCheck:Binder() {
    private fun execute(vararg args:String):String {
        val p=ProcessBuilder(listOf("/system/bin/cmd")+args).redirectErrorStream(true).start()
        try {
            check(p.waitFor(3,TimeUnit.SECONDS) && p.exitValue()==0)
            return p.inputStream.bufferedReader().use {it.readText()}.trim()
        } finally {
            if(p.isAlive) p.destroyForcibly()
        }
    }
    override fun onTransact(code:Int,data:Parcel,reply:Parcel?,flags:Int):Boolean {
        if(code==DESTROY) {
            reply?.writeNoException()
            kotlin.system.exitProcess(0)
        }
        if(code!=CHECK && code!=ALLOW || reply==null) return super.onTransact(code,data,reply,flags)
        data.enforceInterface(TOKEN)
        val caller=Binder.getCallingUid()
        val user=(caller/100000).toString()
        fun inspect()=parseBackground(execute("appops","get","--user",user,APP,"RUN_ANY_IN_BACKGROUND"))
        val before=runCatching {inspect()}.getOrDefault(BackgroundMode.UNKNOWN)
        val attempted=code==ALLOW && before in setOf(BackgroundMode.LIMITED,BackgroundMode.UID_LIMITED)
        val accepted=attempted && runCatching {
            if(before==BackgroundMode.UID_LIMITED) {
                val owners=execute("package","list","packages","--user",user,"--uid",caller.toString())
                check(owners.lines().map { it.trim().substringBefore(' ') }==listOf("package:$APP"))
                execute("appops","set","--user",user,"--uid",APP,"RUN_ANY_IN_BACKGROUND","allow")
            } else execute("appops","set","--user",user,APP,"RUN_ANY_IN_BACKGROUND","allow")
        }.isSuccess
        val after=if(attempted) runCatching {inspect()}.getOrDefault(BackgroundMode.UNKNOWN) else before
        val bucket=runCatching {execute("activity","get-standby-bucket","--user",user,APP).toInt()}.getOrDefault(-1)
        reply.writeNoException()
        reply.writeString(after.name)
        reply.writeInt(bucket)
        reply.writeInt(if(accepted && after==BackgroundMode.ALLOWED) 1 else 0)
        return true
    }
}

data class BackgroundReport(val mode:BackgroundMode,val bucket:Int,val verified:Boolean)
enum class BridgeState { OFFLINE, OLD, PERMISSION, READY }

class ShizukuBridge(private val context:Context,private val refresh:()->Unit) {
    private val handler=Handler(Looper.getMainLooper())
    private var disposed=false
    private var connection:ServiceConnection?=null
    private val args=Shizuku.UserServiceArgs(ComponentName(context,BackgroundCheck::class.java))
        .daemon(false).tag("luma.background").processNameSuffix("background_check").version(102)
    val busy get()=connection!=null
    var report:BackgroundReport?=null
        private set
    var error=false
        private set
    var denied=false
        private set
    val state get()=runCatching {
        when {
            !Shizuku.pingBinder() -> BridgeState.OFFLINE
            Shizuku.getVersion()<13 -> BridgeState.OLD
            Shizuku.checkSelfPermission()!=PackageManager.PERMISSION_GRANTED -> BridgeState.PERMISSION
            else -> BridgeState.READY
        }
    }.getOrDefault(BridgeState.OFFLINE)
    private fun update() { if(!disposed) refresh() }
    private val received=Shizuku.OnBinderReceivedListener { report=null;error=false;update() }
    private val dead=Shizuku.OnBinderDeadListener { disconnect(); report=null;update() }
    private val permission=Shizuku.OnRequestPermissionResultListener { id,result ->
        if(id==REQUEST && !disposed) {
            denied=result!=PackageManager.PERMISSION_GRANTED
            if(!denied) runCheck(false) else update()
        }
    }
    fun listen() {
        Shizuku.addBinderReceivedListener(received)
        Shizuku.addBinderDeadListener(dead)
        Shizuku.addRequestPermissionResultListener(permission)
    }
    fun request() {
        denied=false
        try {
            if(Shizuku.shouldShowRequestPermissionRationale()) {denied=true;update()}
            else Shizuku.requestPermission(REQUEST)
        } catch (_:Exception) { denied=true;update() }
    }
    private val timeout=Runnable { error=true;disconnect();update() }
    private fun disconnect() {
        handler.removeCallbacks(timeout)
        val old=connection ?: return
        connection=null
        runCatching { Shizuku.unbindUserService(args,old,true) }
    }
    fun close() {
        disposed=true
        Shizuku.removeBinderReceivedListener(received)
        Shizuku.removeBinderDeadListener(dead)
        Shizuku.removeRequestPermissionResultListener(permission)
        disconnect()
    }
    fun runCheck(allow:Boolean) {
        if(disposed || busy || state!=BridgeState.READY) return
        if(allow && report?.mode !in setOf(BackgroundMode.LIMITED,BackgroundMode.UID_LIMITED)) return
        error=false;report=null
        val client=object:ServiceConnection {
            override fun onServiceConnected(name:ComponentName,binder:IBinder) {
                if(connection!==this) return
                Thread({
                    val result=runCatching {
                        val input=Parcel.obtain()
                        val output=Parcel.obtain()
                        try {
                            input.writeInterfaceToken(TOKEN)
                            check(binder.transact(if(allow) ALLOW else CHECK,input,output,0))
                            output.readException()
                            BackgroundReport(BackgroundMode.valueOf(output.readString()!!),output.readInt(),output.readInt()==1)
                        } finally { input.recycle();output.recycle() }
                    }.getOrNull()
                    handler.post {
                        if(connection===this && !disposed) {
                            report=result; error=result==null || (allow && !result.verified)
                            disconnect();update()
                        }
                    }
                },"LumaCheck").start()
            }
            override fun onServiceDisconnected(name:ComponentName) {
                if(connection===this) {error=true;disconnect();update()}
            }
        }
        connection=client
        handler.postDelayed(timeout,16000)
        try { Shizuku.bindUserService(args,client) }
        catch (_:Exception) { error=true;disconnect() }
        update()
    }
}
