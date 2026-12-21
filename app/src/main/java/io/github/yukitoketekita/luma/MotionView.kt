package io.github.yukitoketekita.luma

import android.graphics.*
import android.graphics.drawable.Drawable

const val ICE=0xff80c8f6.toInt()
val android.content.Context.orbColor get()=prefs.getInt("orbColor",ICE)

fun drawOrb(c:Canvas,size:Int,shape:Int,glyph:Drawable,pen:Paint,tone:Int) {
    if(shape==3) {
        glyph.setTint(tone)
        glyph.setBounds(0,0,size,size)
        glyph.draw(c)
        return
    }
    val r=size/2f
    pen.style=if(shape==1) Paint.Style.STROKE else Paint.Style.FILL
    pen.strokeWidth=r*.16f
    pen.color=tone
    c.drawCircle(r,r,r*.87f,pen)
    if(shape==0) {
        pen.color=Color.argb(143,255,255,255)
        c.drawCircle(r,r,r*.62f,pen)
        pen.color=Color.WHITE
        c.drawCircle(r,r,r*.40f,pen)
    }
}
