package com.quadcore.trickclick

import android.view.View
import android.view.ViewGroup
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat

/**
 * Yeni Android sürümleri (15+) uygulamayı ekranın tamamına çizer: üstteki saat çubuğunun ve alttaki
 * gezinme çubuğunun altına da. Bu fonksiyon içeriği bu çubukların arasına yerleştirir ve açık renkli
 * arka planımızda saat/simgeler görünsün diye çubuk simgelerini koyu yapar.
 * setContentView'dan sonra çağrılmalı.
 */
fun AppCompatActivity.fitSystemBars() {
    val root = (findViewById<ViewGroup>(android.R.id.content)).getChildAt(0) ?: return
    WindowCompat.getInsetsController(window, window.decorView).apply {
        isAppearanceLightStatusBars = true
        isAppearanceLightNavigationBars = true
    }
    val left = root.paddingLeft
    val top = root.paddingTop
    val right = root.paddingRight
    val bottom = root.paddingBottom
    if (root is ViewGroup) root.clipToPadding = false  // Kaydırırken içerik çubukların altından akabilsin
    ViewCompat.setOnApplyWindowInsetsListener(root) { v: View, insets: WindowInsetsCompat ->
        // Klavye açıldığında alttaki boşluk klavye kadar olsun (yazı kutusu klavyenin altında kalmasın)
        val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout())
        val ime = insets.getInsets(WindowInsetsCompat.Type.ime())
        v.setPadding(left + bars.left, top + bars.top, right + bars.right, bottom + maxOf(bars.bottom, ime.bottom))
        insets
    }
}
