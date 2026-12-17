package app.mussi.fita

import android.app.Activity
import android.app.Dialog
import android.graphics.*
import android.graphics.drawable.*
import android.text.*
import android.view.*
import android.view.inputmethod.*
import android.widget.*
import kotlin.math.*

private val accent=0xff6cfad0.toInt()
private val secondaryText=0xffb1b7cd.toInt()
private val panelColor=0xff191c2e.toInt()
private val paper=0xfff6f7ff.toInt()

/** A temporary picker. Returning to the shelf never replaces or reorders its list. */
internal class LibraryDialog(
    private val owner:Activity,
    private val games:List<Entry>,
    private val catalog:GameIndex,
    private val initial:Int,
    private val favorites:Set<String>,
    private val recent:List<String>,
    private val toggle:(Int)->Unit,
    private val select:(Int)->Unit
):Dialog(owner,android.R.style.Theme_Material_NoActionBar) {
    private val density=owner.resources.displayMetrics.density
    private fun dp(x:Int)=(x*density).roundToInt()
    private val wide=owner.resources.configuration.screenWidthDp>=700
    private val grid=GridView(owner)
    private val search=EditText(owner)
    private val status=TextView(owner)
    private val empty=TextView(owner)
    private var collection=CollectionTab.ALL
    /** The player's collection shown instead of a tab (Collections), or null. */
    private var chosen:String?=null
    private val prefs=owner.getSharedPreferences("shelf",0)
    private var groups=Collections.decode(prefs.getString(Collections.KEY,null))
    private fun keep(next:Collections) { groups=next; prefs.edit().putString(Collections.KEY,next.encode()).apply() }
    private lateinit var collectionsButton:TextView
    private var platform:String?=null
    private var matches=games.indices.toList()
    private val buttons=mutableListOf<TextView>()
    private val adapter=object:BaseAdapter(){
        override fun getCount()=matches.size
        override fun getItem(position:Int)=games[matches[position]]
        override fun getItemId(position:Int)=matches[position].toLong()
        override fun getView(position:Int,recycled:View?,parent:ViewGroup):View {
            val tile=recycled as? Tile ?: Tile()
            val game=getItem(position)
            tile.game=game
            tile.contentDescription=game.file+" · "+game.system+if(game.uri.toString() in favorites) " · Favorite" else ""
            tile.invalidate()
            return tile
        }
    }

    private fun surface(color:Int)=GradientDrawable().apply {
        setColor(color); cornerRadius=dp(11).toFloat()
    }
    private fun line()=LinearLayout(owner).apply {
        gravity=Gravity.CENTER_VERTICAL
        orientation=LinearLayout.HORIZONTAL
    }
    private fun control(caption:String,action:()->Unit)=TextView(owner).apply {
        text=caption
        textSize=if(wide) 15f else 13f
        gravity=Gravity.CENTER
        setTextColor(paper)
        isFocusable=true
        setPadding(dp(if(wide) 16 else 10),0,dp(if(wide) 16 else 10),0)
        setSingleLine()
        background=StateListDrawable().apply {
            addState(intArrayOf(android.R.attr.state_pressed),surface(0xff465970.toInt()))
            addState(intArrayOf(android.R.attr.state_focused),surface(0xff465970.toInt()))
            addState(intArrayOf(android.R.attr.state_selected),surface(0xff22443f.toInt()))
            addState(intArrayOf(),surface(panelColor))
        }
        layoutParams=LinearLayout.LayoutParams(-2,dp(38)).apply { marginEnd=dp(6) }
        setOnClickListener { action() }
    }

    init {
        val root=LinearLayout(owner).apply {
            orientation=LinearLayout.VERTICAL
            setBackgroundColor(0xff0b0d1a.toInt())
            setPadding(dp(14),dp(8),dp(14),0)
            fitsSystemWindows=true
        }
        val top=line()
        top.addView(control("‹  Shelf"){ dismiss() })
        search.apply {
            hint="Search by game, system or region"
            setSingleLine()
            imeOptions=EditorInfo.IME_ACTION_SEARCH or EditorInfo.IME_FLAG_NO_EXTRACT_UI
            setTextColor(paper); setHintTextColor(secondaryText)
            textSize=15f
            setPadding(dp(14),0,dp(12),0)
            background=surface(panelColor)
            setOnEditorActionListener { _,id,event ->
                if(id==EditorInfo.IME_ACTION_SEARCH || event?.keyCode==KeyEvent.KEYCODE_ENTER) {
                    if(event==null || event.action==KeyEvent.ACTION_UP) {
                        owner.getSystemService(InputMethodManager::class.java).hideSoftInputFromWindow(windowToken,0)
                        grid.requestFocus()
                        grid.setSelection(0)
                    }
                    true
                } else false
            }
        }
        top.addView(search,LinearLayout.LayoutParams(0,dp(40),1f))
        top.addView(control("Clear"){ search.setText(""); platform=null; refresh() })
        root.addView(top,-1,dp(46))
        val bar=line()
        for(tab in CollectionTab.values()) {
            val button=control(tab.caption) { collection=tab; chosen=null; refresh() }
            buttons.add(button)
            bar.addView(button)
        }
        // The player's own collections (ported from D-Slot).
        collectionsButton=control("Collections ▾") { pickCollection() }
        bar.addView(collectionsButton)
        val systemButton=control("Systems ▾") {}
        systemButton.setOnClickListener {
            val options=listOf<String?>(null)+catalog.platforms
            val labels=options.map { systems[it]?.name ?: "All systems" }.toTypedArray()
            android.app.AlertDialog.Builder(owner).setTitle("System")
                .setSingleChoiceItems(labels,options.indexOf(platform)) { dialog,i ->
                    platform=options[i]
                    refresh(); dialog.dismiss()
                }.show()
        }
        buttons.add(systemButton)
        bar.addView(systemButton)
        status.apply { gravity=Gravity.END; setTextColor(secondaryText); textSize=13f; setSingleLine() }
        bar.addView(status,LinearLayout.LayoutParams(0,-2,1f))
        root.addView(bar,-1,dp(52))
        empty.gravity=Gravity.CENTER
        empty.setTextColor(secondaryText)
        empty.textSize=16f
        grid.apply {
            numColumns=GridView.AUTO_FIT
            columnWidth=dp(if(wide) 136 else 109)
            stretchMode=GridView.STRETCH_COLUMN_WIDTH
            horizontalSpacing=dp(8); verticalSpacing=dp(8)
            selector=ColorDrawable(Color.TRANSPARENT)
            adapter=this@LibraryDialog.adapter
            emptyView=empty
            setOnItemClickListener { _,_,p,_ ->
                val i=matches[p]
                dismiss()
                select(i)
            }
            setOnItemLongClickListener { _,_,p,_ -> toggleAt(p); true }
        }
        val content=FrameLayout(owner)
        content.addView(empty,-1,-1)
        content.addView(grid,-1,-1)
        root.addView(content,LinearLayout.LayoutParams(-1,0,1f))
        root.addView(TextView(owner).apply {
            text="A  Select      Y / Hold  Favorite      X  Collections      B  Back"
            gravity=Gravity.CENTER
            setTextColor(secondaryText); textSize=12f
        },-1,dp(30))
        setContentView(root)
        window?.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE or WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN)
        search.addTextChangedListener(object:TextWatcher {
            override fun beforeTextChanged(s:CharSequence?,start:Int,count:Int,after:Int) {}
            override fun onTextChanged(s:CharSequence?,start:Int,before:Int,count:Int) {}
            override fun afterTextChanged(s:Editable?) { refresh() }
        })
        refresh(initial)
        grid.requestFocus()
    }
    private fun refresh(position:Int=0) {
        val shown=chosen?.let { groups.of(it) }
        if(chosen!=null && shown==null) chosen=null
        matches=catalog.results(search.text.toString(),platform,if(shown!=null) CollectionTab.ALL else collection,favorites,recent)
        if(shown!=null) { val ids=shown.games.toSet(); matches=matches.filter { games[it].id in ids } }
        collectionsButton.text=(shown?.name ?: "Collections")+" ▾"
        collectionsButton.isSelected=shown!=null
        collectionsButton.setTextColor(if(shown!=null) accent else paper)
        status.text=matches.size.toString()
        buttons.last().text=platform?.uppercase()?.plus(" ▾") ?: "Systems ▾"
        buttons.forEachIndexed { i,b ->
            b.isSelected=(chosen==null && i==collection.ordinal) || (i==buttons.lastIndex && platform!=null)
            b.setTextColor(if(b.isSelected) accent else paper)
        }
        empty.text=when {
            search.text.isNotBlank() || platform!=null -> "No matches. Clear the search or change systems."
            shown!=null -> "Press X on a game to add it to ${shown.name}."
            collection==CollectionTab.FAVORITES -> "Hold a cover or press Y to save a favorite."
            else -> "Games you launch will appear here."
        }
        adapter.notifyDataSetChanged()
        if(matches.isNotEmpty()) grid.setSelection(position.coerceIn(0,matches.lastIndex))
    }
    /** Collections ▾: show one, make one, rename or delete one. */
    private fun pickCollection() {
        val names=groups.names()
        val labels=(names.map { n -> n+"  ·  "+(groups.of(n)?.games?.size ?: 0) }+listOf("New collection…")).toTypedArray()
        android.app.AlertDialog.Builder(owner).setTitle("Collections")
            .setItems(labels) { _,i ->
                if(i==names.size) askName("New collection","") { typed -> keep(groups.create(typed)); chosen=Collections.clean(typed); refresh() }
                else { chosen=names[i]; refresh() }
            }
            .apply { if(chosen!=null) setNeutralButton("Rename or delete") { _,_ -> manage(chosen!!) } }
            .show()
    }
    private fun manage(name:String) {
        android.app.AlertDialog.Builder(owner).setTitle(name)
            .setItems(arrayOf("Rename","Delete")) { _,i ->
                if(i==0) askName("Rename",name) { typed -> keep(groups.rename(name,typed)); chosen=Collections.clean(typed); refresh() }
                else android.app.AlertDialog.Builder(owner).setTitle("Delete $name?")
                    .setMessage("The collection goes; its games stay in your library.")
                    .setPositiveButton("Delete") { _,_ -> keep(groups.delete(name)); chosen=null; refresh() }
                    .setNegativeButton("Keep",null).show()
            }.show()
    }
    private fun askName(title:String,now:String,done:(String)->Unit) {
        val field=EditText(owner).apply {
            setText(now); setSingleLine(); hint="RPGs, Couch co-op, Finished…"
            filters=arrayOf<InputFilter>(InputFilter.LengthFilter(Collections.MAX_NAME))
        }
        android.app.AlertDialog.Builder(owner).setTitle(title).setView(field)
            .setPositiveButton("Save") { _,_ ->
                val clean=Collections.clean(field.text.toString())
                val taken=groups.of(clean)
                if(clean.isNotEmpty() && (taken==null || taken.name.equals(now,true))) done(clean)
            }
            .setNegativeButton("Cancel",null).show()
    }
    /** X on a game: tick the collections it belongs in. */
    private fun gameCollections(index:Int) {
        val game=games[index]
        val names=groups.names()
        if(names.isEmpty()) {
            askName("New collection with ${game.title}","") { typed ->
                keep(groups.create(typed).toggle(typed,game.id)); refresh(grid.selectedItemPosition)
            }
            return
        }
        val ticked=names.map { groups.holds(it,game.id) }.toBooleanArray()
        android.app.AlertDialog.Builder(owner).setTitle(game.title)
            .setMultiChoiceItems(names.toTypedArray(),ticked) { _,i,_ -> keep(groups.toggle(names[i],game.id)) }
            .setPositiveButton("Done") { _,_ -> refresh(grid.selectedItemPosition) }
            .setNeutralButton("New collection…") { _,_ ->
                askName("New collection with ${game.title}","") { typed ->
                    keep(groups.create(typed).toggle(typed,game.id)); refresh(grid.selectedItemPosition)
                }
            }
            .setOnCancelListener { refresh(grid.selectedItemPosition) }
            .show()
    }
    private fun toggleAt(position:Int) {
        val target=matches.getOrNull(position) ?: return
        toggle(target)
        if(collection==CollectionTab.FAVORITES) refresh(position) else grid.invalidateViews()
    }
    override fun dispatchKeyEvent(event:KeyEvent):Boolean {
        val key=event.keyCode
        if(key==KeyEvent.KEYCODE_BUTTON_B) {
            if(event.action==KeyEvent.ACTION_UP) dismiss()
            return true
        }
        if(key==KeyEvent.KEYCODE_BUTTON_Y && grid.hasFocus()) {
            if(event.action==KeyEvent.ACTION_DOWN && event.repeatCount==0) toggleAt(grid.selectedItemPosition)
            return true
        }
        if(key==KeyEvent.KEYCODE_BUTTON_X && grid.hasFocus()) {
            if(event.action==KeyEvent.ACTION_DOWN && event.repeatCount==0)
                matches.getOrNull(grid.selectedItemPosition)?.let { gameCollections(it) }
            return true
        }
        if(key==KeyEvent.KEYCODE_BUTTON_A) {
            if(event.action==KeyEvent.ACTION_UP) {
                if(grid.hasFocus()) matches.getOrNull(grid.selectedItemPosition)?.let { dismiss(); select(it) }
                else currentFocus?.performClick()
            }
            return true
        }
        return super.dispatchKeyEvent(event)
    }

    private inner class Tile:View(owner) {
        lateinit var game:Entry
        val brush=TextPaint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        override fun onMeasure(widthSpec:Int,heightSpec:Int) {
            val w=MeasureSpec.getSize(widthSpec)
            setMeasuredDimension(w, min(w,dp(165))+dp(52))
        }
        override fun onDraw(c:Canvas) {
            val w=width.toFloat(); val h=height.toFloat()
            val marked=game.uri.toString() in favorites
            val border=dp(2).toFloat()
            val radius=dp(11).toFloat()
            val bottom=h-dp(46)
            brush.color=if(isPressed || isSelected) accent else panelColor
            c.drawRoundRect(0f,0f,w,h,radius,radius,brush)
            brush.color=panelColor
            c.drawRoundRect(border,border,w-border,h-border,radius-border,radius-border,brush)
            val art=Pictures.get(this,game.cover ?: game.shot ?: game.label,true)
            brush.textAlign=Paint.Align.CENTER
            brush.color=paper
            val pad=dp(9).toFloat()
            if(art!=null) {
                val k=min((w-2*pad)/art.width,(bottom-pad)/art.height)
                val dx=k*art.width/2; val dy=k*art.height/2
                val mid=(bottom+pad)/2
                c.drawBitmap(art,null,RectF(w/2-dx,mid-dy,w/2+dx,mid+dy),brush)
            } else {
                brush.color=0xff2d314c.toInt()
                c.drawRoundRect(pad,pad,w-pad,bottom,8f,8f,brush)
                brush.color=accent; brush.textSize=dp(25).toFloat()
                c.drawText(game.title.take(2).uppercase(),w/2,bottom*.62f,brush)
            }
            brush.textSize=dp(13).toFloat()
            brush.color=paper
            val title=TextUtils.ellipsize(game.title,brush,w-2*pad,TextUtils.TruncateAt.END)
            c.drawText(title.toString(),w/2,h-dp(27),brush)
            brush.textSize=dp(11).toFloat(); brush.color=secondaryText
            c.drawText(game.system.uppercase(),w/2,h-dp(11),brush)
            if(marked) {
                brush.color=0xff0b0d1a.toInt()
                c.drawCircle(w-dp(20),dp(19).toFloat(),dp(13).toFloat(),brush)
                brush.color=0xffffd566.toInt(); brush.textSize=dp(16).toFloat()
                c.drawText("★",w-dp(20),dp(24).toFloat(),brush)
            }
        }
    }
}
