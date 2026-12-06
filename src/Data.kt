package com.exemple.prisme

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.media.tv.TvInputManager
import androidx.core.graphics.drawable.toBitmap
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

// Un élément : application, entrée TV, ou carte spéciale du ruban
data class Item(
    val label: String,
    val key: String,          // paquet, "tvinput:<id>", "menu" ou "all"
    val icon: Bitmap,
    val accent: Int,
    val kind: Int,            // 0 = appli, 1 = entrée TV, 2 = menu, 3 = toutes les applis
    val inputId: String? = null
)

// ---------- Cartes 16:9 légères (RGB_565 = moitié moins de mémoire) ----------
object Cards {
    const val W = 256
    const val H = 144

    fun accentOf(bmp: Bitmap): Int {
        val px = Bitmap.createScaledBitmap(bmp, 1, 1, true).getPixel(0, 0)
        val hsv = FloatArray(3)
        Color.colorToHSV(px, hsv)
        if (hsv[1] < 0.15f) return Color.parseColor("#00E5FF")
        hsv[1] = maxOf(hsv[1], 0.75f)
        hsv[2] = 1f
        return Color.HSVToColor(hsv)
    }

    fun fromBanner(d: Drawable): Bitmap {
        val out = Bitmap.createBitmap(W, H, Bitmap.Config.RGB_565)
        val c = Canvas(out)
        c.drawColor(Color.parseColor("#1B1B24"))
        d.setBounds(0, 0, W, H)
        d.draw(c)
        return out
    }

    fun fromIcon(d: Drawable): Bitmap {
        val icon = d.toBitmap(96, 96)
        val hsv = FloatArray(3)
        Color.colorToHSV(accentOf(icon), hsv)
        hsv[1] = minOf(hsv[1], 0.6f)
        hsv[2] = 0.30f
        val out = Bitmap.createBitmap(W, H, Bitmap.Config.RGB_565)
        val c = Canvas(out)
        c.drawColor(Color.HSVToColor(hsv))
        c.drawBitmap(icon, (W - 96) / 2f, (H - 96) / 2f, null)
        return out
    }

    fun text(title: String, sub: String, c1: Int, c2: Int): Bitmap {
        val out = Bitmap.createBitmap(W, H, Bitmap.Config.RGB_565)
        val c = Canvas(out)
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        p.shader = LinearGradient(0f, 0f, W.toFloat(), H.toFloat(), c1, c2, Shader.TileMode.CLAMP)
        c.drawRect(0f, 0f, W.toFloat(), H.toFloat(), p)
        p.shader = null
        p.color = Color.WHITE
        p.textAlign = Paint.Align.CENTER
        p.typeface = Typeface.DEFAULT_BOLD
        p.textSize = if (title.length > 8) 30f else 40f
        c.drawText(title, W / 2f, H / 2f + 6f, p)
        p.textSize = 18f
        p.color = Color.parseColor("#9FB4D8")
        c.drawText(sub, W / 2f, H / 2f + 40f, p)
        return out
    }
}

// ---------- Chargement des applis et des entrées (à lancer hors du fil principal) ----------
object Loader {
    fun load(ctx: Context): List<Item> {
        val pm = ctx.packageManager
        val list = ArrayList<Item>()

        try {
            val tm = ctx.getSystemService(Context.TV_INPUT_SERVICE) as TvInputManager
            for (info in tm.tvInputList) {
                if (info.isPassthroughInput) {
                    val label = (info.loadCustomLabel(ctx) ?: info.loadLabel(ctx)).toString()
                    list.add(
                        Item(
                            label, "tvinput:" + info.id,
                            Cards.text(label, "ENTRÉE TV", 0xFF16213E.toInt(), 0xFF0F3460.toInt()),
                            0xFF4FC3F7.toInt(), 1, info.id
                        )
                    )
                }
            }
        } catch (e: Exception) { }

        val tv = pm.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LEANBACK_LAUNCHER), 0)
        val normal = pm.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0)
        val apps = (tv + normal)
            .filter { it.activityInfo.packageName != ctx.packageName }
            .distinctBy { it.activityInfo.packageName }
            .sortedBy { it.loadLabel(pm).toString().lowercase() }
        for (ri in apps) {
            try {
                val banner = ri.activityInfo.loadBanner(pm)
                val bmp = if (banner != null) Cards.fromBanner(banner) else Cards.fromIcon(ri.loadIcon(pm))
                list.add(Item(ri.loadLabel(pm).toString(), ri.activityInfo.packageName, bmp, Cards.accentOf(bmp), 0))
            } catch (e: Exception) { }
        }
        return list
    }
}

// ---------- Météo ----------
object Net {
    private fun text(u: String): String {
        val c = URL(u).openConnection() as HttpURLConnection
        c.connectTimeout = 10000
        c.readTimeout = 20000
        c.setRequestProperty("User-Agent", "Mozilla/5.0")
        try {
            return c.inputStream.bufferedReader().use { it.readText() }
        } finally {
            c.disconnect()
        }
    }

    fun weather(lat: Double, lon: Double): String? = try {
        val cur = JSONObject(
            text("https://api.open-meteo.com/v1/forecast?latitude=$lat&longitude=$lon&current=temperature_2m,weather_code")
        ).getJSONObject("current")
        val icon = when (cur.getInt("weather_code")) {
            0 -> "☀️"
            1, 2 -> "🌤️"
            3 -> "☁️"
            in 45..48 -> "🌫️"
            in 51..67, in 80..82 -> "🌧️"
            in 95..99 -> "⛈️"
            else -> "🌡️"
        }
        icon + " " + Math.round(cur.getDouble("temperature_2m")) + "°C"
    } catch (e: Exception) {
        null
    }
}
