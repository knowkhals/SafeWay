package com.example.safeway

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.LinearLayout
import kotlin.math.roundToInt

data class AppTheme(
    val bg: Int,
    val surface: Int,
    val surfaceAlt: Int,
    val navBg: Int,
    val stroke: Int,
    val primary: Int,
    val primaryDark: Int,
    val primarySoft: Int,
    val textPrimary: Int,
    val textSecondary: Int,
    val textMuted: Int,
    val danger: Int,
    val dangerSoft: Int,
    val warning: Int
)

object Ui {

    fun palette(isDark: Boolean): AppTheme {
        return if (!isDark) {
            AppTheme(
                bg = Color.parseColor("#F4F8F5"),
                surface = Color.parseColor("#FFFFFF"),
                surfaceAlt = Color.parseColor("#EAF3EC"),
                navBg = Color.parseColor("#FFFFFF"),
                stroke = Color.parseColor("#D5E5DA"),
                primary = Color.parseColor("#2D6A4F"),
                primaryDark = Color.parseColor("#1B4332"),
                primarySoft = Color.parseColor("#D8F3DC"),
                textPrimary = Color.parseColor("#14261C"),
                textSecondary = Color.parseColor("#4A6356"),
                textMuted = Color.parseColor("#7C9487"),
                danger = Color.parseColor("#D62828"),
                dangerSoft = Color.parseColor("#FDE8E8"),
                warning = Color.parseColor("#D97706")
            )
        } else {
            AppTheme(
                bg = Color.parseColor("#0F1A14"),
                surface = Color.parseColor("#17261E"),
                surfaceAlt = Color.parseColor("#1F3329"),
                navBg = Color.parseColor("#14221B"),
                stroke = Color.parseColor("#294235"),
                primary = Color.parseColor("#52B788"),
                primaryDark = Color.parseColor("#2D6A4F"),
                primarySoft = Color.parseColor("#1E3A2D"),
                textPrimary = Color.parseColor("#ECF7F0"),
                textSecondary = Color.parseColor("#A8C4B4"),
                textMuted = Color.parseColor("#739181"),
                danger = Color.parseColor("#F25C54"),
                dangerSoft = Color.parseColor("#3B1D1E"),
                warning = Color.parseColor("#F4A261")
            )
        }
    }

    fun dp(ctx: Context, dp: Float): Int {
        return (dp * ctx.resources.displayMetrics.density).roundToInt()
    }

    fun pill(
        fillColor: Int,
        radiusDp: Float,
        strokeColor: Int = Color.TRANSPARENT,
        strokeWidthDp: Float = 0f,
        ctx: Context
    ): GradientDrawable {
        return GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = radiusDp * ctx.resources.displayMetrics.density
            setColor(fillColor)
            val glass = strokeWidthDp > 0f && (fillColor == Color.WHITE || fillColor == Color.parseColor("#17261E"))
            if (glass) {
                val rgb = fillColor and 0x00FFFFFF
                orientation = GradientDrawable.Orientation.TL_BR
                colors = intArrayOf(rgb or (0xD9 shl 24), rgb or (0x8C shl 24))
                setStroke(dp(ctx, 1.5f), Color.argb(if (fillColor == Color.WHITE) 255 else 60, 255, 255, 255))
            } else if (strokeWidthDp > 0f && strokeColor != Color.TRANSPARENT) {
                setStroke(dp(ctx, strokeWidthDp), strokeColor)
            }
        }
    }

    fun topRounded(fillColor: Int, radiusDp: Float, ctx: Context): GradientDrawable {
        val r = radiusDp * ctx.resources.displayMetrics.density
        return GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadii = floatArrayOf(r, r, r, r, 0f, 0f, 0f, 0f)
            setColor(fillColor)
        }
    }

    fun circleIconBadge(
        ctx: Context,
        type: String,
        sizeDp: Int,
        bgColor: Int,
        iconColor: Int,
        iconScale: Float = 0.52f
    ): FrameLayout {
        val sizePx = dp(ctx, sizeDp.toFloat())
        val iconPx = (sizePx * iconScale).roundToInt().coerceAtLeast(12)

        return FrameLayout(ctx).apply {
            layoutParams = LinearLayout.LayoutParams(sizePx, sizePx)
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(bgColor)
            }
            addView(VectorIconView(ctx, type, iconColor).apply {
                layoutParams = FrameLayout.LayoutParams(iconPx, iconPx, Gravity.CENTER)
            })
        }
    }

    fun createMarkerDrawable(ctx: Context, type: String, tint: Int, sizeDp: Int = 36, filled: Boolean = false): BitmapDrawable {
        val sizePx = dp(ctx, sizeDp.toFloat())
        val bitmap = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#F4F8F5"); style = Paint.Style.FILL }
        val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = tint; style = Paint.Style.STROKE; strokeWidth = dp(ctx, 2.5f).toFloat() }
        val radius = sizePx / 2f - 3f
        if (filled) {
            // Pos Aman: kotak membulat terisi, beda dari pin laporan yang bulat
            bgPaint.color = tint
            canvas.drawRoundRect(2f, 2f, sizePx - 2f, sizePx - 2f, sizePx * .28f, sizePx * .28f, bgPaint)
        } else canvas.drawCircle(sizePx / 2f, sizePx / 2f, radius, bgPaint)
        if (!filled) canvas.drawCircle(sizePx / 2f, sizePx / 2f, radius, strokePaint)

        val innerSize = (sizePx * 0.62f).toInt()
        val offset = (sizePx - innerSize) / 2f
        canvas.save()
        canvas.translate(offset, offset)
        val view = VectorIconView(ctx, type, if (filled) Color.WHITE else tint)
        view.layout(0, 0, innerSize, innerSize)
        view.draw(canvas)
        canvas.restore()

        return BitmapDrawable(ctx.resources, bitmap)
    }

    fun reportColor(category: String): Int = Color.parseColor(
        when (category) {
            "Gelap" -> "#2D6A4F"
            "Sepi" -> "#40916C"
            "Rawan" -> "#1B4332"
            else -> "#52B788"
        }
    )

    // Siluet perempuan: emerald di atas sage
    class FemaleAvatar : android.graphics.drawable.Drawable() {
        private val p = Paint(Paint.ANTI_ALIAS_FLAG)
        override fun draw(canvas: Canvas) {
            canvas.save()
            canvas.translate(bounds.left.toFloat(), bounds.top.toFloat())
            canvas.scale(bounds.width() / 100f, bounds.height() / 100f)
            canvas.clipPath(Path().apply { addCircle(50f, 50f, 50f, Path.Direction.CW) })
            p.color = Color.parseColor("#D8F3DC")
            canvas.drawCircle(50f, 50f, 50f, p)
            p.color = Color.parseColor("#2D6A4F")
            canvas.drawRoundRect(25f, 17f, 75f, 74f, 25f, 25f, p)
            canvas.drawOval(18f, 69f, 82f, 128f, p)
            p.color = Color.parseColor("#95C7A8")
            canvas.drawCircle(50f, 44f, 18f, p)
            p.color = Color.parseColor("#2D6A4F")
            canvas.drawOval(30f, 22f, 66f, 36f, p)
            canvas.restore()
        }
        override fun setAlpha(alpha: Int) {}
        override fun setColorFilter(filter: android.graphics.ColorFilter?) {}
        @Deprecated("Deprecated in Java")
        override fun getOpacity() = android.graphics.PixelFormat.TRANSLUCENT
    }

    class HeroBannerView(ctx: Context) : View(ctx) {
        private val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG)
        private val rect = RectF()
        private val radiusPx = dp(ctx, 22f).toFloat()

        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            val w = width.toFloat()
            val h = height.toFloat()
            if (w <= 0f || h <= 0f) return

            bgPaint.shader = LinearGradient(
                0f, 0f, w, h,
                intArrayOf(
                    Color.parseColor("#1B4332"),
                    Color.parseColor("#2D6A4F"),
                    Color.parseColor("#40916C")
                ),
                null,
                Shader.TileMode.CLAMP
            )
            rect.set(0f, 0f, w, h)
            canvas.drawRoundRect(rect, radiusPx, radiusPx, bgPaint)

            canvas.save()
            val clipPath = Path().apply { addRoundRect(rect, radiusPx, radiusPx, Path.Direction.CW) }
            canvas.clipPath(clipPath)

            fun fill(c: String) = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor(c) }
            canvas.drawCircle(w * .86f, h * .17f, h * .09f, fill("#FFE8A3"))
            canvas.drawOval(RectF(-w * .25f, h * .66f, w * .65f, h * 1.5f), fill("#52B788"))
            canvas.drawOval(RectF(w * .35f, h * .58f, w * 1.3f, h * 1.5f), fill("#2D6A4F"))
            val pine = fill("#143D2B")
            for ((x, s) in listOf(.70f to .26f, .94f to .38f, .62f to .17f)) {
                val base = h * .80f
                canvas.drawPath(Path().apply {
                    moveTo(w * x, base - h * s); lineTo(w * x + h * s * .3f, base)
                    lineTo(w * x - h * s * .3f, base); close()
                }, pine)
            }
            canvas.drawCircle(w * .82f, h * .46f, h * .13f, fill("#33FFE8A3"))
            canvas.drawRect(w * .82f - 4f, h * .46f, w * .82f + 4f, h * .86f, pine)
            canvas.drawCircle(w * .82f, h * .46f, h * .035f, fill("#FFE8A3"))
            canvas.drawPath(Path().apply {
                moveTo(w * .48f, h); quadTo(w * .64f, h * .80f, w * .86f, h * .78f)
                lineTo(w * .89f, h * .80f); quadTo(w * .74f, h * .86f, w * .70f, h); close()
            }, fill("#E9D8A6"))
            canvas.restore()
        }
    }

    private class VectorIconView(
        ctx: Context,
        private val type: String,
        private val tint: Int
    ) : View(ctx) {
        private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = tint
            style = Paint.Style.STROKE
            strokeWidth = dp(ctx, 2f).toFloat()
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
        }
        private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = tint
            style = Paint.Style.FILL
        }

        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            val w = width.toFloat()
            val h = height.toFloat()
            if (w <= 0f || h <= 0f) return
            val cx = w / 2f
            val cy = h / 2f

            when (type) {
                "shield" -> {
                    val p = Path().apply {
                        moveTo(cx, h * 0.10f)
                        lineTo(w * 0.85f, h * 0.26f)
                        lineTo(w * 0.85f, h * 0.52f)
                        quadTo(w * 0.85f, h * 0.80f, cx, h * 0.92f)
                        quadTo(w * 0.15f, h * 0.80f, w * 0.15f, h * 0.52f)
                        lineTo(w * 0.15f, h * 0.26f)
                        close()
                    }
                    canvas.drawPath(p, strokePaint)
                    canvas.drawLine(w * 0.36f, cy, w * 0.47f, h * 0.62f, strokePaint)
                    canvas.drawLine(w * 0.47f, h * 0.62f, w * 0.66f, h * 0.38f, strokePaint)
                }

                "motor", "bike" -> {
                    canvas.drawCircle(w * 0.22f, h * 0.70f, w * 0.17f, strokePaint)
                    canvas.drawCircle(w * 0.78f, h * 0.70f, w * 0.17f, strokePaint)
                    fun l(a: Float, b: Float, c: Float, d: Float) = canvas.drawLine(w * a, h * b, w * c, h * d, strokePaint)
                    if (type == "bike") {
                        l(.22f, .70f, .40f, .42f); l(.40f, .42f, .66f, .42f); l(.66f, .42f, .50f, .70f)
                        l(.50f, .70f, .22f, .70f); l(.50f, .70f, .36f, .32f); l(.30f, .32f, .44f, .32f)
                        l(.78f, .70f, .62f, .26f); l(.62f, .26f, .74f, .26f)
                    } else {
                        canvas.drawRoundRect(RectF(w * .20f, h * .44f, w * .62f, h * .66f), w * .10f, w * .10f, fillPaint)
                        l(.18f, .40f, .46f, .40f); l(.78f, .70f, .64f, .28f); l(.64f, .28f, .52f, .28f); l(.56f, .62f, .70f, .48f)
                    }
                }

                "ask" -> {
                    canvas.drawCircle(w * .34f, h * .34f, w * .17f, strokePaint)
                    canvas.drawArc(RectF(w * .08f, h * .60f, w * .60f, h * 1.12f), 180f, 180f, false, strokePaint)
                    canvas.drawArc(RectF(w * .60f, h * .10f, w * .90f, h * .40f), 180f, 270f, false, strokePaint)
                    canvas.drawLine(w * .75f, h * .40f, w * .75f, h * .48f, strokePaint)
                    canvas.drawCircle(w * .75f, h * .60f, w * .04f, fillPaint)
                }

                "back" -> {
                    canvas.drawLine(w * .62f, h * .22f, w * .34f, cy, strokePaint)
                    canvas.drawLine(w * .34f, cy, w * .62f, h * .78f, strokePaint)
                }

                "walk" -> {
                    canvas.drawCircle(w * .56f, h * .16f, w * .10f, fillPaint)
                    fun l(a: Float, b: Float, c: Float, d: Float) = canvas.drawLine(w * a, h * b, w * c, h * d, strokePaint)
                    l(.52f, .34f, .46f, .60f); l(.46f, .60f, .62f, .74f); l(.62f, .74f, .66f, .92f)
                    l(.46f, .60f, .30f, .92f); l(.52f, .34f, .32f, .44f); l(.32f, .44f, .28f, .58f)
                    l(.52f, .34f, .66f, .50f); l(.66f, .50f, .80f, .52f)
                }

                "gebang" -> {
                    canvas.drawArc(RectF(w * .18f, h * .14f, w * .82f, h * .70f), 180f, 180f, false, strokePaint)
                    canvas.drawLine(w * .18f, h * .42f, w * .18f, h * .88f, strokePaint)
                    canvas.drawLine(w * .82f, h * .42f, w * .82f, h * .88f, strokePaint)
                    canvas.drawLine(w * .08f, h * .88f, w * .92f, h * .88f, strokePaint)
                }

                "mulyosari" -> {
                    canvas.drawArc(RectF(w * .14f, h * .14f, w * .86f, h * .86f), 0f, 180f, true, strokePaint)
                    for (x in listOf(.36f, .52f, .68f)) canvas.drawLine(w * x, h * .18f, w * x, h * .36f, strokePaint)
                }

                "home", "keputih" -> {
                    val p = Path().apply {
                        moveTo(w * 0.14f, h * 0.48f)
                        lineTo(cx, h * 0.14f)
                        lineTo(w * 0.86f, h * 0.48f)
                        moveTo(w * 0.24f, h * 0.42f)
                        lineTo(w * 0.24f, h * 0.86f)
                        lineTo(w * 0.76f, h * 0.86f)
                        lineTo(w * 0.76f, h * 0.42f)
                    }
                    canvas.drawPath(p, strokePaint)
                }

                "map" -> {
                    val p = Path().apply {
                        moveTo(w * 0.14f, h * 0.24f)
                        lineTo(w * 0.38f, h * 0.16f)
                        lineTo(w * 0.62f, h * 0.26f)
                        lineTo(w * 0.86f, h * 0.18f)
                        lineTo(w * 0.86f, h * 0.76f)
                        lineTo(w * 0.62f, h * 0.84f)
                        lineTo(w * 0.38f, h * 0.74f)
                        lineTo(w * 0.14f, h * 0.82f)
                        close()
                    }
                    canvas.drawPath(p, strokePaint)
                    canvas.drawLine(w * 0.38f, h * 0.16f, w * 0.38f, h * 0.74f, strokePaint)
                    canvas.drawLine(w * 0.62f, h * 0.26f, w * 0.62f, h * 0.84f, strokePaint)
                }

                "ai" -> {
                    val p = Path().apply {
                        moveTo(cx, h * 0.10f)
                        quadTo(cx, cy, w * 0.90f, cy)
                        quadTo(cx, cy, cx, h * 0.90f)
                        quadTo(cx, cy, w * 0.10f, cy)
                        quadTo(cx, cy, cx, h * 0.10f)
                        close()
                    }
                    canvas.drawPath(p, fillPaint)
                }

                "alert" -> {
                    val p = Path().apply {
                        moveTo(cx, h * 0.14f)
                        lineTo(w * 0.88f, h * 0.84f)
                        lineTo(w * 0.12f, h * 0.84f)
                        close()
                    }
                    canvas.drawPath(p, strokePaint)
                    canvas.drawLine(cx, h * 0.40f, cx, h * 0.60f, strokePaint)
                    canvas.drawCircle(cx, h * 0.72f, w * 0.04f, fillPaint)
                }

                "user", "profile_female" -> {
                    canvas.drawCircle(cx, h * 0.34f, w * 0.18f, strokePaint)
                    val arc = RectF(w * 0.20f, h * 0.58f, w * 0.80f, h * 0.98f)
                    canvas.drawArc(arc, 180f, 180f, false, strokePaint)
                }

                "locate" -> {
                    canvas.drawCircle(cx, cy, w * 0.28f, strokePaint)
                    canvas.drawCircle(cx, cy, w * 0.09f, fillPaint)
                    canvas.drawLine(cx, h * 0.08f, cx, h * 0.22f, strokePaint)
                    canvas.drawLine(cx, h * 0.78f, cx, h * 0.92f, strokePaint)
                    canvas.drawLine(w * 0.08f, cy, w * 0.22f, cy, strokePaint)
                    canvas.drawLine(w * 0.78f, cy, w * 0.92f, cy, strokePaint)
                }

                "mall" -> {
                    canvas.drawRect(w * 0.22f, h * 0.34f, w * 0.78f, h * 0.86f, strokePaint)
                    val handle = RectF(w * 0.36f, h * 0.14f, w * 0.64f, h * 0.44f)
                    canvas.drawArc(handle, 180f, 180f, false, strokePaint)
                }

                "sun" -> {
                    canvas.drawCircle(cx, cy, w * 0.22f, fillPaint)
                    canvas.drawLine(cx, h * 0.08f, cx, h * 0.18f, strokePaint)
                    canvas.drawLine(cx, h * 0.82f, cx, h * 0.92f, strokePaint)
                    canvas.drawLine(w * 0.08f, cy, w * 0.18f, cy, strokePaint)
                    canvas.drawLine(w * 0.82f, cy, w * 0.92f, cy, strokePaint)
                }

                "rain" -> {
                    val arc = RectF(w * 0.20f, h * 0.20f, w * 0.80f, h * 0.60f)
                    canvas.drawArc(arc, 180f, 180f, false, strokePaint)
                    canvas.drawLine(w * 0.20f, h * 0.40f, w * 0.80f, h * 0.40f, strokePaint)
                    canvas.drawLine(w * 0.34f, h * 0.56f, w * 0.28f, h * 0.82f, strokePaint)
                    canvas.drawLine(cx, h * 0.56f, w * 0.44f, h * 0.82f, strokePaint)
                    canvas.drawLine(w * 0.66f, h * 0.56f, w * 0.60f, h * 0.82f, strokePaint)
                }

                "camera" -> {
                    val box = RectF(w * 0.14f, h * 0.28f, w * 0.86f, h * 0.80f)
                    canvas.drawRoundRect(box, w * 0.10f, w * 0.10f, strokePaint)
                    canvas.drawCircle(cx, h * 0.54f, w * 0.14f, strokePaint)
                    canvas.drawLine(w * 0.34f, h * 0.28f, w * 0.42f, h * 0.18f, strokePaint)
                    canvas.drawLine(w * 0.42f, h * 0.18f, w * 0.58f, h * 0.18f, strokePaint)
                    canvas.drawLine(w * 0.58f, h * 0.18f, w * 0.66f, h * 0.28f, strokePaint)
                }

                "send" -> {
                    val p = Path().apply {
                        moveTo(w * 0.16f, h * 0.20f)
                        lineTo(w * 0.88f, cy)
                        lineTo(w * 0.16f, h * 0.80f)
                        lineTo(w * 0.30f, cy)
                        close()
                    }
                    canvas.drawPath(p, fillPaint)
                }

                // 4 Kategori Laporan Khusus
                "report_gelap" -> {
                    // Bulan sabit & lampu padam
                    canvas.drawArc(RectF(w * 0.20f, h * 0.15f, w * 0.80f, h * 0.75f), 200f, 240f, false, strokePaint)
                    canvas.drawCircle(cx, h * 0.75f, w * 0.12f, strokePaint)
                    canvas.drawLine(cx, h * 0.63f, cx, h * 0.87f, strokePaint)
                }

                "report_sepi" -> {
                    // Siluet orang tunggal / sunyi
                    canvas.drawCircle(cx, h * 0.26f, w * 0.15f, fillPaint)
                    canvas.drawRoundRect(RectF(w * 0.32f, h * 0.46f, w * 0.68f, h * 0.85f), w * 0.08f, w * 0.08f, fillPaint)
                    canvas.drawLine(w * 0.24f, h * 0.55f, w * 0.14f, h * 0.75f, strokePaint)
                    canvas.drawLine(w * 0.76f, h * 0.55f, w * 0.86f, h * 0.75f, strokePaint)
                }

                "report_rawan" -> {
                    // Tanda bahaya / peringatan segitiga
                    val p = Path().apply {
                        moveTo(cx, h * 0.12f)
                        lineTo(w * 0.90f, h * 0.88f)
                        lineTo(w * 0.10f, h * 0.88f)
                        close()
                    }
                    canvas.drawPath(p, strokePaint)
                    canvas.drawLine(cx, h * 0.38f, cx, h * 0.62f, strokePaint)
                    canvas.drawCircle(cx, h * 0.75f, w * 0.04f, fillPaint)
                }

                "report_rusak" -> {
                    // Jalan retak / berlubang
                    canvas.drawLine(w * 0.10f, h * 0.50f, w * 0.35f, h * 0.60f, strokePaint)
                    canvas.drawLine(w * 0.35f, h * 0.60f, w * 0.60f, h * 0.40f, strokePaint)
                    canvas.drawLine(w * 0.60f, h * 0.40f, w * 0.90f, h * 0.70f, strokePaint)
                    canvas.drawLine(w * 0.45f, h * 0.60f, w * 0.52f, h * 0.82f, strokePaint)
                }

                else -> {
                    canvas.drawCircle(cx, cy, w * 0.26f, fillPaint)
                }
            }
        }
    }
}