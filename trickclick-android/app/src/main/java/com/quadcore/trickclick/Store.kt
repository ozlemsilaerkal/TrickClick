package com.quadcore.trickclick

import android.content.Context
import org.json.JSONArray

/**
 * Basit yerel kayıt: kontrol edilen mesajlar ve sunucu adresi telefonda (SharedPreferences) saklanır.
 * Veritabanı yerine bunu seçtik; en fazla son 100 mesajı tutuyoruz.
 */
object Store {
    private const val PREFS = "trickclick"
    private const val KEY_MESSAGES = "messages"
    private const val KEY_SERVER = "server_url"
    private const val MAX_MESSAGES = 100

    /** Emülatör bilgisayara bu adresten ulaşır. Gerçek telefonda bilgisayarın Wi-Fi IP'si yazılır. */
    const val DEFAULT_SERVER = "http://10.0.2.2:8000"

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun serverUrl(context: Context): String =
        prefs(context).getString(KEY_SERVER, DEFAULT_SERVER) ?: DEFAULT_SERVER

    fun setServerUrl(context: Context, url: String) {
        prefs(context).edit().putString(KEY_SERVER, url.trim().trimEnd('/')).apply()
    }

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
