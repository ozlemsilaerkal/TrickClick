"""Tüm parçaları birleştiren ana modül.

analyze_message() bir SMS metnini alır ve şu adımları uygular:
  1. Metindeki taktikleri bulur (ThreatAnalyzer)
  2. Linkleri ayıklar (url_extractor)
  3. Kısa linkleri açar (url_resolver)
  4. Linkin kendisinde şüpheli işaret var mı bakar (bu dosyadaki check_url_flags)
  5. VirusTotal'a sorar (virustotal_client)
  6. Bir risk puanı hesaplar ve adım adım açıklama üretir
"""

import ipaddress
import re
from dataclasses import dataclass, field

from .threat_analyzer import TacticMatch, ThreatAnalyzer
from .url_extractor import extract_urls, get_domain
from .text_utils import normalize
from .url_resolver import ResolveResult, resolve_url
from .virustotal_client import VTResult

# Risk seviyeleri
SAFE, SUSPICIOUS, DANGEROUS = "safe", "suspicious", "dangerous"
LEVEL_LABELS = {
    SAFE: "Güvenli görünüyor",
    SUSPICIOUS: "Şüpheli",
    DANGEROUS: "Tehlikeli",
}


@dataclass
class UrlReport:
    original_url: str
    final_url: str
    domain: str
    chain: list[str] = field(default_factory=list)
    resolve_error: str | None = None
    flags: list[tuple[str, int]] = field(default_factory=list)  # (açıklama, puan)
    vt: VTResult | None = None
    official: bool = False  # Son adres resmi bir kurum sitesi mi?


@dataclass
class AnalysisResult:
    text: str
    tactics: list[TacticMatch]
    urls: list[UrlReport]
    score: int
    level: str
    steps: list[str]

    @property
    def level_label(self) -> str:
        return LEVEL_LABELS[self.level]


def _domain_matches(domain: str, official: str) -> bool:
    return domain == official or domain.endswith("." + official)


OFFICIAL_DISCOUNT = 20  # Tüm linkler resmi kurum adreslerine gidiyorsa düşülen puan


def is_official(url: str, dictionary: dict) -> bool:
    """Link, sözlükteki resmi kurum adreslerinden birine mi gidiyor? (ör. turkiye.gov.tr)"""
    domain = get_domain(url)
    return any(_domain_matches(domain, o)
               for officials in dictionary.get("official_domains", {}).values() for o in officials)


def check_url_flags(url: str, dictionary: dict) -> list[tuple[str, int]]:
    """Linkin kendisindeki şüpheli işaretleri bulur. (açıklama, puan) listesi döner."""
    flags = []
    domain = get_domain(url)
    if not domain:
        return flags

    if domain in set(dictionary.get("shortener_domains", [])):
        flags.append((f"'{domain}' bir link kısaltma servisi; gerçek adres gizlenmiş.", 10))

    try:
        ipaddress.ip_address(domain)
        flags.append(("Link bir alan adı yerine doğrudan IP adresi kullanıyor.", 25))
    except ValueError:
        pass

    tld = domain.rsplit(".", 1)[-1]
    if tld in set(dictionary.get("suspicious_tlds", [])):
        flags.append((f"'.{tld}' uzantısı dolandırıcılık sitelerinde sık kullanılıyor.", 15))

    if domain.startswith("xn--") or ".xn--" in domain:
        flags.append(("Alan adında gerçek bir siteyi taklit edebilen özel karakterler var (punycode).", 20))

    if "@" in url.split("//", 1)[-1].split("/", 1)[0]:
        flags.append(("Linkte '@' işareti var; bu, gerçek adresi gizlemek için kullanılan bir hiledir.", 20))

    # Kurum taklidi: alan adında "ptt" geçiyor ama ptt.gov.tr değil
    parts = re.split(r"[.-]", domain)
    for brand, officials in dictionary.get("official_domains", {}).items():
        if any(p.startswith(brand) for p in parts):
            if not any(_domain_matches(domain, o) for o in officials):
                flags.append((f"Alan adında '{brand}' geçiyor ama bu adres kurumun resmi sitesi "
                               f"({', '.join(officials)}) değil. Kurum taklidi olabilir.", 30))
                break
    return flags


COMBO_POINTS = 15  # Kurum adı + bilgi isteği + link bir aradaysa eklenen puan


def is_phishing_combo(tactics: list[TacticMatch], urls: list) -> bool:
    """Klasik oltalama kalıbı: bir kurum adı, bir bilgi/tıklama isteği ve resmi OLMAYAN bir link.

    Bunların her biri tek başına masum olabilir ("kargonuz yola çıktı"),
    ama üçü bir aradaysa dolandırıcılık ihtimali çok artar. Link kurumun
    resmi adresine gidiyorsa (u.official) bu kural uygulanmaz.
    """
    ids = {t.tactic_id for t in tactics}
    return {"authority", "data_request"} <= ids and any(not u.official for u in urls)


def _vt_points(vt: VTResult | None) -> int:
    if not vt or vt.status != "ok":
        return 0
    if vt.malicious >= 3:
        return 60
    if vt.malicious >= 1:
        return 35
    if vt.suspicious >= 1:
        return 15
    return 0


def _level(score: int) -> str:
    if score >= 60:
        return DANGEROUS
    if score >= 25:
        return SUSPICIOUS
    return SAFE


# Türkiye'de reklam SMS'lerinin sonunda genelde "RED yazıp ... numarasına gönderin" gibi bir
# ret seçeneği bulunur. Bunu görürsek mesajın ticari (reklam) bir SMS olduğunu belirtiriz.
OPT_OUT_RE = re.compile(r"\bred\b.{0,30}\b(yaz|gonder)", re.IGNORECASE)


def is_commercial(text: str) -> bool:
    """Mesajda reklam SMS'lerine özgü 'RED yaz ... gönder' ret seçeneği var mı?"""
    return bool(OPT_OUT_RE.search(normalize(text)))


def _build_steps(tactics: list[TacticMatch], urls: list[UrlReport], text: str = "") -> list[str]:
    """Kullanıcıya gösterilecek 'tehdidin anatomisi' açıklaması."""
    steps = []
    if text and is_commercial(text):
        steps.append("**Reklam mesajı:** Mesajın sonunda \"RED yazıp gönder\" gibi bir ret seçeneği var; bu, "
                     "ticari (reklam) SMS'lerde görülür. Reklam her zaman dolandırıcılık değildir. İstemiyorsanız "
                     "bu seçenekle listeden çıkabilir ya da numarayı engelleyebilirsiniz.")
    if is_phishing_combo(tactics, urls):
        steps.append("**Klasik oltalama kalıbı:** Mesajda bir kurum adı, sizden bir şey yapmanızı isteyen bir "
                     "ifade ve bir link bir arada. Dolandırıcılık mesajlarının en yaygın yapısı budur.")
    if tactics:
        for t in tactics:
            words = ", ".join(f"“{k}”" for k in t.keywords)
            steps.append(f"**{t.label}:** Mesajda {words} ifadeleri geçiyor. {t.description}")
    else:
        steps.append("Mesajın metninde bilinen bir manipülasyon taktiği bulunamadı.")

    if not urls:
        steps.append("Mesajda link bulunamadı. Yine de sizden bilgi veya para isteyen mesajlara dikkat edin.")
    for u in urls:
        if u.official:
            steps.append(f"**Resmi adres:** Link kurumun resmi sitesine (**{u.domain}**) gidiyor. "
                         "Bu, mesajın gerçek olma ihtimalini artırır; yine de şifrenizi kimseyle paylaşmayın.")
        if u.resolve_error:
            steps.append(f"**Link kontrolü:** {u.original_url} açılamadı. {u.resolve_error}")
        elif len(u.chain) > 1 and get_domain(u.original_url) != u.domain:
            # Aynı sitenin kendi içindeki yönlendirmesi (http://ptt.gov.tr -> https://www.ptt.gov.tr) sayılmaz
            steps.append(f"**Gizlenmiş hedef:** {u.original_url} linki sizi aslında "
                         f"**{u.domain}** adresine götürüyor ({len(u.chain) - 1} yönlendirme).")
        for text, _ in u.flags:
            steps.append(f"**Link işareti:** {text}")
        if u.vt and u.vt.status == "ok":
            if u.vt.malicious or u.vt.suspicious:
                steps.append(f"**VirusTotal:** {u.vt.total} güvenlik motorundan {u.vt.malicious} tanesi "
                             f"bu linki zararlı, {u.vt.suspicious} tanesi şüpheli olarak işaretledi.")
            else:
                steps.append(f"**VirusTotal:** {u.vt.total} güvenlik motorunun hiçbiri bu linki zararlı bulmadı. "
                             "Bu, linkin kesin güvenli olduğu anlamına gelmez; yeni açılan siteler henüz listelerde olmayabilir.")
        elif u.vt and u.vt.message:
            steps.append(f"**VirusTotal:** {u.vt.message}")
    return steps


MAX_ONLINE_URLS = 3  # İnternetten açılıp VirusTotal'a sorulan en fazla link sayısı


def analyze_message(text: str, dictionary: dict, vt_client=None,
                    resolver=resolve_url, follow_links: bool = True) -> AnalysisResult:
    """Bir SMS metnini baştan sona analiz eder.

    vt_client ve resolver dışarıdan verilebilir; testlerde internete çıkmadan
    sahte (fake) sürümlerini kullanabilmek için böyle yaptık.
    """
    tactics = ThreatAnalyzer(dictionary).analyze(text)
    score = min(sum(t.points for t in tactics), 60)  # Metinden en fazla 60 puan

    reports = []
    for i, url in enumerate(extract_urls(text)):
        # Çok linkli mesajlarda cevap gecikmesin diye sadece ilk birkaç link internetten kontrol edilir
        online = follow_links and i < MAX_ONLINE_URLS
        res = resolver(url) if online else ResolveResult(url, url, [url])
        final = res.final_url
        flags = check_url_flags(url, dictionary)
        if final != url:  # Gerçek adresi de kontrol et (aynı uyarıyı iki kez ekleme)
            seen = {f[0] for f in flags}
            flags += [f for f in check_url_flags(final, dictionary) if f[0] not in seen]
        vt = vt_client.check_url(final) if vt_client and online else None
        reports.append(UrlReport(url, final, get_domain(final), res.chain,
                                 res.error, flags, vt, official=is_official(final, dictionary)))

    url_score = max((sum(p for _, p in r.flags) + _vt_points(r.vt) for r in reports), default=0)
    combo = COMBO_POINTS if is_phishing_combo(tactics, reports) else 0
    # Tüm linkler resmi adreslere gidiyorsa ve VirusTotal'da zararlı çıkmadıysa puanı düşür
    discount = OFFICIAL_DISCOUNT if reports and all(r.official and _vt_points(r.vt) == 0 for r in reports) else 0
    score = max(0, min(score + url_score + combo - discount, 100))
    steps = _build_steps(tactics, reports, text)
    if follow_links and len(reports) > MAX_ONLINE_URLS:
        steps.append(f"**Not:** Mesajda {len(reports)} link var. Hızlı cevap verebilmek için sadece ilk "
                     f"{MAX_ONLINE_URLS} tanesi açılıp VirusTotal'a soruldu; diğerlerinin sadece adresi incelendi.")
    return AnalysisResult(text, tactics, reports, score, _level(score), steps)
