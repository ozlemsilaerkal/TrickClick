package com.quadcore.trickclick

import android.content.Context
import org.json.JSONArray

/**
 * Basit yerel kayıt: kontrol edilen mesajlar telefonda (SharedPreferences) saklanır.
 * Veritabanı yerine bunu seçtik; en fazla son 100 mesajı tutuyoruz.
 */
object Store {
    private const val PREFS = "trickclick"
    private const val KEY_MESSAGES = "messages"
    private const val MAX_MESSAGES = 100

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    @Synchronized
    fun all(context: Context): List<CheckedMessage> {
        val raw = prefs(context).getString(KEY_MESSAGES, "[]") ?: "[]"
        return try {
            val arr = JSONArray(raw)
            (0 until arr.length()).map { CheckedMessage.fromJson(arr.getJSONObject(it)) }
        } catch (e: Exception) {
            emptyList()
        }
    }

    fun find(context: Context, id: Long): CheckedMessage? = all(context).firstOrNull { it.id == id }

    /** Aynı metin daha önce kontrol edildiyse onu bulur (gelen kutusu taramasında tekrar sormamak için). */
    fun findByText(context: Context, sender: String, text: String): CheckedMessage? =
        all(context).firstOrNull { it.sender == sender && it.text == text && it.result != null }

    /** Yeni mesajı listenin başına ekler (aynı id varsa yerine koyar). */
    @Synchronized
    fun save(context: Context, message: CheckedMessage) {
        val list = all(context).filter { it.id != message.id }.toMutableList()
        list.add(0, message)
        val arr = JSONArray()
        list.take(MAX_MESSAGES).forEach { arr.put(it.toJson()) }
        prefs(context).edit().putString(KEY_MESSAGES, arr.toString()).apply()
    }

    @Synchronized
    fun clear(context: Context) {
        prefs(context).edit().remove(KEY_MESSAGES).apply()
    }
}
