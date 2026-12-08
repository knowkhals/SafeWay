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

// Kartu cuaca 3D Glassmorphic (Soft Sky, Glossy 3D Cloud, Glowing Sun, Rain drops)
class WeatherSky(ctx: Context, private val rainy: Boolean, private val dark: Boolean = false) : View(ctx) {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)

    override fun onDraw(c: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return
        val t = (SystemClock.uptimeMillis() % 3000) / 3000f

        // 1. Smooth Sky Background Gradient (Soft Blue / Dark Blue)
        val skyShader = LinearGradient(
            0f, 0f, 0f, h,
            if (dark) intArrayOf(Color.parseColor("#1B2A3A"), Color.parseColor("#2E3E52"))
            else if (rainy) intArrayOf(Color.parseColor("#5A7799"), Color.parseColor("#809BB8"))
            else intArrayOf(Color.parseColor("#7EA6E0"), Color.parseColor("#A3C7F5")),
            null, Shader.TileMode.CLAMP
        )
        p.shader = skyShader
        c.drawRoundRect(0f, 0f, w, h, 36f, 36f, p)
        p.shader = null

        // 2. Glowing 3D Golden Sun / Orb
        if (!rainy || !dark) {
            val sunX = w * 0.72f
            val sunY = h * 0.38f
            val sunRadius = h * 0.24f

            // Soft outer aura
            val auraPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.parseColor("#44FFD13B")
                style = Paint.Style.FILL
            }
            c.drawCircle(sunX, sunY, sunRadius * 1.45f + 4f * sin(t * 6.283f), auraPaint)

            // Sun body (radial gradient)
            val sunShader = RadialGradient(
                sunX - sunRadius * 0.3f, sunY - sunRadius * 0.3f, sunRadius * 1.2f,
                intArrayOf(Color.parseColor("#FFF3A1"), Color.parseColor("#FFC107"), Color.parseColor("#FF8F00")),
                floatArrayOf(0f, 0.6f, 1f),
                Shader.TileMode.CLAMP
            )
            p.shader = sunShader
            c.drawCircle(sunX, sunY, sunRadius, p)
            p.shader = null
        }

        // 3. 3D Glassmorphic Translucent Cloud
        val cloudX = w * 0.36f + 8f * sin(t * 6.283f)
        val cloudY = h * 0.48f

        // Cloud Shadow
        val shadowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#1E000000")
            style = Paint.Style.FILL
        }
        val cloudPath = Path().apply {
            addCircle(cloudX - h * 0.22f, cloudY + h * 0.04f, h * 0.16f, Path.Direction.CW)
            addCircle(cloudX, cloudY - h * 0.08f, h * 0.24f, Path.Direction.CW)
            addCircle(cloudX + h * 0.24f, cloudY + h * 0.02f, h * 0.18f, Path.Direction.CW)
            addRoundRect(RectF(cloudX - h * 0.38f, cloudY - h * 0.02f, cloudX + h * 0.40f, cloudY + h * 0.20f), h * 0.12f, h * 0.12f, Path.Direction.CW)
        }
        c.save()
        c.translate(0f, h * 0.04f)
        c.drawPath(cloudPath, shadowPaint)
        c.restore()

        // Cloud 3D Body (Glass Gradient)
        val cloudShader = LinearGradient(
            cloudX - h * 0.3f, cloudY - h * 0.3f, cloudX + h * 0.3f, cloudY + h * 0.3f,
            intArrayOf(Color.parseColor("#F5FFFFFF"), Color.parseColor("#C8FFFFFF"), Color.parseColor("#90EBF4FF")),
            null, Shader.TileMode.CLAMP
        )
        p.shader = cloudShader
        c.drawPath(cloudPath, p)
        p.shader = null

        // Cloud Top Glass Highlight
        val highlightPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#E0FFFFFF")
            style = Paint.Style.STROKE
            strokeWidth = 3.5f
            strokeCap = Paint.Cap.ROUND
        }
        c.drawArc(RectF(cloudX - h * 0.24f, cloudY - h * 0.32f, cloudX + h * 0.24f, cloudY + h * 0.16f), 200f, 140f, false, highlightPaint)

        // 4. Rain Drops & Lightning (if rainy)
        if (rainy) {
            val dropPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.parseColor("#80C8F0")
                style = Paint.Style.FILL
            }
            for (i in 0..4) {
                val dropX = cloudX - h * 0.20f + (i * h * 0.10f)
                val dropAnimY = cloudY + h * 0.24f + ((t * 2.5f + i * 0.2f) % 1f) * (h * 0.22f)
                val dropPath = Path().apply {
                    moveTo(dropX, dropAnimY - 8f)
                    lineTo(dropX + 4f, dropAnimY + 4f)
                    arcTo(RectF(dropX - 4f, dropAnimY, dropX + 4f, dropAnimY + 8f), 0f, 180f, false)
                    close()
                }
                c.drawPath(dropPath, dropPaint)
            }

            // Lightning bolt (glowing yellow)
            val boltPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.parseColor("#FFD700")
                style = Paint.Style.FILL
            }
            val boltPath = Path().apply {
                val bx = cloudX + h * 0.18f
                val by = cloudY + h * 0.12f
                moveTo(bx, by)
                lineTo(bx - h * 0.08f, by + h * 0.15f)
                lineTo(bx - h * 0.01f, by + h * 0.15f)
                lineTo(bx - h * 0.10f, by + h * 0.28f)
                lineTo(bx + h * 0.04f, by + h * 0.10f)
                lineTo(bx - h * 0.03f, by + h * 0.10f)
                close()
            }
            c.drawPath(boltPath, boltPaint)
        }

        postInvalidateDelayed(33)
    }
}