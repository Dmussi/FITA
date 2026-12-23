package app.mussi.fita.core

import java.net.URI
import java.net.URLEncoder

/** Turns a saved walkthrough into a page that reads well on a small screen. */
object Guides {
    class Heading(val id: String, val title: String, val level: Int)
    class Page(val body: String, val headings: List<Heading>)

    fun escape(text: String) = text.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;")

    private val rule = Regex("""^\s*([=\-*~#_+.])\1{9,}\s*$""")
    private val underline = Regex("""^\s*([=\-*~#])\1{2,}\s*$""")
    /** A section's search code, like [WLK01]. */
    private val code = Regex("""\[[A-Za-z0-9.]{2,10}]\s*$""")
    private val numbered = Regex("""^\s*(\d{1,2}(\.\d{1,2})*\.?|[IVX]{1,5}\.)\s+\S.*$""")
    /** Lined up by hand: a table, a map, a drawing. */
    private val drawn = Regex(""" {3,}|\t|[|+]-{2,}|-{2,}[|+]|[|#]{2,}|^\s*\|""")
    private val bullet = Regex("""^\s*([-*•o]|\d{1,2}[.)])\s+""")
    private val gaps = Regex("""\s{2,}""")

    /** A title stands alone, and is underlined, coded, numbered or in capitals. */
    private fun titled(line: String, before: String?, after: String?): Boolean {
        val t = line.trim()
        if (t.length !in 3..70 || rule.matches(line)) return false
        val under = after != null && underline.matches(after)
        if (!(before.isNullOrBlank() || rule.matches(before)) || !(after.isNullOrBlank() || under || rule.matches(after))) return false
        if (under || code.containsMatchIn(t)) return true
        if (t.length > 50 || t.count(Char::isLetter) < 3) return false
        return t.none(Char::isLowerCase) || numbered.matches(t) && !t.endsWith('.')
    }

    /** A plain-text guide, 79 letters wide: its paragraphs flow to the screen,
     *  its tables and drawings stay as they were lined up. */
    fun plain(text: String): Page {
        val lines = text.replace("\r\n", "\n").replace('\r', '\n').split('\n').map(String::trimEnd)
        val out = StringBuilder()
        val headings = ArrayList<Heading>()
        val block = ArrayList<String>()
        // How wide its writer's paragraphs are. A line that ends well before
        // that, with room for the next word, was meant to end there: a list.
        val wide = lines.filter { it.isNotBlank() && !rule.matches(it) }.map { it.trim().length }.sorted().let { if (it.isEmpty()) 0 else it[it.size * 3 / 4] }.coerceAtMost(90)
        fun ends(line: String, next: String) = line.trim().length + 1 + next.trim().substringBefore(' ').length < wide * .8f
        fun flush() {
            if (block.isEmpty()) return
            if (block.any { drawn.containsMatchIn(it.trim()) }) out.append("<pre>").append(escape(block.joinToString("\n"))).append("</pre>\n")
            else {
                out.append("<p>")
                for ((i, line) in block.withIndex()) {
                    if (i > 0) out.append(if (bullet.containsMatchIn(line) || ends(block[i - 1], line)) "<br>" else " ")
                    out.append(escape(line.trim()))
                }
                out.append("</p>\n")
            }
            block.clear()
        }
        var i = 0
        while (i < lines.size) {
            val line = lines[i]
            val after = lines.getOrNull(i + 1)
            when {
                line.isBlank() -> flush()
                rule.matches(line) -> { flush(); out.append("<hr>\n") }
                block.isEmpty() && titled(line, lines.getOrNull(i - 1), after) -> {
                    val h = Heading("fita${headings.size}", line.trim().replace(code, "").replace(gaps, "  ").trim().ifEmpty { line.trim() }, 3)
                    headings += h
                    out.append("<h3 id=\"${h.id}\">").append(escape(h.title)).append("</h3>\n")
                    if (after != null && underline.matches(after)) i++
                }
                else -> block += line
            }
            i++
        }
        flush()
        return Page(out.toString(), headings)
    }

    private val heading = Regex("""<h([1-4])(\s[^>]*)?>(.*?)</h\1\s*>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
    private val tag = Regex("""<[^>]+>""")

    /** A guide that is a web page: its own headings are the contents. */
    fun web(body: String): Page {
        val headings = ArrayList<Heading>()
        val marked = heading.replace(body) { m ->
            val title = m.groupValues[3].replace(tag, "").replace("&nbsp;", " ").replace("&amp;", "&").replace("&#39;", "'").replace("&quot;", "\"").replace(Regex("""\s+"""), " ").trim()
            if (title.isEmpty()) return@replace m.value
            val h = Heading("fita${headings.size}", title, m.groupValues[1].toInt())
            headings += h
            "<a id=\"${h.id}\"></a>${m.value}"
        }
        return Page(marked, headings)
    }

    /**
     * The whole page, in FITA's colours. The guide came from some website, so
     * the first thing here forbids it everything but pictures and looks: no
     * scripts at all, not even ours, and nothing it could send anywhere.
     */
    fun document(page: Page): String = """<!DOCTYPE html><html><head><meta charset="utf-8">
<meta http-equiv="Content-Security-Policy" content="$ALLOWED">
<meta name="viewport" content="width=device-width,initial-scale=1"><style>
body{margin:0;padding:14px 18px 40vh;background:#12141c;color:#ebebf0;font:16px/1.55 sans-serif;overflow-wrap:anywhere}
main *{max-width:100%;background:none!important;color:inherit!important}
main a{color:#8be9b4!important}
main h1,main h2,main h3,main h4{color:#8be9b4!important;line-height:1.25;margin:1.3em 0 .5em}
main img{height:auto!important;border-radius:6px}
main pre{font:12.5px/1.3 monospace;white-space:pre;overflow-x:auto;background:#1b1e29!important;border-radius:10px;padding:10px 12px}
main table{display:block;overflow-x:auto;border-collapse:collapse}
main td,main th{border:1px solid #343848;padding:4px 7px}
main hr{border:0;border-top:1px solid #2b2f3d;margin:1.2em 0}
</style></head><body><main>
${page.body}
</main></body></html>"""

    const val ALLOWED = "default-src 'none'; img-src https: data:; style-src 'unsafe-inline'"
}

/** Where guides are found, and which addresses are guides. */
object GuideSites {
    /** The name as people write it: no marks a search would trip over. */
    fun words(title: String) = title.replace(':', ' ').replace(Regex("""\s+"""), " ").trim()

    private fun search(text: String) = "https://duckduckgo.com/?q=" + URLEncoder.encode(text, "UTF-8")

    // A backslash first: DuckDuckGo goes straight to its first result.
    fun gameFaqs(title: String, system: String) = search("\\ ${words(title)} $system guides site:gamefaqs.gamespot.com")
    fun neoseeker(title: String, system: String) = search("\\ ${words(title)} $system walkthrough site:neoseeker.com")
    fun web(text: String) = search(text)

    enum class Place { GUIDE, LIST, GAME, ELSEWHERE }

    private val faqs = Regex("""^https://gamefaqs\.gamespot\.com(/[^/?#]+/\d+-[^/?#]+)(/faqs(/\d+)?)?""")

    /** On GameFAQs: a guide, a game's list of guides, or a game's page. */
    fun place(url: String): Place {
        val m = faqs.find(url) ?: return Place.ELSEWHERE
        return if (m.groupValues[3].isNotEmpty()) Place.GUIDE else if (m.groupValues[2].isNotEmpty()) Place.LIST
            else if (url.removePrefix("https://gamefaqs.gamespot.com" + m.groupValues[1]).trimStart('/').let { it.isEmpty() || it[0] in "?#" }) Place.GAME else Place.ELSEWHERE
    }

    fun listOf(game: String) = "https://gamefaqs.gamespot.com" + faqs.find(game)!!.groupValues[1] + "/faqs"

    fun isWeb(url: String?) = url != null && Regex("""^https://[^\s/]+\.[^\s/]+(/\S*)?$""", RegexOption.IGNORE_CASE).matches(url)

    /** [next] is another page of the guide that starts at [first]. */
    fun sameGuide(first: String, next: String): Boolean = runCatching {
        val a = URI(first.substringBefore('#')); val b = URI(next.substringBefore('#'))
        fun parts(u: URI, n: Int) = u.path.split('/').filter(String::isNotEmpty).take(n)
        val n = if (place(first) == Place.GUIDE) 4 else 2
        isWeb(next) && a.host == b.host && parts(a, n).isNotEmpty() && parts(a, n) == parts(b, n)
    }.getOrDefault(false)

    /** Run in GameFAQs' list of a game's guides: the address of its first. */
    const val FIRST = """(function(){var here=location.pathname.replace(/\/faqs.*$/,'')+'/faqs/';
for(const a of document.querySelectorAll('a[href]'))if(a.host==location.host&&a.pathname.startsWith(here)&&/^\d+$/.test(a.pathname.slice(here.length)))return a.href;
return ''})()"""

    /**
     * Run in a guide's page: gives back its text ("plain") or its marked-up
     * body ("web") without scripts, forms and adverts, and the address of its
     * next page. GameFAQs' text guides are in pre blocks; its newer ones in
     * .ffaq; of other sites, the article.
     */
    const val READ = """(function(){
function whole(e){const c=e.cloneNode(true);
 c.querySelectorAll('script,style,link,iframe,object,embed,noscript,form,button,input,nav,aside,ins,.ad,.ads,[class*="advert"],[id*="advert"]').forEach(x=>x.remove());
 c.querySelectorAll('*').forEach(x=>{for(const n of x.getAttributeNames())if(!['href','src','data-src','id','alt','colspan','rowspan'].includes(n))x.removeAttribute(n)});
 c.querySelectorAll('img').forEach(i=>{const s=i.getAttribute('data-src')||i.getAttribute('src');i.removeAttribute('data-src');
  try{i.setAttribute('src',new URL(s,location.href).href)}catch(_){i.remove()}});
 c.querySelectorAll('a[href]').forEach(a=>a.setAttribute('href',new URL(a.getAttribute('href'),location.href).href));
 return c.innerHTML}
const all=q=>[...document.querySelectorAll(q)];
let kind='',text='',next='';
let pre=all('#faqwrap pre,#faqtext pre,.faqtext pre,.ftext pre,pre[id^="faqspan"]');
if(!pre.length)pre=all('pre').filter(p=>p.innerText.length>1500).sort((a,b)=>b.innerText.length-a.innerText.length).slice(0,1);
if(pre.length){kind='plain';text=pre.map(p=>p.innerText).join('\n')}
else{const part=all('.ffaq');const e=part.length?part:all('#faqwrap,.guide-content,[itemprop="articleBody"],article,main').slice(0,1);
 if(e.length){kind='web';text=e.map(whole).join('\n')}}
const n=document.querySelector('a[rel="next"],link[rel="next"]')||all('a[href]').find(a=>/^next(\s+page)?\s*[›»>]*$/i.test(a.innerText.trim()));
if(n)next=n.href;
return JSON.stringify({kind,text,next})})()"""
}
