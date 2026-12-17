package app.mussi.fita

import kotlin.math.*

fun daylight(hour:Float):Float {
    val t=min((hour-5.5f)/2.5f,(20.5f-hour)/3f).coerceIn(0f,1f)
    return t*t*(3-2*t)
}

fun curtainOffset(x:Float,y:Float,time:Float):Float {
    val left=(1f-abs(x-243f)/51f).coerceAtLeast(0f)
    val right=(1f-abs(x-437f)/31f).coerceAtLeast(0f)
    val weight=if(y<110f) left+right else left+right*((152f-y)/42f).coerceAtLeast(0f)
    return 5f*weight*(y/225f).coerceIn(0f,1f)*((270f-y)/30f).coerceIn(0f,1f)*
        sin(time*1.3f-y*.016f+x*.009f)
}

fun companionClip(active:Boolean,tab:Int,page:Int)=active && tab==0 && page==1

fun synopsis(text:String)=text.trim().replace(Regex("""\s+""")," ").take(1500)
