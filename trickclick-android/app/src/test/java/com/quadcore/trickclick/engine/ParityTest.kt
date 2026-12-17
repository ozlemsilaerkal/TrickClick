package com.quadcore.trickclick.engine

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.File

/**
 * Kotlin analiz motorunun, projenin ilk (Python) sürümüyle birebir aynı sonucu verdiğini kontrol eder.
 *
 * parity_cases.json dosyası Python motoru çalıştırılarak üretildi: her mesaj için normalize edilmiş
 * metin, bulunan linkler, puan, seviye, açıklama adımları, taktikler ve link işaretleri.
 * Linkler açılmadan (internete çıkmadan) karşılaştırılır.
 */
class ParityTest {
    private val dictionary = TestData.dictionary()
    private val cases = JSONArray(TestData.resource("parity_cases.json"))

    private fun JSONArray.strings() = (0 until length()).map { getString(it) }

    @Test
    fun allMessagesMatchPythonEngine() {
        val failures = mutableListOf<String>()
        for (i in 0 until cases.length()) {
            val c = cases.getJSONObject(i)
            val text = c.getString("text")
            val result = Analyzer.analyze(text, dictionary, followLinks = false)
            val json = result.toJson()

            fun check(what: String, expected: Any, actual: Any) {
                if (expected != actual) failures.add("[$i] \"${text.take(50)}\"\n  $what\n  beklenen: $expected\n  bulunan : $actual")
            }
            check("normalize", c.getString("normalized"), TextUtils.normalize(text))
            check("linkler", c.getJSONArray("urls_found").strings(), UrlExtractor.extractUrls(text))
            check("puan", c.getInt("score"), result.score)
            check("seviye", c.getString("level"), result.level)
            check("adımlar", c.getJSONArray("steps").strings(), json.getJSONArray("steps").strings())

            val expTactics = c.getJSONArray("tactics").let { a -> (0 until a.length()).map { a.getJSONObject(it) } }
                .map { it.getString("label") to it.getJSONArray("keywords").strings() }
            check("taktikler", expTactics, result.tactics.map { it.label to it.keywords })

            val expUrls = c.getJSONArray("urls").let { a -> (0 until a.length()).map { a.getJSONObject(it) } }
                .map { listOf(it.getString("url"), it.getString("domain"), it.getBoolean("official"), it.getJSONArray("flags").strings()) }
            check("link ayrıntıları", expUrls, result.urls.map { listOf(it.originalUrl, it.domain, it.official, it.flags.map { f -> f.first }) })
        }
        assertEquals("Python sürümüyle farklı sonuçlar:\n" + failures.joinToString("\n\n"), 0, failures.size)
    }
}

object TestData {
    /** Testler app/ klasöründe çalışır; sözlük uygulamanın içindeki dosyanın aynısı. */
    fun dictionary(): ThreatDictionary =
        ThreatDictionary.parse(File("src/main/assets/threat_dictionary.json").readText(Charsets.UTF_8))

    fun resource(name: String): String =
        TestData::class.java.classLoader!!.getResource(name)!!.readText(Charsets.UTF_8)

    @Suppress("unused")
    fun json(name: String) = JSONObject(resource(name))
}
