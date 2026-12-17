"""TrickClick mobil uygulamasının sunucusu (Flask API).

Telefon uygulaması mesajı buraya gönderir, sunucu web sitesindeki analiz motorunun
aynısını çalıştırır ve sonucu JSON olarak geri yollar. VirusTotal anahtarı telefonda değil,
burada (.env dosyasında) durur.

Çalıştırmak için:  python api.py       (ya da baslat_api.bat)
Adresler:
  GET  /health   -> sunucu çalışıyor mu, VirusTotal açık mı
  POST /analyze  -> {"text": "...", "sender": "...", "source": "sms" | "email" | "manual"}
  POST /report   -> {"text": "...", "level": "...", "comment": "..."}  (yanlış sonuç bildirimi)

Android emülatörü bilgisayardaki sunucuya http://10.0.2.2:8000 adresinden ulaşır.
Gerçek bir telefon aynı Wi-Fi'daysa bilgisayarın yerel IP'sini kullanır (ör. http://192.168.1.20:8000).
"""

import os
import re

from dotenv import load_dotenv
from flask import Flask, jsonify, request

from trickclick import storage
from trickclick.analyzer import LEVEL_LABELS, AnalysisResult, analyze_message
from trickclick.tips import TIPS_AFTER, TIPS_BEFORE, TIPS_SOURCE
from trickclick.virustotal_client import VirusTotalClient

load_dotenv()

MAX_TEXT = 2000  # Çok uzun metinleri reddet (SMS ve kısa e-postalar için yeterli)


def _plain(text: str) -> str:
    """Web sitesindeki **kalın** işaretlerini telefon için temizler."""
    return re.sub(r"\*\*(.+?)\*\*", r"\1", text)


def result_to_dict(result: AnalysisResult) -> dict:
    """Analiz sonucunu telefonun okuyabileceği sade bir JSON yapısına çevirir."""
    return {
        "score": result.score,
        "level": result.level,                      # safe | suspicious | dangerous
        "label": LEVEL_LABELS[result.level],
        "steps": [_plain(s) for s in result.steps],
        "tactics": [{"label": t.label, "keywords": t.keywords} for t in result.tactics],
        "urls": [{
            "url": u.original_url,
            "final_url": u.final_url,
            "domain": u.domain,
            "official": u.official,
            "flags": [text for text, _ in u.flags],
            "virustotal": None if not u.vt else {
                "status": u.vt.status,
                "malicious": u.vt.malicious,
                "message": u.vt.message,
                "permalink": u.vt.permalink,
            },
        } for u in result.urls],
        "tips": {
            "before": TIPS_BEFORE,
            "after": TIPS_AFTER,
            "show": result.level != "safe",
            "source": TIPS_SOURCE,
        },
    }


def create_app(vt_client=None, resolver=None) -> Flask:
    """Uygulamayı oluşturur. Testlerde internete çıkmamak için sahte vt_client/resolver verilebilir."""
    app = Flask(__name__)
    app.json.ensure_ascii = False  # Türkçe karakterler bozulmasın

    if vt_client is None:
        # Telefon cevabı beklerken zaman aşımına düşmesin diye bekleme süreleri web sitesinden kısa
        vt_client = VirusTotalClient(os.getenv("VIRUSTOTAL_API_KEY"), timeout=8, poll_wait=4)

    @app.get("/health")
    def health():
        return jsonify({"status": "ok", "virustotal": bool(getattr(vt_client, "api_key", None))})

    @app.post("/analyze")
    def analyze():
        data = request.get_json(silent=True) or {}
        text = str(data.get("text", "")).strip()
        if not text:
            return jsonify({"error": "Mesaj metni boş."}), 400
        if len(text) > MAX_TEXT:
            return jsonify({"error": f"Mesaj çok uzun (en fazla {MAX_TEXT} karakter)."}), 400

        kwargs = {"vt_client": vt_client, "follow_links": bool(data.get("follow_links", True))}
        if resolver is not None:
            kwargs["resolver"] = resolver
        result = analyze_message(text, storage.load_dictionary(), **kwargs)
        storage.record_analysis(result.level)

        body = result_to_dict(result)
        body["sender"] = str(data.get("sender", ""))[:100]
        body["source"] = str(data.get("source", "manual"))[:20]
        return jsonify(body)

    @app.post("/report")
    def report():
        data = request.get_json(silent=True) or {}
        text = str(data.get("text", "")).strip()
        if not text:
            return jsonify({"error": "Mesaj metni boş."}), 400
        storage.add_report(text[:MAX_TEXT], str(data.get("level", ""))[:20],
                           str(data.get("comment", ""))[:500])
        return jsonify({"status": "ok"})

    return app


if __name__ == "__main__":
    port = int(os.getenv("API_PORT", "8000"))
    print(f"TrickClick API çalışıyor: http://localhost:{port}  (emülatörden: http://10.0.2.2:{port})")
    # 0.0.0.0: aynı Wi-Fi'daki gerçek bir telefon da bağlanabilsin diye
    create_app().run(host="0.0.0.0", port=port)
