# TrickClick 🖱️

**Think before you click.**

TrickClick, Türkçe SMS mesajlarındaki şüpheli linkleri ve psikolojik manipülasyon
taktiklerini (aciliyet, korkutma, merak, ödül, kurum taklidi) tespit eden ve kullanıcıya
tehdidi adım adım açıklayan eğitici bir web güvenlik asistanıdır.

SE 2001 Software Engineering Concepts dersi için **QuadCore** takımı tarafından geliştirilmiştir.
Takım: Sıla Erkal, Ayşegül Çayır, Zeynep Çil, Sagynysh Zharylkassyn

---

## Nasıl çalışır?

```
SMS metni
   │
   ├─► 1. Taktik analizi      Türkçe metin, tehdit sözlüğüyle (Hash Map) karşılaştırılır;
   │                          bozulmuş yazımlar (ş1fre, aciiil, b l o k e) düzeltilir;
   │                          IBAN / TL tutarı / telefon kalıpları regex ile aranır
   ├─► 2. Link ayıklama       Regex ile linkler bulunur
   ├─► 3. Kısa link çözme     bit.ly gibi linklerin gerçek adresi bulunur (requests)
   ├─► 4. Link işaretleri     Kurum taklidi, şüpheli uzantı, IP adresi... kontrol edilir
   ├─► 5. VirusTotal          70+ güvenlik motorunun sonucu alınır
   └─► 6. Rapor               Risk puanı (0-100) + adım adım açıklama
                              (kurum adı + bilgi isteği + link bir aradaysa ek puan)
```

| Risk puanı | Sonuç |
|---|---|
| 0–24 | ✅ Güvenli görünüyor |
| 25–59 | ⚠️ Şüpheli |
| 60–100 | 🚨 Tehlikeli |

## Klasör yapısı

```
trickclick/
├── app.py                     # Streamlit arayüzü (Analiz sayfası + Yönetim paneli)
├── api.py                     # Mobil uygulamanın sunucusu (Flask API)
├── trickclick/
│   ├── text_utils.py          # Türkçe harf düzeltme, metni normalize etme
│   ├── url_extractor.py       # Regex ile link bulma
│   ├── threat_analyzer.py     # Taktik tespiti (Hash Map ile sözlük eşleştirme)
│   ├── url_resolver.py        # Kısa linkleri açma
│   ├── virustotal_client.py   # VirusTotal API bağlantısı
│   ├── analyzer.py            # Hepsini birleştiren ana fonksiyon + risk puanı
│   └── storage.py             # JSON dosyalarına kaydetme
├── assets/
│   └── cursor.png             # Logodaki tıklama ikonu
├── .streamlit/
│   └── config.toml            # Buton ve link renkleri (tema)
├── data/
│   ├── threat_dictionary.json # Tehdit sözlüğü (admin panelinden düzenlenir)
│   ├── sms_dataset.json       # Etiketli SMS test seti (evaluate.py için)
│   └── settings.json          # Görünüm ayarları (Kaydet'e basınca oluşur)
├── tests/
│   ├── test_core.py           # Analiz motoru testleri (pytest)
│   └── test_api.py            # Mobil sunucu (api.py) testleri
├── evaluate.py                # Gerçek SMS test setiyle doğruluk ölçümü
├── requirements.txt
└── .env.example
```

## Kurulum (Windows + VS Code)

1. **Python 3.10 veya üstünü** kurun (python.org). Kurulumda *"Add Python to PATH"* kutusunu işaretleyin.
2. Projeyi klonlayın ve VS Code ile açın:
   ```
   git clone https://github.com/<kullanici>/trickclick.git
   cd trickclick
   ```
3. VS Code'da terminal açın (`Ctrl + ö`) ve sanal ortam oluşturun:
   ```
   python -m venv venv
   venv\Scripts\activate
   pip install -r requirements.txt
   ```
   > PowerShell "script çalıştırma devre dışı" hatası verirse bir kez şunu çalıştırın:
   > `Set-ExecutionPolicy -Scope CurrentUser RemoteSigned`
4. `.env.example` dosyasını kopyalayıp adını `.env` yapın, içine VirusTotal API anahtarınızı ve bir admin şifresi yazın.
   - API anahtarı: virustotal.com → ücretsiz hesap aç → sağ üstte profil → **API Key**
   - Anahtar olmadan da uygulama çalışır; sadece VirusTotal adımı atlanır.
5. Uygulamayı başlatın:
   ```
   streamlit run app.py
   ```
   Tarayıcıda `http://localhost:8501` açılır.

## Mobil uygulama sunucusu (api.py)

Android uygulaması (`trickclick-android` klasörü) mesajları bu sunucuya gönderir. Sunucu, web
sitesindeki analiz motorunun aynısını çalıştırır ve sonucu JSON olarak döner. VirusTotal anahtarı
telefonda değil, burada (`.env`) durur.

```
pip install -r requirements.txt   # flask eklendi
python api.py                     # ya da baslat_api.bat
```

| Adres | Ne yapar |
|---|---|
| `GET /health` | Sunucu çalışıyor mu, VirusTotal açık mı |
| `POST /analyze` | `{"text": "...", "sender": "...", "source": "sms"}` → puan, seviye, nedenler, linkler, öneriler |
| `POST /report` | Yanlış sonuç bildirimi (Yönetim Paneli > Bildirimler'de görünür) |

Emülatör sunucuya `http://10.0.2.2:8000` adresinden ulaşır. Gerçek telefon için bilgisayarın
Wi-Fi IP'si kullanılır (ör. `http://192.168.1.20:8000`); iki cihaz aynı ağda olmalı.

## Özelleştirme (nereyi değiştirirsem ne değişir?)

**Kod yazmadan:** Yönetim Paneli → **🎨 Görünüm** sekmesi
- "TrickClick" yazı boyutu, ikon boyutu (yazıyla orantılı büyür), logo konumu
- "Trick" ve "Click" renkleri, slogan
- Örnek mesaj butonlarını açma/kapama (demo için)

Önizleme anında güncellenir; **Kaydet**'e basınca `data/settings.json` dosyasına yazılır.

**Kodda:**

| Değiştirmek istediğiniz | Dosya | Nerede |
|---|---|---|
| Görünüm ayarlarının varsayılanları | `trickclick/storage.py` | `DEFAULT_SETTINGS` |
| İkonun kendisi | `assets/cursor.png` | Aynı adla yeni bir PNG koyun |
| Buton / kutu renkleri | `.streamlit/config.toml` | `primaryColor`, `secondaryBackgroundColor` |
| Örnek mesajların metni | `app.py` | `EXAMPLES` sözlüğü |
| Ekrandaki yazılar | `app.py` | `show_result()` ve `analysis_page()` |
| Sözlük kelimeleri, kalıplar | `data/threat_dictionary.json` | veya Yönetim Paneli → Tehdit Sözlüğü |
| Yanlış alarm veren kelimeler ("paragraf", "tutarlı"...) | `data/threat_dictionary.json` | `exceptions` listesi veya Yönetim Paneli → Tehdit Sözlüğü → İstisnalar |
| İnternetten kontrol edilen en fazla link sayısı | `trickclick/analyzer.py` | `MAX_ONLINE_URLS` |
| Risk eşikleri (25 / 60) | `trickclick/analyzer.py` | `_level()` |
| Link işaretlerinin puanları | `trickclick/analyzer.py` | `check_url_flags()` |
| Kombinasyon kuralı puanı | `trickclick/analyzer.py` | `COMBO_POINTS` |
| VirusTotal puanları | `trickclick/analyzer.py` | `_vt_points()` |

Kodda bir şeyi değiştirdikten sonra tarayıcıda **R** tuşuna basın. Puan veya eşik değiştirdiyseniz `pytest` çalıştırın.

## Doğruluk ölçümü (gerçek SMS'lerle)

1. `data/sms_dataset.json` dosyasındaki örnek mesajları, topladığınız gerçek SMS'lerle değiştirin.
   Her mesaja `"label": "scam"` (dolandırıcılık) veya `"label": "legit"` (zararsız) yazın; kişisel bilgileri silin.
2. Çalıştırın:
   ```
   python evaluate.py            # linkler açılmadan, hızlı
   python evaluate.py --online   # linkler açılır, VirusTotal'a sorulur
   ```
3. Çıkan tablo kaç dolandırıcılığın yakalandığını, kaç zararsız mesajın yanlışlıkla şüpheli çıktığını ve
   incelenmesi gereken mesajları gösterir. Bu sayıları raporda kullanın.

## Testler

```
pytest
```
Testler internete çıkmaz; link açma ve VirusTotal için sahte nesneler kullanır.

## Roller

| Rol | Sayfa | Ne yapar? |
|---|---|---|
| Regular User | Mesaj Analizi | SMS'i yapıştırır, sonucu ve açıklamayı görür, yanlış sonucu bildirir |
| Administrator | Yönetim Paneli (şifreli) | Tehdit sözlüğünü düzenler, bildirimleri inceler, sistem durumunu izler |

## Önerilen iş bölümü

| Kişi | Sorumluluk | Dosyalar |
|---|---|---|
| 1 | Taktik tespiti ve sözlüğü büyütmek (gerçek SMS örnekleriyle) | `threat_analyzer.py`, `text_utils.py`, `threat_dictionary.json` |
| 2 | Link çözme ve VirusTotal | `url_resolver.py`, `virustotal_client.py`, `url_extractor.py` |
| 3 | Arayüz ve yönetim paneli | `app.py` |
| 4 | Test seti, testler, README, sunum | `tests/`, `README.md` |

## GitHub kuralları

- `main` dalına doğrudan kod gönderilmez. Herkes kendi dalında çalışır:
  `git checkout -b ozellik/sozluk-genisletme`
- Göndermeden önce `pytest` çalıştırın; testler geçmiyorsa birleştirmeyin.
- Commit mesajları açık olsun: `"Kurum taklidi kontrolüne yeni bankalar eklendi"`
- `.env` dosyası asla yüklenmez.

## Bilinen sınırlamalar / ileride yapılabilecekler

- JavaScript ile yönlendirme yapan bazı kısa linkler çözülemeyebilir (sadece HTTP yönlendirmeleri takip edilir).
- Ücretsiz VirusTotal anahtarının istek sınırı vardır; ilk kez görülen linklerin sonucu birkaç dakika sürebilir.
- Güvenlik için yerel ağa giden linkler (`localhost`, `192.168.x.x`, `10.x.x.x`...) açılmaz; böylece `api.py`
  aynı ağdaki biri tarafından iç ağdaki cihazlara istek göndermek için kullanılamaz.
- Bir mesajda çok link varsa cevap gecikmesin diye sadece ilk 3 tanesi açılıp VirusTotal'a sorulur.
- `api.py` şifresiz çalışır; aynı Wi-Fi'daki herkes kullanabilir. Sadece güvendiğiniz ağlarda çalıştırın.
- `official_domains` listesindeki resmi alan adları sunumdan önce tek tek kontrol edilmelidir.
- Fikirler: eğitim modu (örnek mesajlarla quiz), sözlüğe yeni kelime öneren istatistikler.
