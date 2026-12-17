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
| Google ile giriş | Firebase Authentication + Credential Manager; her kullanıcının mesajları ayrı tutulur |
| Gelen SMS'i otomatik kontrol | `SmsReceiver` yeni SMS'i yakalar, telefonda analiz eder, kaydeder |
| Uyarı bildirimi | Şüpheli/tehlikeli sonuçta bildirim; güvenli mesajda sessiz |
| Neden açıklaması | Detay ekranı: puan, nedenler, linklerin gerçek adresi, VirusTotal, korunma önerileri |
| Gelen kutusunu tara | Son 20 SMS'i kontrol eder (daha önce kontrol edilenleri atlar) |
| Elle kontrol | Mesajı kutuya yapıştır → Kontrol et |
| Paylaş ile kontrol | Gmail, WhatsApp gibi bir uygulamada metni seçip **Paylaş > TrickClick** |
| Yanlış sonuç bildir | Paylaş menüsüyle (e-posta, WhatsApp...) ekibe gönderilir |

Uygulama mesajı silmez, engellemez ve linke tıklamaz; sadece uyarır.
Uygulamayı kullanmak için Google hesabıyla giriş yapılır; kimse giriş yapmamışsa gelen SMS'ler kontrol edilmez.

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

## Google ile giriş nasıl çalışır?

```
Kullanıcı        TrickClick (telefon)          Google               Firebase Authentication
   │ "Google ile giriş yap"                       │                         │
   ├──────────────►│ Credential Manager ─────────►│ hesap seçimi / şifre    │
   │               │                              │ (sadece Google'ın       │
   │               │◄──── imzalı ID token ────────┤  penceresinde)          │
   │               ├──── ID token ───────────────────────────────────────►│ imza, yayıncı, hedef
   │               │◄──── Firebase kullanıcısı (uid) ─────────────────────┤ uygulama, süre kontrolü;
   │               │                                                       │ kullanıcıyı bul/oluştur
   │               │ Accounts: uid ile TrickClick hesabını bul / ilk girişte oluştur
   │◄──────────────┤ "Merhaba, Ad" + sadece bu kullanıcının mesajları
```

- **Şifre** sadece Google'ın penceresine yazılır; uygulama şifreyi hiç görmez. Google'dan yalnızca ad ve e-posta alınır.
- **Token doğrulama** Firebase sunucusunda yapılır; token kayda (log) yazılmaz.
- **Hesap bağlama:** hesaplar Firebase kullanıcı kimliğine (uid, Google hesabına bağlı ve benzersiz) göre tutulur, isme göre değil.
  İlk girişte hesap oluşturulur ("Yeni TrickClick hesabınız oluşturuldu"), sonraki girişlerde aynı hesap bulunur
  ("Tekrar hoş geldiniz! Bu, hesabınıza N. girişiniz").
- **Kullanıcıya özel veri:** her kullanıcının kontrol ettiği mesajlar ayrı bir dosyada (`messages_<uid>`) tutulur.
- **Çıkış:** Firebase oturumu kapanır, Google hesap seçimi unutulur (sonraki girişte hesap seçme ekranı tekrar çıkar),
  bildirimler silinir. Çıkıştan sonra ana ekran, ayrıntı ekranı ve "Paylaş" giriş ekranına yönlendirir.

## Firebase kurulumu (bir kez, yaklaşık 10 dakika)

Google ile girişin çalışması için takımın bir Firebase projesi olmalı. `app/google-services.json` dosyası
olmadan uygulama derlenir ama giriş ekranında "Google ile giriş henüz ayarlanmadı" yazar.

1. <https://console.firebase.google.com> → **Proje oluştur** (ör. `TrickClick`). Google Analytics gerekmez.
2. Sol menü **Build > Authentication** → **Get started** → **Sign-in method** → **Google** → **Enable**,
   destek e-postasını seçin → **Save**.
3. Sol üstte ⚙️ **Project settings** → **General** → *Your apps* bölümünde **Android** simgesi:
   - *Android package name*: `com.quadcore.trickclick`
   - *Debug signing certificate SHA-1*: uygulamayı derleyen bilgisayarın SHA-1 parmak izi. Bulmak için
     terminalde `gradlew signingReport` (Variant: debug satırındaki **SHA1**) ya da Android Studio'da
     sağdaki **Gradle** paneli > *app > Tasks > android > signingReport*.
   - **Register app**.
4. **google-services.json** dosyasını indirip `trickclick-android/app/` klasörüne koyun
   (`build.gradle.kts` dosyasının yanına). Dosyayı 2. adımdan **sonra** indirin; Google girişi açılmadan
   indirilen dosyada gerekli bilgi olmaz.
5. Android Studio'da **Sync Project with Gradle Files** → ▶ **Run**.

Notlar:
- `google-services.json` GitHub'a yüklenmez (`.gitignore`'da). Gizli şifre içermez ama projeye özeldir;
  takım arkadaşlarına doğrudan gönderin.
- Her bilgisayarın SHA-1'i farklıdır. Uygulamayı başka bir bilgisayarda derleyen takım arkadaşı, kendi SHA-1'ini
  *Project settings > Your apps > Add fingerprint* ile eklemeli; yoksa girişte "Giriş yapılamadı" görür.
- Sanal telefonda giriş için Google Play'li bir sistem imajı gerekir (Device Manager'da Play Store simgesi olanlar).
  İlk girişte Google hesabı ekleme ekranı açılır.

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
5. **Google ile giriş yap** (önce yukarıdaki Firebase kurulumu yapılmalı).
6. Uygulama SMS ve bildirim izni ister → **İzin ver**.
   Ana ekranda "Analiz telefonda yapılır · VirusTotal açık" yazmalı.

### Gerçek telefon veya tablette çalıştırma

1. Cihazda **Ayarlar > Telefon hakkında > Yapım numarası**'na 7 kez dokunun (Geliştirici seçenekleri açılır).
2. **Ayarlar > Sistem > Geliştirici seçenekleri > USB hata ayıklama**'yı açın.
3. Cihazı USB ile bilgisayara bağlayın, cihazda çıkan "USB hata ayıklamaya izin ver" sorusuna **İzin ver** deyin.
4. Android Studio'nun cihaz listesinde cihaz görünür → seçip ▶ **Run**.

Tabletlerin çoğunda SIM kart olmadığı için SMS gelmez; elle kontrol, Paylaş ile kontrol ve giriş/çıkış çalışır.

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
Testler internete çıkmaz (sahte bağlantılar kullanır). `AccountBookTest`, hesap bağlama kurallarını
(ilk girişte yeni hesap, sonraki girişte aynı hesap, iki kullanıcıya iki ayrı hesap, isimle değil kimlikle eşleştirme)
kontrol eder. `ParityTest`, 38 örnek mesajda bu uygulamanın
analiz motorunun projenin ilk (Python) sürümüyle aynı puanı, seviyeyi ve açıklamaları verdiğini kontrol eder.

### Ödevdeki giriş testleri (T1–T5) elle nasıl yapılır?

| Test | Adımlar | Beklenen |
|---|---|---|
| T1 İlk giriş | Uygulamayı açın → Google ile giriş yap → hesap seçin | "Yeni TrickClick hesabınız oluşturuldu", üstte "Merhaba, Ad" |
| T2 Tekrar giriş | Bir mesaj kontrol edin → Çıkış yap → aynı hesapla giriş | "Tekrar hoş geldiniz! … 2. girişiniz", eski mesaj listede |
| T3 İptal | Google ile giriş yap → hesap seçme ekranında geri tuşu | Giriş ekranında "Giriş iptal edildi…" yazısı, uygulama kapanmaz |
| T4 Çıkış | Çıkış yap → geri tuşu / uygulamayı tekrar açma / Paylaş ile metin gönderme | Hep giriş ekranı açılır |
| T5 İki kullanıcı | A ile giriş, mesaj kontrol et, çıkış → B ile giriş | B için yeni hesap, B'nin listesi boş; A tekrar girince kendi mesajları |

T5 için cihaza ikinci bir Google hesabı ekleyin (Ayarlar > Hesaplar) ya da hesap seçme ekranında "Başka bir hesap ekle".

## Sorun giderme

| Sorun | Çözüm |
|---|---|
| "Google ile giriş henüz ayarlanmadı" | `app/google-services.json` eksik; bkz. *Firebase kurulumu* |
| Hesap seçildikten sonra "Giriş yapılamadı" | Bu bilgisayarın SHA-1'i Firebase'e eklenmemiş ya da Google girişi Firebase'de açık değil; SHA-1'i ekleyip `google-services.json`'ı yeniden indirin |
| "Bu cihazda Google hesabı bulunamadı" | Cihaza Ayarlar > Hesaplar'dan Google hesabı ekleyin (sanal telefonda Google Play'li imaj kullanın) |
| Komut satırında derleme "jlink.exe does not exist" | Gradle başka bir Java seçmiş; Android Studio'dan derleyin ya da `JAVA_HOME`'u Android Studio'nun `jbr` klasörü yapın |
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
    ├── account/
    │   ├── AccountBook.kt          # Hesap bağlama kuralları (Android'den bağımsız, birim testli)
    │   └── Auth.kt                 # Oturum durumu, hesap kaydı, çıkış, giriş gerektiren ekran kontrolü
    ├── SignInActivity.kt           # "Google ile giriş yap" ekranı (Credential Manager + Firebase)
    ├── Engine.kt                   # Motoru uygulamaya bağlar (sözlük, VirusTotal anahtarı)
    ├── MainActivity.kt             # Ana ekran: elle kontrol, gelen kutusu tarama, liste
    ├── DetailActivity.kt           # Sonuç ekranı: puan, nedenler, linkler, öneriler
    ├── SmsReceiver.kt              # Yeni SMS gelince Android'in çalıştırdığı sınıf
    ├── Checker.kt                  # Mesajı analiz edip kaydeden ortak fonksiyon
    ├── Notifier.kt                 # Uyarı bildirimi
    ├── Store.kt                    # Kullanıcı başına son 100 mesaj (SharedPreferences)
    ├── MessageAdapter.kt           # Ana ekrandaki liste
    ├── LevelStyle.kt               # Seviyeye göre renk/emoji
    ├── SystemBars.kt               # İçeriği saat/gezinme çubuklarının arasına yerleştirir
    └── Models.kt                   # CheckedMessage veri sınıfı
```

Akış: **SMS gelir → SmsReceiver (giriş yapmış kullanıcı var mı?) → Checker → Engine → Analyzer → Store (o kullanıcının dosyası) → Notifier**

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

- Mesajlar ve hesap bilgileri telefonda tutulur; aynı kullanıcı başka bir telefonda giriş yaparsa
  aynı hesaba (aynı uid) girer ama önceki telefondaki mesaj listesi oraya taşınmaz.
- Çıkış yapılmışken gelen SMS'ler kontrol edilmez.
- iPhone desteklenmez (Apple SMS okumaya izin vermiyor).
- Play Store, SMS izni olan uygulamaları kısıtlar; ders projesi olarak APK ile kurulur.
- VirusTotal anahtarı APK'nın içine gömülür; uygulama herkese dağıtılacaksa anahtar bir sunucuda tutulmalıdır.
- Ücretsiz VirusTotal anahtarının istek sınırı vardır; ilk kez görülen linklerin sonucu birkaç dakika sürebilir.
- JavaScript ile yönlendirme yapan bazı kısa linkler çözülemeyebilir (sadece HTTP yönlendirmeleri takip edilir).
- Gelen SMS işlenirken linkleri kontrol etmeye en fazla 15 sn ayrılır; mesajda en fazla 3 link internetten kontrol edilir.
