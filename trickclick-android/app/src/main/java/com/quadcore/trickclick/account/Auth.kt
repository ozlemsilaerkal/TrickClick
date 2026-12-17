package com.quadcore.trickclick.account

import android.annotation.SuppressLint
import android.app.Activity
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.credentials.ClearCredentialStateRequest
import androidx.credentials.CredentialManager
import androidx.credentials.CredentialManagerCallback
import androidx.credentials.exceptions.ClearCredentialException
import com.google.firebase.FirebaseApp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.GoogleAuthProvider
import com.quadcore.trickclick.SignInActivity

/** Telefonda kayıtlı TrickClick hesapları (SharedPreferences içinde AccountBook). */
object Accounts {
    private const val PREFS = "trickclick_accounts"
    private const val KEY = "accounts"

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    @Synchronized
    fun find(context: Context, uid: String): UserAccount? =
        AccountBook(prefs(context).getString(KEY, null)).find(uid)

    /** İlk girişte hesap oluşturur, sonrakilerde aynı hesabı bulur. İkinci değer: yeni hesap mı? */
    @Synchronized
    fun signIn(context: Context, identity: SignedInIdentity): Pair<UserAccount, Boolean> {
        val book = AccountBook(prefs(context).getString(KEY, null))
        val result = book.signIn(identity, System.currentTimeMillis())
        prefs(context).edit().putString(KEY, book.toJson()).commit()
        return result
    }
}

/**
 * Oturum durumu. Kimlik doğrulamayı biz yapmıyoruz: Google hesabı Credential Manager ile seçilir,
 * Google'ın verdiği imzalı kimlik belgesini (ID token) Firebase Authentication sunucusu doğrular
 * (imza, yayıncı, hedef uygulama, süre). Oturum Firebase tarafından telefonda saklanır.
 */
object Auth {

    /** app/google-services.json eklenmiş ve Firebase başlatılmış mı? */
    fun isConfigured(context: Context): Boolean = FirebaseApp.getApps(context).isNotEmpty()

    /**
     * Firebase konsolundaki "Web client ID". google-services eklentisi bunu derlemede
     * default_web_client_id adıyla ekler; dosya yoksa bu kaynak da yoktur.
     */
    @SuppressLint("DiscouragedApi")
    fun webClientId(context: Context): String? {
        val id = context.resources.getIdentifier("default_web_client_id", "string", context.packageName)
        return if (id == 0) null else context.getString(id).takeIf { it.isNotBlank() }
    }

    private fun firebaseUser(context: Context): FirebaseUser? =
        if (isConfigured(context)) FirebaseAuth.getInstance().currentUser else null

    /** Giriş yapmış kullanıcının TrickClick hesabı; giriş yapılmamışsa null. */
    fun currentAccount(context: Context): UserAccount? {
        val user = firebaseUser(context) ?: return null
        return Accounts.find(context, user.uid)
    }

    /** Firebase girişi başarılı olduktan sonra çağrılır: hesabı bulur ya da oluşturur. */
    fun linkAccount(context: Context, user: FirebaseUser, fallbackName: String?): Pair<UserAccount, Boolean> {
        val googleId = user.providerData.firstOrNull { it.providerId == GoogleAuthProvider.PROVIDER_ID }?.uid.orEmpty()
        val email = user.email.orEmpty()
        val name = user.displayName?.takeIf { it.isNotBlank() }
            ?: fallbackName?.takeIf { it.isNotBlank() }
            ?: email.substringBefore('@')
        return Accounts.signIn(context, SignedInIdentity(user.uid, googleId, name, email))
    }

    /**
     * Çıkış: Firebase oturumunu kapatır, telefonun hatırladığı Google seçimini temizler
     * (bir sonraki girişte hesap seçme ekranı tekrar çıksın, başka biri kendi hesabıyla girebilsin)
     * ve önceki kullanıcıya ait bildirimleri kaldırır.
     */
    fun signOut(activity: Activity) {
        if (isConfigured(activity)) FirebaseAuth.getInstance().signOut()
        NotificationManagerCompat.from(activity).cancelAll()
        CredentialManager.create(activity).clearCredentialStateAsync(
            ClearCredentialStateRequest(),
            null,
            ContextCompat.getMainExecutor(activity),
            object : CredentialManagerCallback<Void?, ClearCredentialException> {
                override fun onResult(result: Void?) {}
                override fun onError(e: ClearCredentialException) {}  // Oturum zaten kapandı; bu sadece seçim hafızası
            },
        )
    }

    /** Giriş ekranını açar ve geri tuşuyla korumalı ekranlara dönülemesin diye önceki ekranları kapatır. */
    fun openSignIn(activity: Activity, message: String? = null, sharedText: String? = null) {
        val intent = Intent(activity, SignInActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
        if (message != null) intent.putExtra(SignInActivity.EXTRA_MESSAGE, message)
        if (sharedText != null) intent.putExtra(SignInActivity.EXTRA_SHARED_TEXT, sharedText)
        activity.startActivity(intent)
        activity.finish()
    }
}

/**
 * Giriş gerektiren ekranlar (ana ekran, ayrıntı ekranı) bunu çağırır.
 * Kullanıcı giriş yapmamışsa giriş ekranına gönderir ve null döner.
 */
fun Activity.requireAccount(): UserAccount? {
    val account = Auth.currentAccount(this)
    if (account == null) Auth.openSignIn(this, "Bu sayfayı görmek için giriş yapın.")
    return account
}
