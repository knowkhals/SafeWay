package com.example.safeway

import android.content.Context
import android.graphics.*
import android.graphics.drawable.Drawable
import android.os.SystemClock
import android.view.View
import android.view.ViewGroup
import android.view.animation.OvershootInterpolator
import android.widget.TextView
import androidx.core.content.res.ResourcesCompat
import kotlin.math.sin

// Gambar di kanvas 100x100 (ilustrasi dan avatar)
private class Pen(val c: Canvas) {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private fun col(s: String) = p.apply { color = Color.parseColor(s); style = Paint.Style.FILL }
    fun dot(x: Float, y: Float, r: Float, s: String) = c.drawCircle(x, y, r, col(s))
    fun oval(l: Float, t: Float, r: Float, b: Float, s: String) = c.drawOval(RectF(l, t, r, b), col(s))
    fun box(l: Float, t: Float, r: Float, b: Float, s: String, rad: Float = 3f) = c.drawRoundRect(RectF(l, t, r, b), rad, rad, col(s))
    fun line(a: Float, b: Float, d: Float, e: Float, w: Float, s: String) =
        c.drawLine(a, b, d, e, col(s).apply { strokeWidth = w; strokeCap = Paint.Cap.ROUND })
    fun tri(x: Float, y: Float, w: Float, h: Float, s: String) =
        c.drawPath(Path().apply { moveTo(x, y - h); lineTo(x + w, y); lineTo(x - w, y); close() }, col(s))
}

class WelcomeArt(ctx: Context) : View(ctx) {
    override fun onDraw(canvas: Canvas) {
        val s = minOf(width, height) / 100f
        canvas.translate((width - 100 * s) / 2, height - 100 * s)
        canvas.scale(s, s)
        Pen(canvas).apply {
            dot(78f, 18f, 9f, "#FFE8A3")
            for ((x, y) in listOf(16f to 22f, 58f to 8f)) { box(x, y, x + 20, y + 6, "#FFFFFF"); dot(x + 9, y, 5f, "#FFFFFF") }
            oval(-8f, 62f, 70f, 120f, "#74A65B"); oval(34f, 54f, 112f, 125f, "#4F8A47")
            tri(12f, 76f, 8f, 28f, "#1F5238"); tri(24f, 80f, 6f, 20f, "#2D6A4F"); tri(90f, 74f, 8f, 26f, "#1F5238")
            oval(-10f, 82f, 110f, 125f, "#2F6B3F")
            // pin tujuan
            dot(72f, 42f, 7f, "#E76F51"); line(72f, 46f, 72f, 54f, 3f, "#E76F51"); dot(72f, 42f, 3f, "#FFFFFF")
            // mahasiswa berjalan
            line(46f, 70f, 40f, 88f, 5f, "#1B2F4B"); line(50f, 70f, 58f, 87f, 5f, "#1B2F4B")
            box(33f, 48f, 44f, 66f, "#E9A23B", 5f); box(40f, 45f, 55f, 72f, "#FFFDF5", 6f)
            line(52f, 52f, 62f, 60f, 4f, "#F2B999"); box(60f, 54f, 66f, 63f, "#14261C", 1f)
            dot(48f, 37f, 8f, "#F2B999"); oval(39f, 27f, 56f, 38f, "#3B2418"); dot(41f, 38f, 4f, "#3B2418")
        }
    }
}

class AvatarDrawable(private val male: Boolean) : Drawable() {
    override fun draw(canvas: Canvas) {
        canvas.save()
        canvas.translate(bounds.left.toFloat(), bounds.top.toFloat())
        canvas.scale(bounds.width() / 100f, bounds.height() / 100f)
        canvas.clipPath(Path().apply { addCircle(50f, 50f, 50f, Path.Direction.CW) })
        Pen(canvas).apply {
            // SafeWay green theme profile avatar (emerald & soft sage)
            dot(50f, 50f, 50f, if (male) "#D8F3DC" else "#B7E4C7")
            if (!male) {
                // Siluet rambut/kerudung perempuan bernuansa hijau emerald & sage
                oval(20f, 18f, 80f, 75f, "#1B4332")
                oval(25f, 22f, 75f, 70f, "#2D6A4F")
            } else {
                oval(26f, 18f, 74f, 44f, "#14261C")
            }
            oval(18f, 68f, 82f, 130f, if (male) "#2D6A4F" else "#1B4332")
            dot(50f, 46f, 21f, "#F2B999")
            if (male) {
                oval(28f, 20f, 72f, 38f, "#14261C")
            }
            dot(42f, 48f, 3f, "#14261C"); dot(58f, 48f, 3f, "#14261C")
            line(44f, 58f, 56f, 58f, 3f, if (male) "#B5654A" else "#2D6A4F")
        }
        canvas.restore()
    }
    override fun setAlpha(alpha: Int) {}
    override fun setColorFilter(filter: ColorFilter?) {}
    @Deprecated("Deprecated in Java")
    override fun getOpacity() = PixelFormat.TRANSLUCENT
}

object Fx {
    // Poppins untuk semua teks di bawah view ini
    fun fonts(v: View) {
        if (v is TextView) {
            val bold = v.typeface?.isBold == true || v.textSize / v.resources.displayMetrics.scaledDensity >= 14f
            val f = ResourcesCompat.getFont(v.context, if (bold) R.font.poppins_bold else R.font.poppins_regular)
            if (v.tag != "font") { v.tag = "font"; v.typeface = f; v.includeFontPadding = false }
        }
        if (v is ViewGroup) for (i in 0 until v.childCount) fonts(v.getChildAt(i))
    }
    fun enter(v: View) {
        v.alpha = 0f; v.translationY = 40f
        v.animate().alpha(1f).translationY(0f).setDuration(280).start()
    }
    fun bounce(v: View) {
        v.scaleX = .92f; v.scaleY = .92f
        v.animate().scaleX(1f).scaleY(1f).setInterpolator(OvershootInterpolator()).setDuration(300).start()
    }
}

// Kartu cuaca bertema hijau SafeWay (Emerald & Sage)
class WeatherSky(ctx: Context, private val rainy: Boolean) : View(ctx) {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    override fun onDraw(c: Canvas) {
        val w = width.toFloat(); val h = height.toFloat()
        val t = (SystemClock.uptimeMillis() % 2000) / 2000f
        fun col(s: String) = p.apply { color = Color.parseColor(s) }
        c.drawRoundRect(0f, 0f, w, h, 48f, 48f, col(if (rainy) "#1B4332" else "#2D6A4F"))
        if (!rainy) {
            c.drawCircle(w * .8f, h * .4f, h * (.30f + .04f * sin(t * 6.283f)), col("#33D8F3DC"))
            c.drawCircle(w * .8f, h * .4f, h * .22f, col("#52B788"))
        }
        val x = w * (.25f + .03f * sin(t * 6.283f))
        for ((dx, r) in listOf(-.5f to .17f, 0f to .26f, .5f to .18f)) c.drawCircle(x + h * dx, h * .45f, h * r, col("#D8F3DC"))
        if (rainy) for (i in 0..13) {
            val rx = w * i / 14f + 20f; val ry = h * ((t * 2 + i * .17f) % 1f)
            c.drawLine(rx, ry, rx - 6f, ry + 18f, col("#B7E4C7").apply { strokeWidth = 4f })
        }
        postInvalidateDelayed(32)
    }
}
