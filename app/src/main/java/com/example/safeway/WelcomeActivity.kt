package com.example.safeway

import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.os.Bundle
import android.view.Gravity
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat

class WelcomeActivity : AppCompatActivity() {

    private var topInsetPx = 0
    private var bottomInsetPx = 0

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        supportActionBar?.hide()
        WindowCompat.setDecorFitsSystemWindows(window, false)

        val root = FrameLayout(this)
        setContentView(root)

        ViewCompat.setOnApplyWindowInsetsListener(root) { _, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            if (topInsetPx != bars.top || bottomInsetPx != bars.bottom) {
                topInsetPx = bars.top
                bottomInsetPx = bars.bottom
                renderWelcome(root)
            }
            insets
        }

        renderWelcome(root)
    }

    private fun renderWelcome(root: FrameLayout) {
        val theme = Ui.palette(isDark = false)
        root.removeAllViews()
        root.setBackgroundColor(theme.bg)

        val insetsController = WindowCompat.getInsetsController(window, window.decorView)
        insetsController.isAppearanceLightStatusBars = true
        insetsController.isAppearanceLightNavigationBars = true

        val scroll = ScrollView(this).apply {
            isVerticalScrollBarEnabled = false
            isFillViewport = true
        }

        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            val topPad = (topInsetPx.takeIf { it > 0 } ?: Ui.dp(this@WelcomeActivity, 32f)) + Ui.dp(this@WelcomeActivity, 16f)
            val botPad = (bottomInsetPx.takeIf { it > 0 } ?: Ui.dp(this@WelcomeActivity, 20f)) + Ui.dp(this@WelcomeActivity, 16f)
            setPadding(Ui.dp(this@WelcomeActivity, 22f), topPad, Ui.dp(this@WelcomeActivity, 22f), botPad)
        }

        val d = { v: Float -> Ui.dp(this, v) }
        root.setBackgroundColor(Color.parseColor("#CFE3BC"))
        fun label(t: String, size: Float, color: Int, bold: Boolean, top: Float) = TextView(this).apply {
            text = t
            textSize = size
            setTextColor(color)
            if (bold) setTypeface(null, Typeface.BOLD)
            setPadding(0, d(top), 0, 0)
        }
        col.addView(label("SafeWay", 38f, theme.primaryDark, true, 0f))
        col.addView(label("Pulang kampus lebih tenang", 15f, theme.primaryDark, false, 0f))
        col.addView(WelcomeArt(this), LinearLayout.LayoutParams(-1, 0, 1f))
        col.addView(label("Pilih jalan pulang yang terang", 26f, theme.primaryDark, true, 18f))
        col.addView(label("Cek skor rute, lihat titik rawan, dan tanya AI sebelum berangkat.", 14f, theme.textSecondary, false, 8f))
        col.addView(label("Mulai sekarang  ➜", 16f, Color.WHITE, true, 0f).apply {
            gravity = Gravity.CENTER
            background = Ui.pill(theme.primaryDark, 32f, ctx = this@WelcomeActivity)
            setOnClickListener {
                startActivity(Intent(this@WelcomeActivity, MainActivity::class.java))
                finish()
            }
        }, LinearLayout.LayoutParams(-1, d(60f)).apply { topMargin = d(22f) })

        scroll.addView(col)
        root.addView(scroll)
        Fx.fonts(col)
        Fx.enter(col)
    }
}