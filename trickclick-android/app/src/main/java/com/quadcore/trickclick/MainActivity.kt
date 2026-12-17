package com.quadcore.trickclick

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.provider.Telephony
import android.text.SpannableString
import android.text.Spanned
import android.text.style.ForegroundColorSpan
import android.view.View
import android.widget.Button
import android.widget.EditText
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import kotlin.concurrent.thread

class MainActivity : AppCompatActivity() {

    private lateinit var serverInput: EditText
    private lateinit var serverStatus: TextView
    private lateinit var manualInput: EditText
    private lateinit var progress: ProgressBar
    private lateinit var emptyText: TextView
    private lateinit var adapter: MessageAdapter

    /** SMS ve bildirim izinlerini kullanıcıdan istemek için */
    private val permissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { granted ->
            if (granted[Manifest.permission.RECEIVE_SMS] != true) {
                Toast.makeText(this, "SMS izni verilmezse gelen mesajlar otomatik kontrol edilemez.", Toast.LENGTH_LONG).show()
            }
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        Notifier.createChannel(this)

        findViewById<TextView>(R.id.logo).text = logoText()
        serverInput = findViewById(R.id.serverInput)
        serverStatus = findViewById(R.id.serverStatus)
        manualInput = findViewById(R.id.manualInput)
        progress = findViewById(R.id.progress)
        emptyText = findViewById(R.id.emptyText)

        serverInput.setText(Store.serverUrl(this))
        findViewById<Button>(R.id.saveServerButton).setOnClickListener {
            Store.setServerUrl(this, serverInput.text.toString())
            Toast.makeText(this, "Sunucu adresi kaydedildi", Toast.LENGTH_SHORT).show()
        }
        findViewById<Button>(R.id.testButton).setOnClickListener { testConnection() }
        findViewById<Button>(R.id.checkButton).setOnClickListener { checkManual("manual") }
        findViewById<Button>(R.id.scanButton).setOnClickListener { scanInbox() }
        findViewById<Button>(R.id.clearButton).setOnClickListener {
            Store.clear(this)
            refreshList()
        }

        adapter = MessageAdapter { openDetail(it.id) }
        findViewById<RecyclerView>(R.id.list).apply {
            layoutManager = LinearLayoutManager(this@MainActivity)
            adapter = this@MainActivity.adapter
        }

        askPermissions()
        handleShare(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleShare(intent)
    }

    override fun onResume() {
        super.onResume()
        refreshList()  // Arka planda SMS geldiyse liste güncellensin
    }

    /** "Trick" pembe, "Click" bordo */
    private fun logoText(): SpannableString {
        val s = SpannableString("TrickClick")
        s.setSpan(ForegroundColorSpan(ContextCompat.getColor(this, R.color.pink)), 0, 5, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        s.setSpan(ForegroundColorSpan(ContextCompat.getColor(this, R.color.berry)), 5, 10, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        return s
    }

    private fun askPermissions() {
        val wanted = mutableListOf(Manifest.permission.RECEIVE_SMS, Manifest.permission.READ_SMS)
        if (Build.VERSION.SDK_INT >= 33) wanted.add(Manifest.permission.POST_NOTIFICATIONS)
        val missing = wanted.filter {
            ContextCompat.checkSelfPermission(this, it) != PackageManager.PERMISSION_GRANTED
        }
        if (missing.isNotEmpty()) permissionLauncher.launch(missing.toTypedArray())
    }

    /** Başka bir uygulamadan (ör. e-posta) "Paylaş > TrickClick" ile gelen metni kontrol eder. */
    private fun handleShare(intent: Intent?) {
        if (intent == null || intent.action != Intent.ACTION_SEND) return
        val shared = intent.getStringExtra(Intent.EXTRA_TEXT)?.trim().orEmpty()
        if (shared.isEmpty()) return
        manualInput.setText(shared)
        intent.action = null  // Ekran dönünce tekrar kontrol etmesin
        checkManual("share")
    }

    private fun setBusy(busy: Boolean) {
        progress.visibility = if (busy) View.VISIBLE else View.GONE
    }

    private fun testConnection() {
        Store.setServerUrl(this, serverInput.text.toString())
        serverStatus.text = "Bağlanılıyor…"
        val url = Store.serverUrl(this)
        thread {
            val text = try {
                val json = TrickClickApi.health(url)
                val vt = if (json.optBoolean("virustotal")) "açık" else "kapalı"
                "✅ Sunucu çalışıyor. VirusTotal: $vt"
            } catch (e: Exception) {
                "❌ ${TrickClickApi.friendlyError(e)}"
            }
            runOnUiThread { serverStatus.text = text }
        }
    }

    private fun checkManual(source: String) {
        val text = manualInput.text.toString().trim()
        if (text.isEmpty()) {
            Toast.makeText(this, "Önce bir mesaj yapıştırın", Toast.LENGTH_SHORT).show()
            return
        }
        setBusy(true)
        thread {
            val checked = Checker.check(applicationContext, "", text, source)
            runOnUiThread {
                setBusy(false)
                manualInput.setText("")
                refreshList()
                openDetail(checked.id)
            }
        }
    }

    /** Gelen kutusundaki son 20 SMS'i kontrol eder (daha önce kontrol edilenleri atlar). */
    private fun scanInbox() {
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.READ_SMS) != PackageManager.PERMISSION_GRANTED) {
            askPermissions()
            return
        }
        setBusy(true)
        thread {
            val messages = mutableListOf<Pair<String, String>>()
            contentResolver.query(
                Telephony.Sms.Inbox.CONTENT_URI,
                arrayOf(Telephony.Sms.ADDRESS, Telephony.Sms.BODY),
                null, null,
                Telephony.Sms.DEFAULT_SORT_ORDER  // en yeni en üstte
            )?.use { cursor ->
                val addr = cursor.getColumnIndexOrThrow(Telephony.Sms.ADDRESS)
                val body = cursor.getColumnIndexOrThrow(Telephony.Sms.BODY)
                while (cursor.moveToNext() && messages.size < 20) {
                    messages.add((cursor.getString(addr) ?: "Bilinmeyen") to (cursor.getString(body) ?: ""))
                }
            }
            var checkedCount = 0
            var risky = 0
            for ((sender, text) in messages.reversed()) {  // eskiden yeniye, böylece en yeni listede en üstte kalır
                if (text.isBlank() || Store.findByText(applicationContext, sender, text) != null) continue
                val checked = Checker.check(applicationContext, sender, text, "sms")
                checkedCount++
                if (checked.level == "dangerous" || checked.level == "suspicious") risky++
            }
            runOnUiThread {
                setBusy(false)
                refreshList()
                val msg = if (messages.isEmpty()) "Gelen kutusunda SMS bulunamadı"
                else "$checkedCount yeni mesaj kontrol edildi, $risky tanesi şüpheli/tehlikeli"
                Toast.makeText(this, msg, Toast.LENGTH_LONG).show()
            }
        }
    }

    private fun refreshList() {
        val list = Store.all(this)
        adapter.submit(list)
        emptyText.visibility = if (list.isEmpty()) View.VISIBLE else View.GONE
    }

    private fun openDetail(id: Long) {
        startActivity(Intent(this, DetailActivity::class.java).putExtra(DetailActivity.EXTRA_ID, id))
    }
}
