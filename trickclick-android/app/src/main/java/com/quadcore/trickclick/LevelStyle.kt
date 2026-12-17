package com.quadcore.trickclick

import android.content.Context
import androidx.core.content.ContextCompat

/** Sonuç seviyesine göre renk ve emoji. */
object LevelStyle {
    fun emoji(level: String) = when (level) {
        "dangerous" -> "🚨"
        "suspicious" -> "⚠️"
        "safe" -> "✅"
        else -> "❔"
    }

    fun textColor(context: Context, level: String) = ContextCompat.getColor(context, when (level) {
        "dangerous" -> R.color.dangerous
        "suspicious" -> R.color.suspicious
        "safe" -> R.color.safe
        else -> R.color.muted
    })

    fun backgroundColor(context: Context, level: String) = ContextCompat.getColor(context, when (level) {
        "dangerous" -> R.color.dangerous_bg
        "suspicious" -> R.color.suspicious_bg
        "safe" -> R.color.safe_bg
        else -> R.color.bg
    })
}
