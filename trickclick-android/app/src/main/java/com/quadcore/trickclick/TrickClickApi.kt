package com.quadcore.trickclick

import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

/**
 * Bilgisayarda çalışan Python sunucusuyla (api.py) konuşur.
 * Ek kütüphane kullanmadık: Android'in kendi HttpURLConnection ve org.json sınıfları yeterli.
 * Bu fonksiyonlar ağa çıktığı için ana thread'de değil, arka planda çağrılmalı.
 */
object TrickClickApi {
    private const val CONNECT_TIMEOUT_MS = 10_000  // Sunucuya bağlanma
    private const val READ_TIMEOUT_MS = 60_000     // Cevap bekleme: kısa link açma + VirusTotal (3 linke kadar) sürebilir

    fun health(baseUrl: String): JSONObject = request("GET", "$baseUrl/health", null)

    fun analyze(baseUrl: String, text: String, sender: String, source: String): JSONObject {
        val body = JSONObject().put("text", text).put("sender", sender).put("source", source)
        return request("POST", "$baseUrl/analyze", body)
    }

    fun report(baseUrl: String, text: String, level: String, comment: String): JSONObject {
        val body = JSONObject().put("text", text).put("level", level).put("comment", comment)
        return request("POST", "$baseUrl/report", body)
    }

    private fun request(method: String, url: String, body: JSONObject?): JSONObject {
        val conn = URL(url).openConnection() as HttpURLConnection
        try {
            conn.requestMethod = method
            conn.connectTimeout = CONNECT_TIMEOUT_MS
            conn.readTimeout = READ_TIMEOUT_MS
            conn.setRequestProperty("Accept", "application/json")
            if (body != null) {
                conn.doOutput = true
                conn.setRequestProperty("Content-Type", "application/json; charset=utf-8")
                conn.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
            }
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val text = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() } ?: ""
            val json = if (text.isBlank()) JSONObject() else JSONObject(text)
            if (code !in 200..299) {
                throw IOException(json.optString("error", "Sunucu hatası ($code)"))
            }
            return json
        } finally {
            conn.disconnect()
        }
    }

    /** Hata mesajını kullanıcıya gösterilecek Türkçe bir cümleye çevirir. */
    fun friendlyError(e: Exception): String = when (e) {
        is java.net.ConnectException, is java.net.SocketTimeoutException ->
            "Sunucuya ulaşılamadı. Bilgisayarda api.py çalışıyor mu ve adres doğru mu?"
        is java.net.UnknownHostException -> "Sunucu adresi bulunamadı. Adresi kontrol edin."
        else -> e.message ?: "Bilinmeyen hata"
    }
}
