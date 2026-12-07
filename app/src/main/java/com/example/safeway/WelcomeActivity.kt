package com.example.safeway

import android.content.Context
import android.content.Intent
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat

private const val MATCH = ViewGroup.LayoutParams.MATCH_PARENT
private const val WRAP = ViewGroup.LayoutParams.WRAP_CONTENT

class WelcomeActivity : AppCompatActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        supportActionBar?.hide()
        WindowCompat.getInsetsController(window, window.decorView)?.isAppearanceLightStatusBars = true

        Ui.init(this)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.parseColor("#E9F8EE")) // Mint Green lembut seperti ilustrasi peta
            layoutParams = ViewGroup.LayoutParams(MATCH, MATCH)
        }

        // 1. Bagian Atas: Ilustrasi Peta Rute Meliuk Modern (Custom Canvas)
        val illustrationView = RouteIllustrationView(this).apply {
            layoutParams = LinearLayout.LayoutParams(MATCH, 0, 1.15f)
        }
        root.addView(illustrationView)

        // 2. Bagian Bawah: Kartu Putih Bersudut Bulat Modern
        val bottomCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(Ui.dp(26), Ui.dp(28), Ui.dp(26), Ui.dp(28))
            background = GradientDrawable().apply {
                setColor(Color.WHITE)
                val r = Ui.dp(34).toFloat()
                cornerRadii = floatArrayOf(r, r, r, r, 0f, 0f, 0f, 0f)
            }
            elevation = Ui.dp(16).toFloat()
            layoutParams = LinearLayout.LayoutParams(MATCH, WRAP)
        }

        // Badge Pill di atas judul
        val badgeRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(WRAP, WRAP)
        }
        val pillBadge = TextView(this).apply {
            text = "SAFEWAY · SMART CAMPUS ROUTE"
            textSize = 11f
            Ui.bold(this)
            setTextColor(Color.parseColor("#15803D"))
            setPadding(Ui.dp(12), Ui.dp(5), Ui.dp(12), Ui.dp(5))
            background = Ui.round(Color.parseColor("#DCFCE7"), 20)
        }
        badgeRow.addView(pillBadge)
        bottomCard.addView(badgeRow)

        // Judul Utama
        val tvHeroTitle = TextView(this).apply {
            text = "Pulang Malam\nLebih Aman & Terarah"
            textSize = 26f
            Ui.bold(this)
            setTextColor(Color.parseColor("#0F172A"))
            setLineSpacing(Ui.dp(4).toFloat(), 1f)
            val lp = LinearLayout.LayoutParams(MATCH, WRAP)
            lp.topMargin = Ui.dp(14)
            layoutParams = lp
        }
        bottomCard.addView(tvHeroTitle)

        // Subjudul Deskripsi
        val tvHeroDesc = TextView(this).apply {
            text = "Bukan sekadar rute tercepat—SafeWay membandingkan jalur pulang berdasarkan penerangan jalan, titik rawan, minimarket 24 jam, serta rekomendasi AI."
            textSize = 13.5f
            Ui.reg(this)
            setTextColor(Color.parseColor("#475569"))
            setLineSpacing(Ui.dp(4).toFloat(), 1f)
            val lp = LinearLayout.LayoutParams(MATCH, WRAP)
            lp.topMargin = Ui.dp(10)
            layoutParams = lp
        }
        bottomCard.addView(tvHeroDesc)

        // Baris 3 Fitur Singkat (Pills lucu)
        val featureChipsRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            val lp = LinearLayout.LayoutParams(MATCH, WRAP)
            lp.topMargin = Ui.dp(18)
            layoutParams = lp
        }
        val chips = listOf("Skor Keamanan", "AI Gemini", "Auto SOS")
        chips.forEachIndexed { idx, label ->
            val chip = TextView(this).apply {
                text = label
                textSize = 11f
                Ui.semi(this)
                setTextColor(Color.parseColor("#3F6212"))
                setPadding(Ui.dp(10), Ui.dp(5), Ui.dp(10), Ui.dp(5))
                background = Ui.round(Color.parseColor("#ECFCCB"), 12)
                val cLp = LinearLayout.LayoutParams(WRAP, WRAP)
                if (idx > 0) cLp.marginStart = Ui.dp(8)
                layoutParams = cLp
            }
            featureChipsRow.addView(chip)
        }
        bottomCard.addView(featureChipsRow)

        // Tombol Start Utama -> Berpindah ke MainActivity dengan Intent
        val btnStart = TextView(this).apply {
            text = "Mulai Cari Rute Aman  →"
            textSize = 15f
            Ui.bold(this)
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
            setPadding(Ui.dp(20), Ui.dp(15), Ui.dp(20), Ui.dp(15))
            background = Ui.ripple(
                Ui.round(Color.parseColor("#15803D"), 18),
                Color.parseColor("#33FFFFFF")
            )
            elevation = Ui.dp(4).toFloat()
            val lp = LinearLayout.LayoutParams(MATCH, WRAP)
            lp.topMargin = Ui.dp(22)
            layoutParams = lp
            setOnClickListener {
                val intent = Intent(this@WelcomeActivity, MainActivity::class.java)
                startActivity(intent)
                overridePendingTransition(android.R.anim.fade_in, android.R.anim.fade_out)
                finish()
            }
        }
        bottomCard.addView(btnStart)

        ViewCompat.setOnApplyWindowInsetsListener(bottomCard) { v, insets ->
            val b = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            v.setPadding(Ui.dp(26), Ui.dp(26), Ui.dp(26), Ui.dp(24) + b.bottom)
            insets
        }

        root.addView(bottomCard)
        setContentView(root)
    }

    // Kanvas Ilustrasi Peta Jalur Meliuk (Terinspirasi dari ilustrasi Festival Map hijau & lime)
    private class RouteIllustrationView(context: Context) : View(context) {
        private val paintBg = Paint(Paint.ANTI_ALIAS_FLAG)
        private val paintRoadOuter = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
        }
        private val paintRoadInner = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
        }
        private val paintPin = Paint(Paint.ANTI_ALIAS_FLAG)
        private val paintText = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textAlign = Paint.Align.CENTER
            isFakeBoldText = true
        }

        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            val w = width.toFloat()
            val h = height.toFloat()

            // Area blok hijau pastel seperti peta taman/kampus
            paintBg.color = Color.parseColor("#D5F3DF")
            canvas.drawRoundRect(RectF(w * 0.08f, h * 0.14f, w * 0.92f, h * 0.92f), 64f, 64f, paintBg)

            paintBg.color = Color.parseColor("#C2ECCE")
            canvas.drawCircle(w * 0.25f, h * 0.35f, w * 0.16f, paintBg)
            canvas.drawCircle(w * 0.78f, h * 0.68f, w * 0.18f, paintBg)

            // Jalur alternatif kuning lime (rute biasa)
            val altPath = Path().apply {
                moveTo(w * 0.22f, h * 0.78f)
                cubicTo(w * 0.18f, h * 0.50f, w * 0.55f, h * 0.58f, w * 0.52f, h * 0.36f)
                cubicTo(w * 0.50f, h * 0.22f, w * 0.76f, h * 0.24f, w * 0.76f, h * 0.36f)
            }
            paintRoadOuter.color = Color.parseColor("#D9F99D")
            paintRoadOuter.strokeWidth = 34f
            canvas.drawPath(altPath, paintRoadOuter)

            paintRoadInner.color = Color.parseColor("#A3E635")
            paintRoadInner.strokeWidth = 18f
            canvas.drawPath(altPath, paintRoadInner)

            // Jalur utama hijau emerald meliuk (rute paling aman)
            val safePath = Path().apply {
                moveTo(w * 0.22f, h * 0.78f)
                cubicTo(w * 0.48f, h * 0.82f, w * 0.72f, h * 0.68f, w * 0.64f, h * 0.52f)
                cubicTo(w * 0.56f, h * 0.38f, w * 0.78f, h * 0.44f, w * 0.76f, h * 0.36f)
            }
            paintRoadOuter.color = Color.WHITE
            paintRoadOuter.strokeWidth = 42f
            canvas.drawPath(safePath, paintRoadOuter)

            paintRoadInner.color = Color.parseColor("#16A34A")
            paintRoadInner.strokeWidth = 26f
            canvas.drawPath(safePath, paintRoadInner)

            // Titik Start (Kampus ITS)
            drawBubbleTag(canvas, w * 0.24f, h * 0.76f, "KAMPUS ITS", Color.parseColor("#0F172A"), Color.WHITE)

            // Titik Aman 24 Jam di tengah jalur
            drawBubbleTag(canvas, w * 0.62f, h * 0.56f, "POS AMAN 24J", Color.parseColor("#0284C7"), Color.WHITE)

            // Titik Tujuan (Kos / Rumah)
            drawBubbleTag(canvas, w * 0.74f, h * 0.31f, "TUJUAN AMAN", Color.parseColor("#15803D"), Color.WHITE)

            // Aksen pohon-pohon kecil segitiga hijau tua seperti referensi
            drawTree(canvas, w * 0.38f, h * 0.44f)
            drawTree(canvas, w * 0.43f, h * 0.48f)
            drawTree(canvas, w * 0.78f, h * 0.74f)
            drawTree(canvas, w * 0.83f, h * 0.71f)
        }

        private fun drawBubbleTag(canvas: Canvas, cx: Float, cy: Float, label: String, bgColor: Int, textColor: Int) {
            paintPin.color = Color.WHITE
            canvas.drawCircle(cx, cy, 18f, paintPin)
            paintPin.color = bgColor
            canvas.drawCircle(cx, cy, 11f, paintPin)

            paintText.textSize = 26f
            val padX = 24f
            val textW = paintText.measureText(label)
            val boxW = textW + padX * 2
            val boxH = 52f
            val rect = RectF(cx - boxW / 2f, cy - 82f, cx + boxW / 2f, cy - 82f + boxH)

            paintPin.color = bgColor
            canvas.drawRoundRect(rect, 26f, 26f, paintPin)

            paintText.color = textColor
            canvas.drawText(label, cx, rect.centerY() + 9f, paintText)
        }

        private fun drawTree(canvas: Canvas, cx: Float, cy: Float) {
            paintPin.color = Color.parseColor("#15803D")
            val tree = Path().apply {
                moveTo(cx, cy - 26f)
                lineTo(cx - 14f, cy + 6f)
                lineTo(cx + 14f, cy + 6f)
                close()
            }
            canvas.drawPath(tree, paintPin)
        }
    }
}