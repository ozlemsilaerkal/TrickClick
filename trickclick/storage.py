"""Verileri JSON dosyalarında saklayan modül.

Projeyi basit tutmak için veritabanı yerine data/ klasöründeki JSON dosyalarını
kullanıyoruz:
  - threat_dictionary.json : tehdit sözlüğü (admin sayfasından düzenlenir)
  - reports.json           : kullanıcıların "bu sonuç yanlış" bildirimleri
  - stats.json             : basit kullanım istatistikleri
  - settings.json          : görünüm ayarları (admin panelindeki "Görünüm" sekmesi)
"""

import json
import os
import threading
import time
from contextlib import contextmanager
from datetime import date, datetime
from pathlib import Path

DATA_DIR = Path(__file__).resolve().parent.parent / "data"
DICTIONARY_FILE = DATA_DIR / "threat_dictionary.json"
REPORTS_FILE = DATA_DIR / "reports.json"
STATS_FILE = DATA_DIR / "stats.json"
SETTINGS_FILE = DATA_DIR / "settings.json"

# Görünüm ayarlarının varsayılan değerleri. Admin panelinden değiştirilebilir;
# değişiklikler settings.json dosyasına yazılır.
DEFAULT_SETTINGS = {
    "logo_align": "center",      # center / left / right
    "text_size": 64,             # "TrickClick" yazısının boyutu (piksel)
    "icon_scale": 1.05,          # İkon yüksekliği = yazı boyutu x bu sayı
    "color_dark": "#890F36",     # "Trick" yazısı (bordo)
    "color_accent": "#E14376",   # "Click" yazısı (ahududu)
    "tagline": "Think before you click.",
    "show_examples": False,      # Örnek mesaj butonları görünsün mü?
}


LOCK_TIMEOUT = 5   # Kilidi en fazla bu kadar saniye bekle
LOCK_STALE = 30    # Bundan eski kilit dosyası, çöken bir programdan kalmıştır; silinir


@contextmanager
def _locked(path: Path):
    """Aynı dosyayı aynı anda iki programın (web sitesi ve api.py) değiştirmesini engeller.

    "oku -> değiştir -> yaz" adımları arasında başka biri dosyaya yazarsa bir kayıt
    kaybolabilir. Bunu önlemek için dosyanın yanında bir .lock dosyası oluşturuyoruz;
    bu dosya varken diğer program bekler.
    """
    path.parent.mkdir(parents=True, exist_ok=True)
    lock = path.with_name(path.name + ".lock")
    deadline = time.monotonic() + LOCK_TIMEOUT
    while True:
        try:
            os.close(os.open(lock, os.O_CREAT | os.O_EXCL | os.O_WRONLY))
            break
        except (FileExistsError, PermissionError):
            # PermissionError: Windows'ta kilit dosyası o an başka biri tarafından siliniyorsa gelir
            try:
                if time.time() - lock.stat().st_mtime > LOCK_STALE:
                    lock.unlink(missing_ok=True)
                    continue
            except OSError:
                pass  # Kilit dosyası bu arada silindi veya erişilemiyor: biraz bekleyip tekrar dene
            if time.monotonic() > deadline:
                raise TimeoutError(f"{path.name} dosyası başka bir işlem tarafından kullanılıyor.")
            time.sleep(0.05)
    try:
        yield
    finally:
        lock.unlink(missing_ok=True)


def _read(path: Path, default):
    try:
        return json.loads(path.read_text(encoding="utf-8"))
    except (FileNotFoundError, json.JSONDecodeError):
        return default


def _write(path: Path, data) -> None:
    path.parent.mkdir(parents=True, exist_ok=True)
    # Her yazma kendi geçici dosyasını kullanır; iki program aynı .tmp dosyasına yazmasın
    tmp = path.with_name(f"{path.name}.{os.getpid()}.{threading.get_ident()}.tmp")
    # newline="\n": Windows'ta da satır sonları değişmesin (git'te tüm dosya değişmiş görünmesin)
    tmp.write_text(json.dumps(data, ensure_ascii=False, indent=2), encoding="utf-8", newline="\n")
    for attempt in range(20):
        try:
            tmp.replace(path)  # Yazma yarıda kalırsa dosya bozulmasın diye
            return
        except PermissionError:  # Windows: dosya o an başka biri tarafından okunuyor
            if attempt == 19:
                tmp.unlink(missing_ok=True)
                raise
            time.sleep(0.05)


# --- Sözlük ---
def load_dictionary(path: Path = DICTIONARY_FILE) -> dict:
    return _read(path, {"tactics": {}})


def save_dictionary(data: dict, path: Path = DICTIONARY_FILE) -> None:
    _write(path, data)


# --- Bildirimler ---
def add_report(text: str, level: str, comment: str = "", path: Path = REPORTS_FILE) -> None:
    with _locked(path):
        reports = _read(path, [])
        reports.append({
            "id": max((r["id"] for r in reports), default=0) + 1,
            "time": datetime.now().strftime("%Y-%m-%d %H:%M"),
            "message": text,
            "system_result": level,
            "comment": comment,
            "reviewed": False,
        })
        _write(path, reports)


def load_reports(path: Path = REPORTS_FILE) -> list[dict]:
    return _read(path, [])


def mark_reviewed(report_id: int, path: Path = REPORTS_FILE) -> None:
    with _locked(path):
        reports = _read(path, [])
        for r in reports:
            if r["id"] == report_id:
                r["reviewed"] = True
        _write(path, reports)


# --- İstatistik ---
def record_analysis(level: str, path: Path = STATS_FILE) -> None:
    with _locked(path):
        stats = _read(path, {"total": 0, "by_level": {}, "by_day": {}})
        today = date.today().isoformat()
        stats["total"] += 1
        stats["by_level"][level] = stats["by_level"].get(level, 0) + 1
        stats["by_day"][today] = stats["by_day"].get(today, 0) + 1
        _write(path, stats)


def load_stats(path: Path = STATS_FILE) -> dict:
    return _read(path, {"total": 0, "by_level": {}, "by_day": {}})


# --- Görünüm ayarları ---
def load_settings(path: Path = SETTINGS_FILE) -> dict:
    """Kayıtlı ayarları varsayılanlarla birleştirerek döndürür."""
    saved = _read(path, {})
    return {**DEFAULT_SETTINGS, **{k: v for k, v in saved.items() if k in DEFAULT_SETTINGS}}


def save_settings(settings: dict, path: Path = SETTINGS_FILE) -> None:
    _write(path, {k: settings[k] for k in DEFAULT_SETTINGS if k in settings})
