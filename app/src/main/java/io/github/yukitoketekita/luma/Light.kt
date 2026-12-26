package io.github.yukitoketekita.luma

import android.accessibilityservice.AccessibilityService
import android.app.*
import android.content.*
import android.content.res.Configuration
import android.graphics.*
import android.os.*
import android.view.*
import android.view.accessibility.AccessibilityEvent
import android.widget.*
import kotlin.math.*
import android.view.WindowManager.LayoutParams as LP

class Light : AccessibilityService(), SharedPreferences.OnSharedPreferenceChangeListener {
    companion object {
        var attached=false
        var reload:(()->Unit)?=null
        var connected=false
        var preview: (() -> Unit)?=null
    }
    private val wm by lazy { getSystemService(WindowManager::class.java) }
    private val main=Handler(Looper.getMainLooper())
    private var dot: Orb?=null
    private var menu: Palette?=null
    private val flags=LP.FLAG_NOT_FOCUSABLE or LP.FLAG_LAYOUT_IN_SCREEN
    private fun params(w:Int,h:Int) = LP(w,h,LP.TYPE_ACCESSIBILITY_OVERLAY,flags,PixelFormat.TRANSLUCENT).apply {
        gravity=Gravity.TOP or Gravity.LEFT
        if(Build.VERSION.SDK_INT>=30) fitInsetsTypesCompat()
    }
    private fun LP.fitInsetsTypesCompat() { if(Build.VERSION.SDK_INT>=30) setFitInsetsTypes(0) }
    @Suppress("DEPRECATION") // Android 10 has no WindowMetrics
    private fun bounds(): Rect {
        if(Build.VERSION.SDK_INT>=30) return wm.currentWindowMetrics.bounds
        val p=android.graphics.Point()
        wm.defaultDisplay.getRealSize(p)
        return Rect(0,0,p.x,p.y)
    }
    private val configKey get() = "pos"+resources.configuration.orientation
    private var width=0
    private var height=0
    private var margin=0f
    private var size=0
    private var blurOn=false
    private lateinit var lp: LP
    private val haptic get()=prefs.getBoolean("haptic",true)
    private fun buzz() { if(haptic) dot?.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK) }
    override fun onAccessibilityEvent(e: AccessibilityEvent?) {}
    override fun onInterrupt() { dot?.cancel(); close() }
    private var listening=false
    private val unlocked=object:BroadcastReceiver() {
        override fun onReceive(context:Context,intent:Intent) {
            if(intent.action==Intent.ACTION_USER_PRESENT && connected && prefs.getBoolean("enabled",true)
                && dot?.isAttachedToWindow!=true) rebuild()
        }
    }
    override fun onServiceConnected() {
        super.onServiceConnected()
        if(!listening) {
            val filter=IntentFilter(Intent.ACTION_USER_PRESENT)
            if(Build.VERSION.SDK_INT>=33) registerReceiver(unlocked,filter,Context.RECEIVER_NOT_EXPORTED)
            else registerReceiver(unlocked,filter)
            listening=true
        }
        reload={rebuild()}
        connected=true
        preview={ if(dot!=null) show() }
        prefs.registerOnSharedPreferenceChangeListener(this)
        rebuild()
        if(prefs.getBoolean(RESIDENT,false) && prefs.getBoolean(BOOT,true)) syncResident()
        Resident.changed?.invoke()
    }
    override fun onSharedPreferenceChanged(p: SharedPreferences?, key: String?) {
        if(key?.startsWith("pos")!=true && key?.startsWith("keep.")!=true && connected) rebuild()
    }
    override fun onConfigurationChanged(c: Configuration) {
        super.onConfigurationChanged(c)
        if(connected) rebuild()
    }
    private fun dispose() {
        main.removeCallbacksAndMessages(null)
        close()
        attached=false
        val old=dot
        dot=null
        old?.let { it.cancel(); remove(it) }
    }
    private fun remove(v:View) {
        try {wm.removeViewImmediate(v)} catch(_:IllegalArgumentException) { /* Already detached by WindowManager. */ }
    }
    override fun onDestroy() {
        if(listening) unregisterReceiver(unlocked)
        reload=null
        connected=false
        preview=null
        prefs.unregisterOnSharedPreferenceChangeListener(this)
        dispose()
        if(!accessGranted()) stopService(Intent(this,Resident::class.java))
        else Resident.update()
        Resident.changed?.invoke()
        super.onDestroy()
    }
    private fun rebuild(attempt:Int=0) {
        dispose()
        try {
            attach()
            if(dot!=null) return
        } catch(e:WindowManager.BadTokenException) {
            android.util.Log.w("Luma","Overlay token temporarily unavailable",e)
            retryAttach(attempt)
        } catch(e:WindowManager.InvalidDisplayException) {
            android.util.Log.w("Luma","Display changing",e)
            retryAttach(attempt)
        }
        Resident.update()
    }
    private fun retryAttach(attempt:Int) {
        if(attempt<3) main.postDelayed({if(connected) rebuild(attempt+1)},350L shl attempt)
    }
    private fun attach() {
        if(!prefs.getBoolean("enabled",true)) return
        val b=bounds()
        width=b.width(); height=b.height()
        size=dp(32+8*prefs.getInt("size",1))
        if(min(width,height)<dp(120)) return
        margin=min(dp(33).toFloat(),min(width,height)*.10f)
        lp=params(size,size)
        val legacy=if(prefs.getBoolean(configKey+"R",true)) width-size-dp(4) else dp(4)
        lp.x=(prefs.getFloat(configKey+"X",legacy.toFloat()/(width-size))*(width-size)).roundToInt().coerceIn(0,width-size)
        lp.y=(height*prefs.getFloat(configKey,.57f)-size/2f).roundToInt().coerceIn(0,height-size)
        dot=Orb().also { orb ->
            orb.addOnAttachStateChangeListener(object:View.OnAttachStateChangeListener {
                override fun onViewAttachedToWindow(v:View) {
                    attached=true
                    Resident.update()
                }
                override fun onViewDetachedFromWindow(v:View) {
                    if(dot!==v || !connected) return
                    attached=false
                    Resident.update()
                    main.postDelayed({ if(connected && dot===v && !v.isAttachedToWindow) rebuild() },400)
                }
            })
            wm.addView(orb,lp)
            orb.idle()
        }
    }
    private var drawer:View?=null
    private var drag:DrawerDrag?=null
    private val pen=Paint(Paint.ANTI_ALIAS_FLAG).apply {
        strokeCap=Paint.Cap.ROUND
        strokeJoin=Paint.Join.ROUND
    }
    private fun drawPair(c:Canvas,p:WindowPair,choice:Int) {
        p.items.forEachIndexed { i,pt ->
            val active=choice==i
            val color=if(i==0) 0xff116dc1.toInt() else 0xff7051bd.toInt()
            val pale=if(i==0) 0xffd9efff.toInt() else 0xffeee5ff.toInt()
            c.save()
            c.translate(pt.x,pt.y)
            val u=p.r/24f*(if(active) 1.14f else 1f)
            c.scale(u,u)
            pen.style=Paint.Style.FILL
            pen.color=0x20203954
            c.drawCircle(0f,1.5f,25f,pen)
            pen.color=if(active) color else pale
            c.drawCircle(0f,0f,24f,pen)
            pen.style=Paint.Style.STROKE
            pen.color=Color.WHITE
            pen.strokeWidth=1.6f
            c.drawCircle(0f,0f,23.5f,pen)
            pen.color=if(active) Color.WHITE else color
            pen.strokeWidth=2.3f
            if(i==0) {
                c.drawRoundRect(-11f,-9f,11f,9f,2.7f,2.7f,pen)
                pen.style=Paint.Style.FILL
                c.drawRoundRect(-2f,-1f,8f,6f,1.3f,1.3f,pen)
            } else {
                repeat(4) {
                    c.drawLine(-10f,-4f,-10f,-10f,pen)
                    c.drawLine(-10f,-10f,-4f,-10f,pen)
                    c.rotate(90f)
                }
            }
            c.restore()
        }
    }
    private val drawerMode get()=DrawerMode.entries.getOrElse(prefs.getInt("drawerMode",1)) {DrawerMode.WINDOW}
    private inner class DrawerDrag(val grid:GridView,val entries:List<ComponentName>,val start:Point,
                                   val overlay:View,val mode:DrawerMode) {
        private val location=IntArray(2)
        private var finger=start
        private var anchor=start
        private var moved=false
        private var selected=-1
        private var highlighted:View?=null
        private var scroll=0
        private var pair:WindowPair?=null
        private var choice=-1
        private val step=object:Runnable {
            override fun run() {
                if(drag!==this@DrawerDrag || scroll==0 || pair!=null) return
                grid.scrollListBy(scroll*dp(5))
                update(finger.x,finger.y)
            }
        }
        private val hold=Runnable {
            if(drag===this && selected in entries.indices && scroll==0 && pair==null) expand()
        }
        fun expand() {
            grid.removeCallbacks(hold)
            if(selected !in entries.indices || drag!==this) return
            val app=entries[selected]
            when(mode) {
                DrawerMode.RELEASE -> return
                DrawerMode.AUTO -> {
                    buzz()
                    dot?.motion?.reset()
                    close()
                    launch(app,-1)
                }
                DrawerMode.WINDOW -> {
                    pair=WindowPair(finger,start,finger,width.toFloat(),height.toFloat(),resources.displayMetrics.density)
                    buzz()
                    overlay.invalidate()
                }
            }
        }
        fun paint(c:Canvas) { pair?.let { drawPair(c,it,choice) } }
        fun stop() {
            grid.removeCallbacks(step)
            grid.removeCallbacks(hold)
            highlighted?.background=null
        }
        fun update(x:Float,y:Float,direct:Boolean=false) {
            finger=Point(x,y)
            if(!direct && !moved && hypot(x-start.x,y-start.y)<dp(12)) return
            moved=true
            pair?.let {
                val hit=it.hit(x,y)
                if(choice!=hit) {
                    choice=hit
                    if(hit>=0) buzz()
                    overlay.invalidate()
                }
                return
            }
            grid.removeCallbacks(step)
            grid.getLocationOnScreen(location)
            val u=(x-location[0]).toInt()
            val v=(y-location[1]).toInt()
            val inside=u in 0 until grid.width && v in 0 until grid.height
            val band=min(dp(11),grid.height/5)
            scroll=when {
                !inside || direct -> 0
                v<band && grid.canScrollVertically(-1) -> -1
                v>=grid.height-band && grid.canScrollVertically(1) -> 1
                else -> 0
            }
            if(scroll!=0) grid.postOnAnimation(step)
            val index=if(inside && scroll==0) grid.pointToPosition(u,v) else -1
            val child=if(index in entries.indices) grid.getChildAt(index-grid.firstVisiblePosition) else null
            val changed=child!==highlighted || selected!=index
            if(changed) {
                highlighted?.background=null
                highlighted=child
                selected=if(child!=null) index else -1
                if(child!=null) {
                    child.background=android.graphics.drawable.GradientDrawable().apply {
                        cornerRadius=dp(15).toFloat()
                        setColor(0x5050afff)
                        setStroke(dp(2),0xff58adf2.toInt())
                    }
                    buzz()
                }
            }
            if(changed || hypot(x-anchor.x,y-anchor.y)>dp(9)) {
                grid.removeCallbacks(hold)
                anchor=finger
                if(selected>=0 && mode!=DrawerMode.RELEASE && !direct) grid.postDelayed(hold,mode.delayMs)
            }
        }
        fun release() {
            if(!moved) {
                stop()
                drag=null
                dismissPalette()
                return
            }
            val app=entries.getOrNull(selected)
            close()
            if(app!=null && (pair==null || choice>=0)) launch(app,choice)
        }
    }

    private fun showDrawer(start:Point?=null,at:Point?=null) {
        if(start==null) close()
        val entries=drawerApps()
        val mode=drawerMode
        val origin=start ?: at ?: Point(lp.x+size/2f,lp.y+size/2f)
        val tray=Tray.place(entries.size,origin.x.toInt(),origin.y.toInt(),width,height,resources.displayMetrics.density)
        val dark=resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK==Configuration.UI_MODE_NIGHT_YES
        val panel=FrameLayout(this).apply {
            isClickable=true
            background=android.graphics.drawable.GradientDrawable().apply {
                cornerRadius=dp(21).toFloat()
                setColor(if(dark) 0xf21a2b3c.toInt() else 0xf2f2f9ff.toInt())
                setStroke(dp(1),0x66ffffff)
            }
            elevation=dp(5).toFloat()
            setPadding(tray.pad,tray.pad,tray.pad,tray.pad)
        }
        val grid=GridView(this).apply {
            numColumns=tray.columns
            stretchMode=GridView.STRETCH_COLUMN_WIDTH
            isVerticalScrollBarEnabled=false
            adapter=object:BaseAdapter() {
                override fun getCount()=entries.size
                override fun getItem(i:Int)=entries[i]
                override fun getItemId(i:Int)=i.toLong()
                override fun getView(i:Int,old:View?,parent:ViewGroup):View {
                    val cell=old as? ImageView ?: ImageView(this@Light).apply {
                        layoutParams=AbsListView.LayoutParams(-1,tray.cell)
                        setPadding(dp(7),dp(7),dp(7),dp(7))
                        scaleType=ImageView.ScaleType.FIT_CENTER
                    }
                    val app=entries[i]
                    val info=runCatching { packageManager.getActivityInfo(app,0) }.getOrNull()
                    cell.background=null
                    cell.setImageDrawable(info?.loadIcon(packageManager) ?: packageManager.defaultActivityIcon)
                    cell.contentDescription=info?.loadLabel(packageManager) ?: app.packageName
                    return cell
                }
            }
            setOnItemClickListener { _,_,i,_ -> if(drawer!=null && drag==null) {close();launch(entries[i],-1)} }
        }
        val layer=object:FrameLayout(this) {
            private var down=Point(0f,0f)
            private var armed=false
            private val begin=Runnable {
                if(drawer!==this || !armed || drag!=null) return@Runnable
                armed=false
                val cancel=MotionEvent.obtain(0,SystemClock.uptimeMillis(),MotionEvent.ACTION_CANCEL,0f,0f,0)
                super.dispatchTouchEvent(cancel)
                cancel.recycle()
                val d=DrawerDrag(grid,entries,down,this,mode)
                drag=d
                d.update(down.x,down.y,true)
                d.expand()
            }
            override fun onDetachedFromWindow() {
                removeCallbacks(begin)
                super.onDetachedFromWindow()
            }
            override fun dispatchDraw(canvas:Canvas) {
                super.dispatchDraw(canvas)
                drag?.paint(canvas)
            }
            override fun dispatchTouchEvent(e:MotionEvent):Boolean {
                val x=e.rawX;val y=e.rawY
                val d=drag
                if(d!=null) {
                    when(e.actionMasked) {
                        MotionEvent.ACTION_MOVE -> d.update(x,y)
                        MotionEvent.ACTION_UP -> {d.update(x,y);d.release()}
                        MotionEvent.ACTION_POINTER_DOWN,MotionEvent.ACTION_CANCEL -> close()
                    }
                    return true
                }
                if(e.actionMasked==MotionEvent.ACTION_DOWN && mode!=DrawerMode.RELEASE) {
                    val pos=IntArray(2)
                    grid.getLocationOnScreen(pos)
                    down=Point(x,y)
                    armed=grid.pointToPosition((x-pos[0]).toInt(),(y-pos[1]).toInt()) in entries.indices
                    if(armed) postDelayed(begin,mode.delayMs)
                } else if(e.actionMasked!=MotionEvent.ACTION_MOVE || hypot(x-down.x,y-down.y)>dp(8)) {
                    armed=false;removeCallbacks(begin)
                }
                return super.dispatchTouchEvent(e)
            }
        }.apply { setOnClickListener {close()} }
        if(entries.isEmpty()) {
            panel.addView(TextView(this).apply {
                text="+";textSize=28f;gravity=Gravity.CENTER;setTextColor(0xff579ed9.toInt())
                contentDescription=t("添加应用","Add apps","アプリを追加")
                setOnClickListener {
                    close()
                    startActivity(Intent(this@Light,MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        .putExtra("drawerSetup",true))
                }
            },-1,-1)
        } else panel.addView(grid,-1,-1)
        val layout=FrameLayout.LayoutParams(tray.width,tray.height,Gravity.TOP or Gravity.LEFT)
        layout.leftMargin=tray.left;layout.topMargin=tray.top
        if(start!=null) drag=DrawerDrag(grid,entries,start,layer,mode)
        layer.addView(panel,layout)
        drawer=layer
        val options=params(-1,-1)
        if(start==null && prefs.getInt("back",2)==2 && Build.VERSION.SDK_INT>=31 && wm.isCrossWindowBlurEnabled) {
            options.flags=options.flags or LP.FLAG_BLUR_BEHIND
            options.setBlurBehindRadius(dp(12+prefs.getInt("blurPower",1)*10))
        }
        wm.addView(layer,options)
        if(prefs.getInt("speed",0)!=2) {
            panel.alpha=0f
            panel.animate().alpha(1f).setDuration(125).start()
        }
    }
    private fun close() {
        drag?.stop();drag=null
        drawer?.let {remove(it)}
        drawer=null
        dismissPalette()
    }
    private fun dismissPalette() {
        menu?.let { remove(it) }
        menu=null
        dot?.invalidate()
    }
    private data class Entry(val icon:android.graphics.drawable.Drawable,
        val app:ComponentName?=null,val command:Action?=null)
    private fun commands()=selectedCommands().map { Entry(CommandIcon(it),command=it) }
    private fun layoutFor(n:Int)=Fan.layout(Point(lp.x+size/2f,lp.y+size/2f),
        width.toFloat(),height.toFloat(),dp(prefs.getInt("radius",180)).toFloat(),
        margin,n,prefs.getInt("trigger",40)/100f)
    private var lastEmptyHint = -3000L
    private fun show(singleTurn:Boolean=false) {
        if(menu!=null) return
        val mode=prefs.getInt("ringMode",0)
        val apps=mutableListOf<Entry>()
        if(mode!=1) for(i in 0 until 6) {
            val app=slot(i) ?: continue
            runCatching { packageManager.getActivityIcon(app) }.getOrNull()?.let { apps.add(Entry(it,app)) }

        }

        if(mode!=1 && prefs.getBoolean("drawerRing",false)) {
            val icon=getDrawable(resources.getIdentifier("drawer","drawable",packageName))!!
            apps.add(Entry(icon,command=Action.DRAWER))
        }
        if(mode==1 || (mode==0 && apps.isEmpty())) apps.addAll(commands())
        else if(mode==0 && selectedCommands().isNotEmpty()) apps.add(Entry(CommandIcon(null),command=Action.MENU))
        if(apps.isEmpty()) {
            val now=SystemClock.uptimeMillis()
            if(now-lastEmptyHint>2000L) {
                lastEmptyHint=now
                val hint=if(mode==2) t("请先添加快捷应用","Add a pinned app first","アプリを追加してください")
                    else t("请在快捷菜单中添加操作","Add actions in Menu","メニューで操作を追加してください")
                Toast.makeText(this,hint,Toast.LENGTH_SHORT).show()
            }
            return
        }
        val fan=layoutFor(apps.size)

        val m=Palette(fan,apps)
        menu=m
        dot?.invalidate()
        val options=params(-1,-1)
        blurOn=prefs.getInt("back",2)==2 && Build.VERSION.SDK_INT>=31 && wm.isCrossWindowBlurEnabled
        if(blurOn && Build.VERSION.SDK_INT>=31) {
            options.flags=options.flags or LP.FLAG_BLUR_BEHIND
            options.setBlurBehindRadius(dp(12+prefs.getInt("blurPower",1)*10))
        }
        wm.addView(m,options)
        m.reveal(singleTurn)
    }
    private fun open(i: Int) {
        drag?.let { it.release();return }
        val current=menu ?: return
        if(current.closing) return
        val choice=current.choice
        val picking=current.pair!=null
        val target=current.apps.getOrNull(i)
        if(target?.command==Action.MENU) {
            current.showCommands(false)
            return
        }
        if(target?.command!=null && target.command in availableCommands) {
            current.closing=true
            dot?.finishSpin()
            close()
            act(target.command)
            return
        }
        current.closing=true
        dot?.finishSpin()
        if(current.speed==2) close() else {
            current.animate().alpha(0f).scaleX(.88f).scaleY(.88f).setDuration(if(current.speed==1) 75L else 125L)
                .withEndAction { if(menu===current) close() }.start()
        }
        if(i<0 || (picking && choice<0)) return
        if(target==null) return
        if(target.command==Action.DRAWER) return showDrawer(at=current.fan.items[i])
        target.app?.let { launch(it,choice) }
    }
    private fun launch(target:ComponentName,choice:Int) {
        val intent=Intent.makeMainActivity(target).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        try {
            if(choice==1) {
                val options=ActivityOptions.makeBasic().toBundle()
                options.putInt("android.activity.windowingMode",1)
                try { startActivity(intent,options); return }
                catch (_:RuntimeException) {
                    Toast.makeText(this,t("全屏请求失败，改用普通启动","Opening normally","通常起動します"),Toast.LENGTH_SHORT).show()
                }
            } else if(choice==0 || prefs.getBoolean("free:"+target.packageName,false)) {
                val w=min(width*3/4,dp(480))
                val h=min(height*4/5,dp(720))
                val x=(width-w)/2
                val y=(height-h)/2
                val options=ActivityOptions.makeBasic().setLaunchBounds(Rect(x,y,x+w,y+h)).toBundle()
                // AOSP WINDOWING_MODE_FREEFORM. OEMs may silently ignore this hint.
                options.putInt("android.activity.windowingMode",5)
                val request=Intent(intent)
                if(prefs.getBoolean("separate:"+target.packageName,false))
                    request.addFlags(Intent.FLAG_ACTIVITY_MULTIPLE_TASK)
                try { startActivity(request,options); return }
                catch (_: RuntimeException) {
                    Toast.makeText(this,t("小窗请求失败，改用普通启动","Window request failed. Opening normally.","小窓を使用できないため通常起動します"),Toast.LENGTH_SHORT).show()
                }
            }
            startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED))
        } catch (_: RuntimeException) {
            Toast.makeText(this,t("启动失败，请重新选择应用","Select the app again","アプリを選び直してください"),Toast.LENGTH_SHORT).show()
        }
    }
    private fun act(action: Action,singleTurn:Boolean=false) {
        if(singleTurn && action!=Action.SHOT) dot?.turnOnce()
        val code=when(action) {
            Action.MENU -> return show(singleTurn)
            Action.DRAWER -> return showDrawer()
            Action.OFF, Action.MOVE -> return
            Action.HOME -> GLOBAL_ACTION_HOME
            Action.BACK -> GLOBAL_ACTION_BACK
            Action.RECENTS -> GLOBAL_ACTION_RECENTS
            Action.SHADE -> GLOBAL_ACTION_NOTIFICATIONS
            Action.QUICK -> GLOBAL_ACTION_QUICK_SETTINGS
            Action.LOCK -> GLOBAL_ACTION_LOCK_SCREEN
            Action.SHOT -> GLOBAL_ACTION_TAKE_SCREENSHOT
        }
        fun perform() {
            val done=try { performGlobalAction(code) } catch(e:RuntimeException) {
                android.util.Log.w("Luma","System action declined: $action",e)
                false
            }
            if(!done) Toast.makeText(this,t("系统操作失败","Action unavailable","操作できません"),Toast.LENGTH_SHORT).show()
        }
        if(action==Action.SHOT) {
            val current=dot ?: return
            current.alpha=0f
            main.postDelayed({ perform() },90)
            main.postDelayed({
                if(dot===current) {
                    current.alpha=1f
                    if(singleTurn) current.turnOnce()
                    current.idle()
                }
            },550)
        } else perform()
    }
    private inner class Orb : View(this@Light) {
        val motion=Motion()
        private val paint=Paint(Paint.ANTI_ALIAS_FLAG)
        private val shape=prefs.getInt("shape",3)
        private val glyph=context.getDrawable(applicationInfo.icon)!!.mutate()
        private val tone=orbColor
        private val slop=max(ViewConfiguration.get(context).scaledTouchSlop,dp(12))
        private var sx=0f
        private var sy=0f
        private var ox=0
        private var oy=0
        private val fade=Runnable { animate().alpha(.2f*(1+prefs.getInt("opacity",2))).setDuration(380).setInterpolator(android.view.animation.DecelerateInterpolator()).start() }
        private val endDragWindow=Runnable { motion.reset() }
        private val tap=Runnable { motion.reset(); act(binding(0),true) }
        private var directDrag=false
        private val hold=Runnable {
            if(motion.hold(directDrag)) {
                buzz()
                if(!directDrag) act(binding(2),true)
            }
        }
        private var turn:android.animation.ValueAnimator?=null
        var degrees=0f
            private set
        private var spinning=false
        private fun sweep()=snowTurn(shape,prefs.getInt("spin",0),android.animation.ValueAnimator.areAnimatorsEnabled())
        fun turnOnce() = rotateBy(sweep(),false)
        fun beginSpin() {
            if(!spinning) rotateBy(sweep(),true)
        }
        fun finishSpin() {
            if(!spinning) return
            val left=remainingTurn(degrees,sweep())
            spinning=false
            turn?.cancel()
            rotateBy(left,false)
        }
        private fun rotateBy(delta:Float,loop:Boolean) {
            if(delta==0f) return
            turn?.cancel()
            spinning=loop
            val from=degrees%360f
            turn=android.animation.ValueAnimator.ofFloat(from,from+delta).apply {
                duration=if(loop) 4800L else maxOf(1L,(650f*abs(delta)/360f).roundToLong())
                repeatCount=if(loop) android.animation.ValueAnimator.INFINITE else 0
                interpolator=if(loop) android.view.animation.LinearInterpolator()
                    else android.view.animation.AccelerateDecelerateInterpolator()
                addUpdateListener {
                    degrees=it.animatedValue as Float
                    if(menu==null) invalidate() else menu?.invalidate()
                }
                start()
            }
        }
        fun idle() { main.removeCallbacks(fade); main.postDelayed(fade,3000) }
        fun cancel(dispose:Boolean=true) {
            if(dispose) { turn?.cancel();turn=null;degrees=0f;spinning=false } else finishSpin()
            main.removeCallbacks(endDragWindow); main.removeCallbacks(tap); main.removeCallbacks(hold); main.removeCallbacks(fade)
            motion.reset()
        }
        override fun onDraw(c: Canvas) {
            if(menu==null) {
                c.save()
                c.rotate(degrees,size/2f,size/2f)
                drawOrb(c,size,shape,glyph,paint,tone)
                c.restore()
            }
        }
        private fun press(down:Boolean) {
            val scale=if(down) .84f else 1f
            animate().cancel()
            animate().scaleX(scale).scaleY(scale)
                .setDuration(if(down) 105L else 245L)
                .setInterpolator(if(down) android.view.animation.DecelerateInterpolator() else android.view.animation.OvershootInterpolator(1.35f)).start()
        }
        private fun track(e:MotionEvent) {
            val dx=e.rawX-sx
            val dy=e.rawY-sy
            if(hypot(dx,dy)>slop) {
                main.removeCallbacks(hold)
                motion.move(directDrag)
            }
            when(motion.phase) {
                Phase.DRAG -> {
                    lp.x=(ox+dx).roundToInt().coerceIn(0,this@Light.width-size)
                    lp.y=(oy+dy).roundToInt().coerceIn(0,this@Light.height-size)
                    wm.updateViewLayout(this,lp)
                }
                Phase.SELECT -> if(binding(3)==Action.MENU) {
                    show()
                    menu?.select(e.rawX,e.rawY,true)
                }
                else -> Unit
            }
        }
        override fun onTouchEvent(e: MotionEvent): Boolean {
            when(e.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    main.removeCallbacks(fade); main.removeCallbacks(endDragWindow); main.removeCallbacks(tap)
                    press(true);alpha=1f
                    sx=e.rawX; sy=e.rawY; ox=lp.x; oy=lp.y
                    directDrag=binding(3)==Action.MOVE
                    motion.down()
                    if(motion.phase==Phase.FIRST) main.postDelayed(hold,500)
                }
                MotionEvent.ACTION_MOVE -> track(e)
                MotionEvent.ACTION_UP -> {
                    main.removeCallbacks(hold)
                    track(e)
                    press(false)
                    when(motion.up()) {
                        Phase.HELD -> act(binding(2),true)
                        Phase.FIRST -> {
                            val delay=tapDelay(binding(0),binding(1))
                            if(delay==0L) {
                                act(Action.BACK,true)
                                main.postDelayed(endDragWindow,245)
                            } else main.postDelayed(tap,delay)
                        }
                        Phase.SECOND -> if(tapDelay(binding(0),binding(1))==0L)
                            act(Action.BACK,true) else act(binding(1))
                        Phase.SELECT -> if(binding(3)==Action.MENU) open(menu?.selected ?: -1) else act(binding(3))
                        Phase.DRAG -> {
                            prefs.edit().putFloat(configKey+"X",lp.x.toFloat()/(this@Light.width-size))
                                .putFloat(configKey,(lp.y+size/2f)/this@Light.height).apply()
                        }
                        else -> Unit
                    }
                    idle()
                }
                MotionEvent.ACTION_CANCEL, MotionEvent.ACTION_POINTER_DOWN -> {
                    if(motion.phase==Phase.DRAG) { lp.x=ox;lp.y=oy;wm.updateViewLayout(this,lp) }
                    press(false);cancel(false); close(); idle()
                }
            }
            return true
        }
    }
    private inner class Palette(var fan:Fan,var apps:List<Entry>) : View(this@Light) {
        var selected=-1
        val speed=prefs.getInt("speed",0)
        var closing=false
        private var progress=0f
        private val zoom=FloatArray(8)
        private val pulses=arrayOfNulls<android.animation.ValueAnimator>(8)
        private var opening:android.animation.ValueAnimator?=null
        private val ease=android.view.animation.OvershootInterpolator(.84f)
        private var slideSpin=false
        fun reveal(singleTurn:Boolean) {
            slideSpin=!singleTurn
            if(slideSpin) dot?.beginSpin()
            pivotX=fan.origin.x;pivotY=fan.origin.y
            if(speed==2) {progress=1f;invalidate();return}
            opening=android.animation.ValueAnimator.ofFloat(0f,1f).apply {
                duration=if(speed==0) 295L else 165L
                interpolator=android.view.animation.LinearInterpolator()
                addUpdateListener { progress=it.animatedValue as Float; invalidate() }
                start()
            }
        }
        private fun pulse(index:Int,goal:Float) {
            if(index<0) return
            pulses[index]?.cancel()
            if(speed==2) {zoom[index]=goal;return}
            pulses[index]=android.animation.ValueAnimator.ofFloat(zoom[index],goal).apply {
                duration=115
                interpolator=android.view.animation.DecelerateInterpolator()
                addUpdateListener {zoom[index]=it.animatedValue as Float;invalidate()}
                start()
            }
        }
        override fun onDetachedFromWindow() {
            removeCallbacks(expand)
            if(slideSpin) dot?.finishSpin()
            opening?.cancel();pulses.forEach {it?.cancel()};animate().cancel()
            super.onDetachedFromWindow()
        }
        val paint=Paint(Paint.ANTI_ALIAS_FLAG)
        private val mode=prefs.getInt("back",2)
        private val tone=orbColor
        private val crystal=context.getDrawable(applicationInfo.icon)!!.mutate()
        private val shape=prefs.getInt("shape",3)
        private val rim=Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style=Paint.Style.STROKE;strokeWidth=resources.displayMetrics.density
        }
        private val base get()=minOf(dp(23).toFloat(),fan.chord*.37f,margin*.66f)
        private val frost=LinearGradient(0f,-base,base*.55f,base,
            intArrayOf(0xdfffffff.toInt(),0x65e3f3ff,0x459ad5ff,0xbbeaf9ff.toInt()),
            floatArrayOf(0f,.34f,.78f,1f),Shader.TileMode.CLAMP)
        private val lens=RadialGradient(0f,0f,base*1.52f,
            intArrayOf(tone,(tone and 0xffffff) or 0x77000000,tone and 0xffffff),
            floatArrayOf(0f,.65f,1f),Shader.TileMode.CLAMP)
        private var fingerX=fan.origin.x
        private var fingerY=fan.origin.y
        private val hover=prefs.getBoolean("hoverWindow",true)
        var pair:WindowPair?=null
            private set
        var choice=-1
            private set
        private var anchor=fan.origin
        private var entryPoint:Point?=null
        fun showCommands(fromHover:Boolean) {
            removeCallbacks(expand)
            opening?.cancel()
            pulses.forEach { it?.cancel() }
            zoom.fill(0f)
            selected=-1
            entryPoint=if(fromHover) Point(fingerX,fingerY) else null
            val choices=commands()
            if(choices.isEmpty()) {close();return}
            apps=choices
            fan=layoutFor(apps.size)
            progress=1f
            dot?.finishSpin()
            buzz()
            invalidate()
        }
        private val expand=Runnable {
            if(menu===this && !closing && selected>=0 && pair==null) {
                if(apps[selected].command==Action.MENU) {
                    showCommands(true)
                    return@Runnable
                }
                if(apps[selected].command==Action.DRAWER) {
                    if(slideSpin) dot?.finishSpin()
                    showDrawer(Point(fingerX,fingerY))
                    buzz()
                    invalidate()
                    return@Runnable
                }
                pair=WindowPair(Point(fingerX,fingerY),fan.origin,fan.items[selected],
                    width.toFloat(),height.toFloat(),resources.displayMetrics.density)
                buzz()
                invalidate()
            }
        }
        fun select(x: Float,y: Float,slide: Boolean) {
            if(closing) return
            drag?.let {it.update(x,y);return}
            fingerX=x;fingerY=y
            pair?.let {
                val hit=if(hypot(x-fan.origin.x,y-fan.origin.y)<min(dp(18).toFloat(),fan.radius*.22f)) -1 else it.hit(x,y)
                if(choice!=hit) {
                    if(slideSpin) { if(hit<0) dot?.finishSpin() else dot?.beginSpin() }
                    choice=hit
                    if(hit>=0) buzz()
                    invalidate()
                }
                return
            }
            // A stationary release after the menu swap must never fire a command.
            entryPoint?.let {
                if(hypot(x-it.x,y-it.y)<dp(16)) return
                entryPoint=null
            }
            val next=fan.hit(x,y,slide)
            val changed=next!=selected
            if(changed) {
                if(slideSpin) { if(next<0) dot?.finishSpin() else dot?.beginSpin() }
                pulse(selected,0f);pulse(next,1f)
                selected=next
                if(next>=0) buzz()
            }
            if(changed || hypot(x-anchor.x,y-anchor.y)>dp(10)) {
                removeCallbacks(expand)
                anchor=Point(x,y)
                if(next>=0) {
                    val item=apps[next]
                    if(item.command==Action.MENU || item.command==Action.DRAWER || (hover && item.app!=null))
                        postDelayed(expand,400)
                }
            }
            invalidate()
        }
        override fun onDraw(c: Canvas) {
            if(drag!=null) return
            val o=fan.origin
            val phase=min(1f,progress*3)
            if(mode==2 && blurOn) c.drawColor(Color.argb((phase*18).toInt(),205,232,255))
            c.save()
            c.rotate(dot?.degrees ?: 0f,o.x,o.y)
            c.translate(o.x-size/2f,o.y-size/2f)
            drawOrb(c,size,shape,crystal,paint,tone)
            c.restore()
            paint.style=Paint.Style.FILL
            fan.items.forEachIndexed { i,p ->
                if(pair!=null && selected!=i) return@forEachIndexed
                val t=((progress-i*.028f)/.83f).coerceIn(0f,1f)
                if(t<=0f) return@forEachIndexed
                val growth=ease.getInterpolation(t)
                val dx=p.x-o.x
                val dy=p.y-o.y
                val z=zoom[i]
                val attraction=if(speed==2 || pair!=null) 0f else z*.10f
                val x=o.x+dx*growth-dy*(1f-t)*t*.32f+(fingerX-p.x).coerceIn(-base,base)*attraction
                val y=o.y+dy*growth+dx*(1f-t)*t*.32f+(fingerY-p.y).coerceIn(-base,base)*attraction
                c.save()
                c.translate(x,y)
                val scale=growth*(1f+z*.20f)
                c.scale(scale,scale)
                val icon=apps[i].icon
                if(z>.01f) {
                    paint.shader=lens;paint.alpha=(z*245).toInt()
                    c.drawCircle(0f,0f,base*1.52f,paint)
                    paint.shader=null;paint.alpha=255
                }
                if(mode==1 || (mode==2 && blurOn) || z>.01f) {
                    paint.shader=frost
                    c.drawCircle(0f,0f,base*1.08f,paint)
                    paint.shader=null
                    rim.color=0xdfffffff.toInt()
                    c.drawCircle(0f,0f,base*1.08f,rim)
                    rim.color=Color.argb(190,255,255,255)
                    c.drawArc(-base,-base,base,base,210f,65f,false,rim)
                }
                val r=(base*(if(mode==0 || mode==2 && !blurOn) 1f else .87f)).roundToInt()
                icon.setBounds(-r,-r,r,r)
                icon.draw(c)
                c.restore()
            }
            pair?.let {drawPair(c,it,choice)}
        }
        override fun onTouchEvent(e:MotionEvent): Boolean {
            if(closing) return true
            when(e.actionMasked) {
                MotionEvent.ACTION_DOWN, MotionEvent.ACTION_MOVE -> select(e.rawX,e.rawY,false)
                MotionEvent.ACTION_UP -> { select(e.rawX,e.rawY,false); open(selected) }
                MotionEvent.ACTION_CANCEL, MotionEvent.ACTION_POINTER_DOWN -> close()
            }
            return true
        }
    }
}
