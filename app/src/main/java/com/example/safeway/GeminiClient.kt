package com.example.safeway

import android.os.Handler
import android.os.Looper
import android.util.Log
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.SocketTimeoutException
import java.net.URL

object GeminiClient {

    // Urutan model yang dicoba. Kalau semuanya gagal (404), cek nama model
    // yang tersedia di AI Studio lalu ganti daftar ini.
    private val MODELS = listOf("gemini-3.6-flash", "gemini-3.5-flash-lite")

    private val main = Handler(Looper.getMainLooper())

    fun ask(
        prompt: String,
        onResult: (String) -> Unit,
        onError: (String) -> Unit,
        imageBase64: String? = null
    ) {
        Thread {
            var success: String? = null
            var lastError = "tidak diketahui"
            var stopAll = false

            for (model in MODELS) {
                var attempt = 0
                while (attempt < 2 && success == null && !stopAll) {
                    attempt++
                    var retry = false
                    try {
                        val url = URL(
                            "https://generativelanguage.googleapis.com/v1beta/models/$model:generateContent"
                        )

                        val parts = JSONArray()
                        if (imageBase64 != null) {
                            parts.put(
                                JSONObject().put(
                                    "inline_data",
                                    JSONObject()
                                        .put("mime_type", "image/jpeg")
                                        .put("data", imageBase64)
                                )
                            )
                        }
                        parts.put(JSONObject().put("text", prompt))

                        val body = JSONObject().put(
                            "contents",
                            JSONArray().put(JSONObject().put("parts", parts))
                        )

                        val conn = url.openConnection() as HttpURLConnection
                        conn.requestMethod = "POST"
                        conn.setRequestProperty("Content-Type", "application/json")
                        conn.setRequestProperty("x-goog-api-key", Secrets.GEMINI_API_KEY)
                        conn.doOutput = true
                        conn.connectTimeout = 10000
                        conn.readTimeout = if (imageBase64 != null) 40000 else 25000
                        conn.outputStream.use { it.write(body.toString().toByteArray()) }

                        val code = conn.responseCode
                        val stream = if (code in 200..299) conn.inputStream else conn.errorStream
                        val text = stream?.bufferedReader()?.use { it.readText() } ?: ""
                        conn.disconnect()
                        Log.d("SafeWayAI", "$model percobaan $attempt, HTTP $code")

                        if (code in 200..299) {
                            val resParts = JSONObject(text)
                                .getJSONArray("candidates")
                                .getJSONObject(0)
                                .getJSONObject("content")
                                .getJSONArray("parts")
                            val sb = StringBuilder()
                            for (i in 0 until resParts.length()) {
                                sb.append(resParts.getJSONObject(i).optString("text"))
                            }
                            success = sb.toString().trim()
                        } else {
                            lastError = friendly(code)
                            if (code == 400 || code == 403) stopAll = true // masalah key, model lain sama saja
                            retry = code == 429 || code == 500 || code == 503
                        }
                    } catch (e: SocketTimeoutException) {
                        lastError = "AI terlalu lama merespons"
                        retry = true
                    } catch (e: IOException) {
                        lastError = "tidak bisa terhubung ke AI, cek internet"
                        retry = true
                    } catch (e: Exception) {
                        Log.e("SafeWayAI", "Respons tidak terbaca", e)
                        lastError = "respons AI tidak terbaca"
                    }

                    if (success != null || !retry) break
                    if (attempt < 2) Thread.sleep(2000)
                }
                if (success != null || stopAll) break
            }

            val result = success
            if (result != null && result.isNotEmpty()) {
                main.post { onResult(result) }
            } else {
                main.post { onError(lastError) }
            }
        }.start()
    }

    private fun friendly(code: Int): String = when (code) {
        429 -> "kuota AI gratis sedang habis, coba lagi beberapa menit lagi"
        404 -> "model AI tidak tersedia untuk project ini"
        400, 403 -> "API key bermasalah atau project dibatasi"
        500, 503 -> "server AI sedang sibuk"
        else -> "error $code"
    }
}