"""SMS metnindeki linkleri bulan modül."""

import re
from urllib.parse import urlparse

# Şunları yakalar:
#   https://ornek.com/abc   http://ornek.com
#   www.ornek.com/abc       bit.ly/kargo-link   ptt-kargo.xyz/takip
_URL_RE = re.compile(
    r"""(
        (?:https?://)[^\s<>"']+                       # http(s):// ile başlayanlar
      | www\.[^\s<>"']+                               # www. ile başlayanlar
      | (?<![@\w.])[a-z0-9-]+(?:\.[a-z0-9-]+)*\.[a-z]{2,}(?:/[^\s<>"']*)?  # alan.uzanti/yol
    )""",
    re.IGNORECASE | re.VERBOSE,
)

# Cümle sonundaki noktalama işaretleri linkin parçası değildir
_TRAILING = ".,;:!?)]}'\""


def _looks_like_domain(candidate: str) -> bool:
    """'saat 10.30' veya 'v1.2' gibi linke benzemeyen şeyleri eler."""
    host = urlparse(candidate if "://" in candidate else "http://" + candidate).hostname or ""
    tld = host.rsplit(".", 1)[-1]
    return "." in host and tld.isalpha() and len(tld) >= 2


def extract_urls(text: str) -> list[str]:
    """Metindeki linkleri sırasıyla ve tekrarsız döndürür.

    Linkin başında http yoksa 'http://' eklenir, böylece sonraki adımlar
    (kısa link açma, VirusTotal) hepsini aynı şekilde işleyebilir.
    """
    found = []
    for match in _URL_RE.finditer(text):
        url = match.group(0).rstrip(_TRAILING)
        if not _looks_like_domain(url):
            continue
        if not url.lower().startswith(("http://", "https://")):
            url = "http://" + url
        if url not in found:
            found.append(url)
    return found


def get_domain(url: str) -> str:
    """Linkin alan adını döndürür. Örnek: 'https://www.ornek.com/a' -> 'ornek.com'"""
    host = (urlparse(url).hostname or "").lower()
    return host[4:] if host.startswith("www.") else host
