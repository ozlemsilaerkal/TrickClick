"""Mobil uygulamanın sunucusu (api.py) için testler. İnternete çıkmaz, data/ dosyalarına yazmaz."""

import pytest

import api
from trickclick import storage
from trickclick.url_resolver import ResolveResult
from trickclick.virustotal_client import VirusTotalClient


def fake_resolver(url):
    return ResolveResult(url, url, [url])


@pytest.fixture
def client(monkeypatch):
    saved = {"stats": [], "reports": []}
    monkeypatch.setattr(storage, "record_analysis", lambda level: saved["stats"].append(level))
    monkeypatch.setattr(storage, "add_report", lambda text, level, comment="": saved["reports"].append((text, level, comment)))
    app = api.create_app(vt_client=VirusTotalClient(None), resolver=fake_resolver)
    c = app.test_client()
    c.saved = saved
    return c


def test_health(client):
    r = client.get("/health")
    assert r.status_code == 200
    assert r.get_json() == {"status": "ok", "virustotal": False}


def test_scam_sms_is_dangerous(client):
    text = ("Av. Mert K.: Aracınıza ait 1.250,00 TL ödenmemiş HGS geçiş ücreti borcunuz bulunmaktadır. "
            "24 saat içinde ödeme yapılmaması halinde hakkınızda icra takibi başlatılacaktır. "
            "Ödeme için hemen tıklayın: ptt-hgs-borc-odeme.xyz/sorgula")
    r = client.post("/analyze", json={"text": text, "sender": "+905551112233", "source": "sms"})
    body = r.get_json()
    assert r.status_code == 200
    assert body["level"] == "dangerous"
    assert body["sender"] == "+905551112233" and body["source"] == "sms"
    assert body["urls"] and body["urls"][0]["domain"] == "ptt-hgs-borc-odeme.xyz"
    assert body["tips"]["show"] is True
    assert all("**" not in s for s in body["steps"])  # telefon için kalın işaretleri temizlendi
    assert client.saved["stats"] == ["dangerous"]


def test_real_ptt_sms_is_safe(client):
    text = "PTT: Gönderiniz şubemize ulaşmıştır. Takip için ptt.gov.tr adresini ziyaret edebilirsiniz."
    body = client.post("/analyze", json={"text": text}).get_json()
    assert body["level"] == "safe"
    assert body["urls"][0]["official"] is True
    assert body["tips"]["show"] is False


def test_empty_and_too_long_text_rejected(client):
    assert client.post("/analyze", json={"text": "   "}).status_code == 400
    assert client.post("/analyze", json={"text": "a" * (api.MAX_TEXT + 1)}).status_code == 400
    assert client.post("/analyze", data="bozuk", content_type="application/json").status_code == 400


def test_report_saves_feedback(client):
    r = client.post("/report", json={"text": "Annecim akşam geliyorum", "level": "suspicious", "comment": "normal mesaj"})
    assert r.get_json() == {"status": "ok"}
    assert client.saved["reports"] == [("Annecim akşam geliyorum", "suspicious", "normal mesaj")]
