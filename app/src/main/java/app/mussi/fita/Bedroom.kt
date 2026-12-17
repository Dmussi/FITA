package app.mussi.fita

import android.graphics.*
import java.util.Calendar
import kotlin.math.*

// Coordinates refer to the 720 x 405 composition, before display cropping.
class Bedroom {
    private val paint=Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val vertices=FloatArray(49*28*2)
    private var lastMinute=-1L
    private var sun=0f
    private val motes=FloatArray(120) { kotlin.random.Random(it+1989).nextFloat() }
    private val window=RadialGradient(351f,118f,230f,0x99ffe4ba.toInt(),0x00ffe4ba,Shader.TileMode.CLAMP)
    private val lamp=RadialGradient(650f,174f,112f,0xafff9a37.toInt(),0x00ff9a37,Shader.TileMode.CLAMP)
    fun draw(c:Canvas,bitmap:Bitmap,t:Float,moving:Boolean) {
        val minute=System.currentTimeMillis()/60000L
        if(minute!=lastMinute) {
            lastMinute=minute
            val local=Calendar.getInstance()
            sun=daylight(local.get(Calendar.HOUR_OF_DAY)+local.get(Calendar.MINUTE)/60f)
        }
        paint.color=Color.WHITE
        if(moving) {
            var i=0
            for(row in 0..27) for(col in 0..48) {
                val x=col*15f
                val y=row*15f
                vertices[i++]=x+curtainOffset(x,y,t)
                vertices[i++]=y
            }
            c.drawBitmapMesh(bitmap,48,27,vertices,0,null,0,paint)
        } else c.drawBitmap(bitmap,null,RectF(0f,0f,720f,405f),paint)
        c.drawColor(Color.argb(((1f-sun)*102).toInt(),8,14,57))
        paint.shader=window
        paint.alpha=(sun*220).toInt()
        c.drawRect(0f,0f,720f,405f,paint)
        paint.shader=lamp
        paint.alpha=(170f-120f*sun+if(moving) 6f*sin(t*2) else 0f).toInt()
        c.drawRect(530f,60f,720f,290f,paint)
        paint.shader=null
        if(!moving) return
        for(i in motes.indices step 4) {
            val x=165+530*motes[i]+6*sin(.54f*t+i)
            val y=35+(motes[i+1]*270+t*(2+3*motes[i+2]))%270
            val alpha=sin(PI*(y-35)/270)*(85+42*sin(t+i))
            paint.color=Color.argb(alpha.toInt().coerceIn(0,255),255,235,191)
            c.drawCircle(x,y,.45f+motes[i+3]*.85f,paint)
        }
    }
    fun phosphor(c:Canvas,t:Float) {
        val screen=RectF(465f,126f,587f,221f)
        c.save()
        c.clipPath(Path().apply { addRoundRect(screen,11f,11f,Path.Direction.CW) })
        c.drawColor(Color.argb((11+4*sin(t*9f)+3*sin(t*17f)).toInt(),149,255,239))
        paint.color=0x0cbeffee
        val y=115f+(t*32f)%112f
        c.drawRect(465f,y,587f,y+9,paint)
        c.restore()
    }
}
