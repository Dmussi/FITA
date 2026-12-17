package app.mussi.fita

import kotlin.math.*

// Project the eight corners once. Adjacent faces share exactly the same edges.
class BoxProjection(x:Float,y:Float,val depth:Float,degrees:Float,pitch:Float) {
    private val yaw=Math.toRadians(degrees.toDouble())
    private val c=cos(yaw).toFloat()
    private val s=sin(yaw).toFloat()
    val back=c<0f
    val spine=s>0f
    private val points=FloatArray(16)
    init {
        val tilt=Math.toRadians(pitch.toDouble())
        val cp=cos(tilt).toFloat()
        val sp=sin(tilt).toFloat()
        val distance=max(x,y)*10f
        for(i in 0..7) {
            val a=if(i%4 in 1..2) x else -x
            val b=if(i%4>=2) y else -y
            val z=if(i<4) depth/2 else -depth/2
            val forward=z*c-a*s
            val k=distance/(distance-forward*cp+b*sp)
            points[2*i]=(a*c+z*s)*k
            points[2*i+1]=(b*cp+forward*sp)*k
        }
        val fit=y/(0..7).maxOf { abs(points[it*2+1]) }
        for(i in points.indices) points[i]*=fit
    }
    private fun quad(vararg ids:Int)=FloatArray(8) { points[2*ids[it/2]+it%2] }
    private val eye=max(x,y)*10f
    private val horizontal=eye*cos(Math.toRadians(pitch.toDouble())).toFloat()
    val face=if(abs(c)*horizontal<=depth/2) null else if(back) quad(5,4,7,6) else quad(0,1,2,3)
    val edge=if(abs(s)*horizontal<=x) null else if(spine) quad(4,0,3,7) else quad(1,5,6,2)
    val lid=if(eye*sin(Math.toRadians(pitch.toDouble()))>y) quad(4,5,1,0) else null
    val halfWidth=(0..7).maxOf { abs(points[it*2]) }
}

data class CasePose(val lift:Float,val opening:Float,val shift:Float)

fun casePose(progress:Float,paper:Boolean):CasePose {
    fun ease(v:Float):Float {
        val u=v.coerceIn(0f,1f)
        return u*u*(3f-2f*u)
    }
    val lift=ease(progress/.36f)
    val opening=ease((progress-.24f)/.76f)
    // Make room on the right before pulling the insert from the sleeve.
    val shift=if(paper) opening*opening else ease((progress-.43f)/.57f)
    return CasePose(lift,opening,shift)
}

fun hingeProjection(opening:Float):Pair<Float,Float> {
    val radians=PI*opening
    val magnification=1f/(1f-.115f*sin(radians).toFloat())
    return cos(radians).toFloat()*magnification to magnification
}

enum class Housing(val scale:Float, val pitch:Float) {
    FOLDING_BOX(1f,.83f), CARD_CASE(.62f,1.12f), JEWEL_CASE(1f,1f), UMD_CASE(1f,1.04f)
}

fun wideCartridge(system:String)=system in setOf("n64","snes","gba","genesis","megadrive")

val consolePhotos=mapOf("gc" to "gc","switch" to "switch","gamegear" to "gg",
    "megadrive" to "md","genesis" to "md","mastersystem" to "sms","pcengine" to "pce","psx" to "psx")

fun fittedScale(x:Float,y:Float,kind:Housing,wide:Boolean=false):Float {
    val fit=when {
        kind==Housing.JEWEL_CASE -> (min(x,y)-10f)/100f
        kind==Housing.UMD_CASE -> min((x-10f)/100f,(y-10f)/97f)
        kind!=Housing.FOLDING_BOX -> min((x-12)/108,(y-14)/126)
        wide -> min((x-12)/106,(y-18)/76)
        else -> min((x-12)/106,(y-18)/118)
    }
    return fit.coerceAtLeast(.01f)*kind.scale
}

fun housing(id:String) = when(id) {
    "nds","3ds","switch" -> Housing.CARD_CASE
    "psx","gc" -> Housing.JEWEL_CASE
    "psp" -> Housing.UMD_CASE
    else -> Housing.FOLDING_BOX
}

data class Lift(val x:Float,val y:Float,val zoom:Float,val rotation:Float)

fun contactStrength(progress:Float):Float {
    val remaining=(1f-progress/.35f).coerceIn(0f,1f)
    return remaining*remaining
}

fun mediaLift(progress:Float,kind:Housing):Lift {
    val p=progress.coerceIn(0f,1f)
    val pull=(p/.35f).coerceAtMost(1f)
    val travel=((p-.15f)/.85f).coerceIn(0f,1f)
    val angle=if(kind==Housing.JEWEL_CASE) 32f else -7f
    return Lift(-travel,-.16f*pull+.10f*travel,1+(1.1f/kind.scale-1)*travel,angle*travel)
}
