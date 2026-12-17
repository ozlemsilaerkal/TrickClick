package com.quadcore.trickclick

import android.content.Intent
import android.os.Bundle
import android.text.SpannableString
import android.text.Spanned
import android.text.style.ForegroundColorSpan
import android.view.View
import android.widget.Button
import android.widget.ProgressBar
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.credentials.CredentialManager
import androidx.credentials.CredentialManagerCallback
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import androidx.credentials.GetCredentialResponse
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.GetCredentialException
import androidx.credentials.exceptions.NoCredentialException
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.google.android.libraries.identity.googleid.GoogleIdTokenParsingException
import com.google.firebase.FirebaseNetworkException
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.GoogleAuthProvider
import com.quadcore.trickclick.account.Auth

/**
 * "Google ile giriş yap" ekranı.
 *
 * Akış:
 *  1. Kullanıcı butona dokunur; Android'in Credential Manager'ı Google hesap seçme penceresini açar.
 *     Şifre (gerekirse) sadece Google'ın penceresinde girilir; TrickClick şifreyi hiç görmez.
 *  2. Google, kişinin kim olduğunu söyleyen imzalı bir kimlik belgesi (ID token) döndürür.
 *  3. Belge Firebase Authentication sunucusuna gönderilir; Firebase imzayı, yayıncıyı (Google),
 *     hedef uygulamayı ve süresini doğrular, kullanıcıyı bulur ya da oluşturur.
 *  4. Uygulama bu kullanıcının TrickClick hesabını bulur ya da oluşturur (Accounts) ve ana ekrana geçer.
 */
class SignInActivity : AppCompatActivity() {

    companion object {
        const val EXTRA_MESSAGE = "message"          // Ekranda gösterilecek bilgi (ör. "Çıkış yapıldı.")
        const val EXTRA_SHARED_TEXT = "shared_text"  // Giriş öncesi "Paylaş" ile gelen metin; girişten sonra kontrol edilir
    }

    private lateinit var signInButton: Button
    private lateinit var progress: ProgressBar
    private lateinit var messageText: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // Zaten giriş yapılmışsa doğrudan ana ekrana
        if (Auth.currentAccount(this) != null) {
            openMain(welcome = null)
            return
        }

        setContentView(R.layout.activity_sign_in)
        fitSystemBars()
        findViewById<TextView>(R.id.logo).text = logoText()
        signInButton = findViewById(R.id.googleSignInButton)
        progress = findViewById(R.id.progress)
        messageText = findViewById(R.id.signInMessage)

        signInButton.setOnClickListener { startGoogleSignIn() }

        if (!Auth.isConfigured(this) || Auth.webClientId(this) == null) {
            showMessage(getString(R.string.firebase_missing), error = true)
            signInButton.isEnabled = false
            return
        }
        intent.getStringExtra(EXTRA_MESSAGE)?.let { showMessage(it, error = false) }
    }

    private fun logoText(): SpannableString {
        val s = SpannableString("TrickClick")
        s.setSpan(ForegroundColorSpan(ContextCompat.getColor(this, R.color.pink)), 0, 5, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        s.setSpan(ForegroundColorSpan(ContextCompat.getColor(this, R.color.berry)), 5, 10, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        return s
    }

    private fun showMessage(text: String?, error: Boolean) {
        messageText.text = text.orEmpty()
        messageText.visibility = if (text.isNullOrBlank()) View.GONE else View.VISIBLE
        messageText.setTextColor(ContextCompat.getColor(this, if (error) R.color.dangerous else R.color.muted))
    }

    private fun setBusy(busy: Boolean) {
        progress.visibility = if (busy) View.VISIBLE else View.GONE
        signInButton.isEnabled = !busy
    }

    /** 1-2. adım: Google hesabını seçtir ve kimlik belgesini al. */
    private fun startGoogleSignIn() {
        val webClientId = Auth.webClientId(this) ?: return
        showMessage(null, error = false)
        setBusy(true)

        // "Sign in with Google" butonu için Google'ın önerdiği seçenek: her seferinde hesap seçme penceresi açılır
        val option = GetSignInWithGoogleOption.Builder(webClientId).build()
        val request = GetCredentialRequest.Builder().addCredentialOption(option).build()

        CredentialManager.create(this).getCredentialAsync(
            this, request, null, ContextCompat.getMainExecutor(this),
            object : CredentialManagerCallback<GetCredentialResponse, GetCredentialException> {
                override fun onResult(result: GetCredentialResponse) = handleCredential(result)

                override fun onError(e: GetCredentialException) {
                    setBusy(false)
                    val text = when (e) {
                        is GetCredentialCancellationException -> getString(R.string.sign_in_cancelled)
                        is NoCredentialException -> getString(R.string.sign_in_no_account)
                        else -> getString(R.string.sign_in_failed)
                    }
                    showMessage(text, error = true)
                }
            },
        )
    }

    private fun handleCredential(result: GetCredentialResponse) {
        val credential = result.credential
        if (credential !is CustomCredential ||
            credential.type != GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL
        ) {
            setBusy(false)
            showMessage(getString(R.string.sign_in_failed), error = true)
            return
        }
        val google = try {
            GoogleIdTokenCredential.createFrom(credential.data)
        } catch (e: GoogleIdTokenParsingException) {
            setBusy(false)
            showMessage(getString(R.string.sign_in_failed), error = true)
            return
        }
        // Belge kayda (log) yazılmaz, sadece Firebase'e gönderilir
        firebaseSignIn(google.idToken, google.displayName)
    }

    /** 3-4. adım: Firebase belgeyi doğrular; sonra TrickClick hesabı bulunur ya da oluşturulur. */
    private fun firebaseSignIn(idToken: String, googleName: String?) {
        val firebaseCredential = GoogleAuthProvider.getCredential(idToken, null)
        FirebaseAuth.getInstance().signInWithCredential(firebaseCredential)
            .addOnCompleteListener(this) { task ->
                val user = task.result?.user.takeIf { task.isSuccessful }
                if (user == null) {
                    setBusy(false)
                    showMessage(
                        if (task.exception is FirebaseNetworkException) getString(R.string.sign_in_no_network)
                        else getString(R.string.sign_in_failed),
                        error = true,
                    )
                    return@addOnCompleteListener
                }
                val (account, created) = Auth.linkAccount(this, user, googleName)
                openMain(
                    welcome = if (created) getString(R.string.welcome_new)
                    else getString(R.string.welcome_back, account.signInCount)
                )
            }
    }

    private fun openMain(welcome: String?) {
        val intent = Intent(this, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
        if (welcome != null) intent.putExtra(MainActivity.EXTRA_WELCOME, welcome)
        // Giriş öncesi paylaşılan metin varsa girişten sonra kontrol edilsin
        this.intent.getStringExtra(EXTRA_SHARED_TEXT)?.let {
            intent.setAction(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, it)
        }
        startActivity(intent)
        finish()
    }
}
