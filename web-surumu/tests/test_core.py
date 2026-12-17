"""TrickClick testleri. Çalıştırmak için proje klasöründe:  pytest

Bu testler internete çıkmaz; link açma ve VirusTotal için sahte (fake)
nesneler kullanır. Böylece her zaman aynı sonucu verir.
"""

import threading

import pytest

from trickclick import storage
from trickclick.analyzer import (DANGEROUS, MAX_ONLINE_URLS, SAFE, SUSPICIOUS, analyze_message,
                                 check_url_flags)
from trickclick.storage import load_dictionary
from trickclick.text_utils import normalize, turkish_lower
from trickclick.threat_analyzer import ThreatAnalyzer
from trickclick.url_extractor import extract_urls, get_domain
from trickclick.url_resolver import BLOCKED_MESSAGE, ResolveResult, is_public_host, resolve_url
from trickclick.virustotal_client import VirusTotalClient, VTResult, url_id


@pytest.fixture(scope="module")
def dictionary():
    return load_dictionary()


# ---------------- text_utils
def test_turkish_lower_handles_dotted_i():
    assert turkish_lower("İSTANBUL IŞIK") == "istanbul ışık"


def test_normalize_removes_turkish_chars_and_punctuation():
    assert normalize("Hesabınız BLOKE edildi!!!") == "hesabiniz bloke edildi"


# ---------------- url_extractor
@pytest.mark.parametrize("text, expected", [
    ("Tıklayın: https://ornek.com/a?b=1.", ["https://ornek.com/a?b=1"]),
    ("adres: www.ornek.com.tr", ["http://www.ornek.com.tr"]),
    ("bit.ly/kargo-link adresine gidin", ["http://bit.ly/kargo-link"]),
    ("Toplantı saat 10.30'da, v1.2 sürümü", []),
    ("Mail: ali@ornek.com", []),
])
def test_extract_urls(text, expected):
    assert extract_urls(text) == expected


def test_get_domain_strips_www():
    assert get_domain("https://www.Ornek.com/x") == "ornek.com"


# ---------------- threat_analyzer
def test_finds_tactics_with_turkish_suffixes(dictionary):
    found = {m.tactic_id for m in ThreatAnalyzer(dictionary).analyze(
        "Kargonuz bekliyor, hesabınız blokeli, hemen tıklayınız")}
    assert {"authority", "fear", "urgency", "data_request"} <= found


def test_phrase_with_suffix(dictionary):
    found = {m.tactic_id for m in ThreatAnalyzer(dictionary).analyze("Adres güncellemesi gerekiyor")}
    assert "data_request" in found


def test_no_false_positive_on_normal_text(dictionary):
    assert ThreatAnalyzer(dictionary).analyze("Ders arasında kantine gidelim mi?") == []


@pytest.mark.parametrize("sms", [
    "Son paragrafı tutarlı yazmışsın, parantezleri de düzelt",
    "Haftaya Cezayir'e gidiyoruz, depoyu dolarak çıkarız",
])
def test_exceptions_prevent_prefix_false_positives(dictionary, sms):
    assert ThreatAnalyzer(dictionary).analyze(sms) == []


def test_exceptions_keep_real_matches(dictionary):
    found = {m.tactic_id for m in ThreatAnalyzer(dictionary).analyze("Paranız iade edilecek, ödenecek tutarı yatırın")}
    assert {"reward", "money"} <= found


def test_exception_does_not_block_short_exact_word():
    d = {"tactics": {"x": {"label": "X", "keywords": ["kod"]}}, "exceptions": ["kodlama"]}
    assert ThreatAnalyzer(d).analyze("kod gönderildi")[0].keywords == ["kod"]


# ---------------- url flags
def test_brand_impersonation_flag(dictionary):
    flags = check_url_flags("http://ptt-kargo-takip.xyz/a", dictionary)
    texts = " ".join(f[0] for f in flags)
    assert "taklidi" in texts and ".xyz" in texts


def test_official_domain_not_flagged(dictionary):
    assert check_url_flags("https://www.ptt.gov.tr/takip", dictionary) == []


def test_ip_address_flag(dictionary):
    assert any("IP" in f[0] for f in check_url_flags("http://185.10.10.10/login", dictionary))


# ---------------- url_resolver (yerel ağ koruması, sahte HTTP cevaplarıyla)
class FakeRedirect:
    def __init__(self, location=None):
        self.headers = {"Location": location} if location else {}
        self.is_redirect = location is not None

    def close(self):
        pass


class FakeHttp:
    def __init__(self, responses):
        self.responses, self.visited = dict(responses), []

    def get(self, url, **kwargs):
        self.visited.append(url)
        return self.responses.get(url, FakeRedirect())


def fake_host_check(host):
    return host not in ("localhost", "192.168.1.1")


def test_resolver_follows_public_redirects():
    http = FakeHttp({"http://bit.ly/a": FakeRedirect("https://site.xyz/odeme")})
    r = resolve_url("http://bit.ly/a", session=http, host_check=fake_host_check)
    assert (r.final_url, r.chain, r.error) == ("https://site.xyz/odeme", ["http://bit.ly/a", "https://site.xyz/odeme"], None)


def test_resolver_blocks_private_address():
    http = FakeHttp({})
    r = resolve_url("http://192.168.1.1/admin", session=http, host_check=fake_host_check)
    assert r.error == BLOCKED_MESSAGE and http.visited == []


def test_resolver_blocks_redirect_to_private_address():
    http = FakeHttp({"http://bit.ly/a": FakeRedirect("http://localhost:8501/")})
    r = resolve_url("http://bit.ly/a", session=http, host_check=fake_host_check)
    assert r.error == BLOCKED_MESSAGE and http.visited == ["http://bit.ly/a"]


def test_resolver_too_many_redirects():
    http = FakeHttp({"http://a.xyz/": FakeRedirect("http://a.xyz/")})
    r = resolve_url("http://a.xyz/", session=http, host_check=fake_host_check, max_redirects=3)
    assert "çok fazla" in r.error


@pytest.mark.parametrize("host, public", [("127.0.0.1", False), ("10.0.0.5", False),
                                          ("169.254.169.254", False), ("::1", False), ("8.8.8.8", True)])
def test_is_public_host(host, public):
    assert is_public_host(host) is public


# ---------------- analyzer (sahte link çözücü ve VirusTotal ile)
class FakeVT:
    def __init__(self, malicious):
        self.malicious = malicious

    def check_url(self, url):
        return VTResult("ok", malicious=self.malicious, harmless=60, undetected=10)


def fake_resolver(url):
    target = "http://ptt-teslimat.xyz/odeme"
    return ResolveResult(url, target, [url, target])


def test_scam_message_is_dangerous(dictionary):
    sms = "PTT: Kargonuz teslim edilemedi. 24 saat içinde bit.ly/abc adresine tıklayın."
    r = analyze_message(sms, dictionary, vt_client=FakeVT(12), resolver=fake_resolver)
    assert r.level == DANGEROUS
    assert r.urls[0].domain == "ptt-teslimat.xyz"
    assert any("Gizlenmiş hedef" in s for s in r.steps)


def test_same_site_redirect_is_not_hidden_target(dictionary):
    def same_site(url):
        return ResolveResult(url, "https://www.ptt.gov.tr/", [url, "https://www.ptt.gov.tr/"])

    r = analyze_message("Takip için ptt.gov.tr", dictionary, resolver=same_site)
    assert not any("Gizlenmiş hedef" in s for s in r.steps)


def test_only_first_links_are_checked_online(dictionary):
    opened = []

    def counting_resolver(url):
        opened.append(url)
        return ResolveResult(url, url, [url])

    sms = "Linkler: a1.xyz b2.xyz c3.xyz d4.xyz e5.xyz"
    r = analyze_message(sms, dictionary, vt_client=FakeVT(0), resolver=counting_resolver)
    assert len(r.urls) == 5 and len(opened) == MAX_ONLINE_URLS
    assert r.urls[-1].vt is None and r.urls[-1].flags  # Açılmayan link yine de adresinden incelenir
    assert any("sadece ilk" in s for s in r.steps)


def test_normal_message_is_safe(dictionary):
    r = analyze_message("Akşam 7'de evde olurum, ekmek alayım mı?", dictionary)
    assert r.level == SAFE and r.score == 0


def test_text_only_scam_without_link_is_suspicious(dictionary):
    r = analyze_message("Hesabınız bloke edildi, şifrenizi hemen paylaşın", dictionary)
    assert r.level in (SUSPICIOUS, DANGEROUS)


# ---------------- virustotal_client (sahte HTTP cevaplarıyla)
class FakeResponse:
    def __init__(self, status, body=None):
        self.status_code, self._body = status, body or {}

    def json(self):
        return self._body


class FakeSession:
    def __init__(self, responses):
        self.responses, self.calls = list(responses), []

    def request(self, method, url, **kwargs):
        self.calls.append((method, url))
        return self.responses.pop(0)


def test_url_id_has_no_padding():
    assert "=" not in url_id("http://a.com")


def test_vt_existing_report_and_cache():
    body = {"data": {"id": "abc", "attributes": {
        "last_analysis_stats": {"malicious": 5, "suspicious": 1, "harmless": 50, "undetected": 10},
        "last_analysis_results": {"EngineA": {"category": "malicious"}, "EngineB": {"category": "harmless"}}}}}
    session = FakeSession([FakeResponse(200, body)])
    vt = VirusTotalClient("key", session=session)
    r = vt.check_url("http://bad.xyz")
    assert (r.status, r.malicious, r.engines) == ("ok", 5, ["EngineA"])
    vt.check_url("http://bad.xyz")  # İkinci sorgu önbellekten gelmeli
    assert len(session.calls) == 1


def test_vt_new_url_pending():
    session = FakeSession([
        FakeResponse(404),
        FakeResponse(200, {"data": {"id": "an-1"}}),
        FakeResponse(200, {"data": {"attributes": {"status": "queued"}}}),
    ])
    r = VirusTotalClient("key", session=session, poll_wait=0).check_url("http://new.xyz")
    assert r.status == "pending"


def test_vt_rate_limit():
    r = VirusTotalClient("key", session=FakeSession([FakeResponse(429)])).check_url("http://a.xyz")
    assert r.status == "rate_limited"


def test_vt_disabled_without_key():
    assert VirusTotalClient(None).check_url("http://a.xyz").status == "disabled"


# ---------------- bozulmuş yazımlar (deobfuscation)
@pytest.mark.parametrize("raw, expected", [
    ("Ş1FRENİZİ girin", "sifrenizi girin"),
    ("aciiiil durum", "acil durum"),
    ("hesabınız b l o k e edildi", "hesabiniz bloke edildi"),
    ("b.l.o.k.e", "bloke"),
    ("24 saat içinde", "24 saat icinde"),   # Saf sayılar bozulmamalı
    ("e-Devlet şifresi", "e devlet sifresi"),  # Tek harfli "e" birleştirilmemeli
])
def test_normalize_deobfuscation(raw, expected):
    assert normalize(raw) == expected


def test_obfuscated_scam_is_caught(dictionary):
    found = {m.tactic_id for m in ThreatAnalyzer(dictionary).analyze("H3SABINIZ b l o k e, ş1frenizi aciiil girin")}
    assert {"fear", "data_request", "urgency"} <= found


# ---------------- kalıplar (regex)
@pytest.mark.parametrize("sms, keyword", [
    ("Ödemeyi TR12 0006 1005 1978 6457 8413 26 hesabına yapın", "IBAN numarası"),
    ("Borcunuz 1.250,00 TL olarak hesaplandı", "para tutarı"),
    ("Hemen 0555 123 45 67 numarasını arayın", "telefon numarası"),
])
def test_patterns(dictionary, sms, keyword):
    matches = {m.tactic_id: m.keywords for m in ThreatAnalyzer(dictionary).analyze(sms)}
    assert keyword in matches.get("patterns", [])


def test_no_pattern_in_normal_text(dictionary):
    matches = {m.tactic_id for m in ThreatAnalyzer(dictionary).analyze("Saat 10.30'da derste görüşürüz")}
    assert "patterns" not in matches


# ---------------- kombinasyon kuralı
def test_phishing_combo_adds_points(dictionary):
    sms = "Kargonuz bekliyor, bilgilerinizi güncelleyin: ornek-site.example"
    with_link = analyze_message(sms, dictionary, follow_links=False)
    without_link = analyze_message(sms.split(":")[0], dictionary, follow_links=False)
    assert any("Klasik oltalama" in s for s in with_link.steps)
    assert not any("Klasik oltalama" in s for s in without_link.steps)
    assert with_link.score > without_link.score


# ---------------- zararsız mesajlar (yanlış alarm olmamalı)
@pytest.mark.parametrize("sms", [
    "Yurtiçi Kargo: 123456789 numaralı gönderiniz yola çıktı. Takip: yurticikargo.com",
    "PTT: Gönderiniz şubemize ulaşmıştır. Takip için ptt.gov.tr adresini ziyaret edebilirsiniz.",
    "Doğrulama kodunuz: 482913. Bu kodu kimseyle paylaşmayın.",
    "e-Devlet şifreniz değiştirilmiştir. Bu işlemi siz yapmadıysanız turkiye.gov.tr üzerinden kontrol edin.",
])
def test_legit_messages_are_safe(dictionary, sms):
    assert analyze_message(sms, dictionary, follow_links=False).level == SAFE


def test_official_link_does_not_hide_fake_one(dictionary):
    sms = "e-Devlet şifrenizi güncelleyin: turkiye.gov.tr veya hemen edevlet-giris.xyz"
    r = analyze_message(sms, dictionary, follow_links=False)
    assert r.level in (SUSPICIOUS, DANGEROUS)


# ---------------- storage (aynı anda yazma)
def test_concurrent_writes_do_not_lose_records(tmp_path):
    stats_file, reports_file = tmp_path / "stats.json", tmp_path / "reports.json"

    errors = []

    def work():
        try:
            for _ in range(25):
                storage.record_analysis("safe", path=stats_file)
                storage.add_report("mesaj", "safe", path=reports_file)
        except Exception as exc:  # İş parçacığındaki hata testte görünsün
            errors.append(exc)

    threads = [threading.Thread(target=work) for _ in range(4)]
    for t in threads:
        t.start()
    for t in threads:
        t.join()
    assert errors == []
    assert storage.load_stats(stats_file)["total"] == 100
    reports = storage.load_reports(reports_file)
    assert len(reports) == 100 and len({r["id"] for r in reports}) == 100
    assert sorted(p.name for p in tmp_path.iterdir()) == ["reports.json", "stats.json"]  # .tmp/.lock kalmadı


# ---------------- reklam / satış baskısı mesajları
def test_sales_pressure_message_is_suspicious(dictionary):
    sms = ("ZAM GELMEDEN YARARLANIN ANKARA da Aralık ayına özel konut projelerimiz için arayınız "
           "www.projeprestij.com 03129112589 sms red mgr red yaz 4609 a gönder")
    r = analyze_message(sms, dictionary, follow_links=False)
    assert r.level == SUSPICIOUS
    assert any("Reklam mesajı" in s for s in r.steps)
