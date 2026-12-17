package app.mussi.fita

import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.channels.FileChannel

data class NativeArt(val title:String?,val icon:ByteArray?)

// Peanuts Native NUP v1. Read only the directory header, package rows and base metadata.
fun readNativeArt(channel:FileChannel):NativeArt? = runCatching {
    val length=channel.size()
    fun read(offset:Long,size:Int):ByteBuffer {
        require(offset>=0 && size in 1..8388608 && offset<=length-size)
        val buffer=ByteBuffer.allocate(size).order(ByteOrder.LITTLE_ENDIAN)
        channel.position(offset)
        while(buffer.hasRemaining()) require(channel.read(buffer)>0)
        buffer.flip()
        return buffer
    }
    val header=read(0,128)
    require(header.getInt(0)==0x0150554e)
    val offset=header.getLong(8)
    val toc=read(offset,48)
    require(toc.getInt(0)==0x01434f54)
    val count=toc.getInt(4)
    require(count in 1..2048 && header.getLong(16)>=48L+64L*count)
    val packages=read(offset+48,count*64)
    val base=(0 until count).firstOrNull { packages.get(it*64+24).toInt()==0 } ?: return null
    val meta=read(packages.getLong(base*64+32),packages.getInt(base*64+40))
    val records=mutableMapOf<Int,ByteArray>()
    while(meta.remaining()>=8) {
        val type=meta.short.toInt()
        meta.short
        val size=meta.int
        require(size in 0..meta.remaining())
        if(type in 0..5 && size<=1024*1024) records[type]=ByteArray(size).also { meta.get(it) }
        else meta.position(meta.position()+size)
    }
    val shift=if(0 in records) 1 else 0
    val title=records[5-shift]?.takeIf { it.size<=1024 }?.toString(Charsets.UTF_8)
        ?.trim { it<=' ' }?.takeIf { it.isNotBlank() && it.none(Char::isISOControl) }
    val icon=records[3-shift]?.takeIf { it.size>=8 && ((it[0].toInt()==-1 && it[1].toInt()==-40) ||
        (it[0].toInt()==-119 && it[1].toInt()==80 && it[2].toInt()==78 && it[3].toInt()==71)) }
    NativeArt(title,icon)
}.getOrNull()

fun switchTitle(file:String):String = searchTitle(file).replace('_',' ')
    .replace(Regex("""(?i)\s*\b0[0-9a-f]{15}\b\s*""")," ").trim(' ','-').ifBlank { displayTitle(file) }
