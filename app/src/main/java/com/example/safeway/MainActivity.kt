package com.example.safeway

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.text.Spannable
import android.text.SpannableStringBuilder
import android.text.style.ForegroundColorSpan
import android.text.style.StyleSpan
import android.view.View
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import org.json.JSONArray
import org.json.JSONObject
import org.osmdroid.config.Configuration
import org.osmdroid.events.MapEventsReceiver
import org.osmdroid.tileprovider.tilesource.TileSourceFactory
import org.osmdroid.util.GeoPoint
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
    }

    private lateinit var map: MapView
    private lateinit var panel: LinearLayout
    private lateinit var tvRoute: TextView
    private lateinit var tvAi: TextView
    private lateinit var aiLoading: View
    private lateinit var btnAi: Button
    private lateinit var btnPhoto: Button

    private lateinit var tvSensor: TextView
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

        Configuration.getInstance().load(
            applicationContext,
            getSharedPreferences("osmdroid", MODE_PRIVATE)
        )
        Configuration.getInstance().userAgentValue =
            "SafeWayApp/1.0 (tugas kuliah ITS; kontak: zarakalisa08@gmail.com)"

        setContentView(R.layout.activity_main)

        map = findViewById(R.id.map)
        panel = findViewById(R.id.panel)
        tvRoute = findViewById(R.id.tvRoute)
        tvAi = findViewById(R.id.tvAi)
        aiLoading = findViewById(R.id.aiLoading)
        btnAi = findViewById(R.id.btnAi)
        btnPhoto = findViewById(R.id.btnPhoto)
        btnPhoto.setOnClickListener { startPhoto() }

        tvSensor = findViewById(R.id.tvSensor)
        findViewById<Button>(R.id.btnSos).apply {
            setOnClickListener { startSos(false) }
            setOnLongClickListener { askContact { }; true } // tekan lama = ubah kontak
        }
        sensors = SafetySensors(
            this,
            onLight = { lux -> updateLight(lux) },
            onImpact = { startSos(true) }
        )

        // Panel putih membulat
        val density = resources.displayMetrics.density
        val bg = GradientDrawable()
        bg.setColor(Color.WHITE)
        bg.cornerRadius = 16f * density
        bg.setStroke(density.toInt().coerceAtLeast(1), Color.parseColor("#DDDDDD"))
        panel.background = bg
        panel.elevation = 8f * density

        tvRoute.text = "Ketuk peta untuk memilih tujuan.\nTekan lama di peta untuk melaporkan titik rawan."
        btnAi.isEnabled = false

        map.setTileSource(TileSourceFactory.OpenTopo)
        map.setMultiTouchControls(true)
        map.maxZoomLevel = 17.0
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

        findViewById<Button>(R.id.btnReport).setOnClickListener {
            val loc = myLocationOverlay?.myLocation
            if (loc == null) {
                Toast.makeText(this, "Lokasi belum didapat, tunggu sebentar", Toast.LENGTH_SHORT).show()
            } else {
                showCategoryDialog(GeoPoint(loc.latitude, loc.longitude))
            }
        }

        btnAi.setOnClickListener { askAi() }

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

    private fun setupLocation() {
        val overlay = MyLocationNewOverlay(GpsMyLocationProvider(this), map)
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
        marker.title = report.category
        marker.setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_BOTTOM)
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
        m.title = "Tujuan"
        m.setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_BOTTOM)
        map.overlays.add(m)
        destMarker = m

        clearRoutes()
        tvRoute.text = "Mencari rute..."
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
                    tvRoute.text = "Gagal mengambil rute. Cek internet lalu ketuk tujuan lagi."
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
        val best = options.maxByOrNull { it.score }
        if (best == null) {
            tvRoute.text = "Rute tidak ditemukan."
            return
        }

        lastOptions = options
        btnAi.isEnabled = true

        // Gambar rute terbaik dulu di index 1, lalu rute lain di index 1 (jadi di bawahnya)
        val ordered = listOf(best) + options.filter { it !== best }
        ordered.forEach { opt ->
            val line = Polyline(map)
            line.setPoints(opt.points)
            line.outlinePaint.color = scoreColor(opt.score)
            line.outlinePaint.strokeWidth = if (opt === best) 16f else 9f
            line.setOnClickListener { _, _, _ -> false }
            map.overlays.add(1, line)
            routeOverlays.add(line)
        }
        map.invalidate()

        val ssb = SpannableStringBuilder()
        options.forEachIndexed { i, o ->
            val km = String.format(Locale("id", "ID"), "%.1f", o.distanceM / 1000)
            val mnt = (o.durationS / 60).toInt()

            val dotStart = ssb.length
            ssb.append("●  ")
            ssb.setSpan(
                ForegroundColorSpan(scoreColor(o.score)),
                dotStart, ssb.length, Spannable.SPAN_EXCLUSIVE_EXCLUSIVE
            )

            val labelStart = ssb.length
            ssb.append("Rute ${i + 1}")
            if (o === best) ssb.append(" (paling aman)")
            ssb.setSpan(
                StyleSpan(Typeface.BOLD),
                labelStart, ssb.length, Spannable.SPAN_EXCLUSIVE_EXCLUSIVE
            )

            ssb.append("  skor ${o.score} · $km km · $mnt mnt · ${o.nearby} laporan\n")
        }
        if (isNight()) ssb.append("Malam hari: skor dikurangi 10.\n")
        ssb.append("Skor adalah estimasi dari laporan pengguna.")
        tvRoute.text = ssb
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
        score >= 75 -> Color.parseColor("#2E7D32")
        score >= 50 -> Color.parseColor("#F9A825")
        else -> Color.parseColor("#C62828")
    }

    private fun clearRoutes() {
        routeOverlays.forEach { map.overlays.remove(it) }
        routeOverlays.clear()
        lastOptions = emptyList()
        aiToken++ // batalkan hasil AI yang masih menggantung
        if (!photoBusy) aiLoading.visibility = View.GONE
        tvAi.visibility = View.GONE
        btnAi.isEnabled = false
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

    private fun askAi() {
        if (lastOptions.isEmpty()) return

        val token = ++aiToken
        btnAi.isEnabled = false
        tvAi.visibility = View.GONE
        aiLoading.visibility = View.VISIBLE

        GeminiClient.ask(
            buildPrompt(),
            onResult = { text ->
                if (token == aiToken) {
                    if (!photoBusy) aiLoading.visibility = View.GONE
                    btnAi.isEnabled = true
                    tvAi.text = "Saran AI\n$text"
                    tvAi.visibility = View.VISIBLE
                }
            },
            onError = { msg ->
                if (token == aiToken) {
                    if (!photoBusy) aiLoading.visibility = View.GONE
                    btnAi.isEnabled = true
                    tvAi.text = "AI belum bisa dihubungi: $msg.\n\n" +
                            "Ringkasan otomatis (tanpa AI):\n${localSummary()}\n\n" +
                            "Ketuk Saran AI untuk mencoba lagi."
                    tvAi.visibility = View.VISIBLE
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
        btnPhoto.isEnabled = false
        tvAi.visibility = View.GONE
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
        btnPhoto.isEnabled = true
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
        val label = when {
            lux < 10f -> "gelap"
            lux < 200f -> "redup"
            else -> "terang"
        }
        val hint = if (lux < 10f) " · area gelap? pertimbangkan lapor jalan gelap" else ""
        tvSensor.text = "Cahaya sekitar: ${lux.toInt()} lux ($label)$hint"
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