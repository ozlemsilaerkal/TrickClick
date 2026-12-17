package com.quadcore.trickclick

import org.json.JSONArray
import org.json.JSONObject

/** Kontrol edilen bir mesaj ve (varsa) sunucudan gelen sonucu. */
data class CheckedMessage(
    val id: Long,
    val sender: String,
    val text: String,
    val source: String,          // "sms", "manual", "share"
    val time: Long,
    val result: JSONObject?,     // Sunucunun /analyze cevabı; hata olduysa null
    val error: String?           // Sunucuya ulaşılamadıysa açıklama
) {
    val level: String get() = result?.optString("level", "") ?: ""
    val label: String get() = result?.optString("label", "") ?: "Kontrol edilemedi"
    val score: Int get() = result?.optInt("score", 0) ?: 0

    fun toJson(): JSONObject = JSONObject()
        .put("id", id)
        .put("sender", sender)
        .put("text", text)
        .put("source", source)
        .put("time", time)
        .put("result", result ?: JSONObject.NULL)
        .put("error", error ?: JSONObject.NULL)

    companion object {
        fun fromJson(o: JSONObject) = CheckedMessage(
            id = o.getLong("id"),
            sender = o.optString("sender", ""),
            text = o.optString("text", ""),
            source = o.optString("source", "sms"),
            time = o.optLong("time", 0L),
            result = o.optJSONObject("result"),
            error = if (o.isNull("error")) null else o.optString("error")
        )
    }
}

/** JSONArray içindeki metinleri Kotlin listesine çevirir. */
fun JSONArray?.strings(): List<String> {
    if (this == null) return emptyList()
    return (0 until length()).map { optString(it) }
}
