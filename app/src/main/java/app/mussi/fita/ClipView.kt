package app.mussi.fita

import android.content.Context
import android.graphics.SurfaceTexture
import android.media.MediaPlayer
import android.net.Uri
import android.view.*
import android.widget.FrameLayout
import kotlin.math.min

// The shelf underneath remains visible until the decoder delivers its first frame.
class ClipView(context:Context):TextureView(context),TextureView.SurfaceTextureListener {
    private var source:Uri?=null
    var full=false
    var failed:()->Unit={}
    private var player:MediaPlayer?=null
    private var videoWidth=0
    private var videoHeight=0
    init { alpha=0f; surfaceTextureListener=this; isFocusable=false }
    fun select(uri:Uri?) {
        if(source==uri) return
        release()
        source=uri
        if(uri!=null && isAvailable) postDelayed(prepare,350)
    }
    private fun release() {
        removeCallbacks(prepare)
        alpha=0f
        val old=player
        player=null
        old?.release()
    }
    private fun fit() {
        val frame=parent as? FrameLayout ?: return
        if(videoWidth<=0 || videoHeight<=0 || frame.height==0) return
        val unit=frame.height/600f
        val k=if(full) min(frame.width.toFloat()/videoWidth,frame.height.toFloat()/videoHeight)
            else min((frame.width-144*unit)/videoWidth,358*unit/videoHeight)
        if(k<=0) return
        val h=(videoHeight*k).toInt()
        layoutParams=FrameLayout.LayoutParams((videoWidth*k).toInt(),h,Gravity.TOP or Gravity.CENTER_HORIZONTAL)
            .apply { topMargin=((if(full) 300 else 265)*unit-h/2).toInt() }
    }
    private val prepare=Runnable {
        val uri=source ?: return@Runnable
        val texture=surfaceTexture ?: return@Runnable
        if(player!=null) return@Runnable
        try {
            val p=MediaPlayer()
            player=p
            val output=Surface(texture)
            try { p.setSurface(output) } finally { output.release() }
            p.setVolume(0f,0f)
            p.isLooping=true
            p.setOnErrorListener { mp,_,_ -> if(player===mp) { release(); failed() }; true }
            p.setOnVideoSizeChangedListener { mp,w,h ->
                if(player===mp) { videoWidth=w; videoHeight=h; fit() }
            }
            p.setOnPreparedListener { mp -> if(player===mp) mp.start() }
            p.setOnInfoListener { mp,code,_ ->
                if(player===mp && code==MediaPlayer.MEDIA_INFO_VIDEO_RENDERING_START) alpha=1f
                false
            }
            p.setDataSource(context,uri)
            p.prepareAsync()
        } catch(_:Exception) { release(); failed() }
    }
    override fun onSurfaceTextureAvailable(surface:SurfaceTexture,w:Int,h:Int) { if(source!=null) postDelayed(prepare,350) }
    override fun onSurfaceTextureDestroyed(surface:SurfaceTexture):Boolean { release(); return true }
    override fun onSurfaceTextureSizeChanged(surface:SurfaceTexture,w:Int,h:Int) {}
    override fun onSurfaceTextureUpdated(surface:SurfaceTexture) {}
}
