package io.github.yukitoketekita.luma

fun main() {
    val m=Motion()
    m.down(); check(m.up()==Phase.FIRST); check(m.phase==Phase.WAITING)
    m.down(); check(!m.hold()); check(m.up()==Phase.SECOND)
    m.down(); check(m.hold()); m.move(); check(m.up()==Phase.DONE)
    m.down(); m.move(); check(!m.hold()); check(m.up()==Phase.SELECT)
    m.down(); m.up(); m.down(); m.move(); check(m.up()==Phase.DRAG)
    m.down(); m.reset(); check(!m.hold()); check(m.phase==Phase.IDLE)
    var cases=0
    for (right in listOf(true,false)) for (r in 60..132) {
        val o=Point(if(right) 750f else 25f,330f)
        val f=Fan(o,r.toFloat(),right)
        for ((i,p) in f.items.withIndex()) {
            check(f.hit(p.x,p.y,false)==i)
            for (scale in listOf(.5f,1f,1.8f,3f)) {
                check(f.hit(o.x+scale*(p.x-o.x),o.y+scale*(p.y-o.y),true)==i)
                cases++
            }
        }
        check(f.hit(o.x,o.y,true)==-1)
        check(f.hit(o.x+10,o.y,false)==-1)
        check(f.hit(o.x+(if(right) r else -r),o.y,true)==-1)
    }
    var layouts=0
    for ((w,h) in listOf(1280 to 800,800 to 1280,360 to 640,640 to 360,320 to 480,280 to 280)) {
        val pad=minOf(33f,minOf(w,h)*.10f)
        for (u in 0..20) for(v in 0..20) {
            val o=Point(16f+(w-32)*u/20f,16f+(h-32)*v/20f)
            val f=Fan.layout(o,w.toFloat(),h.toFloat(),180f,pad)
            check(f.hit(o.x,o.y,true)==-1)
            f.items.forEachIndexed { i,p ->
                check(p.x>=pad-.01f && p.y>=pad-.01f && p.x<=w-pad+.01f && p.y<=h-pad+.01f)
                check(f.hit(p.x,p.y,true)==i && f.hit(p.x,p.y,false)==i)
                check(f.hit(o.x+(p.x-o.x)*.65f,o.y+(p.y-o.y)*.65f,true)==i)
            }
            layouts++
        }
    }
    println("$layouts layouts OK")
    println("Gestures OK. $cases radial selections OK.")
}
