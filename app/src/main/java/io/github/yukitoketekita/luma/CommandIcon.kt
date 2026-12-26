package io.github.yukitoketekita.luma

import android.graphics.*
import android.graphics.drawable.Drawable

// Null denotes the lightning entry. Commands share one high-contrast palette.
internal class CommandIcon(private val action:Action?) : Drawable() {
    private val pen=Paint(Paint.ANTI_ALIAS_FLAG).apply {
        strokeCap=Paint.Cap.ROUND
        strokeJoin=Paint.Join.ROUND
    }
    private val path=Path()
    private var opacity=255
    override fun getIntrinsicWidth()=48
    override fun getIntrinsicHeight()=48
    override fun setAlpha(alpha:Int) { opacity=alpha; invalidateSelf() }
    override fun setColorFilter(filter:ColorFilter?) { pen.colorFilter=filter; invalidateSelf() }
    @Deprecated("Compatibility with Android 10")
    override fun getOpacity()=PixelFormat.TRANSLUCENT
    override fun draw(canvas:Canvas) {
        val b=bounds
        canvas.save()
        canvas.translate(b.left.toFloat(),b.top.toFloat())
        canvas.scale(b.width()/48f,b.height()/48f)
        pen.style=Paint.Style.FILL
        pen.color=if(action==null) 0xff195f9e.toInt() else 0xffe6f4ff.toInt()
        pen.alpha=opacity
        canvas.drawCircle(24f,24f,23f,pen)
        pen.color=if(action==null) Color.WHITE else 0xff144c80.toInt()
        pen.alpha=opacity
        pen.style=Paint.Style.STROKE
        pen.strokeWidth=2.4f
        path.reset()
        when(action) {
            null -> {
                pen.style=Paint.Style.FILL
                path.moveTo(27f,9f);path.lineTo(13f,26f);path.lineTo(22f,26f)
                path.lineTo(20f,39f);path.lineTo(35f,20f);path.lineTo(26f,20f);path.close()
            }
            Action.SHOT -> {
                repeat(4) {
                    canvas.drawLine(13f,19f,13f,13f,pen)
                    canvas.drawLine(13f,13f,19f,13f,pen)
                    canvas.rotate(90f,24f,24f)
                }
                canvas.drawCircle(24f,24f,5f,pen)
            }
            Action.BACK -> {path.moveTo(28f,14f);path.lineTo(18f,24f);path.lineTo(28f,34f)}
            Action.HOME -> {
                path.moveTo(13f,22f);path.lineTo(24f,13f);path.lineTo(35f,22f)
                path.lineTo(35f,35f);path.lineTo(27f,35f);path.lineTo(27f,27f)
                path.lineTo(21f,27f);path.lineTo(21f,35f);path.lineTo(13f,35f);path.close()
            }
            Action.RECENTS -> {
                canvas.drawRoundRect(16f,13f,32f,35f,3f,3f,pen)
                canvas.drawLine(11f,17f,11f,31f,pen);canvas.drawLine(37f,17f,37f,31f,pen)
            }
            Action.SHADE -> {
                path.moveTo(13f,31f);path.quadTo(16f,28f,16f,21f)
                path.cubicTo(16f,10f,32f,10f,32f,21f)
                path.quadTo(32f,28f,35f,31f);path.close()
                canvas.drawLine(22f,35f,26f,35f,pen)
            }
            Action.LOCK -> {
                canvas.drawRoundRect(14f,21f,34f,36f,3f,3f,pen)
                path.moveTo(18f,21f);path.lineTo(18f,17f)
                path.cubicTo(18f,9f,30f,9f,30f,17f)
                path.lineTo(30f,21f)
                canvas.drawLine(24f,27f,24f,30f,pen)
            }
            Action.QUICK -> repeat(3) { i ->
                val y=15f+i*9f
                val x=if(i==1) 29f else 19f
                canvas.drawLine(13f,y,x-3f,y,pen);canvas.drawLine(x+3f,y,35f,y,pen)
                canvas.drawCircle(x,y,3f,pen)
            }
            else -> Unit
        }
        canvas.drawPath(path,pen)
        canvas.restore()
    }
}
