package com.example.safeway

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Paint
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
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
import org.osmdroid.tileprovider.tilesource.TileSourceFactory
import org.osmdroid.util.BoundingBox
import org.osmdroid.util.GeoPoint
import org.osmdroid.views.CustomZoomButtonsController
import org.osmdroid.views.MapView
import org.osmdroid.views.overlay.MapEventsOverlay
import org.osmdroid.views.overlay.Marker
import org.osmdroid.views.overlay.Overlay
import org.osmdroid.views.overlay.Polyline
import org.osmdroid.views.overlay.mylocation.GpsMyLocationProvider
import org.osmdroid.views.overlay.mylocation.MyLocationNewOverlay
import java.net.HttpURLConnection
import java.net.URL
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

private const val MATCH = ViewGroup.LayoutParams.MATCH_PARENT
private const val WRAP = ViewGroup.LayoutParams.WRAP_CONTENT

data class Report(
    val lat: Double,
    val lon: Double,
    val category: String,
    val time: Long
)

data class RawRoute(
    val points: List<GeoPoint>,
    val distanceM: Double,
    val durationS: Double
)

data class ScoreResult(
    val score: Int,
    val nearby: Int,
    val counts: Map<String, Int>
)

data class RouteOption(
    val points: List<GeoPoint>,
    val distanceM: Double,
    val durationS: Double,
    val score: Int,
    val nearby: Int,
    val counts: Map<String, Int>
)

class MainActivity : AppCompatActivity() {

    companion object {
        // Server demo OSRM (profil mobil/motor). Hanya untuk demo, jangan dipakai berat.
        const val ROUTING_BASE = "https://router.project-osrm.org/route/v1/driving/"

        // true = peta jalan biasa (OSM). Kalau muncul tulisan "Access blocked",
        // ubah ke false untuk memakai peta kontur sementara.
        const val USE_MAPNIK = true
    }

    private lateinit var map: MapView
    private lateinit var uiLayer: FrameLayout
    private lateinit var topCard: LinearLayout
    private lateinit var ivLogo: ImageView
    private lateinit var tvTitle: TextView
    private lateinit var tvSubtitle: TextView
    private lateinit var tvSensor: TextView
    private lateinit var btnReport: TextView
    private lateinit var btnLocate: ImageView
    private lateinit var btnSos: TextView
    private lateinit var sheet: LinearLayout
    private lateinit var handle: View
    private lateinit var tvRoute: TextView
    private lateinit var tvHint: TextView
    private lateinit var routesBox: LinearLayout
    private lateinit var tvNote: TextView
    private lateinit var aiLoading: View
    private lateinit var tvAiLoading: TextView
    private lateinit var aiCard: LinearLayout
    private lateinit var tvAiTitle: TextView
    private lateinit var tvAi: TextView
    private lateinit var btnAi: TextView
    private lateinit var btnPhoto: TextView

    private var sensors: SafetySensors? = null
    private var sosDialog: AlertDialog? = null
    private var sosTimer: android.os.CountDownTimer? = null

    private var photoUri: android.net.Uri? = null
    private var photoPoint: GeoPoint? = null
    private var photoBusy = false

    private var myLocationOverlay: MyLocationNewOverlay? = null
    private var destMarker: Marker? = null
    private val routeOverlays = mutableListOf<Overlay>()
    private var lastOptions: List<RouteOption> = emptyList()
    private var bestIndex = 0
    private var selectedRoute = 0
    private var aiToken = 0

    private val reports = mutableListOf<Report>()
    private val markers = mutableMapOf<Report, Marker>()

    private val categories = arrayOf(
        "Jalan gelap (tanpa lampu)",
        "Sepi / minim keramaian",
        "Rawan kriminal",
        "Jalan rusak / berlubang"
    )

    private val prefs by lazy { getSharedPreferences("safeway_data", MODE_PRIVATE) }

    private val locationPermission =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            if (granted) {
                setupLocation()
            } else {
                Toast.makeText(this, "Izin lokasi dibutuhkan untuk SafeWay", Toast.LENGTH_LONG).show()
            }
        }

    private val takePhoto =
        registerForActivityResult(ActivityResultContracts.TakePicture()) { success ->
            val uri = photoUri
            if (success && uri != null) {
                analyzePhoto(uri)
            } else if (uri != null) {
                Thread { deletePhoto(uri) }.start()
            }
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)

        Configuration.getInstance().load(
            applicationContext,
            getSharedPreferences("osmdroid", MODE_PRIVATE)
        )
        Configuration.getInstance().userAgentValue =
            "SafeWayApp/1.0 (tugas kuliah ITS; kontak: zarakalisa08@gmail.com)"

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
        reports.forEach { addMarker(it) }

        if (ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION)
            == PackageManager.PERMISSION_GRANTED
        ) {
            setupLocation()
        } else {
            locationPermission.launch(Manifest.permission.ACCESS_FINE_LOCATION)
        }
    }

    // ---------- Penyiapan tampilan ----------

    private fun bindViews() {
        map = findViewById(R.id.map)
        uiLayer = findViewById(R.id.uiLayer)
        topCard = findViewById(R.id.topCard)
        ivLogo = findViewById(R.id.ivLogo)
        tvTitle = findViewById(R.id.tvTitle)
        tvSubtitle = findViewById(R.id.tvSubtitle)
        tvSensor = findViewById(R.id.tvSensor)
        btnReport = findViewById(R.id.btnReport)
        btnLocate = findViewById(R.id.btnLocate)
        btnSos = findViewById(R.id.btnSos)
        sheet = findViewById(R.id.sheet)
        handle = findViewById(R.id.handle)
        tvRoute = findViewById(R.id.tvRoute)
        tvHint = findViewById(R.id.tvHint)
        routesBox = findViewById(R.id.routesBox)
        tvNote = findViewById(R.id.tvNote)
        aiLoading = findViewById(R.id.aiLoading)
        tvAiLoading = findViewById(R.id.tvAiLoading)
        aiCard = findViewById(R.id.aiCard)
        tvAiTitle = findViewById(R.id.tvAiTitle)
        tvAi = findViewById(R.id.tvAi)
        btnAi = findViewById(R.id.btnAi)
        btnPhoto = findViewById(R.id.btnPhoto)
    }

    private fun styleUi() {
        // Kartu atas
        topCard.background = Ui.round(Ui.WHITE, 22)
        topCard.elevation = Ui.dp(8).toFloat()
        ivLogo.background = Ui.oval(Ui.INK)
        ivLogo.setImageDrawable(Ui.icon(this, R.drawable.ic_shield, Ui.WHITE))
        tvTitle.setTextColor(Ui.INK); Ui.bold(tvTitle)
        tvSubtitle.setTextColor(Ui.SLATE); Ui.reg(tvSubtitle)
        tvSensor.setTextColor(Ui.SLATE); Ui.semi(tvSensor)
        tvSensor.background = Ui.round(Ui.CHIP, 12)

        // Tombol mengambang
        btnReport.background = Ui.ripple(Ui.round(Ui.WHITE, 24))
        btnReport.elevation = Ui.dp(6).toFloat()
        btnReport.setTextColor(Ui.INK); Ui.semi(btnReport)
        Ui.startIcon(btnReport, Ui.icon(this, R.drawable.ic_plus, Ui.INK), 18, 8)

        btnLocate.background = Ui.ripple(Ui.oval(Ui.WHITE))
        btnLocate.elevation = Ui.dp(6).toFloat()
        btnLocate.setImageDrawable(Ui.icon(this, R.drawable.ic_locate, Ui.INK))

        btnSos.background = Ui.ripple(Ui.oval(Ui.DANGER), Color.parseColor("#33FFFFFF"))
        btnSos.elevation = Ui.dp(6).toFloat()
        btnSos.setTextColor(Color.WHITE); Ui.bold(btnSos)

        // Bottom sheet
        sheet.background = Ui.topRound(Ui.WHITE, 28)
        sheet.elevation = Ui.dp(16).toFloat()
        handle.background = Ui.round(Ui.LINE, 2)
        tvRoute.setTextColor(Ui.INK); Ui.bold(tvRoute)
        tvHint.setTextColor(Ui.SLATE); Ui.reg(tvHint)
        tvNote.setTextColor(Ui.SLATE); Ui.reg(tvNote)
        tvAiLoading.setTextColor(Ui.SLATE); Ui.reg(tvAiLoading)

        aiCard.background = Ui.round(Ui.BRAND_SOFT, 16)
        tvAiTitle.setTextColor(Ui.BRAND); Ui.semi(tvAiTitle)
        Ui.startIcon(tvAiTitle, Ui.icon(this, R.drawable.ic_spark, Ui.BRAND), 14, 6)
        tvAi.setTextColor(Ui.INK); Ui.reg(tvAi)

        btnAi.background = Ui.ripple(Ui.round(Ui.INK, 16), Color.parseColor("#33FFFFFF"))
        btnAi.setTextColor(Color.WHITE); Ui.semi(btnAi)
        Ui.startIcon(btnAi, Ui.icon(this, R.drawable.ic_spark, Color.WHITE), 16, 8)
        enableBtn(btnAi, false)

        btnPhoto.background = Ui.ripple(Ui.round(Ui.CHIP, 16))
        btnPhoto.setTextColor(Ui.INK); Ui.semi(btnPhoto)
        Ui.startIcon(btnPhoto, Ui.icon(this, R.drawable.ic_camera, Ui.INK), 18, 8)
    }

    private fun setupInsets() {
        ViewCompat.setOnApplyWindowInsetsListener(uiLayer) { _, insets ->
            val b = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            uiLayer.setPadding(b.left, b.top, b.right, 0)
            sheet.setPadding(Ui.dp(20), Ui.dp(10), Ui.dp(20), Ui.dp(20) + b.bottom)
            insets
        }
    }

    private fun setupMap() {
        map.zoomController.setVisibility(CustomZoomButtonsController.Visibility.NEVER)

        // Peta dari MapTiler (bukan server OpenStreetMap)
        map.setTileSource(
            org.osmdroid.tileprovider.tilesource.XYTileSource(
                "MapTilerStreets", 0, 20, 256, ".png?key=" + Secrets.MAPTILER_KEY,
                arrayOf("https://api.maptiler.com/maps/streets-v4/256/")
            )
        )
        map.maxZoomLevel = 19.0
        map.setMultiTouchControls(true)
        map.isTilesScaledToDpi = true

        // Peta dibuat lebih kalem (saturasi turun, sedikit lebih terang)
        val cm = ColorMatrix()
        cm.setSaturation(0.3f)
        val lighten = ColorMatrix(
            floatArrayOf(
                0.95f, 0f, 0f, 0f, 10f,
                0f, 0.95f, 0f, 0f, 10f,
                0f, 0f, 0.95f, 0f, 10f,
                0f, 0f, 0f, 1f, 0f
            )
        )
        cm.postConcat(lighten)
        map.overlayManager.tilesOverlay.setColorFilter(ColorMatrixColorFilter(cm))

        map.controller.setZoom(16.0)
        map.controller.setCenter(GeoPoint(-7.2819, 112.7948)) // ITS

        // Ketuk = pilih tujuan, tekan lama = lapor titik rawan
        val receiver = object : MapEventsReceiver {
            override fun singleTapConfirmedHelper(p: GeoPoint?): Boolean {
                p?.let { setDestination(it) }
                return true
            }

            override fun longPressHelper(p: GeoPoint?): Boolean {
                p?.let { showCategoryDialog(it) }
                return true
            }
        }
        map.overlays.add(MapEventsOverlay(receiver))
    }

    private fun setupActions() {
        btnReport.setOnClickListener {
            val loc = myLocationOverlay?.myLocation
            if (loc == null) {
                Toast.makeText(this, "Lokasi belum didapat, tunggu sebentar", Toast.LENGTH_SHORT).show()
            } else {
                showCategoryDialog(GeoPoint(loc.latitude, loc.longitude))
            }
        }
        btnLocate.setOnClickListener {
            val loc = myLocationOverlay?.myLocation
            if (loc == null) {
                Toast.makeText(this, "Lokasi belum didapat, tunggu sebentar", Toast.LENGTH_SHORT).show()
            } else {
                map.controller.setZoom(17.0)
                map.controller.animateTo(GeoPoint(loc.latitude, loc.longitude))
            }
        }
        btnSos.setOnClickListener { startSos(false) }
        btnSos.setOnLongClickListener { askContact { }; true } // tekan lama = ubah kontak
        btnAi.setOnClickListener { askAi() }
        btnPhoto.setOnClickListener { startPhoto() }
    }

    private fun enableBtn(v: View, on: Boolean) {
        v.isEnabled = on
        v.alpha = if (on) 1f else 0.4f
    }

    private fun setHeading(title: String, hint: String?) {
        tvRoute.text = title
        if (hint == null) {
            tvHint.visibility = View.GONE
        } else {
            tvHint.text = hint
            tvHint.visibility = View.VISIBLE
        }
    }

    private fun setupLocation() {
        val overlay = MyLocationNewOverlay(GpsMyLocationProvider(this), map)
        val dot = Ui.locationBitmap(34)
        overlay.setPersonIcon(dot)
        overlay.setPersonAnchor(0.5f, 0.5f)
        overlay.setDirectionArrow(dot, dot)
        overlay.setDirectionAnchor(0.5f, 0.5f)
        overlay.enableMyLocation()
        overlay.runOnFirstFix {
            runOnUiThread {
                overlay.myLocation?.let {
                    map.controller.setZoom(17.0)
                    map.controller.animateTo(it)
                }
            }
        }
        map.overlays.add(overlay)
        myLocationOverlay = overlay
    }

    // ---------- Laporan titik rawan ----------

    private fun categoryColor(cat: String): Int = when (cat) {
        categories[0] -> Color.parseColor("#475569")
        categories[1] -> Color.parseColor("#8B7BD8")
        categories[2] -> Ui.DANGER
        else -> Ui.WARN
    }

    private fun showCategoryDialog(point: GeoPoint) {
        AlertDialog.Builder(this)
            .setTitle("Jenis laporan")
            .setItems(categories) { _, which ->
                val report = Report(
                    point.latitude, point.longitude,
                    categories[which], System.currentTimeMillis()
                )
                reports.add(report)
                addMarker(report)
                saveReports()
                Toast.makeText(this, "Laporan tersimpan", Toast.LENGTH_SHORT).show()
            }
            .setNegativeButton("Batal", null)
            .show()
    }

    private fun addMarker(report: Report) {
        val marker = Marker(map)
        marker.position = GeoPoint(report.lat, report.lon)
        marker.icon = Ui.markerDot(categoryColor(report.category), 22, 3)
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
            arr.put(
                JSONObject()
                    .put("lat", it.lat)
                    .put("lon", it.lon)
                    .put("cat", it.category)
                    .put("time", it.time)
            )
        }
        prefs.edit().putString("reports", arr.toString()).apply()
    }

    private fun loadReports() {
        val json = prefs.getString("reports", "[]") ?: "[]"
        val arr = JSONArray(json)
        for (i in 0 until arr.length()) {
            val o = arr.getJSONObject(i)
            reports.add(
                Report(o.getDouble("lat"), o.getDouble("lon"), o.getString("cat"), o.getLong("time"))
            )
        }
    }

    // ---------- Rute dan skor keamanan ----------

    private fun setDestination(dest: GeoPoint) {
        val loc = myLocationOverlay?.myLocation
        if (loc == null) {
            Toast.makeText(this, "Lokasi belum didapat, tunggu sebentar", Toast.LENGTH_SHORT).show()
            return
        }

        destMarker?.let { map.overlays.remove(it) }
        val m = Marker(map)
        m.position = dest
        m.icon = Ui.markerDot(Ui.INK, 26, 4)
        m.setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_CENTER)
        m.setOnMarkerClickListener { _, _ -> true }
        map.overlays.add(m)
        destMarker = m

        clearRoutes()
        setHeading("Mencari rute...", null)
        tvSubtitle.text = "Mencari rute..."
        map.invalidate()

        fetchRoutes(GeoPoint(loc.latitude, loc.longitude), dest)
    }

    private fun fetchRoutes(from: GeoPoint, to: GeoPoint) {
        Thread {
            try {
                val url = URL(
                    "$ROUTING_BASE${from.longitude},${from.latitude};" +
                            "${to.longitude},${to.latitude}" +
                            "?overview=full&geometries=geojson&alternatives=true"
                )
                val conn = url.openConnection() as HttpURLConnection
                conn.setRequestProperty("User-Agent", Configuration.getInstance().userAgentValue)
                conn.connectTimeout = 15000
                conn.readTimeout = 15000
                val text = conn.inputStream.bufferedReader().use { it.readText() }
                conn.disconnect()

                val root = JSONObject(text)
                if (root.getString("code") != "Ok") throw Exception("Rute tidak ditemukan")

                val routesJson = root.getJSONArray("routes")
                val raws = mutableListOf<RawRoute>()
                for (i in 0 until routesJson.length()) {
                    val r = routesJson.getJSONObject(i)
                    val coords = r.getJSONObject("geometry").getJSONArray("coordinates")
                    val pts = mutableListOf<GeoPoint>()
                    for (j in 0 until coords.length()) {
                        val c = coords.getJSONArray(j)
                        pts.add(GeoPoint(c.getDouble(1), c.getDouble(0))) // [lon, lat]
                    }
                    raws.add(RawRoute(pts, r.getDouble("distance"), r.getDouble("duration")))
                }
                runOnUiThread { showRoutes(raws) }
            } catch (e: Exception) {
                runOnUiThread {
                    setHeading("Rute belum bisa diambil", "Cek internet lalu ketuk tujuan lagi.")
                    tvSubtitle.text = "Ketuk peta untuk memilih tujuan"
                }
            }
        }.start()
    }

    private fun showRoutes(raws: List<RawRoute>) {
        clearRoutes()

        val options = raws.map {
            val s = computeScore(it.points)
            RouteOption(it.points, it.distanceM, it.durationS, s.score, s.nearby, s.counts)
        }
        if (options.isEmpty()) {
            setHeading("Rute tidak ditemukan", "Coba pilih tujuan lain.")
            return
        }

        lastOptions = options
        bestIndex = options.indices.maxByOrNull { options[it].score } ?: 0
        selectedRoute = bestIndex
        enableBtn(btnAi, true)

        setHeading("Pilih rute pulang", null)
        tvSubtitle.text = "Rute paling aman: skor ${options[bestIndex].score}"
        tvNote.text = "Skor 0-100 adalah estimasi dari laporan pengguna." +
                if (isNight()) " Malam hari: skor dikurangi 10." else ""
        tvNote.visibility = View.VISIBLE

        renderRoutes()

        // Bingkai rute terbaik di peta
        val pts = options[bestIndex].points
        map.post {
            try {
                map.zoomToBoundingBox(BoundingBox.fromGeoPoints(pts), true, Ui.dp(90))
            } catch (e: Exception) {
                // abaikan kalau peta belum siap
            }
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

        val card = LinearLayout(this)
        card.orientation = LinearLayout.HORIZONTAL
        card.gravity = Gravity.CENTER_VERTICAL
        card.setPadding(Ui.dp(12), Ui.dp(10), Ui.dp(12), Ui.dp(10))
        card.background = Ui.ripple(
            Ui.round(
                if (selected) Ui.SELECTED else Ui.WHITE, 16,
                if (selected) Ui.INK else Ui.LINE,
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
        badge.textSize = 18f
        badge.setTextColor(color)
        Ui.bold(badge)
        badge.background = Ui.round(ColorUtils.setAlphaComponent(color, 36), 14)
        badge.layoutParams = LinearLayout.LayoutParams(Ui.dp(48), Ui.dp(48))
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
        name.text = "Rute ${i + 1}"
        name.textSize = 15f
        name.setTextColor(Ui.INK)
        Ui.semi(name)
        row.addView(name)

        if (i == bestIndex) {
            val tag = TextView(this)
            tag.text = "Paling aman"
            tag.textSize = 10f
            tag.setTextColor(Ui.SAFE)
            Ui.semi(tag)
            tag.setPadding(Ui.dp(8), Ui.dp(3), Ui.dp(8), Ui.dp(3))
            tag.background = Ui.round(ColorUtils.setAlphaComponent(Ui.SAFE, 30), 10)
            val tagLp = LinearLayout.LayoutParams(WRAP, WRAP)
            tagLp.marginStart = Ui.dp(8)
            tag.layoutParams = tagLp
            row.addView(tag)
        }

        val km = String.format(Locale("id", "ID"), "%.1f", o.distanceM / 1000)
        val mnt = (o.durationS / 60).toInt()
        val meta = TextView(this)
        meta.text = "$km km · $mnt mnt · ${o.nearby} laporan"
        meta.textSize = 12f
        meta.setTextColor(Ui.SLATE)
        Ui.reg(meta)
        val metaLp = LinearLayout.LayoutParams(WRAP, WRAP)
        metaLp.topMargin = Ui.dp(2)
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

        // Rute terpilih dimasukkan dulu supaya berada paling atas
        val order = listOf(selectedRoute) + lastOptions.indices.filter { it != selectedRoute }
        order.forEach { idx ->
            val o = lastOptions[idx]
            val sel = idx == selectedRoute
            val color = scoreColor(o.score)
            val lineColor = if (sel) color else ColorUtils.setAlphaComponent(color, 150)
            val casingColor = if (sel) Color.WHITE else ColorUtils.setAlphaComponent(Color.WHITE, 140)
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

    private fun isNight(): Boolean {
        val hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
        return hour >= 21 || hour < 5
    }

    private fun computeScore(points: List<GeoPoint>): ScoreResult {
        var score = 100.0
        var nearby = 0
        val counts = mutableMapOf<String, Int>()
        for (r in reports) {
            val d = distanceToRoute(GeoPoint(r.lat, r.lon), points)
            if (d <= 50.0) {
                nearby++
                counts[r.category] = (counts[r.category] ?: 0) + 1
                score -= when (r.category) {
                    categories[2] -> 15.0 // rawan kriminal
                    categories[0] -> 10.0 // jalan gelap
                    categories[1] -> 8.0  // sepi
                    else -> 3.0           // jalan rusak
                }
            }
        }
        if (isNight()) score -= 10.0
        return ScoreResult(score.coerceIn(0.0, 100.0).toInt(), nearby, counts)
    }

    private fun distanceToRoute(p: GeoPoint, route: List<GeoPoint>): Double {
        var min = Double.MAX_VALUE
        for (i in 0 until route.size - 1) {
            val d = distToSegment(p, route[i], route[i + 1])
            if (d < min) min = d
        }
        return min
    }

    // Jarak titik ke ruas garis, dalam meter (pendekatan datar, cukup akurat untuk jarak pendek)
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
        tvNote.visibility = View.GONE
        lastOptions = emptyList()
        aiToken++ // batalkan hasil AI yang masih menggantung
        if (!photoBusy) aiLoading.visibility = View.GONE
        aiCard.visibility = View.GONE
        enableBtn(btnAi, false)
    }

    // ---------- AI (Gemini): ringkasan rute ----------

    private fun buildPrompt(): String {
        val sb = StringBuilder()
        sb.append("Kamu adalah asisten keselamatan perjalanan untuk mahasiswa di Surabaya. ")
        sb.append("Berikut data pilihan rute pulang. Skor 0-100 (makin tinggi makin aman) ")
        sb.append("adalah estimasi dari laporan pengguna aplikasi, bukan data resmi kepolisian.\n")
        sb.append("Waktu perjalanan: ${if (isNight()) "malam hari" else "siang/sore hari"}.\n\n")
        lastOptions.forEachIndexed { i, o ->
            val km = String.format(Locale("id", "ID"), "%.1f", o.distanceM / 1000)
            val mnt = (o.durationS / 60).toInt()
            val detail = if (o.counts.isEmpty()) {
                "tidak ada laporan di dekat rute"
            } else {
                o.counts.entries.joinToString(", ") { "${it.key}: ${it.value}" }
            }
            sb.append("Rute ${i + 1}: skor ${o.score}, $km km, $mnt menit, laporan di dekat rute -> $detail\n")
        }
        sb.append("\nTugasmu, dalam bahasa Indonesia dan maksimal 4 kalimat: ")
        sb.append("bandingkan rute-rute tersebut, rekomendasikan satu rute beserta alasannya, ")
        sb.append("lalu beri satu tips keselamatan singkat. ")
        sb.append("Hanya gunakan data di atas, jangan mengarang kejadian atau lokasi.")
        return sb.toString()
    }

    // Ringkasan cadangan yang dihitung app sendiri (tanpa AI)
    private fun localSummary(): String {
        val best = lastOptions.maxByOrNull { it.score } ?: return ""
        val bestNo = lastOptions.indexOf(best) + 1
        val sb = StringBuilder("Rute $bestNo paling aman dengan skor ${best.score}")
        if (best.nearby == 0) {
            sb.append(" dan tidak ada laporan titik rawan di dekat rute.")
        } else {
            val detail = best.counts.entries.joinToString(", ") { "${it.key}: ${it.value}" }
            sb.append(", dengan ${best.nearby} laporan di dekat rute ($detail).")
        }
        if (lastOptions.size > 1) {
            val worst = lastOptions.minByOrNull { it.score }!!
            if (worst !== best) {
                sb.append(" Rute ${lastOptions.indexOf(worst) + 1} paling rendah (skor ${worst.score}).")
            }
        }
        if (isNight()) {
            sb.append(" Karena malam hari, pilih jalan yang ramai dan beri tahu teman sebelum berangkat.")
        } else {
            sb.append(" Tetap waspada dan bagikan perjalananmu ke teman.")
        }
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
                    showAiCard("Saran AI", text)
                }
            },
            onError = { msg ->
                if (token == aiToken) {
                    if (!photoBusy) aiLoading.visibility = View.GONE
                    enableBtn(btnAi, true)
                    showAiCard(
                        "AI belum bisa dihubungi",
                        "$msg.\n\nRingkasan otomatis (tanpa AI):\n${localSummary()}"
                    )
                }
            }
        )
    }

    // ---------- Kamera dan analisis foto (Gemini vision) ----------

    private fun startPhoto() {
        if (photoBusy) return
        val loc = myLocationOverlay?.myLocation
        if (loc == null) {
            Toast.makeText(this, "Lokasi belum didapat, tunggu sebentar", Toast.LENGTH_SHORT).show()
            return
        }
        photoPoint = GeoPoint(loc.latitude, loc.longitude)

        val values = android.content.ContentValues().apply {
            put(android.provider.MediaStore.Images.Media.DISPLAY_NAME, "safeway_${System.currentTimeMillis()}.jpg")
            put(android.provider.MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
        }
        val uri = contentResolver.insert(android.provider.MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
        if (uri == null) {
            Toast.makeText(this, "Tidak bisa menyiapkan foto", Toast.LENGTH_SHORT).show()
            return
        }
        photoUri = uri
        try {
            takePhoto.launch(uri)
        } catch (e: Exception) {
            Toast.makeText(this, "Tidak bisa membuka kamera", Toast.LENGTH_SHORT).show()
            Thread { deletePhoto(uri) }.start()
        }
    }

    private fun deletePhoto(uri: android.net.Uri) {
        try {
            contentResolver.delete(uri, null, null)
        } catch (e: Exception) {
            // abaikan
        }
    }

    // Kecilkan foto lalu ubah ke base64 supaya cepat dan hemat kuota
    private fun encodePhoto(uri: android.net.Uri): String? {
        return try {
            val bounds = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
            contentResolver.openInputStream(uri)?.use {
                android.graphics.BitmapFactory.decodeStream(it, null, bounds)
            }
            var sample = 1
            val maxSide = maxOf(bounds.outWidth, bounds.outHeight)
            while (maxSide / sample > 1600) sample *= 2

            val opts = android.graphics.BitmapFactory.Options().apply { inSampleSize = sample }
            val bmp = contentResolver.openInputStream(uri)?.use {
                android.graphics.BitmapFactory.decodeStream(it, null, opts)
            } ?: return null

            val scale = 1024f / maxOf(bmp.width, bmp.height)
            val scaled = if (scale < 1f) {
                android.graphics.Bitmap.createScaledBitmap(
                    bmp, (bmp.width * scale).toInt(), (bmp.height * scale).toInt(), true
                )
            } else {
                bmp
            }
            val out = java.io.ByteArrayOutputStream()
            scaled.compress(android.graphics.Bitmap.CompressFormat.JPEG, 75, out)
            android.util.Base64.encodeToString(out.toByteArray(), android.util.Base64.NO_WRAP)
        } catch (e: Exception) {
            null
        }
    }

    private fun photoPrompt(): String {
        return "Kamu membantu aplikasi keselamatan pejalan kaki di Surabaya. " +
                "Nilai HANYA kondisi fisik jalan yang terlihat di foto: pencahayaan, keramaian " +
                "(ada tidaknya orang atau kendaraan), dan kondisi permukaan jalan. " +
                "Jangan menilai tingkat kejahatan dan jangan menebak identitas atau niat siapa pun.\n" +
                "Jawab dengan tepat dua baris, tanpa tambahan lain:\n" +
                "KATEGORI: <pilih satu: Jalan gelap | Sepi | Jalan rusak | Tidak ada masalah | Foto tidak jelas>\n" +
                "ALASAN: <satu kalimat bahasa Indonesia berdasarkan apa yang terlihat>"
    }

    private fun analyzePhoto(uri: android.net.Uri) {
        photoBusy = true
        enableBtn(btnPhoto, false)
        aiCard.visibility = View.GONE
        aiLoading.visibility = View.VISIBLE

        Thread {
            val b64 = encodePhoto(uri)
            deletePhoto(uri) // hapus foto dari galeri setelah dikecilkan
            runOnUiThread {
                if (b64 == null) {
                    finishPhoto()
                    showInfo("Foto gagal diproses", "Coba ambil foto lagi.")
                } else {
                    GeminiClient.ask(
                        photoPrompt(),
                        onResult = { text ->
                            finishPhoto()
                            handlePhotoResult(text)
                        },
                        onError = { msg ->
                            finishPhoto()
                            showInfo(
                                "AI belum bisa menganalisis foto",
                                "$msg. Coba lagi beberapa saat lagi."
                            )
                        },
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
        val reason = lines.firstOrNull { it.trim().startsWith("ALASAN", ignoreCase = true) }
            ?.substringAfter(":")?.trim()
            ?: text.trim()

        val picked: String? = when {
            catLine.contains("gelap", ignoreCase = true) -> categories[0]
            catLine.contains("sepi", ignoreCase = true) -> categories[1]
            catLine.contains("rusak", ignoreCase = true) ||
                    catLine.contains("lubang", ignoreCase = true) -> categories[3]
            else -> null
        }
        val point = photoPoint

        if (picked != null && point != null) {
            AlertDialog.Builder(this)
                .setTitle("AI menilai: $picked")
                .setMessage(
                    "$reason\n\nAI bisa keliru, periksa sendiri. " +
                            "Simpan sebagai laporan di lokasi tempat kamu memotret?"
                )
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
        AlertDialog.Builder(this)
            .setTitle(title)
            .setMessage(message)
            .setPositiveButton("Tutup", null)
            .show()
    }

    // ---------- Sensor cahaya, accelerometer, dan SOS ----------

    private fun updateLight(lux: Float) {
        val dark = lux < 10f
        val label = when {
            dark -> "gelap"
            lux < 200f -> "redup"
            else -> "terang"
        }
        tvSensor.text = "${lux.toInt()} lx · $label"
        tvSensor.setTextColor(if (dark) Ui.WARN else Ui.SLATE)
        tvSensor.background = Ui.round(
            if (dark) ColorUtils.setAlphaComponent(Ui.WARN, 40) else Ui.CHIP, 12
        )
    }

    private fun getContact(): String? = prefs.getString("sos_contact", null)

    private fun askContact(onSaved: () -> Unit) {
        val input = android.widget.EditText(this)
        input.inputType = android.text.InputType.TYPE_CLASS_PHONE
        input.hint = "Nomor kontak darurat, mis. 0812xxxxxxx"
        input.setText(getContact() ?: "")
        AlertDialog.Builder(this)
            .setTitle("Kontak darurat")
            .setMessage("Nomor ini hanya disimpan di HP ini dan dipakai untuk mengirim SOS.")
            .setView(input)
            .setPositiveButton("Simpan") { _, _ ->
                val number = input.text.toString().trim()
                if (number.length >= 6) {
                    prefs.edit().putString("sos_contact", number).apply()
                    onSaved()
                } else {
                    Toast.makeText(this, "Nomor tidak valid", Toast.LENGTH_SHORT).show()
                }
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
        if (myLocationOverlay?.myLocation == null) {
            Toast.makeText(this, "Lokasi belum didapat, SOS belum bisa dikirim", Toast.LENGTH_LONG).show()
            return
        }

        val dialog = AlertDialog.Builder(this)
            .setTitle(if (fromImpact) "Guncangan keras terdeteksi" else "Kirim SOS?")
            .setMessage("SOS dikirim dalam 10 detik...")
            .setCancelable(false)
            .setPositiveButton("Kirim sekarang") { _, _ ->
                sosTimer?.cancel()
                sendSos()
            }
            .setNegativeButton("Batalkan, saya aman") { _, _ -> sosTimer?.cancel() }
            .create()
        dialog.show()
        sosDialog = dialog

        sosTimer?.cancel()
        sosTimer = object : android.os.CountDownTimer(10000, 1000) {
            override fun onTick(ms: Long) {
                dialog.setMessage("SOS dikirim dalam ${ms / 1000 + 1} detik...")
            }

            override fun onFinish() {
                if (dialog.isShowing) {
                    dialog.dismiss()
                    sendSos()
                }
            }
        }.start()
    }

    private fun sendSos() {
        val number = getContact() ?: return
        val loc = myLocationOverlay?.myLocation
        val link = if (loc != null) {
            "https://maps.google.com/?q=${loc.latitude},${loc.longitude}"
        } else {
            "(lokasi tidak tersedia)"
        }
        val text = "SOS! Saya butuh bantuan. Posisi saya: $link (dikirim dari SafeWay)"
        try {
            val intent = android.content.Intent(
                android.content.Intent.ACTION_SENDTO,
                android.net.Uri.parse("smsto:$number")
            )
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