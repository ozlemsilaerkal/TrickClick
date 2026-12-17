package com.quadcore.trickclick.engine

import java.util.Locale

/** SMS metnindeki linkleri bulan yardımcı. */
object UrlExtractor {
    // Şunları yakalar:
    //   https://ornek.com/abc   http://ornek.com
    //   www.ornek.com/abc       bit.ly/kargo-link   ptt-kargo.xyz/takip
    // Üçüncü kalıptaki (?<!...) kısmı: "ali@ornek.com" gibi e-posta adreslerini link saymamak için.
    private val URL_RE = Regex(
        "(?:https?://)[^\\s<>\"']+" +
            "|www\\.[^\\s<>\"']+" +
            "|(?<![@\\p{L}\\p{N}_.])[a-z0-9-]+(?:\\.[a-z0-9-]+)*\\.[a-z]{2,}(?:/[^\\s<>\"']*)?",
        RegexOption.IGNORE_CASE,
    )

    // Cümle sonundaki noktalama işaretleri linkin parçası değildir
    private const val TRAILING = ".,;:!?)]}'\""

    /** Linkin sunucu adını döndürür (küçük harfle, port ve kullanıcı adı olmadan). */
    fun hostOf(url: String): String {
        var rest = url.substringAfter("://", url)
        rest = rest.takeWhile { it != '/' && it != '?' && it != '#' }
        rest = rest.substringAfterLast('@')
        rest = if (rest.startsWith("[")) rest.substringAfter('[').substringBefore(']')  // IPv6
               else rest.substringBefore(':')
        return rest.lowercase(Locale.ROOT)
    }

    /** "saat 10.30" veya "v1.2" gibi linke benzemeyen şeyleri eler. */
    private fun looksLikeDomain(candidate: String): Boolean {
        val host = hostOf(candidate)
        val tld = host.substringAfterLast('.')
        return '.' in host && tld.length >= 2 && tld.all { it.isLetter() }
    }

    /**
     * Metindeki linkleri sırasıyla ve tekrarsız döndürür.
     * Başında http yoksa "http://" eklenir; böylece sonraki adımlar hepsini aynı şekilde işler.
     */
    fun extractUrls(text: String): List<String> {
        val found = mutableListOf<String>()
        for (match in URL_RE.findAll(text)) {
            var url = match.value.trimEnd { it in TRAILING }
            if (!looksLikeDomain(url)) continue
            if (!url.lowercase(Locale.ROOT).startsWith("http://") && !url.lowercase(Locale.ROOT).startsWith("https://")) {
                url = "http://$url"
            }
            if (url !in found) found.add(url)
        }
        return found
    }

    /** Linkin alan adı. Örnek: "https://www.ornek.com/a" -> "ornek.com" */
    fun getDomain(url: String): String {
        val host = hostOf(url)
        return if (host.startsWith("www.")) host.substring(4) else host
    }
}
