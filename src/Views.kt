package com.exemple.prisme

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.view.View
import android.view.ViewGroup
import androidx.recyclerview.widget.RecyclerView

// ---------- Carte du ruban : dessinée à la main, très légère ----------
class TileView(ctx: Context, private val unit: Float) : View(ctx) {
    private var bmp: Bitmap? = null
    private var shader: BitmapShader? = null
    var onFocusGain: (() -> Unit)? = null

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val border = Paint(Paint.ANTI_ALIAS_FLAG)
    private val rect = RectF()

    init {
        isFocusable = true
        isClickable = true
        border.style = Paint.Style.STROKE
        border.color = Color.WHITE
    }

    fun setBitmap(b: Bitmap) {
        bmp = b
        shader = BitmapShader(b, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
        updateShader()
        invalidate()
    }

    private fun updateShader() {
        val b = bmp ?: return
        val sh = shader ?: return
        if (width == 0 || height == 0) return
        val m = Matrix()
        m.setScale(width / b.width.toFloat(), height / b.height.toFloat())
        sh.setLocalMatrix(m)
        paint.shader = sh
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        updateShader()
    }

    override fun onDraw(canvas: Canvas) {
        if (bmp == null) return
        val r = 18f * unit
        rect.set(0f, 0f, width.toFloat(), height.toFloat())
        canvas.drawRoundRect(rect, r, r, paint)
        if (isFocused) {
            val sw = 4f * unit
            border.strokeWidth = sw
            rect.inset(sw / 2f, sw / 2f)
            canvas.drawRoundRect(rect, r, r, border)
        }
    }

    override fun onFocusChanged(gainFocus: Boolean, direction: Int, previouslyFocusedRect: Rect?) {
        super.onFocusChanged(gainFocus, direction, previouslyFocusedRect)
        val s = if (gainFocus) 1.2f else 1f
        animate().scaleX(s).scaleY(s).translationZ(if (gainFocus) 20f else 0f).setDuration(130).start()
        if (gainFocus) onFocusGain?.invoke()
        invalidate()
    }
}

class TileAdapter(
    private val unit: Float,
    private val onClick: (Item) -> Unit,
    private val onFocused: (Item, Int) -> Unit
) : RecyclerView.Adapter<TileAdapter.VH>() {

    var items: List<Item> = emptyList()

    class VH(val tile: TileView) : RecyclerView.ViewHolder(tile)

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
        val t = TileView(parent.context, unit)
        val lp = RecyclerView.LayoutParams((220 * unit).toInt(), (124 * unit).toInt())
        val m = (16 * unit).toInt()
        val v = (34 * unit).toInt()
        lp.setMargins(m, v, m, v)
        t.layoutParams = lp
        return VH(t)
    }

    override fun onBindViewHolder(h: VH, position: Int) {
        val e = items[position]
        h.tile.setBitmap(e.icon)
        h.tile.setOnClickListener { onClick(e) }
        h.tile.onFocusGain = { onFocused(e, position) }
    }

    override fun getItemCount(): Int = items.size
}

// ---------- Ligne de la liste complète ----------
class RowView(ctx: Context, private val unit: Float) : View(ctx) {
    var item: Item? = null
    var fav = false
    var onFocusGain: (() -> Unit)? = null

    private val bg = Paint(Paint.ANTI_ALIAS_FLAG)
    private val txt = Paint(Paint.ANTI_ALIAS_FLAG)
    private val star = Paint(Paint.ANTI_ALIAS_FLAG)
    private val iconPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val rect = RectF()
    private val iconRect = RectF()

    init {
        isFocusable = true
        isClickable = true
        txt.color = Color.WHITE
        star.color = Color.parseColor("#FFC400")
        star.textAlign = Paint.Align.RIGHT
    }

    override fun onDraw(c: Canvas) {
        val e = item ?: return
        val r = 14f * unit
        rect.set(0f, 0f, width.toFloat(), height.toFloat())
        bg.color = if (isFocused) ((e.accent and 0x00FFFFFF) or 0x66000000) else 0x14FFFFFF
        c.drawRoundRect(rect, r, r, bg)

        val pad = 12f * unit
        val iw = 96f * unit
        val ih = 54f * unit
        iconRect.set(pad, (height - ih) / 2f, pad + iw, (height + ih) / 2f)
        c.drawBitmap(e.icon, null, iconRect, iconPaint)

        txt.textSize = 22f * unit
        txt.isFakeBoldText = isFocused
        val x = pad + iw + 18f * unit
        val baseline = height / 2f - (txt.ascent() + txt.descent()) / 2f
        val maxW = width - x - 60f * unit
        var s = e.label
        if (txt.measureText(s) > maxW) {
            while (s.length > 1 && txt.measureText("$s…") > maxW) s = s.dropLast(1)
            s += "…"
        }
        c.drawText(s, x, baseline, txt)

        if (fav) {
            star.textSize = 26f * unit
            c.drawText("★", width - 20f * unit, baseline, star)
        }
    }

    override fun onFocusChanged(gainFocus: Boolean, direction: Int, previouslyFocusedRect: Rect?) {
        super.onFocusChanged(gainFocus, direction, previouslyFocusedRect)
        animate().translationX(if (gainFocus) 12f * unit else 0f).setDuration(120).start()
        if (gainFocus) onFocusGain?.invoke()
        invalidate()
    }
}

class RowAdapter(
    private val unit: Float,
    private val onClick: (Item) -> Unit,
    private val onFocused: (Item, Int) -> Unit,
    private val isFav: (Item) -> Boolean
) : RecyclerView.Adapter<RowAdapter.VH>() {

    var items: List<Item> = emptyList()

    class VH(val row: RowView) : RecyclerView.ViewHolder(row)

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
        val r = RowView(parent.context, unit)
        val lp = RecyclerView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, (72 * unit).toInt())
        lp.setMargins(0, (4 * unit).toInt(), 0, (4 * unit).toInt())
        r.layoutParams = lp
        return VH(r)
    }

    override fun onBindViewHolder(h: VH, position: Int) {
        val e = items[position]
        h.row.item = e
        h.row.fav = isFav(e)
        h.row.setOnClickListener { onClick(e) }
        h.row.onFocusGain = { onFocused(e, position) }
        h.row.invalidate()
    }

    override fun getItemCount(): Int = items.size
}
