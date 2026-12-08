package com.example.safeway

import android.Manifest
import android.app.AlertDialog
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.location.Location
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.VibrationEffect
import android.os.Vibrator
import android.provider.MediaStore
import android.text.Editable
import android.text.InputType
import android.text.TextUtils
import android.text.TextWatcher
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import androidx.core.content.FileProvider
import java.io.File
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import org.json.JSONArray
import org.json.JSONObject
import org.osmdroid.config.Configuration
import org.osmdroid.events.MapEventsReceiver
import org.osmdroid.tileprovider.tilesource.XYTileSource
import org.osmdroid.util.GeoPoint
import org.osmdroid.util.MapTileIndex
import org.osmdroid.views.MapView
import org.osmdroid.views.overlay.MapEventsOverlay
import org.osmdroid.views.overlay.Marker
import org.osmdroid.views.overlay.Polyline
import org.osmdroid.views.overlay.mylocation.GpsMyLocationProvider
import org.osmdroid.views.overlay.mylocation.MyLocationNewOverlay
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.UUID
import java.util.concurrent.Executors
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

class MainActivity : AppCompatActivity(), SensorEventListener {

    private val prefs by lazy { getSharedPreferences("safeway_data_v2", MODE_PRIVATE) }
    private val bgExecutor = Executors.newSingleThreadExecutor()
    private val uiHandler = Handler(Looper.getMainLooper())

    // Pusat Kampus ITS Surabaya
    private val defaultOrigin = GeoPoint(-7.2797, 112.7975)
    private var currentLocation: GeoPoint = defaultOrigin
    private var selectedDestination: GeoPoint? = null
    private var selectedDestinationName: String = ""

    // State Aplikasi
    private var activeTab = 0 // 0=Beranda, 1=Peta, 2=AI, 3=Laporan, 4=Profil
    private var themeMode = "auto" // auto, light, dark
    private var currentLux = 180f
    private var isDark = false
    private var travelMode = "Motor" // Motor, Jalan Kaki, Sepeda
    private var sosNumber = "112"
    private var isNavigating = false
    private var lastVibrateMs = 0L
    private var pendingCameraAction: String? = null // "ai" atau "report"

    // Koleksi Data (menggunakan model dari Models.kt)
    private val reports = mutableListOf<Report>()
    private val tripHistory = mutableListOf<TripRecord>()
    private val chatMessages = mutableListOf<ChatMessage>()
    private val emergencyContacts = mutableListOf<EmergencyContact>()
    private var routeOptions = listOf<RouteOption>()
    private var selectedRouteIndex = 0
    private var latestWeather: WeatherInfo? = null
    private var reportFilter = "Semua"
    private var historyFilter = "Hari Ini"

    private val safeHavens = listOf(
        SafeHaven("Indomaret Point Keputih", "Minimarket 24 Jam", -7.2875, 112.8012),
        SafeHaven("Alfamart Gebang Putih", "Minimarket 24 Jam", -7.2839, 112.7905),
        SafeHaven("Pos Polisi Mulyosari", "Pos Keamanan", -7.2692, 112.7960)
    )

    private val quickDestinations = listOf(
        Triple("Keputih", "keputih", GeoPoint(-7.2912, 112.8024)),
        Triple("Gebang", "gebang", GeoPoint(-7.2845, 112.7892)),
        Triple("Mulyosari", "mulyosari", GeoPoint(-7.2678, 112.7964)),
        Triple("Galaxy Mall", "mall", GeoPoint(-7.2756, 112.7808))
    )

    // Views
    private lateinit var rootContainer: FrameLayout
    private lateinit var pageContainer: FrameLayout
    private lateinit var bottomNavContainer: LinearLayout
    private var miniMapView: MapView? = null
    private var mainMapView: MapView? = null
    private var locationOverlay: MyLocationNewOverlay? = null
    private var sensorManager: SensorManager? = null
    private var lightSensor: Sensor? = null

    private var topInsetPx = 0
    private var bottomInsetPx = 0

    // Permissions & Camera Launchers
    private val permissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { results ->
        if (results[Manifest.permission.ACCESS_FINE_LOCATION] == true) {
            locationOverlay?.enableMyLocation()
        }
        val action = pendingCameraAction
        if (action != null && results.containsKey(Manifest.permission.CAMERA)) {
            pendingCameraAction = null
            if (results[Manifest.permission.CAMERA] == true) {
                launchCamera(action)
            } else {
                Toast.makeText(
                    this,
                    "Izin kamera ditolak. Aktifkan lewat Pengaturan > Aplikasi > SafeWay > Izin.",
                    Toast.LENGTH_LONG
                ).show()
            }
        }
    }

    // Foto resolusi penuh disimpan ke file sementara, lalu dibaca lagi
    private fun takePendingPhoto(): Bitmap? {
        val path = prefs.getString("pending_photo", null) ?: return null
        prefs.edit().remove("pending_photo").apply()
        val file = File(path)
        val bmp = SceneAnalyzer.loadBitmap(file)
        file.delete()
        return bmp
    }

    private val cameraForAiLauncher = registerForActivityResult(
        ActivityResultContracts.TakePicture()
    ) { saved: Boolean ->
        if (!saved) {
            prefs.edit().remove("pending_photo").apply()
            Toast.makeText(this, "Pengambilan foto dibatalkan.", Toast.LENGTH_SHORT).show()
            return@registerForActivityResult
        }
        val bmp = takePendingPhoto()
        if (bmp != null) handleCameraAiCheck(bmp)
        else Toast.makeText(this, "Foto tidak terbaca, coba ambil ulang.", Toast.LENGTH_SHORT).show()
    }

    private val cameraForReportLauncher = registerForActivityResult(
        ActivityResultContracts.TakePicture()
    ) { saved: Boolean ->
        if (!saved) {
            prefs.edit().remove("pending_photo").apply()
            return@registerForActivityResult
        }
        val bmp = takePendingPhoto()
        val info = bmp?.let { SceneAnalyzer.analyze(it, currentLux) }
        val hint = info?.let { "Penerangan: ${it.brightLabel}. " } ?: ""
        Toast.makeText(this, "Foto berhasil diambil. ${hint}Pilih kategori laporan.", Toast.LENGTH_LONG).show()
        showCategoryDialog(currentLocation, hasPhoto = true)
    }

    // Cek bahaya berkala saat navigasi aktif
    private val hazardRunnable = object : Runnable {
        override fun run() {
            if (!isNavigating) return
            locationOverlay?.myLocation?.let {
                currentLocation = GeoPoint(it.latitude, it.longitude)
            }
            checkHazardProximity(currentLocation)
            uiHandler.postDelayed(this, 5000L)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        supportActionBar?.hide()

        // Wajib dipanggil sebelum MapView dibuat agar tile peta tidak terblokir
        val appCtx = applicationContext
        Configuration.getInstance().load(appCtx, appCtx.getSharedPreferences("osmdroid_cfg", MODE_PRIVATE))
        Configuration.getInstance().userAgentValue = "SafeWayITS/2.0 (${appCtx.packageName})"

        WindowCompat.setDecorFitsSystemWindows(window, false)
        setContentView(R.layout.activity_main)

        loadPersistedState()
        setupSensors()

        rootContainer = findViewById(R.id.rootContainer)

        ViewCompat.setOnApplyWindowInsetsListener(rootContainer) { _, insets ->
            val sysBars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            if (topInsetPx != sysBars.top || bottomInsetPx != sysBars.bottom) {
                topInsetPx = sysBars.top
                bottomInsetPx = sysBars.bottom
                rebuildShell()
            }
            insets
        }

        rebuildShell()
        requestNeededPermissions()
        refreshWeather()
    }

    override fun onDestroy() {
        super.onDestroy()
        uiHandler.removeCallbacksAndMessages(null)
        detachMaps()
        bgExecutor.shutdownNow()
    }

    private fun detachMaps() {
        locationOverlay?.disableMyLocation()
        locationOverlay = null
        miniMapView?.onDetach()
        miniMapView = null
        mainMapView?.onDetach()
        mainMapView = null
    }

    private fun loadPersistedState() {
        themeMode = prefs.getString("theme_mode", "auto") ?: "auto"
        travelMode = prefs.getString("default_mode", "Motor") ?: "Motor"
        sosNumber = prefs.getString("sos_number", "112") ?: "112"
        isDark = computeIsDark()
        loadEmergencyContacts()

        // Load Reports (aman terhadap data JSON lama / rusak)
        reports.clear()
        var reportsLoaded = false
        val repJson = prefs.getString("reports_json", null)
        if (repJson != null) {
            try {
                val arr = JSONArray(repJson)
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    reports.add(
                        Report(
                            o.getString("id"),
                            o.getString("category"),
                            o.getString("title"),
                            o.getString("description"),
                            o.getDouble("lat"),
                            o.getDouble("lon"),
                            o.getLong("timestamp")
                        )
                    )
                }
                reportsLoaded = true
            } catch (_: Exception) {
                reports.clear()
            }
        }
        if (!reportsLoaded) {
            val now = System.currentTimeMillis()
            reports.addAll(
                listOf(
                    Report("r1", "Gelap", "PJU Mati Tikungan Keputih", "Lampu jalan padam sekitar 80 meter di dekat gang kos.", -7.2888, 112.8015, now - 3600_000L * 2),
                    Report("r2", "Sepi", "Jalur Belakang Teknik Sipil", "Minim aktivitas kendaraan setelah pukul 21.30 WIB.", -7.2775, 112.7932, now - 3600_000L * 5),
                    Report("r3", "Jalan Rusak", "Lubang Jalan Gebang Lor", "Aspal berlubang cukup dalam di sisi kiri jalan.", -7.2842, 112.7918, now - 3600_000L * 14),
                    Report("r4", "Rawan", "Area Parkir Minim Penerangan", "Disarankan lewat jalur utama Mulyosari saat larut.", -7.2721, 112.7955, now - 3600_000L * 26)
                )
            )
            saveReports()
        }

        // Load Trip History (aman terhadap data JSON lama / rusak)
        tripHistory.clear()
        var tripsLoaded = false
        val tripJson = prefs.getString("trips_json", null)
        if (tripJson != null) {
            try {
                val arr = JSONArray(tripJson)
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    tripHistory.add(
                        TripRecord(
                            o.getString("id"),
                            o.getString("destination"),
                            o.getString("mode"),
                            o.getDouble("distanceKm"),
                            o.getInt("durationMin"),
                            o.getInt("safetyScore"),
                            o.getLong("timestamp")
                        )
                    )
                }
                tripsLoaded = true
            } catch (_: Exception) {
                tripHistory.clear()
            }
        }
        if (!tripsLoaded) {
            val now = System.currentTimeMillis()
            val dayMs = 86_400_000L
            tripHistory.addAll(
                listOf(
                    TripRecord("t1", "Keputih (Jalur Aman)", "Motor", 2.4, 7, 92, now - 3600_000L * 3),
                    TripRecord("t2", "Gebang Putih", "Jalan Kaki", 1.5, 18, 88, now - dayMs * 2),
                    TripRecord("t3", "Mulyosari Raya", "Motor", 3.1, 9, 90, now - dayMs * 5),
                    TripRecord("t4", "Galaxy Mall", "Sepeda", 3.8, 15, 85, now - dayMs * 16)
                )
            )
            saveTrips()
        }

        if (chatMessages.isEmpty()) {
            chatMessages.add(
                ChatMessage(
                    "Halo! Aku SafeWay AI. Tanya kondisi rute malam di sekitar ITS atau kirim foto jalan untuk dicek keamanan dan penerangannya.",
                    isUser = false,
                    time = formatTime(System.currentTimeMillis())
                )
            )
        }
    }

    private fun saveReports() {
        val arr = JSONArray()
        reports.forEach {
            arr.put(
                JSONObject()
                    .put("id", it.id)
                    .put("category", it.category)
                    .put("title", it.title)
                    .put("description", it.description)
                    .put("lat", it.lat)
                    .put("lon", it.lon)
                    .put("timestamp", it.timestamp)
            )
        }
        prefs.edit().putString("reports_json", arr.toString()).apply()
    }

    private fun saveTrips() {
        val arr = JSONArray()
        tripHistory.forEach {
            arr.put(
                JSONObject()
                    .put("id", it.id)
                    .put("destination", it.destination)
                    .put("mode", it.mode)
                    .put("distanceKm", it.distanceKm)
                    .put("durationMin", it.durationMin)
                    .put("safetyScore", it.safetyScore)
                    .put("timestamp", it.timestamp)
            )
        }
        prefs.edit().putString("trips_json", arr.toString()).apply()
    }

    private fun computeIsDark(): Boolean {
        return when (themeMode) {
            "dark" -> true
            "light" -> false
            else -> currentLux < 35f
        }
    }

    private fun setupSensors() {
        sensorManager = getSystemService(Context.SENSOR_SERVICE) as? SensorManager
        lightSensor = sensorManager?.getDefaultSensor(Sensor.TYPE_LIGHT)
    }

    override fun onResume() {
        super.onResume()
        lightSensor?.let {
            sensorManager?.registerListener(this, it, SensorManager.SENSOR_DELAY_UI)
        }
        miniMapView?.onResume()
        mainMapView?.onResume()
    }

    override fun onPause() {
        super.onPause()
        sensorManager?.unregisterListener(this)
        miniMapView?.onPause()
        mainMapView?.onPause()
    }

    override fun onSensorChanged(event: SensorEvent?) {
        if (event?.sensor?.type == Sensor.TYPE_LIGHT) {
            currentLux = event.values[0]
            val newDark = computeIsDark()
            if (newDark != isDark) {
                isDark = newDark
                rebuildShell()
            }
        }
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {}

    private fun requestNeededPermissions() {
        val needed = mutableListOf<String>()
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) {
            needed.add(Manifest.permission.ACCESS_FINE_LOCATION)
        }
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) {
            needed.add(Manifest.permission.CAMERA)
        }
        if (needed.isNotEmpty()) {
            permissionLauncher.launch(needed.toTypedArray())
        }
    }

    private fun openCameraSafely(target: String) {
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) {
            launchCamera(target)
        } else {
            pendingCameraAction = target
            permissionLauncher.launch(arrayOf(Manifest.permission.CAMERA))
        }
    }

    private fun launchCamera(target: String) {
        try {
            val dir = File(cacheDir, "camera").apply { mkdirs() }
            val file = File(dir, "safeway_${System.currentTimeMillis()}.jpg")
            val authority = "$packageName.fileprovider"
            val uri = FileProvider.getUriForFile(this, authority, file)

            val cameraIntent = Intent(MediaStore.ACTION_IMAGE_CAPTURE).apply {
                putExtra(MediaStore.EXTRA_OUTPUT, uri)
                addFlags(Intent.FLAG_GRANT_WRITE_URI_PERMISSION or Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            val resInfoList = packageManager.queryIntentActivities(cameraIntent, PackageManager.MATCH_DEFAULT_ONLY)
            for (resolveInfo in resInfoList) {
                val pkgName = resolveInfo.activityInfo.packageName
                grantUriPermission(pkgName, uri, Intent.FLAG_GRANT_WRITE_URI_PERMISSION or Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }

            prefs.edit().putString("pending_photo", file.absolutePath).apply()
            if (target == "ai") cameraForAiLauncher.launch(uri) else cameraForReportLauncher.launch(uri)
        } catch (e: Exception) {
            e.printStackTrace()
            Toast.makeText(
                this,
                "Kamera tidak bisa dibuka: ${e.localizedMessage ?: "periksa aplikasi kamera"}",
                Toast.LENGTH_LONG
            ).show()
        }
    }

    private fun refreshWeather() {
        WeatherClient.fetchSurabayaWeather { info ->
            runOnUiThread {
                latestWeather = info
                if (activeTab == 0) {
                    renderActivePage()
                }
            }
        }
    }

    // ==================== SHELL & BOTTOM NAVIGATION ====================

    private fun rebuildShell() {
        isDark = computeIsDark()
        val theme = Ui.palette(isDark)
        detachMaps()
        rootContainer.removeAllViews()
        rootContainer.background = android.graphics.drawable.GradientDrawable(
            android.graphics.drawable.GradientDrawable.Orientation.TL_BR,
            if (isDark) intArrayOf(Color.parseColor("#1F4535"), theme.bg, Color.parseColor("#3A3420"))
            else intArrayOf(Color.parseColor("#BFE3C8"), theme.bg, Color.parseColor("#F6E7C1"))
        )

        val windowInsetsController = WindowCompat.getInsetsController(window, window.decorView)
        windowInsetsController.isAppearanceLightStatusBars = !isDark
        windowInsetsController.isAppearanceLightNavigationBars = !isDark

        val mainColumn = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        }

        pageContainer = FrameLayout(this).apply {
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                0,
                1f
            )
        }

        bottomNavContainer = buildBottomNav(theme)

        mainColumn.addView(pageContainer)
        mainColumn.addView(bottomNavContainer)
        rootContainer.addView(mainColumn)

        renderActivePage()
        Fx.enter(pageContainer)
    }

    private fun profile() = getSharedPreferences("safeway_profile", MODE_PRIVATE)
    private fun userName() = profile().getString("name", null) ?: "Tiara Putri Prasetya"

    private fun editProfile() {
        val theme = Ui.palette(isDark)
        val d = { v: Float -> Ui.dp(this, v) }
        val dialog = android.app.Dialog(this)
        var male = profile().getBoolean("male", false)
        val sheet = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = Ui.pill(theme.surface, 28f, theme.stroke, 1f, this@MainActivity)
            setPadding(d(20f), d(20f), d(20f), d(20f))
        }
        fun label(t: String) = TextView(this).apply {
            text = t
            textSize = 16f
            gravity = Gravity.CENTER
            setTextColor(theme.textPrimary)
        }
        sheet.addView(label("Edit profil"))
        val row = LinearLayout(this).apply { gravity = Gravity.CENTER }
        val choices = listOf(false, true).map { isMale ->
            View(this).apply {
                background = if (isMale) AvatarDrawable(true) else Ui.FemaleAvatar()
                contentDescription = if (isMale) "Avatar cowok" else "Avatar cewek"
            }.also { row.addView(it, LinearLayout.LayoutParams(d(84f), d(84f)).apply { setMargins(d(12f), d(16f), d(12f), d(16f)) }) }
        }
        fun mark() = choices.forEachIndexed { i, v -> v.alpha = if ((i == 1) == male) 1f else .35f }
        choices.forEachIndexed { i, v -> v.setOnClickListener { male = i == 1; mark(); Fx.bounce(v) } }
        mark()
        sheet.addView(row)
        val input = EditText(this).apply {
            setText(userName())
            setSingleLine()
            setTextColor(theme.textPrimary)
            background = Ui.pill(theme.surfaceAlt, 16f, ctx = this@MainActivity)
            setPadding(d(14f), d(12f), d(14f), d(12f))
        }
        sheet.addView(input)
        sheet.addView(label("Simpan profil").apply {
            setTextColor(Color.WHITE)
            background = Ui.pill(theme.primary, 24f, ctx = this@MainActivity)
            setOnClickListener {
                val name = input.text.toString().trim().ifEmpty { userName() }
                profile().edit().putString("name", name).putBoolean("male", male).apply()
                dialog.dismiss()
                rebuildShell()
            }
        }, LinearLayout.LayoutParams(-1, d(48f)).apply { topMargin = d(14f) })
        Fx.fonts(sheet)
        dialog.setContentView(sheet)
        dialog.window?.setBackgroundDrawableResource(android.R.color.transparent)
        dialog.show()
        dialog.window?.setLayout((resources.displayMetrics.widthPixels * .9f).toInt(), -2)
    }

    private fun buildBottomNav(theme: AppTheme): LinearLayout {
        val d = { v: Float -> Ui.dp(this, v) }
        val bar = LinearLayout(this).apply {
            gravity = Gravity.CENTER_VERTICAL
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = d(34f).toFloat()
                setColor(Color.WHITE)
                setStroke(d(1.5f), Color.parseColor("#CDE5D7"))
            }
            elevation = d(10f).toFloat()
            setPadding(d(8f), d(8f), d(8f), d(8f))
            layoutParams = LinearLayout.LayoutParams(-1, -2).apply {
                setMargins(d(14f), d(6f), d(14f), bottomInsetPx + d(8f))
            }
        }
        listOf("Beranda" to "home", "Peta" to "map", "Tanya" to "ask", "Laporan" to "alert", "Profil" to "user")
            .forEachIndexed { index, (label, icon) ->
                val on = activeTab == index
                val mid = index == 2
                val activeBg = Color.parseColor("#B7E4C7")
                val activeTextTint = Color.parseColor("#1B4332")

                val item = LinearLayout(this).apply {
                    gravity = Gravity.CENTER
                    contentDescription = label
                    if (on || mid) background = GradientDrawable().apply {
                        shape = GradientDrawable.RECTANGLE
                        cornerRadius = d(26f).toFloat()
                        setColor(activeBg)
                    }
                    addView(Ui.circleIconBadge(this@MainActivity, icon, if (mid) 30 else 22, Color.TRANSPARENT, if (on || mid) activeTextTint else theme.textMuted, 1f))
                    if (on && !mid) addView(TextView(this@MainActivity).apply {
                        text = label
                        textSize = 12f
                        setTypeface(null, Typeface.BOLD)
                        maxLines = 1
                        setTextColor(activeTextTint)
                        setPadding(d(6f), 0, 0, 0)
                    })
                    setOnClickListener {
                        if (activeTab != index) {
                            activeTab = index
                            rebuildShell()
                        }
                    }
                }
                bar.addView(item, LinearLayout.LayoutParams(0, d(44f), if (on && !mid) 2f else 1f))
            }
        return bar
    }

    private fun renderActivePage() {
        // Lepas peta lama supaya tidak bocor memori
        detachMaps()
        pageContainer.removeAllViews()
        val theme = Ui.palette(isDark)
        when (activeTab) {
            0 -> pageContainer.addView(buildHomePage(theme))
            1 -> pageContainer.addView(buildMapPage(theme))
            2 -> pageContainer.addView(buildAiPage(theme))
            3 -> pageContainer.addView(buildFeedPage(theme))
            4 -> pageContainer.addView(buildProfilePage(theme))
        }
        // Terapkan font SEKALI setelah view dibuat (bukan lewat GlobalLayoutListener yang berulang)
        pageContainer.post { Fx.fonts(rootContainer) }
    }

    // ==================== TAB 0: BERANDA (HOME) ====================

    private fun buildHomePage(theme: AppTheme): View {
        val scroll = ScrollView(this).apply {
            isVerticalScrollBarEnabled = false
        }

        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            val topPad = (topInsetPx.takeIf { it > 0 } ?: Ui.dp(this@MainActivity, 28f)) + Ui.dp(this@MainActivity, 12f)
            setPadding(
                Ui.dp(this@MainActivity, 18f),
                topPad,
                Ui.dp(this@MainActivity, 18f),
                Ui.dp(this@MainActivity, 24f)
            )
        }

        // 1. Header Sapaan + Avatar Profil
        val headerRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }

        val shieldIcon = Ui.circleIconBadge(this, "back", 42, theme.surface, theme.primary).apply {
            contentDescription = "Kembali ke halaman awal"
            setOnClickListener {
                startActivity(Intent(this@MainActivity, WelcomeActivity::class.java))
                finish()
            }
        }
        val greetCol = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginStart = Ui.dp(this@MainActivity, 12f)
            }
        }
        val hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
        val greetWord = when (hour) {
            in 4..10 -> "Selamat pagi"
            in 11..14 -> "Selamat siang"
            in 15..17 -> "Selamat sore"
            else -> "Selamat malam"
        }
        greetCol.addView(TextView(this).apply {
            text = "$greetWord, ${userName().substringBefore(' ')}"
            textSize = 18f
            setTypeface(null, Typeface.BOLD)
            setTextColor(theme.textPrimary)
        })
        greetCol.addView(TextView(this).apply {
            text = "Surabaya • Kampus ITS"
            textSize = 12.5f
            setTextColor(theme.textSecondary)
        })

        val luxChip = TextView(this).apply {
            text = "${currentLux.toInt()} lx"
            textSize = 11.5f
            setTypeface(null, Typeface.BOLD)
            setTextColor(theme.primary)
            background = Ui.pill(theme.primarySoft, 20f, ctx = this@MainActivity)
            setPadding(Ui.dp(this@MainActivity, 10f), Ui.dp(this@MainActivity, 5f), Ui.dp(this@MainActivity, 10f), Ui.dp(this@MainActivity, 5f))
        }

        val avatarBtn = TextView(this).apply {
            text = ""
            textSize = 13f
            setTypeface(null, Typeface.BOLD)
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
            background = (if (profile().getBoolean("male", false)) AvatarDrawable(true) else Ui.FemaleAvatar())
            layoutParams = LinearLayout.LayoutParams(Ui.dp(this@MainActivity, 38f), Ui.dp(this@MainActivity, 38f)).apply {
                marginStart = Ui.dp(this@MainActivity, 8f)
            }
            setOnClickListener {
                activeTab = 4
                rebuildShell()
            }
        }

        headerRow.addView(shieldIcon)
        headerRow.addView(greetCol)
        headerRow.addView(luxChip)
        headerRow.addView(avatarBtn)
        content.addView(headerRow)

        // 2. Hero Card + Search Pill
        val heroWrapper = FrameLayout(this).apply {
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                topMargin = Ui.dp(this@MainActivity, 16f)
            }
        }

        val heroBanner = Ui.HeroBannerView(this).apply {
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                Ui.dp(this@MainActivity, 178f)
            )
        }
        heroWrapper.addView(heroBanner)

        val heroTextOverlay = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(Ui.dp(this@MainActivity, 18f), Ui.dp(this@MainActivity, 16f), Ui.dp(this@MainActivity, 18f), Ui.dp(this@MainActivity, 28f))
        }
        heroTextOverlay.addView(TextView(this).apply {
            text = "SMART CAMPUS SAFETY"
            textSize = 10.5f
            setTypeface(null, Typeface.BOLD)
            setTextColor(Color.parseColor("#95D5B2"))
            letterSpacing = 0.08f
        })
        heroTextOverlay.addView(TextView(this).apply {
            text = "Smarter Routes,\nSafer Nights"
            textSize = 19f
            setTypeface(null, Typeface.BOLD)
            setTextColor(Color.WHITE)
            setPadding(0, Ui.dp(this@MainActivity, 4f), 0, Ui.dp(this@MainActivity, 4f))
        })
        heroTextOverlay.addView(TextView(this).apply {
            text = "${safeHavens.size} Pos Aman 24 Jam • ${reports.size} Titik Terpantau"
            textSize = 12f
            setTextColor(Color.parseColor("#D8F3DC"))
        })
        heroWrapper.addView(heroTextOverlay)

        val searchPill = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = Ui.pill(theme.surface, 26f, theme.stroke, 1f, this@MainActivity)
            elevation = Ui.dp(this@MainActivity, 6f).toFloat()
            setPadding(Ui.dp(this@MainActivity, 14f), Ui.dp(this@MainActivity, 10f), Ui.dp(this@MainActivity, 14f), Ui.dp(this@MainActivity, 10f))
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                topMargin = Ui.dp(this@MainActivity, 152f)
                marginStart = Ui.dp(this@MainActivity, 14f)
                marginEnd = Ui.dp(this@MainActivity, 14f)
            }
            setOnClickListener {
                activeTab = 1
                rebuildShell()
            }
        }
        searchPill.addView(Ui.circleIconBadge(this, "locate", 30, theme.primarySoft, theme.primary))
        searchPill.addView(TextView(this).apply {
            text = "Mau pulang ke mana hari ini?"
            textSize = 13.5f
            setTextColor(theme.textSecondary)
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginStart = Ui.dp(this@MainActivity, 10f)
            }
        })
        searchPill.addView(TextView(this).apply {
            text = "Cari Rute"
            textSize = 11.5f
            setTypeface(null, Typeface.BOLD)
            setTextColor(Color.WHITE)
            background = Ui.pill(theme.primary, 16f, ctx = this@MainActivity)
            setPadding(Ui.dp(this@MainActivity, 10f), Ui.dp(this@MainActivity, 5f), Ui.dp(this@MainActivity, 10f), Ui.dp(this@MainActivity, 5f))
        })
        heroWrapper.addView(searchPill)
        content.addView(heroWrapper)

        // 3. Kartu Perkiraan Cuaca Surabaya (Info FYI)
        val weatherCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = Ui.pill(theme.surface, 20f, theme.stroke, 1f, this@MainActivity)
            setPadding(Ui.dp(this@MainActivity, 16f), Ui.dp(this@MainActivity, 14f), Ui.dp(this@MainActivity, 16f), Ui.dp(this@MainActivity, 14f))
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                topMargin = Ui.dp(this@MainActivity, 16f)
            }
        }

        val w = latestWeather
        weatherCard.addView(WeatherSky(this, w?.isRainy == true, isDark), LinearLayout.LayoutParams(-1, Ui.dp(this, 96f)))
        val tips = listOf(
            w?.advice ?: "Mengambil data cuaca Surabaya",
            if (w?.isRainy == true) "Motor: pakai jas hujan, hindari genangan." else "Motor: nyalakan lampu dan pakai helm.",
            if (w?.isRainy == true) "Jalan kaki: bawa payung, pilih trotoar terang." else "Jalan kaki: lewat jalur yang ramai."
        )
        var tip = 0
        val tipText = TextView(this).apply {
            text = tips[0]
            textSize = 12f
            setTextColor(theme.textSecondary)
        }
        weatherCard.addView(TextView(this).apply {
            text = if (w != null) "${w.tempCelsius}°C  ${w.condition}" else "Memuat cuaca..."
            textSize = 18f
            setTextColor(theme.textPrimary)
            setPadding(0, Ui.dp(this@MainActivity, 10f), 0, 0)
        })
        weatherCard.addView(tipText)
        weatherCard.setOnClickListener {
            tip = (tip + 1) % tips.size
            tipText.text = tips[tip]
            Fx.bounce(it)
        }
        weatherCard.setOnLongClickListener { refreshWeather(); true }

        val wMetricsRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                topMargin = Ui.dp(this@MainActivity, 10f)
            }
        }
        val metrics = listOf(
            "Hujan: ${w?.precipitationMm ?: 0.0} mm",
            "Angin: ${w?.windKmh ?: 11} km/j",
            "Lembap: ${w?.humidityPercent ?: 76}%"
        )
        metrics.forEachIndexed { idx, label ->
            wMetricsRow.addView(TextView(this).apply {
                text = label
                textSize = 11f
                setTextColor(theme.primary)
                gravity = Gravity.CENTER
                background = Ui.pill(theme.primarySoft, 12f, ctx = this@MainActivity)
                setPadding(Ui.dp(this@MainActivity, 6f), Ui.dp(this@MainActivity, 6f), Ui.dp(this@MainActivity, 6f), Ui.dp(this@MainActivity, 6f))
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                    if (idx > 0) marginStart = Ui.dp(this@MainActivity, 6f)
                }
            })
        }
        weatherCard.addView(wMetricsRow)
        content.addView(weatherCard)

        // 4. Tujuan Pulang Cepat
        content.addView(TextView(this).apply {
            text = "Tujuan Pulang Cepat"
            textSize = 15f
            setTypeface(null, Typeface.BOLD)
            setTextColor(theme.textPrimary)
            setPadding(0, Ui.dp(this@MainActivity, 18f), 0, Ui.dp(this@MainActivity, 10f))
        })

        val quickGrid = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            background = Ui.pill(theme.surface, 20f, theme.stroke, 1f, this@MainActivity)
            setPadding(Ui.dp(this@MainActivity, 10f), Ui.dp(this@MainActivity, 14f), Ui.dp(this@MainActivity, 10f), Ui.dp(this@MainActivity, 14f))
        }

        quickDestinations.forEach { (name, iconType, point) ->
            val col = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                setOnClickListener {
                    selectedDestination = point
                    selectedDestinationName = name
                    computeRoutesTo(point, name)
                    activeTab = 1
                    rebuildShell()
                }
            }
            val circle = Ui.circleIconBadge(this, iconType, 54, theme.primarySoft, theme.primary, 0.48f)
            val label = TextView(this).apply {
                text = name
                textSize = 12f
                setTypeface(null, Typeface.BOLD)
                setTextColor(theme.textPrimary)
                gravity = Gravity.CENTER
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
                setPadding(0, Ui.dp(this@MainActivity, 6f), 0, 0)
            }
            col.addView(circle)
            col.addView(label)
            quickGrid.addView(col)
        }
        content.addView(quickGrid)

        // 5. Pantauan Peta Sekitar ITS
        content.addView(TextView(this).apply {
            text = "Pantauan Peta Sekitar ITS"
            textSize = 15f
            setTypeface(null, Typeface.BOLD)
            setTextColor(theme.textPrimary)
            setPadding(0, Ui.dp(this@MainActivity, 18f), 0, Ui.dp(this@MainActivity, 10f))
        })

        val miniMapCard = FrameLayout(this).apply {
            background = Ui.pill(theme.surface, 20f, theme.stroke, 1f, this@MainActivity)
            clipToOutline = true
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                Ui.dp(this@MainActivity, 175f)
            )
        }

        val mMap = MapView(this).apply {
            setTileSource(createCleanTileSource(isDark))
            setMultiTouchControls(false)
            controller.setZoom(15.2)
            controller.setCenter(currentLocation)
            setOnTouchListener { _, event ->
                if (event.action == MotionEvent.ACTION_UP) {
                    activeTab = 1
                    rebuildShell()
                }
                true
            }
        }
        populateMarkersOn(mMap)
        miniMapView = mMap
        miniMapCard.addView(mMap)

        val openMapPill = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            background = Ui.pill(theme.primaryDark, 22f, ctx = this@MainActivity)
            elevation = Ui.dp(this@MainActivity, 6f).toFloat()
            setPadding(Ui.dp(this@MainActivity, 16f), Ui.dp(this@MainActivity, 9f), Ui.dp(this@MainActivity, 16f), Ui.dp(this@MainActivity, 9f))
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
            ).apply {
                bottomMargin = Ui.dp(this@MainActivity, 12f)
            }
            setOnClickListener {
                activeTab = 1
                rebuildShell()
            }
        }
        openMapPill.addView(TextView(this).apply {
            text = "Buka Peta Penuh"
            textSize = 12.5f
            setTypeface(null, Typeface.BOLD)
            setTextColor(Color.WHITE)
        })
        miniMapCard.addView(openMapPill)
        content.addView(miniMapCard)

        scroll.addView(content)
        return scroll
    }

    // ==================== TAB 1: PETA ====================

    private fun buildMapPage(theme: AppTheme): View {
        val root = FrameLayout(this).apply {
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        }

        val map = MapView(this).apply {
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
            setTileSource(createCleanTileSource(isDark))
            setMultiTouchControls(true)
            controller.setZoom(15.5)
            controller.setCenter(selectedDestination ?: currentLocation)
        }

        val myLoc = MyLocationNewOverlay(GpsMyLocationProvider(this), map).apply {
            enableMyLocation()
            runOnFirstFix {
                val loc: Location? = lastFix
                if (loc != null) {
                    currentLocation = GeoPoint(loc.latitude, loc.longitude)
                    checkHazardProximity(currentLocation)
                }
            }
        }
        locationOverlay = myLoc
        map.overlays.add(myLoc)

        val tapOverlay = MapEventsOverlay(object : MapEventsReceiver {
            override fun singleTapConfirmedHelper(p: GeoPoint?): Boolean {
                if (p != null) {
                    selectedDestination = p
                    selectedDestinationName = "Titik Terpilih (${String.format(Locale.US, "%.4f", p.latitude)})"
                    computeRoutesTo(p, selectedDestinationName)
                    renderActivePage()
                }
                return true
            }

            override fun longPressHelper(p: GeoPoint?): Boolean {
                if (p != null) {
                    showCategoryDialog(p, hasPhoto = false)
                }
                return true
            }
        })
        map.overlays.add(tapOverlay)

        populateMarkersOn(map)
        drawActiveRoutesOn(map)
        mainMapView = map
        root.addView(map)

        // Top Floating Controls + Dual Input Route Card
        val topOverlay = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            val topPad = (topInsetPx.takeIf { it > 0 } ?: Ui.dp(this@MainActivity, 28f)) + Ui.dp(this@MainActivity, 8f)
            setPadding(Ui.dp(this@MainActivity, 14f), topPad, Ui.dp(this@MainActivity, 14f), 0)
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.TOP
            )
        }

        val actionBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }

        val centerBtn = Ui.circleIconBadge(this, "locate", 40, theme.surface, theme.primary).apply {
            elevation = Ui.dp(this@MainActivity, 4f).toFloat()
            setOnClickListener {
                map.controller.animateTo(currentLocation)
                map.controller.setZoom(16.0)
            }
        }
        actionBar.addView(centerBtn)

        val modeContainer = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            background = Ui.pill(theme.surface, 20f, theme.stroke, 1f, this@MainActivity)
            elevation = Ui.dp(this@MainActivity, 4f).toFloat()
            setPadding(Ui.dp(this@MainActivity, 4f), Ui.dp(this@MainActivity, 4f), Ui.dp(this@MainActivity, 4f), Ui.dp(this@MainActivity, 4f))
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginStart = Ui.dp(this@MainActivity, 8f)
                marginEnd = Ui.dp(this@MainActivity, 8f)
            }
        }
        listOf("Motor", "Jalan Kaki", "Sepeda").forEach { m ->
            val active = travelMode == m
            val tint = if (active) Color.WHITE else theme.textSecondary
            val icon = when (m) { "Motor" -> "motor"; "Sepeda" -> "bike"; else -> "walk" }
            modeContainer.addView(LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
                background = if (active) Ui.pill(theme.primary, 16f, ctx = this@MainActivity) else null
                setPadding(0, Ui.dp(this@MainActivity, 4f), 0, Ui.dp(this@MainActivity, 4f))
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                contentDescription = m
                addView(Ui.circleIconBadge(this@MainActivity, icon, 24, Color.TRANSPARENT, tint, 1f))
                addView(TextView(this@MainActivity).apply {
                    text = m
                    textSize = 10f
                    maxLines = 1
                    gravity = Gravity.CENTER
                    setTextColor(tint)
                })
                setOnClickListener {
                    travelMode = m
                    selectedDestination?.let { computeRoutesTo(it, selectedDestinationName) }
                    renderActivePage()
                }
            })
        }
        actionBar.addView(modeContainer)

        val sosBtn = TextView(this).apply {
            text = "SOS"
            textSize = 12f
            setTypeface(null, Typeface.BOLD)
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
            background = Ui.pill(theme.primaryDark, 20f, ctx = this@MainActivity)
            elevation = Ui.dp(this@MainActivity, 4f).toFloat()
            layoutParams = LinearLayout.LayoutParams(Ui.dp(this@MainActivity, 46f), Ui.dp(this@MainActivity, 40f))
            setOnClickListener { triggerSos() }
        }
        actionBar.addView(sosBtn)
        topOverlay.addView(actionBar)

        val dualCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = Ui.pill(theme.surface, 18f, theme.stroke, 1f, this@MainActivity)
            elevation = Ui.dp(this@MainActivity, 5f).toFloat()
            setPadding(Ui.dp(this@MainActivity, 14f), Ui.dp(this@MainActivity, 10f), Ui.dp(this@MainActivity, 14f), Ui.dp(this@MainActivity, 10f))
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                topMargin = Ui.dp(this@MainActivity, 8f)
            }
        }

        fun field(value: String, hintText: String) = android.widget.EditText(this).apply {
            setText(value)
            hint = hintText
            textSize = 12.5f
            setSingleLine()
            setTextColor(theme.textPrimary)
            setHintTextColor(theme.textMuted)
            background = Ui.pill(theme.surfaceAlt, 14f, ctx = this@MainActivity)
            setPadding(Ui.dp(this@MainActivity, 12f), Ui.dp(this@MainActivity, 8f), Ui.dp(this@MainActivity, 12f), Ui.dp(this@MainActivity, 8f))
        }
        val fromInput = field(originText, "Dari (Asal): Lokasi Saat Ini")
        dualCard.addView(fromInput, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = Ui.dp(this@MainActivity, 6f) })

        // Baris Tujuan (Ke)
        val destRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val toInput = field(selectedDestinationName, "Ke (Tujuan)")
        destRow.addView(toInput, LinearLayout.LayoutParams(0, -2, 1f))

        val searchBtn = TextView(this).apply {
            text = "Cari"
            textSize = 11f
            setTypeface(null, Typeface.BOLD)
            setTextColor(Color.WHITE)
            background = Ui.pill(theme.primary, 14f, ctx = this@MainActivity)
            setPadding(Ui.dp(this@MainActivity, 10f), Ui.dp(this@MainActivity, 5f), Ui.dp(this@MainActivity, 10f), Ui.dp(this@MainActivity, 5f))
            setOnClickListener { searchRoute(fromInput.text.toString().trim(), toInput.text.toString().trim()) }
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                marginStart = Ui.dp(this@MainActivity, 6f)
            }
        }
        destRow.addView(searchBtn)

        if (selectedDestination != null) {
            destRow.addView(TextView(this).apply {
                text = "Reset"
                textSize = 11f
                setTypeface(null, Typeface.BOLD)
                setTextColor(theme.danger)
                setPadding(Ui.dp(this@MainActivity, 8f), Ui.dp(this@MainActivity, 4f), Ui.dp(this@MainActivity, 4f), Ui.dp(this@MainActivity, 4f))
                setOnClickListener {
                    selectedDestination = null
                    selectedDestinationName = ""
                    originText = ""
                    originPoint = null
                    routeOptions = emptyList()
                    isNavigating = false
                    uiHandler.removeCallbacks(hazardRunnable)
                    renderActivePage()
                }
            })
        }
        dualCard.addView(destRow)

        val chipScroll = HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                topMargin = Ui.dp(this@MainActivity, 8f)
            }
        }
        val chipRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        quickDestinations.forEach { (name, _, pt) ->
            val isSel = selectedDestinationName == name
            chipRow.addView(TextView(this).apply {
                text = name
                textSize = 11.5f
                setTypeface(null, if (isSel) Typeface.BOLD else Typeface.NORMAL)
                setTextColor(if (isSel) Color.WHITE else theme.primary)
                background = Ui.pill(if (isSel) theme.primary else theme.primarySoft, 14f, ctx = this@MainActivity)
                setPadding(Ui.dp(this@MainActivity, 12f), Ui.dp(this@MainActivity, 5f), Ui.dp(this@MainActivity, 12f), Ui.dp(this@MainActivity, 5f))
                layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                    marginEnd = Ui.dp(this@MainActivity, 6f)
                }
                setOnClickListener {
                    selectedDestination = pt
                    selectedDestinationName = name
                    computeRoutesTo(pt, name)
                    renderActivePage()
                }
            })
        }
        chipScroll.addView(chipRow)
        dualCard.addView(chipScroll)

        val suggestionsContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = Ui.pill(theme.surface, 14f, theme.stroke, 1f, this@MainActivity)
            elevation = Ui.dp(this@MainActivity, 8f).toFloat()
            setPadding(Ui.dp(this@MainActivity, 8f), Ui.dp(this@MainActivity, 6f), Ui.dp(this@MainActivity, 8f), Ui.dp(this@MainActivity, 6f))
            visibility = View.GONE
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                topMargin = Ui.dp(this@MainActivity, 6f)
            }
        }
        dualCard.addView(suggestionsContainer)

        toInput.addTextChangedListener(object : TextWatcher {
            private var searchRunnable: Runnable? = null
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
            override fun afterTextChanged(s: Editable?) {
                val query = s.toString().trim()
                searchRunnable?.let { uiHandler.removeCallbacks(it) }
                if (query.length < 2) {
                    suggestionsContainer.visibility = View.GONE
                    return
                }
                searchRunnable = Runnable {
                    bgExecutor.execute {
                        try {
                            val encoded = URLEncoder.encode(query, "UTF-8")
                            val url = URL("https://nominatim.openstreetmap.org/search?format=json&q=$encoded,+Surabaya&limit=5")
                            val conn = (url.openConnection() as HttpURLConnection).apply {
                                requestMethod = "GET"
                                setRequestProperty("User-Agent", "SafeWay-Android-App")
                                connectTimeout = 10000
                                readTimeout = 10000
                            }
                            val list = mutableListOf<Triple<String, Double, Double>>()
                            if (conn.responseCode in 200..299) {
                                val raw = conn.inputStream.bufferedReader().use { it.readText() }
                                val arr = JSONArray(raw)
                                for (i in 0 until arr.length()) {
                                    val obj = arr.getJSONObject(i)
                                    val lat = obj.getDouble("lat")
                                    val lon = obj.getDouble("lon")
                                    val name = obj.optString("display_name", query)
                                    list.add(Triple(name, lat, lon))
                                }
                            }
                            conn.disconnect()

                            uiHandler.post {
                                suggestionsContainer.removeAllViews()
                                if (list.isEmpty()) {
                                    suggestionsContainer.visibility = View.GONE
                                } else {
                                    suggestionsContainer.visibility = View.VISIBLE
                                    list.forEach { (name, lat, lon) ->
                                        val item = TextView(this@MainActivity).apply {
                                            text = name
                                            textSize = 12f
                                            setTextColor(theme.textPrimary)
                                            setPadding(Ui.dp(this@MainActivity, 12f), Ui.dp(this@MainActivity, 10f), Ui.dp(this@MainActivity, 12f), Ui.dp(this@MainActivity, 10f))
                                            background = Ui.pill(theme.surfaceAlt, 8f, ctx = this@MainActivity)
                                            setOnClickListener {
                                                val shortName = name.substringBefore(",")
                                                toInput.setText(shortName)
                                                suggestionsContainer.visibility = View.GONE
                                                val pt = GeoPoint(lat, lon)
                                                selectedDestination = pt
                                                selectedDestinationName = shortName
                                                computeRoutesTo(pt, shortName)
                                                renderActivePage()
                                            }
                                        }
                                        suggestionsContainer.addView(item, LinearLayout.LayoutParams(-1, -2).apply {
                                            bottomMargin = Ui.dp(this@MainActivity, 4f)
                                        })
                                    }
                                }
                            }
                        } catch (_: Exception) {}
                    }
                }
                uiHandler.postDelayed(searchRunnable!!, 350L)
            }
        })

        topOverlay.addView(dualCard)
        root.addView(topOverlay)

        // Bottom Sheet Card
        val bottomSheet = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = Ui.topRounded(theme.surface, 24f, this@MainActivity)
            elevation = Ui.dp(this@MainActivity, 14f).toFloat()
            setPadding(Ui.dp(this@MainActivity, 18f), Ui.dp(this@MainActivity, 12f), Ui.dp(this@MainActivity, 18f), Ui.dp(this@MainActivity, 16f))
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.BOTTOM
            )
        }

        bottomSheet.addView(View(this).apply {
            background = Ui.pill(theme.stroke, 4f, ctx = this@MainActivity)
            layoutParams = LinearLayout.LayoutParams(Ui.dp(this@MainActivity, 40f), Ui.dp(this@MainActivity, 4f)).apply {
                gravity = Gravity.CENTER_HORIZONTAL
                bottomMargin = Ui.dp(this@MainActivity, 10f)
            }
        })

        if (routeOptions.isEmpty()) {
            val reportBtn = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER
                background = Ui.pill(theme.primary, 16f, ctx = this@MainActivity)
                setPadding(Ui.dp(this@MainActivity, 14f), Ui.dp(this@MainActivity, 11f), Ui.dp(this@MainActivity, 14f), Ui.dp(this@MainActivity, 11f))
                setOnClickListener { showReportChoiceDialog() }
            }
            reportBtn.addView(Ui.circleIconBadge(this, "camera", 26, theme.primaryDark, Color.WHITE))
            reportBtn.addView(TextView(this).apply {
                text = "Foto & Lapor Titik Jalan"
                textSize = 13.5f
                setTypeface(null, Typeface.BOLD)
                setTextColor(Color.WHITE)
                setPadding(Ui.dp(this@MainActivity, 8f), 0, 0, 0)
            })
            bottomSheet.addView(reportBtn)

            val categoryLegendRow = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply {
                    topMargin = Ui.dp(this@MainActivity, 10f)
                }
            }

            val legends = listOf(
                "Gelap" to "report_gelap",
                "Rawan" to "report_rawan",
                "Sepi" to "report_sepi",
                "Jalan Rusak" to "report_rusak"
            )

            legends.forEachIndexed { idx, (catName, iconName) ->
                val tint = Ui.reportColor(catName)
                val bgC = theme.primarySoft

                val box = LinearLayout(this).apply {
                    orientation = LinearLayout.VERTICAL
                    gravity = Gravity.CENTER
                    background = Ui.pill(theme.surfaceAlt, 12f, theme.stroke, 1f, this@MainActivity)
                    setPadding(Ui.dp(this@MainActivity, 4f), Ui.dp(this@MainActivity, 8f), Ui.dp(this@MainActivity, 4f), Ui.dp(this@MainActivity, 8f))
                    layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                        if (idx > 0) marginStart = Ui.dp(this@MainActivity, 6f)
                    }
                    setOnClickListener {
                        showDescriptionInputDialog(currentLocation, catName, hasPhoto = false)
                    }
                }
                box.addView(Ui.circleIconBadge(this, iconName, 28, bgC, tint, 0.6f))
                box.addView(TextView(this).apply {
                    text = catName
                    textSize = 10.5f
                    setTypeface(null, Typeface.BOLD)
                    setTextColor(theme.textPrimary)
                    gravity = Gravity.CENTER
                    maxLines = 1
                    ellipsize = TextUtils.TruncateAt.END
                    setPadding(0, Ui.dp(this@MainActivity, 4f), 0, 0)
                })
                categoryLegendRow.addView(box)
            }
            bottomSheet.addView(categoryLegendRow)
        } else {
            val cardsRow = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
            }
            routeOptions.forEachIndexed { idx, opt ->
                val isSel = selectedRouteIndex == idx
                val card = LinearLayout(this).apply {
                    orientation = LinearLayout.VERTICAL
                    background = Ui.pill(
                        if (isSel) theme.primarySoft else theme.surfaceAlt,
                        16f,
                        if (isSel) theme.primary else theme.stroke,
                        if (isSel) 1.5f else 1f,
                        this@MainActivity
                    )
                    setPadding(Ui.dp(this@MainActivity, 12f), Ui.dp(this@MainActivity, 10f), Ui.dp(this@MainActivity, 12f), Ui.dp(this@MainActivity, 10f))
                    layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                        if (idx > 0) marginStart = Ui.dp(this@MainActivity, 8f)
                    }
                    setOnClickListener {
                        selectedRouteIndex = idx
                        renderActivePage()
                    }
                }
                val scoreColor = when {
                    opt.safetyScore >= 85 -> theme.primary
                    opt.safetyScore >= 70 -> theme.warning
                    else -> theme.danger
                }
                card.addView(TextView(this).apply {
                    text = opt.label
                    textSize = 12f
                    setTypeface(null, Typeface.BOLD)
                    setTextColor(theme.textPrimary)
                })
                card.addView(TextView(this).apply {
                    text = "Skor Aman: ${opt.safetyScore}/100"
                    textSize = 12.5f
                    setTypeface(null, Typeface.BOLD)
                    setTextColor(scoreColor)
                    setPadding(0, Ui.dp(this@MainActivity, 2f), 0, Ui.dp(this@MainActivity, 2f))
                })
                card.addView(TextView(this).apply {
                    text = "${formatDuration(opt.baseMinutes)} • ${String.format(Locale.US, "%.1f", opt.distanceKm)} km"
                    textSize = 11.5f
                    setTextColor(theme.textSecondary)
                })
                card.addView(TextView(this).apply {
                    text = opt.summary
                    textSize = 10.5f
                    setTextColor(theme.textMuted)
                    maxLines = 2
                    ellipsize = TextUtils.TruncateAt.END
                })
                cardsRow.addView(card)
            }
            bottomSheet.addView(cardsRow)

            val btnRow = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply {
                    topMargin = Ui.dp(this@MainActivity, 10f)
                }
            }

            val chosen = routeOptions[selectedRouteIndex.coerceIn(0, routeOptions.lastIndex)]
            val navBtn = TextView(this).apply {
                text = if (!isNavigating) "Mulai Perjalanan Aman" else "Tiba di Tujuan / Selesai"
                textSize = 13f
                setTypeface(null, Typeface.BOLD)
                setTextColor(Color.WHITE)
                gravity = Gravity.CENTER
                background = Ui.pill(if (!isNavigating) theme.primary else theme.primaryDark, 16f, ctx = this@MainActivity)
                setPadding(Ui.dp(this@MainActivity, 12f), Ui.dp(this@MainActivity, 11f), Ui.dp(this@MainActivity, 12f), Ui.dp(this@MainActivity, 11f))
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.5f)
                setOnClickListener {
                    if (!isNavigating) {
                        isNavigating = true
                        uiHandler.removeCallbacks(hazardRunnable)
                        uiHandler.post(hazardRunnable)
                        Toast.makeText(this@MainActivity, "Navigasi aman aktif (${chosen.label})", Toast.LENGTH_SHORT).show()
                        renderActivePage()
                    } else {
                        isNavigating = false
                        uiHandler.removeCallbacks(hazardRunnable)
                        tripHistory.add(
                            0,
                            TripRecord(
                                id = UUID.randomUUID().toString(),
                                destination = "$selectedDestinationName (${chosen.label})",
                                mode = travelMode,
                                distanceKm = chosen.distanceKm,
                                durationMin = chosen.baseMinutes,
                                safetyScore = chosen.safetyScore,
                                timestamp = System.currentTimeMillis()
                            )
                        )
                        saveTrips()
                        Toast.makeText(this@MainActivity, "Perjalanan selesai & tersimpan di Riwayat!", Toast.LENGTH_LONG).show()
                        renderActivePage()
                    }
                }
            }

            val smallReportBtn = TextView(this).apply {
                text = "Foto & Lapor"
                textSize = 12.5f
                setTypeface(null, Typeface.BOLD)
                setTextColor(theme.primary)
                gravity = Gravity.CENTER
                background = Ui.pill(theme.primarySoft, 16f, ctx = this@MainActivity)
                setPadding(Ui.dp(this@MainActivity, 10f), Ui.dp(this@MainActivity, 11f), Ui.dp(this@MainActivity, 10f), Ui.dp(this@MainActivity, 11f))
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                    marginStart = Ui.dp(this@MainActivity, 8f)
                }
                setOnClickListener { showReportChoiceDialog() }
            }

            btnRow.addView(navBtn)
            btnRow.addView(smallReportBtn)
            bottomSheet.addView(btnRow)
        }

        root.addView(bottomSheet)
        return root
    }

    // ==================== TAB 2: TANYA AI ====================

    private fun buildAiPage(theme: AppTheme): View {
        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            val topPad = (topInsetPx.takeIf { it > 0 } ?: Ui.dp(this@MainActivity, 28f)) + Ui.dp(this@MainActivity, 10f)
            setPadding(Ui.dp(this@MainActivity, 16f), topPad, Ui.dp(this@MainActivity, 16f), Ui.dp(this@MainActivity, 10f))
        }

        val head = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, 0, 0, Ui.dp(this@MainActivity, 10f))
        }
        head.addView(Ui.circleIconBadge(this, "ai", 42, theme.primary, Color.WHITE))
        val titleCol = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginStart = Ui.dp(this@MainActivity, 10f)
            }
        }
        titleCol.addView(TextView(this).apply {
            text = "SafeWay AI Assistant"
            textSize = 17f
            setTypeface(null, Typeface.BOLD)
            setTextColor(theme.textPrimary)
        })
        titleCol.addView(TextView(this).apply {
            text = "Tanya keamanan rute atau cek foto kondisi jalan"
            textSize = 12f
            setTextColor(theme.textSecondary)
        })
        head.addView(titleCol)
        col.addView(head)

        val quickScroll = HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
            setPadding(0, 0, 0, Ui.dp(this@MainActivity, 8f))
        }
        val quickRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        val prompts = listOf(
            "Jalur Keputih malam ini aman?",
            "Pos aman 24 jam dekat ITS?",
            "Tips berkendara lewat jalan gelap"
        )
        prompts.forEach { q ->
            quickRow.addView(TextView(this).apply {
                text = q
                textSize = 11.5f
                setTextColor(theme.primary)
                background = Ui.pill(theme.primarySoft, 16f, ctx = this@MainActivity)
                setPadding(Ui.dp(this@MainActivity, 12f), Ui.dp(this@MainActivity, 6f), Ui.dp(this@MainActivity, 12f), Ui.dp(this@MainActivity, 6f))
                layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                    marginEnd = Ui.dp(this@MainActivity, 6f)
                }
                setOnClickListener { sendAiQuestion(q, null) }
            })
        }
        quickScroll.addView(quickRow)
        col.addView(quickScroll)

        val chatScroll = ScrollView(this).apply {
            isVerticalScrollBarEnabled = false
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f)
        }
        val chatList = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, Ui.dp(this@MainActivity, 4f), 0, Ui.dp(this@MainActivity, 8f))
        }

        chatMessages.forEach { msg ->
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = if (msg.isUser) Gravity.END else Gravity.START
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply {
                    topMargin = Ui.dp(this@MainActivity, 6f)
                }
            }
            val bubble = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                background = Ui.pill(
                    if (msg.isUser) theme.primary else theme.surface,
                    18f,
                    if (msg.isUser) Color.TRANSPARENT else theme.stroke,
                    if (msg.isUser) 0f else 1f,
                    this@MainActivity
                )
                setPadding(Ui.dp(this@MainActivity, 14f), Ui.dp(this@MainActivity, 10f), Ui.dp(this@MainActivity, 14f), Ui.dp(this@MainActivity, 10f))
                layoutParams = LinearLayout.LayoutParams(Ui.dp(this@MainActivity, 275f), ViewGroup.LayoutParams.WRAP_CONTENT)
            }
            bubble.addView(TextView(this).apply {
                text = msg.text
                textSize = 13f
                setTextColor(if (msg.isUser) Color.WHITE else theme.textPrimary)
            })
            bubble.addView(TextView(this).apply {
                text = msg.time
                textSize = 10f
                setTextColor(if (msg.isUser) Color.parseColor("#D8F3DC") else theme.textMuted)
                gravity = Gravity.END
                setPadding(0, Ui.dp(this@MainActivity, 3f), 0, 0)
            })
            row.addView(bubble)
            chatList.addView(row)
        }
        chatScroll.addView(chatList)
        chatScroll.post { chatScroll.fullScroll(View.FOCUS_DOWN) }
        col.addView(chatScroll)

        val inputBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = Ui.pill(theme.surface, 24f, theme.stroke, 1f, this@MainActivity)
            setPadding(Ui.dp(this@MainActivity, 8f), Ui.dp(this@MainActivity, 6f), Ui.dp(this@MainActivity, 8f), Ui.dp(this@MainActivity, 6f))
        }

        val camBtn = Ui.circleIconBadge(this, "camera", 38, theme.primarySoft, theme.primary).apply {
            setOnClickListener { openCameraSafely("ai") }
        }

        val editText = EditText(this).apply {
            hint = "Tanya keamanan rute..."
            setHintTextColor(theme.textMuted)
            setTextColor(theme.textPrimary)
            textSize = 13.5f
            background = null
            setPadding(Ui.dp(this@MainActivity, 10f), Ui.dp(this@MainActivity, 6f), Ui.dp(this@MainActivity, 8f), Ui.dp(this@MainActivity, 6f))
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }

        val sendBtn = Ui.circleIconBadge(this, "send", 38, theme.primary, Color.WHITE).apply {
            setOnClickListener {
                val q = editText.text.toString().trim()
                if (q.isNotEmpty()) {
                    editText.setText("")
                    sendAiQuestion(q, null)
                }
            }
        }

        inputBar.addView(camBtn)
        inputBar.addView(editText)
        inputBar.addView(sendBtn)
        col.addView(inputBar)

        return col
    }

    private val thinkingText = "Sedang menganalisis kondisi jalan..."

    private fun contextSummary(): String =
        "Sensor cahaya HP saat ini: ${currentLux.toInt()} lux. " +
                "Total laporan sekitar ITS: ${reports.size} titik (${reports.joinToString { "${it.category}: ${it.title}" }}). " +
                "Pos aman: ${safeHavens.joinToString { it.name }}."

    private fun cleanMarkdown(text: String): String {
        return text
            .replace(Regex("\\*+"), "") // Hapus semua bintang (***, **, *)
            .replace(Regex("^#+\\s*", RegexOption.MULTILINE), "") // Hapus simbol header #
            .replace(Regex("`+"), "") // Hapus backtick
            .replace(Regex("~~"), "") // Hapus strikethrough
            .replace(Regex("^\\s*-\\s*", RegexOption.MULTILINE), "• ") // Ubah bullet markdown ke simbol bullet halus
            .trim()
    }

    private fun deliverAiReply(reply: String) {
        val idx = chatMessages.indexOfLast { it.text == thinkingText }
        if (idx >= 0) chatMessages.removeAt(idx)
        val cleanText = cleanMarkdown(reply)
        chatMessages.add(ChatMessage(cleanText, isUser = false, time = formatTime(System.currentTimeMillis())))
        if (activeTab == 2) renderActivePage()
    }

    private fun sendAiQuestion(question: String, photo: Bitmap?) {
        val nowStr = formatTime(System.currentTimeMillis())
        chatMessages.add(ChatMessage(question, isUser = true, time = nowStr))
        chatMessages.add(ChatMessage(thinkingText, isUser = false, time = nowStr))
        if (activeTab == 2) renderActivePage()

        GeminiClient.askSafetyAssistant(question, photo, contextSummary()) { reply ->
            deliverAiReply(reply)
        }
    }

    private fun handleCameraAiCheck(bitmap: Bitmap) {
        // 1) Analisis gelap/terang lokal, langsung tampil tanpa menunggu internet
        val local = SceneAnalyzer.analyze(bitmap, currentLux)
        val nowStr = formatTime(System.currentTimeMillis())
        chatMessages.add(ChatMessage("Tolong cek keamanan dan penerangan jalan pada foto ini.", isUser = true, time = nowStr))
        chatMessages.add(ChatMessage("Hasil awal di HP:\n${local.chatText()}", isUser = false, time = nowStr))
        chatMessages.add(ChatMessage(thinkingText, isUser = false, time = nowStr))
        activeTab = 2
        rebuildShell()

        // 2) Analisis keamanan lengkap oleh Gemini
        GeminiClient.analyzeRoadPhoto(bitmap, local.promptFacts(), contextSummary()) { reply ->
            deliverAiReply(reply)
        }
    }

    // ==================== TAB 3: LAPORAN (FEED SEKITAR) ====================

    private fun buildFeedPage(theme: AppTheme): View {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            val topPad = (topInsetPx.takeIf { it > 0 } ?: Ui.dp(this@MainActivity, 28f)) + Ui.dp(this@MainActivity, 10f)
            setPadding(Ui.dp(this@MainActivity, 16f), topPad, Ui.dp(this@MainActivity, 16f), 0)
        }

        val head = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val titleCol = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }
        titleCol.addView(TextView(this).apply {
            text = "Laporan Titik Sekitar"
            textSize = 19f
            setTypeface(null, Typeface.BOLD)
            setTextColor(theme.textPrimary)
        })
        titleCol.addView(TextView(this).apply {
            text = "Pantauan komunitas mahasiswa sekitar ITS"
            textSize = 12f
            setTextColor(theme.textSecondary)
        })

        val addBtn = TextView(this).apply {
            text = "+ Lapor"
            textSize = 12.5f
            setTypeface(null, Typeface.BOLD)
            setTextColor(Color.WHITE)
            background = Ui.pill(theme.primary, 18f, ctx = this@MainActivity)
            setPadding(Ui.dp(this@MainActivity, 14f), Ui.dp(this@MainActivity, 8f), Ui.dp(this@MainActivity, 14f), Ui.dp(this@MainActivity, 8f))
            setOnClickListener { showReportChoiceDialog() }
        }
        head.addView(titleCol)
        head.addView(addBtn)
        root.addView(head)

        val filterScroll = HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
            setPadding(0, Ui.dp(this@MainActivity, 12f), 0, Ui.dp(this@MainActivity, 10f))
        }
        val filterRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        listOf("Semua", "Gelap", "Sepi", "Rawan", "Jalan Rusak").forEach { cat ->
            val sel = reportFilter == cat
            filterRow.addView(TextView(this).apply {
                text = cat
                textSize = 12f
                setTypeface(null, if (sel) Typeface.BOLD else Typeface.NORMAL)
                setTextColor(if (sel) Color.WHITE else theme.textSecondary)
                background = Ui.pill(if (sel) theme.primary else theme.surface, 16f, theme.stroke, if (sel) 0f else 1f, this@MainActivity)
                setPadding(Ui.dp(this@MainActivity, 14f), Ui.dp(this@MainActivity, 7f), Ui.dp(this@MainActivity, 14f), Ui.dp(this@MainActivity, 7f))
                layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                    marginEnd = Ui.dp(this@MainActivity, 6f)
                }
                setOnClickListener {
                    reportFilter = cat
                    renderActivePage()
                }
            })
        }
        filterScroll.addView(filterRow)
        root.addView(filterScroll)

        val scroll = ScrollView(this).apply { isVerticalScrollBarEnabled = false }
        val list = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, 0, 0, Ui.dp(this@MainActivity, 20f))
        }

        val filtered = reports
            .filter { reportFilter == "Semua" || it.category.equals(reportFilter, ignoreCase = true) }
            .sortedBy { distanceMeters(currentLocation, GeoPoint(it.lat, it.lon)) }

        filtered.forEach { rep ->
            val distM = distanceMeters(currentLocation, GeoPoint(rep.lat, rep.lon)).toInt()
            val card = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                background = Ui.pill(theme.surface, 18f, theme.stroke, 1f, this@MainActivity)
                setPadding(Ui.dp(this@MainActivity, 14f), Ui.dp(this@MainActivity, 12f), Ui.dp(this@MainActivity, 14f), Ui.dp(this@MainActivity, 12f))
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply {
                    bottomMargin = Ui.dp(this@MainActivity, 10f)
                }
                setOnClickListener {
                    selectedDestination = GeoPoint(rep.lat, rep.lon)
                    selectedDestinationName = rep.title
                    activeTab = 1
                    rebuildShell()
                }
            }

            val badgeColor = if (rep.category == "Rawan") theme.dangerSoft else theme.primarySoft
            val iconTint = Ui.reportColor(rep.category)
            val reportIconType = when (rep.category) {
                "Gelap" -> "report_gelap"
                "Sepi" -> "report_sepi"
                "Rawan" -> "report_rawan"
                else -> "report_rusak"
            }
            card.addView(Ui.circleIconBadge(this, reportIconType, 44, badgeColor, iconTint, 0.58f))

            val infoCol = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                    marginStart = Ui.dp(this@MainActivity, 12f)
                }
            }
            infoCol.addView(TextView(this).apply {
                text = "${rep.category.uppercase()} • ${distM}m dari kamu"
                textSize = 10.5f
                setTypeface(null, Typeface.BOLD)
                setTextColor(iconTint)
            })
            infoCol.addView(TextView(this).apply {
                text = rep.title
                textSize = 14f
                setTypeface(null, Typeface.BOLD)
                setTextColor(theme.textPrimary)
            })
            infoCol.addView(TextView(this).apply {
                text = rep.description
                textSize = 12f
                setTextColor(theme.textSecondary)
            })

            val actionCol = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.END
            }

            val editBtn = TextView(this).apply {
                text = "Edit"
                textSize = 11f
                setTypeface(null, Typeface.BOLD)
                setTextColor(theme.primary)
                background = Ui.pill(theme.primarySoft, 10f, ctx = this@MainActivity)
                setPadding(Ui.dp(this@MainActivity, 8f), Ui.dp(this@MainActivity, 4f), Ui.dp(this@MainActivity, 8f), Ui.dp(this@MainActivity, 4f))
                setOnClickListener {
                    showEditReportDialog(rep)
                }
            }

            val deleteBtn = TextView(this).apply {
                text = "Hapus"
                textSize = 11f
                setTypeface(null, Typeface.BOLD)
                setTextColor(theme.danger)
                background = Ui.pill(theme.dangerSoft, 10f, ctx = this@MainActivity)
                setPadding(Ui.dp(this@MainActivity, 8f), Ui.dp(this@MainActivity, 4f), Ui.dp(this@MainActivity, 8f), Ui.dp(this@MainActivity, 4f))
                layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                    topMargin = Ui.dp(this@MainActivity, 4f)
                }
                setOnClickListener {
                    showLiquidGlassDialog("Hapus Laporan?") { container, dialog ->
                        val theme = Ui.palette(isDark)
                        container.addView(TextView(this@MainActivity).apply {
                            text = "Apakah Anda yakin ingin menghapus laporan ini?"
                            textSize = 13.5f
                            setTextColor(theme.textPrimary)
                            setPadding(0, 0, 0, Ui.dp(this@MainActivity, 12f))
                        })
                        val confirmBtn = TextView(this@MainActivity).apply {
                            text = "Ya, Hapus Laporan"
                            textSize = 13.5f
                            setTypeface(null, Typeface.BOLD)
                            setTextColor(Color.WHITE)
                            gravity = Gravity.CENTER
                            background = Ui.pill(theme.danger, 14f, ctx = this@MainActivity)
                            setPadding(Ui.dp(this@MainActivity, 14f), Ui.dp(this@MainActivity, 10f), Ui.dp(this@MainActivity, 14f), Ui.dp(this@MainActivity, 10f))
                            setOnClickListener {
                                reports.removeAll { r -> r.id == rep.id }
                                saveReports()
                                dialog.dismiss()
                                Toast.makeText(this@MainActivity, "Laporan berhasil dihapus!", Toast.LENGTH_SHORT).show()
                                renderActivePage()
                            }
                        }
                        container.addView(confirmBtn)
                    }
                }
            }

            actionCol.addView(editBtn)
            actionCol.addView(deleteBtn)

            card.addView(infoCol)
            card.addView(actionCol)
            list.addView(card)
        }

        scroll.addView(list)
        root.addView(scroll)
        return root
    }

    // ==================== TAB 4: PROFIL & RIWAYAT ====================

    private fun buildProfilePage(theme: AppTheme): View {
        val scroll = ScrollView(this).apply {
            isVerticalScrollBarEnabled = false
        }
        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            val topPad = (topInsetPx.takeIf { it > 0 } ?: Ui.dp(this@MainActivity, 28f)) + Ui.dp(this@MainActivity, 12f)
            setPadding(Ui.dp(this@MainActivity, 16f), topPad, Ui.dp(this@MainActivity, 16f), Ui.dp(this@MainActivity, 24f))
        }

        val profCard = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = Ui.pill(theme.surface, 20f, theme.stroke, 1f, this@MainActivity)
            setPadding(Ui.dp(this@MainActivity, 16f), Ui.dp(this@MainActivity, 16f), Ui.dp(this@MainActivity, 16f), Ui.dp(this@MainActivity, 16f))
        }
        profCard.addView(TextView(this).apply {
            text = ""
            textSize = 18f
            setTypeface(null, Typeface.BOLD)
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
            background = (if (profile().getBoolean("male", false)) AvatarDrawable(true) else Ui.FemaleAvatar())
            layoutParams = LinearLayout.LayoutParams(Ui.dp(this@MainActivity, 54f), Ui.dp(this@MainActivity, 54f))
        })
        val pInfo = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginStart = Ui.dp(this@MainActivity, 14f)
            }
        }
        pInfo.addView(TextView(this).apply {
            text = userName()
            textSize = 16.5f
            setTypeface(null, Typeface.BOLD)
            setTextColor(theme.textPrimary)
        })
        pInfo.addView(TextView(this).apply {
            text = "S1 Teknologi Informasi • ITS Surabaya"
            textSize = 12f
            setTextColor(theme.textSecondary)
        })
        profCard.setOnClickListener { editProfile() }
        profCard.addView(pInfo)
        col.addView(profCard)

        val settingsCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = Ui.pill(theme.surface, 20f, theme.stroke, 1f, this@MainActivity)
            setPadding(Ui.dp(this@MainActivity, 16f), Ui.dp(this@MainActivity, 14f), Ui.dp(this@MainActivity, 16f), Ui.dp(this@MainActivity, 14f))
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                topMargin = Ui.dp(this@MainActivity, 12f)
            }
        }
        settingsCard.addView(TextView(this).apply {
            text = "Pengaturan Keselamatan & Tampilan"
            textSize = 14f
            setTypeface(null, Typeface.BOLD)
            setTextColor(theme.textPrimary)
            setPadding(0, 0, 0, Ui.dp(this@MainActivity, 8f))
        })

        val sosRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, Ui.dp(this@MainActivity, 6f), 0, Ui.dp(this@MainActivity, 6f))
            setOnClickListener { showSosEditDialog() }
        }
        sosRow.addView(TextView(this).apply {
            text = "Kontak Darurat SOS"
            textSize = 13f
            setTextColor(theme.textSecondary)
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        })
        sosRow.addView(TextView(this).apply {
            text = "${if (emergencyContacts.isEmpty()) 2 else emergencyContacts.size} Kontak Kelola"
            textSize = 12.5f
            setTypeface(null, Typeface.BOLD)
            setTextColor(theme.primary)
        })
        settingsCard.addView(sosRow)

        val themeRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, Ui.dp(this@MainActivity, 8f), 0, Ui.dp(this@MainActivity, 4f))
        }
        themeRow.addView(TextView(this).apply {
            text = "Tema"
            textSize = 13f
            setTextColor(theme.textSecondary)
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        })
        listOf("auto" to "Otomatis", "light" to "Light", "dark" to "Dark").forEach { (key, label) ->
            val sel = themeMode == key
            themeRow.addView(TextView(this).apply {
                text = label
                textSize = 11.5f
                setTypeface(null, if (sel) Typeface.BOLD else Typeface.NORMAL)
                setTextColor(if (sel) Color.WHITE else theme.primary)
                background = Ui.pill(if (sel) theme.primary else theme.primarySoft, 12f, ctx = this@MainActivity)
                setPadding(Ui.dp(this@MainActivity, 10f), Ui.dp(this@MainActivity, 5f), Ui.dp(this@MainActivity, 10f), Ui.dp(this@MainActivity, 5f))
                layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                    marginStart = Ui.dp(this@MainActivity, 5f)
                }
                setOnClickListener {
                    themeMode = key
                    prefs.edit().putString("theme_mode", key).apply()
                    rebuildShell()
                }
            })
        }
        settingsCard.addView(themeRow)
        col.addView(settingsCard)

        col.addView(TextView(this).apply {
            text = "Riwayat Perjalanan Aman"
            textSize = 15.5f
            setTypeface(null, Typeface.BOLD)
            setTextColor(theme.textPrimary)
            setPadding(0, Ui.dp(this@MainActivity, 18f), 0, Ui.dp(this@MainActivity, 8f))
        })

        val periodRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, 0, 0, Ui.dp(this@MainActivity, 10f))
        }
        listOf("Hari Ini", "Minggu Ini", "Bulan Ini", "Semua").forEachIndexed { idx, period ->
            val sel = historyFilter == period
            periodRow.addView(TextView(this).apply {
                text = period
                textSize = 11.5f
                gravity = Gravity.CENTER
                setTypeface(null, if (sel) Typeface.BOLD else Typeface.NORMAL)
                setTextColor(if (sel) Color.WHITE else theme.textSecondary)
                background = Ui.pill(if (sel) theme.primary else theme.surface, 14f, theme.stroke, if (sel) 0f else 1f, this@MainActivity)
                setPadding(Ui.dp(this@MainActivity, 6f), Ui.dp(this@MainActivity, 7f), Ui.dp(this@MainActivity, 6f), Ui.dp(this@MainActivity, 7f))
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                    if (idx > 0) marginStart = Ui.dp(this@MainActivity, 6f)
                }
                setOnClickListener {
                    historyFilter = period
                    renderActivePage()
                }
            })
        }
        col.addView(periodRow)

        val now = System.currentTimeMillis()
        val dayMs = 86_400_000L
        val filteredTrips = tripHistory.filter {
            when (historyFilter) {
                "Hari Ini" -> now - it.timestamp <= dayMs
                "Minggu Ini" -> now - it.timestamp <= dayMs * 7
                "Bulan Ini" -> now - it.timestamp <= dayMs * 30
                else -> true
            }
        }

        val totalTrips = filteredTrips.size
        val totalDist = filteredTrips.sumOf { it.distanceKm }
        val avgScore = if (totalTrips > 0) filteredTrips.sumOf { it.safetyScore } / totalTrips else 0

        val statsRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                bottomMargin = Ui.dp(this@MainActivity, 10f)
            }
        }
        listOf(
            "$totalTrips" to "Perjalanan",
            "${String.format(Locale.US, "%.1f", totalDist)} km" to "Total Jarak",
            "$avgScore/100" to "Rata-rata Aman"
        ).forEachIndexed { idx, (big, sub) ->
            val box = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
                background = Ui.pill(theme.surface, 16f, theme.stroke, 1f, this@MainActivity)
                setPadding(Ui.dp(this@MainActivity, 8f), Ui.dp(this@MainActivity, 10f), Ui.dp(this@MainActivity, 8f), Ui.dp(this@MainActivity, 10f))
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                    if (idx > 0) marginStart = Ui.dp(this@MainActivity, 6f)
                }
            }
            box.addView(TextView(this).apply {
                text = big
                textSize = 15f
                setTypeface(null, Typeface.BOLD)
                setTextColor(theme.primary)
            })
            box.addView(TextView(this).apply {
                text = sub
                textSize = 11f
                setTextColor(theme.textSecondary)
            })
            statsRow.addView(box)
        }
        col.addView(statsRow)

        if (filteredTrips.isEmpty()) {
            col.addView(TextView(this).apply {
                text = "Belum ada riwayat perjalanan pada rentang $historyFilter."
                textSize = 12.5f
                setTextColor(theme.textMuted)
                gravity = Gravity.CENTER
                setPadding(0, Ui.dp(this@MainActivity, 16f), 0, Ui.dp(this@MainActivity, 16f))
            })
        } else {
            val fmt = SimpleDateFormat("dd MMM, HH:mm", Locale.forLanguageTag("id-ID"))
            filteredTrips.forEach { trip ->
                val item = LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    background = Ui.pill(theme.surface, 16f, theme.stroke, 1f, this@MainActivity)
                    setPadding(Ui.dp(this@MainActivity, 14f), Ui.dp(this@MainActivity, 11f), Ui.dp(this@MainActivity, 14f), Ui.dp(this@MainActivity, 11f))
                    layoutParams = LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT
                    ).apply {
                        bottomMargin = Ui.dp(this@MainActivity, 8f)
                    }
                }
                item.addView(Ui.circleIconBadge(this, "shield", 40, theme.primarySoft, theme.primary))
                val tCol = LinearLayout(this).apply {
                    orientation = LinearLayout.VERTICAL
                    layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                        marginStart = Ui.dp(this@MainActivity, 10f)
                    }
                }
                tCol.addView(TextView(this).apply {
                    text = trip.destination
                    textSize = 13.5f
                    setTypeface(null, Typeface.BOLD)
                    setTextColor(theme.textPrimary)
                })
                tCol.addView(TextView(this).apply {
                    text = "${trip.mode} • ${String.format(Locale.US, "%.1f", trip.distanceKm)} km • ${fmt.format(Date(trip.timestamp))}"
                    textSize = 11f
                    setTextColor(theme.textSecondary)
                })
                val scorePill = TextView(this).apply {
                    text = "${trip.safetyScore}"
                    textSize = 12f
                    setTypeface(null, Typeface.BOLD)
                    setTextColor(theme.primary)
                    background = Ui.pill(theme.primarySoft, 12f, ctx = this@MainActivity)
                    setPadding(Ui.dp(this@MainActivity, 10f), Ui.dp(this@MainActivity, 4f), Ui.dp(this@MainActivity, 10f), Ui.dp(this@MainActivity, 4f))
                }
                item.addView(tCol)
                item.addView(scorePill)
                col.addView(item)
            }
        }

        scroll.addView(col)
        return scroll
    }

    // ==================== MAP TILES, ROUTING & DIALOGS ====================

    private fun createCleanTileSource(dark: Boolean): XYTileSource {
        val mapTilerKey = Secrets.MAPTILER_KEY
        return if (mapTilerKey.isNotBlank() && !mapTilerKey.startsWith("ISI_")) {
            val style = if (dark) "streets-v2-dark" else "streets-v2"
            object : XYTileSource(
                "MapTiler_$style", 1, 19, 256, ".png",
                arrayOf("https://api.maptiler.com/maps/$style/256/")
            ) {
                override fun getTileURLString(pMapTileIndex: Long): String {
                    val z = MapTileIndex.getZoom(pMapTileIndex)
                    val x = MapTileIndex.getX(pMapTileIndex)
                    val y = MapTileIndex.getY(pMapTileIndex)
                    return "${baseUrl}$z/$x/$y.png?key=$mapTilerKey"
                }
            }
        } else {
            val style = if (dark) "dark_all" else "rastertiles/voyager"
            XYTileSource(
                "Carto_$style", 1, 19, 256, ".png",
                arrayOf(
                    "https://a.basemaps.cartocdn.com/$style/",
                    "https://b.basemaps.cartocdn.com/$style/",
                    "https://c.basemaps.cartocdn.com/$style/"
                )
            )
        }
    }

    private fun populateMarkersOn(map: MapView) {
        safeHavens.forEach { haven ->
            val m = Marker(map).apply {
                position = GeoPoint(haven.lat, haven.lon)
                title = haven.name
                snippet = haven.type
                icon = Ui.createMarkerDrawable(this@MainActivity, "shield", Color.parseColor("#1B4332"), 42, filled = true)
                setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_BOTTOM)
            }
            map.overlays.add(m)
        }

        reports.forEach { rep ->
            val iconType = when (rep.category) {
                "Gelap" -> "report_gelap"
                "Sepi" -> "report_sepi"
                "Rawan" -> "report_rawan"
                else -> "report_rusak"
            }
            val tint = Ui.reportColor(rep.category)
            val m = Marker(map).apply {
                position = GeoPoint(rep.lat, rep.lon)
                title = "[${rep.category}] ${rep.title}"
                snippet = rep.description
                icon = Ui.createMarkerDrawable(this@MainActivity, iconType, tint, 38)
                setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_BOTTOM)
            }
            map.overlays.add(m)
        }

        selectedDestination?.let { dest ->
            val destMarker = Marker(map).apply {
                position = dest
                title = "Tujuan: $selectedDestinationName"
                icon = Ui.createMarkerDrawable(this@MainActivity, "map", Color.parseColor("#E76F51"), 42)
                setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_BOTTOM)
            }
            map.overlays.add(destMarker)
        }
    }

    private fun drawActiveRoutesOn(map: MapView) {
        // rute terpilih digambar terakhir: biru dengan tepi putih
        routeOptions.indices.sortedBy { it == selectedRouteIndex }.forEach { idx ->
            val chosen = idx == selectedRouteIndex
            fun line(color: String, width: Float) = Polyline().apply {
                setPoints(routeOptions[idx].points)
                outlinePaint.color = Color.parseColor(color)
                outlinePaint.strokeWidth = width
                outlinePaint.strokeCap = android.graphics.Paint.Cap.ROUND
            }
            if (chosen) map.overlays.add(line("#FFFFFF", 22f))
            map.overlays.add(line(if (chosen) "#1565C0" else "#8A9A91", if (chosen) 13f else 8f))
        }
    }

    private fun computeRoutesTo(dest: GeoPoint, destName: String) {
        val midDirect = GeoPoint(
            (currentLocation.latitude + dest.latitude) / 2.0,
            (currentLocation.longitude + dest.longitude) / 2.0
        )
        val nearestHaven = safeHavens.minByOrNull { distanceMeters(midDirect, GeoPoint(it.lat, it.lon)) }
        val viaPoint = if (nearestHaven != null) GeoPoint(nearestHaven.lat, nearestHaven.lon) else midDirect

        val distDirectKm = (distanceMeters(currentLocation, dest) / 1000.0).coerceAtLeast(0.6)
        val distSafeKm = ((distanceMeters(currentLocation, viaPoint) + distanceMeters(viaPoint, dest)) / 1000.0).coerceAtLeast(distDirectKm + 0.3)

        // Fallback initial sementara sebelum OSRM merespons
        routeOptions = listOf(
            buildScoredOption("Rute 1 • Tercepat", listOf(currentLocation, midDirect, dest), distDirectKm, isSafe = false),
            buildScoredOption("Rute 2 • Via Pos Aman", listOf(currentLocation, viaPoint, dest), distSafeKm, isSafe = true)
        )
        selectedRouteIndex = 1

        val originSnapshot = originPoint ?: currentLocation
        bgExecutor.execute {
            try {
                // 1. Ambil Rute 1 (Tercepat: origin -> dest)
                val url1 = URL("https://router.project-osrm.org/route/v1/driving/" +
                        "${originSnapshot.longitude},${originSnapshot.latitude};" +
                        "${dest.longitude},${dest.latitude}?overview=full&geometries=geojson")
                val conn1 = (url1.openConnection() as HttpURLConnection).apply {
                    requestMethod = "GET"
                    setRequestProperty("User-Agent", "SafeWay-Android-App")
                    connectTimeout = 15000
                    readTimeout = 15000
                }
                var pts0 = listOf(originSnapshot, dest)
                var km0 = distDirectKm
                if (conn1.responseCode in 200..299) {
                    val json1 = JSONObject(conn1.inputStream.bufferedReader().use { it.readText() })
                    val routes0 = json1.optJSONArray("routes")
                    if (routes0 != null && routes0.length() > 0) {
                        val r0 = routes0.getJSONObject(0)
                        pts0 = parseGeoJsonCoords(r0.getJSONObject("geometry").getJSONArray("coordinates"))
                        km0 = r0.optDouble("distance", distDirectKm * 1000.0) / 1000.0
                    }
                }
                conn1.disconnect()

                // 2. Ambil Rute 2 (Via Pos Aman: origin -> viaPoint -> dest)
                val url2 = URL("https://router.project-osrm.org/route/v1/driving/" +
                        "${originSnapshot.longitude},${originSnapshot.latitude};" +
                        "${viaPoint.longitude},${viaPoint.latitude};" +
                        "${dest.longitude},${dest.latitude}?overview=full&geometries=geojson")
                val conn2 = (url2.openConnection() as HttpURLConnection).apply {
                    requestMethod = "GET"
                    setRequestProperty("User-Agent", "SafeWay-Android-App")
                    connectTimeout = 15000
                    readTimeout = 15000
                }
                var pts1 = listOf(originSnapshot, viaPoint, dest)
                var km1 = distSafeKm
                if (conn2.responseCode in 200..299) {
                    val json2 = JSONObject(conn2.inputStream.bufferedReader().use { it.readText() })
                    val routes1 = json2.optJSONArray("routes")
                    if (routes1 != null && routes1.length() > 0) {
                        val r1 = routes1.getJSONObject(0)
                        pts1 = parseGeoJsonCoords(r1.getJSONObject("geometry").getJSONArray("coordinates"))
                        km1 = r1.optDouble("distance", distSafeKm * 1000.0) / 1000.0
                    }
                }
                conn2.disconnect()

                val parsed = listOf(
                    buildScoredOption("Rute 1 • Tercepat", pts0, km0, isSafe = false),
                    buildScoredOption("Rute 2 • Via Pos Aman", pts1, km1, isSafe = true)
                )

                uiHandler.post {
                    if (selectedDestinationName == destName) {
                        routeOptions = parsed
                        if (activeTab == 1) renderActivePage()
                    }
                }
            } catch (e: Exception) {
                e.printStackTrace()
            }
        }
    }

    private fun parseGeoJsonCoords(coords: JSONArray): List<GeoPoint> {
        val list = mutableListOf<GeoPoint>()
        for (i in 0 until coords.length()) {
            val pair = coords.getJSONArray(i)
            list.add(GeoPoint(pair.getDouble(1), pair.getDouble(0)))
        }
        return list
    }

    private fun buildScoredOption(label: String, pts: List<GeoPoint>, distKm: Double, isSafe: Boolean): RouteOption {
        var score = if (isSafe) 92 else 74
        for (rep in reports) {
            val rp = GeoPoint(rep.lat, rep.lon)
            if (pts.any { distanceMeters(it, rp) < 180.0 }) {
                score -= when (rep.category) {
                    "Rawan" -> 12
                    "Gelap" -> 8
                    "Sepi" -> 6
                    else -> 4
                }
            }
        }
        score = score.coerceIn(45, 98)

        val speedKmh = when (travelMode) {
            "Jalan Kaki" -> 4.8
            "Sepeda" -> 13.5
            else -> 26.0
        }
        val mins = ((distKm / speedKmh) * 60.0).roundToInt().coerceAtLeast(3)
        val summary = if (isSafe) "Melewati pos satpam & minimarket terang" else "Jalur langsung terpendek"
        return RouteOption(label, pts, distKm, mins, score, summary, isSafe)
    }

    private fun checkHazardProximity(pos: GeoPoint) {
        if (!isNavigating) return
        val near = reports.firstOrNull { distanceMeters(pos, GeoPoint(it.lat, it.lon)) < 120.0 }
        val now = System.currentTimeMillis()
        if (near != null && now - lastVibrateMs > 15_000L) {
            lastVibrateMs = now
            try {
                val vib = getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    vib?.vibrate(VibrationEffect.createOneShot(350, VibrationEffect.DEFAULT_AMPLITUDE))
                } else {
                    @Suppress("DEPRECATION")
                    vib?.vibrate(350)
                }
            } catch (_: SecurityException) {
                // Izin VIBRATE belum ada di manifest
            }
            uiHandler.post {
                Toast.makeText(this, "Perhatian: mendekati area ${near.category} (${near.title})", Toast.LENGTH_SHORT).show()
            }
        }
    }

    private var originText = ""
    private var originPoint: GeoPoint? = null

    @Suppress("DEPRECATION")
    private fun searchRoute(from: String, to: String) {
        if (to.isEmpty()) {
            Toast.makeText(this, "Isi tujuan dulu", Toast.LENGTH_SHORT).show()
            return
        }
        val knownDest = selectedDestination?.takeIf { to == selectedDestinationName }
        bgExecutor.execute {
            fun find(q: String): GeoPoint? =
                quickDestinations.firstOrNull { it.first.equals(q, true) }?.third ?: try {
                    android.location.Geocoder(this).getFromLocationName("$q, Surabaya", 1)
                        ?.firstOrNull()?.let { GeoPoint(it.latitude, it.longitude) }
                } catch (e: Exception) {
                    null
                }
            val useGps = from.isEmpty() || from.equals("Lokasi Saat Ini", true)
            val start = if (useGps) null else find(from)
            val end = knownDest ?: find(to)
            uiHandler.post {
                if (end == null || (!useGps && start == null)) {
                    Toast.makeText(this, "Lokasi tidak ditemukan, coba nama yang lebih lengkap", Toast.LENGTH_SHORT).show()
                } else {
                    originText = from
                    originPoint = start
                    selectedDestination = end
                    selectedDestinationName = to
                    computeRoutesTo(end, to)
                }
            }
        }
    }

    private fun showLiquidGlassDialog(title: String, buildContent: (LinearLayout, AlertDialog) -> Unit) {
        val theme = Ui.palette(isDark)
        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = android.graphics.drawable.GradientDrawable(
                android.graphics.drawable.GradientDrawable.Orientation.TL_BR,
                if (isDark) intArrayOf(Color.parseColor("#E61E3A2D"), Color.parseColor("#CC0F1A14"))
                else intArrayOf(Color.parseColor("#F2FFFFFF"), Color.parseColor("#D9D8F3DC"))
            ).apply {
                cornerRadius = Ui.dp(this@MainActivity, 32f).toFloat()
                setStroke(Ui.dp(this@MainActivity, 1f), Color.parseColor("#8052B788"))
            }
            setPadding(Ui.dp(this@MainActivity, 20f), Ui.dp(this@MainActivity, 18f), Ui.dp(this@MainActivity, 20f), Ui.dp(this@MainActivity, 20f))
        }

        container.addView(TextView(this).apply {
            text = title
            textSize = 18f
            setTypeface(null, Typeface.BOLD)
            setTextColor(theme.textPrimary)
            setPadding(0, 0, 0, Ui.dp(this@MainActivity, 14f))
        })

        val dialog = AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_NoActionBar)
            .setView(container)
            .create()

        dialog.window?.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))

        buildContent(container, dialog)
        Fx.fonts(container)
        dialog.show()
        dialog.window?.setGravity(Gravity.BOTTOM)
        dialog.window?.setLayout(-1, -2)
        Fx.enter(container)
    }

    private fun showReportChoiceDialog() {
        val targetPoint = selectedDestination ?: currentLocation
        showLiquidGlassDialog("Lapor Kondisi Jalan") { container, dialog ->
            val theme = Ui.palette(isDark)
            val btn1 = TextView(this).apply {
                text = "Ambil Foto Jalan + Lapor AI"
                textSize = 14f
                setTypeface(null, Typeface.BOLD)
                setTextColor(Color.WHITE)
                background = Ui.pill(theme.primary, 16f, ctx = this@MainActivity)
                setPadding(Ui.dp(this@MainActivity, 16f), Ui.dp(this@MainActivity, 12f), Ui.dp(this@MainActivity, 16f), Ui.dp(this@MainActivity, 12f))
                gravity = Gravity.CENTER
                setOnClickListener {
                    dialog.dismiss()
                    openCameraSafely("report")
                }
            }
            val btn2 = TextView(this).apply {
                text = "Lapor Cepat di Lokasi Ini"
                textSize = 14f
                setTypeface(null, Typeface.BOLD)
                setTextColor(theme.textPrimary)
                background = Ui.pill(theme.surfaceAlt, 16f, theme.stroke, 1f, this@MainActivity)
                setPadding(Ui.dp(this@MainActivity, 16f), Ui.dp(this@MainActivity, 12f), Ui.dp(this@MainActivity, 16f), Ui.dp(this@MainActivity, 12f))
                gravity = Gravity.CENTER
                layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                    topMargin = Ui.dp(this@MainActivity, 10f)
                }
                setOnClickListener {
                    dialog.dismiss()
                    showCategoryDialog(targetPoint, hasPhoto = false)
                }
            }
            val btn3 = TextView(this).apply {
                text = "Pilih Titik Lokasi di Peta"
                textSize = 14f
                setTypeface(null, Typeface.BOLD)
                setTextColor(theme.primary)
                background = Ui.pill(theme.primarySoft, 16f, theme.stroke, 1f, this@MainActivity)
                setPadding(Ui.dp(this@MainActivity, 16f), Ui.dp(this@MainActivity, 12f), Ui.dp(this@MainActivity, 16f), Ui.dp(this@MainActivity, 12f))
                gravity = Gravity.CENTER
                layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                    topMargin = Ui.dp(this@MainActivity, 10f)
                }
                setOnClickListener {
                    dialog.dismiss()
                    activeTab = 1
                    rebuildShell()
                    Toast.makeText(this@MainActivity, "Ketuk tahan (long press) titik lokasi di peta yang ingin dilaporkan!", Toast.LENGTH_LONG).show()
                }
            }
            container.addView(btn1)
            container.addView(btn2)
            container.addView(btn3)
        }
    }

    private fun showCategoryDialog(point: GeoPoint, hasPhoto: Boolean) {
        val cats = listOf("Gelap", "Sepi", "Rawan", "Jalan Rusak")
        val catLabels = listOf("Gelap (PJU Mati)", "Sepi (Minim Aktivitas)", "Rawan (Waspada)", "Jalan Rusak / Berlubang")
        val icons = listOf("report_gelap", "report_sepi", "report_rawan", "report_rusak")

        showLiquidGlassDialog("Pilih Kategori Titik Laporan") { container, dialog ->
            val theme = Ui.palette(isDark)
            cats.forEachIndexed { idx, cat ->
                val row = LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    background = Ui.pill(theme.surface, 14f, theme.stroke, 1f, this@MainActivity)
                    setPadding(Ui.dp(this@MainActivity, 12f), Ui.dp(this@MainActivity, 10f), Ui.dp(this@MainActivity, 12f), Ui.dp(this@MainActivity, 10f))
                    layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                        bottomMargin = Ui.dp(this@MainActivity, 8f)
                    }
                    setOnClickListener {
                        dialog.dismiss()
                        showDescriptionInputDialog(point, cat, hasPhoto)
                    }
                }
                val tint = Ui.reportColor(cat)
                val bgC = theme.primarySoft
                row.addView(Ui.circleIconBadge(this, icons[idx], 36, bgC, tint, 0.6f))
                row.addView(TextView(this).apply {
                    text = catLabels[idx]
                    textSize = 14f
                    setTypeface(null, Typeface.BOLD)
                    setTextColor(theme.textPrimary)
                    layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                        marginStart = Ui.dp(this@MainActivity, 12f)
                    }
                })
                container.addView(row)
            }
        }
    }

    private fun showDescriptionInputDialog(point: GeoPoint, cat: String, hasPhoto: Boolean) {
        showLiquidGlassDialog("Detail Laporan ($cat)") { container, dialog ->
            val theme = Ui.palette(isDark)
            val input = EditText(this).apply {
                hint = "Keterangan singkat (mis. Lampu jalan mati depan gang)"
                textSize = 14f
                setTextColor(theme.textPrimary)
                setHintTextColor(theme.textMuted)
                background = Ui.pill(theme.surfaceAlt, 14f, theme.stroke, 1f, this@MainActivity)
                setPadding(Ui.dp(this@MainActivity, 14f), Ui.dp(this@MainActivity, 12f), Ui.dp(this@MainActivity, 14f), Ui.dp(this@MainActivity, 12f))
            }
            container.addView(input)

            val submitBtn = TextView(this).apply {
                text = "Kirim Laporan"
                textSize = 14f
                setTypeface(null, Typeface.BOLD)
                setTextColor(Color.WHITE)
                background = Ui.pill(theme.primary, 16f, ctx = this@MainActivity)
                setPadding(Ui.dp(this@MainActivity, 16f), Ui.dp(this@MainActivity, 12f), Ui.dp(this@MainActivity, 16f), Ui.dp(this@MainActivity, 12f))
                gravity = Gravity.CENTER
                layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                    topMargin = Ui.dp(this@MainActivity, 14f)
                }
                setOnClickListener {
                    val note = input.text.toString().trim().ifEmpty {
                        if (hasPhoto) "Dilaporkan dengan bukti foto kamera." else "Dilaporkan dari lokasi pengguna."
                    }
                    dialog.dismiss()
                    addReport(point, cat, note)
                }
            }
            container.addView(submitBtn)
        }
    }

    private fun addReport(point: GeoPoint, cat: String, note: String) {
        val newRep = Report(
            id = UUID.randomUUID().toString(),
            category = cat,
            title = "Titik $cat Sekitar ITS",
            description = note,
            lat = point.latitude,
            lon = point.longitude,
            timestamp = System.currentTimeMillis()
        )
        reports.add(0, newRep)
        saveReports()
        Toast.makeText(this, "Laporan $cat berhasil ditambahkan ke peta!", Toast.LENGTH_SHORT).show()

        // Pindahkan ke Peta dan langsung pusatkan kamera ke titik laporan baru
        selectedDestination = point
        selectedDestinationName = "Titik Lapor: $cat"
        activeTab = 1
        rebuildShell()
    }

    private fun showEditReportDialog(rep: Report) {
        showLiquidGlassDialog("Edit Laporan") { container, dialog ->
            val theme = Ui.palette(isDark)

            var selectedCat = rep.category
            val catRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            val cats = listOf("Gelap", "Sepi", "Rawan", "Jalan Rusak")

            cats.forEach { c ->
                val isSel = selectedCat == c
                val catBtn = TextView(this).apply {
                    text = c
                    textSize = 11f
                    setTypeface(null, if (isSel) Typeface.BOLD else Typeface.NORMAL)
                    setTextColor(if (isSel) Color.WHITE else theme.primary)
                    background = Ui.pill(if (isSel) theme.primary else theme.primarySoft, 10f, ctx = this@MainActivity)
                    setPadding(Ui.dp(this@MainActivity, 8f), Ui.dp(this@MainActivity, 6f), Ui.dp(this@MainActivity, 8f), Ui.dp(this@MainActivity, 6f))
                    layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                        marginEnd = Ui.dp(this@MainActivity, 4f)
                    }
                    setOnClickListener {
                        selectedCat = c
                        dialog.dismiss()
                        showEditReportDialog(Report(rep.id, selectedCat, "Titik $selectedCat Sekitar ITS", rep.description, rep.lat, rep.lon, rep.timestamp))
                    }
                }
                catRow.addView(catBtn)
            }
            container.addView(catRow)

            val input = EditText(this).apply {
                setText(rep.description)
                textSize = 13.5f
                setTextColor(theme.textPrimary)
                setHintTextColor(theme.textMuted)
                background = Ui.pill(theme.surfaceAlt, 14f, theme.stroke, 1f, this@MainActivity)
                setPadding(Ui.dp(this@MainActivity, 12f), Ui.dp(this@MainActivity, 10f), Ui.dp(this@MainActivity, 12f), Ui.dp(this@MainActivity, 10f))
                layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                    topMargin = Ui.dp(this@MainActivity, 10f)
                }
            }
            container.addView(input)

            val saveBtn = TextView(this).apply {
                text = "Simpan Perubahan"
                textSize = 13.5f
                setTypeface(null, Typeface.BOLD)
                setTextColor(Color.WHITE)
                gravity = Gravity.CENTER
                background = Ui.pill(theme.primary, 16f, ctx = this@MainActivity)
                setPadding(Ui.dp(this@MainActivity, 14f), Ui.dp(this@MainActivity, 11f), Ui.dp(this@MainActivity, 14f), Ui.dp(this@MainActivity, 11f))
                layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                    topMargin = Ui.dp(this@MainActivity, 14f)
                }
                setOnClickListener {
                    val newNote = input.text.toString().trim()
                    val idx = reports.indexOfFirst { r -> r.id == rep.id }
                    if (idx >= 0) {
                        reports[idx] = Report(
                            id = rep.id,
                            category = selectedCat,
                            title = "Titik $selectedCat Sekitar ITS",
                            description = newNote.ifEmpty { rep.description },
                            lat = rep.lat,
                            lon = rep.lon,
                            timestamp = rep.timestamp
                        )
                        saveReports()
                        dialog.dismiss()
                        Toast.makeText(this@MainActivity, "Laporan berhasil diperbarui!", Toast.LENGTH_SHORT).show()
                        renderActivePage()
                    }
                }
            }
            container.addView(saveBtn)
        }
    }



    private fun showDestinationPickerDialog() {
        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(Ui.dp(this@MainActivity, 20f), Ui.dp(this@MainActivity, 16f), Ui.dp(this@MainActivity, 20f), Ui.dp(this@MainActivity, 8f))
        }

        val input = EditText(this).apply {
            hint = "Ketik nama tempat/alamat (cth: Tunjungan Plaza, ITS)..."
            textSize = 15f
            setPadding(Ui.dp(this@MainActivity, 12f), Ui.dp(this@MainActivity, 12f), Ui.dp(this@MainActivity, 12f), Ui.dp(this@MainActivity, 12f))
        }
        layout.addView(input)

        val hint = TextView(this).apply {
            text = "Atau pilih lokasi cepat di bawah / ketuk langsung pada peta."
            textSize = 12f
            setTextColor(Color.parseColor("#666666"))
            setPadding(0, Ui.dp(this@MainActivity, 8f), 0, Ui.dp(this@MainActivity, 12f))
        }
        layout.addView(hint)

        val quickNames = quickDestinations.map { it.first }.toTypedArray()

        AlertDialog.Builder(this)
            .setTitle("Pilih Tujuan Bebas (Cari / Peta)")
            .setView(layout)
            .setPositiveButton("Cari") { _, _ ->
                val query = input.text.toString().trim()
                if (query.isNotEmpty()) {
                    searchLocationQuery(query)
                }
            }
            .setItems(quickNames) { _, idx ->
                val (name, _, pt) = quickDestinations[idx]
                selectedDestination = pt
                selectedDestinationName = name
                computeRoutesTo(pt, name)
                renderActivePage()
            }
            .setNegativeButton("Batal", null)
            .show()
    }

    private fun searchLocationQuery(query: String) {
        val loading = AlertDialog.Builder(this)
            .setTitle("Mencari lokasi...")
            .setMessage("Menemukan koordinat untuk \"$query\"")
            .setCancelable(false)
            .show()

        bgExecutor.execute {
            try {
                val encoded = URLEncoder.encode(query, "UTF-8")
                val url = URL("https://nominatim.openstreetmap.org/search?format=json&q=$encoded&limit=1")
                val conn = (url.openConnection() as HttpURLConnection).apply {
                    requestMethod = "GET"
                    setRequestProperty("User-Agent", "SafeWay-Android-App")
                    connectTimeout = 15000
                    readTimeout = 15000
                }
                var found: Triple<Double, Double, String>? = null
                if (conn.responseCode in 200..299) {
                    val raw = conn.inputStream.bufferedReader().use { it.readText() }
                    val arr = JSONArray(raw)
                    if (arr.length() > 0) {
                        val obj = arr.getJSONObject(0)
                        val lat = obj.getDouble("lat")
                        val lon = obj.getDouble("lon")
                        val fullName = obj.optString("display_name", query)
                        val shortName = fullName.substringBefore(",")
                        found = Triple(lat, lon, shortName)
                    }
                }
                conn.disconnect()

                uiHandler.post {
                    loading.dismiss()
                    if (found != null) {
                        val pt = GeoPoint(found.first, found.second)
                        selectedDestination = pt
                        selectedDestinationName = found.third
                        computeRoutesTo(pt, found.third)
                        renderActivePage()
                        Toast.makeText(this, "Tujuan: ${found.third}", Toast.LENGTH_SHORT).show()
                    } else {
                        Toast.makeText(this, "Lokasi \"$query\" tidak ditemukan. Coba ketuk langsung pada peta.", Toast.LENGTH_LONG).show()
                    }
                }
            } catch (e: Exception) {
                uiHandler.post {
                    loading.dismiss()
                    Toast.makeText(this, "Gagal mencari: ${e.localizedMessage ?: "koneksi bermasalah"}", Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    private fun loadEmergencyContacts() {
        emergencyContacts.clear()
        val jsonStr = prefs.getString("sos_contacts_json", null)
        if (jsonStr != null) {
            try {
                val arr = JSONArray(jsonStr)
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    emergencyContacts.add(
                        EmergencyContact(
                            o.getString("id"),
                            o.getString("name"),
                            o.getString("phone")
                        )
                    )
                }
            } catch (_: Exception) {}
        }
        if (emergencyContacts.isEmpty()) {
            emergencyContacts.addAll(
                listOf(
                    EmergencyContact(UUID.randomUUID().toString(), "Layanan Darurat 112", "112"),
                    EmergencyContact(UUID.randomUUID().toString(), "Pos Satpam Utama ITS", "0315994251")
                )
            )
            saveEmergencyContacts()
        }
    }

    private fun saveEmergencyContacts() {
        val arr = JSONArray()
        emergencyContacts.forEach {
            arr.put(
                JSONObject()
                    .put("id", it.id)
                    .put("name", it.name)
                    .put("phone", it.phone)
            )
        }
        prefs.edit().putString("sos_contacts_json", arr.toString()).apply()
    }

    private fun showSosEditDialog() {
        triggerSos()
    }

    private fun triggerSos() {
        if (emergencyContacts.isEmpty()) loadEmergencyContacts()

        showLiquidGlassDialog("Kontak Darurat SOS") { container, dialog ->
            val theme = Ui.palette(isDark)

            val scroll = ScrollView(this).apply {
                isVerticalScrollBarEnabled = false
                layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(this@MainActivity, 220f))
            }
            val list = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }

            fun renderList() {
                list.removeAllViews()
                emergencyContacts.forEach { contact ->
                    val row = LinearLayout(this).apply {
                        orientation = LinearLayout.HORIZONTAL
                        gravity = Gravity.CENTER_VERTICAL
                        background = Ui.pill(theme.surfaceAlt, 14f, theme.stroke, 1f, this@MainActivity)
                        setPadding(Ui.dp(this@MainActivity, 12f), Ui.dp(this@MainActivity, 10f), Ui.dp(this@MainActivity, 12f), Ui.dp(this@MainActivity, 10f))
                        layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                            bottomMargin = Ui.dp(this@MainActivity, 8f)
                        }
                    }
                    row.addView(Ui.circleIconBadge(this, "locate", 36, theme.primarySoft, theme.primary, 0.55f))

                    val infoCol = LinearLayout(this).apply {
                        orientation = LinearLayout.VERTICAL
                        layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                            marginStart = Ui.dp(this@MainActivity, 10f)
                        }
                    }
                    infoCol.addView(TextView(this).apply {
                        text = contact.name
                        textSize = 13.5f
                        setTypeface(null, Typeface.BOLD)
                        setTextColor(theme.textPrimary)
                    })
                    infoCol.addView(TextView(this).apply {
                        text = contact.phone
                        textSize = 11.5f
                        setTextColor(theme.textSecondary)
                    })
                    row.addView(infoCol)

                    val callBtn = TextView(this).apply {
                        text = "Panggil"
                        textSize = 11.5f
                        setTypeface(null, Typeface.BOLD)
                        setTextColor(Color.WHITE)
                        background = Ui.pill(theme.primary, 12f, ctx = this@MainActivity)
                        setPadding(Ui.dp(this@MainActivity, 10f), Ui.dp(this@MainActivity, 6f), Ui.dp(this@MainActivity, 10f), Ui.dp(this@MainActivity, 6f))
                        setOnClickListener {
                            try {
                                val intent = Intent(Intent.ACTION_DIAL, Uri.parse("tel:${contact.phone}"))
                                startActivity(intent)
                            } catch (_: Exception) {
                                Toast.makeText(this@MainActivity, "Aplikasi telepon tidak tersedia di perangkat ini.", Toast.LENGTH_SHORT).show()
                            }
                        }
                    }
                    row.addView(callBtn)

                    if (emergencyContacts.size > 1) {
                        val delBtn = TextView(this).apply {
                            text = "Hapus"
                            textSize = 10.5f
                            setTextColor(theme.textMuted)
                            setPadding(Ui.dp(this@MainActivity, 8f), Ui.dp(this@MainActivity, 4f), Ui.dp(this@MainActivity, 2f), Ui.dp(this@MainActivity, 4f))
                            setOnClickListener {
                                emergencyContacts.remove(contact)
                                saveEmergencyContacts()
                                renderList()
                            }
                        }
                        row.addView(delBtn)
                    }
                    list.addView(row)
                }
            }

            renderList()
            scroll.addView(list)
            container.addView(scroll)

            val addContactBtn = TextView(this).apply {
                text = "+ Tambah Kontak Darurat"
                textSize = 13f
                setTypeface(null, Typeface.BOLD)
                setTextColor(theme.primary)
                gravity = Gravity.CENTER
                background = Ui.pill(theme.primarySoft, 16f, theme.stroke, 1f, this@MainActivity)
                setPadding(Ui.dp(this@MainActivity, 14f), Ui.dp(this@MainActivity, 10f), Ui.dp(this@MainActivity, 14f), Ui.dp(this@MainActivity, 10f))
                layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                    topMargin = Ui.dp(this@MainActivity, 10f)
                }
                setOnClickListener {
                    dialog.dismiss()
                    showAddEmergencyContactDialog()
                }
            }
            container.addView(addContactBtn)
        }
    }

    private fun showAddEmergencyContactDialog() {
        showLiquidGlassDialog("Tambah Kontak Darurat") { container, dialog ->
            val theme = Ui.palette(isDark)
            val nameInput = EditText(this).apply {
                hint = "Nama (mis. Pos Satpam / Orang Tua)"
                textSize = 13.5f
                setTextColor(theme.textPrimary)
                setHintTextColor(theme.textMuted)
                background = Ui.pill(theme.surfaceAlt, 14f, ctx = this@MainActivity)
                setPadding(Ui.dp(this@MainActivity, 12f), Ui.dp(this@MainActivity, 10f), Ui.dp(this@MainActivity, 12f), Ui.dp(this@MainActivity, 10f))
            }
            val phoneInput = EditText(this).apply {
                hint = "Nomor Telepon (mis. 08123456789)"
                textSize = 13.5f
                inputType = InputType.TYPE_CLASS_PHONE
                setTextColor(theme.textPrimary)
                setHintTextColor(theme.textMuted)
                background = Ui.pill(theme.surfaceAlt, 14f, ctx = this@MainActivity)
                setPadding(Ui.dp(this@MainActivity, 12f), Ui.dp(this@MainActivity, 10f), Ui.dp(this@MainActivity, 12f), Ui.dp(this@MainActivity, 10f))
                layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                    topMargin = Ui.dp(this@MainActivity, 8f)
                }
            }
            container.addView(nameInput)
            container.addView(phoneInput)

            val saveBtn = TextView(this).apply {
                text = "Simpan Kontak"
                textSize = 13.5f
                setTypeface(null, Typeface.BOLD)
                setTextColor(Color.WHITE)
                gravity = Gravity.CENTER
                background = Ui.pill(theme.primary, 16f, ctx = this@MainActivity)
                setPadding(Ui.dp(this@MainActivity, 14f), Ui.dp(this@MainActivity, 11f), Ui.dp(this@MainActivity, 14f), Ui.dp(this@MainActivity, 11f))
                layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                    topMargin = Ui.dp(this@MainActivity, 14f)
                }
                setOnClickListener {
                    val name = nameInput.text.toString().trim()
                    val phone = phoneInput.text.toString().trim()
                    if (name.isNotEmpty() && phone.isNotEmpty()) {
                        emergencyContacts.add(EmergencyContact(UUID.randomUUID().toString(), name, phone))
                        saveEmergencyContacts()
                        dialog.dismiss()
                        triggerSos()
                    } else {
                        Toast.makeText(this@MainActivity, "Isi nama dan nomor telepon", Toast.LENGTH_SHORT).show()
                    }
                }
            }
            container.addView(saveBtn)
        }
    }

    private fun distanceMeters(a: GeoPoint, b: GeoPoint): Double {
        val r = 6371000.0
        val dLat = Math.toRadians(b.latitude - a.latitude)
        val dLon = Math.toRadians(b.longitude - a.longitude)
        val sinLat = sin(dLat / 2)
        val sinLon = sin(dLon / 2)
        val h = sinLat * sinLat + cos(Math.toRadians(a.latitude)) * cos(Math.toRadians(b.latitude)) * sinLon * sinLon
        return 2 * r * atan2(sqrt(h), sqrt(1 - h))
    }

    private fun formatTime(ts: Long): String {
        return SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(ts))
    }
}

private fun formatDuration(totalMinutes: Int): String {
    val m = totalMinutes.coerceAtLeast(0)
    val days = m / 1440
    val hours = (m % 1440) / 60
    val mins = m % 60
    return when {
        days > 0 -> if (hours > 0) "$days hari $hours jam" else "$days hari"
        hours > 0 -> if (mins > 0) "$hours jam $mins mnt" else "$hours jam"
        else -> "$mins mnt"
    }
}