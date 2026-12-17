"""Python analiz motorunun çıktılarını Kotlin karşılaştırma testi için JSON'a yazar.

Sözlük değişince Kotlin karşılaştırma testinin verisini yeniden üretmek için (proje kökünde):
    venv\Scripts\python web-surumu/parity_uret.py web-surumu trickclick-android/app/src/test/resources/parity_cases.json
"""
import json
import sys
from pathlib import Path

web = Path(sys.argv[1]).resolve()
sys.path.insert(0, str(web))

from api import result_to_dict  # noqa: E402
from trickclick.analyzer import analyze_message  # noqa: E402
from trickclick.storage import load_dictionary  # noqa: E402
from trickclick.text_utils import normalize  # noqa: E402
from trickclick.url_extractor import extract_urls  # noqa: E402

dictionary = load_dictionary(web / "data" / "threat_dictionary.json")
dataset = json.loads((web / "data" / "sms_dataset.json").read_text(encoding="utf-8"))
messages = [m["text"] for m in (dataset["messages"] if isinstance(dataset, dict) else dataset)]

messages += [
    "PTT: Kargonuz teslim edilemedi. 24 saat içinde bit.ly/abc adresine tıklayın.",
    "Akşam 7'de evde olurum, ekmek alayım mı?",
    "Hesabınız bloke edildi, şifrenizi hemen paylaşın",
    "Kargonuz bekliyor, hesabınız blokeli, hemen tıklayınız",
    "Adres güncellemesi gerekiyor",
    "Ders arasında kantine gidelim mi?",
    "H3SABINIZ b l o k e, ş1frenizi aciiil girin",
    "Ödemeyi TR12 0006 1005 1978 6457 8413 26 hesabına yapın",
    "Borcunuz 1.250,00 TL olarak hesaplandı",
    "Hemen 0555 123 45 67 numarasını arayın",
    "Saat 10.30'da derste görüşürüz",
    "Kargonuz bekliyor, bilgilerinizi güncelleyin: ornek-site.example",
    "Yurtiçi Kargo: 123456789 numaralı gönderiniz yola çıktı. Takip: yurticikargo.com",
    "PTT: Gönderiniz şubemize ulaşmıştır. Takip için ptt.gov.tr adresini ziyaret edebilirsiniz.",
    "Doğrulama kodunuz: 482913. Bu kodu kimseyle paylaşmayın.",
    "e-Devlet şifreniz değiştirilmiştir. Bu işlemi siz yapmadıysanız turkiye.gov.tr üzerinden kontrol edin.",
    "e-Devlet şifrenizi güncelleyin: turkiye.gov.tr veya hemen edevlet-giris.xyz",
    "ZAM GELMEDEN YARARLANIN ANKARA da Aralık ayına özel konut projelerimiz için arayınız "
    "www.projeprestij.com 03129112589 sms red mgr red yaz 4609 a gönder",
    "Son paragrafı tutarlı yazmışsın, parantezleri de düzelt",
    "Haftaya Cezayir'e gidiyoruz, depoyu dolarak çıkarız",
    "Paranız iade edilecek, ödenecek tutarı yatırın",
    "Av. Mert K.: Aracınıza ait 1.250,00 TL ödenmemiş HGS geçiş ücreti borcunuz bulunmaktadır. "
    "24 saat içinde ödeme yapılmaması halinde hakkınızda icra takibi başlatılacaktır. "
    "Ödeme için hemen tıklayın: ptt-hgs-borc-odeme.xyz/sorgula",
    "Giriş yapın: http://185.10.10.10/login veya http://user@garanti-bonus.top/x",
    "Linkler: a1.xyz b2.xyz c3.xyz d4.xyz e5.xyz",
    "Mail: ali@ornek.com, site: https://www.Ornek.com/a?b=1.",
    "Tebrikler!!! Çekilişte iPhone KAZANDINIZ 🎉 hediyenizi almak için xn--garant-9za.com adresine girin",
    "İSTANBUL IŞIK şehri, Ş1FRENİZİ girin, b.l.o.k.e",
    "",
]

cases = []
for text in messages:
    r = analyze_message(text, dictionary, follow_links=False)
    body = result_to_dict(r)
    cases.append({
        "text": text,
        "normalized": normalize(text),
        "urls_found": extract_urls(text),
        "score": body["score"],
        "level": body["level"],
        "steps": body["steps"],
        "tactics": body["tactics"],
        "urls": [{"url": u["url"], "domain": u["domain"], "official": u["official"], "flags": u["flags"]}
                 for u in body["urls"]],
    })

Path(sys.argv[2]).write_text(json.dumps(cases, ensure_ascii=False, indent=1), encoding="utf-8", newline="\n")
print(f"{len(cases)} örnek yazıldı")
