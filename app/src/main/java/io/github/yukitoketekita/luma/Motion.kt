package io.github.yukitoketekita.luma

import kotlin.math.*

enum class Action { MENU, RECENTS, SHOT, BACK, HOME, SHADE, QUICK, LOCK, OFF, DRAWER, MOVE }
val ringCommands=listOf(Action.SHOT,Action.RECENTS,Action.BACK,Action.HOME,Action.SHADE,Action.QUICK)
enum class Phase { IDLE, FIRST, WAITING, SECOND, DRAG, SELECT, DONE, HELD }

class Motion {
    var phase = Phase.IDLE
        private set
    fun down() { phase = if (phase == Phase.WAITING) Phase.SECOND else Phase.FIRST }
    fun hold(defer:Boolean=false): Boolean {
        if (phase != Phase.FIRST) return false
        phase = if(defer) Phase.HELD else Phase.DONE
        return true
    }
    fun move(direct:Boolean=false) {
        phase = when (phase) {
            Phase.FIRST -> if(direct) Phase.DRAG else Phase.SELECT
            Phase.HELD -> Phase.DRAG
            Phase.SECOND -> Phase.DRAG
            else -> phase
        }
    }
    fun up(): Phase {
        val old = phase
        phase = if (old == Phase.FIRST) Phase.WAITING else Phase.IDLE
        return old
    }
    fun reset() { phase = Phase.IDLE }
}

data class Point(val x: Float, val y: Float)
class Fan private constructor(val origin:Point,val radius:Float,val items:List<Point>,val step:Float,val trigger:Float=.40f) {
    constructor(origin:Point,radius:Float,right:Boolean,n:Int=6):this(origin,radius,List(n){i ->
        val angle=Math.toRadians(-75.0+150.0*i/(n-1))
        Point(origin.x+(if(right) -1 else 1)*radius*cos(angle).toFloat(),origin.y+radius*sin(angle).toFloat())
    },(150f/(n-1)))
    val chord=2*radius*sin(Math.toRadians(step.toDouble()/2)).toFloat()
    companion object {
        private val dirs=List(360) { a ->
            val theta=Math.toRadians(a.toDouble())
            Point(cos(theta).toFloat(),sin(theta).toFloat())
        }
        // Sample the continuous visible arc, including runs crossing zero degrees.
        fun layout(o:Point,width:Float,height:Float,maxRadius:Float,pad:Float,n:Int=6,trigger:Float=.40f):Fan {
            require(n in 1..8)
            val cap=min(maxRadius,(min(width,height)-2*pad)*.49f)
            var best:Fan?=null
            var bestScore=-1f
            for(k in 0..8) {
                val r=cap*(1f-k*.045f)
                val safe=BooleanArray(360) { a ->
                    val p=dirs[a]
                    val x=o.x+r*p.x;val y=o.y+r*p.y
                    x>=pad && x<=width-pad && y>=pad && y<=height-pad
                }
                var run=0;var count=0;var start=0
                for(a in 0 until 720) {
                    run=if(safe[a%360]) run+1 else 0
                    if(run>count) {count=run;start=a-run+1}
                    if(count==360) break
                }
                if(count<max(2,n)) continue
                val full=count==360
                val step=when {
                    n==1 -> 100f
                    full -> 360f/n
                    else -> min(360f/n,(count-1f)/(n-1))
                }
                val first=if(full) -90f else start+(count-1-(n-1)*step)/2
                val points=List(n) { i ->
                    val a=Math.toRadians((first+i*step).toDouble())
                    Point(o.x+r*cos(a).toFloat(),o.y+r*sin(a).toFloat())
                }
                val ordered=if(!full && points.first().y>points.last().y+1f) points.reversed() else points
                val candidate=Fan(o,r,ordered,step,trigger)
                val score=min(candidate.chord,pad*2.15f)+.09f*r
                if(score>bestScore) {bestScore=score;best=candidate}
                if(full) break
            }
            return requireNotNull(best)
        }
    }
    fun hit(x: Float, y: Float, slide: Boolean): Int {
        val dx = x - origin.x
        val dy = y - origin.y
        val dist = hypot(dx, dy)
        if (dist + .001f < radius * (if(slide) trigger else .4f)) return -1
        val factor = if (slide) radius / dist else 1f
        fun error(i: Int) = hypot(origin.x + dx*factor - items[i].x, origin.y + dy*factor - items[i].y)
        val best = items.indices.minBy { error(it) }
        val limit=if(slide) max(chord*.54f,2f*radius*sin(Math.toRadians(step/4.0)).toFloat()+.001f) else min(radius*.30f,chord*.50f)
        return if (error(best) <= limit) best else -1
    }
}

// A stable pair of targets, anchored at the finger even when the swipe
// threshold is much smaller than the radius of the application ring.
class WindowPair(val anchor:Point, origin:Point, app:Point, w:Float,h:Float,unit:Float) {
    val r=minOf(unit*24,min(w,h)*.135f)
    val items:List<Point>
    init {
        val pad=min(2.2f*r,min(w,h)*.19f)
        val gap=1.38f*r
        fun pair(dx:Float,dy:Float):List<Point> {
            val sx=abs(dy)*gap
            val sy=abs(dx)*gap
            val x=(anchor.x+dx*r*2.85f).coerceIn(pad+sx,w-pad-sx)
            val y=(anchor.y+dy*r*2.85f).coerceIn(pad+sy,h-pad-sy)
            return listOf(Point(x-sx,y-sy),Point(x+sx,y+sy))
        }
        fun Point.dist(q:Point)=hypot(x-q.x,y-q.y)
        items=listOf(pair(0f,-1f),pair(0f,1f),pair(1f,0f),pair(-1f,0f)).maxBy { pair ->
            pair.minOf {min(it.dist(anchor),3*r)}*4 +
                pair.minOf {min(it.dist(origin),3*r)} +
                pair.minOf {min(it.dist(app),2.6f*r)}
        }
    }
    fun hit(x:Float,y:Float):Int = items.indexOfFirst {hypot(x-it.x,y-it.y)<=r*1.28f}
}

fun restoreRequested(boot:Boolean,upgrade:Boolean,enabled:Boolean,onBoot:Boolean)=
    enabled && (upgrade || (boot && onBoot))

enum class BackgroundMode { ALLOWED, LIMITED, UID_LIMITED, UNKNOWN }
fun parseBackground(raw:String):BackgroundMode {
    val entries=Regex("""(?im)^\s*(Uid mode:\s*)?RUN_ANY_IN_BACKGROUND:\s*(\w+)""")
        .findAll(raw).map { (it.groupValues[1].isNotEmpty()) to it.groupValues[2].lowercase() }.toList()
    val restricted=setOf("ignore","deny","errored","foreground")
    return when {
        entries.any {it.first && it.second in restricted} -> BackgroundMode.UID_LIMITED
        entries.any {!it.first && it.second in restricted} -> BackgroundMode.LIMITED
        entries.isNotEmpty() && entries.all {it.second=="allow"} -> BackgroundMode.ALLOWED
        entries.isEmpty() && raw.lineSequence().any {it.trim()=="Default mode: allow"} -> BackgroundMode.ALLOWED
        else -> BackgroundMode.UNKNOWN
    }
}

enum class DrawerMode(val delayMs:Long) { RELEASE(0), WINDOW(400), AUTO(550) }

data class Tray(val columns:Int,val rows:Int,val left:Int,val top:Int,val cell:Int,val pad:Int) {
    val width get()=columns*cell+pad*2
    val height get()=rows*cell+pad*2
    companion object {
        fun place(count:Int,x:Int,y:Int,w:Int,h:Int,density:Float):Tray {
            fun px(n:Int)=(n*density).roundToInt()
            val cell=px(52)
            val pad=px(8)
            val cols=minOf(count.coerceAtLeast(1),5,((w-4*pad)/cell).coerceAtLeast(1))
            val rows=minOf(((count+cols-1)/cols).coerceAtLeast(1),4,((h-px(80)-2*pad)/cell).coerceAtLeast(1))
            val width=cols*cell+2*pad
            val height=rows*cell+2*pad
            val left=(x-width/2).coerceIn(pad,maxOf(pad,w-width-pad))
            val low=minOf(px(32),maxOf(0,h-height)/2)
            val high=maxOf(low,h-height-px(44))
            val top=if(y+px(12)<=high || y<h/2) y+px(12) else y-height-px(12)
            return Tray(cols,rows,left,top.coerceIn(low,high),cell,pad)
        }
    }
}

fun snowTurn(shape:Int,direction:Int,animations:Boolean):Float =
    if(shape!=3 || !animations) 0f else when(direction) {
        0 -> 360f
        1 -> -360f
        else -> 0f
    }

fun tapDelay(single: Action, double: Action): Long = when {
    single != Action.BACK -> 245L
    double == Action.OFF -> 0L
    else -> 150L
}

fun remainingTurn(angle: Float, sweep: Float): Float {
    if (sweep == 0f) return 0f
    val progress = (angle * sign(sweep)) % 360f
    return if (progress == 0f) 0f else sign(sweep) * ((360f - progress) % 360f)
}
