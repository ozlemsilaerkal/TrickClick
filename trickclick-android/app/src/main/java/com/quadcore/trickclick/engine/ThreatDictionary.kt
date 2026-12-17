package com.quadcore.trickclick.engine

import org.json.JSONObject

/** Bir manipülasyon taktiği: aciliyet, korkutma, kurum taklidi... */
data class Tactic(
    val id: String,
    val label: String,
    val description: String,
    val weight: Int,
    val keywords: List<String>,
    val regex: Map<String, String>,  // kalıp adı -> düzenli ifade (IBAN, para tutarı, telefon)
)

/**
 * Tehdit sözlüğü. Uygulamanın içindeki assets/threat_dictionary.json dosyasından okunur.
 * Sözlüğe kelime eklemek için sadece o dosyayı düzenlemek yeterli; kod değişmez.
 */
data class ThreatDictionary(
    val tactics: List<Tactic>,
    val shortenerDomains: Set<String>,
    val suspiciousTlds: Set<String>,
    val officialDomains: Map<String, List<String>>,  // marka -> resmi alan adları (sırası korunur)
    val exceptions: List<String>,
) {
    companion object {
        fun parse(json: String): ThreatDictionary {
            val root = JSONObject(json)
            val tacticsJson = root.optJSONObject("tactics") ?: JSONObject()
            val tactics = tacticsJson.keys().asSequence().map { id ->
                val t = tacticsJson.getJSONObject(id)
                val regexJson = t.optJSONObject("regex") ?: JSONObject()
                Tactic(
                    id = id,
                    label = t.optString("label", id),
                    description = t.optString("description", ""),
                    weight = t.optInt("weight", 10),
                    keywords = t.optJSONArray("keywords").toStringList(),
                    regex = regexJson.keys().asSequence().associateWith { regexJson.getString(it) },
                )
            }.toList()

            val officialJson = root.optJSONObject("official_domains") ?: JSONObject()
            val official = LinkedHashMap<String, List<String>>()
            officialJson.keys().forEach { official[it] = officialJson.optJSONArray(it).toStringList() }

            return ThreatDictionary(
                tactics = tactics,
                shortenerDomains = root.optJSONArray("shortener_domains").toStringList().toSet(),
                suspiciousTlds = root.optJSONArray("suspicious_tlds").toStringList().toSet(),
                officialDomains = official,
                exceptions = root.optJSONArray("exceptions").toStringList(),
            )
        }

        private fun org.json.JSONArray?.toStringList(): List<String> =
            if (this == null) emptyList() else (0 until length()).map { getString(it) }
    }
}
