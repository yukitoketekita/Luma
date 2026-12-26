package io.github.yukitoketekita.luma

import android.app.*
import android.content.*
import android.content.res.Configuration
import android.graphics.*
import android.graphics.drawable.*
import android.os.*
import android.provider.Settings
import android.view.*
import android.widget.*

val Context.prefs get() = getSharedPreferences("luma", Context.MODE_PRIVATE)
fun Context.drawerApps()=prefs.getString("drawerApps","").orEmpty().lineSequence()
    .mapNotNull { ComponentName.unflattenFromString(it) }.distinct().toMutableList()
fun Context.dp(n: Int) = (resources.displayMetrics.density*n+.5f).toInt()
fun Context.t(zh: String, en: String, ja: String) = when(resources.configuration.locales[0].language) {
    "zh" -> zh
    "ja" -> ja
    else -> en
}
private const val ORDER_KEY="ringCommandOrder"
internal val availableCommands=ringCommands+Action.LOCK
internal fun Context.selectedCommands():List<Action> {
    val saved=prefs.getString(ORDER_KEY,null) ?: return ringCommands
    return saved.split(',').mapNotNull { name -> availableCommands.find { it.name==name } }.distinct()
}

fun Context.binding(i: Int) = Action.entries[prefs.getInt("gesture$i",if(i==3) 0 else i)]
fun Context.slot(i: Int) = prefs.getString("slot$i", null)?.let(ComponentName::unflattenFromString)
fun Context.label(i: Int): String {
    val app = slot(i) ?: return t("添加应用","Add app","アプリを追加")
    return runCatching { packageManager.getActivityInfo(app,0).loadLabel(packageManager).toString() }
        .getOrDefault(t("应用不可用","Unavailable","利用できません"))
}

class MainActivity : Activity() {
    private val night get()=resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK==Configuration.UI_MODE_NIGHT_YES
    private object LayoutSpec {
        const val MEDIUM=600
        const val EXPANDED=840
        const val RAIL=96
        const val SIDEBAR=192
        const val MAX_CONTENT=760
        const val TOUCH=48
        const val GAP=8
        const val EDGE=16
    }
    private val windowDp get()=resources.configuration.screenWidthDp
    private val wide get()=windowDp>=LayoutSpec.MEDIUM
    private val sidebar get()=windowDp>=LayoutSpec.EXPANDED
    private val largeText get()=resources.configuration.fontScale>=1.3f
    private val navWidth get()=when {sidebar -> LayoutSpec.SIDEBAR; wide -> LayoutSpec.RAIL; else -> 0}
    private val compactText get()=windowDp-navWidth<400 || largeText
    private fun tone(day:String,dark:String)=Color.parseColor(if(night) dark else day)
    private val bg get()=tone("#EFF6FC","#0E1824")
    private val card get()=tone("#FFFFFF","#192838")
    private val ink get()=tone("#152F4A","#E6F3FF")
    private val muted get()=tone("#536E86","#A1BCD4")
    private val accent get()=tone("#1966AC","#99D3FF")
    private val tint get()=tone("#DCEFFF","#243F59")
    private val pages get()=t("概览|快捷菜单|手势|外观","Overview|Menu|Gestures|Style","概要|メニュー|操作|外観").split('|')
    private val names get()=t("单击|双击|长按|滑动","Tap|Double tap|Hold|Swipe","タップ|ダブルタップ|長押し|スワイプ").split('|')
    private val actions get()=t("径向菜单|最近任务|截图|返回|主页|通知栏|快捷设置|锁屏|无操作|应用抽屉","Menu|Recents|Screenshot|Back|Home|Notifications|Quick settings|Lock|None|App drawer","メニュー|履歴|スクリーンショット|戻る|ホーム|通知|クイック設定|ロック|なし|アプリドロワー").split('|')
    private val worker=java.util.concurrent.Executors.newFixedThreadPool(2)
    private val cache=object: android.util.LruCache<ComponentName,Bitmap>(12*1024*1024){
        override fun sizeOf(key:ComponentName,value:Bitmap)=value.allocationByteCount
    }
    private var page=0
    private lateinit var root:LinearLayout
    private lateinit var body:LinearLayout
    private lateinit var nav:LinearLayout
    private lateinit var scroll:ScrollView
    private fun box(color:Int,r:Int=20)=GradientDrawable().apply { setColor(color);cornerRadius=dp(r).toFloat() }
    private fun stack(horizontal:Boolean=false)=LinearLayout(this).apply {
        orientation=if(horizontal) LinearLayout.HORIZONTAL else LinearLayout.VERTICAL
        gravity=if(horizontal) Gravity.CENTER_VERTICAL else Gravity.START
    }
    private fun LinearLayout.put(v:View,w:Int=-1,h:Int=-2,weight:Float=0f,gap:Int=0) {
        addView(v,LinearLayout.LayoutParams(w,h,weight).apply {
            if(orientation==LinearLayout.VERTICAL) topMargin=dp(gap) else marginStart=dp(gap)
        })
    }
    private fun View.pad(x:Int,y:Int=x)=setPadding(dp(x),dp(y),dp(x),dp(y))
    private fun txt(s:String,sp:Int=15,col:Int=ink,b:Boolean=false)=TextView(this).apply {
        text=s;textSize=sp.toFloat();setTextColor(col);includeFontPadding=false
        if(b) typeface=Typeface.create("sans-serif-medium",Typeface.NORMAL)
        setLineSpacing(dp(2).toFloat(),1f)
    }
    private fun View.click(fn:()->Unit) {
        foreground=RippleDrawable(android.content.res.ColorStateList.valueOf(0x243b9fe6),null,box(Color.WHITE,18))
        setOnClickListener { fn() }
    }
    private fun logo()=ImageView(this).apply { setImageResource(applicationInfo.icon) }
    private fun mark(type:Int,color:Int)=object:View(this) {
        val pen=Paint(Paint.ANTI_ALIAS_FLAG).apply {this.color=color;style=Paint.Style.STROKE;strokeWidth=1.8f;strokeCap=Paint.Cap.ROUND;strokeJoin=Paint.Join.ROUND}
        override fun onDraw(c:Canvas) {
            c.scale(width/24f,height/24f)
            fun ln(x:Int,y:Int,a:Int,b:Int)=c.drawLine(x.toFloat(),y.toFloat(),a.toFloat(),b.toFloat(),pen)
            when(type) {
                0 -> {ln(3,10,12,3);ln(12,3,21,10);ln(5,9,5,21);ln(5,21,19,21);ln(19,21,19,9);ln(12,21,12,15)}
                1 -> for(x in listOf(3f,14f)) for(y in listOf(3f,14f)) c.drawRoundRect(x,y,x+7,y+7,2f,2f,pen)
                2 -> {c.drawCircle(9f,9f,6f,pen);ln(9,9,13,21);ln(9,9,21,13);ln(13,21,16,16);ln(16,16,21,13)}
                3 -> {c.drawCircle(12f,12f,9f,pen);c.drawCircle(12f,12f,4f,pen);ln(12,3,12,8);ln(12,16,12,21)}
                4 -> {ln(5,12,19,12);ln(12,5,12,19)}
                5 -> {ln(9,6,15,12);ln(15,12,9,18)}
                6 -> {ln(6,6,18,18);ln(6,18,18,6)}
                7 -> {c.drawCircle(10f,10f,7f,pen);ln(15,15,21,21)}
                8 -> {ln(4,12,10,18);ln(10,18,21,6)}
                9 -> {c.drawCircle(12f,12f,9f,pen);ln(8,12,16,12)}
            }
        }
    }
    private fun pill(s:String,filled:Boolean=false,fn:()->Unit)=txt(s,14,if(filled) card else accent,true).apply {
        gravity=Gravity.CENTER;minHeight=dp(LayoutSpec.TOUCH);pad(16,12);background=box(if(filled) accent else tint,28);click(fn)
    }
    private fun heading(s:String,link:String="",go:()->Unit={}) {
        val bar=stack(true)
        bar.put(txt(s,18,ink,true),0,-2,1f)
        if(link.isNotEmpty()) bar.put(txt(link,14,accent,true).apply {gravity=Gravity.CENTER;minHeight=dp(LayoutSpec.TOUCH);minWidth=dp(LayoutSpec.TOUCH);pad(8,4);click(go)},-2)
        body.put(bar,gap=20)
    }
    private fun row(name:String,value:String,desc:String="",fn:()->Unit) {
        val bar=stack(true).apply {background=box(card,16);pad(LayoutSpec.EDGE);click(fn)}
        val text=stack()
        text.put(txt(name,16,ink,true))
        if(compactText) text.put(txt(value,14,accent,true),gap=4)
        if(desc.isNotEmpty()) text.put(txt(desc,13,muted),gap=4)
        bar.put(text,0,-2,1f)
        if(!compactText) bar.put(txt(value,14,accent,true).apply { maxWidth=dp(if(wide) 180 else 132) },-2,gap=8)
        bar.put(mark(5,muted),dp(17),dp(17),gap=6)
        body.put(bar,gap=LayoutSpec.GAP)
    }
    private val bridge by lazy { ShizukuBridge(this) {
        if(!isFinishing && !isDestroyed && page==0 && expanded) render()
    } }
    private fun manager() {
        val intent=packageManager.getLaunchIntentForPackage("moe.shizuku.privileged.api")
        val guide=Intent(Intent.ACTION_VIEW,android.net.Uri.parse("https://shizuku.rikka.app/guide/setup/"))
        if(intent!=null) launchSettings(intent,guide) else launchSettings(guide)
    }
    private fun shizukuPanel() {
        val state=bridge.state
        val report=bridge.report
        val ready=state==BridgeState.READY
        val label=when(state) {
            BridgeState.OFFLINE -> t("未连接","Disconnected","未接続")
            BridgeState.OLD -> t("需升级","Update","更新が必要")
            BridgeState.PERMISSION -> t("申请授权","Authorize","許可")
            BridgeState.READY -> if(bridge.busy) t("检查中…","Checking…","確認中…") else t("已授权 · 检查","Check now","許可済み・確認")
        }
        val text=when {
            state==BridgeState.OFFLINE -> t("打开 Shizuku 启动服务。未安装时打开官方指南。","Open Shizuku or its setup guide.","Shizuku または設定ガイドを開きます。")
            state==BridgeState.OLD -> t("需要 Shizuku API 13 或以上。","Requires Shizuku API 13+.","API 13 以上が必要です。")
            state==BridgeState.PERMISSION && bridge.denied -> t("请在 Shizuku 的已授权应用中允许浮光。","Allow Luma in Shizuku.","Shizuku で浮光を許可してください。")
            !ready -> t("可选高级权限。授权后检查浮光，修改前另行确认。","Optional elevated access. Changes require separate confirmation.","任意の権限です。変更前に再確認します。")
            bridge.error -> t("未确认成功。重新检查或在系统应用信息中设置。","Could not verify. Recheck or use system settings.","確認できません。再確認するかシステム設定を開いてください。")
            else -> t("检查浮光的后台权限和待机分组。","Check background access and standby bucket.","バックグラウンド権限と待機状態を確認します。")
        }
        row("Shizuku",label,text) {
            when {
                ready -> bridge.runCheck(false)
                state==BridgeState.PERMISSION && !bridge.denied -> bridge.request()
                else -> manager()
            }
        }
        if(!ready || report==null || bridge.busy) return
        val bucket=when(report.bucket) {
            5 -> t("豁免","Exempt","除外")
            10 -> t("活跃","Active","アクティブ")
            20 -> t("工作集","Working set","作業中")
            30 -> t("常用","Frequent","頻繁")
            40 -> t("很少使用","Rare","低頻度")
            45 -> t("受限","Restricted","制限")
            50 -> t("未使用","Never","未使用")
            else -> t("未知","Unknown","不明")
        }
        val mode=when(report.mode) {
            BackgroundMode.ALLOWED -> if(report.verified) t("已放开并复核","Verified","確認済み") else t("允许","Allowed","許可")
            BackgroundMode.LIMITED -> t("受限","Restricted","制限")
            BackgroundMode.UID_LIMITED -> t("UID 受限","UID restricted","UID 制限")
            BackgroundMode.UNKNOWN -> t("无法读取","Unknown","不明")
        }
        val line=t("后台运行 $mode   ·   待机分组 $bucket","Background $mode   ·   Standby $bucket","バックグラウンド $mode   ·   待機 $bucket")
        body.put(txt(line,14,accent,true).apply {pad(10,9)},gap=4)
        if(report.mode==BackgroundMode.LIMITED || report.mode==BackgroundMode.UID_LIMITED) {
            val allow=t("允许浮光后台运行","Allow Luma in background","浮光のバックグラウンド実行を許可")
            body.put(pill(allow,true) {
                AlertDialog.Builder(this).setTitle(allow)
                    .setMessage(t("使用 Shizuku 将浮光自己的 RUN_ANY_IN_BACKGROUND 设为允许。可能增加耗电，可在系统应用信息中重新限制。不会修改其他应用或电池优化名单。","Allow RUN_ANY_IN_BACKGROUND for Luma only. This may increase battery use. You can restrict it again in system app settings.","浮光のみバックグラウンド実行を許可します。消費電力が増える場合があります。システム設定で元に戻せます。"))
                    .setNegativeButton(android.R.string.cancel,null)
                    .setPositiveButton(android.R.string.ok) { _,_ -> bridge.runCheck(true) }.show()
            },gap=6)
        }
    }
    private var expanded=false
    private fun setTaskVisibility() {
        try {
            val hidden=prefs.getBoolean(HIDE,false)
            getSystemService(ActivityManager::class.java).appTasks.forEach {it.setExcludeFromRecents(hidden)}
        } catch (_:RuntimeException) {
            Toast.makeText(this,t("系统拒绝更改任务卡片","Task visibility unchanged","タスクの変更に失敗しました"),Toast.LENGTH_SHORT).show()
        }
    }
    private fun requestNotice() {
        if(Build.VERSION.SDK_INT>=33 && checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS)!=android.content.pm.PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(android.Manifest.permission.POST_NOTIFICATIONS),801)
        } else notificationSettings()
    }
    private fun appInfo()=Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,android.net.Uri.parse("package:$packageName"))
    private fun launchSettings(vararg choices:Intent) {
        for(choice in choices) {
            try { startActivity(choice); return } catch(_:ActivityNotFoundException){} catch(_:SecurityException){}
        }
        Toast.makeText(this,t("请在系统设置中打开浮光的应用信息","Open Luma in system settings","設定からアプリ情報を開いてください"),Toast.LENGTH_LONG).show()
    }
    private fun notificationSettings() {
        launchSettings(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE,packageName),appInfo())
    }
    private fun backgroundPanel() {
        val wanted=prefs.getBoolean(RESIDENT,false)
        val granted=accessGranted()
        val active=Resident.running
        val status=when {
            !granted -> t("需无障碍权限","Needs access","権限が必要")
            !wanted -> t("未开启","Off","オフ")
            active -> t("前台运行中","Running","常駐中")
            Resident.failed -> t("启动受限","Blocked","起動制限")
            else -> t("等待启动","Pending","待機中")
        }
        row(t("后台保活","Background operation","バックグラウンド"),status,
            if(expanded) t("收起设置","Collapse","閉じる") else t("Shizuku、常驻通知、电池与最近任务","Notification, startup, battery and recents","通知・起動・電池・履歴")) {
            expanded=!expanded;render()
        }
        if(!expanded) return
        shizukuPanel()
        toggle(t("前台常驻","Foreground service","常駐サービス"),RESIDENT,
            t("通知可暂停悬浮键或停止常驻。可能增加耗电。","Pause the button or stop the service from its notification. May use more battery.","通知から一時停止・常駐停止ができます。消費電力が増える場合があります。"))
        if(!granted) row(t("无障碍服务","Accessibility","ユーザー補助"),t("去开启","Enable","有効化")) {
            launchSettings(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
        } else if(wanted && !active) row(t("重新启动常驻","Retry service","常駐を再試行"),t("重试","Retry","再試行")) { syncResident();render() }
        val allowed=noticeAllowed()
        row(t("通知权限","Notifications","通知"),if(allowed) t("已允许","Allowed","許可") else t("去设置","Settings","設定")) {
            notificationSettings()
        }
        toggle(t("开机恢复常驻","Restore after boot","起動時に常駐を再開"),BOOT,
            t("需开启前台常驻并保留无障碍授权。","Requires foreground mode and accessibility access.","常駐とユーザー補助の許可が必要です。"))
        val exempt=getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(packageName)
        val restricted=getSystemService(ActivityManager::class.java).isBackgroundRestricted
        row(t("电池优化","Battery optimization","電池の最適化"),
            if(exempt) t("已豁免","Exempt","対象外") else t("申请豁免","Request","申請"),
            t("由系统确认，豁免后可能增加耗电。","Requires approval and may increase battery use.","許可が必要です。消費電力が増える可能性があります。")) {
            val settings=Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)
            if(exempt) launchSettings(settings,appInfo())
            else launchSettings(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,android.net.Uri.parse("package:$packageName")),settings,appInfo())
        }
        row(t("后台运行限制","Background limits","バックグラウンド制限"),
            if(restricted) t("受限","Restricted","制限中") else t("应用信息","App info","アプリ情報"),
            t("在电池设置中选择无限制；如有自启动或后台运行开关，也请允许。","Choose unrestricted battery use and allow auto-start where available.","電池の制限なしを選び、自動起動があれば許可してください。")) {
            launchSettings(appInfo())
        }
        toggle(t("隐藏最近任务卡片","Hide from recents","履歴から非表示"),HIDE,
            t("保留桌面图标和常驻通知。","Keeps the launcher icon and notification.","ホームのアイコンと通知は残ります。"))
        val ready=Light.connected && Light.attached
        row(t("悬浮键自检","Button check","ボタンの確認"),if(ready) t("重新加载","Reload","再読込") else t("恢复显示","Restore","復元"),
            if(ready) t("已连接并显示","Connected and visible","表示中") else if(!Light.connected) t("无障碍未连接，请检查系统开关","Check accessibility settings","ユーザー補助を確認してください") else t("当前未显示","Not visible","非表示")) {
            if(!Light.connected) launchSettings(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
            else if(!prefs.getBoolean("enabled",true)) prefs.edit().putBoolean("enabled",true).apply()
            else Light.reload?.invoke()
            render()
        }
    }
    private fun toggle(name:String,key:String,desc:String="") {
        val bar=stack(true).apply {background=box(card,16);pad(LayoutSpec.EDGE,12)}
        val texts=stack()
        texts.put(txt(name,16,ink,true))
        if(desc.isNotEmpty()) texts.put(txt(desc,13,muted),gap=4)
        bar.put(texts,0,-2,1f)
        val sw=Switch(this).apply {
            isChecked=prefs.getBoolean(key,key !in setOf("drawerRing",RESIDENT,HIDE))
            contentDescription=name
            thumbTintList=android.content.res.ColorStateList.valueOf(if(isChecked) accent else muted)
            trackTintList=android.content.res.ColorStateList.valueOf(tint)
            setOnCheckedChangeListener { _,v ->
                prefs.edit().putBoolean(key,v).apply()
                when(key) {
                    HIDE -> setTaskVisibility()
                    RESIDENT -> {
                        syncResident()
                        if(v && !noticeAllowed()) requestNotice()
                    }
                }
                render()
            }
        }
        bar.put(sw,-2)
        bar.click {sw.toggle()}
        body.put(bar,gap=8)
    }
    private fun options(title:String,key:String,labels:List<String>,default:Int=0,desc:String="") {
        val n=prefs.getInt(key,default)
        row(title,labels[n],desc) {
            val (dialog,content)=sheet(title)
            // Keep persisted ordinals stable while placing the two movement choices first.
            val order=labels.indices.toMutableList()
            if(key=="gesture3" && order.remove(Action.MOVE.ordinal)) order.add(1,Action.MOVE.ordinal)
            order.forEach { index ->
                val s=labels[index]
                val item=stack(true).apply {
                    pad(16,14);background=box(if(n==index) tint else card,14)
                    click { prefs.edit().putInt(key,index).apply();dialog.dismiss();render() }
                }
                item.put(txt(s,16,if(n==index) accent else ink,true),0,-2,1f)
                if(n==index) item.put(mark(8,accent),dp(21),dp(21))
                content.put(item,gap=3)
            }
        }
    }
    private fun sheet(title:String):Pair<Dialog,LinearLayout> {
        val dialog=Dialog(this)
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE)
        val frame=stack().apply {background=box(card,26);pad(18)}
        val top=stack(true)
        top.put(txt(title,21,ink,true),0,-2,1f)
        val cancel=FrameLayout(this).apply {
            pad(10);background=box(bg);addView(mark(6,muted));contentDescription=t("关闭","Close","閉じる");click {dialog.dismiss()}
        }
        top.put(cancel,dp(LayoutSpec.TOUCH),dp(LayoutSpec.TOUCH))
        frame.put(top)
        val content=stack()
        frame.put(ScrollView(this).apply { addView(content) },gap=12)
        dialog.setContentView(frame)
        dialog.window!!.apply {
            setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
            setDimAmount(.32f)
            setGravity(if(wide) Gravity.CENTER else Gravity.BOTTOM)
            if(Build.VERSION.SDK_INT<30) {
                @Suppress("DEPRECATION")
                setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
            }
        }
        dialog.show()
        dialog.window!!.setLayout(minOf(dp(520),dp(resources.configuration.screenWidthDp-20)),-2)
        frame.translationY=dp(24).toFloat(); frame.alpha=0f
        frame.animate().translationY(0f).alpha(1f).setDuration(210).start()
        return dialog to content
    }
    override fun onCreate(state:Bundle?) {
        if(night) setTheme(android.R.style.Theme_Material_NoActionBar)
        super.onCreate(state)
        page=state?.getInt("page")?:if(intent.getBooleanExtra("drawerSetup",false)) 1 else 0
        expanded=state?.getBoolean("expanded")?:false
        root=stack(wide).apply {setBackgroundColor(bg)}
        nav=stack(!wide).apply {setBackgroundColor(card);pad(if(wide) 8 else 4,8)}
        body=stack()
        scroll=object:ScrollView(this@MainActivity) {
            override fun onMeasure(w:Int,h:Int) {
                val gutter=maxOf(dp(if(wide) 24 else LayoutSpec.EDGE),(View.MeasureSpec.getSize(w)-dp(LayoutSpec.MAX_CONTENT))/2)
                if(paddingLeft!=gutter) setPadding(gutter,0,gutter,0)
                super.onMeasure(w,h)
            }
        }.apply {addView(body)}
        if(wide) {
            root.put(ScrollView(this).apply {
                setBackgroundColor(card)
                addView(nav)
            },dp(navWidth),-1)
            root.put(scroll,0,-1,1f)
        } else {
            root.put(scroll,-1,0,1f)
            root.put(nav,-1,-2)
        }
        setContentView(root)
        setupInsets()
        bridge.listen()
    }
    @Suppress("DEPRECATION")
    private fun setupInsets() {
        if(Build.VERSION.SDK_INT>=30) {
            window.setDecorFitsSystemWindows(false)
            val mask=WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS or WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS
            window.insetsController?.setSystemBarsAppearance(if(night) 0 else mask,mask)
        } else if(!night) window.decorView.systemUiVisibility=View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR or View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR
        if(Build.VERSION.SDK_INT<35) {window.statusBarColor=bg;window.navigationBarColor=bg}
        root.setOnApplyWindowInsetsListener { v,w ->
            val bars=if(Build.VERSION.SDK_INT>=30) w.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout()) else w.systemWindowInsets
            v.setPadding(bars.left,bars.top,bars.right,bars.bottom)
            w
        }
    }
    override fun onSaveInstanceState(out:Bundle) {out.putInt("page",page);out.putBoolean("expanded",expanded);super.onSaveInstanceState(out)}
    override fun onNewIntent(intent:Intent) {
        super.onNewIntent(intent)
        if(intent.getBooleanExtra("drawerSetup",false)) navigate(1)
    }
    override fun onResume() {
        super.onResume()
        setTaskVisibility()
        if(prefs.getBoolean(RESIDENT,false)) syncResident()
        Resident.changed={ if(!isFinishing && !isDestroyed && page==0) render() }
        render()
    }
    override fun onPause() {Resident.changed=null;super.onPause()}
    override fun onDestroy() {bridge.close();worker.shutdownNow();cache.evictAll();super.onDestroy()}
    private fun navigate(i:Int) {
        if(i==page) {scroll.smoothScrollTo(0,0);return}
        page=i;render(true)
    }
    private fun render(change:Boolean=false) {
        val old=if(change) 0 else scroll.scrollY
        nav.removeAllViews();body.removeAllViews()
        val shortRail=wide && resources.configuration.screenHeightDp<480
        if(wide && !shortRail) {
            val brand=stack(sidebar).apply {gravity=Gravity.CENTER;pad(8,16)}
            brand.put(logo(),dp(36),dp(36))
            if(sidebar) brand.put(txt("Luma",22,ink,true),-2,gap=8)
            nav.put(brand)
        }
        pages.forEachIndexed { i,s ->
            val item=stack(sidebar).apply {
                gravity=Gravity.CENTER
                isSelected=i==page
                isFocusable=true
                minimumHeight=dp(LayoutSpec.TOUCH)
                pad(if(sidebar) 12 else 2,when {shortRail -> 3; wide -> 12; else -> 8})
                if(i==page) background=box(tint,18)
                click { navigate(i) }
            }
            val col=if(i==page) accent else muted
            item.put(mark(i,col),dp(22),dp(22))
            if(!sidebar && largeText) {item.contentDescription=s;item.tooltipText=s}
            else item.put(txt(s,if(sidebar) 16 else 12,col,i==page).apply {
                gravity=if(sidebar) Gravity.START else Gravity.CENTER
            },if(sidebar) 0 else -1,-2,if(sidebar) 1f else 0f,if(sidebar) 12 else 4)
            if(wide) nav.put(item,gap=if(shortRail) 4 else 8) else nav.put(item,0,-2,1f)
        }
        if(sidebar && !shortRail) {
            nav.put(txt("Luma   "+packageManager.getPackageInfo(packageName,0).versionName,12,muted).apply {pad(12)})
        }

        body.setPadding(0,dp(if(wide) 24 else 16),0,dp(32))
        val top=stack(true)
        if(!wide && page==0) top.put(logo(),dp(38),dp(38))
        top.put(txt(if(page==0) t("浮光","Luma","浮光") else pages[page],26,ink,true),0,-2,1f,if(!wide && page==0) 8 else 0)
        if(page==0 && !largeText) top.put(txt(if(Light.connected) t("●  已连接","●  Connected","●  接続中") else t("未连接","Offline","未接続"),13,if(Light.connected) accent else muted,true).apply {background=box(if(Light.connected) tint else card,24);pad(12,6)},-2)
        body.put(top)
        when(page) {
            0 -> { hero();toggle(t("显示悬浮键","Show floating button","ボタンを表示"),"enabled")
                backgroundPanel()
                heading(pages[1],t("管理全部","Manage","編集")){navigate(1)}
                val ringMode=prefs.getInt("ringMode",0)
                val chosen=selectedCommands()
                if(ringMode!=2 && chosen.isEmpty()) {
                    body.put(pill(t("添加系统操作","Add actions","操作を追加")) { navigate(1) },gap=8)
                } else if(ringMode!=2) {
                    val line=stack(true).apply {
                        pad(8,12);background=box(card,16)
                        contentDescription=chosen.joinToString(", ") { actions[it.ordinal] }
                        click { navigate(1) }
                    }
                    chosen.forEach { action ->
                        line.put(ImageView(this).apply {setImageDrawable(CommandIcon(action))},0,dp(36),1f)
                    }
                    body.put(line,gap=8)
                }
                if(ringMode==2 || (ringMode==0 && (0 until 6).any {slot(it)!=null})) tiles(true)
                heading(pages[2],t("自定义","Customize","編集")){navigate(2)}
                gestureRows()
            }
            1 -> {
                ringSettings()
                heading(t("快捷应用","Pinned apps","登録アプリ"))
                body.put(txt(t("点击图标可更换应用或设置小窗。","Tap an icon to change its app or window mode.","タップでアプリや小窓設定を変更できます。"),14,muted),gap=8)
                tiles(false)
                heading(t("抽屉","Drawer","ドロワー"))
                row(t("管理抽屉应用","Manage apps","アプリを管理"),drawerApps().size.toString(),
                    t("点选添加，再点移除。滑到抽屉停留 0.4 秒，继续滑向应用松手启动。","Tap to add or remove. Hover on the drawer for 0.4 s, then slide to an app.","タップで追加・解除。ドロワーで0.4秒待ち、アプリへ滑らせて離します。")) { pick(-1) }
                toggle(t("在径向菜单显示抽屉","Show drawer in radial menu","メニューにドロワーを表示"),"drawerRing")
                options(t("抽屉操作模式","Drawer actions","ドロワーの操作"),"drawerMode",
                    t("松手启动|悬停选小窗或全屏|悬停直接启动","Release to launch|Hold for window mode|Hold to launch","離して起動|長押しで表示方法を選択|長押しで起動").split('|'),1,
                    when(prefs.getInt("drawerMode",1)) {
                        1 -> t("停在图标上 0.4 秒，滑向蓝色小窗或紫色全屏后松手。","Hold an icon for 0.4 s, then slide to blue for a window or purple for full screen.","0.4秒待ち、青の小窓か紫の全画面に滑らせて離します。")
                        2 -> t("停在图标上 0.55 秒直接启动，无需松手。","Hold an icon for 0.55 s to launch without lifting.","0.55秒で指を離さずに起動します。")
                        else -> t("滑到图标后松手，或轻点图标。","Slide and release, or tap an icon.","アイコンで指を離すかタップします。")
                    })
                heading(t("启动方式","Launch mode","起動方法"))
                toggle(t("悬停选择小窗或全屏","Hold to choose window mode","長押しで表示方法を選択"),"hoverWindow",
                    t("选中应用后停留 0.4 秒，滑向蓝色小窗或紫色全屏图标松手。滑到空白处松手取消。",
                      "Hold for 0.4 s, then slide to blue for a window or purple for full screen. Release elsewhere to cancel.",
                      "0.4秒待ち、青の小窓か紫の全画面に滑らせて離します。余白でキャンセル。"))
                distances()
                preview()
            }
            2 -> { heading(t("触发动作","Actions","アクション"));gestureRows()
                heading(t("移动与选择","Moving & selecting","移動と選択"))
                body.put(txt(if(binding(3)==Action.MOVE)
                    t("按住雪花直接拖动，无需双击。横竖屏分别记忆位置。要保留径向菜单，可把单击设为径向菜单。","Drag the snowflake with one touch. Each orientation remembers its position. Assign Menu to Tap for quick access.","雪の結晶を直接ドラッグできます。縦横の位置は別々に保存されます。タップにメニューを割り当てられます。")
                    else t("双击并按住拖动，松手停在原位。横竖屏分别记忆位置。\n\n滑向图标松手执行，滑回悬浮键取消。","Double-tap and drag to place anywhere. Portrait and landscape positions are saved separately.\n\nSlide to an icon and release. Return to the button to cancel.","ダブルタップしてドラッグで移動。縦横の位置を個別に保存します。\n\nアイコンで指を離して実行、中央に戻すとキャンセル。"),15,muted).apply {background=box(card);pad(18);setLineSpacing(dp(5).toFloat(),1f)},gap=10)
                toggle(t("触感反馈","Haptics","触覚フィードバック"),"haptic")
            }
            3 -> style()
        }
        scroll.post {scroll.scrollTo(0,old)}
        if(change) {
            body.alpha=0f;body.translationY=dp(14).toFloat()
            body.animate().translationY(0f).alpha(1f).setDuration(230).setInterpolator(android.view.animation.DecelerateInterpolator()).start()
        }
    }
    private fun hero() {
        val active=Light.connected
        val available=active && prefs.getBoolean("enabled",true)
        val frame=FrameLayout(this).apply {
            background=GradientDrawable(GradientDrawable.Orientation.TL_BR,intArrayOf(tone("#E1F2FF","#203E59"),tone("#BDDEFB","#20334A"))).apply {cornerRadius=dp(26).toFloat()}
        }
        val snow=logo().apply {alpha=.8f}
        val side=dp(when {largeText || windowDp<360 -> 0; sidebar -> 128; else -> 88})
        if(side>0) frame.addView(snow,FrameLayout.LayoutParams(side,side,Gravity.END or Gravity.CENTER_VERTICAL).apply {marginEnd=dp(16)})
        snow.rotation=-24f;snow.scaleX=.74f;snow.scaleY=.74f
        snow.animate().rotation(0f).scaleX(1f).scaleY(1f).setDuration(560).setInterpolator(android.view.animation.DecelerateInterpolator()).start()
        val left=stack().apply {setPaddingRelative(dp(20),dp(20),side+dp(20),dp(20))}
        left.put(txt(if(available) t("浮光已开启","Luma is on","浮光はオンです") else if(active) t("已暂停显示","Button hidden","一時停止中") else t("开启浮光","Enable Luma","浮光を有効にする"),21,ink,true))
        left.put(txt(if(available) t("滑向图标，松手执行","Slide and release to run","アイコンに滑らせて実行") else if(active) t("配置和位置已保留","Settings saved","設定を保存しました") else getString(resources.getIdentifier("info","string",packageName)),14,ink),gap=7)
        left.put(pill(if(available) t("试用菜单","Try menu","試す") else if(active) t("恢复显示","Resume","再開") else t("无障碍设置","Accessibility","ユーザー補助"),true) {
            when {
                available -> Light.preview?.invoke()
                active -> {prefs.edit().putBoolean("enabled",true).apply();render()}
                else -> startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
            }
        },-2,gap=16)
        frame.addView(left)
        body.put(frame,gap=16)
    } 
    private fun ringSettings() {
        val mode=prefs.getInt("ringMode",0)
        val mixed=t("应用与操作","Apps + actions","アプリと操作")
        val only=t("仅系统操作","Actions only","操作のみ")
        val apps=t("仅应用","Apps only","アプリのみ")
        options(t("径向菜单内容","Radial menu","メニューの内容"),"ringMode",listOf(mixed,only,apps),0,
            when(mode) {
                1 -> t("直接滑向操作，松手执行。已配置的应用会保留。","Slide to an action and release. Pinned apps stay saved.","操作に滑らせて離すと実行します。アプリ設定は保持されます。")
                2 -> t("只显示快捷应用和已启用的抽屉。","Show pinned apps and the optional drawer.","登録アプリと有効なドロワーを表示します。")
                else -> t("滑到闪电停留 0.4 秒，再滑向操作松手。未配置应用和抽屉时直接显示操作。","Hold on the bolt for 0.4 s, then slide to an action and release. With no apps or drawer, actions appear first.","稲妻で0.4秒待ち、操作に滑らせて離します。アプリもドロワーもなければ操作を直接表示します。")
            })
        if(mode==2) return
        val chosen=selectedCommands()
        val unused=availableCommands.filterNot { it in chosen }
        val add=t("添加","Add","追加")
        fun save(items:List<Action>) {
            prefs.edit().putString(ORDER_KEY,items.joinToString(",") { it.name }).apply()
            render()
        }
        heading(t("系统操作","System actions","システム操作"),if(unused.isEmpty()) "" else add) {
            val (dialog,content)=sheet(t("添加系统操作","Add actions","操作を追加"))
            unused.forEach { action ->
                val name=actions[action.ordinal]
                val item=stack(true).apply {
                    pad(12,8)
                    contentDescription="$add $name"
                    click { dialog.dismiss();save(chosen+action) }
                }
                item.put(ImageView(this).apply {setImageDrawable(CommandIcon(action))},dp(36),dp(36))
                item.put(txt(name,16,ink,true),0,-2,1f,12)
                item.put(mark(4,accent),dp(20),dp(20))
                content.put(item,gap=4)
            }
        }
        body.put(txt(if(chosen.isEmpty())
            t("尚未选择操作。点添加可重新选取。","No actions selected. Tap Add to choose one.","追加から操作を選んでください。")
            else t("上下移动调整顺序，点减号移除。改动立即生效。","Use the arrows to reorder and minus to remove. Changes apply immediately.","矢印で並べ替え、マイナスで削除。変更はすぐに反映されます。"),14,muted),gap=4)
        if(chosen.isNotEmpty()) {
            val panel=stack().apply {background=box(card,16);pad(8,4)}
            chosen.forEachIndexed { index,action ->
                val name=actions[action.ordinal]
                val line=stack(true).apply {pad(0,4)}
                line.put(ImageView(this).apply {setImageDrawable(CommandIcon(action))},dp(32),dp(32))
                line.put(txt(name,15,ink,true),0,-2,1f,8)
                fun button(label:String,icon:View,enabledNow:Boolean=true,run:()->Unit) {
                    val control=FrameLayout(this@MainActivity).apply {
                        pad(12)
                        addView(icon)
                        contentDescription="$label $name"
                        if(enabledNow) { isFocusable=true;click(run) }
                        else { alpha=.25f;isEnabled=false }
                    }
                    line.put(control,dp(LayoutSpec.TOUCH),dp(LayoutSpec.TOUCH))
                }
                fun move(to:Int) {
                    val next=chosen.toMutableList()
                    next.add(to,next.removeAt(index))
                    save(next)
                }
                button(t("上移","Move up","上へ"),mark(5,accent).apply {rotation=-90f},index>0) {move(index-1)}
                button(t("下移","Move down","下へ"),mark(5,accent).apply {rotation=90f},index<chosen.lastIndex) {move(index+1)}
                button(t("移除","Remove","削除"),mark(9,tone("#B33643","#FFB3BA"))) {save(chosen-action)}
                panel.put(line)
            }
            body.put(panel,gap=8)
        }
        if(chosen!=ringCommands) body.put(pill(t("恢复默认顺序和操作","Restore default actions","初期設定に戻す")) {save(ringCommands)},gap=8)
    }
    private fun preview() {
        body.put(pill(t("试用径向菜单","Try radial menu","メニューを試す"),true) {
            if(Light.connected && prefs.getBoolean("enabled",true)) Light.preview?.invoke() else navigate(0)
        },gap=18)
    }
    private fun gestureRows() {
        names.forEachIndexed { i,name ->
            val choices=if(i==3) actions+t("移动悬浮键","Move floating button","ボタンを移動") else actions
            options(name,"gesture$i",choices,if(i==3) 0 else i,when(i) {
                0 -> if(binding(0)==Action.BACK) {
                    if(binding(1)==Action.OFF) t("松手立即返回，双击拖动时第一击也会返回","Instant Back, including the first tap of a double-tap drag","即時に戻る。移動の最初のタップでも戻ります")
                    else t("等待双击 150 毫秒，双击设为无操作可立即返回","150 ms for double tap. Set double tap to None for instant Back.","150ミリ秒待機。ダブルタップをなしにすると即座に戻ります")
                } else ""
                2 -> if(binding(3)==Action.MOVE) t("按住 0.5 秒后原地松手执行","Hold for 0.5 s and release in place","0.5秒押してその場で離すと実行")
                    else t("按住 0.5 秒","Hold for 0.5 s","0.5 秒長押し")
                3 -> if(binding(3)==Action.MOVE) t("按住直接拖动，松手定位","Drag directly and release to place","そのままドラッグして移動")
                    else t("可改为直接移动悬浮键","Choose Move floating button to drag directly","ボタンの移動に変更できます")
                else -> ""
            })
        }
    }
    private fun colorPicker() {
        val (dialog,content)=sheet(t("悬浮键颜色","Button color","ボタンの色"))
        var color=orbColor
        val hsv=FloatArray(3)
        val shape=prefs.getInt("shape",3)
        val preview=object:View(this) {
            val icon=getDrawable(applicationInfo.icon)!!.mutate()
            val pen=Paint(Paint.ANTI_ALIAS_FLAG)
            override fun onDraw(c:Canvas) {drawOrb(c,width,shape,icon,pen,color)}
        }
        val header=stack(true)
        val hex=EditText(this).apply {
            setSingleLine();textSize=18f;typeface=Typeface.MONOSPACE;setTextColor(ink)
            hint="#80C8F6";background=box(bg,14);pad(14,12)
        }
        header.put(preview,dp(66),dp(66));header.put(hex,0,-2,1f,16)
        content.put(header)
        val bars=List(3){ SeekBar(this) }
        var internal=false
        fun sync(value:Int,keepInput:Boolean=false) {
            color=value;internal=true
            Color.colorToHSV(value,hsv)
            if(!keepInput) hex.setText(String.format("#%06X",value and 0xffffff))
            bars.forEachIndexed { i,b -> b.progress=(hsv[i]*(if(i==0) 1 else 100)).toInt() }
            preview.invalidate();internal=false
        }
        val samples=stack(true)
        listOf(ICE,0xff4276ec.toInt(),0xff7663c6.toInt(),0xffdd85b1.toInt(),0xffe78a48.toInt(),0xff36b598.toInt(),Color.WHITE,0xff192a41.toInt()).forEachIndexed { i,col ->
            val circle=View(this).apply {
                background=box(col).apply {setStroke(dp(1),0x338098b0)}
                contentDescription=String.format("#%06X",col and 0xffffff)
                click {sync(col)}
            }
            val cell=FrameLayout(this)
            cell.addView(circle,FrameLayout.LayoutParams(dp(28),dp(28),Gravity.CENTER))
            samples.put(cell,0,dp(42),1f)
        }
        content.put(samples,gap=10)
        val labels=t("色相|饱和度|明度","Hue|Saturation|Brightness","色相|彩度|明度").split('|')
        bars.forEachIndexed { i,b ->
            val line=stack(true)
            line.put(txt(labels[i],14,muted),dp(85))
            b.max=if(i==0) 360 else 100
            b.contentDescription=labels[i]
            b.setOnSeekBarChangeListener(object:SeekBar.OnSeekBarChangeListener {
                override fun onStartTrackingTouch(v:SeekBar) {}
                override fun onStopTrackingTouch(v:SeekBar) {}
                override fun onProgressChanged(v:SeekBar,p:Int,user:Boolean) {
                    if(!user || internal) return
                    hsv[i]=p/(if(i==0) 1f else 100f)
                    color=Color.HSVToColor(hsv)
                    internal=true;hex.setText(String.format("#%06X",color and 0xffffff));internal=false
                    preview.invalidate()
                }
            })
            line.put(b,0,dp(LayoutSpec.TOUCH),1f)
            content.put(line)
        }
        fun parse():Int? {
            val input=hex.text.toString().trim().removePrefix("#")
            return if(input.matches(Regex("[0-9a-fA-F]{6}"))) input.toInt(16) or Color.BLACK else null
        }
        hex.addTextChangedListener(object:android.text.TextWatcher {
            override fun beforeTextChanged(s:CharSequence?,a:Int,b:Int,c:Int){}
            override fun onTextChanged(s:CharSequence?,a:Int,b:Int,c:Int){}
            override fun afterTextChanged(s:android.text.Editable?){if(!internal) parse()?.let {sync(it,true)}}
        })
        sync(color)
        val bottom=stack(true)
        bottom.put(pill(t("恢复浅蓝","Reset","リセット")){sync(ICE)},0,-2,1f)
        bottom.put(pill(t("应用颜色","Apply","適用"),true) {
            val value=parse()
            if(value==null) hex.error=t("请输入六位色值","Enter six hex digits","6桁の色を入力")
            else { prefs.edit().putInt("orbColor",value).apply();dialog.dismiss();render() }
        },0,-2,1f,12)
        content.put(bottom,gap=10)
    }
    private fun style() {
        heading(t("悬浮键","Button","ボタン"))
        val shapes=t("双层|圆环|实心|雪花","Double|Ring|Solid|Snow","二重|リング|円|雪").split('|')
        val panel=stack(true)
        listOf(3,0,1,2).forEachIndexed { j,i ->
            val selected=prefs.getInt("shape",3)==i
            val tile=stack().apply {
                gravity=Gravity.CENTER;pad(2,12);background=box(if(selected) tint else card)
                click { prefs.edit().putInt("shape",i).apply();render() }
            }
            tile.put(object:View(this) {
                val glyph=getDrawable(applicationInfo.icon)!!.mutate()
                val pen=Paint(Paint.ANTI_ALIAS_FLAG)
                override fun onDraw(c:Canvas) { drawOrb(c,width,i,glyph,pen,orbColor) }
            },dp(44),dp(44))
            tile.put(txt(shapes[i],13,if(selected) accent else muted,true),-2,gap=4)
            panel.put(tile,0,-2,1f,if(j>0) 6 else 0)
        }
        body.put(panel,gap=12)
        row(t("图标颜色","Button color","ボタンの色"),String.format("#%06X",orbColor and 0xffffff),t("调整悬浮键与选中光晕","Button and selection glow","ボタンと選択時の光")) {colorPicker()}
        options(t("直径","Diameter","直径"),"size",listOf("32 dp","40 dp","48 dp","56 dp"),1)
        options(t("闲置不透明度","Idle opacity","待機時の不透明度"),"opacity",listOf("20%","40%","60%","80%","100%"),2)
        heading(t("径向菜单","Radial menu","メニュー"))
        val blur=Build.VERSION.SDK_INT>=31 && getSystemService(WindowManager::class.java).isCrossWindowBlurEnabled
        val hint=if(blur) t("系统跨窗口模糊可用","System blur available","ぼかし利用可能")
            else t("系统模糊未启用，选模糊时将显示透明背景","Blur unavailable. Using a clear background.","ぼかしが無効なため透明になります")
        options(t("背景","Background","背景"),"back",t("透明|浅色玻璃|背景模糊","Clear|Glass|Blur","なし|ガラス|ぼかし").split('|'),2,hint)
        if(blur && prefs.getInt("back",2)==2) options(t("模糊强度","Blur strength","ぼかしの強さ"),"blurPower",t("轻柔|标准|强","Soft|Medium|Strong","弱|中|強").split('|'),1)
        options(t("雪花旋转方向","Snowflake rotation","雪の回転方向"),"spin",
            t("顺时针|逆时针|关闭","Clockwise|Counterclockwise|Off","時計回り|反時計回り|オフ").split('|'))
        options(t("展开动画","Animation","アニメーション"),"speed",t("轻柔|快速|关闭","Smooth|Fast|Off","なめらか|速い|オフ").split('|'))
        preview()
    }
    private fun distances() {
        heading(t("滑动距离","Swipe distance","スワイプ距離"))
        val panel=stack().apply {background=box(card);pad(16)}
        val radius=SeekBar(this).apply {min=80;max=300;progress=prefs.getInt("radius",180)}
        val trigger=SeekBar(this).apply {min=25;max=100;progress=prefs.getInt("trigger",40)}
        val ring=txt("",15,ink,true)
        val reach=txt("",15,ink,true)
        fun update() {
            ring.text=t("图标距离","Icon radius","アイコン距離")+"   "+radius.progress+" dp"
            reach.text=t("滑动选中","Select after","選択距離")+"   "+trigger.progress+"%  ·  "+(radius.progress*trigger.progress+50)/100+" dp"
        }
        val listener=object:SeekBar.OnSeekBarChangeListener {
            override fun onStartTrackingTouch(v:SeekBar) {}
            override fun onStopTrackingTouch(v:SeekBar) {}
            override fun onProgressChanged(v:SeekBar,p:Int,user:Boolean) {
                update()
                if(user) prefs.edit().putInt(if(v===radius) "radius" else "trigger",p).apply()
            }
        }
        radius.setOnSeekBarChangeListener(listener)
        trigger.setOnSeekBarChangeListener(listener)
        update()
        panel.put(ring);panel.put(radius,-1,dp(LayoutSpec.TOUCH))
        panel.put(reach,gap=8);panel.put(trigger,-1,dp(LayoutSpec.TOUCH))
        panel.put(txt(t("空间不足时自动缩短半径，选中距离按实际半径计算。","The radius shrinks to fit. Selection scales with it.","画面に合わせて半径と選択距離を調整します。"),13,muted))
        body.put(panel,gap=10)
    }
    private fun tiles(compact:Boolean) {
        val columns=if(sidebar && compact && !largeText) 6 else 3
        val slots=(0 until 6).filter {slot(it)!=null}.toMutableList()
        (0 until 6).firstOrNull {slot(it)==null}?.let {slots.add(it)}
        slots.chunked(columns).forEachIndexed { r,group ->
            val line=stack(true)
            group.forEachIndexed { col,i ->
                val component=slot(i)
                val cell=stack().apply {
                    gravity=Gravity.CENTER;pad(4,14);background=box(card)
                    click { if(component==null) pick(i) else edit(i,component) }
                }
                if(!compact) cell.put(txt("0${r*columns+col+1}",12,muted,true),-2)
                val side=dp(if(compact) 42 else 52)
                val v=if(component==null) FrameLayout(this).apply {background=box(tint,18);pad(10);addView(mark(4,accent))} else ImageView(this).also { loadIcon(it,component) }
                cell.put(v,side,side,gap=if(compact) 0 else 8)
                cell.put(txt(label(i),13,if(component==null) accent else ink,true).apply {
                    gravity=Gravity.CENTER;maxLines=1;ellipsize=android.text.TextUtils.TruncateAt.END
                },gap=8)
                if(!compact) cell.put(txt(if(component==null) " " else if(prefs.getBoolean("free:"+component.packageName,false)) t("请求小窗","Window","小窓") else t("系统默认","Default","標準"),12,muted),-2,gap=5)
                line.put(cell,0,-2,1f,if(col>0) 8 else 0)
            }
            repeat(columns-group.size) { line.put(Space(this),0,0,1f,LayoutSpec.GAP) }
            body.put(line,gap=LayoutSpec.GAP)
        }
    }
    private fun edit(i:Int,app:ComponentName) {
        val (d,content)=sheet(label(i))
        val key="free:"+app.packageName
        t("更换应用|系统默认启动|小窗启动（实验）|小窗启动 · 新任务（可能多开）|移除应用","Replace app|System default|Window (beta)|Window in new task (may duplicate)|Remove","変更|標準起動|小窓（試験）|別タスクで小窓（重複あり）|解除").split('|').forEachIndexed { n,s ->
            val checked=n==(if(!prefs.getBoolean(key,false)) 1 else if(prefs.getBoolean("separate:"+app.packageName,false)) 3 else 2)
            content.put(txt(s,16,if(checked) accent else ink,true).apply {
                pad(14);if(checked) background=box(tint)
                click {
                    d.dismiss()
                    if(n==0) pick(i) else {
                        if(n==4) prefs.edit().remove("slot$i").apply() else prefs.edit().putBoolean(key,n>=2).putBoolean("separate:"+app.packageName,n==3).apply()
                        render()
                    }
                }
            },gap=4)
        }
    }
    private fun loadIcon(view:ImageView,app:ComponentName) {
        view.tag=app
        view.setImageDrawable(null)
        cache.get(app)?.let {view.setImageBitmap(it);return}
        worker.execute {
            if(isDestroyed) return@execute
            val image=runCatching {
                val icon=packageManager.getActivityIcon(app)
                val px=dp(56).coerceAtMost(192)
                Bitmap.createBitmap(px,px,Bitmap.Config.ARGB_8888).also {
                    icon.setBounds(0,0,px,px);icon.draw(Canvas(it))
                }
            }.getOrNull() ?: return@execute
            cache.put(app,image)
            runOnUiThread { if(!isDestroyed && view.tag==app) view.setImageBitmap(image) }
        }
    }
    private data class App(val name:String,val id:ComponentName)
    private fun pick(i:Int) {
        val drawer=i<0
        val chosen=drawerApps()
        val (dialog,container)=sheet(if(drawer) t("管理抽屉应用","Manage drawer","ドロワーを編集") else t("选择应用","Select an app","アプリを選ぶ")+"   0${i+1}")
        val search=EditText(this).apply {
            background=box(bg,16);pad(14,12);setSingleLine();setTextColor(ink);textSize=16f
            hint=t("搜索名称或包名","Search name or package","名前・パッケージで検索");setHintTextColor(muted)
        }
        val column=container.parent as ScrollView
        val frame=column.parent as LinearLayout
        frame.removeView(column)
        frame.put(search,gap=12)
        val holder=FrameLayout(this)
        val list=ListView(this).apply {divider=null;isVerticalScrollBarEnabled=true}
        val empty=txt(t("正在载入应用…","Loading…","読み込み中…"),15,muted).apply {gravity=Gravity.CENTER}
        holder.addView(list);holder.addView(empty);list.emptyView=empty
        frame.put(holder,-1,dp((resources.configuration.screenHeightDp-(if(drawer) 280 else 220)).coerceIn(140,510)),gap=8)
        var apps=listOf<App>()
        var filtered=apps
        class Cells(val icon:ImageView,val title:TextView,val pkg:TextView,val check:View)
        val adapter=object:BaseAdapter() {
            override fun getCount()=filtered.size
            override fun getItem(i:Int)=filtered[i]
            override fun getItemId(i:Int)=i.toLong()
            override fun getView(index:Int,recycled:View?,parent:ViewGroup):View {
                val app=filtered[index]
                val item=recycled?:stack(true).apply {
                    pad(6,10)
                    val icon=ImageView(context)
                    val texts=stack()
                    val title=txt("",16,ink,true)
                    val pkg=txt("",12,muted)
                    for(v in listOf(title,pkg)) {v.maxLines=1;v.ellipsize=android.text.TextUtils.TruncateAt.END}
                    texts.put(title);texts.put(pkg,gap=4)
                    val check=mark(8,accent)
                    put(icon,dp(44),dp(44));put(texts,0,-2,1f,14);put(check,dp(20),dp(20),gap=6)
                    tag=Cells(icon,title,pkg,check)
                }
                val views=item.tag as Cells
                views.title.text=app.name;views.pkg.text=app.id.packageName
                views.check.visibility=if(if(drawer) app.id in chosen else slot(i)==app.id) View.VISIBLE else View.INVISIBLE
                loadIcon(views.icon,app.id)
                return item
            }
        }
        if(drawer) {
            dialog.setOnDismissListener { if(!isDestroyed && !isFinishing) render() }
            frame.put(pill(t("完成","Done","完了"),true){dialog.dismiss()},gap=6)
        }
        list.adapter=adapter
        list.setOnItemClickListener { _,_,index,_ ->
            if(drawer) {
                val id=filtered[index].id
                if(!chosen.remove(id)) chosen.add(id)
                prefs.edit().putString("drawerApps",chosen.joinToString("\n"){it.flattenToString()}).apply()
                adapter.notifyDataSetChanged()
                return@setOnItemClickListener
            }
            val apps=(0 until 6).mapNotNull { k ->
                if(k==i && slot(k)!=null) filtered[index].id else slot(k)
            }.toMutableList()
            if(slot(i)==null) apps.add(filtered[index].id)
            prefs.edit().apply {
                repeat(6) { k -> putString("slot$k",apps.getOrNull(k)?.flattenToString()) }
            }.apply()
            dialog.dismiss();render()
        }
        fun filter() {
            val q=search.text.toString().trim()
            filtered=apps.filter {it.name.contains(q,true)||it.id.packageName.contains(q,true)}
            adapter.notifyDataSetChanged()
            list.setSelection(0)
        }
        search.addTextChangedListener(object:android.text.TextWatcher {
            override fun beforeTextChanged(s:CharSequence?,a:Int,b:Int,c:Int){}
            override fun onTextChanged(s:CharSequence?,a:Int,b:Int,c:Int){filter()}
            override fun afterTextChanged(s:android.text.Editable?){}
        })
        worker.execute {
            val collator=java.text.Collator.getInstance()
            val found=packageManager.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER),0)
                .map {App(it.loadLabel(packageManager).toString(),ComponentName(it.activityInfo.packageName,it.activityInfo.name))}
                .distinctBy {it.id}.sortedWith { a,b -> collator.compare(a.name,b.name) }
            runOnUiThread {
                if(!isDestroyed && dialog.isShowing) {
                    apps=if(drawer) found.sortedByDescending {it.id in chosen} else found;empty.text=t("没有匹配的应用","No apps found","見つかりません");filter()
                }
            }
        }
    }
}
