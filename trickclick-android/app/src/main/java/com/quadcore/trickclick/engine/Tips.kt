package com.quadcore.trickclick.engine

/**
 * Korunma önerileri (bilgilendirme amaçlı).
 * Kaynaklar: Emniyet Siber Suçlarla Mücadele Daire Başkanlığı (SİBERAY) bilgilendirme afişi;
 * Emin Net "Bu SMS Gerçek mi?" testi (eminnet.com.tr); Av. Fatih Uzuntok, dolandırıcılık mesajları rehberi.
 */
object Tips {
    val BEFORE = listOf(
        "Mesajdaki linke tıklamayın. Kurumun kendi uygulamasını açın ya da adresini kendiniz yazın.",
        "Doğrulama kodu, şifre ve kart bilgilerinizi kimseyle paylaşmayın.",
        "Mesaj tanıdık bir numaradan gelse bile gönderen kişiyle başka bir yoldan (arama, yüz yüze) teyit edin.",
        "Şüpheli mesajı silin ve gönderen numarayı engelleyin.",
    )
    val AFTER = listOf(
        "Kart bilgisi girdiyseniz hemen bankanızı arayıp kartı kapattırın.",
        "Şifre girdiyseniz aynı şifreyi kullandığınız tüm hesaplarda değiştirin.",
        "Bir program kurduysanız cihazı internetten ayırıp programı kaldırın.",
        "Mesajın ekran görüntüsünü saklayın; Cumhuriyet Başsavcılığı'na, kolluğa ve USOM'a bildirin.",
    )
    const val SOURCE = "Kaynaklar: Emniyet Siber Suçlarla Mücadele Daire Başkanlığı (SİBERAY); " +
        "Emin Net, “Bu SMS Gerçek mi?” testi; Av. Fatih Uzuntok, dolandırıcılık mesajları rehberi."
}
