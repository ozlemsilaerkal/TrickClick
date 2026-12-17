# TrickClick Android 📱

TrickClick'in telefon uygulaması. Telefona gelen SMS'i **kendisi yakalar**, bilgisayardaki
TrickClick sunucusuna (`api.py`) gönderir ve mesaj şüpheliyse **bildirim** gösterir.
Bildirime dokununca nedenini adım adım açıklar.

> iPhone'da çalışmaz: Apple, uygulamaların SMS okumasına izin vermiyor. Bu yüzden uygulama
> Android için yazıldı ve Android Studio'nun emülatöründe (bilgisayardaki sanal telefon) test edilir.

## Özellikler

| Özellik | Nasıl |
|---|---|
| Gelen SMS'i otomatik kontrol | `SmsReceiver` yeni SMS'i yakalar, sunucuya sorar, kaydeder |
| Uyarı bildirimi | Şüpheli/tehlikeli sonuçta bildirim; güvenli mesajda sessiz |
| Neden açıklaması | Detay ekranı: puan, nedenler, linklerin gerçek adresi, VirusTotal, korunma önerileri |
| Gelen kutusunu tara | Son 20 SMS'i kontrol eder (daha önce kontrol edilenleri atlar) |
| Elle kontrol | Mesajı kutuya yapıştır → Kontrol et |
| Paylaş ile kontrol | Gmail gibi bir uygulamada metni seçip **Paylaş > TrickClick** |
| Yanlış sonuç bildir | Sunucudaki Yönetim Paneli'ne düşer |

Uygulama mesajı silmez, engellemez ve linki açmaz; sadece uyarır.

## Kurulum (ilk sefer ~30 dk, internet gerekir)

1. **Android Studio**'yu kurun: developer.android.com/studio
2. Android Studio > **Open** > bu klasörü (`trickclick-android`) seçin. Sağ altta "Gradle sync"
   bitene kadar bekleyin (ilk seferde birkaç dakika indirir).
3. **Device Manager** > **Create Virtual Device** > *Pixel 7* > sistem imajı **API 34** > Finish.
4. Bilgisayarda sunucuyu başlatın (`trickclick` klasöründe):
   ```
   pip install -r requirements.txt
   python api.py          (ya da baslat_api.bat)
   ```
5. Android Studio'da yeşil ▶ **Run** düğmesine basın. Emülatör açılır, uygulama yüklenir.
6. Uygulama SMS ve bildirim izni ister → **İzin ver**.
7. Uygulamada **Bağlantıyı test et** → "✅ Sunucu çalışıyor" yazmalı.

## Emülatöre SMS göndermek (demo)

1. Emülatörün yanındaki **⋯** (Extended controls) > **Phone**.
2. *From*: herhangi bir numara (ör. `5551234567`), *Message*: test mesajı.
3. **Send message** → birkaç saniye içinde TrickClick bildirimi gelir. Dokunun → nedenler.

Test mesajları:
```
Av. Mert K.: Aracınıza ait 1.250,00 TL ödenmemiş HGS geçiş ücreti borcunuz bulunmaktadır. 24 saat içinde ödeme yapılmaması halinde hakkınızda icra takibi başlatılacaktır. Ödeme için hemen tıklayın: ptt-hgs-borc-odeme.xyz/sorgula
```
```
PTT: Gönderiniz şubemize ulaşmıştır. Takip için ptt.gov.tr adresini ziyaret edebilirsiniz.
```
İlki tehlikeli bildirim verir, ikincisi güvenli olduğu için bildirim vermez (listede görünür).

## Sorun giderme

| Sorun | Çözüm |
|---|---|
| "Sunucuya ulaşılamadı" | `api.py` açık mı? Adres emülatörde `http://10.0.2.2:8000` olmalı |
| Gerçek Android telefonda bağlanmıyor | Bilgisayarın Wi-Fi IP'sini yazın (`ipconfig`), aynı Wi-Fi, Windows güvenlik duvarında Python'a izin verin |
| SMS gelince bildirim yok | Uygulama ayarlarından SMS ve bildirim izinlerini kontrol edin; uygulamayı bir kez açmış olun |
| Gradle sync hatası | File > Sync Project with Gradle Files; Android Studio'yu güncelleyin |

## Kod yapısı

```
app/src/main/java/com/quadcore/trickclick/
├── MainActivity.kt     # Ana ekran: sunucu ayarı, elle kontrol, gelen kutusu tarama, liste
├── DetailActivity.kt   # Sonuç ekranı: puan, nedenler, linkler, öneriler, yanlış sonuç bildir
├── SmsReceiver.kt      # Yeni SMS gelince Android'in çalıştırdığı sınıf
├── Checker.kt          # Mesajı sunucuya gönderip sonucu kaydeden ortak fonksiyon
├── TrickClickApi.kt    # Sunucuyla HTTP iletişimi (HttpURLConnection + org.json)
├── Notifier.kt         # Bildirim kanalı ve uyarı bildirimi
├── Store.kt            # Son 100 mesaj ve sunucu adresi (SharedPreferences)
├── MessageAdapter.kt   # Ana ekrandaki liste
├── LevelStyle.kt       # Seviyeye göre renk/emoji
└── Models.kt           # CheckedMessage veri sınıfı
```

Akış: **SMS gelir → SmsReceiver → Checker → TrickClickApi (POST /analyze) → Store → Notifier**

## Bilinen sınırlamalar / sonraki adımlar

- iPhone desteklenmez (Apple SMS okumaya izin vermiyor).
- Play Store, SMS izni olan uygulamaları kısıtlar; ders projesi olarak APK ile kurulur.
- Mesaj telefonun kendi SMS uygulamasında "spam" olarak işaretlenemez; uyarı TrickClick'te.
- **Sonraki adım:** Gmail'i Google girişiyle (sadece okuma izni) bağlayıp gelen mailleri de otomatik kontrol etmek.
