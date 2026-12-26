package io.github.yukitoketekita.luma

fun main() {
    check(tapDelay(Action.BACK,Action.OFF)==0L)
    check(tapDelay(Action.BACK,Action.RECENTS)==150L)
    check(tapDelay(Action.MENU,Action.OFF)==245L)
    for (d in listOf(-1f,1f)) {
        for (i in 1..719) {
            val left=remainingTurn(i*d,360f*d)
            check(left*d in 0f..359f && (i*d+left)%360f==0f)
        }
    }
    check(remainingTurn(0f,360f)==0f && remainingTurn(45f,0f)==0f)
    println("Back delays and continuous rotation OK")
    check(snowTurn(3,0,true)==360f)
    check(snowTurn(3,1,true)==-360f)
    check(snowTurn(3,2,true)==0f)
    check(snowTurn(3,0,false)==0f)
    for (shape in 0..2) check(snowTurn(shape,0,true)==0f)
    println("Snowflake direction and disabled cases OK")
    var trays=0
    for((w,h) in listOf(1280 to 800,800 to 1280,360 to 640,640 to 360,120 to 120,3040 to 1904)) {
        for(d in listOf(1f,1.5f,2.75f).filter {minOf(w,h)>=120*it})
        for(n in listOf(0,1,2,3,4,5,6,9,20,21,80))
        for(x in listOf(0,w/4,w/2,w)) for(y in listOf(0,h/2,h)) {
            val t=Tray.place(n,x,y,w,h,d)
            check(t.left>=0 && t.top>=0 && t.left+t.width<=w && t.top+t.height<=h)
            check(t.columns in 1..5 && t.rows in 1..4)
            if(n==5 && w==1280 && d==1f) check(t.width==276 && t.height==68)
            trays++
        }
    }
    check(DrawerMode.WINDOW.delayMs==400L && DrawerMode.AUTO.delayMs==550L)
    println("$trays drawer layouts OK")
    val outputs=listOf(
        "No operations.\nDefault mode: allow" to BackgroundMode.ALLOWED,
        "RUN_ANY_IN_BACKGROUND: allow; time=+15m" to BackgroundMode.ALLOWED,
        "RUN_ANY_IN_BACKGROUND: ignore" to BackgroundMode.LIMITED,
        "RUN_ANY_IN_BACKGROUND: foreground" to BackgroundMode.LIMITED,
        "Uid mode: RUN_ANY_IN_BACKGROUND: ignore\nRUN_ANY_IN_BACKGROUND: allow" to BackgroundMode.UID_LIMITED,
        "Uid mode: RUN_ANY_IN_BACKGROUND: allow" to BackgroundMode.ALLOWED,
        "Error: permission denied" to BackgroundMode.UNKNOWN,
        "RUN_ANY_IN_BACKGROUND: unsupported" to BackgroundMode.UNKNOWN,
        "No operations." to BackgroundMode.UNKNOWN,
        "" to BackgroundMode.UNKNOWN
    )
    outputs.forEach { (raw,expected) -> check(parseBackground(raw)==expected) {raw} }
    println("Shizuku: ${outputs.size} AppOps parser cases OK")
    for(boot in listOf(true,false)) for(upgrade in listOf(true,false)) for(enabled in listOf(true,false)) for(allow in listOf(true,false)) {
        val expected=when { !enabled -> false; upgrade -> true; boot -> allow; else -> false }
        check(restoreRequested(boot,upgrade,enabled,allow)==expected)
    }
    println("16 startup combinations OK")
    val m=Motion()
    m.down(); check(m.up()==Phase.FIRST); check(m.phase==Phase.WAITING)
    m.down(); check(!m.hold()); check(m.up()==Phase.SECOND)
    m.down(); check(m.hold()); m.move(); check(m.up()==Phase.DONE)
    m.down(); m.move(); check(!m.hold()); check(m.up()==Phase.SELECT)
    m.down(); m.up(); m.down(); m.move(); check(m.up()==Phase.DRAG)
    m.down(); m.reset(); check(!m.hold()); check(m.phase==Phase.IDLE)
    check(Action.DRAWER.ordinal==9 && Action.MOVE.ordinal==10)
    m.down();m.move(true);check(!m.hold(true));check(m.up()==Phase.DRAG)
    m.down();check(m.hold(true));m.move(true);check(m.up()==Phase.DRAG)
    m.down();check(m.hold(true));check(m.up()==Phase.HELD)
    m.down();m.move(true);m.reset();check(m.phase==Phase.IDLE)
    m.down();check(m.up()==Phase.FIRST);m.down();check(m.up()==Phase.SECOND)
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
            for(n in 1..8) for(r in listOf(80f,180f,300f)) {
            val threshold=when(r) {80f -> .25f;180f -> .4f;else -> 1f}
            val f=Fan.layout(o,w.toFloat(),h.toFloat(),r,pad,n,threshold)
            check(f.items.size==n && f.radius<=r)
            check(f.hit(o.x,o.y,true)==-1)
            f.items.forEachIndexed { i,p ->
                check(p.x>=pad-.01f && p.y>=pad-.01f && p.x<=w-pad+.01f && p.y<=h-pad+.01f)
                check(f.hit(p.x,p.y,true)==i && f.hit(p.x,p.y,false)==i)
                check(f.hit(o.x+(p.x-o.x)*threshold,o.y+(p.y-o.y)*threshold,true)==i)
                check(f.hit(o.x+(p.x-o.x)*(threshold-.02f),o.y+(p.y-o.y)*(threshold-.02f),true)==-1)
            }
            layouts++
            }
        }
    }
    var pairs=0
    for((w,h) in listOf(320 to 480,480 to 320,1280 to 800,800 to 1280,280 to 280,120 to 120)) {
        for(i in 0..20) for(j in 0..20) for(k in 0..7) {
            val a=Point(w*i/20f,h*j/20f)
            val rad=k*Math.PI/4
            val o=Point(a.x+80*kotlin.math.cos(rad).toFloat(),a.y+80*kotlin.math.sin(rad).toFloat())
            val pair=WindowPair(a,o,a,w.toFloat(),h.toFloat(),1f)
            check(pair.hit(a.x,a.y)==-1) {"anchor $w $h $a $o ${pair.items}"}
            pair.items.forEachIndexed { index,pt ->
                check(pair.hit(pt.x,pt.y)==index)
                check(pt.x>=pair.r && pt.x<=w-pair.r && pt.y>=pair.r && pt.y<=h-pair.r)
            }
            pairs++
        }
    }
    println("$pairs pairs OK")
    println("$layouts layouts OK")
    println("Gestures OK. $cases radial selections OK.")
}
