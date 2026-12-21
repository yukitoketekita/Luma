package io.github.yukitoketekita.luma

import kotlin.math.*

enum class Action { MENU, RECENTS, SHOT, BACK, HOME, SHADE, QUICK, LOCK, OFF }
enum class Phase { IDLE, FIRST, WAITING, SECOND, DRAG, SELECT, DONE }

class Motion {
    var phase = Phase.IDLE
        private set
    fun down() { phase = if (phase == Phase.WAITING) Phase.SECOND else Phase.FIRST }
    fun hold(): Boolean {
        if (phase != Phase.FIRST) return false
        phase = Phase.DONE
        return true
    }
    fun move() {
        phase = when (phase) {
            Phase.FIRST -> Phase.SELECT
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
class Fan private constructor(val origin:Point,val radius:Float,val items:List<Point>,val step:Float) {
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
        fun layout(o:Point,width:Float,height:Float,maxRadius:Float,pad:Float):Fan {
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
                if(count<6) continue
                val full=count==360
                val step=if(full) 60f else min(48f,(count-1)/5f)
                val first=if(full) -90f else start+(count-1-5*step)/2
                val points=List(6) { i ->
                    val a=Math.toRadians((first+i*step).toDouble())
                    Point(o.x+r*cos(a).toFloat(),o.y+r*sin(a).toFloat())
                }
                val ordered=if(!full && points.first().y>points.last().y+1f) points.reversed() else points
                val candidate=Fan(o,r,ordered,step)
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
        if (dist < radius * .40f) return -1
        val factor = if (slide) radius / dist else 1f
        fun error(i: Int) = hypot(origin.x + dx*factor - items[i].x, origin.y + dy*factor - items[i].y)
        val best = items.indices.minBy { error(it) }
        val limit=if(slide) chord*.54f else min(radius*.30f,chord*.50f)
        return if (error(best) <= limit) best else -1
    }
}
