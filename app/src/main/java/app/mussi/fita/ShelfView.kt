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
    var pageChanged:(Int)->Unit = {}
    var systemStep:(Int)->Unit = {}
    var systemRange=IntRange.EMPTY
    var browse:()->Unit = {}
    var favorite:()->Unit = {}
    var tab=0
        private set
    var starts=listOf<Int>()
    var homeGames=listOf<Int>()
    var manual:()->Unit={}
    var showFanart=false
    private var launches=0
    private var date=""
    private var hasHistory=false
    private val prefs=context.getSharedPreferences("shelf",Context.MODE_PRIVATE)
    private val room by lazy { context.assets.open("bedroom.png").use { BitmapFactory.decodeStream(it)!! } }
    private val devices by lazy { context.assets.open("consoles.png").use { BitmapFactory.decodeStream(it)!! } }
    private val heavy=Typeface.create("sans-serif-black",Typeface.BOLD_ITALIC)
    private val inkDark=0xff081a1b.toInt()
    fun syncStats() {
        val g=items.getOrNull(index) ?: return
        launches=prefs.getInt("launches:"+g.id,0)
        val time=prefs.getLong("date:"+g.id,0)
        date=if(time==0L) "No recorded launch" else java.text.DateFormat.getDateInstance().format(java.util.Date(time))
        starred=g.id in prefs.getStringSet("favorites",emptySet()).orEmpty()
        hasHistory=prefs.getString("recent","[]")!="[]"
        invalidate()
    }
    fun showTab(next:Int) {
        reset()
        tab=Math.floorMod(next,3)
        if(!secondary && tab==0 && index !in homeGames) homeGames.firstOrNull()?.let { jump(it) }
        invalidate()
    }
    fun changeTab(direction:Int)=showTab(tab+direction)
    private fun tabStep(by:Int) {
        val list=if(tab==0) homeGames else starts
        if(list.isEmpty()) return
        val current=list.indexOf(if(tab==0) index else systemRange.first)
        select(list[Math.floorMod(current+by,list.size)])
    }
    private fun headerStep(x:Float,w:Float) {
        val step=min(154f,w*.165f)
        if(x>w-120 && !secondary) settings()
        else if(x<150 && !secondary) showTab(0)
        else showTab((((x-w/2)/step).roundToInt()+1).coerceIn(0,2))
    }
    var starred=false
    fun reset() {
        slide?.cancel()
        animation?.cancel()
        opened=false
        angle=0f
        offset=0f
        targets.clear()
    }
    fun select(i:Int) {
        if(i !in items.indices) return
        reset()
        jump(i)
        invalidate()
    }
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
    private val mascot = context.getDrawable(context.applicationInfo.icon)?.apply { setBounds(16,3,73,64) }
    private val ink = TextPaint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val white = Color.rgb(255,246,223)
    private val mint = Color.rgb(99,255,183)
    private val muted = Color.rgb(180,182,210)
    private var start = 0f
    private var unit = 1f
    private var offset = 0f
    private var slide:ValueAnimator? = null
    private val targets = mutableListOf<Pair<RectF,Int>>()
    private val bold = Typeface.create("sans-serif",Typeface.BOLD)
    private val normal = Typeface.create("sans-serif-medium",Typeface.NORMAL)
    fun move(by:Int) {
        if(secondary) { if(tab!=0) { changeTab(by); return }; page = Math.floorMod(page+by,3); pageChanged(page); invalidate(); return }
        if(items.isEmpty()) return
        if(tab!=2) { tabStep(by); return }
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
                val dx=e.x-start
                val x=e.x/unit
                val y=e.y/unit
                val w=width/unit
                val hit=targets.lastOrNull { it.first.contains(x,y) }?.second
                when {
                    items.isEmpty() -> if(!secondary) settings()
                    abs(dx)>40*unit -> move(if(dx<0) 1 else -1)
                    y<74 -> headerStep(x,w)
                    secondary -> if(tab==0) move(if(x<w*.32f) -1 else 1) else if(tab==1) manual()
                    tab<2 && hit!=null -> if(hit==index || (tab==1 && hit==systemRange.first)) performClick() else select(hit)
                    tab==1 && y>528 -> if(x<w*.38f) tabStep(1) else if(x>w*.75f) showTab(0) else performClick()
                    tab<2 -> if(y<390) performClick()
                    opened && y>536 -> if(x<w/2) manual() else reveal(false)
                    opened -> if(y<465 && x<w/2) reveal(false) else performClick()
                    y>540 -> when {
                        x<w*.28f -> performClick()
                        x<w*.49f -> browse()
                        x<w*.73f -> favorite()
                        else -> systemStep(if(x<w*.87f) -1 else 1)
                    }
                    hit!=null -> if(hit==index) performClick() else move(hit-index)
                    y>437 -> performClick()
                }
            }
        }
        return true
    }
    override fun performClick():Boolean {
        super.performClick()
        when {
            secondary -> if(tab==1) manual() else if(tab==0) move(1)
            items.isEmpty() -> settings()
            tab==0 -> activate()
            tab==1 -> showTab(2)
            !opened -> reveal(true)
            angle==1f -> activate()
        }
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
    // Draw a shell only when the library has no scan of the physical media.
    private fun Canvas.cart(g:Entry) {
        val compact=g.system=="nds" || g.system=="3ds"
        val wide=g.system in setOf("gba","snes","n64")
        val x=if(compact) 71f else 96f
        val y=when { wide -> 62f; compact -> 78f; else -> 108f }
        val graphite=g.system in setOf("gba","nds","gbc")
        val hi=if(graphite) 0xff585968.toInt() else 0xfff4f2ed.toInt()
        val lo=if(graphite) 0xff22232f.toInt() else 0xffa09f9c.toInt()
        save()
        box(RectF(-x,-y+4,x,y+5),10f,0xff111220.toInt())
        val outline=Path().apply {
            moveTo(-x+8,-y); lineTo(x-if(compact) 21f else 9f,-y)
            lineTo(x,-y+if(compact) 21f else 9f)
            lineTo(x,y-8); quadTo(x,y,x-8,y)
            lineTo(-x+8,y); quadTo(-x,y,-x,y-8)
            lineTo(-x,-y+8); quadTo(-x,-y,-x+8,-y); close()
        }
        clipPath(outline)
        fade(RectF(-x,-y,x,y),LinearGradient(-x,-y,x,y,hi,lo,Shader.TileMode.CLAMP))
        box(RectF(-x,-y,x,-y+3),1f,0x66ffffff)
        val top=if(wide) 24f else 36f
        label(g.system.uppercase(),0f,-y+top*.72f,if(wide) 13f else 17f,if(graphite) hi else lo,2*x-48)
        for(i in 0..3) {
            val row=-y+8+i*4
            box(RectF(-x,row,-x+19,row+2),1f,0x44000000)
            box(RectF(x-19,row,x,row+2),1f,0x44000000)
        }
        val panel=RectF(-x+14,-y+top,x-14,y-17)
        box(panel,6f,0xff171828.toInt())
        val print=Pictures.get(this@ShelfView,g.cover ?: g.shot)
        if(print!=null) {
            save()
            clipPath(Path().apply { addRoundRect(panel,6f,6f,Path.Direction.CW) })
            val k=max(panel.width()/print.width,panel.height()/print.height)
            val dx=print.width*k/2; val dy=print.height*k/2
            drawBitmap(print,null,RectF(-dx,panel.centerY()-dy,dx,panel.centerY()+dy),ink)
            restore()
        } else {
            label(g.title.take(2).uppercase(),0f,panel.centerY()+2,31f,mint,panel.width()-10)
            label(g.title,0f,panel.bottom-10,12f,white,panel.width()-12)
        }
        box(RectF(-20f,y-10,20f,y-7),1.5f,0x55000000)
        restore()
    }
    private fun Canvas.media(g:Entry) {
        Pictures.get(this@ShelfView,g.label)?.let {
            art(it,RectF(-88f,-106f,88f,106f))
            return
        }
        if(g.system!="psx" && g.system!="psp") {
            cart(g)
            return
        }
        if(g.system=="psp") box(RectF(-88f,-72f,88f,80f),38f,white)
        val radius=if(g.system=="psp") 65f else 89f
        ink.shader=SweepGradient(0f,0f,intArrayOf(white,mint,muted,white,0xffdda6ff.toInt(),white),null)
        drawCircle(0f,0f,radius,ink); ink.shader=null
        Pictures.get(this@ShelfView,g.cover)?.let { image ->
            save()
            clipPath(Path().apply { addCircle(0f,0f,radius-5,Path.Direction.CW) })
            val k=2*radius/min(image.width,image.height)
            ink.color=white
            drawBitmap(image,null,RectF(-image.width*k/2,-image.height*k/2,image.width*k/2,image.height*k/2),ink)
            restore()
        } ?: label(g.system.uppercase(),0f,-28f,17f,Color.BLACK,90f)
        ink.color=0xff24243c.toInt(); drawCircle(0f,0f,14f,ink)
    }
    private fun Canvas.fade(bounds:RectF,shader:Shader) {
        ink.color=white
        ink.shader=shader
        drawRect(bounds,ink)
        ink.shader=null
    }
    private fun Canvas.background(w:Float,g:Entry?) {
        val fan=if(showFanart && tab!=1 && g!=null) Pictures.get(this@ShelfView,g.fan) else null
        val wallpaper=fan ?: room
        val k=max(w/wallpaper.width,600f/wallpaper.height)
        val x=(w-wallpaper.width*k)/2
        val y=(600f-wallpaper.height*k)/2
        ink.color=Color.WHITE
        drawBitmap(wallpaper,null,RectF(x,y,w-x,600-y),ink)
        if(fan==null && tab==0 && !secondary && g!=null) {
            Pictures.get(this@ShelfView,g.shot)?.let { shot ->
                val screen=RectF(x+1071*k,y+290*k,x+1356*k,y+512*k)
                save()
                clipPath(Path().apply { addRoundRect(screen,24*k,24*k,Path.Direction.CW) })
                box(screen,0f,0xff04121b.toInt())
                art(shot,screen)
                for(line in 0..46) {
                    val yy=screen.top+line*screen.height()/47
                    box(RectF(screen.left,yy,screen.right,yy+1),0f,0x28000000)
                }
                restore()
            }
        }
        val full=RectF(0f,0f,w,600f)
        fade(full,LinearGradient(0f,0f,0f,600f,
            intArrayOf(0xea031418.toInt(),0x28041219,0x3403151b,0xf9051519.toInt()),
            floatArrayOf(0f,.27f,.55f,.92f),Shader.TileMode.CLAMP))
        if(!secondary && tab!=2) {
            fade(full,LinearGradient(0f,0f,w*.68f,0f,0xf1041018.toInt(),0x00051018,Shader.TileMode.CLAMP))
        } else drawColor(0x52000c11)
    }
    private fun Canvas.header(w:Float) {
        box(RectF(0f,0f,w,67f),0f,0x76031419)
        box(RectF(0f,66f,w,67f),0f,0x30ffffff)
        save()
        val k=min(1f,w/810f)
        scale(k,k)
        mascot?.draw(this)
        ink.typeface=heavy; ink.textSize=38f; ink.textAlign=Paint.Align.LEFT; ink.color=white
        drawText("FITA",78f,48f,ink)
        restore()
        val tabs=if(secondary) listOf("Media","Guide","Stats") else listOf("Home","Systems","Library")
        val step=min(154f,w*.165f)
        tabs.forEachIndexed { i,title ->
            val cx=w/2+(i-1)*step
            label(title,cx,45f,min(29f,step*.23f),if(tab==i) mint else white,step-5)
            if(i==tab) box(RectF(cx-step*.34f,62f,cx+step*.34f,67f),3f,mint)
        }
        if(secondary) label(if(starred) "♥" else "♡",w-42,47f,30f,0xffffca37.toInt(),50f)
        else label("Settings",w-28,43f,20f,white,110f,Paint.Align.RIGHT)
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
            val k=min((x-12)/100,(y-14)/122)*when(g.system) {
                "nds","3ds" -> .46f
                "gba" -> .69f
                "gb","gbc" -> .71f
                else -> 1f
            }
            save(); scale(k,k)
            box(RectF(-106f,-123f,106f,126f),15f,0xff53545b.toInt())
            box(RectF(-105f,-124f,105f,123f),14f,0xff111319.toInt())
            box(RectF(-99f,-119f,99f,117f),12f,0xff222328.toInt())
            media(g)
            for(px in listOf(-106f,94f)) {
                box(RectF(px,-28f,px+13,28f),4f,0xff080a0e.toInt())
                box(RectF(px,-27f,px+11,24f),4f,0xff43454c.toInt())
            }
            restore()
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
            val shot=b ?: Pictures.get(this@ShelfView,g.shot)
            if(shot!=null) art(shot,RectF(-x+12,-y+14,x-12,y-43))
            label(if(g.manual!=null) "X   Manual" else g.title,0f,y-16,16f,white,2*x-20)
            box(RectF(x-6,-y+3,x,y-3),3f,0xff10191c.toInt())
            for(py in listOf(-y*.62f,y*.62f)) box(RectF(-x,py-12,-x+19,py+12),5f,0xff17181e.toInt())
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
        val hero=min(maxW,(328f+36*angle)*ratio)
        val openShift=min(hero,w*.44f)*.5f*angle
        for(i in ordered) {
            val game=items[i]
            val cover=Pictures.get(this@ShelfView,game.cover)
            val aspect=boxRatio(game.system,cover?.let { it.width.toFloat()/it.height })
            val d=i-index+offset
            val side=d.coerceIn(-1f,1f)
            val focus=1f-abs(side)
            val bw=min(217f,228f*aspect)*(1-focus)+min(maxW,(328f+36*angle)*aspect)*focus
            val bh=bw/aspect
            val t=if(i==index) angle else 0f
            val cx=w/2+side*(hero/2+126f)+(d-side)*204f+
                if(i==index) openShift else sign(d)*(openShift+w*.34f*angle)
            val cy=422f-bh/2-10f*focus+28f*t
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

    }
    private fun Canvas.hint(x:Float,key:String,text:String,accent:Boolean=false) {
        val width=if(key.length>1) 61f else 30f
        box(RectF(x,549f,x+width,579f),15f,if(accent) mint else 0xff2b2c40.toInt())
        label(key,x+width/2,570f,15f,if(accent) Color.BLACK else white,width-3)
        label(text,x+width+10,571f,20f,if(accent) white else muted,107f,Paint.Align.LEFT)
    }
    private fun Canvas.action(title:String,cx:Float,cy:Float,bw:Float) {
        box(RectF(cx-bw/2,cy-30,cx+bw/2,cy+30),30f,mint)
        ink.color=inkDark
        drawCircle(cx-bw/2+35,cy,19f,ink)
        label("A",cx-bw/2+35,cy+8,22f,white,34f)
        label(title,cx+21,cy+10,29f,inkDark,bw-80)
    }
    private fun Canvas.headline(title:String,w:Float) {
        ink.typeface=heavy; ink.textAlign=Paint.Align.LEFT; ink.color=white
        val maxWidth=w*.53f
        ink.textSize=min(77f,w*.084f)
        val tokens=title.split(" ")
        var first=""
        for(word in tokens) {
            val line=(first+" "+word).trim()
            if(first.isNotEmpty() && ink.measureText(line)>maxWidth) break
            first=line
        }
        val rest=title.removePrefix(first).trim()
        val length=max(ink.measureText(first),ink.measureText(rest))
        if(length>maxWidth) ink.textSize=max(36f,ink.textSize*maxWidth/length)
        val x=w*.054f
        drawText(TextUtils.ellipsize(first,ink,maxWidth,TextUtils.TruncateAt.END).toString(),x,if(rest.isEmpty()) 224f else 188f,ink)
        if(rest.isNotEmpty()) drawText(TextUtils.ellipsize(rest,ink,maxWidth,TextUtils.TruncateAt.END).toString(),x,188f+ink.textSize,ink)
    }
    private fun Canvas.home(w:Float,g:Entry) {
        val left=w*.054f
        val logo=Pictures.get(this@ShelfView,g.logo)
        label(if(hasHistory) "PLAY AGAIN" else "FROM YOUR LIBRARY",left,115f,21f,mint,w*.53f,Paint.Align.LEFT)
        if(logo==null) headline(g.title,w)
        else {
            val k=min(w*.45f/logo.width,137f/logo.height)
            ink.color=Color.WHITE
            drawBitmap(logo,null,RectF(left,196f-logo.height*k/2,left+logo.width*k,196f+logo.height*k/2),ink)
        }
        val detail=systems.getValue(g.system).name+if(launches>0) "   ·   $launches "+if(launches==1) "launch" else "launches" else ""
        label(detail,left,295f,21f,white,w*.6f,Paint.Align.LEFT)
        action("Play",left+97f,345f,194f)
        label(if(hasHistory) "Recently launched" else "Explore games",left,415f,25f,white,w*.6f,Paint.Align.LEFT)
        val count=min(5,homeGames.size)
        val start=(homeGames.indexOf(index)-2).coerceIn(0,homeGames.size-count)
        val step=w*.91f/5
        for(n in 0 until count) {
            val i=homeGames[start+n]
            val entry=items[i]
            val b=Pictures.get(this@ShelfView,entry.cover,true)
            val ratio=boxRatio(entry.system,b?.let{it.width.toFloat()/it.height})
            val bw=min(step-17,145f*ratio)
            val bh=bw/ratio
            val cx=left+step*n+step*.46f
            targets.add(RectF(cx-step/2,425f,cx+step/2,597f) to i)
            save(); translate(cx,508f)
            if(i==index) box(RectF(-bw/2-5,-bh/2-5,bw/2+5,bh/2+5),9f,mint)
            gameBox(entry,b,bw/2,bh/2,0f,0f)
            restore()
        }
    }
    private fun Canvas.console(id:String,cx:Float,base:Float,maxW:Float,maxH:Float) {
        val src=consoleRects.getValue(id)
        val k=min(maxW/src.width(),maxH/src.height())
        val dx=src.width()*k/2
        shadow(cx,base,dx*1.16f)
        ink.color=Color.WHITE
        drawBitmap(devices,src,RectF(cx-dx,base-src.height()*k,cx+dx,base),ink)
    }
    private fun Canvas.systemPicker(w:Float,g:Entry) {
        val left=w*.055f
        label(years[g.system].orEmpty(),left,126f,27f,mint,140f,Paint.Align.LEFT)
        headline(systems.getValue(g.system).name,w*.91f)
        val count=systemRange.last-systemRange.first+1
        label("$count "+if(count==1)"game" else "games",left,309f,29f,mint,w*.46f,Paint.Align.LEFT)
        fade(RectF(0f,350f,w,546f),LinearGradient(0f,350f,0f,540f,0x65051c21,0xda072228.toInt(),Shader.TileMode.CLAMP))
        console(g.system,w*.738f,377f,w*.435f,293f)
        val selected=starts.indexOf(systemRange.first)
        val n=min(5,starts.size)
        val start=(selected-2).coerceIn(0,starts.size-n)
        val step=w*.92f/5
        repeat(n){ j ->
            val cx=w/2+(j-(n-1)*.5f)*step
            val i=starts[start+j]
            val active=i==systemRange.first
            val k=if(active) 1f else .81f
            console(items[i].system,cx,506f,step*.88f*k,111f*k)
            targets.add(RectF(cx-step/2,381f,cx+step/2,530f) to i)
            if(active) box(RectF(cx-38,514f,cx+38,520f),3f,mint)
        }
        label("L / R   Switch system          A   Browse games          B   Home",w/2,575f,21f,white,w-30)
    }
    private fun Canvas.companion(w:Float,g:Entry) {
        if(tab==0) {
            val current=Pictures.get(this@ShelfView,listOf(g.cover,g.shot,g.label)[page])
            shadow(w/2,450f,min(w*.42f,255f))
            if(current!=null) art(current,RectF(72f,86f,w-72,444f))
            else if(page==2) {
                save(); translate(w/2,266f)
                val fit=min(1.6f,(w-32)/200)
                scale(fit,fit); media(g); restore()
            } else label(if(page==0) "No cover" else "No screenshot",w/2,270f,26f,white,w-40)
            label("‹",52f,285f,66f,white,58f)
            label("›",w-52,285f,66f,white,58f)
            repeat(3) {
                ink.color=if(it==page) mint else muted
                drawCircle(w/2+(it-1)*26f,572f,if(it==page) 7f else 5f,ink)
            }
        } else {
            box(RectF(w*.1f,123f,w*.9f,407f),26f,0xe6081c21.toInt())
            if(tab==1) {
                label("Game manual",w/2,208f,38f,white,w*.7f)
                if(g.manual!=null) action("Open PDF",w/2,302f,260f)
                else {
                    label("Add a matching PDF to",w/2,276f,23f,white,w*.72f)
                    label("downloaded_media/"+g.system+"/manuals",w/2,315f,22f,mint,w*.74f)
                }
            } else {
                label("LAUNCHES",w/2,187f,20f,mint,w*.75f)
                label(launches.toString(),w/2,279f,78f,white,w*.75f)
                label(if(launches>0)"Last launched   ·   $date" else date,w/2,345f,22f,muted,w*.75f)
            }
        }
        label(g.title,w/2,499f,40f,white,w-48)
        label(systems.getValue(g.system).name,w/2,539f,24f,mint,w-40)
    }
    private val consoleRects=mapOf(
        "gb" to Rect(73,10,360,431), "gbc" to Rect(446,10,737,431),
        "gba" to Rect(758,88,1185,389), "nds" to Rect(1186,5,1590,433),
        "3ds" to Rect(1590,5,1983,434), "nes" to Rect(0,458,405,766),
        "snes" to Rect(406,454,773,770), "n64" to Rect(774,459,1170,764),
        "psx" to Rect(1171,455,1578,761), "psp" to Rect(1579,465,1983,738)
    )
    private val years=mapOf("nes" to "1985","snes" to "1991","n64" to "1996","gb" to "1989",
        "gbc" to "1998","gba" to "2001","nds" to "2004","3ds" to "2011","psx" to "1995","psp" to "2005")
    override fun onDraw(c:Canvas):Unit = with(c) {
        if(height<=0 || width<=0) return@with
        unit=height/600f
        val w=width/unit
        scale(unit,unit)
        targets.clear()
        val g=items.getOrNull(index)
        background(w,g)
        header(w)
        if(g==null) {
            val title=if(secondary) "Open FITA on the main screen" else message
            label(title,w*.05f,240f,min(42f,w*.048f),white,w*.56f,Paint.Align.LEFT)
            if(!secondary && !message.startsWith("Reading")) action("Set up library",w*.05f+152f,320f,304f)
            return@with
        }
        if(secondary) { companion(w,g); return@with }
        if(tab==0) { home(w,g); return@with }
        if(tab==1) { systemPicker(w,g); return@with }
        val b=Pictures.get(this@ShelfView,g.cover)
        box(RectF(8f,386f,w-8,441f),21f,0xff052123.toInt())
        box(RectF(8f,383f,w-8,423f),20f,0xff235151.toInt())
        fade(RectF(22f,384f,w-22,421f),LinearGradient(0f,384f,0f,421f,0xff123332.toInt(),0xff447675.toInt(),Shader.TileMode.CLAMP))
        box(RectF(24f,421f,w-24,423f),1f,0x887dfadc.toInt())
        row(w,g,b)
        if(opened) {
            action("Play "+g.title,w/2,488f,min(486f,w*.78f))
            label("X   Manual                 B   Close case",w/2,568f,22f,white,w-44)
        } else {
            val pos=index-systemRange.first+1
            val total=systemRange.last-systemRange.first+1
            ink.textSize=43f; ink.typeface=heavy; ink.color=white; ink.textAlign=Paint.Align.CENTER
            val name=TextUtils.ellipsize(g.title,ink,w-132,TextUtils.TruncateAt.END).toString()
            drawText(name,w/2,486f,ink)
            if(starred) label("♥",w/2+ink.measureText(name)/2+28f,485f,32f,0xffffca37.toInt(),45f)
            label(systems.getValue(g.system).name+"     ·     $pos / $total",w/2,522f,21f,white,w-40)
            save()
            translate(w/2,0f)
            scale(min(1f,w/785f),1f)
            hint(-356f,"A","Open case",true)
            hint(-144f,"X","Search",true)
            hint(12f,"Y",if(starred) "Unfavorite" else "Favorite",true)
            hint(195f,"L / R","System",true)
            restore()
        }
    }
}
