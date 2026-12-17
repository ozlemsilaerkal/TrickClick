"""Korunma önerileri. Web sitesi (app.py) ve mobil uygulamanın sunucusu (api.py) aynı listeyi kullanır."""

# ---------------------------------------------------------------- Korunma önerileri
# Bilgilendirme amaçlı öneriler. Kaynaklar: Emniyet Siber Suçlarla Mücadele Daire
# Başkanlığı (SİBERAY) bilgilendirme afişi; Emin Net "Bu SMS Gerçek mi?" testi
# (eminnet.com.tr); Av. Fatih Uzuntok, dolandırıcılık mesajları rehberi.
TIPS_BEFORE = [
    "Mesajdaki linke tıklamayın. Kurumun kendi uygulamasını açın ya da adresini kendiniz yazın.",
    "Doğrulama kodu, şifre ve kart bilgilerinizi kimseyle paylaşmayın.",
    "Mesaj tanıdık bir numaradan gelse bile gönderen kişiyle başka bir yoldan (arama, yüz yüze) teyit edin.",
    "Şüpheli mesajı silin ve gönderen numarayı engelleyin.",
]
TIPS_AFTER = [
    "Kart bilgisi girdiyseniz hemen bankanızı arayıp kartı kapattırın.",
    "Şifre girdiyseniz aynı şifreyi kullandığınız tüm hesaplarda değiştirin.",
    "Bir program kurduysanız cihazı internetten ayırıp programı kaldırın.",
    "Mesajın ekran görüntüsünü saklayın; Cumhuriyet Başsavcılığı'na, kolluğa ve USOM'a bildirin.",
]
TIPS_SOURCE = ("Kaynaklar: Emniyet Siber Suçlarla Mücadele Daire Başkanlığı (SİBERAY); "
               "Emin Net, “Bu SMS Gerçek mi?” testi; Av. Fatih Uzuntok, dolandırıcılık mesajları rehberi.")
