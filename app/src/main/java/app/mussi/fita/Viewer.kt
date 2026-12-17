package app.mussi.fita

import android.app.*
import android.graphics.*
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.view.*
import android.widget.*
import java.util.concurrent.Executors
import kotlin.math.*

private fun Activity.overlay():Dialog=Dialog(this,android.R.style.Theme_Material_NoActionBar_Fullscreen).apply {
    if(this@overlay is CompanionActivity) window?.addFlags(android.view.WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE)
    window?.setBackgroundDrawable(android.graphics.drawable.ColorDrawable(0xff071b21.toInt()))
}

fun Activity.movie(uri:Uri,closed:()->Unit={}) {
    val dialog=overlay()
    val clip=ClipView(this).apply { full=true }
    val root=FrameLayout(this)
    root.setBackgroundColor(Color.BLACK)
    root.addView(TextView(this).apply {
        text="Loading video…    ·    Tap to close"
        gravity=Gravity.CENTER
    })
    root.addView(clip,FrameLayout.LayoutParams(2,2))
    dialog.setOnKeyListener { _,key,_ ->
        if(key==KeyEvent.KEYCODE_BUTTON_B || key==KeyEvent.KEYCODE_BUTTON_A) { dialog.dismiss(); true } else false
    }
    root.setOnClickListener { dialog.dismiss() }
    dialog.setContentView(root)
    dialog.setOnDismissListener { clip.select(null); closed() }
    clip.failed={ dialog.dismiss(); Toast.makeText(this,"Cannot play this video",Toast.LENGTH_SHORT).show() }
    dialog.show()
    clip.select(uri)
}

fun Activity.inspect(g:Entry,initial:Int=0) {
    val dialog=overlay()
    val sources=listOf(g.cover,g.back,g.spine,g.shot,g.label)
    val names=listOf("Front","Back","Spine","Screenshot","Media")
    var pos=initial
    val body=LinearLayout(this).apply { orientation=LinearLayout.HORIZONTAL }
    val art=object:View(this) {
        val ink=Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
        override fun onDraw(canvas:Canvas) {
            val bmp=Pictures.get(this,sources[pos])
            val cx=width/2f
            val cy=height/2f
            if(bmp==null) {
                ink.color=0xff8bffca.toInt()
                ink.textSize=min(width*.065f,height*.07f)
                ink.textAlign=Paint.Align.CENTER
                if(pos==2) {
                    canvas.drawRoundRect(cx-38,20f,cx+38,height-20f,6f,6f,ink)
                    canvas.rotate(90f,cx,cy)
                    ink.color=0xff122329.toInt()
                    ink.textSize=min(38f,(height-65f)/max(1f,ink.measureText(g.title))*ink.textSize)
                    canvas.drawText(g.title,cx,cy+10,ink)
                } else canvas.drawText(names[pos]+" unavailable",cx,cy,ink)
                return
            }
            val k=min(width*.93f/bmp.width,height*.9f/bmp.height)
            val x=bmp.width*k/2; val y=bmp.height*k/2
            ink.color=Color.WHITE
            canvas.drawBitmap(bmp,null,RectF(cx-x,cy-y,cx+x,cy+y),ink)
        }
    }
    val pane=LinearLayout(this).apply { orientation=LinearLayout.VERTICAL; setPadding(16,16,20,16) }
    fun line(value:String,sz:Float,color:Int=Color.WHITE) {
        pane.addView(TextView(this).apply { text=value; textSize=sz; setTextColor(color); setPadding(0,4,0,8) })
    }
    fun button(value:String,fn:()->Unit)=Button(this).apply { text=value; setOnClickListener { fn() }; pane.addView(this) }
    line(g.title,22f)
    line(systems.getValue(g.system).name+"  ·  "+timing(getSharedPreferences("shelf",0).getLong("played:"+g.id,0))+" estimated",14f,0xff76ecc4.toInt())
    if(g.details.isNotBlank()) line(g.details,15f)
    val flip=button(names[pos]+"  ›  Flip") {}
    fun turn(step:Int) {
        art.animate().cancel()
        art.animate().rotationY(90f*step).setDuration(145).withEndAction {
            pos=Math.floorMod(pos+step,if(initial>=3) 5 else 3)
            flip.text=names[pos]+"  ›  Flip"
            art.rotationY=-90f*step
            art.invalidate()
            art.animate().rotationY(0f).setDuration(145).start()
        }.start()
    }
    art.setOnClickListener { turn(1) }
    flip.setOnClickListener { turn(1) }
    g.clip?.let { button("Watch video") { movie(it) } }
    g.manual?.let { button("Read manual") { readManual(it) } }
    button("Close") { dialog.dismiss() }
    line(g.description.ifBlank { g.file },15f)
    body.addView(art,LinearLayout.LayoutParams(0,-1,1.1f))
    body.addView(ScrollView(this).apply { addView(pane) },LinearLayout.LayoutParams(0,-1,1f))
    dialog.setContentView(body)
    dialog.setOnKeyListener { _,key,e ->
        if(key!=KeyEvent.KEYCODE_DPAD_LEFT && key!=KeyEvent.KEYCODE_DPAD_RIGHT) false
        else { if(e.action==0 && e.repeatCount==0) turn(if(key==KeyEvent.KEYCODE_DPAD_LEFT) -1 else 1); true }
    }
    dialog.show()
}

fun Activity.readManual(uri:Uri) {
    val d=overlay()
    val root=LinearLayout(this).apply { orientation=LinearLayout.VERTICAL }
    val image=ImageView(this)
    val bar=LinearLayout(this)
    root.addView(image,LinearLayout.LayoutParams(-1,0,1f))
    root.clipChildren=true
    bar.setBackgroundColor(0xff071b21.toInt())
    root.addView(bar)
    val worker=Executors.newSingleThreadExecutor()
    var page=0
    var count=1
    var token=0
    val zoom=Button(this)
    var zoomed=false
    fun render() {
        val id=++token
        val number=page
        image.scaleX=1f; image.scaleY=1f; zoomed=false
        image.translationX=0f; image.translationY=0f
        zoom.text="Loading…"
        worker.execute {
            val result=runCatching {
                contentResolver.openFileDescriptor(uri,"r")!!.use { fd ->
                    PdfRenderer(fd).use { pdf ->
                        pdf.openPage(number).use { p ->
                            val scale=2000f/max(p.width,p.height)
                            val bmp=Bitmap.createBitmap(max(1,(p.width*scale).toInt()),max(1,(p.height*scale).toInt()),Bitmap.Config.ARGB_8888)
                            bmp.eraseColor(Color.WHITE)
                            p.render(bmp,null,null,PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                            bmp to pdf.pageCount
                        }
                    }
                }
            }
            runOnUiThread {
                if(token==id && d.isShowing) result.fold({
                    image.setImageBitmap(it.first); count=it.second
                    zoom.text="${page+1} / $count · Zoom"
                },{
                    d.dismiss()
                    Toast.makeText(this,"Could not read this PDF",Toast.LENGTH_SHORT).show()
                })
            }
        }
    }
    fun step(dir:Int) {
        val next=(page+dir).coerceIn(0,count-1)
        if(next!=page) { page=next; render() }
    }
    fun control(b:Button,title:String,fn:()->Unit) {
        b.text=title; b.setOnClickListener { fn() }
        bar.addView(b,LinearLayout.LayoutParams(0,-2,if(b==zoom) 2f else 1f))
    }
    control(Button(this),"Prev") { step(-1) }
    control(zoom,"Zoom") {
        zoomed=!zoomed
        image.scaleX=if(zoomed) 2f else 1f; image.scaleY=image.scaleX
        image.translationX=0f; image.translationY=0f
    }
    control(Button(this),"Next") { step(1) }
    control(Button(this),"Close") { d.dismiss() }
    var x=0f; var y=0f
    image.setOnTouchListener { _,e ->
        if(e.action==0) { x=e.rawX; y=e.rawY }
        if(e.action==2 && zoomed) {
            image.translationX=(image.translationX+e.rawX-x).coerceIn(-image.width*.5f,image.width*.5f)
            image.translationY=(image.translationY+e.rawY-y).coerceIn(-image.height*.5f,image.height*.5f)
            x=e.rawX; y=e.rawY
        }
        if(!zoomed && e.action==1 && abs(e.rawX-x)>60) step(if(e.rawX<x) 1 else -1)
        true
    }
    d.setContentView(root)
    d.setOnDismissListener { token++; worker.shutdownNow() }
    d.setOnKeyListener { _,key,e ->
        if(key!=KeyEvent.KEYCODE_BUTTON_L1 && key!=KeyEvent.KEYCODE_BUTTON_R1) false
        else { if(e.action==0) step(if(key==KeyEvent.KEYCODE_BUTTON_L1) -1 else 1); true }
    }
    d.show(); render()
}
