package com.quadcore.trickclick.account

import com.quadcore.trickclick.Store
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Hesap bağlama kuralları (ödevdeki R4, T1, T2, T5). */
class AccountBookTest {

    private val defne = SignedInIdentity("uidDefne123", "google-111", "Defne Yılmaz", "defne@example.com")
    private val ali = SignedInIdentity("uidAli456", "google-222", "Ali Kaya", "ali@example.com")

    @Test
    fun firstSignInCreatesAccount() {  // T1
        val book = AccountBook()
        val (account, created) = book.signIn(defne, now = 1_000)
        assertTrue(created)
        assertEquals("uidDefne123", account.uid)
        assertEquals("google-111", account.googleId)
        assertEquals("Defne Yılmaz", account.name)
        assertEquals(1_000, account.createdAt)
        assertEquals(1, account.signInCount)
        assertEquals(1, book.size)
    }

    @Test
    fun returningUserFindsSameAccountAfterSaveAndLoad() {  // T2: kayıt telefona yazılıp tekrar okunduğunda da
        val book = AccountBook()
        book.signIn(defne, now = 1_000)
        val reloaded = AccountBook(book.toJson())
        val (account, created) = reloaded.signIn(defne, now = 5_000)
        assertFalse(created)
        assertEquals(1_000, account.createdAt)      // hesap ilk girişteki hesap
        assertEquals(5_000, account.lastSignInAt)
        assertEquals(2, account.signInCount)
        assertEquals(1, reloaded.size)
    }

    @Test
    fun twoUsersGetSeparateAccounts() {  // T5
        val book = AccountBook()
        assertTrue(book.signIn(defne, 1).second)
        assertTrue(book.signIn(ali, 2).second)
        assertEquals(2, book.size)
        assertEquals("Defne Yılmaz", book.find(defne.uid)?.name)
        assertEquals("Ali Kaya", book.find(ali.uid)?.name)
    }

    @Test
    fun accountsAreMatchedByIdNotByName() {  // R4: kimlik ile eşleştir, isimle değil
        val book = AccountBook()
        book.signIn(defne, 1)
        // Aynı isimde başka bir Google hesabı: yeni hesap almalı
        val namesake = SignedInIdentity("uidOther789", "google-333", "Defne Yılmaz", "baska@example.com")
        assertTrue(book.signIn(namesake, 2).second)
        // Defne Google'da adını değiştirse de aynı hesaba girmeli
        val renamed = defne.copy(name = "Defne Y.")
        val (account, created) = book.signIn(renamed, 3)
        assertFalse(created)
        assertEquals("Defne Y.", account.name)
        assertEquals(2, book.size)
    }

    @Test
    fun blankProfileFieldsDoNotEraseStoredOnes() {
        val book = AccountBook()
        book.signIn(defne, 1)
        val (account, _) = book.signIn(defne.copy(name = "", email = ""), 2)
        assertEquals("Defne Yılmaz", account.name)
        assertEquals("defne@example.com", account.email)
    }

    @Test
    fun unknownUserIsNotFoundAndBrokenDataStartsEmpty() {
        assertNull(AccountBook().find("yok"))
        assertEquals(0, AccountBook("bozuk{json").size)
    }

    @Test(expected = IllegalArgumentException::class)
    fun blankUidIsRejected() {
        AccountBook().signIn(defne.copy(uid = " "), 1)
    }

    @Test
    fun eachUserHasOwnMessageFile() {  // R5/T5: her kullanıcının mesajları ayrı dosyada
        assertNotEquals(Store.fileFor(defne.uid), Store.fileFor(ali.uid))
        assertEquals("messages_uidDefne123", Store.fileFor(defne.uid))
        assertEquals("messages_a_b_c", Store.fileFor("a/b.c"))  // dosya adına uygun olmayan karakterler temizlenir
    }
}
