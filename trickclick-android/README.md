# TrickClick Android 📱

**Think before you click.**

TrickClick, telefona gelen SMS'lerdeki dolandırıcılık işaretlerini (aciliyet, korkutma, merak, ödül,
kurum taklidi, sahte linkler) bulan ve kullanıcıya **neden** tehlikeli olduğunu adım adım açıklayan
bir Android uygulamasıdır. **Analiz tamamen telefonda yapılır**; bilgisayarda sunucu çalıştırmaya gerek yoktur.

SE 2001 Software Engineering Concepts dersi için **QuadCore** takımı tarafından geliştirilmiştir.
Takım: Sıla Erkal, Ayşegül Çayır, Zeynep Çil, Sagynysh Zharylkassyn

> iPhone'da çalışmaz: Apple, uygulamaların SMS okumasına izin vermiyor.

## Özellikler

| Özellik | Nasıl |
|---|---|
| Gelen SMS'i otomatik kontrol | `SmsReceiver` yeni SMS'i yakalar, telefonda analiz eder, kaydeder |
| Uyarı bildirimi | Şüpheli/tehlikeli sonuçta bildirim; güvenli mesajda sessiz |
| Neden açıklaması | Detay ekranı: puan, nedenler, linklerin gerçek adresi, VirusTotal, korunma önerileri |
| Gelen kutusunu tara | Son 20 SMS'i kontrol eder (daha önce kontrol edilenleri atlar) |
| Elle kontrol | Mesajı kutuya yapıştır → Kontrol et |
| Paylaş ile kontrol | Gmail, WhatsApp gibi bir uygulamada metni seçip **Paylaş > TrickClick** |
| Yanlış sonuç bildir | Paylaş menüsüyle (e-posta, WhatsApp...) ekibe gönderilir |

Uygulama mesajı silmez, engellemez ve linke tıklamaz; sadece uyarır.

## Nasıl çalışır?

```
SMS metni
   ├─► 1. Taktik analizi   Türkçe metin tehdit sözlüğüyle (Hash Map) karşılaştırılır;
   │                       bozulmuş yazımlar (ş1fre, aciiil, b l o k e) düzeltilir;
   │                       IBAN / TL tutarı / telefon kalıpları regex ile aranır
   ├─► 2. Link ayıklama    Regex ile linkler bulunur
   ├─► 3. Kısa link çözme  bit.ly gibi linklerin gerçek adresi bulunur
   │                       (yerel ağ adresleri güvenlik için açılmaz)
   ├─► 4. Link işaretleri  Kurum taklidi, şüpheli uzantı, IP adresi, punycode...
   ├─► 5. VirusTotal       90+ güvenlik motorunun sonucu alınır
   └─► 6. Rapor            Risk puanı (0-100) + adım adım açıklama
```

| Risk puanı | Sonuç |
|---|---|
| 0–24 | ✅ Güvenli görünüyor |
| 25–59 | ⚠️ Şüpheli |
| 60–100 | 🚨 Tehlikeli |

## Kurulum ve çalıştırma (Android Studio + sanal telefon)

1. **Android Studio**'yu açın > **Open** > bu klasörü (`trickclick-android`) seçin.
   Sağ altta "Gradle sync" bitene kadar bekleyin (ilk seferde birkaç dakika indirme yapar).
2. *(İsteğe bağlı ama önerilir)* VirusTotal anahtarını ekleyin: `trickclick-android/local.properties`
   dosyasının sonuna şu satırı yazın (dosyayı Android Studio kendisi oluşturur):
   ```
   virustotal.apiKey=ANAHTARINIZ
   ```
   Anahtar: virustotal.com → ücretsiz hesap → sağ üstte profil → **API Key**.
   Bu dosya GitHub'a yüklenmez. Anahtar yoksa uygulama yine çalışır, sadece VirusTotal adımı atlanır.
3. Üstteki cihaz listesinden sanal telefonu seçin (yoksa **Device Manager** > **Create Virtual Device**
   > *Medium Phone* > en yeni sistem imajı > Finish).
4. Yeşil ▶ **Run** düğmesine basın. Sanal telefon açılır ve uygulama yüklenir.
5. Uygulama SMS ve bildirim izni ister → **İzin ver**.
   Ana ekranda "Analiz telefonda yapılır · VirusTotal açık" yazmalı.

## Sanal telefona SMS göndermek (demo)

1. Sanal telefonun yanındaki **⋯** (Extended controls) > **Phone**.
2. *From*: herhangi bir numara (ör. `5551234567`), *Message*: test mesajı.
3. **Send message** → birkaç saniye içinde TrickClick bildirimi gelir. Bildirime dokunun → nedenler.

Test mesajları:
```
Av. Mert K.: Aracınıza ait 1.250,00 TL ödenmemiş HGS geçiş ücreti borcunuz bulunmaktadır. 24 saat içinde ödeme yapılmaması halinde hakkınızda icra takibi başlatılacaktır. Ödeme için hemen tıklayın: ptt-hgs-borc-odeme.xyz/sorgula
```
```
PTT: Gönderiniz şubemize ulaşmıştır. Takip için ptt.gov.tr adresini ziyaret edebilirsiniz.
```
İlki **Tehlikeli (100)** bildirimi verir; ikincisi **Güvenli (0)** olduğu için bildirim vermez, listede görünür.

## Testler

Android Studio'da `app/src/test` klasörüne sağ tıklayıp **Run 'Tests in ...'**, ya da terminalde:
```
gradlew testDebugUnitTest
```
Testler internete çıkmaz (sahte bağlantılar kullanır). `ParityTest`, 38 örnek mesajda bu uygulamanın
analiz motorunun projenin ilk (Python) sürümüyle aynı puanı, seviyeyi ve açıklamaları verdiğini kontrol eder.

## Sorun giderme

| Sorun | Çözüm |
|---|---|
| Gradle sync hatası | File > Sync Project with Gradle Files; Android Studio'yu güncelleyin |
| "VirusTotal kapalı" yazıyor | `local.properties`'e `virustotal.apiKey=...` ekleyip uygulamayı yeniden çalıştırın |
| SMS gelince bildirim yok | Uygulamayı en az bir kez açın; SMS ve bildirim izinlerini kontrol edin. Uygulama Ayarlar'dan "Zorla durdur" yapıldıysa Android, uygulama tekrar açılana kadar SMS iletmez |
| Derleme çıktıları nerede? | Proje OneDrive içindeyse çıktılar `%LOCALAPPDATA%\TrickClickBuild` klasörüne yazılır (OneDrive dosyaları kilitleyip derlemeyi bozduğu için) |

## Kod yapısı

```
app/src/main/
├── assets/threat_dictionary.json   # Tehdit sözlüğü: kelimeler, kalıplar, resmi kurum adresleri
└── java/com/quadcore/trickclick/
    ├── engine/                     # Analiz motoru (Android'den bağımsız, birim testli)
    │   ├── TextUtils.kt            # Türkçe harf düzeltme, bozuk yazımları düzeltme
    │   ├── UrlExtractor.kt         # Regex ile link bulma
    │   ├── ThreatDictionary.kt     # Sözlüğü JSON'dan okuma
    │   ├── ThreatAnalyzer.kt       # Taktik tespiti (Hash Map ile sözlük eşleştirme)
    │   ├── UrlResolver.kt          # Kısa linkleri açma (yerel ağ korumalı)
    │   ├── VirusTotalClient.kt     # VirusTotal API bağlantısı
    │   ├── Analyzer.kt             # Hepsini birleştiren ana fonksiyon + risk puanı
    │   └── Tips.kt                 # Korunma önerileri
    ├── Engine.kt                   # Motoru uygulamaya bağlar (sözlük, VirusTotal anahtarı)
    ├── MainActivity.kt             # Ana ekran: elle kontrol, gelen kutusu tarama, liste
    ├── DetailActivity.kt           # Sonuç ekranı: puan, nedenler, linkler, öneriler
    ├── SmsReceiver.kt              # Yeni SMS gelince Android'in çalıştırdığı sınıf
    ├── Checker.kt                  # Mesajı analiz edip kaydeden ortak fonksiyon
    ├── Notifier.kt                 # Uyarı bildirimi
    ├── Store.kt                    # Son 100 mesaj (SharedPreferences)
    ├── MessageAdapter.kt           # Ana ekrandaki liste
    ├── LevelStyle.kt               # Seviyeye göre renk/emoji
    ├── SystemBars.kt               # İçeriği saat/gezinme çubuklarının arasına yerleştirir
    └── Models.kt                   # CheckedMessage veri sınıfı
```

Akış: **SMS gelir → SmsReceiver → Checker → Engine → Analyzer → Store → Notifier**

## Özelleştirme

| Değiştirmek istediğiniz | Dosya | Nerede |
|---|---|---|
| Sözlük kelimeleri, kalıplar, resmi adresler | `assets/threat_dictionary.json` | `tactics`, `official_domains` |
| Yanlış alarm veren kelimeler ("paragraf"...) | `assets/threat_dictionary.json` | `exceptions` |
| Risk eşikleri (25 / 60) | `engine/Analyzer.kt` | `level()` |
| Link işaretlerinin puanları | `engine/Analyzer.kt` | `checkUrlFlags()` |
| Kombinasyon kuralı puanı | `engine/Analyzer.kt` | `COMBO_POINTS` |
| İnternetten kontrol edilen en fazla link | `engine/Analyzer.kt` | `MAX_ONLINE_URLS` |
| Ekrandaki yazılar | `res/values/strings.xml`, `DetailActivity.kt` | |
| Renkler | `res/values/colors.xml` | |

Sözlüğü değiştirdikten sonra `gradlew testDebugUnitTest` çalıştırın. Puanlar bilerek değiştiyse
karşılaştırma verisini yeniden üretin (bkz. `web-surumu/parity_uret.py`).

## Bilinen sınırlamalar

- iPhone desteklenmez (Apple SMS okumaya izin vermiyor).
- Play Store, SMS izni olan uygulamaları kısıtlar; ders projesi olarak APK ile kurulur.
- VirusTotal anahtarı APK'nın içine gömülür; uygulama herkese dağıtılacaksa anahtar bir sunucuda tutulmalıdır.
- Ücretsiz VirusTotal anahtarının istek sınırı vardır; ilk kez görülen linklerin sonucu birkaç dakika sürebilir.
- JavaScript ile yönlendirme yapan bazı kısa linkler çözülemeyebilir (sadece HTTP yönlendirmeleri takip edilir).
- Gelen SMS işlenirken linkleri kontrol etmeye en fazla 15 sn ayrılır; mesajda en fazla 3 link internetten kontrol edilir.
