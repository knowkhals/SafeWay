package com.example.safeway

import android.graphics.Bitmap
import android.os.Handler
import android.os.Looper
import android.util.Base64
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.Executors

object GeminiClient {
    private val executor = Executors.newSingleThreadExecutor()
    private val mainHandler = Handler(Looper.getMainLooper())

    fun askSafetyAssistant(
        userPrompt: String,
        image: Bitmap? = null,
        contextSummary: String = "",
        onResult: (String) -> Unit
    ) {
        val apiKey = Secrets.GEMINI_API_KEY
        if (apiKey.isBlank() || apiKey.startsWith("ISI_")) {
            mainHandler.post {
                onResult("API Key Gemini belum diisi di Secrets.kt. Isi GEMINI_API_KEY terlebih dahulu untuk menggunakan asisten AI.")
            }
            return
        }

        executor.execute {
            try {
                val systemInstruction =
                    "Kamu adalah SafeWay AI, asisten keselamatan perjalanan mahasiswa kampus ITS Surabaya. " +
                            "Berikan jawaban singkat, praktis, ramah, dan langsung ke poin keselamatan rute, " +
                            "penerangan jalan, serta pos aman 24 jam di Surabaya. " +
                            "PENTING: Tuliskan jawaban dalam bentuk teks polos yang rapi dan mudah dibaca TANPA menggunakan tanda bintang (** atau ***), simbol hashtag (#), atau format markdown lainnya. " +
                            "Konteks sekitar saat ini: $contextSummary"

                val parts = JSONArray().apply {
                    put(JSONObject().put("text", "$systemInstruction\n\nPertanyaan pengguna: $userPrompt"))
                    if (image != null) {
                        val scaled = scaleBitmap(image, 768)
                        val baos = ByteArrayOutputStream()
                        scaled.compress(Bitmap.CompressFormat.JPEG, 82, baos)
                        val b64 = Base64.encodeToString(baos.toByteArray(), Base64.NO_WRAP)
                        put(
                            JSONObject().put(
                                "inline_data",
                                JSONObject()
                                    .put("mime_type", "image/jpeg")
                                    .put("data", b64)
                            )
                        )
                    }
                }

                val payload = JSONObject().put(
                    "contents",
                    JSONArray().put(JSONObject().put("parts", parts))
                )

                val endpoint =
                    "https://generativelanguage.googleapis.com/v1beta/models/gemini-2.5-flash:generateContent?key=$apiKey"
                val conn = (URL(endpoint).openConnection() as HttpURLConnection).apply {
                    requestMethod = "POST"
                    connectTimeout = 15000
                    readTimeout = 20000
                    doOutput = true
                    setRequestProperty("Content-Type", "application/json; charset=UTF-8")
                }

                conn.outputStream.use { it.write(payload.toString().toByteArray(Charsets.UTF_8)) }

                val status = conn.responseCode
                val stream = if (status in 200..299) conn.inputStream else conn.errorStream
                val raw = stream?.bufferedReader()?.use { it.readText() } ?: ""

                if (status !in 200..299) {
                    mainHandler.post {
                        onResult("Gagal terhubung ke Gemini AI (HTTP $status). Coba lagi beberapa saat.")
                    }
                    return@execute
                }

                val json = JSONObject(raw)
                val text = json.optJSONArray("candidates")
                    ?.optJSONObject(0)
                    ?.optJSONObject("content")
                    ?.optJSONArray("parts")
                    ?.optJSONObject(0)
                    ?.optString("text")
                    ?.trim()
                    ?: "Maaf, SafeWay AI belum menerima respons yang jelas."

                mainHandler.post { onResult(text) }
            } catch (e: Exception) {
                mainHandler.post {
                    onResult("Koneksi ke SafeWay AI terganggu: ${e.localizedMessage ?: "Periksa internet kamu"}")
                }
            }
        }
    }

    fun analyzeRoadPhoto(
        image: Bitmap,
        promptFacts: String,
        contextSummary: String = "",
        onResult: (String) -> Unit
    ) {
        val userPrompt = "Tolong analisis foto kondisi jalan ini. Data sensor HP: $promptFacts. Berikan penilaian tingkat keselamatan, penerangan jalan, serta saran praktis untuk pengguna."
        askSafetyAssistant(userPrompt, image, contextSummary, onResult)
    }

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