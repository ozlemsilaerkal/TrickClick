package com.quadcore.trickclick.engine

import java.util.Locale

/**
 * Türkçe metinler için yardımcı fonksiyonlar.
 *
 * Neden gerekli?
 * - "I".lowercase() Türkçede yanlış sonuç verir ("ı" olmalı). Bu yüzden önce harfleri elle çeviriyoruz.
 * - Dolandırıcılar bazen Türkçe karakter kullanmaz ("hesabiniz"). Eşleştirmeyi sağlam yapmak için
 *   hem metni hem sözlük kelimelerini ASCII'ye indiriyoruz.
 * - Dolandırıcılar filtrelerden kaçmak için kelimeleri bozar: "ş1fre", "aciiiil", "b l o k e".
 */
object TextUtils {
    private val ASCII_MAP = mapOf(
        'ı' to 'i', 'ş' to 's', 'ğ' to 'g', 'ü' to 'u', 'ö' to 'o', 'ç' to 'c',
        'â' to 'a', 'î' to 'i', 'û' to 'u',
    )

    // Harf yerine kullanılan rakam ve semboller ("leet" yazımı): ş1fre -> sifre
    private val LEET_MAP = mapOf(
        '0' to 'o', '1' to 'i', '3' to 'e', '4' to 'a', '5' to 's', '7' to 't', '@' to 'a', '$' to 's',
    )
    private const val LEET_CHARS = "013457@$"

    private val TOKEN_RE = Regex("[a-z0-9@$]+")
    private val REPEAT_RE = Regex("([a-z])\\1{2,}")  // Aynı harf 3+ kez: "aciiiil"

    /** Metni Türkçe kurallarına göre küçük harfe çevirir. */
    fun turkishLower(text: String): String =
        text.replace('I', 'ı').replace('İ', 'i').lowercase(Locale.ROOT)

    /** Tek bir kelimedeki bozulmaları düzeltir. */
    private fun fixToken(token: String): String {
        var t = token
        val hasLetter = t.any { it in 'a'..'z' }
        if (hasLetter && t.any { it in LEET_CHARS }) {
            // Sadece harf + rakam karışık kelimelerde ("24" olduğu gibi kalır)
            t = t.map { LEET_MAP[it] ?: it }.joinToString("")
        }
        t = t.replace("@", "").replace("$", "")
        return REPEAT_RE.replace(t, "$1")  // "aciiiil" -> "acil"
    }

    /**
     * Harfleri tek tek ayrılmış yazımları birleştirir: ["b","l","o","k","e"] -> ["bloke"].
     * En az 3 tek harf art arda geliyorsa birleştirilir; böylece "e devlet" bozulmaz.
     */
    fun deobfuscateTokens(tokens: List<String>): List<String> {
        val result = mutableListOf<String>()
        val run = mutableListOf<String>()
        for (tok in tokens + "") {  // Sondaki "" son grubu boşaltmak için
            if (tok.length == 1 && tok[0].isLetter()) {
                run.add(tok)
                continue
            }
            if (run.size >= 3) result.add(run.joinToString("")) else result.addAll(run)
            run.clear()
            if (tok.isNotEmpty()) result.add(tok)
        }
        return result
    }

    /**
     * Metni karşılaştırmaya hazır hâle getirir.
     *   "Hesabınız BLOKE edildi!"  -> "hesabiniz bloke edildi"
     *   "Ş1FRENİZİ aciiil girin"   -> "sifrenizi acil girin"
     */
    fun normalize(text: String): String {
        val lowered = turkishLower(text).map { ASCII_MAP[it] ?: it }.joinToString("")
        val tokens = TOKEN_RE.findAll(lowered).map { fixToken(it.value) }.toList()
        return deobfuscateTokens(tokens).filter { it.isNotEmpty() }.joinToString(" ")
    }
}
