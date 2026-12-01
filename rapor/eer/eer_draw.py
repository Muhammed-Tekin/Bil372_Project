"""Son rapor bölüm 3 için EER güncellemeleri (M, 1 Aralık; docs/09 "Bölüm 3"):
- 4.5 sahiplik diyagramı yeniden çizilir: SAHİP OLUR bir kümeleme kutusunda, SİPARİŞ KALEMİ ile
  SAĞLAR (1:1) ilişkisi (library.item_id).
- 4.3'e BAŞARIM'ın türetilmiş niteliği unlock_pct eklenir (v_achievement_stats, S-11).
- Gösterim anahtarına kümeleme simgesi eklenir.
Girdi: ara raporun (rapor/BIL372_Ara_Rapor.docx) word/media klasöründen çıkarılan image1.png
(gösterim anahtarı) ve image4.png (4.3). Diğer diyagramlar (4.1, 4.2, 4.4) ara rapordakiyle aynıdır.
Kullanım: python eer_draw.py <girdi_klasörü> <çıktı_klasörü>
Orijinal diyagramların stili: beyaz zemin, #C3C2B7 çizgiler, #0B0B0B yazı."""
import math
import sys
from PIL import Image, ImageDraw, ImageFont

SRC, OUT = sys.argv[1], sys.argv[2]
S = 2                                    # süpersampling
LINE = (195, 194, 183)
TEXT = (11, 11, 11)
CARD = (85, 85, 85)
BOX = (150, 148, 138)
W, H = 1344, 1500
FONT = "C:/Windows/Fonts/segoeui.ttf"
BOLD = "C:/Windows/Fonts/segoeuib.ttf"


def f(path, size):
    return ImageFont.truetype(path, size * S)


F_TITLE, F_ENT, F_REL, F_ATTR, F_CARD, F_NOTE = (f(BOLD, 26), f(BOLD, 22), f(BOLD, 17),
                                                f(FONT, 20), f(BOLD, 20), f(FONT, 17))

img = Image.new("RGB", (W * S, H * S), "white")
d = ImageDraw.Draw(img)
LW = 2 * S


def P(x, y):
    return (x * S, y * S)


def line(a, b, dbl=False, dash=False):
    (x1, y1), (x2, y2) = a, b
    if dbl:
        dx, dy = x2 - x1, y2 - y1
        n = math.hypot(dx, dy)
        ox, oy = -dy / n * 3, dx / n * 3
        for s in (1, -1):
            d.line([P(x1 + s * ox, y1 + s * oy), P(x2 + s * ox, y2 + s * oy)], fill=LINE, width=LW)
    elif dash:
        n = math.hypot(x2 - x1, y2 - y1)
        k = int(n // 8)
        for i in range(0, k, 2):
            t1, t2 = i / k, min((i + 1) / k, 1)
            d.line([P(x1 + (x2 - x1) * t1, y1 + (y2 - y1) * t1),
                    P(x1 + (x2 - x1) * t2, y1 + (y2 - y1) * t2)], fill=LINE, width=LW)
    else:
        d.line([P(*a), P(*b)], fill=LINE, width=LW)


def dashed_rect(x0, y0, x1, y1, color=LINE):
    for a, b in (((x0, y0), (x1, y0)), ((x1, y0), (x1, y1)), ((x1, y1), (x0, y1)), ((x0, y1), (x0, y0))):
        n = math.hypot(b[0] - a[0], b[1] - a[1])
        k = int(n // 7)
        for i in range(0, k, 2):
            t1, t2 = i / k, min((i + 1) / k, 1)
            d.line([P(a[0] + (b[0] - a[0]) * t1, a[1] + (b[1] - a[1]) * t1),
                    P(a[0] + (b[0] - a[0]) * t2, a[1] + (b[1] - a[1]) * t2)], fill=color, width=LW)


def text(cx, cy, s, font, color=TEXT, underline=False, dashed_under=False):
    bb = d.textbbox((0, 0), s, font=font)
    w, h = bb[2] - bb[0], bb[3] - bb[1]
    x, y = cx * S - w / 2 - bb[0], cy * S - h / 2 - bb[1]
    d.text((x, y), s, font=font, fill=color)
    if underline or dashed_under:
        uy = y + bb[3] + 3 * S
        if underline:
            d.line([(x, uy), (x + w, uy)], fill=color, width=S)
        else:
            k = int(w // (5 * S))
            for i in range(0, k, 2):
                d.line([(x + w * i / k, uy), (x + w * (i + 1) / k, uy)], fill=color, width=S)
    return w / S


def entity(cx, cy, label, dashed=False, weak=False, w=200, h=64):
    x0, y0, x1, y1 = cx - w / 2, cy - h / 2, cx + w / 2, cy + h / 2
    d.rectangle([P(x0, y0), P(x1, y1)], fill="white")
    if dashed:
        dashed_rect(x0, y0, x1, y1)
        if weak:
            dashed_rect(x0 + 6, y0 + 6, x1 - 6, y1 - 6)
    else:
        d.rounded_rectangle([P(x0, y0), P(x1, y1)], radius=3 * S, outline=LINE, width=LW)
    text(cx, cy, label, F_ENT)


def rel(cx, cy, label, w=230, h=92):
    pts = [P(cx, cy - h / 2), P(cx + w / 2, cy), P(cx, cy + h / 2), P(cx - w / 2, cy)]
    d.polygon(pts, fill="white", outline=LINE)
    d.line(pts + [pts[0]], fill=LINE, width=LW)
    text(cx, cy, label, F_REL)


def attr(cx, cy, label, key=False, derived=False):
    bb = d.textbbox((0, 0), label, font=F_ATTR)
    w = (bb[2] - bb[0]) / S + 44
    h = 46
    box = [P(cx - w / 2, cy - h / 2), P(cx + w / 2, cy + h / 2)]
    d.ellipse(box, fill="white")
    if derived:
        steps = 60
        for i in range(0, steps, 2):
            a1, a2 = 2 * math.pi * i / steps, 2 * math.pi * (i + 1) / steps
            d.line([P(cx + w / 2 * math.cos(a1), cy + h / 2 * math.sin(a1)),
                    P(cx + w / 2 * math.cos(a2), cy + h / 2 * math.sin(a2))], fill=LINE, width=LW)
    else:
        d.ellipse(box, outline=LINE, width=LW)
    text(cx, cy, label, F_ATTR, underline=key)


def card(x, y, s):
    text(x, y, s, F_CARD, color=CARD)


# ---------------------------------------------------------------- 4.5
text(0, 0, "", F_TITLE)
d.text(P(42, 22), "Oyuncu yalnızca sahip olduğu oyunu oynayabilir", font=F_TITLE, fill=TEXT)

# Koordinatlar
OYUNCU = (190, 470)
URUN = (1150, 470)
SAHIP = (672, 470)
KALEM = (672, 125)
SAGLAR = (672, 235)
AGG = (40, 310, 1304, 560)

# Çizgiler (önce çizgiler, sonra şekiller üstüne)
line(KALEM, SAGLAR)
line(SAGLAR, (672, AGG[1]))
line(OYUNCU, SAHIP)
line(SAHIP, URUN)
line(SAHIP, (590, 372))
line(SAHIP, (760, 372))

ISTEK = (672, 660)
ACAR = (672, 800)
BASARIM = (1150, 800)
DEGER = (672, 960)
OYUN = (1150, 960)
OYNAR = (390, 1180)
OYNANIR = (1060, 1180)
OTURUM = (720, 1290)

line(OYUNCU, ISTEK)
line(ISTEK, URUN)
line(ISTEK, (835, 735))
line(OYUNCU, ACAR)
line(ACAR, BASARIM)
line(ACAR, (840, 875))
line(OYUNCU, DEGER)
line(DEGER, OYUN)
line(DEGER, (520, 1060))
line(DEGER, (690, 1070))
line(DEGER, (850, 1060))
line(OYUNCU, OYNAR)
line(OYNAR, OTURUM, dbl=True)
line(OYUN, OYNANIR)
line(OYNANIR, OTURUM, dbl=True)
line(OTURUM, (560, 1400))
line(OTURUM, (740, 1420))
line(OTURUM, (900, 1390))
line(OTURUM, (1010, 1300))

# Kümeleme kutusu
d.rectangle([P(AGG[0], AGG[1]), P(AGG[2], AGG[3])], outline=BOX, width=LW)
text(150, 330, "SAHİPLİK (kümeleme)", F_NOTE, color=CARD)
# Kutunun içinde çizgileri yeniden çiz (kutu üstüne gelmesin diye değil; kutu yalnızca kenar)

entity(*KALEM, "SİPARİŞ KALEMİ", dashed=True, w=250)
rel(*SAGLAR, "SAĞLAR")
card(694, 165, "1")
card(694, 290, "1")

rel(*SAHIP, "SAHİP OLUR")
attr(590, 372, "acquired_at")
attr(760, 372, "source")
card(500, 448, "M")
card(845, 448, "N")
entity(*OYUNCU, "OYUNCU", dashed=True)
entity(*URUN, "ÜRÜN", dashed=True)

rel(*ISTEK, "İSTEK LİSTESİ")
attr(855, 745, "added_at")
card(470, 610, "M")
card(900, 600, "N")

rel(*ACAR, "AÇAR")
attr(865, 885, "unlocked_at")
entity(*BASARIM, "BAŞARIM", dashed=True, weak=True)
card(520, 780, "M")
card(1000, 780, "N")

rel(*DEGER, "DEĞERLENDİRİR", w=270)
attr(510, 1070, "recommended")
attr(690, 1080, "body")
attr(860, 1070, "created_at")
entity(*OYUN, "OYUN", dashed=True)
card(480, 940, "M")
card(1000, 935, "N")

rel(*OYNAR, "OYNAR", w=180, h=86)
rel(*OYNANIR, "OYNANIR", w=180, h=86)
entity(*OTURUM, "OTURUM")
card(175, 560 + 30, "1")
card(560, 1300, "N")
card(1165, 1060, "1")
card(870, 1250, "N")
attr(545, 1405, "session_id", key=True)
attr(740, 1430, "start_time")
attr(905, 1395, "end_time")
attr(1040, 1310, "duration", derived=True)

img.resize((W, H), Image.LANCZOS).save(OUT + "/eer_4_5_sahiplik.png")

# ---------------------------------------------------------------- 4.3: unlock_pct
base = Image.open(SRC + "/image4.png").convert("RGB")
bw, bh = base.size
img2 = Image.new("RGB", (bw * S, bh * S), "white")
img2.paste(base.resize((bw * S, bh * S), Image.LANCZOS))
d = ImageDraw.Draw(img2)
# BAŞARIM kutusunun sağ alt köşesinden (1088, 820) yeni niteliğe
line((1088, 785), (1200, 758))
attr(1225, 752, "unlock_pct", derived=True)
img2.resize((bw, bh), Image.LANCZOS).save(OUT + "/eer_4_3_oyun_basarim.png")

# ---------------------------------------------------------------- gösterim anahtarı: kümeleme
base = Image.open(SRC + "/image1.png").convert("RGB")
bw, bh = base.size
nh = bh + 170
img3 = Image.new("RGB", (bw * S, nh * S), "white")
img3.paste(base.resize((bw * S, bh * S), Image.LANCZOS))
d = ImageDraw.Draw(img3)
y = bh + 40
d.rectangle([P(60, y - 40), P(330, y + 50)], outline=BOX, width=LW)
rel(195, y + 5, "SAHİP OLUR", w=200, h=70)
text(195, y + 85, "Kümeleme (aggregation)", f(FONT, 20), color=CARD)
img3.resize((bw, nh), Image.LANCZOS).save(OUT + "/eer_gosterim_anahtari.png")
print("ok")
