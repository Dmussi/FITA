package app.mussi.fita

import android.content.Context
import java.io.File
import android.graphics.*
import android.net.Uri
import android.provider.DocumentsContract as Docs
import android.util.LruCache
import java.util.concurrent.Executors
import java.lang.ref.WeakReference

data class Entry(val system:String, val file:String, val uri:Uri, val path:String?, val label:Uri?, val cover:Uri?, val shot:Uri?, val fan:Uri?, val logo:Uri?, val manual:Uri?, val clip:Uri?=null, val description:String="",val back:Uri?=null,val spine:Uri?=null,val details:String="",val title:String=displayTitle(file),val icon:Uri?=null) {
    val lookupTitle get()=if(system=="switch") title else searchTitle(file)
    val missingCover get()=cover==null || cover==icon
    val id = uri.toString()
}
private data class Node(val name:String, val id:String, val folder:Boolean)
private fun Uri.document(id:String) = Docs.buildDocumentUriUsingTree(this,id)

private fun Context.children(tree:Uri,id:String = Docs.getTreeDocumentId(tree)):List<Node> {
    val cols = arrayOf(Docs.Document.COLUMN_DISPLAY_NAME, Docs.Document.COLUMN_DOCUMENT_ID, Docs.Document.COLUMN_MIME_TYPE)
    return contentResolver.query(Docs.buildChildDocumentsUriUsingTree(tree,id),cols,null,null,null)?.use { cursor ->
        buildList {
            while(cursor.moveToNext()) add(Node(cursor.getString(0) ?: continue,cursor.getString(1),cursor.getString(2)==Docs.Document.MIME_TYPE_DIR))
        }
    } ?: error("Could not read the selected folder")
}
private fun Context.descriptions(uri:Uri):Map<String,Pair<String,String>> = runCatching {
    val result=mutableMapOf<String,Pair<String,String>>()
    val fields=mutableMapOf<String,String>()
    contentResolver.openInputStream(uri)?.use { input ->
        val xml=android.util.Xml.newPullParser()
        xml.setFeature(org.xmlpull.v1.XmlPullParser.FEATURE_PROCESS_DOCDECL,false)
        xml.setInput(input,null)
        var path=""
        var desc=""
        var inGame=false
        while(xml.next()!=org.xmlpull.v1.XmlPullParser.END_DOCUMENT) {
            if(xml.eventType==org.xmlpull.v1.XmlPullParser.START_TAG) {
                when(xml.name) {
                    "game" -> { inGame=true; path=""; desc=""; fields.clear() }
                    "developer","genre","releasedate","rating" -> if(inGame) {
                        val name=xml.name
                        fields[name]=xml.nextText().trim().take(120)
                    }
                    "path" -> if(inGame) path=xml.nextText().trim().substringAfterLast('/').lowercase()
                    "desc" -> if(inGame) desc=synopsis(xml.nextText())
                }
            } else if(xml.eventType==org.xmlpull.v1.XmlPullParser.END_TAG && xml.name=="game") {
                if(path.isNotEmpty()) result[path]=desc to facts(fields)
                inGame=false
            }
        }
    }
    result
}.getOrElse { emptyMap() }

fun Context.scan(root:Uri, media:Uri?):List<Entry> {
    val art = media?.let { children(it).filter { f -> f.folder }.associateBy { f -> systemFolder(f.name) } }.orEmpty()
    val games = mutableListOf<Entry>()
    val rootId=Docs.getTreeDocumentId(root)
    val rootName=rootId.substringAfterLast('/').substringAfterLast(':')
    val dirs=if(systemFolder(rootName)=="switch") listOf(Node(rootName,rootId,true))
        else children(root).filter { it.folder }
    val downloaded=File(filesDir,"art").list()?.toHashSet().orEmpty()
    for (dir in dirs) {
        val sys = systemFolder(dir.name)
        if (sys !in systems) continue
        val folders = art[sys]?.let { children(media!!,it.id).filter { f -> f.folder }.associateBy { f -> f.name } }.orEmpty()
        fun images(type:String,extensions:Set<String> = setOf("jpg","jpeg","png","webp")):Map<String,Uri> {
            val id = folders[type]?.id ?: return emptyMap()
            return children(media!!,id).filter { !it.folder && it.name.substringAfterLast('.').lowercase() in extensions }
                .associate { key(it.name) to media.document(it.id) }
        }
        val labels = images("physicalmedia")
        val covers = images("covers")
        val backs=images("backcovers")
        val spines=images("spines")
        val shots = images("screenshots")
        val fans = images("fanart")
        val logos = images("marquees")
        val manuals = images("manuals",setOf("pdf"))
        val formats=setOf("mp4","webm","mkv","m4v")
        val clips=images("trailers",formats)+images("videos",formats)
        val files=children(root,dir.id)
        val info=files.firstOrNull { !it.folder && it.name.equals("gamelist.xml",true) }
            ?.let { descriptions(root.document(it.id)) }.orEmpty()
        fun entries(nodes:List<Node>,depth:Int):Sequence<Node> = sequence {
            for(node in nodes) {
                if(!node.folder) yield(node)
                else if(sys=="switch" && depth<3 && switchSubfolder(node.name) &&
                    !(node.name.equals("peanuts",true) && nodes.any { isNativeSwitch(sys,it.name) })) {
                    yieldAll(entries(runCatching { children(root,node.id) }.getOrDefault(emptyList()),depth+1))
                }
            }
        }
        for (f in entries(files,0)) {
            if (f.folder || !accepts(sys,f.name)) continue
            val k = key(f.name)
            val path = if(root.authority=="com.android.externalstorage.documents") storagePath(f.id) else null
            val metadata=info[f.name.lowercase()]
            val uri=root.document(f.id)
            val native=if(isNativeSwitch(sys,f.name)) runCatching {
                contentResolver.openFileDescriptor(uri,"r")?.let { fd ->
                    android.os.ParcelFileDescriptor.AutoCloseInputStream(fd).use { readNativeArt(it.channel) }
                }
            }.getOrNull() else null
            val title=native?.title ?: if(sys=="switch") switchTitle(f.name) else displayTitle(f.name)
            fun local(media:Map<String,Uri>)=media[k] ?: if(sys=="switch") media[title.lowercase()] else null
            val game=Entry(sys,f.name,uri,path,local(labels),local(covers),local(shots),local(fans),local(logos),local(manuals),local(clips),metadata?.first.orEmpty(),local(backs),local(spines),metadata?.second.orEmpty(),title)
            val loaded=if(downloaded.isEmpty()) game else game.withDownloads(filesDir,downloaded)
            val icon=if(loaded.cover==null) native?.icon?.let { bytes ->
                runCatching {
                    val folder=File(cacheDir,"switch-icons").apply { mkdirs() }
                    val target=File(folder,game.artId())
                    target.writeBytes(bytes)
                    Uri.fromFile(target)
                }.getOrNull()
            } else null
            games.add(if(icon==null) loaded else loaded.copy(cover=icon,icon=icon))
        }
    }
    return games.sortedWith(compareBy({it.system},{it.title.lowercase()}))
}

object Pictures {
    private val covers = Decoder(768,24)
    private val thumbnails = Decoder(240,12)
    fun get(view:android.view.View,uri:Uri?,small:Boolean=false):Bitmap? =
        (if(small) thumbnails else covers).get(view,uri)
    fun refresh() {
        covers.reset()
        thumbnails.reset()
    }
}

private class Decoder(private val limit:Int,megabytes:Int) {
    private val pool = Executors.newFixedThreadPool(2)
    private val cache = object:LruCache<Uri,Bitmap>(megabytes*1024*1024) {
        override fun sizeOf(key:Uri,value:Bitmap) = value.allocationByteCount
    }
    private val pending = mutableMapOf<Uri,MutableList<WeakReference<android.view.View>>>()
    private val failed = mutableSetOf<Uri>()
    private val main=android.os.Handler(android.os.Looper.getMainLooper())
    @Volatile private var generation=0
    fun reset() {
        generation++
        pending.clear()
        cache.evictAll()
        failed.clear()
    }
    fun get(view:android.view.View,uri:Uri?):Bitmap? {
        if(uri==null || uri in failed) return null
        cache.get(uri)?.let { return it }
        pending[uri]?.let { list ->
            if(list.none { it.get()===view }) list.add(WeakReference(view))
            return null
        }
        val token=generation
        pending[uri] = mutableListOf(WeakReference(view))
        val resolver = view.context.contentResolver
        pool.execute {
            if(token!=generation) return@execute
            val bmp = runCatching {
                ImageDecoder.decodeBitmap(ImageDecoder.createSource(resolver,uri)) { d,info,_ ->
                    d.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                    val edge = maxOf(info.size.width,info.size.height)
                    d.setTargetSampleSize(maxOf(1,(edge+limit-1)/limit))
                }
            }.getOrNull()
            main.post {
                if(token!=generation) return@post
                if(bmp!=null) cache.put(uri,bmp) else failed.add(uri)
                pending.remove(uri)?.forEach { it.get()?.invalidate() }
            }
        }
        return null
    }
}
