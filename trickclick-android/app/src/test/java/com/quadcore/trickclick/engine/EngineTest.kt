package com.quadcore.trickclick.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.InetAddress

/** İnternete çıkmadan, sahte bağlantılarla çalışan motor testleri. */
class EngineTest {
    private val dictionary = TestData.dictionary()

    // ---------------- Kısa link çözücü (yerel ağ koruması)
    private fun fakeHostCheck(host: String) = host !in setOf("localhost", "192.168.1.1")

    private class FakeHttp(private val redirects: Map<String, String>) {
        val visited = mutableListOf<String>()
        fun open(url: String, @Suppress("UNUSED_PARAMETER") timeout: Int): Pair<Int, String?> {
            visited.add(url)
            return redirects[url]?.let { 302 to it } ?: (200 to null)
        }
    }

    @Test
    fun resolverFollowsPublicRedirects() {
        val http = FakeHttp(mapOf("http://bit.ly/a" to "https://site.xyz/odeme"))
        val r = UrlResolver.resolve("http://bit.ly/a", open = http::open, hostCheck = ::fakeHostCheck)
        assertEquals("https://site.xyz/odeme", r.finalUrl)
        assertEquals(listOf("http://bit.ly/a", "https://site.xyz/odeme"), r.chain)
        assertNull(r.error)
    }

    @Test
    fun resolverFollowsRelativeRedirect() {
        val http = FakeHttp(mapOf("http://kisa.co/a" to "/giris"))
        val r = UrlResolver.resolve("http://kisa.co/a", open = http::open, hostCheck = ::fakeHostCheck)
        assertEquals("http://kisa.co/giris", r.finalUrl)
    }

    @Test
    fun resolverBlocksPrivateAddress() {
        val http = FakeHttp(emptyMap())
        val r = UrlResolver.resolve("http://192.168.1.1/admin", open = http::open, hostCheck = ::fakeHostCheck)
        assertEquals(UrlResolver.BLOCKED_MESSAGE, r.error)
        assertTrue(http.visited.isEmpty())
    }

    @Test
    fun resolverBlocksRedirectToPrivateAddress() {
        val http = FakeHttp(mapOf("http://bit.ly/a" to "http://localhost:8501/"))
        val r = UrlResolver.resolve("http://bit.ly/a", open = http::open, hostCheck = ::fakeHostCheck)
        assertEquals(UrlResolver.BLOCKED_MESSAGE, r.error)
        assertEquals(listOf("http://bit.ly/a"), http.visited)
    }

    @Test
    fun resolverStopsTooManyRedirects() {
        val http = FakeHttp(mapOf("http://a.xyz/" to "http://a.xyz/"))
        val r = UrlResolver.resolve("http://a.xyz/", maxRedirects = 3, open = http::open, hostCheck = ::fakeHostCheck)
        assertTrue(r.error!!.contains("çok fazla"))
    }

    @Test
    fun resolverKeepsTargetWhenCertificateFails() {
        val r = UrlResolver.resolve("http://bit.ly/a", hostCheck = ::fakeHostCheck, open = { u, _ ->
            if (u == "http://bit.ly/a") 301 to "https://kotu-site.xyz/" else throw javax.net.ssl.SSLHandshakeException("x")
        })
        assertEquals("https://kotu-site.xyz/", r.finalUrl)  // Gerçek hedef kaybolmadı
        assertEquals(2, r.chain.size)
        assertTrue(r.error!!.contains("sertifika"))
    }

    @Test
    fun resolverRejectsNonHttpSchemes() {
        val r = UrlResolver.resolve("file:///etc/passwd", open = FakeHttp(emptyMap())::open, hostCheck = { true })
        assertEquals(UrlResolver.BLOCKED_MESSAGE, r.error)
    }

    @Test
    fun publicAddressCheck() {
        val private = listOf("127.0.0.1", "10.0.0.5", "192.168.1.1", "172.16.0.1", "169.254.169.254",
            "100.64.0.1", "0.0.0.0", "::1", "fd00::1", "fe80::1")
        for (ip in private) assertFalse(ip, UrlResolver.isPublicAddress(InetAddress.getByName(ip)))
        for (ip in listOf("8.8.8.8", "1.1.1.1", "2606:4700::1111")) {
            assertTrue(ip, UrlResolver.isPublicAddress(InetAddress.getByName(ip)))
        }
    }

    // ---------------- VirusTotal (sahte HTTP cevaplarıyla)
    private class FakeVtServer(vararg replies: HttpReply) {
        val replies = replies.toMutableList()
        val calls = mutableListOf<String>()
        fun handle(method: String, path: String, @Suppress("UNUSED_PARAMETER") form: String?): HttpReply {
            calls.add("$method $path")
            return replies.removeAt(0)
        }
    }

    @Test
    fun urlIdHasNoPadding() {
        assertFalse(VirusTotalClient.urlId("http://a.com").contains("="))
        assertEquals("aHR0cDovL2EuY29t", VirusTotalClient.urlId("http://a.com"))
    }

    @Test
    fun vtExistingReportAndCache() {
        val body = """{"data": {"id": "abc", "attributes": {
            "last_analysis_stats": {"malicious": 5, "suspicious": 1, "harmless": 50, "undetected": 10},
            "last_analysis_results": {"EngineA": {"category": "malicious"}, "EngineB": {"category": "harmless"}}}}}"""
        val server = FakeVtServer(HttpReply(200, body))
        val vt = VirusTotalClient("key", transport = server::handle)
        val r = vt.checkUrl("http://bad.xyz")
        assertEquals("ok", r.status)
        assertEquals(5, r.malicious)
        assertEquals(listOf("EngineA"), r.engines)
        assertEquals("https://www.virustotal.com/gui/url/abc", r.permalink)
        vt.checkUrl("http://bad.xyz")  // İkinci sorgu önbellekten gelmeli
        assertEquals(1, server.calls.size)
    }

    @Test
    fun vtNewUrlPending() {
        val server = FakeVtServer(
            HttpReply(404, ""),
            HttpReply(200, """{"data": {"id": "an-1"}}"""),
            HttpReply(200, """{"data": {"attributes": {"status": "queued"}}}"""),
        )
        val r = VirusTotalClient("key", pollWaitMs = 0, transport = server::handle).checkUrl("http://new.xyz")
        assertEquals("pending", r.status)
        assertEquals(listOf("GET /urls/${VirusTotalClient.urlId("http://new.xyz")}", "POST /urls", "GET /analyses/an-1"), server.calls)
    }

    @Test
    fun vtRateLimitAndInvalidKey() {
        assertEquals("rate_limited", VirusTotalClient("key", transport = FakeVtServer(HttpReply(429, ""))::handle).checkUrl("http://a.xyz").status)
        assertEquals("invalid_key", VirusTotalClient("key", transport = FakeVtServer(HttpReply(401, ""))::handle).checkUrl("http://a.xyz").status)
    }

    @Test
    fun vtDisabledWithoutKey() {
        assertEquals("disabled", VirusTotalClient(null).checkUrl("http://a.xyz").status)
        assertEquals("disabled", VirusTotalClient("  ").checkUrl("http://a.xyz").status)
    }

    // ---------------- Analiz (sahte link çözücü ve VirusTotal ile)
    @Test
    fun scamWithHiddenTargetAndMaliciousVtIsDangerous() {
        val sms = "PTT: Kargonuz teslim edilemedi. 24 saat içinde bit.ly/abc adresine tıklayın."
        val target = "http://ptt-teslimat.xyz/odeme"
        val server = FakeVtServer(HttpReply(200, """{"data": {"attributes": {"last_analysis_stats": {"malicious": 12, "harmless": 60}}}}"""))
        val r = Analyzer.analyze(sms, dictionary,
            vtClient = VirusTotalClient("key", transport = server::handle),
            resolver = { ResolveResult(it, target, listOf(it, target)) })
        assertEquals(Analyzer.DANGEROUS, r.level)
        assertEquals("ptt-teslimat.xyz", r.urls[0].domain)
        assertTrue(r.steps.any { "Gizlenmiş hedef" in it })
        assertTrue(r.steps.any { "12 tanesi" in it })
    }

    @Test
    fun sameSiteRedirectIsNotHiddenTarget() {
        val r = Analyzer.analyze("Takip için ptt.gov.tr", dictionary,
            resolver = { ResolveResult(it, "https://www.ptt.gov.tr/", listOf(it, "https://www.ptt.gov.tr/")) })
        assertFalse(r.steps.any { "Gizlenmiş hedef" in it })
    }

    @Test
    fun onlyFirstLinksAreCheckedOnline() {
        val opened = mutableListOf<String>()
        val r = Analyzer.analyze("Linkler: a1.xyz b2.xyz c3.xyz d4.xyz e5.xyz", dictionary,
            resolver = { opened.add(it); ResolveResult(it, it, listOf(it)) })
        assertEquals(5, r.urls.size)
        assertEquals(Analyzer.MAX_ONLINE_URLS, opened.size)
        assertTrue(r.urls.last().flags.isNotEmpty())  // Açılmayan link yine de adresinden incelenir
        assertTrue(r.steps.any { "sadece ilk" in it })
    }

    @Test
    fun linksAfterTimeBudgetAreCheckedOffline() {
        var now = 0L
        val opened = mutableListOf<String>()
        val r = Analyzer.analyze("Linkler: a1.xyz b2.xyz", dictionary,
            resolver = { opened.add(it); now += 10_000; ResolveResult(it, it, listOf(it)) },
            onlineBudgetMs = 5_000, clock = { now })
        assertEquals(listOf("http://a1.xyz"), opened)  // İlk link 10 sn sürdü, ikincisine süre kalmadı
        assertEquals(2, r.urls.size)
        assertTrue(r.steps.any { "Süre yetmediği için 1 link" in it })
    }

    @Test
    fun resultJsonHasScreenFields() {
        val json = Analyzer.analyze("Hesabınız bloke edildi: garanti-guvenlik.xyz", dictionary, followLinks = false).toJson()
        for (key in listOf("score", "level", "label", "steps", "tactics", "urls", "tips")) assertTrue(key, json.has(key))
        assertFalse(json.getJSONArray("steps").toString().contains("**"))  // kalın işaretleri temizlendi
        assertTrue(json.getJSONObject("tips").getBoolean("show"))
        assertTrue(json.getJSONArray("urls").getJSONObject(0).isNull("virustotal"))
    }
}
