"""SMS metnindeki psikolojik manipülasyon taktiklerini bulan modül.

Nasıl çalışır?
Sözlükteki her kelimeyi bir Hash Map'e (Python dict) koyuyoruz: kelime -> taktik.
Mesajdaki her kelime için bu dict'e bakmak ortalama O(1) sürer.

Türkçe ekler sorunu: "bloke" kelimesi mesajda "blokeli", "kargo" ise "kargonuz"
olarak geçebilir. Bu yüzden 4 harf ve üstü sözlük kelimelerini "kök" gibi
kullanıyoruz: mesajdaki kelimenin baştan kısaltılmış hâllerine de bakıyoruz.

Ayrıca sözlükte "regex" alanı olan taktikler için (IBAN, para tutarı, telefon)
düzenli ifadelerle kalıp araması yapılır.
"""

import re
from dataclasses import dataclass, field

from .text_utils import normalize

MIN_PREFIX_LEN = 4  # Bundan kısa kelimeler ("ptt", "gib") sadece tam eşleşir


@dataclass
class TacticMatch:
    tactic_id: str
    label: str
    description: str
    weight: int
    keywords: list[str] = field(default_factory=list)  # Mesajda bulunan kelimeler

    @property
    def points(self) -> int:
        """Risk puanına katkı: her ek kelime +5, en fazla ağırlığın 2 katı."""
        return min(self.weight + 5 * (len(self.keywords) - 1), self.weight * 2)


class ThreatAnalyzer:
    """Tehdit sözlüğünü yükler ve metinleri analiz eder."""

    def __init__(self, dictionary: dict):
        self.tactics = dictionary.get("tactics", {})
        self._exact = {}    # kısa kelimeler: tam eşleşme
        self._prefix = {}   # uzun tek kelimeler: kök eşleşmesi
        self._phrases = {}  # birden çok kelimeli ifadeler ("son gün")
        self._patterns = []  # (taktik, kalıp adı, derlenmiş regex)
        # Kök eşleşmesinin yanlış alarm verdiği kelimeler: "para" -> "paragraf", "tutar" -> "tutarlı".
        # Mesajdaki kelime bunlardan biriyle başlıyorsa kök olarak eşleştirilmez.
        self._exceptions = tuple(e for e in (normalize(w) for w in dictionary.get("exceptions", [])) if e)
        self._build_maps()

    def _build_maps(self) -> None:
        for tactic_id, tactic in self.tactics.items():
            for name, pattern in tactic.get("regex", {}).items():
                try:
                    self._patterns.append((tactic_id, name, re.compile(pattern, re.IGNORECASE)))
                except re.error:
                    pass  # Hatalı bir kalıp tüm sistemi bozmasın
            for keyword in tactic.get("keywords", []):
                norm = normalize(keyword)
                if not norm:
                    continue
                entry = (tactic_id, keyword)
                if " " in norm:
                    self._phrases[norm] = entry
                elif len(norm) >= MIN_PREFIX_LEN:
                    self._prefix[norm] = entry
                else:
                    self._exact[norm] = entry

    def _lookup_word(self, word: str):
        """Bir kelimeyi sözlükte arar. Önce en uzun kökü dener."""
        if word in self._exact:
            return self._exact[word]
        if word.startswith(self._exceptions):
            return None
        for end in range(len(word), MIN_PREFIX_LEN - 1, -1):
            hit = self._prefix.get(word[:end])
            if hit:
                return hit
        return None

    def analyze(self, text: str) -> list[TacticMatch]:
        """Metinde bulunan taktikleri, ağırlığı yüksek olandan başlayarak döndürür."""
        words = normalize(text).split()
        found: dict[str, list[str]] = {}

        def add(hit):
            tactic_id, keyword = hit
            bucket = found.setdefault(tactic_id, [])
            if keyword not in bucket:
                bucket.append(keyword)

        # 1) Tek kelimeler
        for word in words:
            hit = self._lookup_word(word)
            if hit:
                add(hit)

        # 2) Çok kelimeli ifadeler ("son gün", "adres güncelle").
        # İfade bir kelime başında başlamalı; son kelimeye ek gelebilir
        # ("adres güncelle" -> "adres güncellemesi").
        padded = " " + " ".join(words)
        for phrase, hit in self._phrases.items():
            if " " + phrase in padded:
                add(hit)

        # 3) Kalıplar (IBAN, para tutarı, telefon). Ham metinde aranır, çünkü
        # normalize() boşlukları ve sembolleri değiştirir.
        for tactic_id, name, regex in self._patterns:
            if regex.search(text):
                add((tactic_id, name))

        matches = []
        for tactic_id, keywords in found.items():
            t = self.tactics[tactic_id]
            matches.append(TacticMatch(
                tactic_id=tactic_id,
                label=t.get("label", tactic_id),
                description=t.get("description", ""),
                weight=int(t.get("weight", 10)),
                keywords=keywords,
            ))
        matches.sort(key=lambda m: m.weight, reverse=True)
        return matches
