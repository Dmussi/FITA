package app.mussi.fita

import android.annotation.SuppressLint
import android.app.Activity
import android.content.Intent
import android.graphics.Color
import android.net.LocalSocket
import android.view.Gravity
import android.view.KeyEvent
import android.view.WindowManager
import android.webkit.CookieManager
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import android.widget.LinearLayout
import java.io.InputStream
import java.io.OutputStream
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.security.MessageDigest
import kotlin.concurrent.thread

/** Syncthing's own page, the one it shows on a computer, with all there is to set. */
class SyncPage(private val activity: Activity, private val gone: () -> Unit) : GlassDialog(activity) {
    private val gate = Gate(activity)
    private var web: WebView? = null

    init {
        val dp = { v: Int -> Glass.dp(activity, v) }
        val view = fresh(); web = view
        setContentView(LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL; setBackgroundColor(Color.rgb(24, 22, 34))
            addView(FrameLayout(activity).apply {
                setPadding(dp(14), dp(6), dp(14), dp(6))
                addView(Glass.text(activity, 15f, bold = true).apply { text = "Syncthing" }, FrameLayout.LayoutParams(-2, -2, Gravity.CENTER_VERTICAL))
                addView(Glass.text(activity, 14f).apply { text = "B   Close"; background = Glass.pill(activity, true); setPadding(dp(14), dp(6), dp(14), dp(6)); isFocusable = false; setOnClickListener { dismiss() } }, FrameLayout.LayoutParams(-2, -2, Gravity.END or Gravity.CENTER_VERTICAL))
            }, LinearLayout.LayoutParams(-1, -2))
            addView(view, LinearLayout.LayoutParams(-1, 0, 1f))
        })
        window?.apply { setLayout(-1, -1); @Suppress("DEPRECATION") setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE) }
        setOnDismissListener {
            web?.destroy(); web = null; gate.close(); CookieManager.getInstance().setCookie(gate.at, "${Gate.NAME}=; Max-Age=0")
            if (!activity.isDestroyed) gone()
        }
        CookieManager.getInstance().setCookie(gate.at, "${Gate.NAME}=${gate.word}; HttpOnly; SameSite=Strict") { view.loadUrl(gate.at) }
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun fresh() = WebView(activity).apply {
        settings.apply { javaScriptEnabled = true; domStorageEnabled = true; allowFileAccess = false; allowContentAccess = false; builtInZoomControls = true; displayZoomControls = false; useWideViewPort = true; loadWithOverviewMode = true }
        webChromeClient = android.webkit.WebChromeClient()
        webViewClient = object : WebViewClient() {
            // Only its page is shown here. Its links to syncthing.net open in the browser.
            override fun shouldOverrideUrlLoading(view: WebView, r: WebResourceRequest): Boolean {
                if (r.url.toString().startsWith(gate.at)) return false
                if (r.url.scheme == "https") runCatching { activity.startActivity(Intent(Intent.ACTION_VIEW, r.url)) }
                return true
            }
            override fun onRenderProcessGone(view: WebView, d: RenderProcessGoneDetail): Boolean { dismiss(); return true }
        }
    }

    override fun pressed(e: KeyEvent, down: Boolean, first: Boolean): Boolean = when (e.keyCode) {
        KeyEvent.KEYCODE_BUTTON_B, KeyEvent.KEYCODE_BACK -> { if (!down) dismiss(); true }
        KeyEvent.KEYCODE_BUTTON_L1, KeyEvent.KEYCODE_BUTTON_L2 -> { if (down) web?.pageUp(false); true }
        KeyEvent.KEYCODE_BUTTON_R1, KeyEvent.KEYCODE_BUTTON_R2 -> { if (down) web?.pageDown(false); true }
        KeyEvent.KEYCODE_BUTTON_A -> { web?.dispatchKeyEvent(KeyEvent(e.action, KeyEvent.KEYCODE_ENTER)); true }
        else -> false
    }

    /**
     * A web view can't use the socket FITA speaks to Syncthing over, so while the
     * page is open there is a door on this device's own address. Other apps can
     * find that address: only who brings the word FITA made for this once gets in.
     */
    private class Gate(private val activity: Activity) {
        val word = ByteArray(24).also { java.security.SecureRandom().nextBytes(it) }.joinToString("") { "%02x".format(it) }
        private val door = ServerSocket(0, 16, InetAddress.getByName("127.0.0.1"))
        val at = "http://127.0.0.1:${door.localPort}/"
        private val open = java.util.Collections.synchronizedSet(HashSet<Socket>())

        init { thread(isDaemon = true, name = "fita-sync-door") { while (true) { val s = runCatching { door.accept() }.getOrNull() ?: break; open += s; thread(isDaemon = true, name = "fita-sync-visit") { runCatching { visit(s) }; runCatching { s.close() }; open -= s } } } }
        fun close() { runCatching { door.close() }; synchronized(open) { open.toList() }.forEach { runCatching { it.close() } } }

        private fun visit(s: Socket) {
            s.soTimeout = 10_000
            val from = s.getInputStream(); val head = head(from) ?: return
            val brought = String(head, Charsets.ISO_8859_1).split("\r\n").filter { it.startsWith("cookie:", true) }.flatMap { it.substringAfter(':').split(';') }.map { it.trim() }.firstOrNull { it.startsWith("$NAME=") }?.substringAfter('=').orEmpty()
            if (!MessageDigest.isEqual(brought.toByteArray(), word.toByteArray())) { s.getOutputStream().write("HTTP/1.1 403 Forbidden\r\nContent-Length: 0\r\nConnection: close\r\n\r\n".toByteArray()); return }
            s.soTimeout = 0
            val to: LocalSocket = SyncEngine.wire(activity)
            to.use {
                to.outputStream.write(head)
                val back = thread(isDaemon = true, name = "fita-sync-back") { runCatching { pour(to.inputStream, s.getOutputStream()) }; runCatching { s.close() } }
                runCatching { pour(from, to.outputStream) }
                runCatching { to.shutdownOutput() }; runCatching { to.shutdownInput() }; back.join(2000)
            }
        }
        /** The first question up to its empty line, and what came along with it. */
        private fun head(from: InputStream): ByteArray? {
            val all = java.io.ByteArrayOutputStream(); val b = ByteArray(8192)
            while (all.size() < 65_536) { val n = from.read(b); if (n < 0) return null; all.write(b, 0, n); if ("\r\n\r\n" in all.toString("ISO-8859-1")) return all.toByteArray() }
            return null
        }
        private fun pour(a: InputStream, b: OutputStream) { val x = ByteArray(16_384); while (true) { val n = a.read(x); if (n < 0) break; b.write(x, 0, n); b.flush() } }
        companion object { const val NAME = "fita" }
    }
}
