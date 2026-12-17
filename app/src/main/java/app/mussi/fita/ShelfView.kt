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
    var tabChanged:()->Unit={}
    var motion=true
    var details:()->Unit={}
    var enlarge:()->Unit={}
    var alphabet:()->Unit={}
    var mode=LayoutMode.CLASSIC
    var sizeChoice=1
    fun multi()=!secondary && tab==2 && mode!=LayoutMode.CLASSIC && !opened
    fun vertical(dir:Int) {
        if(!multi()) { changeTab(dir); return }
        val n=columns(width/unit,sizeChoice)
        if(index/n==(if(dir<0) 0 else items.lastIndex/n)) return
        select((index+dir*n).coerceIn(0,items.lastIndex))
    }
    private val bedroom by lazy { Bedroom() }
    private var bounceAt=-1000L
    private var oldConsole:String?=null
    private var transition=1f
    private var switching:ValueAnimator?=null
    init { isSoundEffectsEnabled=false }
    private var lastTick=-1000L
    private fun navigate() {
        if(secondary) return
        bounceAt=android.os.SystemClock.uptimeMillis()
        if(bounceAt-lastTick<95L) return
        lastTick=bounceAt
        if(prefs.getBoolean("navigation",false)) cues.getOrNull(3)?.takeIf { it>0 }?.let {
            sounds?.play(it,.16f,.16f,0,0,if(tab==1) .86f else 1f)
        }
    }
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
    private var recentPosition=0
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
        if(secondary) recentPosition=runCatching {
            val recent=org.json.JSONArray(prefs.getString("recent","[]"))
            (0 until recent.length()).indexOfFirst { recent.optString(it)==g.id }+1
        }.getOrDefault(0)
        val time=prefs.getLong("date:"+g.id,0)
        date=if(time==0L) "No recorded launch" else java.text.DateFormat.getDateInstance().format(java.util.Date(time))
        starred=g.id in prefs.getStringSet("favorites",emptySet()).orEmpty()
        hasHistory=prefs.getString("recent","[]")!="[]"
        if(secondary) {
            val file=java.io.File(context.filesDir,PlayLog.FILE)
            if(file.lastModified()!=sessionsStamp) { sessionsStamp=file.lastModified(); sessions=PlayLog.all(context.filesDir) }
            weekBars=PlayLog.week(sessions,g.id,java.time.LocalDate.now(),java.time.ZoneId.systemDefault())
        }
        invalidate()
    }
    fun showTab(next:Int) {
        reset()
        tab=Math.floorMod(next,3)
        navigate()
        tabChanged()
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
    private var sounds:android.media.SoundPool?=null
    private var cues=emptyList<Int>()
    private var lift=0f
    private var launchAnimation:ValueAnimator?=null
    val launching get()=launchAnimation!=null
    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        if(secondary) return
        val pool=android.media.SoundPool.Builder().setMaxStreams(3).build()
        sounds=pool
        cues=listOf("latch","snap","slide","browse").map { name ->
            runCatching { context.assets.openFd("$name.wav").use { pool.load(it,1) } }.getOrDefault(0)
        }
    }
    override fun onDetachedFromWindow() {
        switching?.cancel()
        cancelLaunch()
        sounds?.release()
        sounds=null
        super.onDetachedFromWindow()
    }
    private fun feedback(id:Int) {
        if(prefs.getBoolean("haptics",true)) performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
        if(!prefs.getBoolean("caseSounds",false)) return
        val pitch=housing(items.getOrNull(index)?.system ?: return).pitch
        cues.getOrNull(id)?.takeIf { it>0 }?.let { sounds?.play(it,.24f,.24f,1,0,pitch) }
    }
    fun cancelLaunch() {
        val pending=launchAnimation
        launchAnimation=null
        pending?.cancel()
        lift=0f
        invalidate()
    }
    private fun takeOut() {
        if(launching) return
        val selected=items.getOrNull(index) ?: return
        feedback(2)
        val animator=ValueAnimator.ofFloat(0f,1f)
        launchAnimation=animator
        animator.duration=400
        animator.addUpdateListener { lift=it.animatedValue as Float; invalidate() }
        animator.addListener(object:android.animation.AnimatorListenerAdapter(){
            override fun onAnimationEnd(animation:android.animation.Animator) {
                if(launchAnimation!==animation) return
                launchAnimation=null
                lift=0f
                invalidate()
                if(isAttachedToWindow && opened && items.getOrNull(index)===selected) activate()
            }
        })
        animator.start()
    }
    private var turning:ValueAnimator?=null
    private var turn=0f
    var backFacing=false
        private set
    private fun clearTurn() {
        turning?.removeAllListeners()
        turning?.cancel()
        turning=null
        turn=0f
        backFacing=false
    }
    fun flipBox() {
        if(secondary || tab!=2 || opened || launching || angle>0f || items.isEmpty() ||
            (multi() && mode==LayoutMode.CARTS)) return
        turnTo(!backFacing)
    }
    private fun turnTo(back:Boolean,after:(()->Unit)?=null) {
        turning?.removeAllListeners()
        turning?.cancel()
        backFacing=back
        val end=if(back) 1f else 0f
        if(back) Pictures.get(this,items[index].back)
        val animator=ValueAnimator.ofFloat(turn,end)
        turning=animator
        animator.duration=(520*abs(end-turn)).toLong()
        animator.addUpdateListener { turn=it.animatedValue as Float; invalidate() }
        animator.addListener(object:android.animation.AnimatorListenerAdapter() {
            override fun onAnimationEnd(animation:android.animation.Animator) {
                turning=null
                turn=end
                after?.invoke()
            }
        })
        animator.start()
    }
    fun reset() {
        clearTurn()
        switching?.cancel()
        transition=1f
        oldConsole=null
        cancelLaunch()
        slide?.cancel()
        animation?.cancel()
        opened=false
        angle=0f
        offset=0f
        targets.clear()
    }
    fun select(i:Int) {
        if(i !in items.indices) return
        val previous=items.getOrNull(index)?.system
        reset()
        if(i!=index) navigate()
        jump(i)
        if(tab==1 && motion && previous!=null && previous!=items[i].system) {
            oldConsole=previous
            switching=ValueAnimator.ofFloat(0f,1f).apply {
                duration=280
                interpolator=android.view.animation.DecelerateInterpolator()
                addUpdateListener { transition=it.animatedValue as Float; invalidate() }
                start()
            }
        }
        invalidate()
    }
    var opened = false
        private set
    private var angle = 0f
    private var animation:android.animation.ValueAnimator? = null
    fun reveal(show:Boolean) {
        if(show && (turn>0f || turning!=null)) {
            turnTo(false) { reveal(true) }
            return
        }
        cancelLaunch()
        animation?.cancel()
        val slideOffset=offset
        slide?.cancel()
        opened=show
        val target=if(show) 1f else 0f
        val initial=angle
        var sounded=false
        animation=android.animation.ValueAnimator.ofFloat(angle,target).apply {
            val sleeve=housing(items.getOrNull(index)?.system.orEmpty())==Housing.FOLDING_BOX
            duration=((if(show && sleeve) 760 else if(show) 620 else 480)*abs(target-initial)).toLong()
            interpolator=android.view.animation.LinearInterpolator()
            addUpdateListener {
                angle=it.animatedValue as Float
                val remaining=(1f-it.animatedFraction*5f).coerceAtLeast(0f)
                offset=slideOffset*remaining*remaining
                if(!sounded && (if(show) angle>=.24f else angle<=.26f)) {
                    sounded=true
                    feedback(if(show) 0 else 1)
                }
                invalidate()
            }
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
        if(secondary) { if(tab!=0) { changeTab(by); return }; page = Math.floorMod(page+by,5); pageChanged(page); invalidate(); return }
        if(items.isEmpty()) return
        if(tab!=2) { tabStep(by); return }
        if(opened) { reveal(false); return }
        if(angle>0f) return
        val next = (index+by).coerceIn(0,items.lastIndex)
        if(next==index) return
        clearTurn()
        if(multi()) { select(next); return }
        navigate()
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
        if(launching) return true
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
                    abs(dx)>40*unit -> {
                        val stride=if(multi()) columns(w,sizeChoice)*(if(sizeChoice==0) 3 else 2) else 1
                        move(if(dx<0) stride else -stride)
                    }
                    y<74 -> headerStep(x,w)
                    secondary -> if(tab==0 && x in w*.23f..w*.77f && y<455) enlarge()
                        else if(tab==0) move(if(x<w*.32f) -1 else 1) else if(tab==1) manual()
                    tab<2 && hit!=null -> if(hit==index || (tab==1 && hit==systemRange.first)) performClick() else select(hit)
                    tab==1 && y>528 -> if(x<w*.38f) tabStep(1) else if(x>w*.75f) showTab(0) else performClick()
                    tab<2 -> if(y<390) performClick()
                    opened && y>536 -> if(x<w/2) manual() else reveal(false)
                    opened -> if(y<465 && x<w/2) reveal(false) else performClick()
                    y in 445f..537f && x>w*.81f && y>=496f && !(multi() && mode==LayoutMode.CARTS) -> flipBox()
                    y in 445f..537f -> if(x<w*.17f) alphabet() else details()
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
            secondary -> if(tab==1) manual() else if(tab==0) enlarge()
            items.isEmpty() -> settings()
            tab==0 -> activate()
            tab==1 -> showTab(2)
            !opened -> reveal(true)
            angle==1f -> takeOut()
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
    private fun artBounds(b:Bitmap,area:RectF):RectF {
        val scale=min(area.width()/b.width,area.height()/b.height)
        val x=b.width*scale/2; val y=b.height*scale/2
        return RectF(area.centerX()-x,area.centerY()-y,area.centerX()+x,area.centerY()+y)
    }
    private fun Canvas.art(b:Bitmap,area:RectF) {
        ink.color=white
        drawBitmap(b,null,artBounds(b,area),ink)
    }
    // Draw a shell only when the library has no scan of the physical media.
    private fun Canvas.cart(g:Entry,small:Boolean=false) {
        val compact=g.system=="nds" || g.system=="3ds"
        val wide=wideCartridge(g.system)
        val x=if(compact) 71f else 96f
        val y=when { wide -> 62f; compact -> 78f; else -> 108f }
        val graphite=g.system in setOf("gba","nds","gbc","gamegear")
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
        val print=Pictures.get(this@ShelfView,g.cover ?: g.shot,small)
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
    private fun mediaBounds(wide:Boolean,system:String="")=when {
        wide -> RectF(-93f,-65f,93f,65f)
        system=="gamegear" -> RectF(-94f,-106f,94f,106f)
        else -> RectF(-88f,-106f,88f,106f)
    }
    private val contactPaint=Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
        colorFilter=PorterDuffColorFilter(0xff170f0a.toInt(),PorterDuff.Mode.SRC_IN)
    }
    private fun Canvas.contactShadow(g:Entry,wide:Boolean) {
        val strength=contactStrength(lift)
        if(strength<=0f) return
        val scan=Pictures.get(this@ShelfView,g.label) ?: shells[g.system]?.let { hardware(it.file) }
        val compact=g.system=="nds" || g.system=="3ds"
        val rect=when {
            scan!=null -> artBounds(scan,mediaBounds(wide,g.system))
            compact -> RectF(-71f,-78f,71f,83f)
            wide -> RectF(-96f,-62f,96f,67f)
            else -> RectF(-96f,-108f,96f,113f)
        }
        // Trace the scan's alpha, concentrating the darkest band at the point of contact.
        fun layer(dx:Float,dy:Float,alpha:Int) {
            contactPaint.alpha=(alpha*strength).roundToInt()
            save()
            translate(dx,dy)
            if(scan!=null) drawBitmap(scan,null,rect,contactPaint)
            else drawRoundRect(rect,10f,10f,contactPaint)
            restore()
        }
        layer(-1f,2f,30)
        layer(3f,2f,40)
        layer(1f,7f,25)
        layer(1f,5f,50)
        layer(1f,3f,80)
        layer(0f,1.5f,68)
    }
    private val umd by lazy { context.assets.open("umd.png").use { BitmapFactory.decodeStream(it)!! } }
    private fun Canvas.umdShell(g:Entry,scan:Bitmap?,small:Boolean) {
        val bounds=RectF(-96f,-92.31f,96f,92.31f)
        ink.color=Color.WHITE
        // A complete UMD scan already includes the two lower shoulders.
        if(scan!=null && scan.hasAlpha() &&
            Color.alpha(scan.getPixel(scan.width/12,scan.height*4/5))>100 &&
            Color.alpha(scan.getPixel(scan.width/12,scan.height/12))<50) {
            art(scan,bounds)
            return
        }
        drawBitmap(umd,null,bounds,ink)
        val print=scan ?: Pictures.get(this@ShelfView,g.cover ?: g.shot,small)
        if(print!=null) {
            save()
            clipPath(Path().apply { addCircle(0f,0f,82f,Path.Direction.CW) })
            val k=164f/min(print.width,print.height)
            val dx=print.width*k/2; val dy=print.height*k/2
            drawBitmap(print,null,RectF(-dx,-dy,dx,dy),ink)
            fade(bounds,LinearGradient(-65f,-78f,39f,84f,intArrayOf(0x08ffffff,0x38ffffff,0x00ffffff,0x19000000),null,Shader.TileMode.CLAMP))
            restore()
        } else {
            ink.color=0xff333740.toInt(); drawCircle(0f,0f,43f,ink)
            label("UMD",0f,2f,19f,white,76f)
            label("PSP",0f,19f,10f,muted,50f)
        }
    }
    private val renders=mutableMapOf<String,Bitmap>()
    private fun hardware(file:String)=renders.getOrPut(file) {
        context.assets.open(file).use {
            BitmapFactory.decodeStream(it,null,BitmapFactory.Options().apply { inSampleSize=2 })!!
        }
    }
    // Label windows in the original 936px-wide mould coordinates.
    private data class Shell(val file:String,val height:Float,val window:RectF)
    private val shells=mapOf(
        "switch" to Shell("switch_card.png",1182f,RectF(70f,90f,860f,1010f)),
        "nds" to Shell("nds_card.png",882f,RectF(100f,70f,830f,750f)),
        "3ds" to Shell("n3ds_card.png",882f,RectF(80f,80f,800f,780f)),
        "n64" to Shell("n64_card.png",618f,RectF(230f,70f,700f,570f))
    )
    private fun Canvas.shell(g:Entry,s:Shell,small:Boolean) {
        val b=hardware(s.file)
        val bounds=artBounds(b,mediaBounds(wideCartridge(g.system)))
        ink.color=white
        drawBitmap(b,null,bounds,ink)
        save()
        translate(bounds.left,bounds.top)
        scale(bounds.width()/936f,bounds.height()/s.height)
        val w=s.window
        clipPath(Path().apply { addRoundRect(w,24f,24f,Path.Direction.CW) })
        val cover=Pictures.get(this@ShelfView,g.cover ?: g.shot,small)
        if(cover!=null) {
            val k=max(w.width()/cover.width,w.height()/cover.height)
            val x=k*cover.width/2
            val y=k*cover.height/2
            translate(w.centerX(),w.centerY())
            drawBitmap(cover,null,RectF(-x,-y,x,y),ink)
        } else {
            drawColor(0xff222938.toInt())
            label(g.system.uppercase(),w.centerX(),w.centerY(),80f,white,w.width()*.85f)
        }
        restore()
    }
    private fun Canvas.media(g:Entry,wideSlot:Boolean=false,small:Boolean=false) {
        val scan=Pictures.get(this@ShelfView,g.label,small)
        if(g.system=="psp") { umdShell(g,scan,small); return }
        if(scan==null) shells[g.system]?.let { shell(g,it,small); return }
        if(housing(g.system)==Housing.JEWEL_CASE && scan!=null) {
            save()
            clipPath(Path().apply { addCircle(0f,0f,96f,Path.Direction.CW) })
            art(scan,RectF(-96f,-96f,96f,96f))
            restore()
            return
        }
        scan?.let {
            art(it,mediaBounds(wideSlot,g.system))
            return
        }
        if(housing(g.system)!=Housing.JEWEL_CASE) {
            cart(g,small)
            return
        }
        val radius=96f
        if(g.system=="gc") art(hardware("gc_disc.png"),RectF(-96f,-96f,96f,96f))
        else {
            ink.shader=SweepGradient(0f,0f,intArrayOf(white,muted,white,0xff858895.toInt(),white),null)
            drawCircle(0f,0f,radius,ink); ink.shader=null
        }
        Pictures.get(this@ShelfView,g.cover,small)?.let { image ->
            save()
            clipPath(Path().apply {
                addCircle(0f,0f,radius-5,Path.Direction.CW)
                if(g.system=="gc") addCircle(0f,0f,29f,Path.Direction.CCW)
            })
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
        val animate=motion && !secondary && tab==0 && isShown && windowVisibility==VISIBLE && ValueAnimator.areAnimatorsEnabled()
        val time=(android.os.SystemClock.uptimeMillis()%3600000L)/1000f
        if(fan==null && !secondary && tab!=2) {
            save(); translate(x,y); scale((w-2*x)/720f,(600-2*y)/405f)
            bedroom.draw(this,wallpaper,time,animate)
            restore()
        } else drawBitmap(wallpaper,null,RectF(x,y,w-x,600-y),ink)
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
        if(animate && fan==null) {
            save(); translate(x,y); scale((w-2*x)/720f,(600-2*y)/405f)
            bedroom.phosphor(this,time)
            restore()
        }
        if(animate) postInvalidateDelayed(if(fan==null) 50L else 120L)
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
        save()
        if(motion && !secondary && ValueAnimator.areAnimatorsEnabled()) {
            val now=android.os.SystemClock.uptimeMillis()
            val age=now-bounceAt
            val hop=if(age in 0L..360L) sin(PI*age/360).toFloat() else 0f
            if(age in 0L..360L) postInvalidateOnAnimation()
            val idle=if(tab==0) sin((now%3200L)*PI/1600).toFloat() else 0f
            translate(0f,-5f*hop-idle)
            rotate(-10*hop+idle*2,44f,54f)
        }
        mascot?.draw(this)
        restore()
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
    // Generate once in sleeve coordinates so the fibers stay put during movement.
    private val kraft by lazy {
        val random=kotlin.random.Random(1994)
        val size=192
        val tile=Bitmap.createBitmap(size,size,Bitmap.Config.ARGB_8888)
        val grain=IntArray(size*size) {
            val n=random.nextInt(-40,33)
            if(n<0) Color.argb(-n,43,41,38) else Color.argb(n,236,233,226)
        }
        tile.setPixels(grain,0,size,0,0,size,size)
        val canvas=Canvas(tile)
        val fiber=Paint(Paint.ANTI_ALIAS_FLAG)
        repeat(1350) {
            val x=random.nextFloat()*size
            val y=random.nextFloat()*size
            fiber.strokeWidth=.35f+random.nextFloat()*.8f
            fiber.color=if(random.nextBoolean()) 0x50403d39 else 0x48e8e5dd
            canvas.drawLine(x,y,x+random.nextFloat()*5f-2.5f,y+random.nextFloat()*3f,fiber)
        }
        BitmapShader(tile,Shader.TileMode.REPEAT,Shader.TileMode.REPEAT)
    }
    private fun Canvas.cardboard(r:RectF) {
        box(r,0f,0xffa49d92.toInt())
        fade(r,kraft)
        val d=min(8f,min(r.width(),r.height())*.04f)
        for(i in 0..3) {
            val vertical=i%2==0
            val w=if(vertical) r.height() else r.width()
            save()
            translate(if(i<2) r.left else r.right,if(i==0 || i==3) r.top else r.bottom)
            rotate(90f-i*90f)
            val crease=Path().apply {
                moveTo(0f,0f); lineTo(w,0f); lineTo(w-d,-d); lineTo(d,-d); close()
            }
            clipPath(crease)
            fade(RectF(0f,-d,w,0f),LinearGradient(0f,0f,0f,-d,
                if(i==0 || i==3) 0x1636322f else 0x3036322f,0x5034302c,Shader.TileMode.CLAMP))
            restore()
        }
    }
    private fun Canvas.gameBox(g:Entry,b:Bitmap?,x:Float,y:Float,t:Float,side:Float,flap:Float=0f) {
        val face=RectF(-x,-y,x,y)
        val kind=housing(g.system)
        val paper=kind==Housing.FOLDING_BOX
        val wide=wideCartridge(g.system)
        val dark=0xff181925.toInt()
        val edge=10f*side
        if(!paper || t==0f) {
            box(RectF(-x+edge,-y+2,x+edge,y+4),5f,0xff090a13.toInt())
            box(RectF(-x+edge,-y+2,x+edge,y+1),5f,0xff4d5262.toInt())
            box(face,4f,dark)
        }
        if(t>0f) {
            val tray=RectF(-x+7,-y+7,x-7,y-7)
            when(kind) {
                Housing.FOLDING_BOX -> {
                    val rim=RectF(-x+6,-y+12,x-6,y-12)
                    box(RectF(rim).apply { offset(2f,5f) },5f,0xff45423e.toInt())
                    box(rim,5f,0xff827d74.toInt())
                    rim.inset(2f,2f)
                    cardboard(rim)
                }
                Housing.JEWEL_CASE -> if(g.system=="gc") box(tray,5f,0xff32323b.toInt())
                    else fade(tray,LinearGradient(-x,-y,x,y,intArrayOf(0xffc8d5df.toInt(),0xff495464.toInt(),0xffc1cdd4.toInt()),null,Shader.TileMode.CLAMP))
                Housing.UMD_CASE -> box(tray,5f,0xffe4e7ec.toInt())
                Housing.CARD_CASE -> box(tray,6f,if(g.system=="3ds") 0xffdedde0.toInt() else 0xff303242.toInt())
            }
            val k=fittedScale(x,y,kind,wide)
            save(); scale(k,k)
            if(kind==Housing.JEWEL_CASE) {
                ink.color=0xff101320.toInt(); drawCircle(0f,0f,99f,ink)
                ink.color=0xff828a97.toInt(); drawCircle(0f,0f,14f,ink)
            } else if(kind==Housing.UMD_CASE) {
                ink.color=0xff9ea5b0.toInt()
                drawCircle(0f,0f,99f,ink)
                box(RectF(-99f,-4f,99f,81f),13f,ink.color)
                box(RectF(-88f,56f,88f,96f),28f,ink.color)
                ink.color=0xffc7cdd4.toInt()
                drawCircle(0f,0f,91f,ink)
                for(sideX in listOf(-94f,94f)) box(RectF(sideX-5,-22f,sideX+5,28f),4f,0xff858d99.toInt())
            } else if(paper) {
                val h=if(wide) 72f else 115f
                box(RectF(-98f,-h,98f,h+1),10f,0xff8f897f.toInt())
                box(RectF(-96f,-h,96f,h-3),9f,0xff494640.toInt())
                for(px in listOf(-92f,92f)) drawCircle(px,0f,13f,ink)
                box(RectF(-93f,-h+6,93f,h-4),8f,0xff726d65.toInt())
                fade(RectF(-90f,-h+9,90f,h-7),kraft)
            } else {
            box(RectF(-106f,-123f,106f,126f),15f,0xff53545b.toInt())
            box(RectF(-105f,-124f,105f,123f),14f,0xff111319.toInt())
            box(RectF(-99f,-119f,99f,117f),12f,0xff222328.toInt())
            for(px in listOf(-106f,94f)) {
                box(RectF(px,-28f,px+13,28f),4f,0xff080a0e.toInt())
                box(RectF(px,-27f,px+11,24f),4f,0xff43454c.toInt())
            }
            }
            if(paper || kind==Housing.CARD_CASE) contactShadow(g,wide)
            if(lift==0f) media(g,wide)
            restore()
        }
        save()
        if(paper) {
            translate(-2*x*t,0f)
            box(face,4f,dark)
            if(flap>0f) {
                val depth=x*.13f*flap
                val bevel=depth*.42f
                val fold=Path().apply {
                    moveTo(x,-y); lineTo(x+depth,-y+bevel)
                    lineTo(x+depth,y-bevel); lineTo(x,y); close()
                }
                save()
                clipPath(fold)
                box(RectF(x,-y,x+depth,y),0f,0xff827c73.toInt())
                fade(RectF(x,-y,x+depth,y),kraft)
                restore()
                fade(RectF(x+depth,-y+bevel,x+depth+14,y-bevel),LinearGradient(x+depth,0f,x+depth+14,0f,
                    0x65000000,0,Shader.TileMode.CLAMP))
            }
        } else if(t>0f) {
            val (span,zoom)=hingeProjection(t)
            val right=-x+2*x*span
            box(RectF(-x-2,-y,-x+2,y),2f,0xff616676.toInt())
            if(abs(right+x)<2f) { restore(); return }
            val matrix=Matrix()
            matrix.setPolyToPoly(floatArrayOf(-x,-y,x,-y,x,y,-x,y),0,
                floatArrayOf(-x,-y,right,-y*zoom,right,y*zoom,-x,y),0,4)
            concat(matrix)
        }
        if(t>.5f && !paper) {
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
            fade(face,LinearGradient(-x,-y,x,y,intArrayOf(if(paper) 0x15ffffff else 0x46ffffff,0x08ffffff,0x00ffffff,0x22000000),
                floatArrayOf(0f,.32f,.33f,1f),Shader.TileMode.CLAMP))
            fade(RectF(-x,-y,-x+12,y),LinearGradient(-x,0f,-x+12,0f,
                intArrayOf(0x66000000,0x45ffffff,0x2a000000,0),null,Shader.TileMode.CLAMP))
            box(RectF(-x,-y,x,-y+1.6f),0f,0x70ffffff)
            box(face,0f,Color.argb((abs(side)*100).toInt(),6,8,20))
        }
        restore()
        if(t==1f && lift>0f) {
            val motion=mediaLift(lift,kind)
            val k=fittedScale(x,y,kind,wide)*motion.zoom
            save()
            translate(motion.x*x,motion.y*y)
            shadow(0f,(if(wide) 66f else 100f)*k,104f*k)
            rotate(motion.rotation)
            scale(k,k)
            media(g,wide)
            restore()
        }
    }
    private fun Canvas.surface(w:Float,h:Float,quad:FloatArray?,paint:Canvas.()->Unit) {
        if(quad==null) return
        val matrix=Matrix()
        if(!matrix.setPolyToPoly(floatArrayOf(-w,-h,w,-h,w,h,-w,h),0,quad,0,4)) return
        save()
        concat(matrix)
        clipRect(-w,-h,w,h)
        paint()
        restore()
    }
    private fun Canvas.reverseCover(g:Entry,x:Float,y:Float,small:Boolean) {
        val scan=Pictures.get(this@ShelfView,g.back,small)
        if(scan!=null) {
            ink.color=Color.WHITE
            drawBitmap(scan,null,RectF(-x,-y,x,y),ink)
            return
        }
        val area=RectF(-x,-y,x,y)
        fade(area,LinearGradient(-x,-y,x,y,0xff254253.toInt(),0xff09121c.toInt(),Shader.TileMode.CLAMP))
        val font=min(y*.115f,x*.16f)
        label(g.title,0f,-y*.73f,font,white,x*1.8f)
        val picture=Pictures.get(this@ShelfView,g.shot ?: g.cover,small)
        if(picture!=null) art(picture,RectF(-x*.92f,-y*.63f,x*.92f,y*.21f))
        else label(g.system.uppercase(),0f,-y*.1f,font*1.5f,mint,x*1.7f)
        val body=TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color=white; textSize=font*.76f; typeface=normal
        }
        val text=g.description.ifBlank { g.details.ifBlank { g.title } }
        val lines=android.text.StaticLayout.Builder.obtain(text,0,text.length,body,(x*1.78f).toInt().coerceAtLeast(1))
            .setMaxLines(3).setEllipsize(TextUtils.TruncateAt.END).setIncludePad(false).build()
        save(); translate(-x*.89f,y*.27f); lines.draw(this); restore()
        box(RectF(-x*.9f,y*.68f,x*.9f,y*.695f),0f,0x608bb7bf)
        label(systems.getValue(g.system).name,0f,y*.88f,font*.82f,mint,x*1.75f)
    }
    private fun Canvas.closedBox(g:Entry,cover:Bitmap?,x:Float,y:Float,yaw:Float,pitch:Float,small:Boolean=false) {
        val paper=housing(g.system)==Housing.FOLDING_BOX
        val depth=min(x,y)*(if(paper) .36f else if(g.system=="psx") .17f else .26f)
        val p=BoxProjection(x,y,depth,yaw,pitch)
        val tint=cover?.getPixel(cover.width/14,cover.height/3)?.let {
            Color.rgb(Color.red(it)*2/3,Color.green(it)*2/3,Color.blue(it)*2/3)
        } ?: 0xff243d4e.toInt()
        val d=depth/2
        surface(x,d,p.lid) {
            drawColor(tint)
            fade(RectF(-x,-d,x,d),LinearGradient(0f,-d,0f,d,0x16ffffff,0x60ffffff,Shader.TileMode.CLAMP))
            box(RectF(-x,d*.55f,x,d*.72f),0f,0x88000000.toInt())
        }
        surface(d,y,p.edge) {
            drawColor(tint)
            val scan=if(p.spine) Pictures.get(this@ShelfView,g.spine,small) else null
            ink.color=Color.WHITE
            if(scan!=null && scan.height>=scan.width) drawBitmap(scan,null,RectF(-d,-y,d,y),ink)
            else if(p.spine) {
                save(); rotate(90f)
                if(scan!=null) drawBitmap(scan,null,RectF(-y,-d,y,d),ink)
                else {
                    box(RectF(-y,-d,-y*.68f,d),0f,0xff101520.toInt())
                    label(g.system.uppercase(),-y*.84f,d*.27f,d*.8f,mint,y*.28f)
                    label(g.title,y*.14f,d*.36f,d*1.12f,Color.WHITE,y*1.48f)
                }
                restore()
            } else box(RectF(-d*.10f,-y,d*.10f,y),0f,0x95000000.toInt())
            fade(RectF(-d,-y,d,y),LinearGradient(-d,0f,d,0f,
                intArrayOf(0x80000000.toInt(),0x24ffffff,0x26000000,0x60000000,0x55ffffff),
                floatArrayOf(0f,.09f,.55f,.93f,1f),Shader.TileMode.CLAMP))
        }
        surface(x,y,p.face) {
            drawColor(tint)
            if(p.back) reverseCover(g,x,y,small)
            else if(cover!=null) art(cover,RectF(-x,-y,x,y))
            else {
                label(g.system.uppercase(),0f,-y*.74f,y*.12f,mint,x*1.8f)
                label(g.title.take(2).uppercase(),0f,y*.12f,y*.42f,white,x*1.7f)
                label(g.title,0f,y*.8f,y*.13f,white,x*1.8f)
            }
            fade(RectF(-x,-y,x,y),LinearGradient(-x,-y,x,y,if(paper) 0x14ffffff else 0x30ffffff,0x25000000,Shader.TileMode.CLAMP))
            box(RectF(-x,-y,x,-y+1.4f),0f,0x77ffffff)
            box(RectF(-x,-y,-x+1.6f,y),0f,0x55ffffff)
            box(RectF(x-1.6f,-y,x,y),0f,0x55000000)
        }
    }
    private fun Canvas.row(w:Float,g:Entry,b:Bitmap?) {
        targets.clear()
        val count=(w/400).toInt()+3
        val ordered=(max(0,index-count)..min(items.lastIndex,index+count)).sortedByDescending { abs(it-index+offset) }
        val ratio=boxRatio(g.system,b?.let { it.width.toFloat()/it.height })
        val maxW=min(425f,w*.43f)
        val paper=housing(g.system)==Housing.FOLDING_BOX
        val pose=casePose(angle,paper)
        val height=listOf(252f,328f,344f)[sizeChoice]*(1-pose.lift)+358f*pose.lift
        val hero=min(maxW,height*ratio)
        val openShift=hero*.5f*pose.shift
        for(i in ordered) {
            val game=items[i]
            val cover=Pictures.get(this@ShelfView,game.cover)
            val aspect=boxRatio(game.system,cover?.let { it.width.toFloat()/it.height })
            val d=i-index+offset
            val side=d.coerceIn(-1f,1f)
            val focus=1f-abs(side)
            val bw=min(217f,228f*aspect)*(1-focus)+min(maxW,height*aspect)*focus
            val bh=bw/aspect
            val t=if(i==index) pose.opening else 0f
            val cx=w/2+side*(hero/2+126f)+(d-side)*204f+
                if(i==index) openShift else sign(d)*(w*.36f*pose.lift)
            val cy=422f-bh/2-10f*focus+12f*focus*pose.lift
            if(cx+bw<0 || cx-bw>w) continue
            val spin=if(i==index) turn else 0f
            val yaw=(19f+142f*spin)*focus-side*32f
            val widthFactor=abs(cos(Math.toRadians(yaw.toDouble()))).toFloat()
            shadow(cx,426f,bw*.69f*(.24f+.76f*widthFactor))
            if(t>0) {
                val extent=if(paper) t else max(0f,-hingeProjection(t).first)
                if(extent>0f) shadow(cx-bw*extent,426f,bw*.65f*extent)
            }
            targets.add(RectF(cx-bw/2,cy-bh/2,cx+bw/2,cy+bh/2) to i)
            save(); translate(cx,cy)
            val flap=if(i==index && paper) ((angle-.12f)/.15f).coerceIn(0f,1f)*(1f-.65f*t) else 0f
            val flatten=if(i==index) (1f-angle/.12f).coerceIn(0f,1f) else 1f
            if(flatten>0f) closedBox(game,cover,bw/2,bh/2,yaw*flatten,10f*flatten)
            else gameBox(game,cover,bw/2,bh/2,t,side,flap)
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
        if(secondary) {
            label(title,cx,cy+10,29f,inkDark,bw-36)
            return
        }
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
            closedBox(entry,b,bw/2,bh/2,16f,10f,true)
            restore()
        }
    }
    private fun Canvas.console(id:String,cx:Float,base:Float,maxW:Float,maxH:Float) {
        val photo=if(id=="atari2600") "atari2600.png" else consolePhotos[id]?.let { "$it.webp" }
        photo?.let { file ->
            val b=hardware(file)
            val h=min(maxH,maxW*b.height/b.width)
            shadow(cx,base,maxW*.42f)
            art(b,RectF(cx-maxW/2,base-h,cx+maxW/2,base))
            return
        }
        val src=consoleRects[id]
        if(src==null) {
            val h=min(maxH,maxW*.59f)
            shadow(cx,base,h*.9f)
            box(RectF(cx-h*.8f,base-h,cx+h*.8f,base),h*.12f,0xff17262f.toInt())
            box(RectF(cx-h*.58f,base-h*.85f,cx+h*.58f,base-h*.76f),h*.03f,0xff03090e.toInt())
            label(systems.getValue(id).name,cx,base-h*.37f,h*.19f,mint,h*1.46f)
            box(RectF(cx-h*.58f,base-h*.16f,cx-h*.43f,base-h*.11f),2f,mint)
            return
        }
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
        val center=w*.74f
        val previous=oldConsole
        if(previous!=null && transition<1f) {
            saveLayerAlpha(w*.44f,68f,w,400f,((1-transition)*255).toInt())
            console(previous,center-w*.055f*transition,375f,w*.49f,305f)
            restore()
        }
        if(transition<1f) saveLayerAlpha(w*.44f,68f,w,400f,(transition*255).toInt())
        console(g.system,center+w*.045f*(1-transition),375f,w*.49f,305f)
        if(transition<1f) restore()
        val selected=starts.indexOf(systemRange.first)
        val n=min(5,starts.size)
        val start=(selected-2).coerceIn(0,starts.size-n)
        val step=w*.92f/max(3,n)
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
            val current=Pictures.get(this@ShelfView,listOf(g.cover,g.shot,g.label,g.back,g.spine)[page])
            shadow(w/2,450f,min(w*.42f,255f))
            if(current!=null && !(page==2 && g.system=="psp")) art(current,RectF(72f,86f,w-72,444f))
            else if(page==2) {
                save(); translate(w/2,266f)
                val fit=min(1.6f,(w-32)/200)
                scale(fit,fit); media(g); restore()
            } else label(listOf("No cover","No screenshot","","No back cover","No spine")[page],w/2,270f,26f,white,w-40)
            label("‹",52f,285f,66f,white,58f)
            label("›",w-52,285f,66f,white,58f)
            repeat(5) {
                ink.color=if(it==page) mint else muted
                drawCircle(w/2+(it-2)*26f,572f,if(it==page) 7f else 5f,ink)
            }
        } else {
            box(RectF(w*.1f,123f,w*.9f,407f),26f,0xe6081c21.toInt())
            if(tab==1) {
                if(g.description.isNotBlank()) {
                    val body=TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                        color=white; textSize=23f; typeface=normal
                    }
                    val layout=android.text.StaticLayout.Builder.obtain(g.description,0,g.description.length,body,(w*.71f).toInt())
                        .setMaxLines(if(g.manual==null) 8 else 6).setEllipsize(TextUtils.TruncateAt.END).build()
                    save(); translate(w*.145f,143f); layout.draw(this); restore()
                    if(g.manual!=null) action("Open PDF",w/2,359f,260f)
                } else if(g.manual!=null) {
                    label("Game manual",w/2,208f,38f,white,w*.7f)
                    action("Open PDF",w/2,302f,260f)
                } else {
                    label("Game manual",w/2,208f,38f,white,w*.7f)
                    label("Add a matching PDF to",w/2,276f,23f,white,w*.72f)
                    label("downloaded_media/"+g.system+"/manuals",w/2,315f,22f,mint,w*.74f)
                }
            } else {
                val rank=if(recentPosition>0) "Recent #$recentPosition" else "Outside recent games"
                label(rank+if(starred) "    ·    Favorite" else "",w/2,386f,20f,mint,w*.73f)
                // Launches on the left, the last seven days' play on the right.
                label("LAUNCHES",w*.3f,177f,20f,mint,w*.32f)
                label(launches.toString(),w*.3f,268f,74f,white,w*.32f)
                week(w)
                val total=timing(prefs.getLong("played:"+g.id,0))
                label((if(launches>0)"Last launched   ·   $date" else date)+"   ·   $total total",w/2,345f,21f,muted,w*.75f)
            }
        }
        label(g.title,w/2,499f,40f,white,w-48)
        label(systems.getValue(g.system).name,w/2,539f,24f,mint,w-40)
    }
    /** The selected game's play over the seven days ending today (PlayLog),
     *  ported from D-Slot's THIS WEEK bars: a bar a day, today's mint. */
    private var weekBars=LongArray(7)
    private var sessions=emptyList<PlayLog.Session>()
    private var sessionsStamp=-1L
    private fun Canvas.week(w:Float) {
        val left=w*.5f; val right=w*.86f; val bottom=300f; val tall=86f
        val sum=weekBars.sum()
        label("THIS WEEK   ·   "+(if(sum>0) timing(sum) else "not played"),(left+right)/2,177f,20f,mint,right-left+20)
        val most=weekBars.maxOrNull()?.coerceAtLeast(1L) ?: 1L
        val step=(right-left)/7
        val today=java.time.LocalDate.now()
        for(d in 0 until 7) {
            val x=left+d*step
            val h=if(weekBars[d]>0) (tall*weekBars[d]/most).coerceAtLeast(6f) else 3f
            box(RectF(x+step*.18f,bottom-h,x+step*.82f,bottom),5f,
                if(d==6) mint else if(weekBars[d]>0) 0xff3fa98a.toInt() else 0x55b4b6d2)
            val day=today.minusDays((6-d).toLong()).dayOfWeek.getDisplayName(java.time.format.TextStyle.NARROW,java.util.Locale.getDefault())
            label(day,x+step/2,324f,17f,if(d==6) mint else muted,step)
        }
    }

    private val consoleRects=mapOf(
        "gb" to Rect(73,10,360,431), "gbc" to Rect(446,10,737,431),
        "gba" to Rect(758,88,1185,389), "nds" to Rect(1186,5,1590,433),
        "3ds" to Rect(1590,5,1983,434), "nes" to Rect(0,458,405,766),
        "snes" to Rect(406,454,773,770), "n64" to Rect(774,459,1170,764),
        "psp" to Rect(1579,465,1983,738)
    )
    private val years=mapOf("nes" to "1985","snes" to "1991","n64" to "1996","gb" to "1989",
        "gc" to "2001","switch" to "2017",
        "atari2600" to "1977","gamegear" to "1991","megadrive" to "1988","genesis" to "1989",
        "mastersystem" to "1986","pcengine" to "1987",
        "gbc" to "1998","gba" to "2001","nds" to "2004","3ds" to "2011","psx" to "1995","psp" to "2005")
    private fun Canvas.collection(w:Float) {
        val cols=columns(w,sizeChoice)
        val rows=if(sizeChoice==0) 3 else 2
        val start=index/(cols*rows)*cols*rows
        val step=(w-36)/cols
        val cell=354f/rows
        for(j in 0 until rows) {
            val base=81f+(j+1)*cell
            if(mode!=LayoutMode.GRID) {
                box(RectF(12f,base-10,w-12,base),4f,0xff285758.toInt())
                box(RectF(12f,base-10,w-12,base-8),1f,0xff72968b.toInt())
            }
            for(i in 0 until cols) {
                val pos=start+j*cols+i
                val entry=items.getOrNull(pos) ?: break
                val x=18+step*(i+.5f)
                val area=RectF(x-step/2+3,base-cell+3,x+step/2-3,base-11)
                targets.add(area to pos)
                if(pos==index) box(area,8f,mint)
                area.inset(4f,4f)
                if(pos==index || mode==LayoutMode.GRID) box(area,6f,0xdd0d2028.toInt())
                save()
                if(mode==LayoutMode.CARTS) {
                    translate(x,area.centerY())
                    val wide=wideCartridge(entry.system)
                    val k=min(area.width()/215f,area.height()/if(wide) 150f else 240f)
                    scale(k,k); media(entry,wide,true)
                } else {
                    val cover=Pictures.get(this@ShelfView,entry.cover,true)
                    val ratio=boxRatio(entry.system,cover?.let { it.width.toFloat()/it.height })
                    val bw=min(area.width()-4,(area.height()-5)*ratio)
                    translate(x,if(mode==LayoutMode.GRID) area.centerY() else area.bottom-bw/ratio/2-3)
                    closedBox(entry,cover,bw/2,bw/ratio/2,16f+148f*(if(pos==index) turn else 0f),10f,true)
                }
                restore()
            }
        }
    }
    override fun onDraw(c:Canvas):Unit = with(c) {
        if(height<=0 || width<=0) return@with
        unit=height/600f
        val w=width/unit
        scale(unit,unit)
        targets.clear()
        val g=items.getOrNull(index)
        background(w,g)
        header(w)
        // The setup wizard is open: FITA and the library so far (SetupWizard).
        val setup=CompanionActivity.setup
        if(secondary && setup!=null) {
            label("FITA",w/2,250f,92f,0xfffff1c8.toInt(),w*.8f)
            label(setup,w/2,330f,26f,white,w*.8f)
            return@with
        }
        if(g==null) {
            val title=if(secondary) "Open FITA on the main screen" else message
            label(title,w*.05f,240f,min(42f,w*.048f),white,w*.56f,Paint.Align.LEFT)
            if(!secondary && !message.startsWith("Reading")) action("Set up library",w*.05f+152f,320f,304f)
            return@with
        }
        if(secondary) { companion(w,g); return@with }
        if(tab==0) { home(w,g); return@with }
        if(tab==1) { systemPicker(w,g); return@with }
        if(multi() && angle==0f) collection(w) else {
        val b=Pictures.get(this@ShelfView,g.cover)
        box(RectF(8f,386f,w-8,441f),21f,0xff052123.toInt())
        box(RectF(8f,383f,w-8,423f),20f,0xff235151.toInt())
        fade(RectF(22f,384f,w-22,421f),LinearGradient(0f,384f,0f,421f,0xff123332.toInt(),0xff447675.toInt(),Shader.TileMode.CLAMP))
        box(RectF(24f,421f,w-24,423f),1f,0x887dfadc.toInt())
        row(w,g,b)
        }
        val showPlay=angle>.8f
        val opacity=if(showPlay) (angle-.8f)*5f else 1f-angle*4f
        if(opacity<=0f) return@with
        if(opacity<1f) saveLayerAlpha(0f,445f,w,600f,(255*opacity).roundToInt())
        if(showPlay) {
            action("Play "+g.title,w/2,488f,min(486f,w*.78f))
            label("X   Manual                 B   Close case",w/2,568f,22f,white,w-44)
        } else {
            val pos=index-systemRange.first+1
            val total=systemRange.last-systemRange.first+1
            ink.textSize=43f; ink.typeface=heavy; ink.color=white; ink.textAlign=Paint.Align.CENTER
            val name=TextUtils.ellipsize(g.title,ink,w*.61f,TextUtils.TruncateAt.END).toString()
            drawText(name,w/2,486f,ink)
            label("A–Z",w*.085f,484f,22f,mint,w*.15f)
            label("R3 Details",w*.91f,478f,20f,mint,w*.16f)
            if(!(multi() && mode==LayoutMode.CARTS))
                label(if(backFacing) "R2 Front" else "R2 Flip",w*.91f,523f,21f,mint,w*.16f)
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
        if(opacity<1f) restore()
    }
}
