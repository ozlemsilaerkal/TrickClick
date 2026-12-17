"""TrickClick doğruluk ölçümü.

data/sms_dataset.json içindeki etiketli mesajları analiz eder ve sistemin
ne kadar doğru çalıştığını bir tablo hâlinde yazar. Sonuçları rapora ve
sunuma koyabilirsiniz.

Çalıştırmak için (proje klasöründe):
    python evaluate.py            -> linkler açılmadan (hızlı, internet gerekmez)
    python evaluate.py --online   -> linkler açılır ve VirusTotal'a sorulur

"Yakalandı" sayılması için sonuç "Şüpheli" veya "Tehlikeli" olmalıdır.
"""

import json
import os
import sys
from pathlib import Path

from dotenv import load_dotenv

from trickclick import storage
from trickclick.analyzer import LEVEL_LABELS, SAFE, analyze_message
from trickclick.virustotal_client import VirusTotalClient

DATASET = Path(__file__).parent / "data" / "sms_dataset.json"


def main() -> None:
    online = "--online" in sys.argv
    load_dotenv()
    dictionary = storage.load_dictionary()
    vt = VirusTotalClient(os.getenv("VIRUSTOTAL_API_KEY")) if online else None
    messages = json.loads(DATASET.read_text(encoding="utf-8"))["messages"]

    caught = missed = false_alarm = correct_safe = 0
    problems = []
    for m in messages:
        result = analyze_message(m["text"], dictionary, vt_client=vt, follow_links=online)
        flagged = result.level != SAFE
        if m["label"] == "scam":
            if flagged:
                caught += 1
            else:
                missed += 1
                problems.append(("KAÇIRILDI", m["text"], result))
        else:
            if flagged:
                false_alarm += 1
                problems.append(("YANLIŞ ALARM", m["text"], result))
            else:
                correct_safe += 1

    scams, legits = caught + missed, false_alarm + correct_safe
    total = scams + legits
    pct = lambda a, b: f"%{100 * a / b:.0f}" if b else "-"

    print(f"\nTrickClick doğruluk ölçümü ({total} mesaj, {'çevrim içi' if online else 'linkler açılmadan'})")
    print("-" * 60)
    print(f"Dolandırıcılık mesajı : {scams:3}   yakalanan: {caught:3} ({pct(caught, scams)})")
    print(f"Zararsız mesaj        : {legits:3}   doğru 'güvenli': {correct_safe:3} ({pct(correct_safe, legits)})")
    print(f"Kaçırılan             : {missed:3}")
    print(f"Yanlış alarm          : {false_alarm:3}")
    print(f"Genel doğruluk        : {pct(caught + correct_safe, total)}")

    if problems:
        print("\nİncelenmesi gereken mesajlar (sözlüğe kelime ekleyin veya ağırlıkları ayarlayın):")
        for kind, text, r in problems:
            tactics = ", ".join(f"{t.label} ({', '.join(t.keywords)})" for t in r.tactics) or "taktik yok"
            print(f"\n[{kind}] puan {r.score}, sonuç: {LEVEL_LABELS[r.level]}")
            print(f"  Mesaj   : {text[:110]}")
            print(f"  Bulunan : {tactics}")
    else:
        print("\nTüm mesajlar doğru sınıflandırıldı.")


if __name__ == "__main__":
    main()
