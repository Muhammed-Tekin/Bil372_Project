"""Son rapor bölüm 4: ilişkisel şema diyagramları (M, 1 Aralık).
Elmasri tarzı: her tablo bir satır hücre; birincil anahtar altı çizili; yabancı anahtardan
başvurulan anahtara ok. 22 tablo, EER'deki gibi dört parçaya bölünür; başka parçadaki tablolar
kesikli çerçeveyle ve yalnızca başvurulan sütunlarıyla gösterilir.
Kaynak: sql/01_schema.sql (sütunlar, PRIMARY KEY ve REFERENCES). Stil EER diyagramlarıyla aynı.
Kullanım: python sema_draw.py <çıktı_klasörü>"""
import math
import sys
from PIL import Image, ImageDraw, ImageFont

OUT = sys.argv[1]
S = 2
LINE = (195, 194, 183)
ARROW = (120, 118, 108)
TEXT = (11, 11, 11)
MUTED = (110, 108, 100)
FONT = "C:/Windows/Fonts/segoeui.ttf"
BOLD = "C:/Windows/Fonts/segoeuib.ttf"
F_TITLE = ImageFont.truetype(BOLD, 26 * S)
F_NAME = ImageFont.truetype(BOLD, 19 * S)
F_CELL = ImageFont.truetype(FONT, 17 * S)

CELL_H = 40
NAME_W = 230          # tablo adları için sol sütun
X0 = 40 + NAME_W + 20  # hücrelerin başladığı x
LANE = 12             # aynı boşluktaki iki şerit arası


def text_w(s, font):
    bb = ImageDraw.Draw(Image.new("RGB", (1, 1))).textbbox((0, 0), s, font=font)
    return (bb[2] - bb[0]) / S


def figure(name, title, rows, arrows):
    """rows: [(tablo, [(sütun, pk), ...], harici)]; arrows: [((tablo, [sütunlar]), (tablo, [sütunlar]))]"""
    idx = {r[0]: i for i, r in enumerate(rows)}
    # Hücre geometrisi
    cells = {}
    widths = []
    for tname, cols, ext in rows:
        x = X0
        for c, pk in cols:
            w = max(96, text_w(c, F_CELL) + 30)
            cells[(tname, c)] = (x, w)
            x += w
        widths.append(x)
    right = max(widths)

    # Satır aralarındaki şerit ihtiyacı
    gap_slots = {i: 0 for i in range(len(rows) + 1)}   # i: i. satırın ÜSTÜNDEKİ boşluk
    plan = []
    channel = 0
    for (st, scols), (tt, tcols) in arrows:
        s, t = idx[st], idx[tt]
        if abs(s - t) == 1:
            g = max(s, t)                                 # aradaki boşluk
            plan.append(("direct", st, scols, tt, tcols, [(g, gap_slots[g])]))
            gap_slots[g] += 1
        else:
            g1 = s + 1 if t > s else s                    # kaynağın çıkış boşluğu
            g2 = t if t > s else t + 1                    # hedefin giriş boşluğu
            plan.append(("channel", st, scols, tt, tcols, [(g1, gap_slots[g1]), (g2, gap_slots[g2])], channel))
            gap_slots[g1] += 1
            gap_slots[g2] += 1
            channel += 1

    # Satırların y konumu
    top = 90
    gap_h = {g: 30 + LANE * n for g, n in gap_slots.items()}
    ys = []
    y = top + gap_h[0]
    for i in range(len(rows)):
        ys.append(y)
        y += CELL_H + gap_h[i + 1]
    W = int(right + 60 + 16 * max(channel, 1) + 40)
    H = int(y + 20)

    img = Image.new("RGB", (W * S, H * S), "white")
    d = ImageDraw.Draw(img)

    def P(x, y):
        return (x * S, y * S)

    def lane_y(g, k):
        # g. boşluğun içinde k. şerit; boşluk g-1 ve g satırları arasında
        y_top = (ys[g - 1] + CELL_H) if g > 0 else top
        return y_top + 15 + LANE * k

    def poly(pts, color=ARROW):
        d.line([P(*p) for p in pts], fill=color, width=2 * S, joint="curve")

    def arrowhead(x, y, down):
        h, w = 11, 6
        if down:
            pts = [(x, y), (x - w, y - h), (x + w, y - h)]
        else:
            pts = [(x, y), (x - w, y + h), (x + w, y + h)]
        d.polygon([P(*p) for p in pts], fill=ARROW)

    def span_x(tname, cols, offset):
        xs = [cells[(tname, c)][0] + cells[(tname, c)][1] / 2 for c in cols]
        return sum(xs) / len(xs) + offset

    used = {}

    def offset_for(tname, cols, side):
        # Çıkan oklar hücre ortasının sağından, giren oklar solundan: alt alta gelen iki hücrede
        # bir çıkış ile bir giriş aynı çizgiye düşmez
        key = (tname, tuple(cols), side)
        n = used.get(key, 0)
        used[key] = n + 1
        return (12 + 10 * n) if side == "s" else -(12 + 10 * n)

    # Oklar (önce çizilir, hücreler üstüne gelmez çünkü yatay şeritler boşluklarda)
    for p in plan:
        kind, st, scols, tt, tcols, lanes = p[:6]
        s, t = idx[st], idx[tt]
        down = t > s
        sx = span_x(st, scols, offset_for(st, scols, "s"))
        tx = span_x(tt, tcols, offset_for(tt, tcols, "t"))
        sy = ys[s] + CELL_H if down else ys[s]
        ty = ys[t] if down else ys[t] + CELL_H
        if kind == "direct":
            ly = lane_y(*lanes[0])
            poly([(sx, sy), (sx, ly), (tx, ly), (tx, ty)])
        else:
            cx = right + 40 + 16 * p[6]
            l1, l2 = lane_y(*lanes[0]), lane_y(*lanes[1])
            poly([(sx, sy), (sx, l1), (cx, l1), (cx, l2), (tx, l2), (tx, ty)])
        arrowhead(tx, ty, down)
        # Bileşik anahtar: kapsanan hücrelerin altına/üstüne köşeli parantez
        for tname, cols, yy, sign in ((st, scols, sy, 1 if down else -1), (tt, tcols, ty, -1 if down else 1)):
            if len(cols) > 1:
                xa = cells[(tname, cols[0])][0] + 14
                xb = cells[(tname, cols[-1])][0] + cells[(tname, cols[-1])][1] - 14
                by = yy + sign * 6
                poly([(xa, yy), (xa, by), (xb, by), (xb, yy)])

    # Tablolar
    for i, (tname, cols, ext) in enumerate(rows):
        y0 = ys[i]
        bb = d.textbbox((0, 0), tname, font=F_NAME)
        d.text((P(X0 - 20, 0)[0] - (bb[2] - bb[0]), (y0 + CELL_H / 2) * S - (bb[3] - bb[1]) / 2 - bb[1]),
               tname, font=F_NAME, fill=MUTED if ext else TEXT)
        for c, pk in cols:
            x, w = cells[(tname, c)]
            box = [P(x, y0), P(x + w, y0 + CELL_H)]
            d.rectangle(box, fill="white")
            if ext:
                for a, b in (((x, y0), (x + w, y0)), ((x + w, y0), (x + w, y0 + CELL_H)),
                             ((x + w, y0 + CELL_H), (x, y0 + CELL_H)), ((x, y0 + CELL_H), (x, y0))):
                    n = math.hypot(b[0] - a[0], b[1] - a[1])
                    k = max(int(n // 7), 2)
                    for j in range(0, k, 2):
                        t1, t2 = j / k, min((j + 1) / k, 1)
                        d.line([P(a[0] + (b[0] - a[0]) * t1, a[1] + (b[1] - a[1]) * t1),
                                P(a[0] + (b[0] - a[0]) * t2, a[1] + (b[1] - a[1]) * t2)], fill=LINE, width=2 * S)
            else:
                d.rectangle(box, outline=LINE, width=2 * S)
            bb = d.textbbox((0, 0), c, font=F_CELL)
            tw, th = bb[2] - bb[0], bb[3] - bb[1]
            tx = (x + w / 2) * S - tw / 2 - bb[0]
            ty = (y0 + CELL_H / 2) * S - th / 2 - bb[1]
            d.text((tx, ty), c, font=F_CELL, fill=MUTED if ext else TEXT)
            if pk:
                uy = ty + bb[3] + 3 * S
                d.line([(tx + bb[0], uy), (tx + bb[0] + tw, uy)], fill=MUTED if ext else TEXT, width=S)

    d.text(P(42, 24), title, font=F_TITLE, fill=TEXT)
    img.resize((W, H), Image.LANCZOS).save(f"{OUT}/{name}.png")


def T(name, *cols, ext=False):
    """sütun adı '*' ile başlıyorsa birincil anahtar"""
    return (name, [(c.lstrip("*"), c.startswith("*")) for c in cols], ext)


# 1. Kullanıcılar ve arkadaşlık
figure("sema_1_kullanicilar", "Şema 1 · Kullanıcılar ve arkadaşlık", [
    T("users", "*user_id", "username", "email", "password_hash", "country", "birth_date", "created_at",
      "is_active", "user_type"),
    T("players", "*user_id", "wallet_balance", "level"),
    T("publishers", "*user_id", "company_name", "tax_no", "website"),
    T("admins", "*user_id", "permission_level"),
    T("friendships", "*user_a", "*user_b", "requester_id", "status", "since"),
], [
    (("players", ["user_id"]), ("users", ["user_id"])),
    (("publishers", ["user_id"]), ("users", ["user_id"])),
    (("admins", ["user_id"]), ("users", ["user_id"])),
    (("friendships", ["user_a"]), ("players", ["user_id"])),
    (("friendships", ["user_b"]), ("players", ["user_id"])),
])

# 2. Katalog
figure("sema_2_katalog", "Şema 2 · Katalog: ürün, oyun, DLC, tür, indirim, başarım", [
    T("publishers", "*user_id", "…", ext=True),
    T("products", "*product_id", "publisher_id", "title", "description", "base_price", "release_date",
      "age_rating", "product_type", "is_listed"),
    T("discounts", "*discount_id", "product_id", "percent", "start_at", "end_at"),
    T("games", "*product_id", "developer", "min_ram_gb", "storage_gb"),
    T("dlcs", "*product_id", "base_game_id"),
    T("achievements", "*game_id", "*ach_no", "name", "description", "points"),
    T("game_languages", "*game_id", "*language_code"),
    T("game_genres", "*game_id", "*genre_id"),
    T("genres", "*genre_id", "name"),
], [
    (("products", ["publisher_id"]), ("publishers", ["user_id"])),
    (("discounts", ["product_id"]), ("products", ["product_id"])),
    (("games", ["product_id"]), ("products", ["product_id"])),
    (("dlcs", ["product_id"]), ("products", ["product_id"])),
    (("dlcs", ["base_game_id"]), ("games", ["product_id"])),
    (("achievements", ["game_id"]), ("games", ["product_id"])),
    (("game_languages", ["game_id"]), ("games", ["product_id"])),
    (("game_genres", ["game_id"]), ("games", ["product_id"])),
    (("game_genres", ["genre_id"]), ("genres", ["genre_id"])),
])

# 3. Satın alma, cüzdan ve iade
figure("sema_3_satin_alma", "Şema 3 · Satın alma, cüzdan ve iade", [
    T("players", "*user_id", "…", ext=True),
    T("products", "*product_id", "…", ext=True),
    T("orders", "*order_id", "buyer_id", "order_date", "total_amount", "status"),
    T("wallet_transactions", "*tx_id", "player_id", "order_id", "amount", "tx_type", "created_at"),
    T("order_items", "*item_id", "order_id", "product_id", "recipient_id", "unit_price", "discount_pct"),
    T("refunds", "*refund_id", "item_id", "requested_at", "decided_at", "status", "reason", "amount",
      "decided_by"),
    T("admins", "*user_id", "…", ext=True),
], [
    (("orders", ["buyer_id"]), ("players", ["user_id"])),
    (("wallet_transactions", ["player_id"]), ("players", ["user_id"])),
    (("wallet_transactions", ["order_id"]), ("orders", ["order_id"])),
    (("order_items", ["order_id"]), ("orders", ["order_id"])),
    (("order_items", ["product_id"]), ("products", ["product_id"])),
    (("order_items", ["recipient_id"]), ("players", ["user_id"])),
    (("refunds", ["item_id"]), ("order_items", ["item_id"])),
    (("refunds", ["decided_by"]), ("admins", ["user_id"])),
])

# 4. Sahiplik, oynama ve sosyal
figure("sema_4_sahiplik", "Şema 4 · Kütüphane, oynama, başarım, değerlendirme, istek listesi", [
    T("players", "*user_id", "…", ext=True),
    T("products", "*product_id", "…", ext=True),
    T("order_items", "*item_id", "…", ext=True),
    T("library", "*player_id", "*product_id", "item_id", "acquired_at", "source"),
    T("play_sessions", "*session_id", "player_id", "game_id", "start_time", "end_time"),
    T("player_achievements", "*player_id", "*game_id", "*ach_no", "unlocked_at"),
    T("achievements", "*game_id", "*ach_no", "…", ext=True),
    T("games", "*product_id", "…", ext=True),
    T("reviews", "*review_id", "player_id", "game_id", "recommended", "body", "created_at"),
    T("wishlist", "*player_id", "*product_id", "added_at"),
], [
    (("library", ["player_id"]), ("players", ["user_id"])),
    (("library", ["product_id"]), ("products", ["product_id"])),
    (("library", ["item_id"]), ("order_items", ["item_id"])),
    (("play_sessions", ["player_id", "game_id"]), ("library", ["player_id", "product_id"])),
    (("play_sessions", ["game_id"]), ("games", ["product_id"])),
    (("player_achievements", ["player_id", "game_id"]), ("library", ["player_id", "product_id"])),
    (("player_achievements", ["game_id", "ach_no"]), ("achievements", ["game_id", "ach_no"])),
    (("reviews", ["player_id"]), ("players", ["user_id"])),
    (("reviews", ["game_id"]), ("games", ["product_id"])),
    (("wishlist", ["player_id"]), ("players", ["user_id"])),
    (("wishlist", ["product_id"]), ("products", ["product_id"])),
])
print("ok")
