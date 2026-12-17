package app.mussi.fita

import android.app.*
import android.view.*
import android.widget.*

internal class StoreDialog(private val owner:Activity,title:String,message:String,onDismiss:()->Unit={}) {
    private val dialog=Dialog(owner)
    private val root=LinearLayout(owner).apply {
        orientation=LinearLayout.VERTICAL
        setBackgroundColor(0xff0b2028.toInt())
        setPadding(28,16,28,12)
    }
    private fun line(text:String,size:Float,color:Int)=TextView(owner).apply {
        this.text=text
        textSize=size
        setTextColor(color)
        setPadding(12,6,12,6)
    }
    private val info=line(message,14f,0xfff6f5e9.toInt())
    private val error=line("",14f,0xffffa69c.toInt())
    private val rows=LinearLayout(owner).apply { orientation=LinearLayout.VERTICAL }
    private val actions=LinearLayout(owner)
    private val header=LinearLayout(owner)
    private var cycle:((Int)->Unit)?=null
    private var busy=false
    init {
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE)
        header.gravity=Gravity.CENTER_VERTICAL
        header.addView(line(title,19f,0xff65ffb9.toInt()),LinearLayout.LayoutParams(0,-2,1f))
        root.addView(header)
        val scroll=ScrollView(owner)
        scroll.addView(rows)
        rows.addView(info)
        root.addView(error)
        root.addView(scroll,LinearLayout.LayoutParams(-1,0,1f))
        root.addView(HorizontalScrollView(owner).apply { addView(actions) })
        dialog.setContentView(root)
        dialog.setOnDismissListener { if(!owner.isDestroyed && !owner.isFinishing) onDismiss() }
        dialog.setOnKeyListener { _,code,e ->
            when(code) {
                KeyEvent.KEYCODE_BUTTON_B -> { if(e.action==1) dismiss(); true }
                KeyEvent.KEYCODE_BUTTON_L1,KeyEvent.KEYCODE_BUTTON_R1 -> {
                    if(e.action==1 && !busy) cycle?.invoke(if(code==KeyEvent.KEYCODE_BUTTON_L1) -1 else 1)
                    true
                }
                KeyEvent.KEYCODE_BUTTON_A -> {
                    if(e.action==1 && !busy) dialog.currentFocus?.performClick()
                    true
                }
                else -> false
            }
        }
    }
    private fun button(text:String,action:()->Unit)=Button(owner).apply {
        this.text=text
        isAllCaps=false
        gravity=Gravity.START or Gravity.CENTER_VERTICAL
        setOnClickListener { if(!busy) action() }
    }
    fun addRow(text:String,action:()->Unit):TextView=button(text,action).also { rows.addView(it,-1,-2) }
    fun addButton(text:String,action:()->Unit) { actions.addView(button(text,action)) }
    fun addInput(title:String,hint:String)=EditText(owner).apply {
        this.hint="$title   $hint"
        setSingleLine()
        rows.addView(this)
    }
    fun setTabs(names:List<String>,at:Int,select:(Int)->Unit) {
        cycle={ select(Math.floorMod(at+it,names.size)) }
        header.addView(button("L / R    "+names[at]+"  ▾") {
            AlertDialog.Builder(owner).setTitle("Categories").setItems(names.toTypedArray()) { _,i -> select(i) }.show()
        })
    }
    fun setMessage(value:String) { info.text=value }
    fun setError(value:String) { error.text=value }
    fun setBusy(value:Boolean) { busy=value }
    fun isShowing()=dialog.isShowing
    fun hasWindowFocus()=dialog.window?.decorView?.hasWindowFocus()==true
    fun focusFirst() { rows.post { rows.getChildAt(1)?.requestFocus() } }
    fun dismiss()=dialog.dismiss()
    fun show() {
        if(owner.isDestroyed || owner.isFinishing) return
        dialog.show()
        dialog.window?.setLayout((owner.resources.displayMetrics.widthPixels*.88f).toInt(),-1)
    }
}
