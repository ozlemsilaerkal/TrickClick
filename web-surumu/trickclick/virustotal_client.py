"""VirusTotal API (v3) ile link kontrolü yapan modül.

Akış:
1. Link daha önce taranmış mı? -> GET /urls/{url_id}
2. Taranmamışsa (404) linki taramaya gönder -> POST /urls
3. Biraz bekleyip sonucu bir kez sor -> GET /analyses/{id}
   Hâlâ bitmediyse "pending" döner (ücretsiz anahtarın istek sınırını korumak için).

Ücretsiz anahtarın dakikalık ve günlük istek sınırı vardır. Aynı link tekrar
sorulmasın diye sonuçları bellekte saklıyoruz (cache).
"""

import base64
import time
from dataclasses import dataclass, field

import requests

BASE_URL = "https://www.virustotal.com/api/v3"


@dataclass
class VTResult:
    status: str  # "ok" | "pending" | "rate_limited" | "invalid_key" | "error" | "disabled"
    malicious: int = 0
    suspicious: int = 0
    harmless: int = 0
    undetected: int = 0
    permalink: str | None = None
    message: str = ""
    engines: list[str] = field(default_factory=list)  # Zararlı diyen motorların adları

    @property
    def total(self) -> int:
        return self.malicious + self.suspicious + self.harmless + self.undetected


def url_id(url: str) -> str:
    """VirusTotal'ın istediği link kimliği: base64 (URL-safe), sondaki '=' olmadan."""
    return base64.urlsafe_b64encode(url.encode()).decode().strip("=")


def _from_attributes(attrs: dict, stats_key: str, results_key: str) -> VTResult:
    stats = attrs.get(stats_key, {}) or {}
    results = attrs.get(results_key, {}) or {}
    engines = sorted(name for name, r in results.items()
                     if (r or {}).get("category") in ("malicious", "suspicious"))
    return VTResult(
        status="ok",
        malicious=int(stats.get("malicious", 0)),
        suspicious=int(stats.get("suspicious", 0)),
        harmless=int(stats.get("harmless", 0)),
        undetected=int(stats.get("undetected", 0)),
        engines=engines,
    )


class VirusTotalClient:
    def __init__(self, api_key: str | None, timeout: float = 15,
                 poll_wait: float = 8, session=None):
        self.api_key = (api_key or "").strip()
        self.timeout = timeout
        self.poll_wait = poll_wait
        self.session = session or requests.Session()
        self._cache: dict[str, VTResult] = {}
        self.calls_made = 0  # Admin sayfasında göstermek için

    @property
    def enabled(self) -> bool:
        return bool(self.api_key)

    def _request(self, method: str, path: str, **kwargs):
        self.calls_made += 1
        return self.session.request(method, BASE_URL + path, timeout=self.timeout,
                                    headers={"x-apikey": self.api_key}, **kwargs)

    @staticmethod
    def _error_for(response) -> VTResult | None:
        if response.status_code == 429:
            return VTResult("rate_limited", message="VirusTotal istek sınırı doldu, biraz sonra tekrar deneyin.")
        if response.status_code in (401, 403):
            return VTResult("invalid_key", message="VirusTotal API anahtarı geçersiz.")
        return None

    def check_url(self, url: str) -> VTResult:
        if not self.enabled:
            return VTResult("disabled", message="VirusTotal API anahtarı tanımlı değil.")
        if url in self._cache:
            return self._cache[url]
        try:
            result = self._check(url)
        except requests.RequestException as exc:
            return VTResult("error", message=f"VirusTotal'a ulaşılamadı ({exc.__class__.__name__}).")
        if result.status == "ok":  # Sadece kesin sonuçları sakla
            self._cache[url] = result
        return result

    def _check(self, url: str) -> VTResult:
        # 1) Hazır rapor var mı?
        r = self._request("GET", f"/urls/{url_id(url)}")
        if (err := self._error_for(r)):
            return err
        if r.status_code == 200:
            data = r.json().get("data", {})
            result = _from_attributes(data.get("attributes", {}),
                                      "last_analysis_stats", "last_analysis_results")
            if data.get("id"):
                result.permalink = f"https://www.virustotal.com/gui/url/{data['id']}"
            return result
        if r.status_code != 404:
            return VTResult("error", message=f"VirusTotal beklenmeyen cevap verdi ({r.status_code}).")

        # 2) Rapor yok: taramaya gönder
        r = self._request("POST", "/urls", data={"url": url})
        if (err := self._error_for(r)):
            return err
        if r.status_code != 200:
            return VTResult("error", message=f"Link taramaya gönderilemedi ({r.status_code}).")
        analysis_id = r.json().get("data", {}).get("id")

        # 3) Biraz bekle ve sonucu bir kez sor
        time.sleep(self.poll_wait)
        r = self._request("GET", f"/analyses/{analysis_id}")
        if (err := self._error_for(r)):
            return err
        body = r.json()
        attrs = body.get("data", {}).get("attributes", {})
        if attrs.get("status") != "completed":
            return VTResult("pending", message="Link ilk kez taranıyor. Sonuç birkaç dakika içinde hazır olur, sonra tekrar deneyin.")
        result = _from_attributes(attrs, "stats", "results")
        sha = body.get("meta", {}).get("url_info", {}).get("id")
        if sha:
            result.permalink = f"https://www.virustotal.com/gui/url/{sha}"
        return result
