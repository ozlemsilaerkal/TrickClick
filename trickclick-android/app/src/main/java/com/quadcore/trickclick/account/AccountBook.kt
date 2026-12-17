package com.quadcore.trickclick.account

import org.json.JSONObject

/** Google ile giriş yapan kişinin, Firebase'in doğrulayıp bize verdiği bilgileri. */
data class SignedInIdentity(
    val uid: String,       // Firebase kullanıcı kimliği: Google hesabına bağlı, değişmez ve benzersiz
    val googleId: String,  // Google'ın bu hesap için verdiği benzersiz kimlik ("sub")
    val name: String,
    val email: String,
)

/** TrickClick içindeki kullanıcı hesabı. */
data class UserAccount(
    val uid: String,
    val googleId: String,
    val name: String,
    val email: String,
    val createdAt: Long,
    val lastSignInAt: Long,
    val signInCount: Int,
) {
    fun toJson(): JSONObject = JSONObject()
        .put("uid", uid)
        .put("googleId", googleId)
        .put("name", name)
        .put("email", email)
        .put("createdAt", createdAt)
        .put("lastSignInAt", lastSignInAt)
        .put("signInCount", signInCount)

    companion object {
        fun fromJson(o: JSONObject) = UserAccount(
            uid = o.getString("uid"),
            googleId = o.optString("googleId", ""),
            name = o.optString("name", ""),
            email = o.optString("email", ""),
            createdAt = o.optLong("createdAt", 0L),
            lastSignInAt = o.optLong("lastSignInAt", 0L),
            signInCount = o.optInt("signInCount", 0),
        )
    }
}

/**
 * Hesap bağlama (account linking): giriş yapan kişiyi TrickClick hesabıyla eşleştirir.
 *
 * - Hesaplar Firebase kullanıcı kimliğine (uid) göre tutulur; isim veya e-postaya göre DEĞİL.
 *   Aynı isimli iki kişi iki ayrı hesap alır; Google'da adını değiştiren kişi yine aynı hesaba girer.
 * - İlk girişte yeni hesap oluşturulur, sonraki girişlerde aynı hesap bulunur (isim/e-posta güncellenir).
 *
 * Android'den bağımsız yazıldı ki bilgisayarda birim testiyle denenebilsin; telefonda kaydetme işini Accounts yapar.
 */
class AccountBook(json: String? = null) {

    private val accounts: JSONObject = try {
        if (json.isNullOrBlank()) JSONObject() else JSONObject(json)
    } catch (e: Exception) {
        JSONObject()
    }

    fun find(uid: String): UserAccount? = accounts.optJSONObject(uid)?.let { UserAccount.fromJson(it) }

    val size: Int get() = accounts.length()

    /**
     * Girişi kaydeder. Dönen çiftin ikinci değeri, bu girişte yeni hesap oluşturulduysa true.
     */
    fun signIn(identity: SignedInIdentity, now: Long): Pair<UserAccount, Boolean> {
        require(identity.uid.isNotBlank()) { "Kullanıcı kimliği boş olamaz" }
        val existing = find(identity.uid)
        val account = if (existing == null) {
            UserAccount(
                uid = identity.uid,
                googleId = identity.googleId,
                name = identity.name,
                email = identity.email,
                createdAt = now,
                lastSignInAt = now,
                signInCount = 1,
            )
        } else {
            existing.copy(
                googleId = identity.googleId.ifBlank { existing.googleId },
                name = identity.name.ifBlank { existing.name },
                email = identity.email.ifBlank { existing.email },
                lastSignInAt = now,
                signInCount = existing.signInCount + 1,
            )
        }
        accounts.put(account.uid, account.toJson())
        return account to (existing == null)
    }

    fun toJson(): String = accounts.toString()
}
