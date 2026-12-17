package com.quadcore.trickclick

import android.content.Context

/**
 * Bir mesajı sunucuya gönderip sonucu kaydeden ortak fonksiyon.
 * Hem gelen SMS (SmsReceiver) hem de elle kontrol ve gelen kutusu taraması bunu kullanır.
 * Ağa çıktığı için arka plan thread'inde çağrılmalı.
 */
object Checker {
    private var lastId = 0L

    /** Her mesaja benzersiz bir id: zaman damgası, aynı milisaniyede ikinci mesaj gelirse +1 */
    @Synchronized
    private fun nextId(): Long {
        lastId = maxOf(System.currentTimeMillis(), lastId + 1)
        return lastId
    }

    fun check(context: Context, sender: String, text: String, source: String): CheckedMessage {
        val id = nextId()
        val message = try {
            val result = TrickClickApi.analyze(Store.serverUrl(context), text, sender, source)
            CheckedMessage(id, sender, text, source, System.currentTimeMillis(), result, null)
        } catch (e: Exception) {
            CheckedMessage(id, sender, text, source, System.currentTimeMillis(), null,
                TrickClickApi.friendlyError(e))
        }
        Store.save(context, message)
        return message
    }
}
