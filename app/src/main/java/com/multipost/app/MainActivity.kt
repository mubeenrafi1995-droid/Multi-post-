package com.multipost.app

import android.annotation.SuppressLint
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.res.Resources
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.media.ExifInterface
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.os.Handler
import android.os.SystemClock
import android.os.Looper
import android.provider.MediaStore
import android.text.InputType
import android.util.Base64
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.webkit.JavascriptInterface
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.CheckBox
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Spinner
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import kotlin.math.max

private val BG = Color.parseColor("#0A1628")
private val CARD = Color.parseColor("#13294B")
private val ACCENT = Color.parseColor("#2F80ED")
private val SUB = Color.parseColor("#8FA3C7")
private val GREEN = Color.parseColor("#3DDC84")
private const val MATCH = ViewGroup.LayoutParams.MATCH_PARENT
private const val WRAP = ViewGroup.LayoutParams.WRAP_CONTENT
private const val MAX_TABS = 15
private const val MAX_PARALLEL = 5
private const val TAB_TIMEOUT_MS = 360000L
private const val FB_HOME = "https://www.facebook.com/"
private const val DESKTOP_UA =
    "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0.0.0 Safari/537.36"

// Only one tab runs Next+Publish at a time (same as the extension)
object PublishLock {
    private var owner = -1
    private var since = 0L
    private var lastEnd = 0L

    @Synchronized
    fun reset() { owner = -1; since = 0L; lastEnd = 0L }

    @Synchronized
    fun tryLock(tab: Int): Boolean {
        val now = System.currentTimeMillis()
        if (owner == tab) return true
        if (owner != -1 && now - since < 150000L) return false
        if (now - lastEnd < 1200L + (Math.random() * 1300).toLong()) return false
        owner = tab
        since = now
        return true
    }

    @Synchronized
    fun unlock(tab: Int) {
        if (owner == tab) {
            owner = -1
            lastEnd = System.currentTimeMillis()
        }
    }
}

// ---------- Post data (per account) ----------
object PostStore {
    private fun p(c: Context, id: String) = c.getSharedPreferences("post_" + id, Context.MODE_PRIVATE)
    fun imgDir(c: Context, id: String): File {
        val d = File(c.filesDir, "post_imgs_" + id)
        if (!d.exists()) d.mkdirs()
        return d
    }

    fun imageFiles(c: Context, id: String): List<File> =
        (imgDir(c, id).listFiles() ?: emptyArray()).sortedBy { it.name }

    fun parallel(c: Context, id: String): Int = p(c, id).getInt("parallel", 2).coerceIn(1, MAX_PARALLEL)

    fun tabs(c: Context, id: String): Int = p(c, id).getInt("tabs", 1).coerceIn(1, MAX_TABS)

    fun json(c: Context, id: String): String {
        val s = p(c, id)
        return JSONObject()
            .put("description", s.getString("description", ""))
            .put("locations", JSONArray((s.getString("locations", "") ?: "").split("\n").map { it.trim() }.filter { it.isNotEmpty() }))
            .put("autoPublish", s.getBoolean("autoPublish", true))
            .put("photosPerPost", s.getInt("ppp", 1))
            .toString()
    }

    fun saveImages(c: Context, id: String, uris: List<Uri>): Int {
        val dir = imgDir(c, id)
        dir.listFiles()?.forEach { it.delete() }
        var n = 0
        for (u in uris) {
            try {
                val bytes = c.contentResolver.openInputStream(u)!!.use { it.readBytes() }
                val o = BitmapFactory.Options()
                o.inJustDecodeBounds = true
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size, o)
                var s = 1
                while (o.outWidth / s > 2000 || o.outHeight / s > 2000) s *= 2
                val o2 = BitmapFactory.Options()
                o2.inSampleSize = s
                var bmp = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, o2) ?: continue
                val orient = ExifInterface(ByteArrayInputStream(bytes))
                    .getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)
                val m = Matrix()
                when (orient) {
                    ExifInterface.ORIENTATION_ROTATE_90 -> m.postRotate(90f)
                    ExifInterface.ORIENTATION_ROTATE_180 -> m.postRotate(180f)
                    ExifInterface.ORIENTATION_ROTATE_270 -> m.postRotate(270f)
                }
                val sc = 1280f / max(bmp.width, bmp.height)
                if (sc < 1f) m.postScale(sc, sc)
                bmp = Bitmap.createBitmap(bmp, 0, 0, bmp.width, bmp.height, m, true)
                File(dir, "img%02d.jpg".format(n)).outputStream().use {
                    bmp.compress(Bitmap.CompressFormat.JPEG, 85, it)
                }
                n++
            } catch (e: Exception) {
            }
        }
        return n
    }

    fun save(c: Context, id: String, desc: String, total: Int, parallel: Int, ppp: Int,
             locs: String, autoPub: Boolean) {
        p(c, id).edit()
            .putString("description", desc)
            .putInt("tabs", total.coerceIn(1, MAX_TABS))
            .putInt("parallel", parallel.coerceIn(1, MAX_PARALLEL))
            .putInt("ppp", ppp.coerceIn(1, 10))
            .putString("locations", locs)
            .putBoolean("autoPublish", autoPub).apply()
    }

    fun getInt(c: Context, id: String, k: String, def: Int): Int = p(c, id).getInt(k, def)

    fun clear(c: Context, id: String) {
        p(c, id).edit().clear().apply()
        imgDir(c, id).listFiles()?.forEach { it.delete() }
    }

    fun get(c: Context, id: String, k: String, def: String = ""): String = p(c, id).getString(k, def) ?: def
    fun getB(c: Context, id: String, k: String, def: Boolean = false): Boolean = p(c, id).getBoolean(k, def)
    fun getTabsRaw(c: Context, id: String): Int = p(c, id).getInt("tabs", 1)
}

class MainActivity : AppCompatActivity() {
    private val tabs = LinkedHashMap<String, MutableList<WebView>>()
    private val pos = HashMap<String, Int>()
    private val tabIdx = HashMap<WebView, Int>()
    private val handler = Handler(Looper.getMainLooper())
    private lateinit var home: LinearLayout
    private lateinit var list: LinearLayout
    private lateinit var browser: LinearLayout
    private lateinit var webHolder: FrameLayout
    private lateinit var titleView: TextView
    private lateinit var statusView: TextView
    private var current: String? = null
    private var curLabel = ""
    private var fileCallback: ValueCallback<Array<Uri>>? = null
    private var doneCount = 0
    private var totalCount = 0
    private var publishedCount = 0
    private var formAcc = ""
    private var runToken = 0
    private lateinit var statusRow: LinearLayout
    private lateinit var closeTabsBtn: TextView
    private lateinit var stopBtn: TextView
    private var nextIdx = 0
    private var running = 0
    private var runAcc = ""
    private var runParallel = 2
    private var runTokenVal = 0
    private val activeTabs = HashSet<Int>()
    private var runKey = ""
    private val tabWebs = java.util.concurrent.ConcurrentHashMap<Int, WebView>()
    private val armedTabs: MutableSet<Int> = java.util.concurrent.ConcurrentHashMap.newKeySet()
    private var thumbStrip: LinearLayout? = null
    private var photosBtn: Button? = null

    private val picker = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { r ->
        val data = r.data
        var uris: Array<Uri>? = null
        if (r.resultCode == RESULT_OK && data != null) {
            val clip = data.clipData
            if (clip != null) {
                uris = Array(clip.itemCount) { i -> clip.getItemAt(i).uri }
            } else if (data.data != null) {
                uris = arrayOf(data.data!!)
            }
        }
        fileCallback?.onReceiveValue(uris)
        fileCallback = null
    }

    private val photoPicker = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { r ->
        val data = r.data
        if (r.resultCode == RESULT_OK && data != null) {
            val uris = ArrayList<Uri>()
            val clip = data.clipData
            if (clip != null) {
                for (i in 0 until clip.itemCount) uris.add(clip.getItemAt(i).uri)
            } else if (data.data != null) {
                uris.add(data.data!!)
            }
            Toast.makeText(this, "Saving photos...", Toast.LENGTH_SHORT).show()
            Thread {
                val acc = formAcc
                val n = PostStore.saveImages(this, acc, uris)
                runOnUiThread {
                    Toast.makeText(this, "$n photo(s) saved", Toast.LENGTH_SHORT).show()
                    refreshPhotos()
                }
            }.start()
        }
    }

    private fun dp(v: Int): Int = (v * Resources.getSystem().displayMetrics.density).toInt()

    private fun rounded(color: Int, r: Int): GradientDrawable {
        val g = GradientDrawable()
        g.setColor(color)
        g.cornerRadius = dp(r).toFloat()
        return g
    }

    private fun styledButton(label: String, color: Int, onClick: () -> Unit): Button {
        val b = Button(this)
        b.text = label
        b.isAllCaps = false
        b.textSize = 16f
        b.setTextColor(Color.WHITE)
        b.background = rounded(color, 14)
        b.setOnClickListener { onClick() }
        return b
    }

    private fun iconButton(symbol: String, onClick: () -> Unit): TextView {
        val t = TextView(this)
        t.text = symbol
        t.textSize = 18f
        t.setTextColor(Color.WHITE)
        t.gravity = Gravity.CENTER
        t.setPadding(dp(9), dp(8), dp(9), dp(8))
        t.setOnClickListener { onClick() }
        return t
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = BG
        window.navigationBarColor = BG
        val root = FrameLayout(this)
        root.setBackgroundColor(BG)
        home = buildHome()
        browser = buildBrowser()
        browser.visibility = View.GONE
        root.addView(home, FrameLayout.LayoutParams(MATCH, MATCH))
        root.addView(browser, FrameLayout.LayoutParams(MATCH, MATCH))
        setContentView(root)
        render()
    }

    private fun buildHome(): LinearLayout {
        val box = LinearLayout(this)
        box.orientation = LinearLayout.VERTICAL
        box.setPadding(dp(20), dp(24), dp(20), dp(20))

        val title = TextView(this)
        title.text = "MultiPost"
        title.textSize = 30f
        title.setTextColor(Color.WHITE)
        title.typeface = Typeface.DEFAULT_BOLD

        val sub = TextView(this)
        sub.text = "Tap an account to open it. Long press to delete."
        sub.textSize = 13f
        sub.setTextColor(SUB)
        sub.setPadding(0, dp(4), 0, dp(20))

        val add = styledButton("+  Add account", ACCENT) { askName() }
        list = LinearLayout(this)
        list.orientation = LinearLayout.VERTICAL
        val scroll = ScrollView(this)
        scroll.addView(list)

        val dev = TextView(this)
        dev.text = "Developed by Mubeen Rafi\nContact: +923113308830"
        dev.setOnClickListener {
            try {
                startActivity(Intent(Intent.ACTION_DIAL, Uri.parse("tel:+923113308830")))
            } catch (e: Exception) {
            }
        }
        dev.textSize = 13f
        dev.setTextColor(ACCENT)
        dev.setPadding(0, dp(2), 0, 0)

        box.addView(title)
        box.addView(dev)
        box.addView(sub)
        val lp = LinearLayout.LayoutParams(MATCH, dp(52))
        lp.setMargins(0, 0, 0, dp(20))
        box.addView(add, lp)
        box.addView(scroll)
        return box
    }

    private fun buildBrowser(): LinearLayout {
        val box = LinearLayout(this)
        box.orientation = LinearLayout.VERTICAL

        val bar = LinearLayout(this)
        bar.orientation = LinearLayout.VERTICAL
        bar.setBackgroundColor(CARD)
        bar.setPadding(dp(14), dp(6), dp(6), dp(2))

        titleView = TextView(this)
        titleView.textSize = 16f
        titleView.setTextColor(Color.WHITE)
        titleView.typeface = Typeface.DEFAULT_BOLD
        titleView.maxLines = 1
        bar.addView(titleView, LinearLayout.LayoutParams(MATCH, WRAP))

        val icons = LinearLayout(this)
        icons.orientation = LinearLayout.HORIZONTAL
        fun addIcon(t: TextView) {
            icons.addView(t, LinearLayout.LayoutParams(0, WRAP, 1f))
        }
        addIcon(iconButton("‹") { stepTab(-1) })
        addIcon(iconButton("›") { stepTab(1) })
        addIcon(iconButton("✍") { openPostForm() })
        addIcon(iconButton("▶") { beginRun() })
        addIcon(iconButton("⟳") { activeWeb()?.reload() })
        addIcon(iconButton("—") { showHome() })
        addIcon(iconButton("✕") { current?.let { closeSession(it) } })
        bar.addView(icons, LinearLayout.LayoutParams(MATCH, WRAP))

        statusView = TextView(this)
        statusView.textSize = 12f
        statusView.setTextColor(GREEN)
        statusView.setPadding(dp(16), dp(2), dp(8), dp(6))

        closeTabsBtn = TextView(this)
        closeTabsBtn.text = "✕ Close post tabs"
        closeTabsBtn.textSize = 12f
        closeTabsBtn.setTextColor(Color.WHITE)
        closeTabsBtn.background = rounded(Color.parseColor("#C0392B"), 10)
        closeTabsBtn.setPadding(dp(10), dp(6), dp(10), dp(6))
        closeTabsBtn.visibility = View.GONE
        closeTabsBtn.setOnClickListener { confirmClosePostTabs() }

        stopBtn = TextView(this)
        stopBtn.text = "■ Stop"
        stopBtn.textSize = 12f
        stopBtn.setTextColor(Color.WHITE)
        stopBtn.background = rounded(Color.parseColor("#E67E22"), 10)
        stopBtn.setPadding(dp(10), dp(6), dp(10), dp(6))
        stopBtn.visibility = View.GONE
        stopBtn.setOnClickListener { stopAutomation() }

        statusRow = LinearLayout(this)
        statusRow.orientation = LinearLayout.HORIZONTAL
        statusRow.gravity = Gravity.CENTER_VERTICAL
        statusRow.setBackgroundColor(CARD)
        statusRow.setPadding(0, 0, dp(10), dp(4))
        statusRow.visibility = View.GONE
        statusRow.addView(statusView, LinearLayout.LayoutParams(0, WRAP, 1f))
        val stopLp = LinearLayout.LayoutParams(WRAP, WRAP)
        stopLp.setMargins(0, 0, dp(8), 0)
        statusRow.addView(stopBtn, stopLp)
        statusRow.addView(closeTabsBtn, LinearLayout.LayoutParams(WRAP, WRAP))

        webHolder = FrameLayout(this)
        box.addView(bar, LinearLayout.LayoutParams(MATCH, WRAP))
        box.addView(statusRow, LinearLayout.LayoutParams(MATCH, WRAP))
        box.addView(webHolder, LinearLayout.LayoutParams(MATCH, 0, 1f))
        return box
    }

    private fun load(): MutableList<String> {
        val s = getSharedPreferences("accounts", Context.MODE_PRIVATE)
            .getString("list", "") ?: ""
        return if (s.isEmpty()) mutableListOf() else s.split("|").toMutableList()
    }

    private fun save(l: List<String>) {
        getSharedPreferences("accounts", Context.MODE_PRIVATE)
            .edit().putString("list", l.joinToString("|")).apply()
    }

    private fun askName() {
        val input = EditText(this)
        input.hint = "Account name"
        AlertDialog.Builder(this)
            .setTitle("New account")
            .setView(input)
            .setPositiveButton("Add") { _, _ ->
                val label = input.text.toString().replace("|", "").replace(";", "").trim()
                if (label.isNotEmpty()) {
                    val l = load()
                    l.add("acc" + System.currentTimeMillis() + ";" + label)
                    save(l)
                    render()
                }
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun render() {
        list.removeAllViews()
        val accounts = load()
        if (accounts.isEmpty()) {
            val empty = TextView(this)
            empty.text = "No accounts yet. Tap '+ Add account' above."
            empty.setTextColor(SUB)
            empty.textSize = 15f
            list.addView(empty)
        }
        for (entry in accounts) {
            val parts = entry.split(";")
            val id = parts[0]
            val label = parts.getOrElse(1) { "Account" }
            val isOpen = tabs.containsKey(id)

            val row = LinearLayout(this)
            row.orientation = LinearLayout.HORIZONTAL
            row.gravity = Gravity.CENTER_VERTICAL
            row.background = rounded(CARD, 16)
            row.setPadding(dp(18), dp(14), dp(6), dp(14))
            val rlp = LinearLayout.LayoutParams(MATCH, WRAP)
            rlp.setMargins(0, 0, 0, dp(12))
            row.layoutParams = rlp
            row.setOnClickListener { openAccount(id, label) }
            row.setOnLongClickListener {
                confirmDelete(entry, id, label)
                true
            }

            val name = TextView(this)
            name.text = label
            name.textSize = 18f
            name.setTextColor(Color.WHITE)
            row.addView(name, LinearLayout.LayoutParams(0, WRAP, 1f))

            val status = TextView(this)
            val n = tabs[id]?.size ?: 0
            status.text = if (isOpen) "● Open ($n)" else "Closed"
            status.textSize = 13f
            status.setTextColor(if (isOpen) GREEN else SUB)
            status.setPadding(dp(8), 0, dp(8), 0)
            row.addView(status)

            if (isOpen) row.addView(iconButton("✕") { closeSession(id) })
            list.addView(row)
        }
    }

    private fun confirmDelete(entry: String, id: String, label: String) {
        AlertDialog.Builder(this)
            .setTitle("Delete $label?")
            .setPositiveButton("Delete") { _, _ ->
                closeSession(id)
                PostStore.clear(this, id)
                val l = load()
                l.remove(entry)
                save(l)
                render()
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    // ---------- Tabs ----------
    private fun activeWeb(): WebView? {
        val id = current ?: return null
        return tabs[id]?.getOrNull(pos[id] ?: 0)
    }

    private fun openAccount(id: String, label: String) {
        var l = tabs[id]
        if (l == null) {
            val w = createWebView(id, "https://www.facebook.com", -1) ?: return
            l = mutableListOf(w)
            tabs[id] = l
            pos[id] = 0
        }
        current = id
        curLabel = label
        webHolder.removeAllViews()
        for (w in l) webHolder.addView(w, FrameLayout.LayoutParams(MATCH, MATCH))
        home.visibility = View.GONE
        browser.visibility = View.VISIBLE
        showTab(id, pos[id] ?: 0)
    }

    private fun showTab(id: String, p: Int) {
        val l = tabs[id] ?: return
        val i = p.coerceIn(0, l.size - 1)
        pos[id] = i
        l[i].bringToFront()
        titleView.text = curLabel + "  " + (i + 1) + "/" + l.size
    }

    private fun stepTab(d: Int) {
        val id = current ?: return
        val l = tabs[id] ?: return
        showTab(id, ((pos[id] ?: 0) + d + l.size) % l.size)
    }

    private fun showHome() {
        webHolder.removeAllViews()
        current = null
        browser.visibility = View.GONE
        home.visibility = View.VISIBLE
        render()
    }

    private fun closeSession(id: String) {
        runToken++
        stopBtn.visibility = View.GONE
        closeTabsBtn.visibility = View.GONE
        status("")
        val l = tabs.remove(id)
        pos.remove(id)
        if (l != null) {
            for (w in l) {
                tabIdx.remove(w)
                (w.parent as? ViewGroup)?.removeView(w)
                w.stopLoading()
                w.destroy()
            }
        }
        if (current == id) showHome() else render()
    }

    // ---------- Phase 1 ----------
    private fun status(msg: String) {
        statusView.text = msg
        statusRow.visibility = if (msg.isEmpty()) View.GONE else View.VISIBLE
    }

    inner class Bridge(private val accId: String) {
        @JavascriptInterface
        fun getData(): String = PostStore.json(this@MainActivity, accId)

        @JavascriptInterface
        fun imageCount(): Int = PostStore.imageFiles(this@MainActivity, accId).size

        @JavascriptInterface
        fun getImage(i: Int): String {
            val f = PostStore.imageFiles(this@MainActivity, accId)
            if (f.isEmpty()) return ""
            return Base64.encodeToString(f[i % f.size].readBytes(), Base64.NO_WRAP)
        }

        @JavascriptInterface
        fun progress(tab: Int, msg: String) {
            runOnUiThread { status("Tab " + (tab + 1) + ": " + msg + "  (" + doneCount + "/" + totalCount + " done)") }
        }

        // Real (trusted) touch tap on a point inside the tab's page. x,y are CSS px, iw = visual viewport width in CSS px
        @JavascriptInterface
        fun tap(tab: Int, x: Float, y: Float, iw: Float): Boolean {
            val w = tabWebs[tab] ?: return false
            if (iw <= 0f) return false
            runOnUiThread {
                val sc = w.width.toFloat() / iw
                val px = x * sc
                val py = y * sc
                val t = SystemClock.uptimeMillis()
                val down = MotionEvent.obtain(t, t, MotionEvent.ACTION_DOWN, px, py, 0)
                w.dispatchTouchEvent(down)
                down.recycle()
                handler.postDelayed({
                    val t2 = SystemClock.uptimeMillis()
                    val up = MotionEvent.obtain(t2 - 60, t2, MotionEvent.ACTION_UP, px, py, 0)
                    w.dispatchTouchEvent(up)
                    up.recycle()
                }, 60)
            }
            return true
        }

        // Next file chooser opened by this post tab is answered automatically with its photos
        @JavascriptInterface
        fun armChooser(tab: Int) {
            armedTabs.add(tab)
        }

        @JavascriptInterface
        fun disarmChooser(tab: Int) {
            armedTabs.remove(tab)
        }

        @JavascriptInterface
        fun tryLock(tab: Int): Boolean = PublishLock.tryLock(tab)

        @JavascriptInterface
        fun unlock(tab: Int) {
            PublishLock.unlock(tab)
        }

        @JavascriptInterface
        fun done(tab: Int, ok: Boolean) {
            runOnUiThread { finishTab(tab, ok, "") }
        }

        @JavascriptInterface
        fun fail(tab: Int, msg: String) {
            runOnUiThread { finishTab(tab, false, " - " + msg.take(120)) }
        }
    }

    private fun confirmClosePostTabs() {
        AlertDialog.Builder(this)
            .setTitle("Close post tabs?")
            .setMessage("Only the main tab (1) will stay. All other post tabs will be closed.")
            .setPositiveButton("Close tabs") { _, _ -> closePostTabs() }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun removePostTabs(id: String) {
        val l = tabs[id] ?: return
        while (l.size > 1) {
            val w = l.removeAt(l.size - 1)
            tabIdx.remove(w)
            (w.parent as? ViewGroup)?.removeView(w)
            w.stopLoading()
            w.destroy()
        }
    }

    private fun stopAutomation() {
        val id = current ?: return
        runToken++
        PublishLock.reset()
        activeTabs.clear()
        running = 0
        for (w in tabs[id] ?: mutableListOf<WebView>()) {
            if (tabIdx.containsKey(w)) {
                w.evaluateJavascript("window.__lfyStop=true;window.__lfyLoc=null;", null)
            }
        }
        stopBtn.visibility = View.GONE
        closeTabsBtn.visibility = View.VISIBLE
        window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        status("Stopped. Edit your post data with ✍, then press ▶ to run again.")
    }

    private fun closePostTabs() {
        val id = current ?: return
        if (tabs[id] == null) return
        runToken++
        activeTabs.clear()
        tabWebs.clear()
        running = 0
        removePostTabs(id)
        showTab(id, 0)
        closeTabsBtn.visibility = View.GONE
        stopBtn.visibility = View.GONE
        status("")
        window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        Toast.makeText(this, "Post tabs closed", Toast.LENGTH_SHORT).show()
    }

    private fun postFilesFor(k: Int): List<File> {
        val all = PostStore.imageFiles(this, runKey)
        if (all.isEmpty()) return emptyList()
        val m = PostStore.getInt(this, runKey, "ppp", 1).coerceIn(1, 10)
        return List(m) { j -> all[(k * m + j) % all.size] }.distinct()
    }


    private fun beginRun() {
        val id = current ?: return
        if (tabs[id] == null) return
        val key = id
        val n = PostStore.tabs(this, key)
        if (PostStore.get(this, key, "description").isEmpty() &&
            PostStore.imageFiles(this, key).isEmpty()) {
            Toast.makeText(this, "Please fill in your post data first using the ✍ button", Toast.LENGTH_LONG).show()
            return
        }
        runTokenVal = ++runToken
        armedTabs.clear()
        removePostTabs(id)
        tabWebs.clear()
        activeTabs.clear()
        closeTabsBtn.visibility = View.GONE
        stopBtn.visibility = View.VISIBLE
        doneCount = 0
        publishedCount = 0
        nextIdx = 0
        running = 0
        PublishLock.reset()
        totalCount = n
        runAcc = id
        runKey = key
        runParallel = PostStore.parallel(this, key).coerceAtMost(n)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        status("Starting: " + n + " post(s), " + runParallel + " tab(s) at a time...")
        launchMore()
    }

    // Opens new listing tabs only while fewer than "runParallel" are active
    private fun launchMore() {
        val id = runAcc
        val l = tabs[id] ?: return
        val token = runTokenVal
        if (token != runToken) return
        var delay = 0L
        while (running < runParallel && nextIdx < totalCount) {
            val k = nextIdx++
            running++
            activeTabs.add(k)
            handler.postDelayed({ openPostTab(id, token, l, k) }, delay)
            delay += 1000L + (Math.random() * 1500).toLong()
        }
    }

    private fun openPostTab(id: String, token: Int, l: MutableList<WebView>, k: Int) {
        if (tabs[id] !== l || token != runToken) return
        val w = createWebView(id, FB_HOME, k, runKey)
        if (w == null) {
            finishTab(k, false, "")
            return
        }
        l.add(w)
        tabWebs[k] = w
        w.onResume()
        w.resumeTimers()
        if (current == id) {
            webHolder.addView(w, FrameLayout.LayoutParams(MATCH, MATCH))
            if (k == 0) showTab(id, l.size - 1) else titleView.text = curLabel + "  " + ((pos[id] ?: 0) + 1) + "/" + l.size
        }
        // Watchdog: a tab that never finishes is stopped so the next one can start
        handler.postDelayed({
            if (token == runToken && activeTabs.contains(k)) {
                w.evaluateJavascript("window.__lfyStop=true;window.__lfyLoc=null;", null)
                finishTab(k, false, " (timed out)")
            }
        }, TAB_TIMEOUT_MS)
    }

    private fun finishTab(k: Int, ok: Boolean, note: String) {
        if (!activeTabs.remove(k)) return
        running--
        doneCount++
        if (ok) publishedCount++
        PublishLock.unlock(k)
        status("Tab " + (k + 1) + (if (ok) " posted" else " failed" + note) +
            "  (" + doneCount + "/" + totalCount + ", posted " + publishedCount + ")")
        val w = tabWebs[k]
        if (ok && w != null) {
            // free memory of finished tabs; failed tabs stay open so you can see what happened
            handler.postDelayed({
                try { w.loadUrl("about:blank") } catch (e: Exception) { }
            }, 6000)
        }
        if (doneCount >= totalCount) {
            closeTabsBtn.visibility = View.VISIBLE
            stopBtn.visibility = View.GONE
            window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            Toast.makeText(this, "Complete! Posted: " + publishedCount + "/" + totalCount, Toast.LENGTH_LONG).show()
        } else {
            handler.postDelayed({ launchMore() }, 1500L + (Math.random() * 1500).toLong())
        }
    }

    inner class Saver {
        @JavascriptInterface
        fun onImage(src: String) {
            runOnUiThread {
                AlertDialog.Builder(this@MainActivity)
                    .setTitle("Save image")
                    .setMessage("Save this image to your gallery?")
                    .setPositiveButton("Save") { _, _ -> saveImage(src) }
                    .setNegativeButton("Cancel", null)
                    .show()
            }
        }
    }

    private fun toast(msg: String) {
        runOnUiThread { Toast.makeText(this, msg, Toast.LENGTH_LONG).show() }
    }

    private fun saveImage(src: String) {
        Thread {
            try {
                val bytes: ByteArray
                var mime = "image/jpeg"
                if (src.startsWith("data:")) {
                    val comma = src.indexOf(',')
                    val meta = src.substring(5, comma)
                    mime = meta.substringBefore(';').ifEmpty { "image/jpeg" }
                    val body = src.substring(comma + 1)
                    bytes = if (meta.contains("base64")) Base64.decode(body, Base64.DEFAULT)
                    else Uri.decode(body).toByteArray()
                } else if (src.startsWith("http")) {
                    val conn = URL(src).openConnection() as HttpURLConnection
                    conn.connectTimeout = 20000
                    conn.readTimeout = 20000
                    conn.setRequestProperty("User-Agent", DESKTOP_UA)
                    conn.setRequestProperty("Referer", "https://www.facebook.com/")
                    bytes = conn.inputStream.use { it.readBytes() }
                    val ct = conn.contentType
                    if (ct != null && ct.startsWith("image/")) mime = ct.substringBefore(';')
                } else {
                    toast("This image cannot be saved")
                    return@Thread
                }
                val ext = when (mime) {
                    "image/png" -> "png"
                    "image/webp" -> "webp"
                    "image/gif" -> "gif"
                    else -> "jpg"
                }
                val name = "MPOST_" + System.currentTimeMillis() + "." + ext
                if (Build.VERSION.SDK_INT >= 29) {
                    val cv = ContentValues()
                    cv.put(MediaStore.Images.Media.DISPLAY_NAME, name)
                    cv.put(MediaStore.Images.Media.MIME_TYPE, mime)
                    cv.put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/MultiPost")
                    val uri = contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, cv)!!
                    contentResolver.openOutputStream(uri)!!.use { it.write(bytes) }
                    toast("Image saved to gallery (Pictures/MultiPost)")
                } else {
                    val dir = getExternalFilesDir(Environment.DIRECTORY_PICTURES)
                    val f = File(dir, name)
                    f.writeBytes(bytes)
                    toast("Image saved: " + f.absolutePath)
                }
            } catch (e: Exception) {
                toast("Could not save the image")
            }
        }.start()
    }

    private fun inject(view: WebView?, url: String?) {
        view?.evaluateJavascript(CommonScripts.LONGPRESS, null)
        val w = view ?: return
        val i = tabIdx[w] ?: return
        val u = url ?: ""
        if (u.contains("facebook.com")) {
            w.evaluateJavascript("window.__LFY_TAB=" + i + ";" + PostScript.JS, null)
        }
    }

    private fun field(box: LinearLayout, hint: String, text: String, multi: Boolean = false, number: Boolean = false): EditText {
        val lab = TextView(this)
        lab.text = hint
        lab.textSize = 12f
        lab.setTextColor(Color.LTGRAY)
        lab.setPadding(0, dp(12), 0, 0)
        box.addView(lab)
        val e = EditText(this)
        e.hint = hint
        e.setText(text)
        if (number) e.inputType = InputType.TYPE_CLASS_NUMBER
        if (multi) {
            e.inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE
            e.minLines = 3
        }
        box.addView(e)
        return e
    }

    private fun refreshPhotos() {
        val files = PostStore.imageFiles(this, formAcc)
        photosBtn?.text = "Choose photos (" + files.size + " saved)"
        val strip = thumbStrip ?: return
        strip.removeAllViews()
        for (f in files) {
            val o = BitmapFactory.Options()
            o.inSampleSize = 8
            val bmp = BitmapFactory.decodeFile(f.absolutePath, o) ?: continue
            val iv = ImageView(this)
            iv.setImageBitmap(bmp)
            iv.scaleType = ImageView.ScaleType.CENTER_CROP
            val lp = LinearLayout.LayoutParams(dp(72), dp(72))
            lp.setMargins(0, 0, dp(8), 0)
            strip.addView(iv, lp)
        }
    }

    private fun openPostForm() {
        val id = current ?: return
        formAcc = id
        val box = LinearLayout(this)
        box.orientation = LinearLayout.VERTICAL
        box.setPadding(dp(20), dp(8), dp(20), dp(8))
        val desc = field(box, "Caption (put --- on its own line to separate different captions)", PostStore.get(this, formAcc, "description"), multi = true)
        val locs = field(box, "Locations (one per line, e.g. London, UK)", PostStore.get(this, formAcc, "locations"), multi = true)
        val totalEt = field(box, "Total posts (1-15)", PostStore.getTabsRaw(this, formAcc).toString(), number = true)
        val parEt = field(box, "Tabs running at the same time (1-5, recommended 2-3)", PostStore.parallel(this, formAcc).toString(), number = true)
        val pppEt = field(box, "Photos per post (1-10)", PostStore.getInt(this, formAcc, "ppp", 1).toString(), number = true)
        val autoPub = CheckBox(this)
        autoPub.text = "Auto Post (press Post at the end)"
        autoPub.isChecked = PostStore.getB(this, formAcc, "autoPublish", true)
        box.addView(autoPub)

        val photos = Button(this)
        photos.isAllCaps = false
        photos.text = "Choose photos (" + PostStore.imageFiles(this, formAcc).size + " saved)"
        photos.setOnClickListener {
            val it2 = Intent(Intent.ACTION_OPEN_DOCUMENT)
            it2.addCategory(Intent.CATEGORY_OPENABLE)
            it2.type = "image/*"
            it2.putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true)
            photoPicker.launch(it2)
        }
        box.addView(photos)
        photosBtn = photos
        val strip = LinearLayout(this)
        strip.orientation = LinearLayout.HORIZONTAL
        strip.setPadding(0, dp(8), 0, dp(8))
        val hs = HorizontalScrollView(this)
        hs.addView(strip)
        box.addView(hs)
        thumbStrip = strip
        refreshPhotos()

        val scroll = ScrollView(this)
        scroll.addView(box)
        val key = formAcc
        AlertDialog.Builder(this)
            .setTitle("Post data: " + curLabel)
            .setView(scroll)
            .setPositiveButton("Save") { _, _ ->
                PostStore.save(
                    this, key, desc.text.toString().trim(),
                    totalEt.text.toString().toIntOrNull() ?: 1,
                    parEt.text.toString().toIntOrNull() ?: 2,
                    pppEt.text.toString().toIntOrNull() ?: 1,
                    locs.text.toString().trim(), autoPub.isChecked
                )
                Toast.makeText(this, "Saved", Toast.LENGTH_SHORT).show()
            }
            .setNegativeButton("Cancel", null)
            .setOnDismissListener {
                thumbStrip = null
                photosBtn = null
            }
            .show()
    }

    // ---------- WebView ----------
    @SuppressLint("SetJavaScriptEnabled")
    private fun createWebView(id: String, url: String, listing: Int, key: String = id): WebView? {
        if (!WebViewFeature.isFeatureSupported(WebViewFeature.MULTI_PROFILE)) {
            Toast.makeText(this, "Please update Android System WebView", Toast.LENGTH_LONG).show()
            return null
        }
        val web = WebView(this)
        WebViewCompat.setProfile(web, id)

        val s = web.settings
        s.javaScriptEnabled = true
        s.domStorageEnabled = true
        s.useWideViewPort = true
        s.loadWithOverviewMode = true
        s.setSupportZoom(true)
        s.builtInZoomControls = true
        s.displayZoomControls = false
        s.allowFileAccess = false
        s.userAgentString = DESKTOP_UA

        web.addJavascriptInterface(Saver(), "MfbSaver")
        if (listing >= 0) {
            tabIdx[web] = listing
            web.addJavascriptInterface(Bridge(key), "ListifyBridge")
        }

        web.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                val u = request?.url ?: return false
                val scheme = u.scheme ?: ""
                if (scheme != "http" && scheme != "https") return true
                val host = u.host ?: ""
                if (host == "play.google.com" || host == "market.android.com") return true
                return false
            }

            override fun onPageFinished(view: WebView?, url: String?) {
                inject(view, url)
            }

            override fun doUpdateVisitedHistory(view: WebView?, url: String?, isReload: Boolean) {
                inject(view, url)
            }
        }

        web.webChromeClient = object : WebChromeClient() {
            override fun onShowFileChooser(
                webView: WebView?,
                filePathCallback: ValueCallback<Array<Uri>>?,
                fileChooserParams: WebChromeClient.FileChooserParams?
            ): Boolean {
                val wv = webView
                if (wv != null && filePathCallback != null) {
                    val k = tabIdx[wv]
                    if (k != null && armedTabs.remove(k)) {
                        val files = postFilesFor(k)
                        if (files.isNotEmpty()) {
                            filePathCallback.onReceiveValue(Array(files.size) { i -> Uri.fromFile(files[i]) })
                            return true
                        }
                    }
                }
                fileCallback?.onReceiveValue(null)
                fileCallback = filePathCallback
                val intent = Intent(Intent.ACTION_GET_CONTENT)
                intent.addCategory(Intent.CATEGORY_OPENABLE)
                intent.type = "*/*"
                intent.putExtra(Intent.EXTRA_MIME_TYPES, arrayOf("image/*", "video/*"))
                intent.putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true)
                return try {
                    picker.launch(intent)
                    true
                } catch (e: Exception) {
                    filePathCallback?.onReceiveValue(null)
                    fileCallback = null
                    false
                }
            }
        }

        web.loadUrl(url)
        return web
    }

    override fun onBackPressed() {
        val id = current
        if (id != null) {
            val w = activeWeb()
            if (w != null && w.canGoBack()) w.goBack() else showHome()
        } else {
            moveTaskToBack(true)
        }
    }

    override fun onDestroy() {
        for (l in tabs.values) for (w in l) w.destroy()
        tabs.clear()
        super.onDestroy()
    }
}
