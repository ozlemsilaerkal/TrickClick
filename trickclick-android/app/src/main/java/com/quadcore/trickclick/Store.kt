package com.quadcore.trickclick

import android.content.Context
import org.json.JSONArray

/**
 * Basit yerel kayıt: kontrol edilen mesajlar telefonda (SharedPreferences) saklanır.
 * Her kullanıcının mesajları ayrı bir dosyada, kullanıcı kimliğine (uid) göre tutulur;
 * böylece aynı telefonda giriş yapan iki kişi birbirinin mesajlarını göremez.
 * Kullanıcı başına en fazla son 100 mesajı tutuyoruz.
 */
object Store {
    private const val KEY_MESSAGES = "messages"
    private const val MAX_MESSAGES = 100

    /** Kullanıcıya özel dosya adı. Firebase uid'si sadece harf ve rakamdan oluşur; yine de temizliyoruz. */
    fun fileFor(uid: String): String {
        require(uid.isNotBlank()) { "Kullanıcı kimliği boş olamaz" }
        return "messages_" + uid.replace(Regex("[^A-Za-z0-9_-]"), "_")
    }

    private fun prefs(context: Context, uid: String) =
        context.applicationContext.getSharedPreferences(fileFor(uid), Context.MODE_PRIVATE)

    @Synchronized
    fun all(context: Context, uid: String): List<CheckedMessage> {
        val raw = prefs(context, uid).getString(KEY_MESSAGES, "[]") ?: "[]"
        return try {
            val arr = JSONArray(raw)
            (0 until arr.length()).map { CheckedMessage.fromJson(arr.getJSONObject(it)) }
        } catch (e: Exception) {
            emptyList()
        }
    }

    fun find(context: Context, uid: String, id: Long): CheckedMessage? =
        all(context, uid).firstOrNull { it.id == id }

    /** Aynı metin daha önce kontrol edildiyse onu bulur (gelen kutusu taramasında tekrar sormamak için). */
    fun findByText(context: Context, uid: String, sender: String, text: String): CheckedMessage? =
        all(context, uid).firstOrNull { it.sender == sender && it.text == text && it.result != null }

    /** Yeni mesajı listenin başına ekler (aynı id varsa yerine koyar). */
    @Synchronized
    fun save(context: Context, uid: String, message: CheckedMessage) {
        val list = all(context, uid).filter { it.id != message.id }.toMutableList()
        list.add(0, message)
        val arr = JSONArray()
        list.take(MAX_MESSAGES).forEach { arr.put(it.toJson()) }
        prefs(context, uid).edit().putString(KEY_MESSAGES, arr.toString()).apply()
    }

    @Synchronized
    fun clear(context: Context, uid: String) {
        prefs(context, uid).edit().remove(KEY_MESSAGES).apply()
    }
}
