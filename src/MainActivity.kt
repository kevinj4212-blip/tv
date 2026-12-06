package com.exemple.prisme

import android.Manifest
import android.animation.ArgbEvaluator
import android.animation.ValueAnimator
import android.app.Activity
import android.app.Dialog
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.media.AudioManager
import android.media.tv.TvContract
import android.net.wifi.WifiManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.util.TypedValue
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextClock
import android.widget.TextView
import android.widget.Toast
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import java.util.concurrent.Executors

class MainActivity : Activity() {
    private var unit = 1f
    private var screenH = 0f
    private val io = Executors.newFixedThreadPool(2)
    private val handler = Handler(Looper.getMainLooper())
    private lateinit var prefs: SharedPreferences

    // fond : dégradé qui suit l'appli sélectionnée
    private val bgDrawable = GradientDrawable(GradientDrawable.Orientation.TL_BR, intArrayOf(0xFF301A5C.toInt(), 0xFF0A0A14.toInt()))
    private val argb = ArgbEvaluator()
    private var curTop = 0xFF301A5C.toInt()
    private var curBot = 0xFF0A0A14.toInt()
    private var colorAnim: ValueAnimator? = null

    private lateinit var ribbonGroup: FrameLayout
    private lateinit var rv: RecyclerView
    private lateinit var tileAdapter: TileAdapter
    private lateinit var titleTv: TextView
    private lateinit var subTv: TextView
    private lateinit var weatherTv: TextView
    private lateinit var wifiTv: TextView

    private lateinit var listOverlay: FrameLayout
    private lateinit var listRv: RecyclerView
    private lateinit var rowAdapter: RowAdapter
    private lateinit var prevImg: ImageView
    private lateinit var prevName: TextView

    private var all: List<Item> = emptyList()
    private val favs = HashSet<String>()
    private var ribbon: List<Item> = emptyList()
    private var page = 0            // 0 = ruban, 1 = liste complète
    private var ribbonPos = 1
    private var listPos = 0
    private var weatherText = ""

    private val menuItem by lazy {
        Item("Menu", "menu", Cards.text("MENU", "Réglages rapides", 0xFF2A1F4D.toInt(), 0xFF5B2A86.toInt()), 0xFFB388FF.toInt(), 2)
    }
    private val moreItem by lazy {
        Item("Toutes les applis", "all", Cards.text("TOUTES", "les applis", 0xFF1F3A4D.toInt(), 0xFF2A6B86.toInt()), 0xFF4FC3F7.toInt(), 3)
    }

    private fun u(v: Float): Int = (v * unit).toInt()

    private fun label(text: String, sizeU: Float, color: Int, bold: Boolean = false): TextView {
        val t = TextView(this)
        t.text = text
        t.setTextSize(TypedValue.COMPLEX_UNIT_PX, sizeU * unit)
        t.setTextColor(color)
        if (bold) t.typeface = Typeface.DEFAULT_BOLD
        t.setShadowLayer(8f, 0f, 2f, Color.BLACK)
        return t
    }

    private fun clock(format: String, sizeU: Float, bold: Boolean): TextClock {
        val c = TextClock(this)
        c.format24Hour = format
        c.format12Hour = format
        c.setTextSize(TypedValue.COMPLEX_UNIT_PX, sizeU * unit)
        c.setTextColor(Color.WHITE)
        if (bold) c.typeface = Typeface.DEFAULT_BOLD
        c.setShadowLayer(8f, 0f, 2f, Color.BLACK)
        return c
    }

    // ---------- fond dégradé ----------
    private fun tint(accent: Int) {
        val hsv = FloatArray(3)
        Color.colorToHSV(accent, hsv)
        val top = Color.HSVToColor(floatArrayOf(hsv[0], minOf(hsv[1], 0.85f), 0.55f))
        val bot = Color.HSVToColor(floatArrayOf((hsv[0] + 20f) % 360f, minOf(hsv[1], 0.7f), 0.10f))
        colorAnim?.cancel()
        val fromTop = curTop
        val fromBot = curBot
        val a = ValueAnimator.ofFloat(0f, 1f)
        a.duration = 450
        a.addUpdateListener { v ->
            val f = v.animatedFraction
            curTop = argb.evaluate(f, fromTop, top) as Int
            curBot = argb.evaluate(f, fromBot, bot) as Int
            bgDrawable.colors = intArrayOf(curTop, curBot)
        }
        a.start()
        colorAnim = a
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val dm = resources.displayMetrics
        unit = minOf(dm.widthPixels, dm.heightPixels) / 720f
        screenH = dm.heightPixels.toFloat()
        prefs = getSharedPreferences("prisme", Context.MODE_PRIVATE)
        window.decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_FULLSCREEN or
            View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY or
            View.SYSTEM_UI_FLAG_LAYOUT_STABLE

        val root = FrameLayout(this)
        root.clipChildren = false

        val bgView = View(this)
        bgView.background = bgDrawable
        root.addView(bgView, FrameLayout.LayoutParams(-1, -1))

        // ----- page 1 : le ruban -----
        ribbonGroup = FrameLayout(this)
        ribbonGroup.clipChildren = false

        val mid = LinearLayout(this)
        mid.orientation = LinearLayout.VERTICAL
        titleTv = label("", 46f, Color.WHITE, true)
        subTv = label("", 18f, 0xCCFFFFFF.toInt())
        mid.addView(titleTv)
        mid.addView(subTv)
        val lpMid = FrameLayout.LayoutParams(-2, -2, Gravity.START or Gravity.CENTER_VERTICAL)
        lpMid.leftMargin = u(60f)
        lpMid.topMargin = u(30f)
        ribbonGroup.addView(mid, lpMid)

        tileAdapter = TileAdapter(unit, { open(it) }, { item, pos ->
            ribbonPos = pos
            titleTv.text = item.label
            subTv.text = when (item.kind) {
                0 -> "Application"
                1 -> "Entrée TV"
                2 -> "Réglages rapides"
                else -> "Bas : liste complète"
            }
            tint(item.accent)
        })
        rv = RecyclerView(this)
        rv.layoutManager = LinearLayoutManager(this, LinearLayoutManager.HORIZONTAL, false)
        rv.clipChildren = false
        rv.clipToPadding = false
        rv.setPadding(u(60f), 0, u(60f), 0)
        rv.itemAnimator = null
        rv.isFocusable = false
        rv.adapter = tileAdapter
        val lpRv = FrameLayout.LayoutParams(-1, u(200f), Gravity.BOTTOM)
        lpRv.bottomMargin = u(30f)
        ribbonGroup.addView(rv, lpRv)
        root.addView(ribbonGroup, FrameLayout.LayoutParams(-1, -1))

        // ----- page 2 : la liste complète (cachée au départ) -----
        buildListOverlay(root)

        // ----- infos toujours visibles -----
        val left = LinearLayout(this)
        left.orientation = LinearLayout.VERTICAL
        left.addView(clock("HH:mm", 56f, true))
        left.addView(clock("EEEE d MMMM", 20f, false))
        val lpLeft = FrameLayout.LayoutParams(-2, -2, Gravity.TOP or Gravity.START)
        lpLeft.leftMargin = u(60f)
        lpLeft.topMargin = u(34f)
        root.addView(left, lpLeft)

        val right = LinearLayout(this)
        right.orientation = LinearLayout.VERTICAL
        right.gravity = Gravity.END
        weatherTv = label("", 24f, Color.WHITE)
        wifiTv = label("", 16f, 0xCCFFFFFF.toInt())
        right.addView(weatherTv)
        right.addView(wifiTv)
        val lpRight = FrameLayout.LayoutParams(-2, -2, Gravity.TOP or Gravity.END)
        lpRight.rightMargin = u(60f)
        lpRight.topMargin = u(40f)
        root.addView(right, lpRight)

        setContentView(root)
        tint(0xFFB388FF.toInt())

        if (checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION), 1)
        }
        loadAll()
    }

    private fun buildListOverlay(root: FrameLayout) {
        listOverlay = FrameLayout(this)
        listOverlay.visibility = View.GONE

        val head = LinearLayout(this)
        head.orientation = LinearLayout.VERTICAL
        head.addView(label("Toutes les applis", 30f, Color.WHITE, true))
        head.addView(label("OK : ouvrir   •   MENU : favori ★   •   Haut : retour", 15f, 0xCCFFFFFF.toInt()))
        val lpHead = FrameLayout.LayoutParams(-2, -2, Gravity.TOP or Gravity.START)
        lpHead.leftMargin = u(60f)
        lpHead.topMargin = u(130f)
        listOverlay.addView(head, lpHead)

        rowAdapter = RowAdapter(
            unit,
            { open(it) },
            { item, pos ->
                listPos = pos
                prevImg.setImageBitmap(item.icon)
                prevName.text = item.label
                tint(item.accent)
            },
            { favs.contains(it.key) }
        )
        listRv = RecyclerView(this)
        listRv.layoutManager = LinearLayoutManager(this)
        listRv.itemAnimator = null
        listRv.clipToPadding = false
        listRv.setPadding(0, 0, 0, u(20f))
        listRv.adapter = rowAdapter
        val lpList = FrameLayout.LayoutParams(u(600f), -1, Gravity.START)
        lpList.leftMargin = u(60f)
        lpList.topMargin = u(200f)
        lpList.bottomMargin = u(30f)
        listOverlay.addView(listRv, lpList)

        prevImg = ImageView(this)
        prevImg.scaleType = ImageView.ScaleType.CENTER_CROP
        prevName = label("", 28f, Color.WHITE, true)
        prevName.gravity = Gravity.CENTER
        val pv = LinearLayout(this)
        pv.orientation = LinearLayout.VERTICAL
        pv.gravity = Gravity.CENTER_HORIZONTAL
        pv.addView(prevImg, LinearLayout.LayoutParams(u(400f), u(225f)))
        val lpName = LinearLayout.LayoutParams(-2, -2)
        lpName.topMargin = u(16f)
        pv.addView(prevName, lpName)
        val lpPv = FrameLayout.LayoutParams(-2, -2, Gravity.END or Gravity.CENTER_VERTICAL)
        lpPv.rightMargin = u(90f)
        lpPv.topMargin = u(60f)
        listOverlay.addView(pv, lpPv)

        root.addView(listOverlay, FrameLayout.LayoutParams(-1, -1))
    }

    // ---------- données ----------
    private fun loadAll() {
        io.execute {
            val items = Loader.load(this)
            runOnUiThread {
                all = items
                loadFavs()
                rowAdapter.items = all
                rowAdapter.notifyDataSetChanged()
                rebuildRibbon()
                ribbonPos = if (ribbon.size > 2) 1 else 0
                rv.scrollToPosition(ribbonPos)
                rv.post { rv.findViewHolderForAdapterPosition(ribbonPos)?.itemView?.requestFocus() }
            }
        }
    }

    private fun loadFavs() {
        favs.clear()
        val saved = prefs.getStringSet("fav", null)
        if (saved != null) {
            favs.addAll(saved)
            return
        }
        val known = setOf(
            "com.google.android.youtube.tv", "com.netflix.ninja", "com.amazon.amazonvideo.livingroom",
            "com.android.chrome", "org.videolan.vlc", "com.spotify.tv.android", "com.disney.disneyplus"
        )
        favs.addAll(all.filter { it.kind == 1 || it.key in known }.take(8).map { it.key })
        if (favs.size < 4) {
            favs.addAll(all.filter { it.kind == 0 && it.key !in favs }.take(6 - favs.size).map { it.key })
        }
        saveFavs()
    }

    private fun saveFavs() {
        prefs.edit().putStringSet("fav", HashSet(favs)).apply()
    }

    private fun rebuildRibbon() {
        ribbon = listOf(menuItem) + all.filter { it.key in favs } + moreItem
        tileAdapter.items = ribbon
        tileAdapter.notifyDataSetChanged()
    }

    private fun toggleFav(e: Item) {
        if (e.kind != 0 && e.kind != 1) return
        if (!favs.add(e.key)) favs.remove(e.key)
        saveFavs()
        rebuildRibbon()
        rowAdapter.notifyItemChanged(listPos)
        Toast.makeText(this, if (e.key in favs) "Ajouté aux favoris" else "Retiré des favoris", Toast.LENGTH_SHORT).show()
    }

    // ---------- pages ----------
    private fun openList() {
        if (page == 1 || all.isEmpty()) return
        page = 1
        val cur = ribbon.getOrNull(ribbonPos)
        listPos = if (cur != null) all.indexOfFirst { it.key == cur.key }.coerceAtLeast(0) else 0
        rv.descendantFocusability = ViewGroup.FOCUS_BLOCK_DESCENDANTS
        listOverlay.visibility = View.VISIBLE
        listOverlay.translationY = screenH * 0.25f
        listOverlay.alpha = 0f
        listOverlay.animate().translationY(0f).alpha(1f).setDuration(220).start()
        ribbonGroup.animate().alpha(0f).setDuration(160).start()
        listRv.scrollToPosition(listPos)
        listRv.post {
            listRv.post { listRv.findViewHolderForAdapterPosition(listPos)?.itemView?.requestFocus() }
        }
    }

    private fun closeList() {
        if (page == 0) return
        page = 0
        listOverlay.animate().translationY(screenH * 0.25f).alpha(0f).setDuration(180)
            .withEndAction { listOverlay.visibility = View.GONE }.start()
        ribbonGroup.animate().alpha(1f).setDuration(160).start()
        rv.descendantFocusability = ViewGroup.FOCUS_AFTER_DESCENDANTS
        ribbonPos = ribbonPos.coerceIn(0, maxOf(0, ribbon.size - 1))
        rv.scrollToPosition(ribbonPos)
        rv.post { rv.post { rv.findViewHolderForAdapterPosition(ribbonPos)?.itemView?.requestFocus() } }
    }

    // ---------- lancement ----------
    private fun open(e: Item) {
        when (e.kind) {
            2 -> showMenu()
            3 -> openList()
            1 -> try {
                startActivity(Intent(Intent.ACTION_VIEW, TvContract.buildChannelUriForPassthroughInput(e.inputId!!)))
            } catch (ex: Exception) {
                Toast.makeText(this, "Entrée indisponible : utilise la touche Source", Toast.LENGTH_LONG).show()
            }
            else -> {
                val i = packageManager.getLeanbackLaunchIntentForPackage(e.key)
                    ?: packageManager.getLaunchIntentForPackage(e.key)
                if (i != null) startActivity(i)
            }
        }
    }

    // ---------- menu rapide ----------
    private fun showMenu() {
        val d = Dialog(this, android.R.style.Theme_Translucent_NoTitleBar)
        val panel = LinearLayout(this)
        panel.orientation = LinearLayout.VERTICAL
        panel.setPadding(u(28f), u(24f), u(28f), u(24f))
        val bgPanel = GradientDrawable()
        bgPanel.setColor(0xF0101018.toInt())
        bgPanel.cornerRadius = 24f * unit
        bgPanel.setStroke(u(2f), 0xFF7C4DFF.toInt())
        panel.background = bgPanel
        panel.addView(label("⚡ Menu rapide", 26f, Color.WHITE, true))

        val audio = getSystemService(Context.AUDIO_SERVICE) as AudioManager

        fun btn(text: String, close: Boolean, action: () -> Unit): TextView {
            val b = TextView(this)
            b.text = text
            b.setTextSize(TypedValue.COMPLEX_UNIT_PX, 17f * unit)
            b.setTextColor(Color.WHITE)
            b.gravity = Gravity.CENTER
            b.isFocusable = true
            b.isClickable = true
            val bg = GradientDrawable()
            bg.setColor(0x33FFFFFF)
            bg.cornerRadius = 16f * unit
            b.background = bg
            b.setOnFocusChangeListener { v, f ->
                bg.setColor(if (f) 0xFF7C4DFF.toInt() else 0x33FFFFFF)
                val s = if (f) 1.06f else 1f
                v.animate().scaleX(s).scaleY(s).setDuration(100).start()
            }
            b.setOnClickListener {
                if (close) d.dismiss()
                action()
            }
            return b
        }

        fun row(vararg bs: TextView): LinearLayout {
            val r = LinearLayout(this)
            r.orientation = LinearLayout.HORIZONTAL
            for (b in bs) {
                val lp = LinearLayout.LayoutParams(0, u(72f), 1f)
                lp.setMargins(u(6f), u(6f), u(6f), u(6f))
                r.addView(b, lp)
            }
            return r
        }

        val first = btn("🔉  Volume −", false) {
            audio.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_LOWER, AudioManager.FLAG_SHOW_UI)
        }
        panel.addView(
            row(
                first,
                btn("🔊  Volume +", false) {
                    audio.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_RAISE, AudioManager.FLAG_SHOW_UI)
                },
                btn("🔇  Muet", false) {
                    audio.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_TOGGLE_MUTE, AudioManager.FLAG_SHOW_UI)
                }
            )
        )
        panel.addView(
            row(
                btn("📶  Wi-Fi", true) { startActivity(Intent(Settings.ACTION_WIFI_SETTINGS)) },
                btn("🛠  Paramètres", true) { startActivity(Intent(Settings.ACTION_SETTINGS)) },
                btn("🔄  Actualiser", true) { loadAll() }
            )
        )
        panel.addView(row(btn("✕  Fermer", true) { }))
        d.setContentView(panel, ViewGroup.LayoutParams(u(780f), ViewGroup.LayoutParams.WRAP_CONTENT))
        d.show()
        first.requestFocus()
    }

    // ---------- météo et Wi-Fi ----------
    private val infoTick = object : Runnable {
        override fun run() {
            io.execute {
                val w = Net.weather(5.30, -3.95)
                if (w != null) weatherText = w
                runOnUiThread { weatherTv.text = weatherText }
            }
            wifiTv.text = wifiName()
            handler.postDelayed(this, 10 * 60_000L)
        }
    }

    @Suppress("DEPRECATION")
    private fun wifiName(): String = try {
        val wm = applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager
        val ssid = wm.connectionInfo?.ssid?.trim('"') ?: ""
        if (ssid.isNotBlank() && ssid != "<unknown ssid>") "Wi-Fi : $ssid" else "Wi-Fi"
    } catch (e: Exception) {
        "Wi-Fi"
    }

    // ---------- touches de la télécommande ----------
    override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean {
        when (keyCode) {
            KeyEvent.KEYCODE_DPAD_DOWN -> if (page == 0) {
                openList()
                return true
            }
            KeyEvent.KEYCODE_DPAD_UP -> if (page == 1 && listPos == 0) {
                closeList()
                return true
            }
            KeyEvent.KEYCODE_BACK -> {
                if (page == 1) closeList()
                return true
            }
            KeyEvent.KEYCODE_MENU -> {
                if (page == 0) showMenu() else all.getOrNull(listPos)?.let { toggleFav(it) }
                return true
            }
        }
        return super.onKeyDown(keyCode, event)
    }

    override fun onResume() {
        super.onResume()
        handler.removeCallbacks(infoTick)
        handler.post(infoTick)
        if (all.isEmpty()) loadAll()
    }

    override fun onPause() {
        super.onPause()
        handler.removeCallbacks(infoTick)
    }
}
