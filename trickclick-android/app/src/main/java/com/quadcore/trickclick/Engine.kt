package com.quadcore.trickclick

import android.content.Context
import com.quadcore.trickclick.engine.Analyzer
import com.quadcore.trickclick.engine.ThreatDictionary
import com.quadcore.trickclick.engine.VirusTotalClient
import org.json.JSONObject

/**
 * Analiz motorunu uygulamaya bağlar. Analiz tamamen telefonda yapılır; sunucu gerekmez.
 *
 * - Tehdit sözlüğü uygulamanın içindeki assets/threat_dictionary.json dosyasından bir kez okunur.
 * - VirusTotal anahtarı derleme sırasında local.properties dosyasından gelir (BuildConfig.VT_API_KEY).
 *   Anahtar yoksa uygulama yine çalışır, sadece VirusTotal adımı atlanır.
 */
object Engine {
    @Volatile private var dictionary: ThreatDictionary? = null

    /** Aynı link tekrar sorulduğunda sonuç önbellekten gelsin diye tek bir istemci kullanıyoruz. */
    val virusTotal: VirusTotalClient by lazy { VirusTotalClient(BuildConfig.VT_API_KEY) }

    private fun dictionary(context: Context): ThreatDictionary =
        dictionary ?: synchronized(this) {
            dictionary ?: context.applicationContext.assets.open("threat_dictionary.json")
                .bufferedReader(Charsets.UTF_8).use { ThreatDictionary.parse(it.readText()) }
                .also { dictionary = it }
        }

    /**
     * Mesajı analiz edip ekranların kullandığı JSON sonucu döndürür.
     * İnternete çıkabildiği için arka plan thread'inde çağrılmalı.
     */
    fun analyze(context: Context, text: String, onlineBudgetMs: Long = Long.MAX_VALUE): JSONObject =
        Analyzer.analyze(text, dictionary(context), vtClient = virusTotal, onlineBudgetMs = onlineBudgetMs).toJson()
}
