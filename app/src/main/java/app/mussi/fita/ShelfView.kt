package app.mussi.fita

import android.content.Context
import android.graphics.*
import android.view.*
import android.text.TextPaint
import android.text.TextUtils
import kotlin.math.*

class ShelfView(context:Context,val secondary:Boolean=false):View(context) {
    var items = emptyList<Entry>()
    var index = 0
    var message = "Choose your ROMs folder"
    var activate:()->Unit = {}
    var settings:()->Unit = {}
    var jump:(Int)->Unit = {}
    var page = 0
    var opened = false
        private set
    private var angle = 0f
    private var animation:android.animation.ValueAnimator? = null
    fun reveal(show:Boolean) {
        animation?.cancel()
        opened=show
        val target=if(show) 1f else 0f
        animation=android.animation.ValueAnimator.ofFloat(angle,target).apply {
            duration=(520*abs(target-angle)).toLong()
            addUpdateListener { angle=it.animatedValue as Float; invalidate() }
            start()
        }
    }
    private val mascot = context.getDrawable(context.applicationInfo.icon)?.apply { setBounds(30,10,92,76) }
    private val ink = TextPaint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val white = Color.rgb(246,244,255)
    private val mint = Color.rgb(102,249,203)
    private val muted = Color.rgb(180,182,210)
    private var start = 0f
    private var unit = 1f
    private var offset = 0f
    fun move(by:Int) {
        if(secondary) { page = Math.floorMod(page+by,3); invalidate(); return }
        if(items.isEmpty()) return
        if(opened) { reveal(false); return }
        val next = (index+by).coerceIn(0,items.lastIndex)
        if(next==index) return
        offset = (next-index).coerceIn(-1,1)*248f
        jump(next)
        invalidate()
    }
    override fun onTouchEvent(e:MotionEvent):Boolean {
        when(e.actionMasked) {
            MotionEvent.ACTION_DOWN -> start=e.x
            MotionEvent.ACTION_UP -> {
                val dx = e.x-start
                when {
                    abs(dx)>40*unit -> move(if(dx<0) 1 else -1)
                    secondary -> move(1)
                    e.y<height*.19f || items.isEmpty() -> settings()
                    opened -> if(e.x<width/2f) reveal(false) else performClick()
                    abs(e.x-width/2f)>124*unit && e.y<height*.74f -> move(((e.x-width/2f)/(248*unit)).roundToInt())
                    else -> performClick()
                }
            }
        }
        return true
    }
    override fun performClick():Boolean {
        super.performClick()
        if(items.isNotEmpty() && !opened) reveal(true) else if(angle==1f || items.isEmpty()) activate()
        return true
    }
    private fun Canvas.label(s:String,x:Float,y:Float,size:Float,color:Int,max:Float,align:Paint.Align=Paint.Align.CENTER) {
        ink.color=color; ink.textSize=size; ink.textAlign=align
        ink.typeface=Typeface.create("sans-serif-medium",Typeface.NORMAL)
        drawText(TextUtils.ellipsize(s,ink,max,TextUtils.TruncateAt.END).toString(),x,y,ink)
    }
    private fun Canvas.box(rect:RectF,r:Float,color:Int) {
        ink.color=color
        drawRoundRect(rect,r,r,ink)
    }
    private fun Canvas.art(b:Bitmap,area:RectF) {
        val scale=min(area.width()/b.width,area.height()/b.height)
        val x=b.width*scale/2; val y=b.height*scale/2
        ink.color=white
        drawBitmap(b,null,RectF(area.centerX()-x,area.centerY()-y,area.centerX()+x,area.centerY()+y),ink)
    }
    private fun Canvas.cart(g:Entry,selected:Boolean) {
        val bright=if(selected) mint else muted
        box(RectF(-107f,-125f,107f,125f),17f,if(selected) mint else 0xff171827.toInt())
        box(RectF(-104f,-122f,104f,117f),15f,if(selected) 0xffe4e3f1.toInt() else 0xff5a5b77.toInt())
        val dark=0xff191a30.toInt()
        label(g.system.uppercase(),0f,-94f,17f,dark,180f)
        val panel=RectF(-90f,-80f,90f,76f)
        box(panel,9f,dark)
        val b=Pictures.get(this@ShelfView,g.label)
        if(b!=null) art(b,panel) else {
            label(g.title.take(2).uppercase(),0f,3f,54f,bright,160f)
            label(g.title,0f,46f,15f,white,160f)
        }
        repeat(3) { val y=86f+it*8; box(RectF(-64f,y,64f,y+3),2f,0x55000000) }
    }
    private fun Canvas.media(g:Entry) {
        if(g.system!="psx" && g.system!="psp") {
            save()
            val k=if(g.system in setOf("nds","3ds")) .45f else .65f
            scale(k,k); cart(g,true); restore()
            return
        }
        if(g.system=="psp") box(RectF(-88f,-72f,88f,80f),38f,white)
        val radius=if(g.system=="psp") 65f else 89f
        ink.shader=SweepGradient(0f,0f,intArrayOf(white,mint,muted,white,0xffdda6ff.toInt(),white),null)
        drawCircle(0f,0f,radius,ink); ink.shader=null
        val b=Pictures.get(this@ShelfView,g.label)
        if(b!=null) {
            save(); clipPath(Path().apply { addCircle(0f,0f,radius-3,Path.Direction.CW) })
            art(b,RectF(-radius,-radius,radius,radius)); restore()
        } else label(g.system.uppercase(),0f,-28f,17f,Color.BLACK,90f)
        ink.color=0xff24243c.toInt(); drawCircle(0f,0f,14f,ink)
    }
    private fun Canvas.gameBox(g:Entry,t:Float,selected:Boolean) {
        val shell=RectF(-100f,-130f,100f,130f)
        box(RectF(-102f,-132f,102f,135f),9f,if(selected) mint else muted)
        box(shell,8f,0xff24243b.toInt())
        if(t>0f) {
            box(RectF(-94f,-122f,94f,122f),9f,0xff131324.toInt())
            media(g)
            label(if(g.system=="psp") "UMD" else if(g.system=="psx") "DISC" else "CARTRIDGE",0f,111f,12f,muted,174f)
        }
        if(abs(t-.5f)<.003f) return
        save()
        translate(-100f,0f)
        val flip=t>.5f
        val camera=Camera()
        camera.setLocation(0f,0f,-16f)
        camera.rotateY(180f*t)
        val matrix=Matrix()
        camera.getMatrix(matrix); concat(matrix)
        translate(100f,0f)
        box(shell,7f,if(flip) 0xff34334d.toInt() else 0xff151429.toInt())
        if(flip) {
            scale(-1f,1f)
            val shot=Pictures.get(this@ShelfView,g.shot)
            if(shot!=null) art(shot,RectF(-87f,-98f,87f,64f))
            else label(g.title.take(2).uppercase(),0f,5f,54f,mint,154f)
            label(g.title,0f,95f,15f,white,166f)
        } else {
            val cover=Pictures.get(this@ShelfView,g.cover)
            if(cover!=null) art(cover,RectF(-92f,-97f,94f,123f))
            else {
                box(RectF(-91f,-95f,94f,124f),4f,Color.HSVToColor(floatArrayOf(Math.floorMod(g.title.hashCode(),360).toFloat(),.58f,.53f)))
                label(g.title.take(2).uppercase(),0f,15f,58f,white,168f)
                label(g.title,0f,90f,16f,white,168f)
            }
            label(g.system.uppercase(),0f,-107f,16f,white,180f)
            box(RectF(-98f,-125f,-92f,125f),3f,0x55ffffff)
        }
        restore()
    }
    override fun onDraw(c:Canvas):Unit = with(c) {
        unit=height/600f
        val w=width/unit
        scale(unit,unit)
        ink.shader=RadialGradient(w/2,230f,560f,0xff3c305f.toInt(),0xff101121.toInt(),Shader.TileMode.CLAMP)
        drawRect(0f,0f,w,600f,ink); ink.shader=null
        val g=items.getOrNull(index)
        if(secondary) {
            if(g==null) { label("Open FITA on the main screen",w/2,300f,24f,white,w-40); return@with }
            val images=listOf(g.cover,g.shot,g.label)
            label(listOf("COVER","SCREENSHOT","CARTRIDGE")[page],w/2,46f,19f,mint,w-40)
            val b=Pictures.get(this@ShelfView,images[page])
            if(b!=null) art(b,RectF(24f,72f,w-24,474f))
            else label(if(images[page]==null) "No artwork" else g.system.uppercase(),w/2,270f,32f,muted,w-40)
            label(g.title,w/2,527f,30f,white,w-44)
            label("Tap to change view   ·   "+(page+1)+" / 3",w/2,570f,18f,muted,w-40)
            return@with
        }
        mascot?.draw(this)
        label("F I T A",104f,59f,30f,mint,160f,Paint.Align.LEFT)
        label("Library settings   +",w-40,57f,21f,white,225f,Paint.Align.RIGHT)
        if(g==null) {
            label(message,w/2,270f,32f,white,w-60)
            label("Tap or press A to set up your library",w/2,325f,22f,mint,w-60)
            return@with
        }
        box(RectF(0f,419f,w,437f),0f,0xff34344c.toInt())
        box(RectF(0f,419f,w,422f),0f,0xff747290.toInt())
        val count=(w/496).toInt()+2
        for(i in max(0,index-count)..min(items.lastIndex,index+count)) {
            save()
            val shift=if(i==index) 114f else if(i<index) -119f else 119f
            translate(w/2+(i-index)*248+offset+shift*angle,if(i==index) 258f else 299f)
            val k=if(i==index) 1.14f else .89f
            scale(k,k); gameBox(items[i],if(i==index) angle else 0f,i==index); restore()
        }
        label(systems[g.system]!!.name.uppercase()+"    /    "+(index+1)+" OF "+items.size,w/2,478f,17f,mint,w-40)
        label(g.title,w/2,525f,34f,white,w-70)
        label(if(opened) "A  Play       B  Close case" else "D-pad  Browse       A  Open case       Start  Settings       L / R  System",w/2,574f,18f,muted,w-40)
        if(abs(offset)>.5f) { offset*=.73f; postInvalidateOnAnimation() } else offset=0f
    }
}
