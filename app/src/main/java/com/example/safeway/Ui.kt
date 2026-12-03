package com.example.safeway

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.widget.TextView
import androidx.core.content.ContextCompat

object Ui {

    // ---- Palet ----
    val INK = Color.parseColor("#0F172A")        // teks dan tombol utama
    val SLATE = Color.parseColor("#64748B")      // teks sekunder
    val LINE = Color.parseColor("#E5E7EB")       // garis tipis
    val CHIP = Color.parseColor("#F1F3F5")       // latar chip dan tombol sekunder
    val SELECTED = Color.parseColor("#F8FAFC")   // kartu rute terpilih
    val WHITE = Color.WHITE
    val BRAND = Color.parseColor("#0F766E")      // aksen AI
    val BRAND_SOFT = Color.parseColor("#EEF6F4")
    val SAFE = Color.parseColor("#1E9E6A")
    val WARN = Color.parseColor("#D99A00")
    val DANGER = Color.parseColor("#D14343")

    // ---- Font: taruh file di app/src/main/assets/fonts/ ----
    private const val FONT_REGULAR = "PlusJakartaSans-Regular.ttf"
    private const val FONT_SEMI = "PlusJakartaSans-SemiBold.ttf"
    private const val FONT_BOLD = "PlusJakartaSans-Bold.ttf"

    private var density = 1f
    private var tfReg: Typeface = Typeface.DEFAULT
    private var tfSemi: Typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
    private var tfBold: Typeface = Typeface.DEFAULT_BOLD

    fun init(ctx: Context) {
        density = ctx.resources.displayMetrics.density
        load(ctx, FONT_REGULAR)?.let { tfReg = it }
        load(ctx, FONT_SEMI)?.let { tfSemi = it }
        load(ctx, FONT_BOLD)?.let { tfBold = it }
    }

    private fun load(ctx: Context, name: String): Typeface? = try {
        Typeface.createFromAsset(ctx.assets, "fonts/$name")
    } catch (e: Exception) {
        null // font belum dipasang, pakai font bawaan
    }

    fun reg(tv: TextView) { tv.typeface = tfReg }
    fun semi(tv: TextView) { tv.typeface = tfSemi }
    fun bold(tv: TextView) { tv.typeface = tfBold }

    fun dp(v: Int): Int = (v * density + 0.5f).toInt()

    // ---- Bentuk ----
    fun round(color: Int, radiusDp: Int, strokeColor: Int = 0, strokeDp: Int = 0): GradientDrawable {
        val g = GradientDrawable()
        g.setColor(color)
        g.cornerRadius = dp(radiusDp).toFloat()
        if (strokeDp > 0) g.setStroke(dp(strokeDp), strokeColor)
        return g
    }

    fun topRound(color: Int, radiusDp: Int): GradientDrawable {
        val g = GradientDrawable()
        g.setColor(color)
        val r = dp(radiusDp).toFloat()
        g.cornerRadii = floatArrayOf(r, r, r, r, 0f, 0f, 0f, 0f)
        return g
    }

    fun oval(color: Int): GradientDrawable {
        val g = GradientDrawable()
        g.shape = GradientDrawable.OVAL
        g.setColor(color)
        return g
    }

    fun ripple(content: Drawable, color: Int = Color.parseColor("#1F000000")): Drawable =
        RippleDrawable(ColorStateList.valueOf(color), content, null)

    // ---- Ikon ----
    fun icon(ctx: Context, resId: Int, color: Int): Drawable {
        val d = ContextCompat.getDrawable(ctx, resId)!!.mutate()
        d.setTint(color)
        return d
    }

    fun startIcon(tv: TextView, d: Drawable, sizeDp: Int, padDp: Int = 8) {
        val s = dp(sizeDp)
        d.setBounds(0, 0, s, s)
        tv.setCompoundDrawablesRelative(d, null, null, null)
        tv.compoundDrawablePadding = dp(padDp)
    }

    // ---- Marker ----
    fun markerDot(color: Int, sizeDp: Int, ringDp: Int = 3): Drawable {
        val g = GradientDrawable()
        g.shape = GradientDrawable.OVAL
        g.setColor(color)
        g.setStroke(dp(ringDp), Color.WHITE)
        g.setSize(dp(sizeDp), dp(sizeDp))
        return g
    }

    fun locationBitmap(sizeDp: Int): Bitmap {
        val s = dp(sizeDp)
        val bmp = Bitmap.createBitmap(s, s, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        val cx = s / 2f
        p.color = Color.parseColor("#332563EB")
        c.drawCircle(cx, cx, cx, p)
        p.color = Color.WHITE
        c.drawCircle(cx, cx, cx * 0.55f, p)
        p.color = Color.parseColor("#2563EB")
        c.drawCircle(cx, cx, cx * 0.42f, p)
        return bmp
    }
}