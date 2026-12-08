package com.example.safeway

import android.graphics.Bitmap
import android.os.Handler
import android.os.Looper
import android.util.Base64
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.Executors

object GeminiClient {
    private val executor = Executors.newSingleThreadExecutor()
    private val mainHandler = Handler(Looper.getMainLooper())

    // Dicoba berurutan. Model yang berhasil diingat dan dicoba duluan di pemanggilan berikutnya.
    private val MODELS = listOf(
        "gemini-3.8-flash",
        "gemini-3.5-flash-lite",
        "gemini-2.5-flash",
        "gemini-2.5-flash-lite",
        "gemini-flash-latest"
    )

    @Volatile
    private var workingModel: String? = null

    private class ApiResult(
        val ok: Boolean,
        val text: String,
        val tryNextModel: Boolean
    )

    private const val SYSTEM_PROMPT =
        "Kamu adalah SafeWay AI, asisten keselamatan perjalanan mahasiswa kampus ITS Surabaya. " +
                "Jawab dalam bahasa Indonesia yang singkat, praktis, ramah, dan langsung ke poin " +
                "keselamatan rute, penerangan jalan, serta pos aman 24 jam di Surabaya. " +
                "Jangan memakai format markdown (jangan pakai tanda * atau #)."

    /** Tanya jawab umum, boleh disertai foto. */
    fun askSafetyAssistant(
        userPrompt: String,
        image: Bitmap? = null,
        contextSummary: String = "",
        onResult: (String) -> Unit
    ) {
        val prompt = if (contextSummary.isBlank()) userPrompt
        else "Konteks sekitar saat ini: $contextSummary\n\nPertanyaan pengguna: $userPrompt"
        run(prompt, image, onResult)
    }

    /** Analisis foto jalan: tingkat penerangan (gelap/terang) + keamanan. */
    fun analyzeRoadPhoto(
        image: Bitmap,
        measuredFacts: String,
        contextSummary: String = "",
        onResult: (String) -> Unit
    ) {
        val prompt = """
            Analisis foto jalan ini untuk keselamatan pejalan kaki dan pengendara, terutama saat malam hari.
            Data terukur dari HP pengguna: $measuredFacts.
            Konteks sekitar: $contextSummary

            Jawab persis dengan format berikut (tanpa markdown):
            Penerangan: <Sangat gelap / Gelap / Redup / Cukup terang / Terang> - alasan singkat
            Skor keamanan: <angka 1-10>/10
            Risiko terlihat: <maksimal 3 poin dipisah titik koma, atau "tidak terlihat risiko jelas">
            Saran: <1-2 kalimat praktis untuk pengguna>

            Jika foto bukan kondisi jalan atau lingkungan luar, katakan singkat lalu minta foto ulang.
        """.trimIndent()
        run(prompt, image, onResult)
    }

    private fun run(prompt: String, image: Bitmap?, onResult: (String) -> Unit) {
        val apiKey = Secrets.GEMINI_API_KEY.trim()
        if (apiKey.isBlank() || apiKey.startsWith("ISI_")) {
            mainHandler.post {
                onResult("API Key Gemini belum diisi di Secrets.kt. Isi GEMINI_API_KEY (dari aistudio.google.com/apikey) lalu build ulang.")
            }
            return
        }

        executor.execute {
            val reply: String = try {
                val payload = buildPayload(prompt, image).toString()
                val order = listOfNotNull(workingModel) + MODELS.filter { it != workingModel }
                var lastError = "Gagal terhubung ke Gemini."
                var answer: String? = null

                for (model in order) {
                    val r = try {
                        callModel(model, apiKey, payload)
                    } catch (e: IOException) {
                        lastError = "Tidak bisa terhubung ke internet (${e.localizedMessage ?: "periksa koneksi"})."
                        break
                    }
                    if (r.ok) {
                        workingModel = model
                        answer = r.text
                        break
                    }
                    lastError = r.text
                    if (!r.tryNextModel) break
                }
                answer ?: lastError
            } catch (e: Exception) {
                "SafeWay AI error: ${e.localizedMessage ?: "tidak diketahui"}"
            }
            mainHandler.post { onResult(reply) }
        }
    }

    private fun buildPayload(prompt: String, image: Bitmap?): JSONObject {
        val parts = JSONArray()
        if (image != null) {
            val scaled = scaleBitmap(image, 1024)
            val baos = ByteArrayOutputStream()
            scaled.compress(Bitmap.CompressFormat.JPEG, 85, baos)
            val b64 = Base64.encodeToString(baos.toByteArray(), Base64.NO_WRAP)
            parts.put(
                JSONObject().put(
                    "inlineData",
                    JSONObject().put("mimeType", "image/jpeg").put("data", b64)
                )
            )
        }
        parts.put(JSONObject().put("text", prompt))

        return JSONObject()
            .put(
                "systemInstruction",
                JSONObject().put("parts", JSONArray().put(JSONObject().put("text", SYSTEM_PROMPT)))
            )
            .put(
                "contents",
                JSONArray().put(JSONObject().put("role", "user").put("parts", parts))
            )
            .put(
                "generationConfig",
                JSONObject().put("temperature", 0.4).put("maxOutputTokens", 4096)
            )
    }

    private fun callModel(model: String, apiKey: String, payload: String): ApiResult {
        val conn = (URL("https://generativelanguage.googleapis.com/v1beta/models/$model:generateContent")
            .openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = 15000
            readTimeout = 60000
            doOutput = true
            setRequestProperty("Content-Type", "application/json; charset=UTF-8")
            setRequestProperty("x-goog-api-key", apiKey)
        }
        try {
            conn.outputStream.use { it.write(payload.toByteArray(Charsets.UTF_8)) }
            val status = conn.responseCode
            val stream = if (status in 200..299) conn.inputStream else conn.errorStream
            val raw = stream?.bufferedReader()?.use { it.readText() } ?: ""

            if (status in 200..299) return parseSuccess(raw)

            val apiMsg = try {
                JSONObject(raw).getJSONObject("error").getString("message")
            } catch (_: Exception) {
                raw.take(200)
            }
            val keyProblem = status == 401 ||
                    (status == 400 && (apiMsg.contains("API key", true) || apiMsg.contains("API_KEY", true)))
            val retry = !keyProblem && (
                    status == 404 || status == 403 || status == 429 || status >= 500 ||
                            (status == 400 && apiMsg.contains("model", true))
                    )
            val friendly = when {
                keyProblem -> "API key Gemini tidak valid. Periksa GEMINI_API_KEY di Secrets.kt. ($apiMsg)"
                status == 429 -> "Kuota Gemini habis atau terlalu banyak permintaan (HTTP 429). Tunggu sebentar lalu coba lagi."
                status == 403 -> "Akses ditolak Gemini (HTTP 403): $apiMsg"
                status == 404 -> "Model $model tidak tersedia untuk API key ini (HTTP 404)."
                else -> "Gemini error HTTP $status: $apiMsg"
            }
            return ApiResult(false, friendly, retry)
        } finally {
            conn.disconnect()
        }
    }

    private fun parseSuccess(raw: String): ApiResult {
        val json = JSONObject(raw)
        val block = json.optJSONObject("promptFeedback")?.optString("blockReason").orEmpty()
        if (block.isNotEmpty()) {
            return ApiResult(false, "Permintaan diblokir filter keamanan Gemini ($block). Coba foto atau pertanyaan lain.", false)
        }
        val cand = json.optJSONArray("candidates")?.optJSONObject(0)
        val parts = cand?.optJSONObject("content")?.optJSONArray("parts")
        val sb = StringBuilder()
        if (parts != null) {
            for (i in 0 until parts.length()) {
                val p = parts.optJSONObject(i) ?: continue
                if (!p.optBoolean("thought", false)) sb.append(p.optString("text", ""))
            }
        }
        val text = sb.toString().trim()
        if (text.isEmpty()) {
            val reason = cand?.optString("finishReason").orEmpty().ifEmpty { "kosong" }
            return ApiResult(false, "Gemini tidak mengembalikan jawaban (alasan: $reason). Coba lagi.", true)
        }
        return ApiResult(true, cleanMarkdown(text), false)
    }

    private fun cleanMarkdown(s: String): String =
        s.replace("**", "")
            .replace(Regex("(?m)^\\s*[*-]\\s+"), "• ")
            .replace(Regex("(?m)^#+\\s*"), "")
            .trim()

    private fun scaleBitmap(src: Bitmap, maxDim: Int): Bitmap {
        val ratio = minOf(maxDim.toFloat() / src.width, maxDim.toFloat() / src.height)
        if (ratio >= 1f) return src
        return Bitmap.createScaledBitmap(
            src,
            (src.width * ratio).toInt().coerceAtLeast(1),
            (src.height * ratio).toInt().coerceAtLeast(1),
            true
        )
    }
}