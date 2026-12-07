package com.example.safeway

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.ColorDrawable
import android.net.Uri
import android.os.Bundle
import android.os.VibrationEffect
import android.os.Vibrator
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.graphics.ColorUtils
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import org.json.JSONArray
import org.json.JSONObject
import org.osmdroid.config.Configuration
import org.osmdroid.events.MapEventsReceiver
import org.osmdroid.events.MapListener
import org.osmdroid.events.ScrollEvent
import org.osmdroid.events.ZoomEvent
import org.osmdroid.util.BoundingBox
import org.osmdroid.util.GeoPoint
import org.osmdroid.views.CustomZoomButtonsController
import org.osmdroid.views.MapView
import org.osmdroid.views.overlay.MapEventsOverlay
import org.osmdroid.views.overlay.Marker
import org.osmdroid.views.overlay.Overlay
import org.osmdroid.views.overlay.Polyline
import org.osmdroid.views.overlay.TilesOverlay
import org.osmdroid.views.overlay.mylocation.GpsMyLocationProvider
import org.osmdroid.views.overlay.mylocation.MyLocationNewOverlay
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

private const val MATCH = ViewGroup.LayoutParams.MATCH_PARENT
private const val WRAP = ViewGroup.LayoutParams.WRAP_CONTENT

data class Report(val lat: Double, val lon: Double, val category: String, val time: Long)
data class SafeHaven(val lat: Double, val lon: Double, val name: String, val type: String)
data class RawRoute(val points: List<GeoPoint>, val distanceM: Double, val durationS: Double, val tag: String = "")
data class ScoreResult(val score: Int, val nearby: Int, val safeHavensCount: Int, val counts: Map<String, Int>)
data class RouteOption(
    val points: List<GeoPoint>,
    val distanceM: Double,
    val durationS: Double,
    val score: Int,
    val nearby: Int,
    val safeHavensCount: Int,
    val counts: Map<String, Int>,
    val customTag: String = ""
)

class MainActivity : AppCompatActivity() {

    companion object {
        const val NOMINATIM_BASE = "https://nominatim.openstreetmap.org/search"
        val FOREST_GREEN = Color.parseColor("#15803D")
        val BRIGHT_GREEN = Color.parseColor("#22C55E")
        val MINT_SOFT = Color.parseColor("#DCFCE7")
        val MINT_BORDER = Color.parseColor("#86EFAC")
    }

    private lateinit var map: MapView
    private lateinit var uiLayer: FrameLayout
    private lateinit var topCard: LinearLayout
    private lateinit var btnBackHome: TextView
    private lateinit var ivLogo: ImageView
    private lateinit var tvTitle: TextView
    private lateinit var tvSubtitle: TextView
    private lateinit var tvSensor: TextView
    private lateinit var btnThemeToggle: TextView
    private lateinit var tabModeDrive: TextView
    private lateinit var tabModeWalk: TextView
    private lateinit var tabModeBike: TextView
    private lateinit var etOrigin: EditText
    private lateinit var etDestination: EditText
    private lateinit var btnSwap: TextView
    private lateinit var btnSearchGo: TextView
    private lateinit var chipKeputih: TextView
    private lateinit var chipGebang: TextView
    private lateinit var chipMulyosari: TextView
    private lateinit var chipGalaxy: TextView
    private lateinit var btnReport: TextView
    private lateinit var btnLocate: ImageView
    private lateinit var btnSos: TextView
    private lateinit var sheet: LinearLayout
    private lateinit var handle: View
    private lateinit var tvRoute: TextView
    private lateinit var tvHint: TextView
    private lateinit var routesBox: LinearLayout
    private lateinit var tvNote: TextView
    private lateinit var btnStartTrip: TextView
    private lateinit var activeTripPanel: LinearLayout
    private lateinit var tvActiveStatus: TextView
    private lateinit var tvActiveAlert: TextView
    private lateinit var btnEndTrip: TextView
    private lateinit var aiLoading: View
    private lateinit var tvAiLoading: TextView
    private lateinit var aiCard: LinearLayout
    private lateinit var tvAiTitle: TextView
    private lateinit var tvAi: TextView
    private lateinit var btnAi: TextView
    private lateinit var btnPhoto: TextView

    private var selectedTravelMode = "driving"
    private var isNightMapActive = false
    private var manualNightOverride: Boolean? = null
    private var currentLux: Float = 150f
    private var isNavigating = false
    private var currentDestLabel = "Tujuan Terpilih"
    private var currentOriginPoint = GeoPoint(-7.2797, 112.7975)
    private var currentOriginLabel = "Titik Awal"
    private var currentDestPoint: GeoPoint? = null
    private var lastAlertedReport: Report? = null
    private var lastRenderedZoomBucket = -1

    private var sensors: SafetySensors? = null
    private var sosDialog: AlertDialog? = null
    private var sosTimer: android.os.CountDownTimer? = null

    private var photoUri: Uri? = null
    private var photoPoint: GeoPoint? = null
    private var photoBusy = false

    private var myLocationOverlay: MyLocationNewOverlay? = null
    private var originMarker: Marker? = null
    private var destMarker: Marker? = null
    private val safeHavenMarkers = mutableListOf<Pair<SafeHaven, Marker>>()
    private val routeOverlays = mutableListOf<Overlay>()
    private var lastOptions: List<RouteOption> = emptyList()
    private var bestIndex = 0
    private var selectedRoute = 0
    private var aiToken = 0

    private val reports = mutableListOf<Report>()
    private val markers = mutableMapOf<Report, Marker>()

    private val safeHavens = listOf(
        SafeHaven(-7.2792, 112.7962, "Pos Satpam Utama ITS", "Pos Keamanan"),
        SafeHaven(-7.2858, 112.7982, "Indomaret Point Keputih 24J", "Minimarket 24 Jam"),
        SafeHaven(-7.2838, 112.7922, "Alfamart Gebang Lor 24J", "Minimarket 24 Jam"),
        SafeHaven(-7.2725, 112.7935, "RS Universitas Airlangga", "Fasilitas Kesehatan")
    )

    private val categories = arrayOf(
        "Jalan gelap (tanpa lampu)",
        "Sepi / minim keramaian",
        "Rawan kriminal",
        "Jalan rusak / berlubang"
    )

    private val prefs by lazy { getSharedPreferences("safeway_data", MODE_PRIVATE) }

    private val locationPermission =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            if (granted) setupLocation()
            else Toast.makeText(this, "Izin lokasi dibutuhkan untuk SafeWay", Toast.LENGTH_LONG).show()
        }

    private val takePhoto =
        registerForActivityResult(ActivityResultContracts.TakePicture()) { success ->
            val uri = photoUri
            if (success && uri != null) analyzePhoto(uri)
            else if (uri != null) Thread { deletePhoto(uri) }.start()
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)

        val osmdroidBasePath = File(cacheDir, "osmdroid")
        osmdroidBasePath.deleteRecursively()
        val osmdroidTileCache = File(osmdroidBasePath, "tiles").apply { mkdirs() }

        Configuration.getInstance().load(applicationContext, getSharedPreferences("osmdroid", MODE_PRIVATE))
        Configuration.getInstance().osmdroidBasePath = osmdroidBasePath
        Configuration.getInstance().osmdroidTileCache = osmdroidTileCache
        Configuration.getInstance().userAgentValue = "SafeWayApp/1.0 (tugas kuliah ITS Surabaya; Tiara)"

        Ui.init(this)
        setContentView(R.layout.activity_main)
        supportActionBar?.hide()
        WindowCompat.getInsetsController(window, window.decorView)?.isAppearanceLightStatusBars = true

        bindViews()
        styleUi()
        setupInsets()
        setupMap()
        setupActions()

        sensors = SafetySensors(
            this,
            onLight = { lux -> updateLight(lux) },
            onImpact = { startSos(true) }
        )

        loadReports()
        seedInitialReportsIfEmpty()
        reports.forEach { addMarker(it) }
        renderSafeHavenMarkers()
        placeDefaultOriginPin(currentOriginPoint, currentOriginLabel)
        refreshAllMarkerScales(map.zoomLevelDouble)

        if (ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION)
            == PackageManager.PERMISSION_GRANTED
        ) {
            setupLocation()
        } else {
            locationPermission.launch(Manifest.permission.ACCESS_FINE_LOCATION)
        }
    }

    private fun bindViews() {
        map = findViewById(R.id.map)
        uiLayer = findViewById(R.id.uiLayer)
        topCard = findViewById(R.id.topCard)
        btnBackHome = findViewById(R.id.btnBackHome)
        ivLogo = findViewById(R.id.ivLogo)
        tvTitle = findViewById(R.id.tvTitle)
        tvSubtitle = findViewById(R.id.tvSubtitle)
        tvSensor = findViewById(R.id.tvSensor)
        btnThemeToggle = findViewById(R.id.btnThemeToggle)
        tabModeDrive = findViewById(R.id.tabModeDrive)
        tabModeWalk = findViewById(R.id.tabModeWalk)
        tabModeBike = findViewById(R.id.tabModeBike)
        etOrigin = findViewById(R.id.etOrigin)
        etDestination = findViewById(R.id.etDestination)
        btnSwap = findViewById(R.id.btnSwap)
        btnSearchGo = findViewById(R.id.btnSearchGo)
        chipKeputih = findViewById(R.id.chipKeputih)
        chipGebang = findViewById(R.id.chipGebang)
        chipMulyosari = findViewById(R.id.chipMulyosari)
        chipGalaxy = findViewById(R.id.chipGalaxy)
        btnReport = findViewById(R.id.btnReport)
        btnLocate = findViewById(R.id.btnLocate)
        btnSos = findViewById(R.id.btnSos)
        sheet = findViewById(R.id.sheet)
        handle = findViewById(R.id.handle)
        tvRoute = findViewById(R.id.tvRoute)
        tvHint = findViewById(R.id.tvHint)
        routesBox = findViewById(R.id.routesBox)
        tvNote = findViewById(R.id.tvNote)
        btnStartTrip = findViewById(R.id.btnStartTrip)
        activeTripPanel = findViewById(R.id.activeTripPanel)
        tvActiveStatus = findViewById(R.id.tvActiveStatus)
        tvActiveAlert = findViewById(R.id.tvActiveAlert)
        btnEndTrip = findViewById(R.id.btnEndTrip)
        aiLoading = findViewById(R.id.aiLoading)
        tvAiLoading = findViewById(R.id.tvAiLoading)
        aiCard = findViewById(R.id.aiCard)
        tvAiTitle = findViewById(R.id.tvAiTitle)
        tvAi = findViewById(R.id.tvAi)
        btnAi = findViewById(R.id.btnAi)
        btnPhoto = findViewById(R.id.btnPhoto)
    }

    private fun styleUi() {
        topCard.background = Ui.round(Ui.WHITE, 22)
        topCard.elevation = Ui.dp(8).toFloat()

        btnBackHome.setTextColor(Ui.INK); Ui.bold(btnBackHome)
        btnBackHome.background = Ui.ripple(Ui.oval(Ui.CHIP))

        ivLogo.background = Ui.oval(FOREST_GREEN)
        ivLogo.setImageDrawable(Ui.icon(this, R.drawable.ic_shield, Ui.WHITE))
        tvTitle.setTextColor(Ui.INK); Ui.bold(tvTitle)
        tvSubtitle.setTextColor(Ui.SLATE); Ui.reg(tvSubtitle)
        tvSensor.setTextColor(Ui.SLATE); Ui.semi(tvSensor)
        tvSensor.background = Ui.round(Ui.CHIP, 12)

        btnThemeToggle.setTextColor(Ui.INK); Ui.semi(btnThemeToggle)
        btnThemeToggle.background = Ui.ripple(Ui.round(Ui.CHIP, 12))

        etOrigin.setTextColor(Ui.INK); etOrigin.setHintTextColor(Ui.SLATE)
        etOrigin.background = Ui.round(Ui.CHIP, 10)
        etDestination.setTextColor(Ui.INK); etDestination.setHintTextColor(Ui.SLATE)
        etDestination.background = Ui.round(Ui.WHITE, 10, FOREST_GREEN, 2)

        btnSwap.setTextColor(Ui.INK); Ui.bold(btnSwap)
        btnSwap.background = Ui.ripple(Ui.round(Ui.CHIP, 10))
        btnSearchGo.setTextColor(Color.WHITE); Ui.semi(btnSearchGo)
        btnSearchGo.background = Ui.ripple(Ui.round(FOREST_GREEN, 10), Color.parseColor("#33FFFFFF"))

        listOf(chipKeputih, chipGebang, chipMulyosari, chipGalaxy).forEach { chip ->
            chip.setTextColor(FOREST_GREEN); Ui.semi(chip)
            chip.background = Ui.ripple(Ui.round(MINT_SOFT, 10, MINT_BORDER, 1))
        }

        btnReport.background = Ui.ripple(Ui.round(Ui.WHITE, 24))
        btnReport.elevation = Ui.dp(6).toFloat()
        btnReport.setTextColor(Ui.INK); Ui.semi(btnReport)
        Ui.startIcon(btnReport, Ui.icon(this, R.drawable.ic_plus, Ui.INK), 16, 6)

        btnLocate.background = Ui.ripple(Ui.oval(Ui.WHITE))
        btnLocate.elevation = Ui.dp(6).toFloat()
        btnLocate.setImageDrawable(Ui.icon(this, R.drawable.ic_locate, Ui.INK))

        btnSos.background = Ui.ripple(Ui.oval(Ui.DANGER), Color.parseColor("#33FFFFFF"))
        btnSos.elevation = Ui.dp(6).toFloat()
        btnSos.setTextColor(Color.WHITE); Ui.bold(btnSos)

        sheet.background = Ui.topRound(Ui.WHITE, 28)
        sheet.elevation = Ui.dp(16).toFloat()
        handle.background = Ui.round(Ui.LINE, 2)
        tvRoute.setTextColor(Ui.INK); Ui.bold(tvRoute)
        tvHint.setTextColor(Ui.SLATE); Ui.reg(tvHint)
        tvNote.setTextColor(Ui.SLATE); Ui.reg(tvNote)
        tvAiLoading.setTextColor(Ui.SLATE); Ui.reg(tvAiLoading)

        btnStartTrip.setTextColor(Color.WHITE); Ui.bold(btnStartTrip)
        btnStartTrip.background = Ui.ripple(Ui.round(FOREST_GREEN, 14), Color.parseColor("#33FFFFFF"))

        activeTripPanel.background = Ui.round(MINT_SOFT, 16, FOREST_GREEN, 1)
        tvActiveStatus.setTextColor(FOREST_GREEN); Ui.bold(tvActiveStatus)
        tvActiveAlert.setTextColor(Ui.INK); Ui.reg(tvActiveAlert)
        btnEndTrip.setTextColor(Color.WHITE); Ui.bold(btnEndTrip)
        btnEndTrip.background = Ui.ripple(Ui.round(Ui.DANGER, 12), Color.parseColor("#33FFFFFF"))

        aiCard.background = Ui.round(Ui.BRAND_SOFT, 16)
        tvAiTitle.setTextColor(Ui.BRAND); Ui.semi(tvAiTitle)
        Ui.startIcon(tvAiTitle, Ui.icon(this, R.drawable.ic_spark, Ui.BRAND), 14, 6)
        tvAi.setTextColor(Ui.INK); Ui.reg(tvAi)

        btnAi.background = Ui.ripple(Ui.round(Ui.INK, 14), Color.parseColor("#33FFFFFF"))
        btnAi.setTextColor(Color.WHITE); Ui.semi(btnAi)
        Ui.startIcon(btnAi, Ui.icon(this, R.drawable.ic_spark, Color.WHITE), 16, 8)
        enableBtn(btnAi, false)

        btnPhoto.background = Ui.ripple(Ui.round(Ui.CHIP, 14))
        btnPhoto.setTextColor(Ui.INK); Ui.semi(btnPhoto)
        Ui.startIcon(btnPhoto, Ui.icon(this, R.drawable.ic_camera, Ui.INK), 16, 8)

        updateModeTabStyles()
    }

    private fun updateModeTabStyles() {
        val pairs = listOf(tabModeDrive to "driving", tabModeWalk to "foot", tabModeBike to "bike")
        pairs.forEach { (tv, mode) ->
            Ui.semi(tv)
            if (mode == selectedTravelMode) {
                if (isNightMapActive) {
                    tv.setTextColor(Color.parseColor("#86EFAC"))
                    tv.background = Ui.round(Color.parseColor("#14532D"), 12)
                } else {
                    tv.setTextColor(FOREST_GREEN)
                    tv.background = Ui.round(MINT_SOFT, 12)
                }
            } else {
                tv.setTextColor(if (isNightMapActive) Color.parseColor("#CBD5E1") else Ui.SLATE)
                tv.background = Ui.round(if (isNightMapActive) Color.parseColor("#1E293B") else Ui.CHIP, 12)
            }
        }
    }

    private fun setupInsets() {
        ViewCompat.setOnApplyWindowInsetsListener(uiLayer) { _, insets ->
            val b = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            uiLayer.setPadding(b.left, b.top, b.right, 0)
            sheet.setPadding(Ui.dp(18), Ui.dp(10), Ui.dp(18), Ui.dp(18) + b.bottom)
            insets
        }
    }

    private fun setupMap() {
        map.zoomController.setVisibility(CustomZoomButtonsController.Visibility.NEVER)
        map.setTileSource(
            org.osmdroid.tileprovider.tilesource.XYTileSource(
                "MapTilerStreets", 0, 20, 256, ".png?key=" + Secrets.MAPTILER_KEY,
                arrayOf("https://api.maptiler.com/maps/streets-v2/256/")
            )
        )
        map.maxZoomLevel = 19.0
        map.setMultiTouchControls(true)
        map.isTilesScaledToDpi = true

        applyDayMapFilter()
        map.controller.setZoom(16.0)
        map.controller.setCenter(GeoPoint(-7.2797, 112.7975))

        map.addMapListener(object : MapListener {
            override fun onScroll(event: ScrollEvent?): Boolean = false
            override fun onZoom(event: ZoomEvent?): Boolean {
                val z = event?.zoomLevel ?: map.zoomLevelDouble
                refreshAllMarkerScales(z)
                return false
            }
        })

        val receiver = object : MapEventsReceiver {
            override fun singleTapConfirmedHelper(p: GeoPoint?): Boolean {
                if (isNavigating) return true
                p?.let {
                    currentDestLabel = "Titik Peta"
                    etDestination.setText(String.format(Locale.US, "%.5f, %.5f", it.latitude, it.longitude))
                    setDestination(it, null)
                }
                return true
            }

            override fun longPressHelper(p: GeoPoint?): Boolean {
                p?.let { showCategoryDialog(it) }
                return true
            }
        }
        map.overlays.add(MapEventsOverlay(receiver))
    }

    private fun getMarkerScaleForZoom(zoom: Double): Float = when {
        zoom >= 16.5 -> 0.88f
        zoom >= 15.5 -> 0.72f
        zoom >= 14.5 -> 0.56f
        zoom >= 13.5 -> 0.44f
        else -> 0.34f
    }

    private fun refreshAllMarkerScales(zoom: Double) {
        val bucket = (zoom * 2).toInt()
        if (bucket == lastRenderedZoomBucket) return
        lastRenderedZoomBucket = bucket

        val scale = getMarkerScaleForZoom(zoom)
        val showLabels = zoom >= 15.3

        originMarker?.let {
            it.icon = createIllustratedOriginIcon(currentOriginLabel, scale, showLabels)
            it.setAnchor(Marker.ANCHOR_CENTER, if (showLabels) 0.56f else 0.88f)
        }
        destMarker?.let {
            it.icon = createIllustratedDestIcon(currentDestLabel, scale, showLabels)
            it.setAnchor(Marker.ANCHOR_CENTER, if (showLabels) 0.56f else 0.88f)
        }
        safeHavenMarkers.forEach { (haven, marker) ->
            marker.icon = createIllustratedSafeHavenIcon(haven, scale, showLabels)
            marker.setAnchor(Marker.ANCHOR_CENTER, if (showLabels) 0.55f else 0.85f)
        }
        markers.forEach { (report, marker) ->
            marker.icon = createIllustratedHazardIcon(report.category, scale)
            marker.setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_CENTER)
        }
        map.invalidate()
    }

    private fun applyDayMapFilter() {
        val cm = ColorMatrix()
        cm.setSaturation(0.35f)
        val lighten = ColorMatrix(
            floatArrayOf(
                0.96f, 0f, 0f, 0f, 8f,
                0f, 0.96f, 0f, 0f, 8f,
                0f, 0f, 0.96f, 0f, 8f,
                0f, 0f, 0f, 1f, 0f
            )
        )
        cm.postConcat(lighten)
        map.overlayManager.tilesOverlay.setColorFilter(ColorMatrixColorFilter(cm))
    }

    private fun applyThemeMode(enableNight: Boolean, manual: Boolean = false) {
        if (isNightMapActive == enableNight && !manual) return
        isNightMapActive = enableNight

        // Ubah warna status bar system icons agar terbaca kontras
        WindowCompat.getInsetsController(window, window.decorView)?.isAppearanceLightStatusBars = !enableNight

        if (enableNight) {
            val darkSurface = Color.parseColor("#0F172A")
            val darkCard = Color.parseColor("#1E293B")
            val darkBorder = Color.parseColor("#334155")
            val lightText = Color.parseColor("#F8FAFC")
            val mutedText = Color.parseColor("#94A3B8")

            map.overlayManager.tilesOverlay.setColorFilter(TilesOverlay.INVERT_COLORS)
            topCard.background = Ui.round(darkSurface, 22)
            sheet.background = Ui.topRound(darkSurface, 28)
            handle.background = Ui.round(darkBorder, 2)

            btnBackHome.setTextColor(lightText)
            btnBackHome.background = Ui.ripple(Ui.oval(darkCard))

            tvTitle.setTextColor(lightText)
            tvSubtitle.setTextColor(mutedText)
            tvRoute.setTextColor(lightText)
            tvHint.setTextColor(mutedText)
            tvNote.setTextColor(mutedText)
            tvAiLoading.setTextColor(mutedText)

            etOrigin.setTextColor(lightText); etOrigin.setHintTextColor(mutedText)
            etOrigin.background = Ui.round(darkCard, 10)
            etDestination.setTextColor(lightText); etDestination.setHintTextColor(mutedText)
            etDestination.background = Ui.round(darkCard, 10, BRIGHT_GREEN, 2)

            btnSwap.setTextColor(lightText)
            btnSwap.background = Ui.ripple(Ui.round(darkCard, 10))

            listOf(chipKeputih, chipGebang, chipMulyosari, chipGalaxy).forEach { chip ->
                chip.setTextColor(Color.parseColor("#86EFAC"))
                chip.background = Ui.ripple(Ui.round(Color.parseColor("#143326"), 10, Color.parseColor("#166534"), 1))
            }

            // Floating Action Buttons (Lapor Titik & Locate) -> Full Dark
            btnReport.background = Ui.ripple(Ui.round(darkCard, 24, darkBorder, 1))
            btnReport.setTextColor(lightText)
            Ui.startIcon(btnReport, Ui.icon(this, R.drawable.ic_plus, lightText), 16, 6)

            btnLocate.background = Ui.ripple(Ui.oval(darkCard))
            btnLocate.setImageDrawable(Ui.icon(this, R.drawable.ic_locate, lightText))

            // Panel Navigasi Aktif & Kartu AI -> Full Dark
            activeTripPanel.background = Ui.round(Color.parseColor("#143326"), 16, BRIGHT_GREEN, 1)
            tvActiveStatus.setTextColor(Color.parseColor("#86EFAC"))
            tvActiveAlert.setTextColor(lightText)

            aiCard.background = Ui.round(Color.parseColor("#1E1B4B"), 16, Color.parseColor("#4338CA"), 1)
            tvAiTitle.setTextColor(Color.parseColor("#A5B4FC"))
            Ui.startIcon(tvAiTitle, Ui.icon(this, R.drawable.ic_spark, Color.parseColor("#A5B4FC")), 14, 6)
            tvAi.setTextColor(lightText)

            // Tombol Bawah (Analisis AI & Foto & Lapor) -> Full Dark
            btnAi.background = Ui.ripple(Ui.round(darkCard, 14, darkBorder, 1), Color.parseColor("#33FFFFFF"))
            btnAi.setTextColor(lightText)
            Ui.startIcon(btnAi, Ui.icon(this, R.drawable.ic_spark, Color.parseColor("#A5B4FC")), 16, 8)

            btnPhoto.background = Ui.ripple(Ui.round(darkCard, 14, darkBorder, 1), Color.parseColor("#33FFFFFF"))
            btnPhoto.setTextColor(lightText)
            Ui.startIcon(btnPhoto, Ui.icon(this, R.drawable.ic_camera, lightText), 16, 8)

            btnThemeToggle.text = "Light"
            btnThemeToggle.setTextColor(darkSurface)
            btnThemeToggle.background = Ui.ripple(Ui.round(lightText, 12))
            if (manual) Toast.makeText(this, "Night Mode Aktif", Toast.LENGTH_SHORT).show()
        } else {
            applyDayMapFilter()
            topCard.background = Ui.round(Ui.WHITE, 22)
            sheet.background = Ui.topRound(Ui.WHITE, 28)
            handle.background = Ui.round(Ui.LINE, 2)

            btnBackHome.setTextColor(Ui.INK)
            btnBackHome.background = Ui.ripple(Ui.oval(Ui.CHIP))

            tvTitle.setTextColor(Ui.INK)
            tvSubtitle.setTextColor(Ui.SLATE)
            tvRoute.setTextColor(Ui.INK)
            tvHint.setTextColor(Ui.SLATE)
            tvNote.setTextColor(Ui.SLATE)
            tvAiLoading.setTextColor(Ui.SLATE)

            etOrigin.setTextColor(Ui.INK); etOrigin.setHintTextColor(Ui.SLATE)
            etOrigin.background = Ui.round(Ui.CHIP, 10)
            etDestination.setTextColor(Ui.INK); etDestination.setHintTextColor(Ui.SLATE)
            etDestination.background = Ui.round(Ui.WHITE, 10, FOREST_GREEN, 2)

            btnSwap.setTextColor(Ui.INK)
            btnSwap.background = Ui.ripple(Ui.round(Ui.CHIP, 10))

            listOf(chipKeputih, chipGebang, chipMulyosari, chipGalaxy).forEach { chip ->
                chip.setTextColor(FOREST_GREEN)
                chip.background = Ui.ripple(Ui.round(MINT_SOFT, 10, MINT_BORDER, 1))
            }

            btnReport.background = Ui.ripple(Ui.round(Ui.WHITE, 24))
            btnReport.setTextColor(Ui.INK)
            Ui.startIcon(btnReport, Ui.icon(this, R.drawable.ic_plus, Ui.INK), 16, 6)

            btnLocate.background = Ui.ripple(Ui.oval(Ui.WHITE))
            btnLocate.setImageDrawable(Ui.icon(this, R.drawable.ic_locate, Ui.INK))

            activeTripPanel.background = Ui.round(MINT_SOFT, 16, FOREST_GREEN, 1)
            tvActiveStatus.setTextColor(FOREST_GREEN)
            tvActiveAlert.setTextColor(Ui.INK)

            aiCard.background = Ui.round(Ui.BRAND_SOFT, 16)
            tvAiTitle.setTextColor(Ui.BRAND)
            Ui.startIcon(tvAiTitle, Ui.icon(this, R.drawable.ic_spark, Ui.BRAND), 14, 6)
            tvAi.setTextColor(Ui.INK)

            btnAi.background = Ui.ripple(Ui.round(Ui.INK, 14), Color.parseColor("#33FFFFFF"))
            btnAi.setTextColor(Color.WHITE)
            Ui.startIcon(btnAi, Ui.icon(this, R.drawable.ic_spark, Color.WHITE), 16, 8)

            btnPhoto.background = Ui.ripple(Ui.round(Ui.CHIP, 14))
            btnPhoto.setTextColor(Ui.INK)
            Ui.startIcon(btnPhoto, Ui.icon(this, R.drawable.ic_camera, Ui.INK), 16, 8)

            btnThemeToggle.text = "Night"
            btnThemeToggle.setTextColor(Ui.INK)
            btnThemeToggle.background = Ui.ripple(Ui.round(Ui.CHIP, 12))
            if (manual) Toast.makeText(this, "Light Mode Aktif", Toast.LENGTH_SHORT).show()
        }
        updateModeTabStyles()
        if (lastOptions.isNotEmpty()) renderRoutes()
        map.invalidate()
    }

    private fun setupActions() {
        btnBackHome.setOnClickListener {
            val intent = Intent(this, WelcomeActivity::class.java)
            startActivity(intent)
            overridePendingTransition(android.R.anim.fade_in, android.R.anim.fade_out)
            finish()
        }

        // Tekan lama judul SafeWay untuk melihat Legenda Peta
        tvTitle.setOnLongClickListener {
            showLegendDialog()
            true
        }

        btnThemeToggle.setOnClickListener {
            val next = !isNightMapActive
            manualNightOverride = next
            applyThemeMode(next, manual = true)
        }
        tabModeDrive.setOnClickListener { switchTravelMode("driving") }
        tabModeWalk.setOnClickListener { switchTravelMode("foot") }
        tabModeBike.setOnClickListener { switchTravelMode("bike") }

        btnSwap.setOnClickListener {
            val temp = etOrigin.text.toString()
            etOrigin.setText(etDestination.text.toString())
            etDestination.setText(temp)
        }
        btnSearchGo.setOnClickListener { executeTextRouting() }
        etDestination.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_SEARCH) {
                executeTextRouting()
                true
            } else false
        }

        chipKeputih.setOnClickListener { selectPreset("Keputih", GeoPoint(-7.2915, 112.8012)) }
        chipGebang.setOnClickListener { selectPreset("Gebang", GeoPoint(-7.2848, 112.7918)) }
        chipMulyosari.setOnClickListener { selectPreset("Mulyosari", GeoPoint(-7.2690, 112.7965)) }
        chipGalaxy.setOnClickListener { selectPreset("Galaxy Mall", GeoPoint(-7.2756, 112.7812)) }

        btnStartTrip.setOnClickListener { startActiveNavigation() }
        btnEndTrip.setOnClickListener { stopActiveNavigation() }

        btnReport.setOnClickListener {
            val loc = myLocationOverlay?.myLocation
            val pt = if (loc != null && loc.latitude < -6.0 && loc.latitude > -8.5) {
                GeoPoint(loc.latitude, loc.longitude)
            } else {
                currentOriginPoint
            }
            showCategoryDialog(pt)
        }
        btnLocate.setOnClickListener {
            val loc = myLocationOverlay?.myLocation
            val target = if (loc != null && loc.latitude < -6.0 && loc.latitude > -8.5) {
                GeoPoint(loc.latitude, loc.longitude)
            } else {
                GeoPoint(-7.2797, 112.7975)
            }
            map.controller.setZoom(17.0)
            map.controller.animateTo(target)
        }
        btnSos.setOnClickListener { startSos(false) }
        btnSos.setOnLongClickListener { askContact { }; true }
        btnAi.setOnClickListener { askAi() }
        btnPhoto.setOnClickListener { startPhoto() }
    }

    private fun calculateRealisticDurationSeconds(distanceM: Double, mode: String): Double {
        val speedMetersPerSec = when (mode) {
            "foot" -> 1.33   // ~4.8 km/jam (Jalan Kaki)
            "bike" -> 3.89   // ~14 km/jam (Sepeda)
            else -> 8.89     // ~32 km/jam (Motor)
        }
        return (distanceM / speedMetersPerSec).coerceAtLeast(60.0)
    }

    private fun switchTravelMode(mode: String) {
        if (selectedTravelMode == mode) return
        selectedTravelMode = mode
        updateModeTabStyles()

        if (lastOptions.isNotEmpty()) {
            // Hitung ulang durasi & skor karena risiko jalan kaki/sepeda berbeda dari motor
            lastOptions = lastOptions.map { opt ->
                val s = computeScore(opt.points)
                opt.copy(
                    durationS = calculateRealisticDurationSeconds(opt.distanceM, mode),
                    score = s.score
                )
            }
            bestIndex = lastOptions.indices.maxByOrNull { lastOptions[it].score } ?: 0
            selectedRoute = bestIndex
            tvSubtitle.text = "Rute paling aman: skor ${lastOptions[bestIndex].score}/100"
            renderRoutes()
        } else if (etDestination.text.toString().trim().isNotEmpty()) {
            executeTextRouting()
        }
    }

    private fun selectPreset(name: String, point: GeoPoint) {
        etDestination.setText(name)
        currentDestLabel = name
        setDestination(point, null)
    }

    private fun startActiveNavigation() {
        if (lastOptions.isEmpty()) return
        isNavigating = true
        val chosen = lastOptions[selectedRoute]

        routesBox.visibility = View.GONE
        btnStartTrip.visibility = View.GONE
        aiCard.visibility = View.GONE
        tvNote.visibility = View.GONE

        val mnt = (chosen.durationS / 60).toInt().coerceAtLeast(1)
        val km = String.format(Locale("id", "ID"), "%.1f", chosen.distanceM / 1000)
        val modeLabel = when (selectedTravelMode) {
            "foot" -> "Jalan Kaki"
            "bike" -> "Sepeda"
            else -> "Motor"
        }
        setHeading("Menuju $currentDestLabel", "$modeLabel · $km km (~$mnt mnt) · Skor ${chosen.score}/100")

        tvActiveStatus.text = "Navigasi Real-Time Aktif · Radar & SOS Siaga"
        tvActiveAlert.text = if (chosen.nearby > 0) {
            "Radar aktif: Terdapat ${chosen.nearby} titik rawan di sekitar rute ini. HP akan bergetar 100m sebelum titik rawan."
        } else {
            "Jalur terpantau aman dan melewati ${chosen.safeHavensCount} pos aman 24 jam."
        }
        activeTripPanel.visibility = View.VISIBLE

        val loc = myLocationOverlay?.myLocation
        val focus = if (loc != null && loc.latitude < -6.0 && loc.latitude > -8.5) {
            GeoPoint(loc.latitude, loc.longitude)
        } else {
            chosen.points.first()
        }
        map.controller.setZoom(17.5)
        map.controller.animateTo(focus)
    }

    private fun stopActiveNavigation() {
        isNavigating = false
        lastAlertedReport = null
        activeTripPanel.visibility = View.GONE
        if (lastOptions.isNotEmpty()) {
            setHeading("Pilih rute ke $currentDestLabel", null)
            routesBox.visibility = View.VISIBLE
            btnStartTrip.visibility = View.VISIBLE
            tvNote.visibility = View.VISIBLE
        }
        Toast.makeText(this, "Perjalanan selesai. Terima kasih telah memakai SafeWay!", Toast.LENGTH_SHORT).show()
    }

    private fun checkProximityToHazards(currentPos: GeoPoint) {
        if (!isNavigating) return
        for (r in reports) {
            val dist = currentPos.distanceToAsDouble(GeoPoint(r.lat, r.lon))
            if (dist <= 100.0 && lastAlertedReport != r) {
                lastAlertedReport = r
                tvActiveAlert.text = "PERINGATAN REAL-TIME (${dist.toInt()}m): ${r.category}. Tingkatkan kewaspadaan!"
                val vib = getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
                vib?.vibrate(VibrationEffect.createOneShot(400, VibrationEffect.DEFAULT_AMPLITUDE))
                Toast.makeText(this, "Waspada: ${r.category} di depan (${dist.toInt()}m)", Toast.LENGTH_LONG).show()
                break
            }
        }
    }

    // =========================================================================
    // DIALOG LAPOR KONDISI JALAN (MENGIKUTI LIGHT / NIGHT MODE SECARA PENUH)
    // =========================================================================

    private fun createCategoryCardIcon(index: Int): BitmapDrawable {
        val d = resources.displayMetrics.density
        val size = (44 * d).toInt()
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        val cx = size / 2f
        val cy = size / 2f

        val (bgSoft, fgColor) = if (isNightMapActive) {
            when (index) {
                0 -> Pair(Color.parseColor("#334155"), Color.parseColor("#E2E8F0"))
                1 -> Pair(Color.parseColor("#3B0764"), Color.parseColor("#D8B4FE"))
                2 -> Pair(Color.parseColor("#450A0A"), Color.parseColor("#FCA5A5"))
                else -> Pair(Color.parseColor("#451A03"), Color.parseColor("#FCD34D"))
            }
        } else {
            when (index) {
                0 -> Pair(Color.parseColor("#E2E8F0"), Color.parseColor("#334155"))
                1 -> Pair(Color.parseColor("#EDE9FE"), Color.parseColor("#7C3AED"))
                2 -> Pair(Color.parseColor("#FEE2E2"), Color.parseColor("#DC2626"))
                else -> Pair(Color.parseColor("#FEF3C7"), Color.parseColor("#D97706"))
            }
        }

        p.color = bgSoft
        c.drawCircle(cx, cy, 20 * d, p)

        when (index) {
            0 -> {
                p.color = fgColor
                c.drawCircle(cx - 2 * d, cy, 9 * d, p)
                p.color = bgSoft
                c.drawCircle(cx + 3 * d, cy - 2 * d, 7.5f * d, p)
                p.color = fgColor
                c.drawCircle(cx + 7 * d, cy - 5 * d, 1.8f * d, p)
            }
            1 -> {
                p.color = fgColor
                c.drawCircle(cx, cy - 5 * d, 4.2f * d, p)
                val body = RectF(cx - 7.5f * d, cy + 1 * d, cx + 7.5f * d, cy + 11 * d)
                c.drawRoundRect(body, 6 * d, 6 * d, p)
            }
            2 -> {
                p.color = fgColor
                val tri = Path().apply {
                    moveTo(cx, cy - 10 * d)
                    lineTo(cx - 10 * d, cy + 8 * d)
                    lineTo(cx + 10 * d, cy + 8 * d)
                    close()
                }
                c.drawPath(tri, p)
                p.color = if (isNightMapActive) Color.parseColor("#0F172A") else Color.WHITE
                c.drawRect(cx - 1.3f * d, cy - 3 * d, cx + 1.3f * d, cy + 3 * d, p)
                c.drawCircle(cx, cy + 5.5f * d, 1.4f * d, p)
            }
            else -> {
                p.color = fgColor
                c.drawOval(RectF(cx - 11 * d, cy + 2 * d, cx + 11 * d, cy + 9 * d), p)
                p.style = Paint.Style.STROKE
                p.strokeWidth = 2.2f * d
                val zigzag = Path().apply {
                    moveTo(cx - 6 * d, cy - 7 * d)
                    lineTo(cx - 1 * d, cy - 2 * d)
                    lineTo(cx + 3 * d, cy - 6 * d)
                    lineTo(cx + 7 * d, cy)
                }
                c.drawPath(zigzag, p)
            }
        }
        return BitmapDrawable(resources, bmp)
    }

    private fun showCategoryDialog(point: GeoPoint) {
        val dialog = AlertDialog.Builder(this).create()
        dialog.window?.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))

        val bgDialog = if (isNightMapActive) Color.parseColor("#0F172A") else Ui.WHITE
        val bgCard = if (isNightMapActive) Color.parseColor("#1E293B") else Ui.CHIP
        val borderCard = if (isNightMapActive) Color.parseColor("#334155") else Ui.LINE
        val textPrimary = if (isNightMapActive) Color.parseColor("#F8FAFC") else Ui.INK
        val textSecondary = if (isNightMapActive) Color.parseColor("#94A3B8") else Ui.SLATE

        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(Ui.dp(20), Ui.dp(20), Ui.dp(20), Ui.dp(16))
            background = Ui.round(bgDialog, 24, borderCard, if (isNightMapActive) 1 else 0)
        }

        val titleTv = TextView(this).apply {
            text = "Laporkan Kondisi Jalan"
            textSize = 17f
            Ui.bold(this)
            setTextColor(textPrimary)
        }
        val subTv = TextView(this).apply {
            text = "Pilih kategori kondisi di titik ini agar pengguna lain waspada."
            textSize = 12f
            Ui.reg(this)
            setTextColor(textSecondary)
            val lp = LinearLayout.LayoutParams(MATCH, WRAP)
            lp.topMargin = Ui.dp(4)
            lp.bottomMargin = Ui.dp(14)
            layoutParams = lp
        }
        container.addView(titleTv)
        container.addView(subTv)

        val shortLabels = arrayOf(
            "Jalan Gelap\n(Tanpa Lampu)",
            "Sepi / Minim\nKeramaian",
            "Rawan\nKriminal",
            "Jalan Rusak /\nBerlubang"
        )

        for (rowIdx in 0..1) {
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                val rLp = LinearLayout.LayoutParams(MATCH, WRAP)
                if (rowIdx == 0) rLp.bottomMargin = Ui.dp(10)
                layoutParams = rLp
            }

            for (colIdx in 0..1) {
                val itemIdx = rowIdx * 2 + colIdx
                val card = LinearLayout(this).apply {
                    orientation = LinearLayout.VERTICAL
                    gravity = Gravity.CENTER
                    setPadding(Ui.dp(10), Ui.dp(14), Ui.dp(10), Ui.dp(14))
                    background = Ui.ripple(Ui.round(bgCard, 16, borderCard, 1))
                    val cLp = LinearLayout.LayoutParams(0, WRAP, 1f)
                    if (colIdx == 0) cLp.marginEnd = Ui.dp(10)
                    layoutParams = cLp
                    setOnClickListener {
                        val report = Report(point.latitude, point.longitude, categories[itemIdx], System.currentTimeMillis())
                        reports.add(report)
                        addMarker(report)
                        saveReports()
                        dialog.dismiss()
                        Toast.makeText(this@MainActivity, "Laporan '${categories[itemIdx]}' tersimpan", Toast.LENGTH_SHORT).show()
                    }
                }

                val iv = ImageView(this).apply {
                    setImageDrawable(createCategoryCardIcon(itemIdx))
                    layoutParams = LinearLayout.LayoutParams(Ui.dp(44), Ui.dp(44))
                }
                val lbl = TextView(this).apply {
                    text = shortLabels[itemIdx]
                    textSize = 12f
                    Ui.semi(this)
                    setTextColor(textPrimary)
                    gravity = Gravity.CENTER
                    val tLp = LinearLayout.LayoutParams(MATCH, WRAP)
                    tLp.topMargin = Ui.dp(8)
                    layoutParams = tLp
                }
                card.addView(iv)
                card.addView(lbl)
                row.addView(card)
            }
            container.addView(row)
        }

        val btnCancel = TextView(this).apply {
            text = "Batal"
            textSize = 13f
            Ui.semi(this)
            setTextColor(textSecondary)
            gravity = Gravity.CENTER
            setPadding(Ui.dp(12), Ui.dp(10), Ui.dp(12), Ui.dp(10))
            background = Ui.ripple(Ui.round(Color.TRANSPARENT, 12))
            val bLp = LinearLayout.LayoutParams(MATCH, WRAP)
            bLp.topMargin = Ui.dp(12)
            layoutParams = bLp
            setOnClickListener { dialog.dismiss() }
        }
        container.addView(btnCancel)

        dialog.setView(container)
        dialog.show()
    }

    private fun showLegendDialog() {
        val dialog = AlertDialog.Builder(this).create()
        dialog.window?.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))

        val bgDialog = if (isNightMapActive) Color.parseColor("#0F172A") else Ui.WHITE
        val textPrimary = if (isNightMapActive) Color.parseColor("#F8FAFC") else Ui.INK
        val textSecondary = if (isNightMapActive) Color.parseColor("#94A3B8") else Ui.SLATE

        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(Ui.dp(20), Ui.dp(20), Ui.dp(20), Ui.dp(16))
            background = Ui.round(bgDialog, 24)
        }
        val title = TextView(this).apply {
            text = "Legenda Simbol Peta SafeWay"
            textSize = 16f; Ui.bold(this); setTextColor(textPrimary)
        }
        val body = TextView(this).apply {
            text = "• Pin Merah: Titik Keberangkatan Awal\n" +
                    "• Pin Hijau: Tujuan Pulang\n" +
                    "• Pos Biru / Toko / RS: Titik Aman 24 Jam (+5 skor)\n" +
                    "• Bulan Sabit: Jalan Gelap (-10 skor)\n" +
                    "• Tanda Seru Ungu: Area Sepi (-8 skor)\n" +
                    "• Segitiga Merah: Rawan Kriminal (-15 skor)\n" +
                    "• Petir Kuning: Jalan Rusak (-3 skor)"
            textSize = 12.5f; Ui.reg(this); setTextColor(textSecondary)
            setLineSpacing(Ui.dp(4).toFloat(), 1f)
            val lp = LinearLayout.LayoutParams(MATCH, WRAP)
            lp.topMargin = Ui.dp(10)
            layoutParams = lp
        }
        val closeBtn = TextView(this).apply {
            text = "Mengerti"
            textSize = 13f; Ui.bold(this); setTextColor(Color.WHITE); gravity = Gravity.CENTER
            setPadding(Ui.dp(14), Ui.dp(10), Ui.dp(14), Ui.dp(10))
            background = Ui.ripple(Ui.round(FOREST_GREEN, 12))
            val lp = LinearLayout.LayoutParams(MATCH, WRAP)
            lp.topMargin = Ui.dp(14)
            layoutParams = lp
            setOnClickListener { dialog.dismiss() }
        }
        container.addView(title); container.addView(body); container.addView(closeBtn)
        dialog.setView(container)
        dialog.show()
    }

    // =========================================================================
    // CUSTOM ILLUSTRATED MAP ICONS (DENGAN SKALA OTOMATIS MENGIKUTI ZOOM)
    // =========================================================================

    private fun createIllustratedOriginIcon(label: String, scale: Float = 0.85f, showLabel: Boolean = true): BitmapDrawable {
        val d = resources.displayMetrics.density * scale
        val w = ((if (showLabel) 105 else 46) * d).toInt().coerceAtLeast(16)
        val h = ((if (showLabel) 82 else 48) * d).toInt().coerceAtLeast(16)
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        val cx = w / 2f
        val baseY = 42 * d

        p.color = Color.parseColor("#33EF4444")
        c.drawOval(RectF(cx - 18 * d, baseY - 6 * d, cx + 18 * d, baseY + 6 * d), p)
        p.style = Paint.Style.STROKE
        p.strokeWidth = 1.8f * d
        p.color = Color.parseColor("#EF4444")
        c.drawOval(RectF(cx - 15 * d, baseY - 4.5f * d, cx + 15 * d, baseY + 4.5f * d), p)
        p.style = Paint.Style.FILL

        val pinPath = Path().apply {
            moveTo(cx, baseY)
            cubicTo(cx - 15 * d, baseY - 15 * d, cx - 15 * d, baseY - 34 * d, cx, baseY - 34 * d)
            cubicTo(cx + 15 * d, baseY - 34 * d, cx + 15 * d, baseY - 15 * d, cx, baseY)
            close()
        }
        p.color = Color.parseColor("#EF4444")
        c.drawPath(pinPath, p)
        p.color = Color.WHITE
        c.drawCircle(cx, baseY - 21 * d, 5 * d, p)

        if (showLabel) {
            drawPillLabel(c, cx, baseY + 10 * d, label, Color.WHITE, Color.parseColor("#0F172A"), d)
        }
        return BitmapDrawable(resources, bmp)
    }

    private fun createIllustratedDestIcon(label: String, scale: Float = 0.85f, showLabel: Boolean = true): BitmapDrawable {
        val d = resources.displayMetrics.density * scale
        val w = ((if (showLabel) 115 else 44) * d).toInt().coerceAtLeast(16)
        val h = ((if (showLabel) 80 else 46) * d).toInt().coerceAtLeast(16)
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        val cx = w / 2f
        val baseY = 40 * d

        val pinPath = Path().apply {
            moveTo(cx, baseY)
            cubicTo(cx - 14 * d, baseY - 14 * d, cx - 14 * d, baseY - 32 * d, cx, baseY - 32 * d)
            cubicTo(cx + 14 * d, baseY - 32 * d, cx + 14 * d, baseY - 14 * d, cx, baseY)
            close()
        }
        p.color = FOREST_GREEN
        c.drawPath(pinPath, p)
        p.color = Color.WHITE
        c.drawCircle(cx, baseY - 20 * d, 4.8f * d, p)

        if (showLabel) {
            val shortLabel = if (label.length > 14) label.take(13) + "…" else label
            drawPillLabel(c, cx, baseY + 10 * d, shortLabel, FOREST_GREEN, Color.WHITE, d)
        }
        return BitmapDrawable(resources, bmp)
    }

    private fun createIllustratedSafeHavenIcon(haven: SafeHaven, scale: Float = 0.85f, showLabel: Boolean = true): BitmapDrawable {
        val d = resources.displayMetrics.density * scale
        val w = ((if (showLabel) 114 else 42) * d).toInt().coerceAtLeast(16)
        val h = ((if (showLabel) 72 else 42) * d).toInt().coerceAtLeast(16)
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        val cx = w / 2f
        val topY = 6 * d

        when {
            haven.type.contains("Pos", ignoreCase = true) -> {
                p.color = Color.parseColor("#1E3A8A")
                val roof = Path().apply {
                    moveTo(cx, topY)
                    lineTo(cx - 17 * d, topY + 11 * d)
                    lineTo(cx + 17 * d, topY + 11 * d)
                    close()
                }
                c.drawPath(roof, p)
                p.color = Color.WHITE
                c.drawRect(cx - 13 * d, topY + 11 * d, cx + 13 * d, topY + 28 * d, p)
                p.color = Color.parseColor("#1E3A8A")
                c.drawRect(cx - 13 * d, topY + 11 * d, cx - 9.5f * d, topY + 28 * d, p)
                c.drawRect(cx + 9.5f * d, topY + 11 * d, cx + 13 * d, topY + 28 * d, p)
                c.drawRect(cx - 4 * d, topY + 16 * d, cx + 4 * d, topY + 28 * d, p)
                c.drawRect(cx - 15 * d, topY + 28 * d, cx + 15 * d, topY + 31 * d, p)
            }
            haven.type.contains("Minimarket", ignoreCase = true) -> {
                p.color = Color.WHITE
                c.drawRoundRect(RectF(cx - 15 * d, topY + 10 * d, cx + 15 * d, topY + 30 * d), 3 * d, 3 * d, p)
                val stripeColors = listOf(
                    Color.parseColor("#DC2626"),
                    Color.parseColor("#2563EB"),
                    Color.parseColor("#FACC15"),
                    Color.parseColor("#DC2626"),
                    Color.parseColor("#2563EB")
                )
                val stripeW = (30 * d) / stripeColors.size
                stripeColors.forEachIndexed { idx, col ->
                    p.color = col
                    val left = cx - 15 * d + idx * stripeW
                    c.drawRect(left, topY + 3 * d, left + stripeW, topY + 12 * d, p)
                }
                p.color = Color.parseColor("#93C5FD")
                c.drawRect(cx - 10 * d, topY + 15 * d, cx - 2 * d, topY + 25 * d, p)
                p.color = Color.parseColor("#1E293B")
                c.drawRect(cx + 2.5f * d, topY + 15 * d, cx + 10 * d, topY + 30 * d, p)
            }
            else -> {
                p.color = Color.WHITE
                c.drawRoundRect(RectF(cx - 14 * d, topY + 3 * d, cx + 14 * d, topY + 30 * d), 4 * d, 4 * d, p)
                p.color = Color.parseColor("#EF4444")
                c.drawRect(cx - 2.5f * d, topY + 8 * d, cx + 2.5f * d, topY + 20 * d, p)
                c.drawRect(cx - 6 * d, topY + 11.5f * d, cx + 6 * d, topY + 16.5f * d, p)
            }
        }

        if (showLabel) {
            val shortName = when {
                haven.name.contains("Satpam", true) -> "Pos Satpam ITS"
                haven.name.contains("Indomaret", true) -> "Indomaret 24J"
                haven.name.contains("Alfamart", true) -> "Alfamart 24J"
                else -> "RS Unair"
            }
            drawPillLabel(c, cx, topY + 39 * d, shortName, Color.WHITE, Color.parseColor("#0F172A"), d)
        }
        return BitmapDrawable(resources, bmp)
    }

    private fun createIllustratedHazardIcon(cat: String, scale: Float = 0.85f): BitmapDrawable {
        val d = resources.displayMetrics.density * scale
        val size = (32 * d).toInt().coerceAtLeast(14)
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        val cx = size / 2f
        val cy = size / 2f

        val bg = when (cat) {
            categories[0] -> Color.parseColor("#334155")
            categories[1] -> Color.parseColor("#7C3AED")
            categories[2] -> Color.parseColor("#DC2626")
            else -> Color.parseColor("#D97706")
        }

        p.color = Color.WHITE
        c.drawCircle(cx, cy, 14 * d, p)
        p.color = bg
        c.drawCircle(cx, cy, 11.2f * d, p)

        p.color = Color.WHITE
        p.textAlign = Paint.Align.CENTER
        p.textSize = 11 * d
        p.isFakeBoldText = true
        val symbol = when (cat) {
            categories[0] -> "☾"
            categories[1] -> "!"
            categories[2] -> "⚠"
            else -> "⚡"
        }
        c.drawText(symbol, cx, cy + 3.8f * d, p)
        return BitmapDrawable(resources, bmp)
    }

    private fun drawPillLabel(c: Canvas, cx: Float, topY: Float, text: String, bgColor: Int, textColor: Int, d: Float) {
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        p.textSize = 9.0f * d
        p.isFakeBoldText = true
        p.textAlign = Paint.Align.CENTER

        val textW = p.measureText(text)
        val padX = 7 * d
        val boxH = 16.5f * d
        val rect = RectF(cx - textW / 2f - padX, topY, cx + textW / 2f + padX, topY + boxH)

        p.color = Color.parseColor("#260F172A")
        c.drawRoundRect(RectF(rect.left, rect.top + 1.5f * d, rect.right, rect.bottom + 1.5f * d), 8.5f * d, 8.5f * d, p)

        p.color = bgColor
        c.drawRoundRect(rect, 8.5f * d, 8.5f * d, p)

        p.color = textColor
        c.drawText(text, cx, rect.centerY() + 3.0f * d, p)
    }

    private fun placeDefaultOriginPin(point: GeoPoint, label: String) {
        currentOriginPoint = point
        currentOriginLabel = label
        val z = map.zoomLevelDouble
        val scale = getMarkerScaleForZoom(z)
        val showLabels = z >= 15.3

        originMarker?.let { map.overlays.remove(it) }
        val om = Marker(map)
        om.position = point
        om.icon = createIllustratedOriginIcon(label, scale, showLabels)
        om.setAnchor(Marker.ANCHOR_CENTER, if (showLabels) 0.56f else 0.88f)
        om.title = "Titik Awal: $label"
        map.overlays.add(om)
        originMarker = om
        map.invalidate()
    }

    private fun renderSafeHavenMarkers() {
        safeHavenMarkers.forEach { map.overlays.remove(it.second) }
        safeHavenMarkers.clear()
        val z = map.zoomLevelDouble
        val scale = getMarkerScaleForZoom(z)
        val showLabels = z >= 15.3

        for (sh in safeHavens) {
            val m = Marker(map)
            m.position = GeoPoint(sh.lat, sh.lon)
            m.icon = createIllustratedSafeHavenIcon(sh, scale, showLabels)
            m.setAnchor(Marker.ANCHOR_CENTER, if (showLabels) 0.55f else 0.85f)
            m.title = "${sh.name} (${sh.type})"
            map.overlays.add(m)
            safeHavenMarkers.add(sh to m)
        }
    }

    private fun geocodeSync(query: String): GeoPoint? {
        val trimmed = query.trim()
        if (trimmed.contains(",")) {
            val parts = trimmed.split(",")
            if (parts.size == 2) {
                val lat = parts[0].trim().toDoubleOrNull()
                val lon = parts[1].trim().toDoubleOrNull()
                if (lat != null && lon != null) return GeoPoint(lat, lon)
            }
        }
        val searchQuery = if (trimmed.contains("surabaya", ignoreCase = true)) trimmed else "$trimmed, Surabaya"
        val encoded = URLEncoder.encode(searchQuery, "UTF-8")
        val url = URL("$NOMINATIM_BASE?q=$encoded&format=json&limit=1")
        val conn = url.openConnection() as HttpURLConnection
        conn.setRequestProperty("User-Agent", Configuration.getInstance().userAgentValue)
        conn.connectTimeout = 12000
        conn.readTimeout = 12000
        val response = conn.inputStream.bufferedReader().use { it.readText() }
        conn.disconnect()

        val arr = JSONArray(response)
        if (arr.length() == 0) return null
        val item = arr.getJSONObject(0)
        return GeoPoint(item.getDouble("lat"), item.getDouble("lon"))
    }

    private fun executeTextRouting() {
        val originText = etOrigin.text.toString().trim()
        val destText = etDestination.text.toString().trim()
        if (destText.isEmpty()) {
            Toast.makeText(this, "Masukkan tujuan pulang terlebih dahulu", Toast.LENGTH_SHORT).show()
            return
        }

        val imm = getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
        imm?.hideSoftInputFromWindow(etDestination.windowToken, 0)

        currentDestLabel = destText
        isNavigating = false
        activeTripPanel.visibility = View.GONE
        setHeading("Mencari rute aman...", null)
        tvSubtitle.text = "Mencari koordinat..."
        enableBtn(btnSearchGo, false)

        Thread {
            try {
                val customOrigin: GeoPoint? = if (originText.isNotEmpty()) {
                    geocodeSync(originText) ?: throw Exception("Lokasi asal tidak ditemukan")
                } else null
                val destPoint = geocodeSync(destText) ?: throw Exception("Lokasi tujuan tidak ditemukan")

                runOnUiThread {
                    enableBtn(btnSearchGo, true)
                    setDestination(destPoint, customOrigin, if (originText.isNotEmpty()) originText else "Tower 2 ITS")
                }
            } catch (e: Exception) {
                runOnUiThread {
                    enableBtn(btnSearchGo, true)
                    setHeading(e.message ?: "Lokasi tidak ditemukan", "Coba kata kunci lebih spesifik di Surabaya.")
                    tvSubtitle.text = "Ketuk peta atau pilih tujuan"
                }
            }
        }.start()
    }

    private fun enableBtn(v: View, on: Boolean) {
        v.isEnabled = on
        v.alpha = if (on) 1f else 0.4f
    }

    private fun setHeading(title: String, hint: String?) {
        tvRoute.text = title
        if (hint == null) tvHint.visibility = View.GONE
        else {
            tvHint.text = hint
            tvHint.visibility = View.VISIBLE
        }
    }

    private fun setupLocation() {
        val overlay = object : MyLocationNewOverlay(GpsMyLocationProvider(this), map) {
            override fun onLocationChanged(location: android.location.Location?, source: org.osmdroid.views.overlay.mylocation.IMyLocationProvider?) {
                super.onLocationChanged(location, source)
                location?.let { runOnUiThread { checkProximityToHazards(GeoPoint(it.latitude, it.longitude)) } }
            }
        }
        val dot = Ui.locationBitmap(34)
        overlay.setPersonIcon(dot)
        overlay.setPersonAnchor(0.5f, 0.5f)
        overlay.setDirectionArrow(dot, dot)
        overlay.setDirectionAnchor(0.5f, 0.5f)
        overlay.enableMyLocation()
        overlay.runOnFirstFix {
            runOnUiThread {
                overlay.myLocation?.let {
                    if (it.latitude < -6.0 && it.latitude > -8.5) {
                        placeDefaultOriginPin(GeoPoint(it.latitude, it.longitude), "Lokasiku")
                        map.controller.setZoom(17.0)
                        map.controller.animateTo(it)
                    }
                }
            }
        }
        map.overlays.add(overlay)
        myLocationOverlay = overlay
    }

    private fun seedInitialReportsIfEmpty() {
        if (reports.isNotEmpty() || prefs.getBoolean("seeded_its", false)) return
        val now = System.currentTimeMillis()
        reports.addAll(
            listOf(
                Report(-7.2845, 112.7965, categories[0], now),
                Report(-7.2912, 112.8015, categories[1], now),
                Report(-7.2740, 112.7910, categories[0], now),
                Report(-7.2880, 112.7850, categories[2], now),
                Report(-7.2768, 112.8020, categories[3], now),
                Report(-7.2695, 112.7945, categories[1], now),
                Report(-7.2825, 112.7890, categories[0], now),
                Report(-7.2940, 112.7955, categories[2], now)
            )
        )
        prefs.edit().putBoolean("seeded_its", true).apply()
        saveReports()
    }

    private fun addMarker(report: Report) {
        val scale = getMarkerScaleForZoom(map.zoomLevelDouble)
        val marker = Marker(map)
        marker.position = GeoPoint(report.lat, report.lon)
        marker.icon = createIllustratedHazardIcon(report.category, scale)
        marker.setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_CENTER)
        marker.title = report.category
        marker.setOnMarkerClickListener { _, _ ->
            val fmt = SimpleDateFormat("dd MMM yyyy HH:mm", Locale("id", "ID"))
            AlertDialog.Builder(this)
                .setTitle(report.category)
                .setMessage("Dilaporkan: ${fmt.format(Date(report.time))}")
                .setPositiveButton("Hapus") { _, _ -> removeReport(report) }
                .setNegativeButton("Tutup", null)
                .show()
            true
        }
        map.overlays.add(marker)
        markers[report] = marker
        map.invalidate()
    }

    private fun removeReport(report: Report) {
        markers.remove(report)?.let { map.overlays.remove(it) }
        reports.remove(report)
        saveReports()
        map.invalidate()
    }

    private fun saveReports() {
        val arr = JSONArray()
        reports.forEach {
            arr.put(JSONObject().put("lat", it.lat).put("lon", it.lon).put("cat", it.category).put("time", it.time))
        }
        prefs.edit().putString("reports", arr.toString()).apply()
    }

    private fun loadReports() {
        val json = prefs.getString("reports", "[]") ?: "[]"
        val arr = JSONArray(json)
        for (i in 0 until arr.length()) {
            val o = arr.getJSONObject(i)
            reports.add(Report(o.getDouble("lat"), o.getDouble("lon"), o.getString("cat"), o.getLong("time")))
        }
    }

    private fun setDestination(dest: GeoPoint, customOrigin: GeoPoint?, originLabel: String = "Tower 2 ITS") {
        currentDestPoint = dest
        val loc = myLocationOverlay?.myLocation
        val originPoint = customOrigin
            ?: if (loc != null && loc.latitude < -6.0 && loc.latitude > -8.5) {
                GeoPoint(loc.latitude, loc.longitude)
            } else {
                GeoPoint(-7.2797, 112.7975)
            }

        placeDefaultOriginPin(originPoint, if (customOrigin != null) originLabel else "Titik Awal")

        val z = map.zoomLevelDouble
        val scale = getMarkerScaleForZoom(z)
        val showLabels = z >= 15.3

        destMarker?.let { map.overlays.remove(it) }
        val m = Marker(map)
        m.position = dest
        m.icon = createIllustratedDestIcon(currentDestLabel, scale, showLabels)
        m.setAnchor(Marker.ANCHOR_CENTER, if (showLabels) 0.56f else 0.88f)
        m.title = currentDestLabel
        map.overlays.add(m)
        destMarker = m

        clearRoutes()
        setHeading("Mencari rute...", null)
        tvSubtitle.text = "Menghitung skor & rute alternatif..."
        map.invalidate()

        fetchRoutes(originPoint, dest)
    }

    private fun queryOsrmRoute(waypoints: List<GeoPoint>): List<RawRoute> {
        val routingBase = "https://router.project-osrm.org/route/v1/$selectedTravelMode/"
        val coordStr = waypoints.joinToString(";") { "${it.longitude},${it.latitude}" }
        val url = URL("$routingBase$coordStr?overview=full&geometries=geojson&alternatives=true")
        val conn = url.openConnection() as HttpURLConnection
        conn.setRequestProperty("User-Agent", Configuration.getInstance().userAgentValue)
        conn.connectTimeout = 12000
        conn.readTimeout = 12000
        val text = conn.inputStream.bufferedReader().use { it.readText() }
        conn.disconnect()

        val root = JSONObject(text)
        if (root.getString("code") != "Ok") return emptyList()

        val routesJson = root.getJSONArray("routes")
        val list = mutableListOf<RawRoute>()
        for (i in 0 until routesJson.length()) {
            val r = routesJson.getJSONObject(i)
            val coords = r.getJSONObject("geometry").getJSONArray("coordinates")
            val pts = mutableListOf<GeoPoint>()
            for (j in 0 until coords.length()) {
                val c = coords.getJSONArray(j)
                pts.add(GeoPoint(c.getDouble(1), c.getDouble(0)))
            }
            val dist = r.getDouble("distance")
            val realisticDur = calculateRealisticDurationSeconds(dist, selectedTravelMode)
            list.add(RawRoute(pts, dist, realisticDur))
        }
        return list
    }

    private fun fetchRoutes(from: GeoPoint, to: GeoPoint) {
        Thread {
            try {
                val raws = queryOsrmRoute(listOf(from, to)).toMutableList()
                if (raws.isEmpty()) throw Exception("Rute tidak ditemukan")

                // Jika OSRM hanya memberi 1 rute, otomatis buat Rute Alternatif melewati Safe Haven terdekat
                if (raws.size == 1) {
                    val midLat = (from.latitude + to.latitude) / 2.0
                    val midLon = (from.longitude + to.longitude) / 2.0
                    val midPt = GeoPoint(midLat, midLon)
                    val nearestHaven = safeHavens.minByOrNull {
                        midPt.distanceToAsDouble(GeoPoint(it.lat, it.lon))
                    }
                    if (nearestHaven != null) {
                        val viaPt = GeoPoint(nearestHaven.lat, nearestHaven.lon)
                        val altRoutes = queryOsrmRoute(listOf(from, viaPt, to))
                        if (altRoutes.isNotEmpty()) {
                            val alt = altRoutes.first()
                            if (Math.abs(alt.distanceM - raws[0].distanceM) > 120.0) {
                                raws.add(alt.copy(tag = "Via Pos Aman"))
                            }
                        }
                    }
                }

                runOnUiThread { showRoutes(raws) }
            } catch (e: Exception) {
                runOnUiThread {
                    setHeading("Rute belum bisa diambil", "Cek internet lalu ketuk tujuan lagi.")
                    tvSubtitle.text = "Ketuk peta atau pilih tujuan"
                }
            }
        }.start()
    }

    private fun showRoutes(raws: List<RawRoute>) {
        clearRoutes()

        val options = raws.map {
            val s = computeScore(it.points)
            val dur = calculateRealisticDurationSeconds(it.distanceM, selectedTravelMode)
            RouteOption(it.points, it.distanceM, dur, s.score, s.nearby, s.safeHavensCount, s.counts, it.tag)
        }
        if (options.isEmpty()) {
            setHeading("Rute tidak ditemukan", "Coba pilih tujuan lain.")
            return
        }

        lastOptions = options
        bestIndex = options.indices.maxByOrNull { options[it].score } ?: 0
        selectedRoute = bestIndex
        enableBtn(btnAi, true)

        setHeading("Pilih rute ke $currentDestLabel", null)
        tvSubtitle.text = "Rute paling aman: skor ${options[bestIndex].score}/100"
        tvNote.text = "Skor dihitung dari sensor cahaya, titik rawan, & pos aman 24 jam."
        tvNote.visibility = View.VISIBLE
        btnStartTrip.visibility = View.VISIBLE

        renderRoutes()

        val pts = options[bestIndex].points
        map.post {
            try {
                map.zoomToBoundingBox(BoundingBox.fromGeoPoints(pts), true, Ui.dp(115))
                lastRenderedZoomBucket = -1
                refreshAllMarkerScales(map.zoomLevelDouble)
            } catch (e: Exception) { }
        }
    }

    private fun renderRoutes() {
        routesBox.removeAllViews()
        lastOptions.forEachIndexed { i, o -> routesBox.addView(routeCard(i, o)) }
        routesBox.visibility = View.VISIBLE
        drawRoutes()
    }

    private fun selectRoute(i: Int) {
        if (i == selectedRoute) return
        selectedRoute = i
        renderRoutes()
    }

    private fun routeCard(i: Int, o: RouteOption): View {
        val selected = i == selectedRoute
        val color = scoreColor(o.score)
        val darkCardBg = Color.parseColor("#1E293B")
        val darkSelectedBg = Color.parseColor("#143326")

        val card = LinearLayout(this)
        card.orientation = LinearLayout.HORIZONTAL
        card.gravity = Gravity.CENTER_VERTICAL
        card.setPadding(Ui.dp(12), Ui.dp(10), Ui.dp(12), Ui.dp(10))
        card.background = Ui.ripple(
            Ui.round(
                if (isNightMapActive) (if (selected) darkSelectedBg else darkCardBg)
                else (if (selected) MINT_SOFT else Ui.WHITE),
                16,
                if (selected) FOREST_GREEN else (if (isNightMapActive) Color.parseColor("#334155") else Ui.LINE),
                if (selected) 2 else 1
            )
        )
        val cardLp = LinearLayout.LayoutParams(MATCH, WRAP)
        cardLp.bottomMargin = Ui.dp(8)
        card.layoutParams = cardLp
        card.setOnClickListener { selectRoute(i) }

        val badge = TextView(this)
        badge.text = o.score.toString()
        badge.gravity = Gravity.CENTER
        badge.textSize = 17f
        badge.setTextColor(color)
        Ui.bold(badge)
        badge.background = Ui.round(ColorUtils.setAlphaComponent(color, 36), 14)
        badge.layoutParams = LinearLayout.LayoutParams(Ui.dp(46), Ui.dp(46))
        card.addView(badge)

        val col = LinearLayout(this)
        col.orientation = LinearLayout.VERTICAL
        val colLp = LinearLayout.LayoutParams(0, WRAP, 1f)
        colLp.marginStart = Ui.dp(12)
        col.layoutParams = colLp

        val row = LinearLayout(this)
        row.orientation = LinearLayout.HORIZONTAL
        row.gravity = Gravity.CENTER_VERTICAL

        val name = TextView(this)
        name.text = if (o.customTag.isNotEmpty()) "Rute ${i + 1} · ${o.customTag}" else "Rute ${i + 1}"
        name.textSize = 14f
        name.setTextColor(if (isNightMapActive) Color.WHITE else Ui.INK)
        Ui.semi(name)
        row.addView(name)

        if (i == bestIndex) {
            val tag = TextView(this)
            tag.text = "Direkomendasikan"
            tag.textSize = 10f
            tag.setTextColor(if (isNightMapActive) Color.parseColor("#86EFAC") else FOREST_GREEN)
            Ui.semi(tag)
            tag.setPadding(Ui.dp(8), Ui.dp(3), Ui.dp(8), Ui.dp(3))
            tag.background = Ui.round(
                if (isNightMapActive) Color.parseColor("#166534") else ColorUtils.setAlphaComponent(FOREST_GREEN, 30),
                10
            )
            val tagLp = LinearLayout.LayoutParams(WRAP, WRAP)
            tagLp.marginStart = Ui.dp(8)
            tag.layoutParams = tagLp
            row.addView(tag)
        }

        val km = String.format(Locale("id", "ID"), "%.1f", o.distanceM / 1000)
        val mnt = (o.durationS / 60).toInt().coerceAtLeast(1)
        val modeTag = when (selectedTravelMode) {
            "foot" -> "Jalan"
            "bike" -> "Sepeda"
            else -> "Motor"
        }
        val meta = TextView(this)
        meta.text = "$modeTag · $km km · $mnt mnt · ${o.nearby} rawan · ${o.safeHavensCount} aman"
        meta.textSize = 11f
        meta.setTextColor(if (isNightMapActive) Color.parseColor("#94A3B8") else Ui.SLATE)
        Ui.reg(meta)
        val metaLp = LinearLayout.LayoutParams(WRAP, WRAP)
        metaLp.topMargin = Ui.dp(3)
        meta.layoutParams = metaLp

        col.addView(row)
        col.addView(meta)
        card.addView(col)
        return card
    }

    private fun makeLine(points: List<GeoPoint>, color: Int, widthPx: Float): Polyline {
        val line = Polyline(map)
        line.setPoints(points)
        line.outlinePaint.color = color
        line.outlinePaint.strokeWidth = widthPx
        line.outlinePaint.strokeCap = Paint.Cap.ROUND
        line.outlinePaint.strokeJoin = Paint.Join.ROUND
        line.setOnClickListener { _, _, _ -> false }
        return line
    }

    private fun drawRoutes() {
        routeOverlays.forEach { map.overlays.remove(it) }
        routeOverlays.clear()

        val order = listOf(selectedRoute) + lastOptions.indices.filter { it != selectedRoute }
        order.forEach { idx ->
            val o = lastOptions[idx]
            val sel = idx == selectedRoute
            val color = scoreColor(o.score)
            val lineColor = if (sel) color else ColorUtils.setAlphaComponent(color, 140)
            val casingColor = if (sel) Color.WHITE else ColorUtils.setAlphaComponent(Color.WHITE, 120)
            val w = Ui.dp(if (sel) 7 else 5).toFloat()

            val line = makeLine(o.points, lineColor, w)
            val casing = makeLine(o.points, casingColor, w + Ui.dp(4))
            map.overlays.add(1, line)
            map.overlays.add(1, casing)
            routeOverlays.add(line)
            routeOverlays.add(casing)
        }
        map.invalidate()
    }

    private fun isNightOrDark(): Boolean {
        val hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
        val clockNight = hour >= 21 || hour < 5
        val sensorDark = currentLux < 15f
        return clockNight || sensorDark || isNightMapActive
    }

    private fun computeScore(points: List<GeoPoint>): ScoreResult {
        var score = 100.0
        var nearby = 0
        var safeCount = 0
        val counts = mutableMapOf<String, Int>()
        val vulnerableMultiplier = if (selectedTravelMode == "foot" || selectedTravelMode == "bike") 1.25 else 1.0

        for (r in reports) {
            val d = distanceToRoute(GeoPoint(r.lat, r.lon), points)
            if (d <= 80.0) {
                nearby++
                counts[r.category] = (counts[r.category] ?: 0) + 1
                val basePenalty = when (r.category) {
                    categories[2] -> 15.0
                    categories[0] -> 10.0
                    categories[1] -> 8.0
                    else -> 3.0
                }
                score -= basePenalty * vulnerableMultiplier
            }
        }
        for (sh in safeHavens) {
            val d = distanceToRoute(GeoPoint(sh.lat, sh.lon), points)
            if (d <= 100.0) {
                safeCount++
                score += 5.0
            }
        }
        if (isNightOrDark()) score -= 8.0
        return ScoreResult(score.coerceIn(0.0, 100.0).toInt(), nearby, safeCount, counts)
    }

    private fun distanceToRoute(p: GeoPoint, route: List<GeoPoint>): Double {
        var min = Double.MAX_VALUE
        for (i in 0 until route.size - 1) {
            val d = distToSegment(p, route[i], route[i + 1])
            if (d < min) min = d
        }
        return min
    }

    private fun distToSegment(p: GeoPoint, a: GeoPoint, b: GeoPoint): Double {
        val mx = 111320.0 * Math.cos(Math.toRadians(p.latitude))
        val my = 110540.0
        val px = (p.longitude - a.longitude) * mx
        val py = (p.latitude - a.latitude) * my
        val bx = (b.longitude - a.longitude) * mx
        val by = (b.latitude - a.latitude) * my
        val len2 = bx * bx + by * by
        val t = if (len2 == 0.0) 0.0 else ((px * bx + py * by) / len2).coerceIn(0.0, 1.0)
        val dx = px - t * bx
        val dy = py - t * by
        return Math.sqrt(dx * dx + dy * dy)
    }

    private fun scoreColor(score: Int): Int = when {
        score >= 75 -> Ui.SAFE
        score >= 50 -> Ui.WARN
        else -> Ui.DANGER
    }

    private fun clearRoutes() {
        routeOverlays.forEach { map.overlays.remove(it) }
        routeOverlays.clear()
        routesBox.removeAllViews()
        routesBox.visibility = View.GONE
        btnStartTrip.visibility = View.GONE
        activeTripPanel.visibility = View.GONE
        tvNote.visibility = View.GONE
        lastOptions = emptyList()
        aiToken++
        if (!photoBusy) aiLoading.visibility = View.GONE
        aiCard.visibility = View.GONE
        enableBtn(btnAi, false)
    }

    private fun buildPrompt(): String {
        val sb = StringBuilder()
        val modeLabel = when (selectedTravelMode) {
            "foot" -> "berjalan kaki"
            "bike" -> "bersepeda"
            else -> "mengendarai motor"
        }
        sb.append("Kamu adalah asisten keselamatan perjalanan untuk mahasiswa di Surabaya yang sedang $modeLabel. ")
        sb.append("Berikut data pilihan rute pulang menuju $currentDestLabel. Skor 0-100 (makin tinggi makin aman) ")
        sb.append("adalah estimasi dari laporan pengguna aplikasi dan titik aman (pos satpam/minimarket 24 jam).\n")
        sb.append("Kondisi cahaya saat ini: ${if (isNightOrDark()) "gelap / malam hari (${currentLux.toInt()} lx)" else "terang / sore hari"}.\n\n")
        lastOptions.forEachIndexed { i, o ->
            val km = String.format(Locale("id", "ID"), "%.1f", o.distanceM / 1000)
            val mnt = (o.durationS / 60).toInt().coerceAtLeast(1)
            val detail = if (o.counts.isEmpty()) "tidak ada laporan rawan di dekat rute"
            else o.counts.entries.joinToString(", ") { "${it.key}: ${it.value}" }
            sb.append("Rute ${i + 1}: skor ${o.score}, $km km, $mnt menit, ${o.safeHavensCount} titik aman, laporan rawan -> $detail\n")
        }
        sb.append("\nTugasmu, dalam bahasa Indonesia dan maksimal 4 kalimat: ")
        sb.append("bandingkan rute-rute tersebut, rekomendasikan satu rute beserta alasannya, ")
        sb.append("lalu beri satu tips keselamatan singkat sesuai moda ($modeLabel). Hanya gunakan data di atas, jangan mengarang kejadian atau lokasi.")
        return sb.toString()
    }

    private fun localSummary(): String {
        val best = lastOptions.maxByOrNull { it.score } ?: return ""
        val bestNo = lastOptions.indexOf(best) + 1
        val sb = StringBuilder("Rute $bestNo paling aman dengan skor ${best.score}")
        if (best.nearby == 0) sb.append(" dan tidak ada laporan titik rawan di dekat rute")
        else {
            val detail = best.counts.entries.joinToString(", ") { "${it.key}: ${it.value}" }
            sb.append(", dengan ${best.nearby} laporan rawan ($detail)")
        }
        if (best.safeHavensCount > 0) sb.append(" serta melewati ${best.safeHavensCount} titik aman (pos satpam/minimarket 24 jam).")
        else sb.append(".")
        return sb.toString()
    }

    private fun showAiCard(title: String, body: String) {
        tvAiTitle.text = title
        tvAi.text = body
        aiCard.visibility = View.VISIBLE
    }

    private fun askAi() {
        if (lastOptions.isEmpty()) return
        val token = ++aiToken
        enableBtn(btnAi, false)
        aiCard.visibility = View.GONE
        aiLoading.visibility = View.VISIBLE

        GeminiClient.ask(
            buildPrompt(),
            onResult = { text ->
                if (token == aiToken) {
                    if (!photoBusy) aiLoading.visibility = View.GONE
                    enableBtn(btnAi, true)
                    showAiCard("Rekomendasi AI Gemini", text)
                }
            },
            onError = { msg ->
                if (token == aiToken) {
                    if (!photoBusy) aiLoading.visibility = View.GONE
                    enableBtn(btnAi, true)
                    showAiCard("Analisis Rute", "${localSummary()}\n\n(Catatan koneksi AI: $msg)")
                }
            }
        )
    }

    private fun startPhoto() {
        if (photoBusy) return
        val loc = myLocationOverlay?.myLocation
        photoPoint = if (loc != null && loc.latitude < -6.0 && loc.latitude > -8.5) {
            GeoPoint(loc.latitude, loc.longitude)
        } else currentOriginPoint

        val values = android.content.ContentValues().apply {
            put(android.provider.MediaStore.Images.Media.DISPLAY_NAME, "safeway_${System.currentTimeMillis()}.jpg")
            put(android.provider.MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
        }
        val uri = contentResolver.insert(android.provider.MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values) ?: return
        photoUri = uri
        try {
            takePhoto.launch(uri)
        } catch (e: Exception) {
            Toast.makeText(this, "Tidak bisa membuka kamera", Toast.LENGTH_SHORT).show()
            Thread { deletePhoto(uri) }.start()
        }
    }

    private fun deletePhoto(uri: Uri) {
        try { contentResolver.delete(uri, null, null) } catch (e: Exception) { }
    }

    private fun encodePhoto(uri: Uri): String? {
        return try {
            val bounds = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
            contentResolver.openInputStream(uri)?.use { android.graphics.BitmapFactory.decodeStream(it, null, bounds) }
            var sample = 1
            val maxSide = maxOf(bounds.outWidth, bounds.outHeight)
            while (maxSide / sample > 1600) sample *= 2

            val opts = android.graphics.BitmapFactory.Options().apply { inSampleSize = sample }
            val bmp = contentResolver.openInputStream(uri)?.use { android.graphics.BitmapFactory.decodeStream(it, null, opts) } ?: return null
            val scale = 1024f / maxOf(bmp.width, bmp.height)
            val scaled = if (scale < 1f) android.graphics.Bitmap.createScaledBitmap(bmp, (bmp.width * scale).toInt(), (bmp.height * scale).toInt(), true) else bmp
            val out = java.io.ByteArrayOutputStream()
            scaled.compress(android.graphics.Bitmap.CompressFormat.JPEG, 75, out)
            android.util.Base64.encodeToString(out.toByteArray(), android.util.Base64.NO_WRAP)
        } catch (e: Exception) { null }
    }

    private fun photoPrompt(): String {
        return "Kamu membantu aplikasi keselamatan pejalan kaki di Surabaya. " +
                "Nilai HANYA kondisi fisik jalan yang terlihat di foto: pencahayaan, keramaian, dan permukaan jalan.\n" +
                "Jawab dengan tepat dua baris, tanpa tambahan lain:\n" +
                "KATEGORI: <pilih satu: Jalan gelap | Sepi | Jalan rusak | Tidak ada masalah | Foto tidak jelas>\n" +
                "ALASAN: <satu kalimat bahasa Indonesia berdasarkan apa yang terlihat>"
    }

    private fun analyzePhoto(uri: Uri) {
        photoBusy = true
        enableBtn(btnPhoto, false)
        aiCard.visibility = View.GONE
        aiLoading.visibility = View.VISIBLE

        Thread {
            val b64 = encodePhoto(uri)
            deletePhoto(uri)
            runOnUiThread {
                if (b64 == null) {
                    finishPhoto()
                    showInfo("Foto gagal diproses", "Coba ambil foto lagi.")
                } else {
                    GeminiClient.ask(
                        photoPrompt(),
                        onResult = { text -> finishPhoto(); handlePhotoResult(text) },
                        onError = { msg -> finishPhoto(); showInfo("AI belum bisa menganalisis foto", msg) },
                        imageBase64 = b64
                    )
                }
            }
        }.start()
    }

    private fun finishPhoto() {
        photoBusy = false
        enableBtn(btnPhoto, true)
        aiLoading.visibility = View.GONE
    }

    private fun handlePhotoResult(text: String) {
        val lines = text.lines()
        val catLine = lines.firstOrNull { it.trim().startsWith("KATEGORI", ignoreCase = true) } ?: ""
        val reason = lines.firstOrNull { it.trim().startsWith("ALASAN", ignoreCase = true) }?.substringAfter(":")?.trim() ?: text.trim()

        val picked: String? = when {
            catLine.contains("gelap", ignoreCase = true) -> categories[0]
            catLine.contains("sepi", ignoreCase = true) -> categories[1]
            catLine.contains("rusak", ignoreCase = true) || catLine.contains("lubang", ignoreCase = true) -> categories[3]
            else -> null
        }
        val point = photoPoint

        if (picked != null && point != null) {
            AlertDialog.Builder(this)
                .setTitle("AI menilai: $picked")
                .setMessage("$reason\n\nSimpan titik ini ke peta agar membantu mahasiswa lain yang lewat?")
                .setPositiveButton("Simpan laporan") { _, _ ->
                    val report = Report(point.latitude, point.longitude, picked, System.currentTimeMillis())
                    reports.add(report)
                    addMarker(report)
                    saveReports()
                    Toast.makeText(this, "Laporan tersimpan", Toast.LENGTH_SHORT).show()
                }
                .setNegativeButton("Jangan simpan", null)
                .show()
        } else {
            showInfo("Hasil analisis foto", reason)
        }
    }

    private fun showInfo(title: String, message: String) {
        AlertDialog.Builder(this).setTitle(title).setMessage(message).setPositiveButton("Tutup", null).show()
    }

    private fun updateLight(lux: Float) {
        currentLux = lux
        val dark = lux < 10f
        val label = when {
            dark -> "gelap"
            lux < 200f -> "redup"
            else -> "terang"
        }
        tvSensor.text = "${lux.toInt()} lx · $label"
        tvSensor.setTextColor(if (dark) Ui.WARN else (if (isNightMapActive) Color.parseColor("#CBD5E1") else Ui.SLATE))
        tvSensor.background = Ui.round(
            if (dark) ColorUtils.setAlphaComponent(Ui.WARN, 40)
            else (if (isNightMapActive) Color.parseColor("#1E293B") else Ui.CHIP),
            12
        )
        if (manualNightOverride == null) applyThemeMode(dark, manual = false)
    }

    private fun getContact(): String? = prefs.getString("sos_contact", null)

    private fun askContact(onSaved: () -> Unit) {
        val input = EditText(this)
        input.inputType = android.text.InputType.TYPE_CLASS_PHONE
        input.hint = "Nomor kontak darurat, mis. 0812xxxxxxx"
        input.setText(getContact() ?: "")
        AlertDialog.Builder(this)
            .setTitle("Kontak darurat")
            .setMessage("Nomor ini disimpan lokal untuk mengirim pesan SOS otomatis saat darurat.")
            .setView(input)
            .setPositiveButton("Simpan") { _, _ ->
                val number = input.text.toString().trim()
                if (number.length >= 6) {
                    prefs.edit().putString("sos_contact", number).apply()
                    onSaved()
                } else Toast.makeText(this, "Nomor tidak valid", Toast.LENGTH_SHORT).show()
            }
            .setNegativeButton("Batal", null)
            .show()
    }

    private fun startSos(fromImpact: Boolean) {
        if (sosDialog?.isShowing == true) return
        if (getContact() == null) {
            askContact { startSos(fromImpact) }
            return
        }
        val dialog = AlertDialog.Builder(this)
            .setTitle(if (fromImpact) "Guncangan keras terdeteksi!" else "Kirim SOS Darurat?")
            .setMessage("SOS dikirim dalam 10 detik...")
            .setCancelable(false)
            .setPositiveButton("Kirim sekarang") { _, _ -> sosTimer?.cancel(); sendSos() }
            .setNegativeButton("Batalkan, saya aman") { _, _ -> sosTimer?.cancel() }
            .create()
        dialog.show()
        sosDialog = dialog

        sosTimer?.cancel()
        sosTimer = object : android.os.CountDownTimer(10000, 1000) {
            override fun onTick(ms: Long) { dialog.setMessage("SOS dikirim dalam ${ms / 1000 + 1} detik...") }
            override fun onFinish() { if (dialog.isShowing) { dialog.dismiss(); sendSos() } }
        }.start()
    }

    private fun sendSos() {
        val number = getContact() ?: return
        val loc = myLocationOverlay?.myLocation
        val link = if (loc != null && loc.latitude < -6.0 && loc.latitude > -8.5) {
            "https://maps.google.com/?q=${loc.latitude},${loc.longitude}"
        } else "https://maps.google.com/?q=-7.2797,112.7975"
        val text = "SOS! Saya butuh bantuan segera. Posisi saya saat ini: $link (Dikirim via SafeWay)"
        try {
            val intent = Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:$number"))
            intent.putExtra("sms_body", text)
            startActivity(intent)
        } catch (e: Exception) {
            Toast.makeText(this, "Tidak ada aplikasi SMS di HP ini", Toast.LENGTH_LONG).show()
        }
    }

    override fun onResume() {
        super.onResume()
        map.onResume()
        myLocationOverlay?.enableMyLocation()
        sensors?.start()
    }

    override fun onPause() {
        super.onPause()
        map.onPause()
        myLocationOverlay?.disableMyLocation()
        sensors?.stop()
    }
}