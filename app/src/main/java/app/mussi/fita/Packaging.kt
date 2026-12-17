package app.mussi.fita

import kotlin.math.*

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
