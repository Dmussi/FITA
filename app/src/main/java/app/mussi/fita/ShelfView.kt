package app.mussi.fita

import android.content.Context
import android.animation.ValueAnimator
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
    private var slide:ValueAnimator? = null
    private val targets = mutableListOf<Pair<RectF,Int>>()
    private var lastCover:Bitmap? = null
    private var wash:Bitmap? = null
    private val bold = Typeface.create("sans-serif",Typeface.BOLD)
    private val normal = Typeface.create("sans-serif-medium",Typeface.NORMAL)
    fun move(by:Int) {
        if(secondary) { page = Math.floorMod(page+by,3); invalidate(); return }
        if(items.isEmpty()) return
        if(opened) { reveal(false); return }
        val next = (index+by).coerceIn(0,items.lastIndex)
        if(next==index) return
        slide?.cancel()
        val distance = (offset + (next-index).coerceIn(-1,1)).coerceIn(-1.35f,1.35f)
        slide=ValueAnimator.ofFloat(distance,0f).apply {
            duration=245
            interpolator=android.view.animation.DecelerateInterpolator(1.6f)
            addUpdateListener { offset=it.animatedValue as Float; invalidate() }
            start()
        }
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
                    e.y<height*.135f || items.isEmpty() -> settings()
                    opened -> if(e.x<width/2f) reveal(false) else performClick()
                    e.y<height*.74f -> targets.lastOrNull { it.first.contains(e.x/unit,e.y/unit) }?.let { if(it.second==index) performClick() else move(it.second-index) }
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
        ink.typeface=if(size>=28f) bold else normal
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
        Pictures.get(this@ShelfView,g.label)?.let {
            art(it,RectF(-88f,-106f,88f,106f))
            return
        }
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
        label(g.system.uppercase(),0f,-28f,17f,Color.BLACK,90f)
        ink.color=0xff24243c.toInt(); drawCircle(0f,0f,14f,ink)
    }
    private fun Canvas.fade(bounds:RectF,shader:Shader) {
        ink.color=white
        ink.shader=shader
        drawRect(bounds,ink)
        ink.shader=null
    }
    private fun Canvas.ambient(w:Float, cover:Bitmap?) {
        drawColor(0xff101029.toInt())
        if(cover!=null && lastCover!==cover) {
            wash=Bitmap.createScaledBitmap(cover,6,5,true)
            lastCover=cover
        }
        val screen=RectF(0f,0f,w,600f)
        if(cover!=null) wash?.let {
            ink.color=white
            ink.alpha=110
            drawBitmap(it,null,screen,ink)
            ink.alpha=255
        }
        fade(screen,LinearGradient(0f,0f,0f,600f,
            intArrayOf(0xe1090b18.toInt(),0x4813112b,0xf4090a16.toInt(),0xff080913.toInt()),
            floatArrayOf(0f,.39f,.78f,1f),Shader.TileMode.CLAMP))
        fade(screen,RadialGradient(w/2,245f,380f,0x444aebcb,0x004aebcb,Shader.TileMode.CLAMP))
    }
    private fun Canvas.shadow(x:Float,y:Float,r:Float) {
        save(); translate(x,y); scale(r,21f)
        fade(RectF(-1f,-1f,1f,1f),RadialGradient(0f,0f,1f,0xba000000.toInt(),0,Shader.TileMode.CLAMP))
        restore()
    }
    private fun Canvas.gameBox(g:Entry,b:Bitmap?,x:Float,y:Float,t:Float,side:Float) {
        val face=RectF(-x,-y,x,y)
        val dark=0xff181925.toInt()
        val edge=10f*side
        box(RectF(-x+edge,-y+2,x+edge,y+4),5f,0xff090a13.toInt())
        box(RectF(-x+edge,-y+2,x+edge,y+1),5f,0xff4d5262.toInt())
        box(face,4f,dark)
        if(t>0f) {
            box(RectF(-x+7,-y+7,x-7,y-7),6f,0xff303242.toInt())
            val k=min((x-12)/100,(y-14)/122)
            save(); scale(k,k)
            box(RectF(-96f,-116f,96f,116f),12f,0xff101120.toInt())
            media(g); restore()
        }
        if(abs(t-.5f)<.003f) return
        save()
        translate(-x,0f)
        val camera=Camera()
        camera.setLocation(0f,0f,-19f)
        camera.rotateY(180f*t)
        val matrix=Matrix()
        camera.getMatrix(matrix); concat(matrix)
        translate(x,0f)
        if(t>.5f) {
            scale(-1f,1f)
            box(face,4f,0xff323444.toInt())
            val shot=Pictures.get(this@ShelfView,g.shot) ?: b
            if(shot!=null) art(shot,RectF(-x+12,-y+14,x-12,y-43))
            label(g.title,0f,y-16,16f,white,2*x-20)
        } else {
            clipPath(Path().apply { addRoundRect(face,4f,4f,Path.Direction.CW) })
            if(b!=null) art(b,face) else {
                box(face,4f,Color.HSVToColor(floatArrayOf(Math.floorMod(g.title.hashCode(),360).toFloat(),.62f,.46f)))
                label(g.system.uppercase(),0f,-y+28,16f,mint,2*x-24)
                label(g.title.take(2).uppercase(),0f,15f,58f,white,2*x-20)
                label(g.title,0f,y-24,17f,white,2*x-16)
            }
            fade(face,LinearGradient(-x,-y,x,y,intArrayOf(0x46ffffff,0x08ffffff,0x00ffffff,0x22000000),
                floatArrayOf(0f,.32f,.33f,1f),Shader.TileMode.CLAMP))
            fade(RectF(-x,-y,-x+12,y),LinearGradient(-x,0f,-x+12,0f,
                intArrayOf(0x66000000,0x45ffffff,0x2a000000,0),null,Shader.TileMode.CLAMP))
            box(RectF(-x,-y,x,-y+1.6f),0f,0x70ffffff)
            box(face,0f,Color.argb((abs(side)*100).toInt(),6,8,20))
        }
        restore()
    }
    private fun Canvas.row(w:Float,g:Entry,b:Bitmap?) {
        targets.clear()
        val count=(w/400).toInt()+3
        val ordered=(max(0,index-count)..min(items.lastIndex,index+count)).sortedByDescending { abs(it-index+offset) }
        val ratio=boxRatio(g.system,b?.let { it.width.toFloat()/it.height })
        val maxW=min(425f,w*.43f)
        val hero=min(maxW,328f*ratio)
        val openShift=min(hero,w*.44f)*.5f*angle
        for(i in ordered) {
            val game=items[i]
            val cover=Pictures.get(this@ShelfView,game.cover)
            val aspect=boxRatio(game.system,cover?.let { it.width.toFloat()/it.height })
            val d=i-index+offset
            val side=d.coerceIn(-1f,1f)
            val focus=1f-abs(side)
            val bw=min(217f,228f*aspect)*(1-focus)+min(maxW,328f*aspect)*focus
            val bh=bw/aspect
            val t=if(i==index) angle else 0f
            val cx=w/2+side*(hero/2+126f)+(d-side)*204f+
                if(i==index) openShift else sign(d)*openShift
            val cy=422f-bh/2-10f*focus
            if(cx+bw<0 || cx-bw>w) continue
            shadow(cx,426f,bw*.69f)
            if(t>0) shadow(cx-bw*t,426f,max(.1f,bw*.65f*t))
            targets.add(RectF(cx-bw/2,cy-bh/2,cx+bw/2,cy+bh/2) to i)
            save(); translate(cx,cy)
            val cam=Camera()
            cam.setLocation(0f,0f,-16f)
            cam.rotateY(-side*30f)
            val m=Matrix(); cam.getMatrix(m); concat(m)
            gameBox(game,cover,bw/2,bh/2,t,side)
            restore()
        }
        box(RectF(w/2-24,437f,w/2+24,440f),2f,mint)
    }
    private fun Canvas.hint(x:Float,key:String,text:String,accent:Boolean=false) {
        val width=if(key.length>1) 61f else 30f
        box(RectF(x,549f,x+width,579f),10f,if(accent) mint else 0xff2b2c40.toInt())
        label(key,x+width/2,570f,15f,if(accent) Color.BLACK else white,width-3)
        label(text,x+width+10,571f,18f,if(accent) white else muted,107f,Paint.Align.LEFT)
    }
    override fun onDraw(c:Canvas):Unit = with(c) {
        unit=height/600f
        val w=width/unit
        scale(unit,unit)
        val g=items.getOrNull(index)
        val b=Pictures.get(this@ShelfView,g?.cover)
        ambient(w,b)
        if(secondary) {
            if(g==null) { label("Open FITA on the main screen",w/2,300f,24f,white,w-40); return@with }
            val kind=when(g.system) { "psp" -> "UMD"; "psx" -> "DISC"; else -> "CARTRIDGE" }
            val current=Pictures.get(this@ShelfView,listOf(g.cover,g.shot,g.label)[page])
            label(listOf("COVER ART","SCREENSHOT",kind)[page],w/2,43f,18f,mint,w-40)
            shadow(w/2,482f,min(w*.42f,255f))
            if(current!=null) art(current,RectF(26f,68f,w-26,469f))
            else if(page==2) {
                save(); translate(w/2,270f); scale(1.6f,1.6f); media(g); restore()
            } else label("No artwork",w/2,270f,26f,muted,w-40)
            label(g.title,w/2,528f,31f,white,w-48)
            repeat(3) {
                val cx=w/2+(it-1)*30f
                val half=if(it==page) 12f else 4f
                box(RectF(cx-half,562f,cx+half,570f),4f,if(it==page) mint else 0xff626577.toInt())
            }
            return@with
        }
        mascot?.draw(this)
        label("F I T A",104f,55f,29f,mint,145f,Paint.Align.LEFT)
        label("Settings",w-36,51f,20f,white,112f,Paint.Align.RIGHT)
        if(g==null) {
            label(message,w/2,270f,32f,white,w-60)
            label("Tap or press A to set up your library",w/2,325f,22f,mint,w-60)
            return@with
        }
        label(systems.getValue(g.system).name.uppercase(),w/2,51f,21f,white,max(1f,w-410))
        fade(RectF(0f,391f,w,435f),LinearGradient(0f,391f,0f,435f,0x00101022,0x55383a51,Shader.TileMode.CLAMP))
        row(w,g,b)
        label("${index+1}  /  ${items.size}",w/2,467f,16f,muted,w-48)
        label(g.title,w/2,513f,37f,white,w-68)
        save()
        translate(w/2,0f)
        val factor=min(1f,w/680f)
        scale(factor,1f)
        if(opened) {
            hint(-116f,"A","Play",true)
            hint(-4f,"B","Close case")
        } else {
            hint(-310f,"A","Open case",true)
            hint(-148f,"D-pad","Browse")
            hint(24f,"L / R","System")
            hint(181f,"Start","Settings")
        }
        restore()
    }
}
