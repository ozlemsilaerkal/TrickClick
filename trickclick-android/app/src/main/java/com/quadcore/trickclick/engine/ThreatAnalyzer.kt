package com.quadcore.trickclick.engine

/** Mesajda bulunan bir taktik ve onu ele veren kelimeler. */
data class TacticMatch(
    val tacticId: String,
    val label: String,
    val description: String,
    val weight: Int,
    val keywords: List<String>,
) {
    /** Risk puanına katkı: her ek kelime +5, en fazla ağırlığın 2 katı. */
    val points: Int get() = minOf(weight + 5 * (keywords.size - 1), weight * 2)
}

/**
 * SMS metnindeki psikolojik manipülasyon taktiklerini bulur.
 *
 * Nasıl çalışır?
 * Sözlükteki her kelimeyi bir Hash Map'e koyuyoruz: kelime -> taktik.
 * Mesajdaki her kelime için bu map'e bakmak ortalama O(1) sürer.
 *
 * Türkçe ekler: "bloke" mesajda "blokeli", "kargo" ise "kargonuz" olarak geçebilir.
 * Bu yüzden 4 harf ve üstü sözlük kelimelerini "kök" gibi kullanıyoruz.
 */
class ThreatAnalyzer(private val dictionary: ThreatDictionary) {

    companion object {
        const val MIN_PREFIX_LEN = 4  // Bundan kısa kelimeler ("ptt", "gib") sadece tam eşleşir
    }

    private val tactics = dictionary.tactics.associateBy { it.id }
    private val exact = HashMap<String, Pair<String, String>>()            // kısa kelimeler: tam eşleşme
    private val prefix = HashMap<String, Pair<String, String>>()           // uzun kelimeler: kök eşleşmesi
    private val phrases = LinkedHashMap<String, Pair<String, String>>()    // çok kelimeli ifadeler ("son gün")
    private val patterns = mutableListOf<Triple<String, String, Regex>>()  // (taktik, kalıp adı, regex)

    // Kök eşleşmesinin yanlış alarm verdiği kelimeler: "para" -> "paragraf", "tutar" -> "tutarlı".
    private val exceptions = dictionary.exceptions.map { TextUtils.normalize(it) }.filter { it.isNotEmpty() }

    init {
        for (tactic in dictionary.tactics) {
            for ((name, pattern) in tactic.regex) {
                try {
                    patterns.add(Triple(tactic.id, name, Regex(pattern, RegexOption.IGNORE_CASE)))
                } catch (e: Exception) {
                    // Hatalı bir kalıp tüm sistemi bozmasın
                }
            }
            for (keyword in tactic.keywords) {
                val norm = TextUtils.normalize(keyword)
                if (norm.isEmpty()) continue
                val entry = tactic.id to keyword
                when {
                    ' ' in norm -> phrases[norm] = entry
                    norm.length >= MIN_PREFIX_LEN -> prefix[norm] = entry
                    else -> exact[norm] = entry
                }
            }
        }
    }

    /** Bir kelimeyi sözlükte arar. Önce en uzun kökü dener. */
    private fun lookupWord(word: String): Pair<String, String>? {
        exact[word]?.let { return it }
        if (exceptions.any { word.startsWith(it) }) return null
        for (end in word.length downTo MIN_PREFIX_LEN) {
            prefix[word.substring(0, end)]?.let { return it }
        }
        return null
    }

    /** Metinde bulunan taktikleri, ağırlığı yüksek olandan başlayarak döndürür. */
    fun analyze(text: String): List<TacticMatch> {
        val words = TextUtils.normalize(text).split(" ").filter { it.isNotEmpty() }
        val found = LinkedHashMap<String, MutableList<String>>()

        fun add(hit: Pair<String, String>) {
            val bucket = found.getOrPut(hit.first) { mutableListOf() }
            if (hit.second !in bucket) bucket.add(hit.second)
        }

        // 1) Tek kelimeler
        for (word in words) lookupWord(word)?.let { add(it) }

        // 2) Çok kelimeli ifadeler. İfade bir kelime başında başlamalı; son kelimeye ek gelebilir
        //    ("adres güncelle" -> "adres güncellemesi").
        val padded = " " + words.joinToString(" ")
        for ((phrase, hit) in phrases) {
            if (padded.contains(" $phrase")) add(hit)
        }

        // 3) Kalıplar (IBAN, para tutarı, telefon). Ham metinde aranır.
        for ((tacticId, name, regex) in patterns) {
            if (regex.containsMatchIn(text)) add(tacticId to name)
        }

        return found.map { (tacticId, keywords) ->
            val t = tactics.getValue(tacticId)
            TacticMatch(tacticId, t.label, t.description, t.weight, keywords)
        }.sortedByDescending { it.weight }
    }
}
