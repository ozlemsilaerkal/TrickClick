package com.quadcore.trickclick.engine

import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.Base64

/** VirusTotal sonucu. status: ok | pending | rate_limited | invalid_key | error | disabled */
data class VTResult(
    val status: String,
    val malicious: Int = 0,
    val suspicious: Int = 0,
    val harmless: Int = 0,
    val undetected: Int = 0,
    val permalink: String? = null,
    val message: String = "",
    val engines: List<String> = emptyList(),  // Zararlı diyen motorların adları
) {
    val total: Int get() = malicious + suspicious + harmless + undetected
}

/** Bir HTTP cevabı: durum kodu ve gövde. */
data class HttpReply(val code: Int, val body: String)

/**
 * VirusTotal API (v3) ile link kontrolü.
 *
 * Akış:
 * 1. Link daha önce taranmış mı? -> GET /urls/{url_id}
 * 2. Taranmamışsa (404) taramaya gönder -> POST /urls
 * 3. Biraz bekleyip sonucu bir kez sor -> GET /analyses/{id}
 *    Hâlâ bitmediyse "pending" döner (ücretsiz anahtarın istek sınırını korumak için).
 *
 * Aynı link tekrar sorulmasın diye kesin sonuçları bellekte saklıyoruz.
 * transport testlerde internete çıkmamak için dışarıdan verilebilir.
 */
class VirusTotalClient(
    apiKey: String?,
    private val pollWaitMs: Long = 4_000,
    private val timeoutMs: Int = 8_000,
    private val transport: ((method: String, path: String, form: String?) -> HttpReply)? = null,
) {
    companion object {
        const val BASE_URL = "https://www.virustotal.com/api/v3"

        /** VirusTotal'ın istediği link kimliği: base64 (URL-safe), sondaki '=' olmadan. */
        fun urlId(url: String): String =
            Base64.getUrlEncoder().withoutPadding().encodeToString(url.toByteArray(Charsets.UTF_8))
    }

    private val apiKey = apiKey.orEmpty().trim()
    private val cache = HashMap<String, VTResult>()
    var callsMade = 0
        private set

    val enabled: Boolean get() = apiKey.isNotEmpty()

    private fun request(method: String, path: String, form: String? = null): HttpReply {
        callsMade++
        transport?.let { return it(method, path, form) }
        val conn = URL(BASE_URL + path).openConnection() as HttpURLConnection
        try {
            conn.requestMethod = method
            conn.connectTimeout = timeoutMs
            conn.readTimeout = timeoutMs
            conn.setRequestProperty("x-apikey", apiKey)
            conn.setRequestProperty("Accept", "application/json")
            if (form != null) {
                conn.doOutput = true
                conn.setRequestProperty("Content-Type", "application/x-www-form-urlencoded")
                conn.outputStream.use { it.write(form.toByteArray(Charsets.UTF_8)) }
            }
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val body = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() } ?: ""
            return HttpReply(code, body)
        } finally {
            conn.disconnect()
        }
    }

    private fun errorFor(reply: HttpReply): VTResult? = when (reply.code) {
        429 -> VTResult("rate_limited", message = "VirusTotal istek sınırı doldu, biraz sonra tekrar deneyin.")
        401, 403 -> VTResult("invalid_key", message = "VirusTotal API anahtarı geçersiz.")
        else -> null
    }

    @Synchronized
    fun checkUrl(url: String): VTResult {
        if (!enabled) return VTResult("disabled", message = "VirusTotal API anahtarı tanımlı değil.")
        cache[url]?.let { return it }
        val result = try {
            check(url)
        } catch (e: IOException) {
            return VTResult("error", message = "VirusTotal'a ulaşılamadı (${e.javaClass.simpleName}).")
        } catch (e: org.json.JSONException) {
            return VTResult("error", message = "VirusTotal'dan anlaşılmayan bir cevap geldi.")
        }
        if (result.status == "ok") cache[url] = result  // Sadece kesin sonuçları sakla
        return result
    }

    private fun check(url: String): VTResult {
        // 1) Hazır rapor var mı?
        var r = request("GET", "/urls/${urlId(url)}")
        errorFor(r)?.let { return it }
        if (r.code == 200) {
            val data = JSONObject(r.body).optJSONObject("data") ?: JSONObject()
            val result = fromAttributes(data.optJSONObject("attributes"), "last_analysis_stats", "last_analysis_results")
            val id = data.optString("id")
            return if (id.isNotEmpty()) result.copy(permalink = "https://www.virustotal.com/gui/url/$id") else result
        }
        if (r.code != 404) return VTResult("error", message = "VirusTotal beklenmeyen cevap verdi (${r.code}).")

        // 2) Rapor yok: taramaya gönder
        r = request("POST", "/urls", "url=" + URLEncoder.encode(url, "UTF-8"))
        errorFor(r)?.let { return it }
        if (r.code != 200) return VTResult("error", message = "Link taramaya gönderilemedi (${r.code}).")
        val analysisId = JSONObject(r.body).optJSONObject("data")?.optString("id").orEmpty()

        // 3) Biraz bekle ve sonucu bir kez sor
        if (pollWaitMs > 0) Thread.sleep(pollWaitMs)
        r = request("GET", "/analyses/$analysisId")
        errorFor(r)?.let { return it }
        val body = JSONObject(r.body)
        val attrs = body.optJSONObject("data")?.optJSONObject("attributes") ?: JSONObject()
        if (attrs.optString("status") != "completed") {
            return VTResult("pending", message = "Link ilk kez taranıyor. Sonuç birkaç dakika içinde hazır olur, sonra tekrar deneyin.")
        }
        val result = fromAttributes(attrs, "stats", "results")
        val sha = body.optJSONObject("meta")?.optJSONObject("url_info")?.optString("id").orEmpty()
        return if (sha.isNotEmpty()) result.copy(permalink = "https://www.virustotal.com/gui/url/$sha") else result
    }

    private fun fromAttributes(attrs: JSONObject?, statsKey: String, resultsKey: String): VTResult {
        val stats = attrs?.optJSONObject(statsKey) ?: JSONObject()
        val results = attrs?.optJSONObject(resultsKey) ?: JSONObject()
        val engines = results.keys().asSequence().filter {
            results.optJSONObject(it)?.optString("category") in setOf("malicious", "suspicious")
        }.sorted().toList()
        return VTResult(
            status = "ok",
            malicious = stats.optInt("malicious", 0),
            suspicious = stats.optInt("suspicious", 0),
            harmless = stats.optInt("harmless", 0),
            undetected = stats.optInt("undetected", 0),
            engines = engines,
        )
    }
}
