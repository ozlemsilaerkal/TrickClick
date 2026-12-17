package com.quadcore.trickclick

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat

/** Şüpheli veya tehlikeli bir SMS gelince telefon bildirimi gösterir. */
object Notifier {
    private const val CHANNEL_ID = "suspicious_sms"

    fun createChannel(context: Context) {
        val channel = NotificationChannel(
            CHANNEL_ID,
            context.getString(R.string.channel_name),
            NotificationManager.IMPORTANCE_HIGH
        ).apply { description = context.getString(R.string.channel_desc) }
        context.getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
    }

    fun notify(context: Context, message: CheckedMessage) {
        // Güvenli mesajlar için bildirim göstermiyoruz; kullanıcıyı gereksiz yere rahatsız etmeyelim
        if (message.level != "dangerous" && message.level != "suspicious" && message.error == null) return
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS)
            != PackageManager.PERMISSION_GRANTED
        ) return

        createChannel(context)
        val title = if (message.error != null) {
            "TrickClick: Mesaj kontrol edilemedi"
        } else {
            "${LevelStyle.emoji(message.level)} ${message.label} SMS · ${message.score}/100"
        }
        val reason = message.error
            ?: message.result?.optJSONArray("steps")?.optString(0)
            ?: "Ayrıntılar için dokunun."

        val intent = Intent(context, DetailActivity::class.java)
            .putExtra(DetailActivity.EXTRA_ID, message.id)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        val pending = PendingIntent.getActivity(
            context, message.id.toInt(), intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notify)
            .setColor(ContextCompat.getColor(context, R.color.berry))
            .setContentTitle(title)
            .setContentText("${message.sender}: $reason")
            .setStyle(NotificationCompat.BigTextStyle().bigText("Gönderen: ${message.sender}\n$reason"))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .setContentIntent(pending)
            .build()
        NotificationManagerCompat.from(context).notify(message.id.toInt(), notification)
    }
}
