package com.quadcore.trickclick

import android.content.ActivityNotFoundException
import android.content.ComponentName
import android.content.Intent
import android.graphics.Typeface
import android.os.Bundle
import android.util.TypedValue
import android.view.ViewGroup
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import com.quadcore.trickclick.account.requireAccount

/**
 * Bir mesajın sonucunu ayrıntılı gösterir: seviye, puan, nedenler, linkler ve korunma önerileri.
 * Bölüm sayısı sonuca göre değiştiği için ekranı XML yerine koddan kuruyoruz.
 */
class DetailActivity : AppCompatActivity() {

    companion object {
        const val EXTRA_ID = "message_id"
    }

    private lateinit var content: LinearLayout

    override fun onResume() {
        super.onResume()
        requireAccount()  // Başka bir ekranda çıkış yapıldıysa bu ekran açık kalmasın
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Giriş gerektiren ekran: çıkış yapılmışsa giriş ekranına gönderilir
        val account = requireAccount() ?: return
        setContentView(R.layout.activity_detail)
        fitSystemBars()
        content = findViewById(R.id.content)

        // Sadece giriş yapan kullanıcının kendi mesajları aranır
        val message = Store.find(this, account.uid, intent.getLongExtra(EXTRA_ID, -1))
        if (message == null) {
            addText("Mesaj bulunamadı.", 16f)
            return
        }
        show(message)
    }

    private fun show(m: CheckedMessage) {
        // 1) Sonuç kutusu
        val header = TextView(this).apply {
            text = if (m.result != null) "${LevelStyle.emoji(m.level)} ${m.label}\nRisk puanı: ${m.score}/100"
                   else "❔ Kontrol edilemedi"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 22f)
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(LevelStyle.textColor(context, m.level))
            setBackgroundColor(LevelStyle.backgroundColor(context, m.level))
            setPadding(dp(16), dp(14), dp(16), dp(14))
        }
        content.addView(header, matchWidth())
        when (m.level) {
            "dangerous" -> addText("Bu mesaj büyük ihtimalle bir dolandırıcılık girişimi. Linke tıklamayın.", 15f)
            "suspicious" -> addText("Bu mesajda dikkat edilmesi gereken işaretler var. Linke tıklamadan önce kontrol edin.", 15f)
            "safe" -> addText("Belirgin bir tehlike işareti bulunamadı. Yine de kişisel bilgilerinizi paylaşmayın.", 15f)
        }
        m.error?.let { addText(it, 15f) }

        // 2) Mesajın kendisi
        addTitle("Mesaj")
        addText(when {
            m.sender.isNotBlank() -> "Gönderen: ${m.sender}"
            m.source == "share" -> "Başka bir uygulamadan paylaşıldı"
            else -> "Elle kontrol edildi"
        }, 13f, muted = true)
        addText(m.text, 15f)

        val result = m.result ?: return

        // 3) Neden? (adım adım açıklama)
        val steps = result.optJSONArray("steps").strings()
        if (steps.isNotEmpty()) {
            addTitle("Neden bu sonuç?")
            steps.forEachIndexed { i, s -> addText("${i + 1}. $s", 15f) }
        }

        // 4) Linkler
        val urls = result.optJSONArray("urls")
        if (urls != null && urls.length() > 0) {
            addTitle("Mesajdaki linkler")
            for (i in 0 until urls.length()) {
                val u = urls.getJSONObject(i)
                val sb = StringBuilder("🔗 ${u.optString("url")}")
                val final = u.optString("final_url")
                if (final.isNotBlank() && final != u.optString("url")) sb.append("\n   → Gerçek adres: $final")
                if (u.optBoolean("official")) sb.append("\n   ✅ Resmi kurum adresi")
                u.optJSONArray("flags").strings().forEach { sb.append("\n   ⚠️ $it") }
                u.optJSONObject("virustotal")?.optString("message")?.takeIf { it.isNotBlank() }
                    ?.let { sb.append("\n   🛡️ VirusTotal: $it") }
                addText(sb.toString(), 14f)
            }
            addText("Linkleri bu ekrandan açamazsınız; bu bilinçli bir tercih.", 12f, muted = true)
        }

        // 5) Korunma önerileri
        val tips = result.optJSONObject("tips")
        if (tips != null && tips.optBoolean("show")) {
            addTitle("Kendinizi nasıl korursunuz?")
            addText("Tıklamadan önce:", 14f, bold = true)
            tips.optJSONArray("before").strings().forEach { addText("• $it", 14f) }
            addText("Linke tıkladıysanız:", 14f, bold = true)
            tips.optJSONArray("after").strings().forEach { addText("• $it", 14f) }
            addText(tips.optString("source"), 12f, muted = true)
        }

        // 6) Yanlış sonuç bildir
        val reportButton = Button(this).apply {
            text = getString(R.string.report_wrong)
            isAllCaps = false  // Otomatik büyük harf Türkçe "i"yi "I" yapıyordu ("BILDIR")
            setOnClickListener { askReport(m) }
        }
        content.addView(reportButton, matchWidth().apply { topMargin = dp(20) })
    }

    private fun askReport(m: CheckedMessage) {
        val input = EditText(this).apply { hint = "Neden yanlış? (isteğe bağlı)" }
        AlertDialog.Builder(this)
            .setTitle(R.string.report_wrong)
            .setView(input)
            .setPositiveButton("Gönder") { _, _ ->
                // Sunucu olmadığı için bildirim Android'in "Paylaş" menüsüyle gönderilir
                // (e-posta, WhatsApp...). Böylece ekip yanlış sonuçları toplayıp sözlüğü düzeltebilir.
                val comment = input.text.toString().trim()
                val body = buildString {
                    appendLine("TrickClick yanlış sonuç bildirimi")
                    appendLine("Sistem sonucu: ${m.label.ifBlank { "Kontrol edilemedi" }} (${m.score}/100)")
                    if (comment.isNotEmpty()) appendLine("Yorum: $comment")
                    appendLine()
                    appendLine("Mesaj:")
                    append(m.text)
                }
                val send = Intent(Intent.ACTION_SEND)
                    .setType("text/plain")
                    .putExtra(Intent.EXTRA_SUBJECT, "TrickClick yanlış sonuç bildirimi")
                    .putExtra(Intent.EXTRA_TEXT, body)
                val chooser = Intent.createChooser(send, getString(R.string.report_wrong))
                    // Listede TrickClick'in kendisi çıkmasın (bildirimi yanlışlıkla kendine paylaşmasın)
                    .putExtra(Intent.EXTRA_EXCLUDE_COMPONENTS, arrayOf(ComponentName(this, MainActivity::class.java)))
                try {
                    startActivity(chooser)
                } catch (e: ActivityNotFoundException) {
                    Toast.makeText(this, "Paylaşabilecek bir uygulama bulunamadı", Toast.LENGTH_SHORT).show()
                }
            }
            .setNegativeButton("Vazgeç", null)
            .show()
    }

    // ---- küçük yardımcılar
    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    private fun matchWidth() = LinearLayout.LayoutParams(
        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
    )

    private fun addTitle(text: String) {
        val tv = TextView(this).apply {
            this.text = text
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 18f)
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(ContextCompat.getColor(context, R.color.berry))
        }
        content.addView(tv, matchWidth().apply { topMargin = dp(20); bottomMargin = dp(4) })
    }

    private fun addText(text: String, size: Float, muted: Boolean = false, bold: Boolean = false) {
        val tv = TextView(this).apply {
            this.text = text
            setTextSize(TypedValue.COMPLEX_UNIT_SP, size)
            setTextColor(ContextCompat.getColor(context, if (muted) R.color.muted else R.color.ink))
            if (bold) setTypeface(typeface, Typeface.BOLD)
            setLineSpacing(0f, 1.15f)
        }
        content.addView(tv, matchWidth().apply { topMargin = dp(6) })
    }
}
