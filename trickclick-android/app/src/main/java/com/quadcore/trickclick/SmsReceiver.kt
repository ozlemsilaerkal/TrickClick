package com.quadcore.trickclick

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.provider.Telephony
import com.quadcore.trickclick.account.Auth
import kotlin.concurrent.thread

/**
 * Telefona yeni SMS geldiğinde Android bu sınıfı çalıştırır.
 * Mesajı telefonda analiz eder, sonucu kaydeder ve şüpheliyse bildirim gösterir.
 * Mesajı silmez veya engellemez; sadece kullanıcıyı uyarır.
 * Sonuç, giriş yapmış kullanıcının kayıtlarına eklenir; kimse giriş yapmamışsa SMS kontrol edilmez
 * (sonuç kime ait olduğu bilinmeyen bir yere kaydedilmesin diye).
 */
class SmsReceiver : BroadcastReceiver() {

    companion object {
        // Android, gelen SMS'i işleyen koda sınırlı süre tanır. Linkleri internetten kontrol etmeye
        // bu kadar süre ayırıyoruz; kalan linkler sadece adresinden incelenir.
        private const val ONLINE_BUDGET_MS = 15_000L
    }

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Telephony.Sms.Intents.SMS_RECEIVED_ACTION) return
        val uid = Auth.currentAccount(context)?.uid ?: return

        // Uzun bir SMS birkaç parça halinde gelir; aynı göndericinin parçalarını birleştiriyoruz
        val parts = Telephony.Sms.Intents.getMessagesFromIntent(intent) ?: return
        val bySender = linkedMapOf<String, StringBuilder>()
        for (part in parts) {
            val sender = part.displayOriginatingAddress ?: "Bilinmeyen"
            bySender.getOrPut(sender) { StringBuilder() }.append(part.displayMessageBody ?: "")
        }

        // Link kontrolü (ağ işlemi) ana thread'de yapılamaz: goAsync ile Android'e "biraz bekle" deyip arka planda çalışıyoruz
        val pending = goAsync()
        val appContext = context.applicationContext
        thread {
            try {
                for ((sender, body) in bySender) {
                    val text = body.toString().trim()
                    if (text.isEmpty()) continue
                    val checked = Checker.check(appContext, uid, sender, text, "sms", ONLINE_BUDGET_MS)
                    Notifier.notify(appContext, checked)
                }
            } finally {
                pending.finish()
            }
        }
    }
}
