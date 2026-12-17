package com.quadcore.trickclick.engine

import org.json.JSONArray
import org.json.JSONObject

/** Mesajdaki bir linkin incelenmesi. */
data class UrlReport(
    val originalUrl: String,
    val finalUrl: String,
    val domain: String,
    val chain: List<String>,
    val resolveError: String?,
    val flags: List<Pair<String, Int>>,  // (açıklama, puan)
    val vt: VTResult?,
    val official: Boolean,              // Son adres resmi bir kurum sitesi mi?
)

data class AnalysisResult(
    val text: String,
    val tactics: List<TacticMatch>,
    val urls: List<UrlReport>,
    val score: Int,
    val level: String,
    val steps: List<String>,
) {
    /** Ekranların kullandığı JSON yapısı (eski Python sunucusunun /analyze cevabıyla aynı). */
    fun toJson(): JSONObject = JSONObject()
        .put("score", score)
        .put("level", level)
        .put("label", Analyzer.LEVEL_LABELS.getValue(level))
        .put("steps", JSONArray(steps.map { it.replace(BOLD_RE, "$1") }))
        .put("tactics", JSONArray(tactics.map {
            JSONObject().put("label", it.label).put("keywords", JSONArray(it.keywords))
        }))
        .put("urls", JSONArray(urls.map { u ->
            JSONObject()
                .put("url", u.originalUrl)
                .put("final_url", u.finalUrl)
                .put("domain", u.domain)
                .put("official", u.official)
                .put("flags", JSONArray(u.flags.map { it.first }))
                .put("virustotal", u.vt?.let { vt ->
                    JSONObject()
                        .put("status", vt.status)
                        .put("malicious", vt.malicious)
                        .put("message", vt.message)
                        .put("permalink", vt.permalink ?: JSONObject.NULL)
                } ?: JSONObject.NULL)
        }))
        .put("tips", JSONObject()
            .put("before", JSONArray(Tips.BEFORE))
            .put("after", JSONArray(Tips.AFTER))
            .put("show", level != Analyzer.SAFE)
            .put("source", Tips.SOURCE))

    private companion object {
        val BOLD_RE = Regex("\\*\\*(.+?)\\*\\*")  // Açıklamalardaki **kalın** işaretleri
    }
}

/**
 * Tüm parçaları birleştiren ana analiz. Bir SMS metnini alır ve şu adımları uygular:
 *  1. Metindeki taktikleri bulur (ThreatAnalyzer)
 *  2. Linkleri ayıklar (UrlExtractor)
 *  3. Kısa linkleri açar (UrlResolver)
 *  4. Linkin kendisinde şüpheli işaret var mı bakar (checkUrlFlags)
 *  5. VirusTotal'a sorar (VirusTotalClient)
 *  6. Bir risk puanı (0-100) hesaplar ve adım adım açıklama üretir
 */
object Analyzer {
    const val SAFE = "safe"
    const val SUSPICIOUS = "suspicious"
    const val DANGEROUS = "dangerous"
    val LEVEL_LABELS = mapOf(SAFE to "Güvenli görünüyor", SUSPICIOUS to "Şüpheli", DANGEROUS to "Tehlikeli")

    const val OFFICIAL_DISCOUNT = 20  // Tüm linkler resmi kurum adreslerine gidiyorsa düşülen puan
    const val COMBO_POINTS = 15       // Kurum adı + bilgi isteği + link bir aradaysa eklenen puan
    const val MAX_TEXT_POINTS = 60    // Metinden gelebilecek en yüksek puan
    const val MAX_ONLINE_URLS = 3     // İnternetten açılıp VirusTotal'a sorulan en fazla link sayısı

    private fun domainMatches(domain: String, official: String) =
        domain == official || domain.endsWith(".$official")

    /** Link, sözlükteki resmi kurum adreslerinden birine mi gidiyor? (ör. turkiye.gov.tr) */
    fun isOfficial(url: String, dictionary: ThreatDictionary): Boolean {
        val domain = UrlExtractor.getDomain(url)
        return dictionary.officialDomains.values.any { list -> list.any { domainMatches(domain, it) } }
    }

    private val IPV4_RE = Regex("(25[0-5]|2[0-4]\\d|1\\d\\d|[1-9]?\\d)(\\.(25[0-5]|2[0-4]\\d|1\\d\\d|[1-9]?\\d)){3}")

    private fun isIpAddress(host: String) = IPV4_RE.matches(host) || ':' in host

    /** Linkin kendisindeki şüpheli işaretleri bulur. (açıklama, puan) listesi döner. */
    fun checkUrlFlags(url: String, dictionary: ThreatDictionary): List<Pair<String, Int>> {
        val flags = mutableListOf<Pair<String, Int>>()
        val domain = UrlExtractor.getDomain(url)
        if (domain.isEmpty()) return flags

        if (domain in dictionary.shortenerDomains) {
            flags.add("'$domain' bir link kısaltma servisi; gerçek adres gizlenmiş." to 10)
        }
        if (isIpAddress(domain)) {
            flags.add("Link bir alan adı yerine doğrudan IP adresi kullanıyor." to 25)
        }
        val tld = domain.substringAfterLast('.')
        if (tld in dictionary.suspiciousTlds) {
            flags.add("'.$tld' uzantısı dolandırıcılık sitelerinde sık kullanılıyor." to 15)
        }
        if (domain.startsWith("xn--") || ".xn--" in domain) {
            flags.add("Alan adında gerçek bir siteyi taklit edebilen özel karakterler var (punycode)." to 20)
        }
        val netloc = url.substringAfter("//").substringBefore("/")
        if ('@' in netloc) {
            flags.add("Linkte '@' işareti var; bu, gerçek adresi gizlemek için kullanılan bir hiledir." to 20)
        }
        // Kurum taklidi: alan adında "ptt" geçiyor ama ptt.gov.tr değil
        val parts = domain.split('.', '-')
        for ((brand, officials) in dictionary.officialDomains) {
            if (parts.any { it.startsWith(brand) } && officials.none { domainMatches(domain, it) }) {
                flags.add("Alan adında '$brand' geçiyor ama bu adres kurumun resmi sitesi " +
                    "(${officials.joinToString(", ")}) değil. Kurum taklidi olabilir." to 30)
                break
            }
        }
        return flags
    }

    /**
     * Klasik oltalama kalıbı: bir kurum adı, bir bilgi/tıklama isteği ve resmi OLMAYAN bir link.
     * Her biri tek başına masum olabilir ("kargonuz yola çıktı"), ama üçü bir aradaysa risk çok artar.
     */
    fun isPhishingCombo(tactics: List<TacticMatch>, urls: List<UrlReport>): Boolean {
        val ids = tactics.map { it.tacticId }.toSet()
        return "authority" in ids && "data_request" in ids && urls.any { !it.official }
    }

    private fun vtPoints(vt: VTResult?): Int = when {
        vt == null || vt.status != "ok" -> 0
        vt.malicious >= 3 -> 60
        vt.malicious >= 1 -> 35
        vt.suspicious >= 1 -> 15
        else -> 0
    }

    fun level(score: Int): String = when {
        score >= 60 -> DANGEROUS
        score >= 25 -> SUSPICIOUS
        else -> SAFE
    }

    // Reklam SMS'lerinin sonundaki "RED yazıp ... numarasına gönderin" ret seçeneği
    private val OPT_OUT_RE = Regex("\\bred\\b.{0,30}\\b(yaz|gonder)", RegexOption.IGNORE_CASE)

    fun isCommercial(text: String) = OPT_OUT_RE.containsMatchIn(TextUtils.normalize(text))

    /** Kullanıcıya gösterilecek "tehdidin anatomisi" açıklaması. */
    private fun buildSteps(tactics: List<TacticMatch>, urls: List<UrlReport>, text: String): List<String> {
        val steps = mutableListOf<String>()
        if (text.isNotEmpty() && isCommercial(text)) {
            steps.add("**Reklam mesajı:** Mesajın sonunda \"RED yazıp gönder\" gibi bir ret seçeneği var; bu, " +
                "ticari (reklam) SMS'lerde görülür. Reklam her zaman dolandırıcılık değildir. İstemiyorsanız " +
                "bu seçenekle listeden çıkabilir ya da numarayı engelleyebilirsiniz.")
        }
        if (isPhishingCombo(tactics, urls)) {
            steps.add("**Klasik oltalama kalıbı:** Mesajda bir kurum adı, sizden bir şey yapmanızı isteyen bir " +
                "ifade ve bir link bir arada. Dolandırıcılık mesajlarının en yaygın yapısı budur.")
        }
        if (tactics.isNotEmpty()) {
            for (t in tactics) {
                val words = t.keywords.joinToString(", ") { "“$it”" }
                steps.add("**${t.label}:** Mesajda $words ifadeleri geçiyor. ${t.description}")
            }
        } else {
            steps.add("Mesajın metninde bilinen bir manipülasyon taktiği bulunamadı.")
        }

        if (urls.isEmpty()) {
            steps.add("Mesajda link bulunamadı. Yine de sizden bilgi veya para isteyen mesajlara dikkat edin.")
        }
        for (u in urls) {
            if (u.official) {
                steps.add("**Resmi adres:** Link kurumun resmi sitesine (**${u.domain}**) gidiyor. " +
                    "Bu, mesajın gerçek olma ihtimalini artırır; yine de şifrenizi kimseyle paylaşmayın.")
            }
            if (u.resolveError != null) {
                steps.add("**Link kontrolü:** ${u.originalUrl} açılamadı. ${u.resolveError}")
            }
            // Yönlendirme yarıda kalsa bile öğrenilen gerçek hedefi göster. Aynı sitenin kendi içindeki
            // yönlendirmesi (http://ptt.gov.tr -> https://www.ptt.gov.tr) "gizlenmiş hedef" sayılmaz.
            if (u.chain.size > 1 && UrlExtractor.getDomain(u.originalUrl) != u.domain) {
                steps.add("**Gizlenmiş hedef:** ${u.originalUrl} linki sizi aslında " +
                    "**${u.domain}** adresine götürüyor (${u.chain.size - 1} yönlendirme).")
            }
            for ((flag, _) in u.flags) steps.add("**Link işareti:** $flag")
            val vt = u.vt
            if (vt != null && vt.status == "ok") {
                if (vt.malicious > 0 || vt.suspicious > 0) {
                    steps.add("**VirusTotal:** ${vt.total} güvenlik motorundan ${vt.malicious} tanesi " +
                        "bu linki zararlı, ${vt.suspicious} tanesi şüpheli olarak işaretledi.")
                } else {
                    steps.add("**VirusTotal:** ${vt.total} güvenlik motorunun hiçbiri bu linki zararlı bulmadı. " +
                        "Bu, linkin kesin güvenli olduğu anlamına gelmez; yeni açılan siteler henüz listelerde olmayabilir.")
                }
            } else if (vt != null && vt.message.isNotEmpty()) {
                steps.add("**VirusTotal:** ${vt.message}")
            }
        }
        return steps
    }

    /**
     * Bir SMS metnini baştan sona analiz eder. İnternete çıkabildiği için arka planda çağrılmalı.
     * vtClient ve resolver testlerde internete çıkmamak için dışarıdan verilebilir.
     * onlineBudgetMs: linkleri internetten kontrol etmeye ayrılan süre. Süre dolunca kalan linkler
     * sadece adresinden incelenir (gelen SMS'i işlerken Android'in tanıdığı süre sınırlı olduğu için).
     */
    fun analyze(
        text: String,
        dictionary: ThreatDictionary,
        vtClient: VirusTotalClient? = null,
        resolver: (String) -> ResolveResult = { UrlResolver.resolve(it) },
        followLinks: Boolean = true,
        onlineBudgetMs: Long = Long.MAX_VALUE,
        clock: () -> Long = System::currentTimeMillis,
    ): AnalysisResult {
        val tactics = ThreatAnalyzer(dictionary).analyze(text)
        var score = minOf(tactics.sumOf { it.points }, MAX_TEXT_POINTS)
        val start = clock()
        var outOfTime = 0

        val reports = UrlExtractor.extractUrls(text).mapIndexed { i, url ->
            // Çok linkli mesajlarda cevap gecikmesin diye sadece ilk birkaç link internetten kontrol edilir
            val inTime = clock() - start < onlineBudgetMs
            if (followLinks && i < MAX_ONLINE_URLS && !inTime) outOfTime++
            val online = followLinks && i < MAX_ONLINE_URLS && inTime
            val res = if (online) resolver(url) else ResolveResult(url, url, listOf(url))
            val final = res.finalUrl
            var flags = checkUrlFlags(url, dictionary)
            if (final != url) {  // Gerçek adresi de kontrol et (aynı uyarıyı iki kez ekleme)
                val seen = flags.map { it.first }.toSet()
                flags = flags + checkUrlFlags(final, dictionary).filter { it.first !in seen }
            }
            val vt = if (online) vtClient?.checkUrl(final) else null
            UrlReport(url, final, UrlExtractor.getDomain(final), res.chain, res.error, flags, vt,
                official = isOfficial(final, dictionary))
        }

        val urlScore = reports.maxOfOrNull { r -> r.flags.sumOf { it.second } + vtPoints(r.vt) } ?: 0
        val combo = if (isPhishingCombo(tactics, reports)) COMBO_POINTS else 0
        // Tüm linkler resmi adreslere gidiyorsa ve VirusTotal'da zararlı çıkmadıysa puanı düşür
        val discount = if (reports.isNotEmpty() && reports.all { it.official && vtPoints(it.vt) == 0 }) OFFICIAL_DISCOUNT else 0
        score = (score + urlScore + combo - discount).coerceIn(0, 100)

        val steps = buildSteps(tactics, reports, text).toMutableList()
        if (followLinks && reports.size > MAX_ONLINE_URLS) {
            steps.add("**Not:** Mesajda ${reports.size} link var. Hızlı cevap verebilmek için sadece ilk " +
                "$MAX_ONLINE_URLS tanesi açılıp VirusTotal'a soruldu; diğerlerinin sadece adresi incelendi.")
        }
        if (outOfTime > 0) {
            steps.add("**Not:** Süre yetmediği için $outOfTime link açılmadan, sadece adresinden incelendi. " +
                "Mesajı uygulamada tekrar kontrol ederek tam sonucu görebilirsiniz.")
        }
        return AnalysisResult(text, tactics, reports, score, level(score), steps)
    }
}
