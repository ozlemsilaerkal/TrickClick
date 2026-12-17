"""Kısa linklerin (bit.ly gibi) arkasındaki gerçek adresi bulan modül.

Güvenlik notu: Sayfanın içeriğini indirmiyoruz ve hiçbir şey çalıştırmıyoruz.
Sadece sunucunun "şuraya git" (yönlendirme) cevaplarını takip edip
son adresi öğreniyoruz. stream=True sayesinde sayfa gövdesi indirilmez.
"""

from dataclasses import dataclass, field

import requests

HEADERS = {"User-Agent": "Mozilla/5.0 (TrickClick link checker; student project)"}


@dataclass
class ResolveResult:
    original_url: str
    final_url: str
    chain: list[str] = field(default_factory=list)  # Geçilen tüm adresler
    error: str | None = None

    @property
    def was_redirected(self) -> bool:
        return len(self.chain) > 1


def resolve_url(url: str, timeout: float = 6, max_redirects: int = 10) -> ResolveResult:
    """Linki yönlendirmeleri takip ederek son adresine kadar açar.

    Hata olursa uygulama çökmez; orijinal adres ve bir hata mesajı döner.
    """
    session = requests.Session()
    session.max_redirects = max_redirects
    try:
        response = session.get(url, allow_redirects=True, timeout=timeout,
                               stream=True, headers=HEADERS)
        chain = [r.url for r in response.history] + [response.url]
        response.close()
        return ResolveResult(url, response.url, chain)
    except requests.TooManyRedirects:
        error = "Link çok fazla yönlendirme yapıyor (şüpheli bir davranış)."
    except requests.Timeout:
        error = "Site zamanında cevap vermedi."
    except requests.ConnectionError:
        error = "Siteye bağlanılamadı (site kapalı veya adres mevcut değil)."
    except requests.RequestException as exc:
        error = f"Link açılamadı: {exc.__class__.__name__}"
    finally:
        session.close()
    return ResolveResult(url, url, [url], error)
