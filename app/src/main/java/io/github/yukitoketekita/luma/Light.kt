package io.github.yukitoketekita.luma

import android.accessibilityservice.AccessibilityService
import android.app.*
import android.content.*
import android.content.res.Configuration
import android.graphics.*
import android.os.*
import android.view.*
import android.view.accessibility.AccessibilityEvent
import android.widget.Toast
import kotlin.math.*
import android.view.WindowManager.LayoutParams as LP

class Light : AccessibilityService(), SharedPreferences.OnSharedPreferenceChangeListener {
    companion object {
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
    override fun onServiceConnected() {
        connected=true
        preview={ if(dot!=null) show() }
        prefs.registerOnSharedPreferenceChangeListener(this)
        rebuild()
    }
    override fun onSharedPreferenceChanged(p: SharedPreferences?, key: String?) {
        if(key?.startsWith("pos")!=true && connected) rebuild()
    }
    override fun onConfigurationChanged(c: Configuration) {
        super.onConfigurationChanged(c)
        if(connected) rebuild()
    }
    private fun dispose() {
        main.removeCallbacksAndMessages(null)
        close()
        dot?.let { it.cancel(); wm.removeViewImmediate(it) }
        dot=null
    }
    override fun onDestroy() {
        connected=false
        preview=null
        prefs.unregisterOnSharedPreferenceChangeListener(this)
        dispose()
        super.onDestroy()
    }
    private fun rebuild() {
        dispose()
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
        dot=Orb().also { wm.addView(it,lp); it.idle() }
    }
    private fun close() {
        menu?.let { wm.removeViewImmediate(it) }
        menu=null
    }
    private fun show() {
        if(menu!=null) return
        val fan=Fan.layout(Point(lp.x+size/2f,lp.y+size/2f),width.toFloat(),height.toFloat(),dp(180).toFloat(),margin)
        val m=Palette(fan)
        menu=m
        val options=params(-1,-1)
        blurOn=prefs.getInt("back",2)==2 && Build.VERSION.SDK_INT>=31 && wm.isCrossWindowBlurEnabled
        if(blurOn && Build.VERSION.SDK_INT>=31) {
            options.flags=options.flags or LP.FLAG_BLUR_BEHIND
            options.setBlurBehindRadius(dp(12+prefs.getInt("blurPower",1)*10))
        }
        wm.addView(m,options)
        m.reveal()
    }
    private fun open(i: Int) {
        val current=menu ?: return
        if(current.closing) return
        current.closing=true
        if(current.speed==2) close() else {
            current.animate().alpha(0f).scaleX(.88f).scaleY(.88f).setDuration(if(current.speed==1) 75L else 125L)
                .withEndAction { if(menu===current) close() }.start()
        }
        if(i<0) return
        val target=slot(i)
        val intent=if(target==null) Intent(this,MainActivity::class.java) else Intent.makeMainActivity(target)
        try {
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
            if(target!=null && prefs.getBoolean("free:"+target.packageName,false)) {
                val options=ActivityOptions.makeBasic().setLaunchBounds(Rect(width/4,height/6,width*3/4,height*5/6))
                try { startActivity(intent,options.toBundle()) }
                catch (_: RuntimeException) { startActivity(intent) }
            } else startActivity(intent)
        } catch (_: RuntimeException) {
            Toast.makeText(this,t("启动失败，请重新选择应用","Select the app again","アプリを選び直してください"),Toast.LENGTH_SHORT).show()
        }
    }
    private fun act(action: Action) {
        val code=when(action) {
            Action.MENU -> return show()
            Action.OFF -> return
            Action.HOME -> GLOBAL_ACTION_HOME
            Action.BACK -> GLOBAL_ACTION_BACK
            Action.RECENTS -> GLOBAL_ACTION_RECENTS
            Action.SHADE -> GLOBAL_ACTION_NOTIFICATIONS
            Action.QUICK -> GLOBAL_ACTION_QUICK_SETTINGS
            Action.LOCK -> GLOBAL_ACTION_LOCK_SCREEN
            Action.SHOT -> GLOBAL_ACTION_TAKE_SCREENSHOT
        }
        fun perform() {
            if(!performGlobalAction(code)) Toast.makeText(this,t("系统操作失败","Action unavailable","操作できません"),Toast.LENGTH_SHORT).show()
        }
        if(action==Action.SHOT) {
            val current=dot ?: return
            current.alpha=0f
            main.postDelayed({ perform() },90)
            main.postDelayed({ current.alpha=1f; current.idle() },550)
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
        private val tap=Runnable { motion.reset(); act(binding(0)) }
        private val hold=Runnable { if(motion.hold()) { buzz(); act(binding(2)) } }
        fun idle() { main.removeCallbacks(fade); main.postDelayed(fade,3000) }
        fun cancel() {
            main.removeCallbacks(tap); main.removeCallbacks(hold); main.removeCallbacks(fade)
            motion.reset()
        }
        override fun onDraw(c: Canvas) {
            drawOrb(c,size,shape,glyph,paint,tone)
        }
        private fun press(down:Boolean) {
            val scale=if(down) .84f else 1f
            animate().cancel()
            animate().scaleX(scale).scaleY(scale).rotation(if(down) 15f else 0f)
                .setDuration(if(down) 105L else 245L)
                .setInterpolator(if(down) android.view.animation.DecelerateInterpolator() else android.view.animation.OvershootInterpolator(1.35f)).start()
        }
        private fun track(e:MotionEvent) {
            val dx=e.rawX-sx
            val dy=e.rawY-sy
            if(hypot(dx,dy)>slop) {
                main.removeCallbacks(hold)
                motion.move()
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
                    main.removeCallbacks(fade); main.removeCallbacks(tap)
                    press(true);alpha=1f
                    sx=e.rawX; sy=e.rawY; ox=lp.x; oy=lp.y
                    motion.down()
                    if(motion.phase==Phase.FIRST) main.postDelayed(hold,500)
                }
                MotionEvent.ACTION_MOVE -> track(e)
                MotionEvent.ACTION_UP -> {
                    main.removeCallbacks(hold)
                    track(e)
                    press(false)
                    when(motion.up()) {
                        Phase.FIRST -> main.postDelayed(tap,245)
                        Phase.SECOND -> act(binding(1))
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
                    press(false);cancel(); close(); idle()
                }
            }
            return true
        }
    }
    private inner class Palette(val fan: Fan) : View(this@Light) {
        var selected=-1
        val speed=prefs.getInt("speed",0)
        var closing=false
        private var progress=0f
        private val zoom=FloatArray(6)
        private val pulses=arrayOfNulls<android.animation.ValueAnimator>(6)
        private var opening:android.animation.ValueAnimator?=null
        private val ease=android.view.animation.OvershootInterpolator(.84f)
        fun reveal() {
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
            opening?.cancel();pulses.forEach {it?.cancel()};animate().cancel()
            super.onDetachedFromWindow()
        }
        val paint=Paint(Paint.ANTI_ALIAS_FLAG)
        val icons=List(6) { i -> slot(i)?.let { runCatching { packageManager.getActivityIcon(it) }.getOrNull() } }
        private val mode=prefs.getInt("back",2)
        private val tone=orbColor
        private val crystal=context.getDrawable(applicationInfo.icon)!!.mutate()
        private val shape=prefs.getInt("shape",3)
        private val rim=Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style=Paint.Style.STROKE;strokeWidth=resources.displayMetrics.density
        }
        private val base=minOf(dp(23).toFloat(),fan.chord*.37f,margin*.66f)
        private val frost=LinearGradient(0f,-base,base*.55f,base,
            intArrayOf(0xdfffffff.toInt(),0x65e3f3ff,0x459ad5ff,0xbbeaf9ff.toInt()),
            floatArrayOf(0f,.34f,.78f,1f),Shader.TileMode.CLAMP)
        private val lens=RadialGradient(0f,0f,base*1.52f,
            intArrayOf(tone,(tone and 0xffffff) or 0x77000000,tone and 0xffffff),
            floatArrayOf(0f,.65f,1f),Shader.TileMode.CLAMP)
        private var fingerX=fan.origin.x
        private var fingerY=fan.origin.y
        fun select(x: Float,y: Float,slide: Boolean) {
            fingerX=x;fingerY=y
            val next=fan.hit(x,y,slide)
            if(next!=selected) {
                pulse(selected,0f);pulse(next,1f)
                selected=next
                if(next>=0) buzz()
            }
            invalidate()
        }
        override fun onDraw(c: Canvas) {
            val o=fan.origin
            val phase=min(1f,progress*3)
            if(mode==2 && blurOn) c.drawColor(Color.argb((phase*18).toInt(),205,232,255))
            if(mode==2 && blurOn) {
                c.save()
                c.translate(o.x-size/2f,o.y-size/2f)
                drawOrb(c,size,shape,crystal,paint,tone)
                c.restore()
            }
            paint.style=Paint.Style.FILL
            fan.items.forEachIndexed { i,p ->
                val t=((progress-i*.028f)/.86f).coerceIn(0f,1f)
                if(t<=0f) return@forEachIndexed
                val growth=ease.getInterpolation(t)
                val dx=p.x-o.x
                val dy=p.y-o.y
                val z=zoom[i]
                val attraction=if(speed==2) 0f else z*.10f
                val x=o.x+dx*growth-dy*(1f-t)*t*.32f+(fingerX-p.x).coerceIn(-base,base)*attraction
                val y=o.y+dy*growth+dx*(1f-t)*t*.32f+(fingerY-p.y).coerceIn(-base,base)*attraction
                c.save()
                c.translate(x,y)
                val scale=growth*(1f+z*.20f)
                c.scale(scale,scale)
                val icon=icons[i]
                if(z>.01f) {
                    paint.shader=lens;paint.alpha=(z*245).toInt()
                    c.drawCircle(0f,0f,base*1.52f,paint)
                    paint.shader=null;paint.alpha=255
                }
                if(mode==1 || (mode==2 && blurOn) || icon==null || z>.01f) {
                    paint.shader=frost
                    c.drawCircle(0f,0f,base*1.08f,paint)
                    paint.shader=null
                    rim.color=0xdfffffff.toInt()
                    c.drawCircle(0f,0f,base*1.08f,rim)
                    rim.color=Color.argb(190,255,255,255)
                    c.drawArc(-base,-base,base,base,210f,65f,false,rim)
                }
                if(icon!=null) {
                    val r=(base*(if(mode==0 || mode==2 && !blurOn) 1f else .87f)).roundToInt()
                    icon.setBounds(-r,-r,r,r)
                    icon.draw(c)
                } else {
                    rim.color=0xff46769d.toInt();rim.strokeWidth=dp(2).toFloat()
                    rim.strokeCap=Paint.Cap.ROUND
                    c.drawLine(-base*.42f,0f,base*.42f,0f,rim)
                    c.drawLine(0f,-base*.42f,0f,base*.42f,rim)
                    rim.strokeWidth=resources.displayMetrics.density
                }
                c.restore()
            }
        }
        override fun onTouchEvent(e:MotionEvent): Boolean {
            if(closing) return true
            when(e.actionMasked) {
                MotionEvent.ACTION_DOWN, MotionEvent.ACTION_MOVE -> select(e.rawX,e.rawY,false)
                MotionEvent.ACTION_UP -> open(fan.hit(e.rawX,e.rawY,false))
                MotionEvent.ACTION_CANCEL -> close()
            }
            return true
        }
    }
}
