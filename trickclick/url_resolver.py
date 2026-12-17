"""Kısa linklerin (bit.ly gibi) arkasındaki gerçek adresi bulan modül.

Güvenlik notu: Sayfanın içeriğini indirmiyoruz ve hiçbir şey çalıştırmıyoruz.
Sadece sunucunun "şuraya git" (yönlendirme) cevaplarını takip edip
son adresi öğreniyoruz. stream=True sayesinde sayfa gövdesi indirilmez.

Yerel ağ koruması (SSRF): Sunucu (api.py) ağdaki herkese açık çalıştığı için biri
"http://192.168.1.1" veya "http://localhost:8501" gibi bir link göndererek sunucumuza
iç ağdaki cihazları açtırmaya çalışabilir. Bu yüzden yönlendirmeleri tek tek kendimiz
takip ediyor ve her adımda adresin herkese açık (public) bir IP'ye gittiğini kontrol ediyoruz.
"""

import ipaddress
import socket
from dataclasses import dataclass, field
from urllib.parse import urljoin, urlparse

import requests

HEADERS = {"User-Agent": "Mozilla/5.0 (TrickClick link checker; student project)"}
BLOCKED_MESSAGE = "Link yerel ağa veya özel bir adrese gidiyor; güvenlik nedeniyle açılmadı."


@dataclass
class ResolveResult:
    original_url: str
    final_url: str
    chain: list[str] = field(default_factory=list)  # Geçilen tüm adresler
    error: str | None = None

    @property
    def was_redirected(self) -> bool:
        return len(self.chain) > 1


def is_public_host(host: str) -> bool:
    """Alan adının gittiği tüm IP adresleri internete açık mı? (127.0.0.1, 192.168.x.x... değil)

    Alan adı çözülemezse True döner; bağlantı hatasını requests zaten bildirir.
    """
    if not host:
        return False
    try:
        infos = socket.getaddrinfo(host, None)
    except (socket.gaierror, UnicodeError):
        return True
    for info in infos:
        ip = ipaddress.ip_address(info[4][0].split("%", 1)[0])
        if not ip.is_global:
            return False
    return True


def _allowed(url: str, host_check) -> bool:
    parsed = urlparse(url)
    return parsed.scheme in ("http", "https") and host_check(parsed.hostname or "")


def resolve_url(url: str, timeout: float = 5, max_redirects: int = 10,
                session=None, host_check=is_public_host) -> ResolveResult:
    """Linki yönlendirmeleri takip ederek son adresine kadar açar.

    Hata olursa uygulama çökmez; orijinal adres ve bir hata mesajı döner.
    session ve host_check testlerde internete çıkmamak için dışarıdan verilebilir.
    """
    own_session = session is None
    session = session or requests.Session()
    chain = [url]
    current = url
    try:
        for _ in range(max_redirects + 1):
            if not _allowed(current, host_check):
                return ResolveResult(url, current if len(chain) > 1 else url, chain, BLOCKED_MESSAGE)
            response = session.get(current, allow_redirects=False, timeout=timeout,
                                   stream=True, headers=HEADERS)
            location = response.headers.get("Location") if response.is_redirect else None
            response.close()
            if not location:
                return ResolveResult(url, current, chain)
            current = urljoin(current, location)
            chain.append(current)
        error = "Link çok fazla yönlendirme yapıyor (şüpheli bir davranış)."
    except requests.Timeout:
        error = "Site zamanında cevap vermedi."
    except requests.ConnectionError:
        error = "Siteye bağlanılamadı (site kapalı veya adres mevcut değil)."
    except requests.RequestException as exc:
        error = f"Link açılamadı: {exc.__class__.__name__}"
    finally:
        if own_session:
            session.close()
    return ResolveResult(url, url, [url], error)
