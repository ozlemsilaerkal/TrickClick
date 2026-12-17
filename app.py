"""TrickClick web arayüzü (Streamlit).

Çalıştırmak için:  streamlit run app.py
İki sayfa var (soldaki menüden seçilir):
  - Mesaj Analizi  : herkese açık, Regular User rolü
  - Yönetim Paneli : şifreyle girilir, Administrator rolü
"""

import base64
import hmac
import os
from datetime import date
from pathlib import Path

import pandas as pd
import streamlit as st
from dotenv import load_dotenv

from trickclick import storage
from trickclick.analyzer import DANGEROUS, LEVEL_LABELS, SUSPICIOUS, analyze_message
from trickclick.tips import TIPS_AFTER, TIPS_BEFORE, TIPS_SOURCE
from trickclick.virustotal_client import VirusTotalClient

load_dotenv()

ICON_PATH = Path(__file__).parent / "assets" / "cursor.png"  # Başka bir ikon için bu dosyayı değiştirin
MUTED = "#6B5A61"  # Slogan ve açıklama yazılarının rengi
DEFAULT_ADMIN_PASSWORD = "degistir-beni"  # .env.example'daki örnek şifre; kullanılırsa uyarı gösterilir

# Logo boyutu, rengi, hizası ve slogan Yönetim Paneli > Görünüm sekmesinden değiştirilir
# (data/settings.json). Varsayılan değerler trickclick/storage.py içindeki DEFAULT_SETTINGS'te.
settings = storage.load_settings()

st.set_page_config(page_title="TrickClick", page_icon=str(ICON_PATH) if ICON_PATH.exists() else "🖱️", layout="centered")

EXAMPLES = {
    "Sahte kargo": "PTT: Kargonuz teslim edilemedi. Adres güncellemesi için 24 saat içinde "
                   "ptt-teslimat-guncelle.example/takip adresine tıklayın.",
    "Sahte banka": "HESABINIZ BLOKE EDİLDİ! Şüpheli işlem tespit edildi. Şifrenizi hemen doğrulayın: "
                   "garanti-guvenlik.example",
    "Merak tuzağı": "Fotoğrafların paylaşıldı, bu sen misin? 😳 sana-ozel-foto.example/bak",
    "Normal mesaj": "Annecim akşam 7 gibi evde olurum, ekmek alayım mı?",
}


@st.cache_resource
def get_vt_client() -> VirusTotalClient:
    """Tek bir istemci oluşturup saklıyoruz; böylece önbellek (cache) korunur."""
    return VirusTotalClient(os.getenv("VIRUSTOTAL_API_KEY"))


@st.cache_data
def icon_base64() -> str:
    """İkonu sayfaya gömebilmek için base64 metne çevirir. Dosya yoksa boş döner."""
    if not ICON_PATH.exists():
        return ""
    return base64.b64encode(ICON_PATH.read_bytes()).decode()


def logo(s: dict | None = None):
    """Logoyu çizer. Stiller satır içinde (inline) verildiği için Streamlit'in
    kendi yazı stilleri bunları ezemez; ikon da yazı boyutuyla orantılı büyür."""
    s = s or settings
    size = int(s["text_size"])
    icon_h = round(size * float(s["icon_scale"]))
    word = f"font-size:{size}px;font-weight:800;line-height:1.1"
    data = icon_base64()
    icon = (f'<img src="data:image/png;base64,{data}" alt="TrickClick ikonu" '
            f'style="height:{icon_h}px;vertical-align:bottom;margin-left:{max(4, size // 8)}px">') if data else ""
    st.markdown(
        f'<div style="text-align:{s["logo_align"]};margin-bottom:1rem">'
        f'<p style="margin:0;{word}">'
        f'<span style="{word};color:{s["color_dark"]}">Trick</span>'
        f'<span style="{word};color:{s["color_accent"]}">Click</span>{icon}</p>'
        f'<p style="margin:0.2rem 0 0;color:{MUTED};font-style:italic;font-size:{max(16, size // 3.4):.0f}px">'
        f'{s["tagline"]}</p></div>',
        unsafe_allow_html=True)


def show_tips(level: str):
    """Sonucun altında 'Ne yapmalısınız?' önerilerini gösterir.
    Şüpheli veya tehlikeli sonuçta açık, güvenli sonuçta kapalı gelir."""
    with st.expander("🛡️ Kendinizi nasıl korursunuz?", expanded=(level != "safe")):
        st.markdown("**Tıklamadan önce:**\n" + "\n".join(f"- {t}" for t in TIPS_BEFORE))
        st.markdown("**Linke tıkladıysanız:**\n" + "\n".join(f"- {t}" for t in TIPS_AFTER))
        st.markdown("Unutmayın: Dolandırıcılar genellikle **korku, merak ve acele** duygularını kullanır.")
        st.caption(TIPS_SOURCE)


# ---------------------------------------------------------------- Analiz sayfası
def show_result(result):
    label = f"{LEVEL_LABELS[result.level]}  ·  Risk puanı: {result.score}/100"
    if result.level == DANGEROUS:
        st.error(f"🚨 **{label}**  \nBu mesaj büyük ihtimalle bir dolandırıcılık girişimi. Linke tıklamayın.")
    elif result.level == SUSPICIOUS:
        st.warning(f"⚠️ **{label}**  \nBu mesajda dolandırıcılık işaretleri var. Dikkatli olun.")
    else:
        st.success(f"✅ **{label}**  \nBelirgin bir tehdit bulunamadı. Yine de bilgi isteyen mesajlara dikkat edin.")
    st.progress(result.score / 100)

    st.subheader("Özet")
    rows = []
    for t in result.tactics:
        rows.append({"Kontrol": "Tespit edilen taktik", "Sonuç": f"{t.label} ({', '.join(t.keywords)})"})
    for u in result.urls:
        if u.final_url != u.original_url:
            rows.append({"Kontrol": "Gizlenmiş hedef", "Sonuç": u.domain})
        else:
            rows.append({"Kontrol": "Link", "Sonuç": u.domain})
        if u.vt and u.vt.status == "ok":
            rows.append({"Kontrol": "VirusTotal",
                         "Sonuç": f"{u.vt.malicious} zararlı, {u.vt.suspicious} şüpheli / {u.vt.total} motor"})
        elif u.vt:
            rows.append({"Kontrol": "VirusTotal", "Sonuç": u.vt.message})
    if not rows:
        rows.append({"Kontrol": "Genel", "Sonuç": "Taktik veya link bulunamadı"})
    st.table(pd.DataFrame(rows))

    st.subheader("Bu mesaj neden böyle değerlendirildi?")
    for i, step in enumerate(result.steps, 1):
        st.markdown(f"{i}. {step}")

    show_tips(result.level)

    for u in result.urls:
        with st.expander(f"🔗 Link ayrıntıları: {u.original_url}"):
            if len(u.chain) > 1:
                st.markdown("**Yönlendirme zinciri:**")
                for hop in u.chain:
                    st.code(hop, language=None)
            st.markdown(f"**Son adres:** `{u.final_url}`")
            if u.vt and u.vt.engines:
                st.markdown("**Zararlı diyen motorlar:** " + ", ".join(u.vt.engines[:15]))
            if u.vt and u.vt.permalink:
                st.markdown(f"[VirusTotal raporunu aç]({u.vt.permalink})")


def analysis_page():
    logo()
    st.write("Şüphelendiğiniz SMS'i aşağıya yapıştırın. TrickClick linki sizin yerinize kontrol eder "
             "ve mesajdaki tuzakları adım adım açıklar.")

    # Örnek mesajlar sadece Görünüm sekmesinden açılırsa görünür (demo için)
    if settings["show_examples"]:
        with st.expander("Örnek mesaj dene"):
            cols = st.columns(len(EXAMPLES))
            for col, (name, text) in zip(cols, EXAMPLES.items()):
                if col.button(name, use_container_width=True):
                    st.session_state.sms = text

    text = st.text_area("SMS metni", key="sms", height=130,
                        placeholder="Örnek: Kargonuz teslim edilemedi, adres güncellemesi için bit.ly/... adresine tıklayın")
    follow = st.checkbox("Linkleri aç ve VirusTotal ile kontrol et", value=True,
                         help="Kapatırsanız sadece mesaj metni ve link adresi incelenir (internete bağlanılmaz).")

    if st.button("🔍 Analiz Et", type="primary", use_container_width=True):
        if not text.strip():
            st.info("Lütfen önce bir mesaj yapıştırın.")
        else:
            with st.spinner("Mesaj inceleniyor, linkler kontrol ediliyor..."):
                result = analyze_message(text, storage.load_dictionary(),
                                         vt_client=get_vt_client() if follow else None,
                                         follow_links=follow)
            storage.record_analysis(result.level)
            st.session_state.result = result
            st.session_state.reported = False

    # Sonucu session_state'te tutuyoruz; "yanlış" butonuna basınca sayfa
    # yeniden çalışsa bile sonuç kaybolmasın diye.
    result = st.session_state.get("result")
    if result:
        st.divider()
        show_result(result)
        st.divider()
        if st.session_state.get("reported"):
            st.success("Teşekkürler! Bildiriminiz yöneticilere iletildi.")
        else:
            with st.expander("Bu sonuç yanlış mı? Bize bildirin"):
                comment = st.text_input("Kısa bir açıklama (isteğe bağlı)")
                if st.button("Bildir"):
                    storage.add_report(result.text, result.level, comment)
                    st.session_state.reported = True
                    st.rerun()


# ---------------------------------------------------------------- Yönetim paneli
def admin_login() -> bool:
    password = os.getenv("ADMIN_PASSWORD")
    if not password:
        st.warning("Yönetim paneli için .env dosyasında ADMIN_PASSWORD tanımlanmalı.")
        return False
    if password == DEFAULT_ADMIN_PASSWORD:
        st.warning("Yönetici şifresi hâlâ .env.example'daki örnek şifre. Lütfen .env dosyasında "
                   "ADMIN_PASSWORD değerini değiştirin.")
    if st.session_state.get("is_admin"):
        return True
    entered = st.text_input("Yönetici şifresi", type="password")
    if st.button("Giriş"):
        # compare_digest: karşılaştırma süresinden şifre tahmin edilemesin diye
        if hmac.compare_digest(entered.encode(), password.encode()):
            st.session_state.is_admin = True
            st.rerun()
        else:
            st.error("Şifre yanlış.")
    return False


def dictionary_tab():
    data = storage.load_dictionary()
    tactics = data.get("tactics", {})
    st.write("Her satıra bir kelime veya ifade yazın. Türkçe karakter kullanabilirsiniz; "
             "sistem eşleştirirken büyük/küçük harf ve Türkçe karakter farkını yok sayar.")
    tactic_id = st.selectbox("Taktik", list(tactics), format_func=lambda k: tactics[k]["label"])
    tactic = tactics[tactic_id]

    keywords = st.text_area("Kelimeler", "\n".join(tactic.get("keywords", [])), height=260)
    weight = st.slider("Puan ağırlığı", 5, 30, int(tactic.get("weight", 15)), step=5)
    description = st.text_area("Kullanıcıya gösterilecek açıklama", tactic.get("description", ""))

    if st.button("💾 Kaydet", type="primary"):
        tactic["keywords"] = [k.strip() for k in keywords.splitlines() if k.strip()]
        tactic["weight"] = weight
        tactic["description"] = description.strip()
        storage.save_dictionary(data)
        st.success(f"'{tactic['label']}' güncellendi ({len(tactic['keywords'])} kelime).")

    with st.expander("🚫 İstisnalar (yanlış alarm veren kelimeler)"):
        st.write("Sözlükteki kelimeler ek almış hâlleriyle de eşleşir: \"para\" kelimesi \"paranız\"ı da yakalar. "
                 "Ama bu yüzden \"paragraf\" gibi masum kelimeler de yakalanabilir. Buraya yazılan bir kelimeyle "
                 "başlayan sözcükler eşleştirilmez. Her satıra bir kelime yazın.")
        exceptions = st.text_area("İstisna kelimeler", "\n".join(data.get("exceptions", [])), height=200)
        if st.button("💾 İstisnaları kaydet"):
            data["exceptions"] = [e.strip() for e in exceptions.splitlines() if e.strip()]
            storage.save_dictionary(data)
            st.success(f"İstisna listesi güncellendi ({len(data['exceptions'])} kelime).")


def reports_tab():
    reports = storage.load_reports()
    open_reports = [r for r in reports if not r["reviewed"]]
    st.write(f"Bekleyen bildirim: **{len(open_reports)}**  ·  Toplam: {len(reports)}")
    if not open_reports:
        st.info("İncelenecek bildirim yok.")
    for r in reversed(open_reports):
        with st.container(border=True):
            st.markdown(f"**#{r['id']}** · {r['time']} · Sistem sonucu: **{LEVEL_LABELS.get(r['system_result'], r['system_result'])}**")
            st.code(r["message"], language=None)
            if r["comment"]:
                st.markdown(f"Kullanıcı yorumu: _{r['comment']}_")
            if st.button("İncelendi olarak işaretle", key=f"rev{r['id']}"):
                storage.mark_reviewed(r["id"])
                st.rerun()


def status_tab():
    vt = get_vt_client()
    stats = storage.load_stats()
    c1, c2, c3 = st.columns(3)
    c1.metric("Toplam analiz", stats["total"])
    c2.metric("Bugün", stats["by_day"].get(date.today().isoformat(), 0))
    c3.metric("VirusTotal isteği (bu oturum)", vt.calls_made)

    st.markdown("**Sonuç dağılımı**")
    by_level = {LEVEL_LABELS[k]: stats["by_level"].get(k, 0) for k in LEVEL_LABELS}
    st.bar_chart(pd.Series(by_level))

    if vt.enabled:
        st.success("VirusTotal API anahtarı tanımlı.")
    else:
        st.error("VirusTotal API anahtarı tanımlı değil. .env dosyasına VIRUSTOTAL_API_KEY ekleyin.")
    st.caption("Ücretsiz VirusTotal anahtarının dakikalık ve günlük istek sınırı vardır. "
               "Aynı link tekrar sorulduğunda sonuç önbellekten gelir.")


ALIGN_LABELS = {"center": "Ortada", "left": "Solda", "right": "Sağda"}


def appearance_tab():
    """Logo ve sayfa görünümü ayarları. Değişiklikler önizlemede hemen görünür,
    'Kaydet'e basınca herkes için geçerli olur."""
    st.write("Ayarları değiştirince aşağıdaki önizleme hemen güncellenir. "
             "Beğendiğinizde **Kaydet**'e basın.")
    s = dict(settings)
    c1, c2 = st.columns(2)
    s["text_size"] = c1.slider("“TrickClick” yazı boyutu (px)", 32, 120, int(s["text_size"]), step=2)
    s["icon_scale"] = c2.slider("İkon boyutu (yazıya oranı)", 0.5, 1.6, float(s["icon_scale"]), step=0.05,
                                help="İkon, yazıyla birlikte büyür. 1.0 = yazı ile aynı yükseklik.")
    s["logo_align"] = st.radio("Logo konumu", list(ALIGN_LABELS), horizontal=True,
                               index=list(ALIGN_LABELS).index(s["logo_align"]),
                               format_func=ALIGN_LABELS.get)
    c3, c4 = st.columns(2)
    s["color_dark"] = c3.color_picker("“Trick” rengi", s["color_dark"])
    s["color_accent"] = c4.color_picker("“Click” rengi", s["color_accent"])
    s["tagline"] = st.text_input("Slogan", s["tagline"])
    s["show_examples"] = st.toggle("Analiz sayfasında örnek mesaj butonlarını göster (demo için)",
                                   value=bool(s["show_examples"]))

    st.markdown("**Önizleme**")
    with st.container(border=True):
        logo(s)

    b1, b2 = st.columns(2)
    if b1.button("💾 Kaydet", type="primary", use_container_width=True, key="save_look"):
        storage.save_settings(s)
        st.success("Görünüm kaydedildi.")
        st.rerun()
    if b2.button("Varsayılana dön", use_container_width=True):
        storage.save_settings(storage.DEFAULT_SETTINGS)
        st.rerun()


def admin_page():
    logo()
    st.header("Yönetim Paneli")
    if not admin_login():
        return
    tab1, tab2, tab3, tab4 = st.tabs(["📖 Tehdit Sözlüğü", "📨 Bildirimler", "📊 Sistem Durumu", "🎨 Görünüm"])
    with tab1:
        dictionary_tab()
    with tab2:
        reports_tab()
    with tab3:
        status_tab()
    with tab4:
        appearance_tab()
    if st.button("Çıkış yap"):
        st.session_state.is_admin = False
        st.rerun()


# ---------------------------------------------------------------- Menü
page = st.sidebar.radio("Sayfa", ["Mesaj Analizi", "Yönetim Paneli"])
st.sidebar.markdown("---")
st.sidebar.caption("TrickClick · QuadCore\nSE 2001 Software Engineering Concepts")
if page == "Mesaj Analizi":
    analysis_page()
else:
    admin_page()
