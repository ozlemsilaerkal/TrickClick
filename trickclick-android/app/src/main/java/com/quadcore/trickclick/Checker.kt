package com.quadcore.trickclick

import android.content.Context

/**
 * Bir mesajı analiz edip sonucu, giriş yapmış kullanıcının kayıtlarına ekleyen ortak fonksiyon.
 * Hem gelen SMS (SmsReceiver) hem de elle kontrol ve gelen kutusu taraması bunu kullanır.
 * İnternete çıkabildiği için arka plan thread'inde çağrılmalı.
 */
object Checker {
    private const val MAX_TEXT = 2000  // Çok uzun metinlerin sadece başı incelenir

    private var lastId = 0L

    /** Her mesaja benzersiz bir id: zaman damgası, aynı milisaniyede ikinci mesaj gelirse +1 */
    @Synchronized
    private fun nextId(): Long {
        lastId = maxOf(System.currentTimeMillis(), lastId + 1)
        return lastId
    }

    fun check(
        context: Context,
        uid: String,
        sender: String,
        text: String,
        source: String,
        onlineBudgetMs: Long = Long.MAX_VALUE,
    ): CheckedMessage {
        val id = nextId()
        val message = try {
            val result = Engine.analyze(context, text.take(MAX_TEXT), onlineBudgetMs)
            CheckedMessage(id, sender, text, source, System.currentTimeMillis(), result, null)
        } catch (e: Exception) {
            CheckedMessage(id, sender, text, source, System.currentTimeMillis(), null,
                "Mesaj kontrol edilemedi: ${e.message ?: e.javaClass.simpleName}")
        }
        Store.save(context, uid, message)
        return message
    }
}
