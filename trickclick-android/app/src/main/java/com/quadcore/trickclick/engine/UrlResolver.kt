package com.quadcore.trickclick.engine

import java.io.IOException
import java.net.ConnectException
import java.net.HttpURLConnection
import java.net.Inet4Address
import java.net.Inet6Address
import java.net.InetAddress
import java.net.SocketTimeoutException
import java.net.URL
import java.net.UnknownHostException
import javax.net.ssl.SSLException

/** Bir linki açmanın sonucu: son adres ve geçilen tüm adresler. */
data class ResolveResult(
    val originalUrl: String,
    val finalUrl: String,
    val chain: List<String>,
    val error: String? = null,
)

/**
 * Kısa linklerin (bit.ly gibi) arkasındaki gerçek adresi bulur.
 *
 * Güvenlik: Sayfanın içeriğini indirmiyoruz ve hiçbir şey çalıştırmıyoruz. Sadece sunucunun
 * "şuraya git" (yönlendirme) cevaplarını tek tek takip edip son adresi öğreniyoruz.
 * Her adımda adresin internete açık bir IP'ye gittiğini kontrol ediyoruz; böylece bir mesaj
 * telefonun bağlı olduğu yerel ağdaki cihazlara (modem arayüzü gibi) istek attıramaz.
 */
object UrlResolver {
    const val BLOCKED_MESSAGE = "Link yerel ağa veya özel bir adrese gidiyor; güvenlik nedeniyle açılmadı."
    private const val USER_AGENT = "Mozilla/5.0 (TrickClick link checker; student project)"
    private val REDIRECT_CODES = setOf(301, 302, 303, 307, 308)

    /** Linke bir kez gidip (durum kodu, Location başlığı) döndürür. Sayfa gövdesini okumaz. */
    fun httpOpen(url: String, timeoutMs: Int): Pair<Int, String?> {
        val conn = URL(url).openConnection() as HttpURLConnection
        try {
            conn.instanceFollowRedirects = false
            conn.connectTimeout = timeoutMs
            conn.readTimeout = timeoutMs
            conn.setRequestProperty("User-Agent", USER_AGENT)
            return conn.responseCode to conn.getHeaderField("Location")
        } finally {
            conn.disconnect()
        }
    }

    /** IP adresi internete açık mı? (127.0.0.1, 192.168.x.x, 10.x.x.x, 169.254.x.x... değil) */
    fun isPublicAddress(ip: InetAddress): Boolean {
        if (ip.isLoopbackAddress || ip.isSiteLocalAddress || ip.isLinkLocalAddress ||
            ip.isAnyLocalAddress || ip.isMulticastAddress) return false
        val b = ip.address.map { it.toInt() and 0xFF }
        return when (ip) {
            is Inet4Address -> !(b[0] == 0 || b[0] >= 240 ||                // 0.0.0.0/8, ayrılmış
                (b[0] == 100 && b[1] in 64..127) ||                          // operatör NAT'ı
                (b[0] == 192 && b[1] == 0 && b[2] == 0) ||                   // 192.0.0.0/24
                (b[0] == 198 && b[1] in 18..19))                             // test ağı
            is Inet6Address -> (b[0] and 0xFE) != 0xFC                       // fc00::/7 yerel adresler
            else -> true
        }
    }

    /**
     * Sunucu adının gittiği tüm IP'ler internete açık mı?
     * Ad çözülemezse true döner; bağlantı hatasını asıl istek zaten bildirir.
     */
    fun isPublicHost(host: String): Boolean {
        if (host.isEmpty()) return false
        val addresses = try {
            InetAddress.getAllByName(host)
        } catch (e: UnknownHostException) {
            return true
        }
        return addresses.all { isPublicAddress(it) }
    }

    private fun allowed(url: String, hostCheck: (String) -> Boolean): Boolean {
        val lower = url.lowercase()
        if (!lower.startsWith("http://") && !lower.startsWith("https://")) return false
        return hostCheck(UrlExtractor.hostOf(url))
    }

    /** Göreli bir yönlendirme adresini ("/giris") tam adrese çevirir. */
    private fun join(base: String, location: String): String =
        try { URL(URL(base), location).toString() } catch (e: Exception) { location }

    /**
     * Linki yönlendirmeleri takip ederek son adresine kadar açar.
     * Hata olursa uygulama çökmez; orijinal adres ve bir hata mesajı döner.
     */
    fun resolve(
        url: String,
        timeoutMs: Int = 5_000,
        maxRedirects: Int = 6,
        open: (String, Int) -> Pair<Int, String?> = ::httpOpen,
        hostCheck: (String) -> Boolean = ::isPublicHost,
    ): ResolveResult {
        val chain = mutableListOf(url)
        var current = url
        val error = try {
            repeat(maxRedirects + 1) {
                if (!allowed(current, hostCheck)) {
                    return ResolveResult(url, if (chain.size > 1) current else url, chain, BLOCKED_MESSAGE)
                }
                val (code, location) = open(current, timeoutMs)
                if (code !in REDIRECT_CODES || location.isNullOrBlank()) {
                    return ResolveResult(url, current, chain)
                }
                current = join(current, location)
                chain.add(current)
            }
            "Link çok fazla yönlendirme yapıyor (şüpheli bir davranış)."
        } catch (e: SocketTimeoutException) {
            "Site zamanında cevap vermedi."
        } catch (e: UnknownHostException) {
            "Siteye bağlanılamadı (site kapalı veya adres mevcut değil)."
        } catch (e: ConnectException) {
            "Siteye bağlanılamadı (site kapalı veya adres mevcut değil)."
        } catch (e: SSLException) {
            "Sitenin güvenlik sertifikası doğrulanamadı; bağlantı güvenli kurulamadı."
        } catch (e: IOException) {
            "Link açılamadı (bağlantı hatası)."
        } catch (e: IllegalArgumentException) {
            "Link açılamadı: geçersiz adres"
        }
        // Yarıda kalan bir yönlendirme zincirinde, o ana kadar öğrenilen gerçek adresi koru:
        // link kısaltıcı bizi bir yere yönlendirdiyse o adres yine incelenebilsin.
        return if (chain.size > 1) ResolveResult(url, current, chain, error)
               else ResolveResult(url, url, listOf(url), error)
    }
}
