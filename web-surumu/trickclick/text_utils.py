"""Türkçe metinler için yardımcı fonksiyonlar.

Neden gerekli?
- Python'da "İ".lower() sonucu "i̇" (noktalı i + birleşik nokta) olur, "I".lower() ise "i" olur.
  Türkçede ikisi de yanlış. Bu yüzden önce harfleri elle çeviriyoruz.
- Dolandırıcılar bazen Türkçe karakter kullanmaz ("hesabiniz" gibi). Eşleştirmeyi
  sağlam yapmak için hem metni hem sözlük kelimelerini ASCII'ye indiriyoruz.
- Dolandırıcılar filtrelerden kaçmak için kelimeleri bozar: "ş1fre", "aciiiil",
  "b l o k e". deobfuscate_tokens() bunları düzeltir.
"""

import re

# Büyük harfleri Türkçe kurallarına göre küçültmek için
_TR_LOWER_MAP = str.maketrans({"I": "ı", "İ": "i"})

# Türkçe karakterleri sadeleştirmek için (ı -> i, ş -> s ...)
_ASCII_MAP = str.maketrans({
    "ı": "i", "ş": "s", "ğ": "g", "ü": "u", "ö": "o", "ç": "c",
    "â": "a", "î": "i", "û": "u",
})

# Harf yerine kullanılan rakam ve semboller ("leet" yazımı): ş1fre -> sifre
_LEET_MAP = str.maketrans({"0": "o", "1": "i", "3": "e", "4": "a", "5": "s", "7": "t", "@": "a", "$": "s"})

_TOKEN_RE = re.compile(r"[a-z0-9@$]+")
_REPEAT_RE = re.compile(r"([a-z])\1{2,}")  # Aynı harf 3+ kez: "aciiiil"


def turkish_lower(text: str) -> str:
    """Metni Türkçe kurallarına göre küçük harfe çevirir."""
    return text.translate(_TR_LOWER_MAP).lower()


def _fix_token(token: str) -> str:
    """Tek bir kelimedeki bozulmaları düzeltir."""
    has_letter = any(c.isalpha() for c in token)
    if has_letter and any(c in "0134557@$" for c in token):
        token = token.translate(_LEET_MAP)  # Sadece harf + rakam karışık kelimelerde ("24" olduğu gibi kalır)
    token = token.replace("@", "").replace("$", "")
    return _REPEAT_RE.sub(r"\1", token)     # "aciiiil" -> "acil"


def deobfuscate_tokens(tokens: list[str]) -> list[str]:
    """Harfleri tek tek ayrılmış yazımları birleştirir: ["b","l","o","k","e"] -> ["bloke"].

    En az 3 tek harf art arda geliyorsa birleştirilir; böylece "e devlet" gibi
    normal ifadeler bozulmaz.
    """
    result, run = [], []
    for tok in tokens + [""]:  # Sondaki "" son grubu boşaltmak için
        if len(tok) == 1 and tok.isalpha():
            run.append(tok)
            continue
        if len(run) >= 3:
            result.append("".join(run))
        else:
            result.extend(run)
        run = []
        if tok:
            result.append(tok)
    return result


def normalize(text: str) -> str:
    """Metni karşılaştırmaya hazır hâle getirir.

    Örnekler:
        "Hesabınız BLOKE edildi!"  -> "hesabiniz bloke edildi"
        "Ş1FRENİZİ aciiil girin"   -> "sifrenizi acil girin"
        "b.l.o.k.e edildi"          -> "bloke edildi"
    """
    text = turkish_lower(text).translate(_ASCII_MAP)
    tokens = [_fix_token(t) for t in _TOKEN_RE.findall(text)]
    return " ".join(t for t in deobfuscate_tokens(tokens) if t)


def tokenize(text: str) -> list[str]:
    """Normalize edilmiş metni kelimelere böler."""
    return normalize(text).split()
