"""
BİL372 Dijital Oyun Mağazası — sentetik veri üretici.

Spesifikasyon: docs/13-veri-uretimi.md
Kullanım (proje kök klasöründe):
    python data-gen/generate.py --out data-gen/out --scale 1.0
    python data-gen/generate.py --out data-gen/out --scale 0.025   # küçük deneme verisi

Dış kütüphane kullanmaz (TK-15): isimler bu dosyadaki sabit listelerden üretilir.
Aynı komut her bilgisayarda aynı CSV'leri üretir (seed 372).

Dosya iki bölümdür; iki kişi aynı dosyada çalıştığı için her üye yalnızca kendi
bölümünü değiştirir:
    Bölüm 1 (T): adım 1–9  — kullanıcılar, katalog, indirimler, başarımlar,
                             arkadaşlıklar, siparişler, kütüphane, cüzdan, iadeler
    Bölüm 2 (M): adım 10–12 — oturumlar, oyuncu başarımları, değerlendirmeler,
                              istek listesi
"""

import argparse
import bisect
import csv
import os
import random
import unicodedata
from datetime import date, datetime, timedelta
from decimal import Decimal, ROUND_HALF_UP

SEED = 372
REFERENCE_NOW = datetime(2026, 11, 15, 0, 0, 0)
START = datetime(2024, 1, 1, 0, 0, 0)
USERS_CREATED_END = datetime(2026, 9, 30, 23, 59, 59)

# Ölçek 1.0'daki hedef sayılar (docs/13, "Hedef satır sayıları")
N_ADMINS = 5
N_PUBLISHERS = 100
N_PLAYERS = 20_000
N_GAMES = 1_500
N_DLCS = 2_500
N_FRIENDSHIPS = 40_000
N_ORDERS = 100_000
N_RANDOM_DEPOSITS_TARGET = 160_000   # toplam DEPOSIT hedefi (zorunlu + rastgele)
REFUND_RATE = 0.025
GIFT_RATE = 0.10                     # hedef: kalemlerin ~%10'u hediye
GIFT_PROB_WITH_FRIENDS = 0.22        # arkadaşı olan alıcıda hediye olasılığı (hedefe göre ayarlandı)
FREE_GAME_RATE = 0.05
UNLISTED_RATE = 0.03
DISCOUNT_SALES_BOOST = 3             # indirim dönemlerinde satış olasılığı çarpanı

CENT = Decimal("0.01")


# ----------------------------------------------------------------------------
# Ortak yardımcılar
# ----------------------------------------------------------------------------

def money(value):
    """PostgreSQL round(numeric, 2) ile aynı yuvarlama (yarım yukarı)."""
    return Decimal(value).quantize(CENT, rounding=ROUND_HALF_UP)


def rand_dt(start, end):
    """[start, end] aralığında saniye hassasiyetinde rastgele zaman."""
    span = int((end - start).total_seconds())
    if span <= 0:
        return start
    return start + timedelta(seconds=random.randint(0, span))


def ascii_slug(text):
    """Türkçe karakterleri ASCII'ye çevirir; kullanıcı adı ve e-posta için."""
    text = text.replace("ı", "i").replace("İ", "I")
    text = unicodedata.normalize("NFKD", text).encode("ascii", "ignore").decode()
    return "".join(ch for ch in text.lower() if ch.isalnum())


def zipf_weights(n, s=1.0):
    """Çarpık dağılım ağırlıkları: 1, 1/2^s, 1/3^s, ..."""
    return [1.0 / ((i + 1) ** s) for i in range(n)]


class WeightedPicker:
    """Ağırlıklı rastgele seçimi kümülatif dizi ve ikili aramayla hızlı yapar."""

    def __init__(self, items, weights):
        self.items = list(items)
        self.cum = []
        total = 0.0
        for w in weights:
            total += w
            self.cum.append(total)
        self.total = total

    def pick(self):
        r = random.random() * self.total
        return self.items[bisect.bisect_right(self.cum, r)]


# ----------------------------------------------------------------------------
# Sabit isim listeleri (TK-15)
# ----------------------------------------------------------------------------

FIRST_NAMES = [
    "Ahmet", "Mehmet", "Mustafa", "Ali", "Hüseyin", "Hasan", "İbrahim", "Murat", "Emre", "Burak",
    "Can", "Cem", "Deniz", "Efe", "Kaan", "Kerem", "Mert", "Ozan", "Onur", "Serkan",
    "Ayşe", "Fatma", "Zeynep", "Elif", "Merve", "Selin", "Büşra", "Esra", "Ece", "İrem",
    "Melis", "Ceren", "Derya", "Gizem", "Nazlı", "Sude", "Yağmur", "Ebru", "Dilara", "Aslı",
    "Lukas", "Leon", "Felix", "Anna", "Lena", "James", "Oliver", "Emma", "Olivia", "Noah",
    "Liam", "Sophie", "Lucas", "Hugo", "Chloe", "Daan", "Sem", "Nigar", "Elvin", "Aysel",
]

LAST_NAMES = [
    "Yılmaz", "Kaya", "Demir", "Şahin", "Çelik", "Yıldız", "Yıldırım", "Öztürk", "Aydın", "Özdemir",
    "Arslan", "Doğan", "Kılıç", "Aslan", "Çetin", "Kara", "Koç", "Kurt", "Özkan", "Şimşek",
    "Polat", "Erdoğan", "Güneş", "Acar", "Tekin", "Aksoy", "Bulut", "Türk", "Korkmaz", "Uçar",
    "Müller", "Schmidt", "Weber", "Smith", "Jones", "Brown", "Taylor", "Martin", "Bernard", "Dubois",
    "Jansen", "Visser", "Bakker", "Mammadov", "Aliyev", "Hasanov",
]

GAMER_WORDS = [
    "shadow", "wolf", "dragon", "ninja", "pixel", "storm", "ghost", "titan", "falcon", "viper",
    "kurt", "kartal", "yildiz", "aslan", "simsek", "ates", "buz", "golge", "demir", "kaplan",
]

COMPANY_PREFIX = [
    "Anadolu", "Boğaziçi", "Kapadokya", "Ege", "Toros", "Galata", "Pera", "Truva", "Efes", "Nemrut",
    "Northwind", "Bluefin", "Red Owl", "Ironclad", "Silver Fox", "Starfall", "Moonlit", "Brightforge",
    "Deepwater", "Thunderhead", "Pixel Forge", "Lumen", "Arcadia", "Nova", "Vertex",
]
COMPANY_SUFFIX = [
    "Games", "Studios", "Interactive", "Oyun", "Entertainment", "Yazılım", "Digital", "Works",
]

TITLE_ADJ = [
    "Karanlık", "Son", "Kayıp", "Demir", "Gölge", "Kızıl", "Sessiz", "Ebedi", "Kadim", "Unutulmuş",
    "Dark", "Last", "Lost", "Iron", "Shadow", "Crimson", "Silent", "Eternal", "Ancient", "Hollow",
    "Frozen", "Burning", "Hidden", "Wild", "Broken", "Golden", "Neon", "Savage", "Endless", "Fallen",
]
TITLE_NOUN = [
    "Krallık", "Diyar", "Kale", "Orman", "Yolculuk", "Efsane", "Savaşçı", "Ada", "Şehir", "Yıldız",
    "Kingdom", "Realm", "Fortress", "Forest", "Journey", "Legend", "Warrior", "Island", "City", "Star",
    "Frontier", "Horizon", "Empire", "Dungeon", "Galaxy", "Arena", "Harbor", "Citadel", "Valley", "Tide",
]
TITLE_TAIL = [
    "", "", "", " Online", " Tactics", " Racing", " Chronicles", " Rising", " Origins", " Remastered",
    ": Uyanış", ": Dönüş", ": Son Savaş", " Simulator", " Legends", " Survival",
]
DLC_WORDS = [
    "Sezon Bileti", "Genişleme Paketi", "Kostüm Paketi", "Harita Paketi", "Hikâye Bölümü",
    "Soundtrack", "Deluxe Upgrade", "Season Pass", "Expansion", "Cosmetic Pack", "Map Pack",
    "Story Chapter", "Weapon Pack", "Character Pack", "Bonus Missions",
]
ACH_ADJ = [
    "İlk", "Usta", "Efsanevi", "Hızlı", "Sabırlı", "Cesur", "Gizli", "Yenilmez", "Kusursuz", "Meraklı",
    "First", "Master", "Legendary", "Swift", "Patient", "Brave", "Secret", "Unstoppable", "Flawless", "Curious",
]
ACH_NOUN = [
    "Adım", "Zafer", "Kâşif", "Koleksiyoncu", "Avcı", "Savaşçı", "Yolcu", "Stratejist", "Şampiyon", "Hayatta Kalan",
    "Step", "Victory", "Explorer", "Collector", "Hunter", "Fighter", "Traveler", "Strategist", "Champion", "Survivor",
]

GENRES = [
    "Aksiyon", "Macera", "RPG", "Strateji", "Simülasyon", "Spor", "Yarış", "Bulmaca",
    "Korku", "Platform", "Dövüş", "Nişancı", "Hayatta Kalma", "Kart", "Bağımsız",
]
LANGUAGES = ["tr", "en", "de", "fr", "es", "it", "ru", "ja", "pt", "pl", "ko", "zh"]
LANGUAGE_WEIGHTS = [10, 12, 4, 4, 4, 2, 3, 2, 2, 1, 1, 2]

COUNTRIES = ["TR", "DE", "US", "GB", "FR", "NL", "AZ"]
COUNTRY_WEIGHTS = [60, 10, 10, 6, 5, 5, 4]

GAME_PRICES = [49, 79, 99, 129, 149, 199, 249, 299, 349, 399, 499, 599, 749, 899, 999, 1199, 1499]
GAME_PRICE_WEIGHTS = [6, 8, 10, 8, 10, 10, 9, 9, 6, 7, 6, 4, 3, 2, 2, 1, 1]
DLC_PRICES = [19, 29, 39, 49, 59, 79, 99, 129, 149, 199, 249, 299, 399]

REFUND_REASONS = [
    "Beklediğim gibi değildi", "Performans sorunları", "Yanlışlıkla satın aldım",
    "Bilgisayarımda çalışmıyor", "Hediye yanlış kişiye gitti", "Fiyatı düştü", None,
]


# ----------------------------------------------------------------------------
# BÖLÜM 1 (T): adım 1–9
# ----------------------------------------------------------------------------

class Data:
    """Üretilen bütün tablolar; sonraki adımlar öncekilere bakar."""

    def __init__(self, scale):
        self.scale = scale
        # 1
        self.users = []          # dict satırlar
        self.admins = []
        self.publishers = []
        self.players = {}        # user_id -> dict (wallet_balance, level, created_at, ...)
        # 2–3
        self.products = []       # dict satırlar
        self.product_by_id = {}
        self.games = []
        self.dlcs = []
        self.dlcs_of_game = {}   # game_id -> [dlc product_id]
        self.genres = []
        self.game_genres = []
        self.game_languages = []
        # 4–5
        self.discounts = []
        self.discounts_of = {}   # product_id -> [(start, end, percent)] zaman sıralı
        self.achievements = []
        self.ach_unlock_prob = {}  # (game_id, ach_no) -> 0,01–0,9 (adım 10 için, CSV'ye yazılmaz)
        self.achievements_of_game = {}  # game_id -> [ach_no]
        # 6
        self.friendships = []
        self.friends_of = {}     # player_id -> [(friend_id, since)] yalnızca ACCEPTED
        # 7–9
        self.orders = []
        self.order_by_id = {}
        self.order_items = []
        self.item_by_id = {}
        self.library = {}        # (player_id, product_id) -> dict satır
        self.wallet_transactions = []
        self.refunds = []
        # 10–12 (M)
        self.play_sessions = []
        self.player_achievements = []
        self.reviews = []
        self.wishlist = []

    def n(self, base, minimum=1):
        return max(minimum, round(base * self.scale))


# --- Adım 1: users / admins / publishers / players --------------------------

def step1_users(d):
    used_usernames = set()
    used_emails = set()

    def unique_username(base):
        base = base[:24] or "user"
        name = base
        k = 1
        while name in used_usernames:
            k += 1
            name = f"{base}{k}"[:30]
        used_usernames.add(name)
        return name

    def add_user(username, user_type, created_at, birth_date, country, active=True):
        user_id = len(d.users) + 1
        email = f"{username}@example.com"
        while email in used_emails:
            email = f"{username}{random.randint(10, 99)}@example.com"
        used_emails.add(email)
        d.users.append({
            "user_id": user_id,
            "username": username,
            "email": email,
            "password_hash": "x",
            "country": country,
            "birth_date": birth_date,
            "created_at": created_at,
            "is_active": active,
            "user_type": user_type,
        })
        return user_id

    def birth_for_age(min_age, max_age):
        age_days = random.randint(min_age * 365 + 1, max_age * 365 - 1)
        return (REFERENCE_NOW - timedelta(days=age_days)).date()

    # Adminler
    for i in range(N_ADMINS):
        uid = add_user(unique_username(f"admin{i + 1}"), "ADMIN",
                       rand_dt(START, START + timedelta(days=30)),
                       birth_for_age(25, 50), "TR")
        d.admins.append({"user_id": uid, "permission_level": random.choice([1, 2, 3])})

    # Yayıncılar
    used_companies = set()
    used_tax = set()
    for i in range(d.n(N_PUBLISHERS, minimum=5)):
        while True:
            company = f"{random.choice(COMPANY_PREFIX)} {random.choice(COMPANY_SUFFIX)}"
            if company not in used_companies:
                break
            company = f"{company} {random.randint(2, 99)}"
            if company not in used_companies:
                break
        used_companies.add(company)
        uid = add_user(unique_username(ascii_slug(company)), "PUBLISHER",
                       rand_dt(START, START + timedelta(days=400)),
                       birth_for_age(25, 60), random.choices(COUNTRIES, COUNTRY_WEIGHTS)[0])
        tax = f"{random.randint(1, 9)}{random.randint(0, 999_999_999):09d}"
        while tax in used_tax:
            tax = f"{random.randint(1, 9)}{random.randint(0, 999_999_999):09d}"
        used_tax.add(tax)
        website = f"https://www.{ascii_slug(company)}.com" if random.random() < 0.8 else None
        d.publishers.append({"user_id": uid, "company_name": company, "tax_no": tax, "website": website})

    # Oyuncular
    for _ in range(d.n(N_PLAYERS, minimum=20)):
        first, last = random.choice(FIRST_NAMES), random.choice(LAST_NAMES)
        style = random.random()
        if style < 0.5:
            base = ascii_slug(first + last)
        elif style < 0.8:
            base = ascii_slug(first) + str(random.randint(1, 9999))
        else:
            base = random.choice(GAMER_WORDS) + ascii_slug(first)[:6] + str(random.randint(1, 99))
        created = rand_dt(START, USERS_CREATED_END)
        uid = add_user(unique_username(base), "PLAYER", created, birth_for_age(13, 60),
                       random.choices(COUNTRIES, COUNTRY_WEIGHTS)[0],
                       active=random.random() >= 0.01)
        d.players[uid] = {
            "user_id": uid,
            "wallet_balance": Decimal("0.00"),   # adım 8'de hesaplanır
            "level": min(100, 1 + int(random.expovariate(1 / 8))),
            "created_at": created,
        }


# --- Adım 2: products / games / dlcs -----------------------------------------

def step2_products(d):
    publisher_ids = [p["user_id"] for p in d.publishers]
    # Yayıncı başına ürün sayısı çarpık: bazı yayıncıların 100'den fazla ürünü olur
    pub_picker = WeightedPicker(publisher_ids, zipf_weights(len(publisher_ids), 1.0))
    used_titles = set()

    def unique_title(base):
        title = base
        k = 1
        while title in used_titles:
            k += 1
            title = f"{base} {k}"
        used_titles.add(title)
        return title[:150]

    def add_product(publisher_id, title, price, release, age, ptype, description):
        pid = len(d.products) + 1
        row = {
            "product_id": pid,
            "publisher_id": publisher_id,
            "title": title,
            "description": description,
            "base_price": price,
            "release_date": release,
            "age_rating": age,
            "product_type": ptype,
            "is_listed": random.random() >= UNLISTED_RATE,
        }
        d.products.append(row)
        d.product_by_id[pid] = row
        return pid

    n_games = d.n(N_GAMES, minimum=20)
    for _ in range(n_games):
        title = unique_title(f"{random.choice(TITLE_ADJ)} {random.choice(TITLE_NOUN)}{random.choice(TITLE_TAIL)}")
        if random.random() < FREE_GAME_RATE:
            price = Decimal("0.00")
        else:
            price = Decimal(f"{random.choices(GAME_PRICES, GAME_PRICE_WEIGHTS)[0]}.99")
        release = rand_dt(datetime(2015, 1, 1), datetime(2026, 9, 1)).date()
        pid = add_product(pub_picker.pick(), title, price, release,
                          random.choice([3, 7, 12, 16, 18]), "GAME",
                          f"{title}, {random.choice(GENRES).lower()} türünde bir oyun.")
        d.games.append({
            "product_id": pid,
            "developer": f"{random.choice(COMPANY_PREFIX)} {random.choice(['Dev', 'Labs', 'Team', 'Studio'])}",
            "min_ram_gb": random.choice([2, 4, 4, 8, 8, 8, 16, 16, 32]),
            "storage_gb": random.randint(1, 150),
        })
        d.dlcs_of_game[pid] = []

    # DLC'ler oyunlara çarpık dağılır: popüler oyunların çok DLC'si olur
    game_ids = [g["product_id"] for g in d.games]
    popular_order = game_ids[:]
    random.shuffle(popular_order)
    d.game_popularity = WeightedPicker(popular_order, zipf_weights(len(popular_order), 0.9))
    for _ in range(d.n(N_DLCS, minimum=20)):
        base_id = d.game_popularity.pick()
        base = d.product_by_id[base_id]
        title = unique_title(f"{base['title']}: {random.choice(DLC_WORDS)}")
        release_start = datetime.combine(base["release_date"], datetime.min.time()) + timedelta(days=1)
        release = rand_dt(release_start, max(release_start, datetime(2026, 10, 31))).date()
        price = Decimal(f"{random.choice(DLC_PRICES)}.99")
        pid = add_product(base["publisher_id"], title, price, release, base["age_rating"], "DLC",
                          f"{base['title']} için ek içerik.")
        d.dlcs.append({"product_id": pid, "base_game_id": base_id})
        d.dlcs_of_game[base_id].append(pid)


# --- Adım 3: genres / game_genres / game_languages ---------------------------

def step3_genres(d):
    d.genres = [{"genre_id": i + 1, "name": name} for i, name in enumerate(GENRES)]
    genre_weights = zipf_weights(len(GENRES), 0.6)
    for g in d.games:
        chosen = set()
        for _ in range(random.choices([1, 2, 3], [30, 45, 25])[0]):
            chosen.add(random.choices(range(1, len(GENRES) + 1), genre_weights)[0])
        for genre_id in sorted(chosen):
            d.game_genres.append({"game_id": g["product_id"], "genre_id": genre_id})

        langs = set()
        for _ in range(random.randint(1, 6)):
            langs.add(random.choices(LANGUAGES, LANGUAGE_WEIGHTS)[0])
        for code in sorted(langs):
            d.game_languages.append({"game_id": g["product_id"], "language_code": code})


# --- Adım 4: discounts --------------------------------------------------------

def step4_discounts(d):
    # Ürün başına ortalama 1,5 indirim; aralıklar zaman sırasıyla, boşluk bırakılarak
    discount_end_limit = REFERENCE_NOW + timedelta(days=14)
    for p in d.products:
        if p["base_price"] == 0:
            continue
        count = random.choices([0, 1, 2, 3, 4], [20, 30, 25, 15, 10])[0]
        cursor = max(START, datetime.combine(p["release_date"], datetime.min.time()))
        periods = []
        for _ in range(count):
            start = cursor + timedelta(days=random.randint(20, 240), hours=random.choice([0, 10, 18]))
            end = start + timedelta(days=random.randint(3, 14))
            if end > discount_end_limit:
                break
            percent = random.choice([10, 15, 20, 25, 30, 33, 40, 50, 60, 66, 75])
            periods.append((start, end, percent))
            d.discounts.append({
                "discount_id": len(d.discounts) + 1,
                "product_id": p["product_id"],
                "percent": percent,
                "start_at": start,
                "end_at": end,
            })
            cursor = end
        d.discounts_of[p["product_id"]] = periods


def active_discount(d, product_id, when):
    """Verilen anda aktif indirimin oranı; yoksa 0. Aralıklar [start, end)."""
    for start, end, percent in d.discounts_of.get(product_id, ()):
        if start <= when < end:
            return percent
        if start > when:
            break
    return 0


def price_at(d, product_id, when):
    """v_catalog.current_price ile aynı kural."""
    base = d.product_by_id[product_id]["base_price"]
    pct = active_discount(d, product_id, when)
    if pct == 0:
        return base, 0
    return money(base * (100 - pct) / Decimal(100)), pct


# --- Adım 5: achievements -----------------------------------------------------

def step5_achievements(d):
    for g in d.games:
        gid = g["product_id"]
        # Oyun başına 0–40, ortalama ~20 (oyunların %8'inde hiç başarım yok)
        count = random.randint(5, 40) if random.random() > 0.08 else 0
        used = set()
        d.achievements_of_game[gid] = []
        for ach_no in range(1, count + 1):
            name = f"{random.choice(ACH_ADJ)} {random.choice(ACH_NOUN)}"
            if name in used:
                name = f"{name} {ach_no}"
            used.add(name)
            d.achievements.append({
                "game_id": gid,
                "ach_no": ach_no,
                "name": name,
                "description": f"{name} başarımını aç." if random.random() < 0.7 else None,
                "points": random.choice([5, 10, 10, 15, 20, 25, 30, 50, 75, 100]),
            })
            # Çoğu başarım kolay, azı nadir: 0,01–0,9 arası
            d.ach_unlock_prob[(gid, ach_no)] = round(min(0.9, max(0.01, random.betavariate(1.2, 1.8))), 3)
            d.achievements_of_game[gid].append(ach_no)


# --- Adım 6: friendships ------------------------------------------------------

def step6_friendships(d):
    player_ids = list(d.players)
    # Bazı oyuncular çok sosyal: arkadaş seçimi çarpık
    shuffled = player_ids[:]
    random.shuffle(shuffled)
    social = WeightedPicker(shuffled, zipf_weights(len(shuffled), 0.5))
    target = d.n(N_FRIENDSHIPS, minimum=10)
    max_pairs = len(player_ids) * (len(player_ids) - 1) // 2
    target = min(target, max_pairs // 2)
    seen = set()
    while len(d.friendships) < target:
        a, b = social.pick(), random.choice(player_ids)
        if a == b:
            continue
        a, b = min(a, b), max(a, b)
        if (a, b) in seen:
            continue
        seen.add((a, b))
        earliest = max(d.players[a]["created_at"], d.players[b]["created_at"])
        since = rand_dt(earliest + timedelta(minutes=5), REFERENCE_NOW - timedelta(days=1))
        status = "ACCEPTED" if random.random() < 0.85 else "PENDING"
        d.friendships.append({
            "user_a": a, "user_b": b,
            "requester_id": random.choice([a, b]),
            "status": status, "since": since,
        })
        if status == "ACCEPTED":
            d.friends_of.setdefault(a, []).append((b, since))
            d.friends_of.setdefault(b, []).append((a, since))


# --- Adım 7: orders / order_items / library -----------------------------------

def step7_orders(d):
    player_ids = list(d.players)
    # Oyuncu başına sipariş sayısı çarpık: az sayıda oyuncu çok alışveriş yapar
    activity = [random.lognormvariate(0, 1.1) for _ in player_ids]
    buyer_picker = WeightedPicker(player_ids, activity)

    sellable_games = [g["product_id"] for g in d.games if d.product_by_id[g["product_id"]]["base_price"] > 0]
    free_games = [g["product_id"] for g in d.games if d.product_by_id[g["product_id"]]["base_price"] == 0]
    # Popülerlik: oyunlar çarpık (zipf) seçilir. DLC'ler, alıcının sahip olduğu
    # oyunlar üzerinden seçilir (pick_product); böylece BR-03 doğal olarak sağlanır.
    game_rank = {gid: i for i, gid in enumerate(d.game_popularity.items)}
    dlc_base = {x["product_id"]: x["base_game_id"] for x in d.dlcs}
    game_picker = WeightedPicker(sellable_games,
                                 [1.0 / (game_rank[g] + 1) ** 0.8 for g in sellable_games])

    owned = {pid: {} for pid in player_ids}   # player -> {product_id: acquired_at}

    # Ücretsiz oyun edinimleri de zaman çizelgesine olay olarak girer
    events = []
    if free_games:
        for pid in player_ids:
            for _ in range(random.choices([0, 1, 2, 3], [40, 35, 17, 8])[0]):
                events.append((rand_dt(d.players[pid]["created_at"], REFERENCE_NOW - timedelta(hours=1)),
                               0, pid, random.choice(free_games)))
    for _ in range(d.n(N_ORDERS, minimum=20)):
        buyer = buyer_picker.pick()
        when = rand_dt(d.players[buyer]["created_at"] + timedelta(hours=1), REFERENCE_NOW - timedelta(minutes=5))
        events.append((when, 1, buyer, None))
    events.sort(key=lambda e: (e[0], e[1], e[2]))

    def released(pid, when):
        return d.product_by_id[pid]["release_date"] <= when.date()

    def pick_product(recipient, when, in_order):
        """Kurallara uyan bir ürün seçer; bulamazsa None.
        İndirimdeki ürünlerin seçilme olasılığı DISCOUNT_SALES_BOOST kat."""
        for _ in range(40):
            if random.random() < 0.35:
                # Alıcının sahip olduğu (veya bu siparişte alacağı) bir oyunun DLC'si
                base_candidates = [g for g in owned[recipient] if d.dlcs_of_game.get(g)]
                base_candidates += [p for (p, r) in in_order if r == recipient and d.dlcs_of_game.get(p)]
                if not base_candidates:
                    continue
                pid = random.choice(d.dlcs_of_game[random.choice(base_candidates)])
            else:
                pid = game_picker.pick()
            if pid in owned[recipient] or (pid, recipient) in in_order or not released(pid, when):
                continue
            if pid in dlc_base:
                base_id = dlc_base[pid]
                if base_id not in owned[recipient] and (base_id, recipient) not in in_order:
                    continue
            if active_discount(d, pid, when) == 0 and random.random() > 1 / DISCOUNT_SALES_BOOST:
                continue
            return pid
        return None

    for when, kind, player_id, free_game in events:
        if kind == 0:
            if free_game not in owned[player_id] and released(free_game, when):
                owned[player_id][free_game] = when
                d.library[(player_id, free_game)] = {
                    "player_id": player_id, "product_id": free_game, "item_id": None,
                    "acquired_at": when, "source": "FREE",
                }
            continue

        buyer = player_id
        friends = [f for f, since in d.friends_of.get(buyer, ()) if since < when]
        in_order = []   # [(product_id, recipient)]
        n_items = random.choices([1, 2, 3, 4], [55, 30, 10, 5])[0]
        for _ in range(n_items):
            recipient = random.choice(friends) if friends and random.random() < GIFT_PROB_WITH_FRIENDS else buyer
            pid = pick_product(recipient, when, in_order)
            if pid is not None:
                in_order.append((pid, recipient))
        if not in_order:
            continue

        order_id = len(d.orders) + 1
        total = Decimal("0.00")
        for pid, recipient in in_order:
            unit_price, pct = price_at(d, pid, when)
            item_id = len(d.order_items) + 1
            item = {
                "item_id": item_id, "order_id": order_id, "product_id": pid,
                "recipient_id": recipient, "unit_price": unit_price, "discount_pct": pct,
            }
            d.order_items.append(item)
            d.item_by_id[item_id] = item
            total += unit_price
            owned[recipient][pid] = when
            d.library[(recipient, pid)] = {
                "player_id": recipient, "product_id": pid, "item_id": item_id,
                "acquired_at": when, "source": "PURCHASE" if recipient == buyer else "GIFT",
            }
        order = {"order_id": order_id, "buyer_id": buyer, "order_date": when,
                 "total_amount": total, "status": "COMPLETED"}
        d.orders.append(order)
        d.order_by_id[order_id] = order


# --- Adım 9: refunds (bakiye hesabından önce, docs/13) -----------------------

def step9_refunds(d):
    pending_from = REFERENCE_NOW - timedelta(days=14)
    decided_before = REFERENCE_NOW - timedelta(days=17)
    admin_ids = [a["user_id"] for a in d.admins]
    dlc_base = {x["product_id"]: x["base_game_id"] for x in d.dlcs}
    # Alıcının bir oyuna ait DLC'yi hiç satın alıp almadığı; böyle oyunların iadesi
    # onaylanmaz (onay sonrası DLC alınmış olması BR-03'ü bozardı, BR-17 basitleştirmesi)
    dlc_bought_for = {(it["recipient_id"], dlc_base[it["product_id"]])
                      for it in d.order_items if it["product_id"] in dlc_base}

    paid_items = [it for it in d.order_items if it["unit_price"] > 0]
    target = round(len(paid_items) * REFUND_RATE)
    # Hedef dağılım: %60 APPROVED, %30 REJECTED, %10 PENDING (docs/13).
    # PENDING yalnızca son 14 günün siparişlerinden, kararlılar 17 günden eski siparişlerden.
    recent = [it for it in paid_items if d.order_by_id[it["order_id"]]["order_date"] >= pending_from]
    old = [it for it in paid_items if d.order_by_id[it["order_id"]]["order_date"] < decided_before]
    random.shuffle(recent)
    random.shuffle(old)
    n_pending = min(len(recent), round(target * 0.10))
    n_approved = round(target * 0.60)
    n_rejected = target - n_pending - n_approved

    plan = [(it, "PENDING") for it in recent[:n_pending]]
    approved = rejected = 0
    for it in old:
        if approved >= n_approved and rejected >= n_rejected:
            break
        is_game = d.product_by_id[it["product_id"]]["product_type"] == "GAME"
        can_approve = not (is_game and (it["recipient_id"], it["product_id"]) in dlc_bought_for)
        if approved < n_approved and can_approve:
            plan.append((it, "APPROVED"))
            approved += 1
        elif rejected < n_rejected:
            plan.append((it, "REJECTED"))
            rejected += 1
    plan.sort(key=lambda x: (d.order_by_id[x[0]["order_id"]]["order_date"], x[0]["item_id"]))

    approved_by_order = {}
    for item, status in plan:
        order = d.order_by_id[item["order_id"]]
        odate = order["order_date"]
        latest_request = min(odate + timedelta(days=13, hours=23), REFERENCE_NOW - timedelta(minutes=1))
        requested = rand_dt(odate + timedelta(minutes=10), latest_request)
        decided_at = None
        decided_by = None
        if status != "PENDING":
            decided_at = requested + timedelta(minutes=random.randint(30, 3 * 24 * 60))
            decided_by = random.choice(admin_ids)
        d.refunds.append({
            "refund_id": len(d.refunds) + 1,
            "item_id": item["item_id"],
            "requested_at": requested,
            "decided_at": decided_at,
            "status": status,
            "reason": random.choice(REFUND_REASONS),
            "amount": item["unit_price"],
            "decided_by": decided_by,
        })
        if status == "APPROVED":
            # Ürün alıcının kütüphanesinde bulunmaz (BR-14, hediyede de BR-18)
            d.library.pop((item["recipient_id"], item["product_id"]), None)
            approved_by_order[order["order_id"]] = approved_by_order.get(order["order_id"], 0) + 1

    items_per_order = {}
    for it in d.order_items:
        items_per_order[it["order_id"]] = items_per_order.get(it["order_id"], 0) + 1
    for order_id, n_approved in approved_by_order.items():
        d.order_by_id[order_id]["status"] = (
            "REFUNDED" if n_approved == items_per_order[order_id] else "PARTIALLY_REFUNDED")


# --- Adım 8: wallet_transactions ve bakiye ------------------------------------

def step8_wallet(d):
    # Oyuncu olayları: (zaman, sıra, tür, tutar, order_id)
    events = {pid: [] for pid in d.players}
    for o in d.orders:
        if o["total_amount"] > 0:
            events[o["buyer_id"]].append((o["order_date"], 1, "PURCHASE", -o["total_amount"], o["order_id"]))
    for r in d.refunds:
        if r["status"] == "APPROVED" and r["amount"] > 0:
            item = d.item_by_id[r["item_id"]]
            order = d.order_by_id[item["order_id"]]
            events[order["buyer_id"]].append((r["decided_at"], 2, "REFUND", r["amount"], order["order_id"]))

    txs = []
    deposit_amounts = [Decimal(x) for x in (50, 100, 200, 500, 1000)]
    for pid, evs in events.items():
        evs.sort(key=lambda e: (e[0], e[1]))
        balance = Decimal("0.00")
        for when, _, tx_type, amount, order_id in evs:
            if tx_type == "PURCHASE" and balance + amount < 0:
                # Bakiye yetmiyor: siparişten 1–60 dakika önce yükleme
                shortfall = -(balance + amount)
                dep_time = when - timedelta(minutes=random.randint(1, 60))
                while shortfall > 1000:
                    txs.append((dep_time, pid, None, Decimal("1000.00"), "DEPOSIT"))
                    balance += 1000
                    shortfall -= 1000
                options = [a for a in deposit_amounts if a >= shortfall]
                dep = random.choice(options[:3])
                txs.append((dep_time, pid, None, money(dep), "DEPOSIT"))
                balance += dep
            balance += amount
            txs.append((when, pid, order_id, money(amount), tx_type))

    # Rastgele yüklemeler (yalnızca bakiyeyi artırır; negatif bakiye oluşturamaz)
    required_deposits = sum(1 for t in txs if t[4] == "DEPOSIT")
    extra = max(0, d.n(N_RANDOM_DEPOSITS_TARGET) - required_deposits)
    player_ids = list(d.players)
    for _ in range(extra):
        pid = random.choice(player_ids)
        when = rand_dt(d.players[pid]["created_at"] + timedelta(minutes=1), REFERENCE_NOW - timedelta(minutes=1))
        amount = random.choices(deposit_amounts, [25, 30, 25, 15, 5])[0]
        txs.append((when, pid, None, money(amount), "DEPOSIT"))

    txs.sort(key=lambda t: (t[0], t[1]))
    for when, pid, order_id, amount, tx_type in txs:
        d.wallet_transactions.append({
            "tx_id": len(d.wallet_transactions) + 1,
            "player_id": pid, "order_id": order_id, "amount": amount,
            "tx_type": tx_type, "created_at": when,
        })
        d.players[pid]["wallet_balance"] += amount


# ----------------------------------------------------------------------------
# BÖLÜM 2 (M): adım 10–12
# ----------------------------------------------------------------------------
# Kullanılabilecek veriler:
#   d.library                  -> {(player_id, product_id): satır}; onaylanan iadeler çıkarılmış
#   d.product_by_id            -> product_type == 'GAME' kontrolü için
#   d.achievements_of_game     -> {game_id: [ach_no, ...]}
#   d.ach_unlock_prob          -> {(game_id, ach_no): 0,01–0,9}
#   d.players[pid]["created_at"], REFERENCE_NOW
# Doldurulacak listeler (sütun adları tablodakiyle aynı):
#   d.play_sessions, d.player_achievements, d.reviews, d.wishlist
# Not: Faker yoktur (TK-15). reviews.body için bu bölümde kısa bir hazır yorum
#      listesi tanımlanıp random.choice ile seçilebilir.

N_SESSIONS = 600_000          # play_sessions hedefi (docs/13)
N_PLAYER_ACHIEVEMENTS = 400_000
N_REVIEWS = 40_000
N_WISHLIST = 60_000
NEVER_PLAYED_RATE = 0.20      # satın alınıp hiç oynanmayan oyunlar (sorgu 6)
REVIEW_MIN_MINUTES = 60       # BR-04b: değerlendirme için en az 1 saat
REFUND_MAX_MINUTES = 120      # BR-05: iade için 2 saatten az oynanmış olmalı
REVIEW_POSITIVE_RATE = 0.75

POSITIVE_REVIEWS = [
    "Çok keyifli, kesinlikle tavsiye ederim.",
    "Hikâyesi ve atmosferi harika.",
    "Arkadaşlarla oynaması çok eğlenceli.",
    "Fiyatına göre fazlasıyla doyurucu.",
    "Grafikler ve müzikler çok iyi.",
    "Saatlerce oynadım, sıkılmadım.",
    "İndirimdeyken kaçırmayın.",
    "Great game, highly recommended.",
    "Kontroller rahat, öğrenmesi kolay.",
    "Uzun süredir oynadığım en iyi oyun.",
]
NEGATIVE_REVIEWS = [
    "Beklediğim gibi çıkmadı.",
    "Çok fazla hata var, güncelleme bekliyorum.",
    "Fiyatına göre içerik az.",
    "Bir süre sonra tekrara düşüyor.",
    "Performans sorunları var, sık sık takılıyor.",
    "Not worth the price.",
    "Sunucular sık sık çöküyor.",
]


def _session_minutes(s):
    return (s["end_time"] - s["start_time"]).total_seconds() / 60


def step10_sessions_achievements(d):
    """Adım 10: kütüphanedeki oyunlar için oturumlar, sonra başarımlar (docs/13).

    Kurallar:
    * Yalnızca kütüphanedeki GAME'ler; ilk oturum edinmeden sonra, hepsi REFERENCE_NOW'dan önce.
    * Oyunların ~%20'si hiç oynanmaz.
    * Oturum sayısı oyun başına geometrik (ortalama, toplam N_SESSIONS'a göre ayarlanır);
      süre log-normal, medyan 45 dk, 5–600 dk.
    * Bekleyen (PENDING) iade talebi olan oyunların toplam süresi 120 dakikanın altında
      tutulur; yoksa talep v_refund_eligibility'de uygun görünmezdi (BR-05).
    * Başarım yalnızca oynanan oyunda açılır; olasılık başarımın kendi açılma olasılığı ve
      oyuncunun o oyundaki toplam süresiyle artar; unlocked_at bir oturumun içine düşer.
    """
    pending_refund_games = set()
    for r in d.refunds:
        if r["status"] == "PENDING":
            item = d.item_by_id[r["item_id"]]
            pending_refund_games.add((item["recipient_id"], item["product_id"]))

    owned_games = sorted(
        (key, row) for key, row in d.library.items()
        if d.product_by_id[key[1]]["product_type"] == "GAME")
    played = [(key, row) for key, row in owned_games if random.random() >= NEVER_PLAYED_RATE]

    # Oyun başına ortalama oturum, toplam hedefe göre; oyuncu ilgisi çarpık (log-normal)
    mean_sessions = max(1.0, d.n(N_SESSIONS) / max(1, len(played)))
    sessions_by_key = {}
    raw_sessions = []
    for (player_id, game_id), row in played:
        acquired = row["acquired_at"]
        window_start = acquired + timedelta(minutes=5)
        window_end = REFERENCE_NOW - timedelta(hours=1)
        if window_end <= window_start:
            continue
        interest = random.lognormvariate(0, 0.6) / 1.2       # ortalaması ~1
        lam = 1.0 / max(1.0, mean_sessions * interest)
        count = 1
        while random.random() > lam and count < 400:          # geometrik dağılım
            count += 1

        # Oturumlar edinmeden sonra yoğun, zamanla seyrek (üstel gecikme, gün)
        span_days = (window_end - window_start).total_seconds() / 86400
        starts = []
        for _ in range(count):
            offset = random.expovariate(1 / 60)               # ortalama 60 gün sonra
            if offset > span_days:
                offset = random.uniform(0, span_days)
            starts.append(window_start + timedelta(seconds=int(offset * 86400)))
        starts.sort()

        budget = None
        if (player_id, game_id) in pending_refund_games:
            budget = random.uniform(0, REFUND_MAX_MINUTES - 10)   # iade edilebilir kalsın

        sessions = []
        used = 0.0
        prev_end = None
        for start in starts:
            # Aynı oyunun oturumları üst üste binmez: önceki bitmeden yenisi başlamaz
            if prev_end is not None and start < prev_end + timedelta(minutes=1):
                start = prev_end + timedelta(minutes=random.randint(1, 120))
                if start >= REFERENCE_NOW - timedelta(minutes=10):
                    break
            minutes = min(600, max(5, random.lognormvariate(3.8067, 0.8)))  # e^3.8067 ≈ 45
            if budget is not None:
                minutes = min(minutes, budget - used)
                if minutes < 5:
                    break
            end = start + timedelta(minutes=minutes)
            if end > REFERENCE_NOW:
                end = REFERENCE_NOW - timedelta(minutes=1)
                if end <= start:
                    continue
            # Saniyeye yuvarla; CSV saniye hassasiyetinde
            end = end.replace(microsecond=0)
            if end - start < timedelta(minutes=5):
                continue
            s = {"player_id": player_id, "game_id": game_id, "start_time": start, "end_time": end}
            sessions.append(s)
            used += _session_minutes(s)
            prev_end = end
        if sessions:
            sessions_by_key[(player_id, game_id)] = sessions
            raw_sessions.extend(sessions)

    # session_id zaman sırasına göre verilir
    raw_sessions.sort(key=lambda s: (s["start_time"], s["player_id"], s["game_id"]))
    for i, s in enumerate(raw_sessions, start=1):
        s["session_id"] = i
    d.play_sessions = raw_sessions
    d.minutes_played = {k: sum(_session_minutes(s) for s in v) for k, v in sessions_by_key.items()}
    d.sessions_by_key = sessions_by_key

    # Başarımlar: önce her aday için olasılık, sonra toplam hedefe göre ölçekleme
    candidates = []
    for key in sorted(sessions_by_key):
        player_id, game_id = key
        achs = d.achievements_of_game.get(game_id)
        if not achs:
            continue
        # Oynama süresi arttıkça açma olasılığı artar (10 saatte doygunluk)
        effort = min(1.0, d.minutes_played[key] / 600) ** 0.5
        for ach_no in achs:
            candidates.append((key, ach_no, d.ach_unlock_prob[(game_id, ach_no)] * effort))
    expected = sum(q for _, _, q in candidates) or 1.0
    k = d.n(N_PLAYER_ACHIEVEMENTS) / expected
    for (player_id, game_id), ach_no, q in candidates:
        if random.random() < min(0.95, q * k):
            session = random.choice(sessions_by_key[(player_id, game_id)])
            unlocked = rand_dt(session["start_time"], session["end_time"])
            d.player_achievements.append({
                "player_id": player_id, "game_id": game_id,
                "ach_no": ach_no, "unlocked_at": unlocked,
            })


def step11_reviews(d):
    """Adım 11: değerlendirmeler (BR-04b).

    Yalnızca toplam oynama süresi en az 60 dakika olan oyunlar; created_at oyuncunun
    60. dakikayı doldurduğu andan sonra. Faker yok (TK-15): metin hazır listeden.
    """
    eligible = sorted(k for k, m in d.minutes_played.items() if m >= REVIEW_MIN_MINUTES)
    if not eligible:
        return
    rate = min(1.0, d.n(N_REVIEWS) / len(eligible))
    for player_id, game_id in eligible:
        if random.random() >= rate:
            continue
        # 60. dakikanın dolduğu an
        cumulative = 0.0
        reached = None
        for s in d.sessions_by_key[(player_id, game_id)]:
            minutes = _session_minutes(s)
            if cumulative + minutes >= REVIEW_MIN_MINUTES:
                reached = s["start_time"] + timedelta(minutes=REVIEW_MIN_MINUTES - cumulative)
                break
            cumulative += minutes
        reached = reached.replace(microsecond=0) + timedelta(seconds=1)
        latest = min(reached + timedelta(days=90), REFERENCE_NOW - timedelta(minutes=1))
        created = rand_dt(reached, latest) if latest > reached else reached

        # Çok oynayanlar daha olumlu
        hours = d.minutes_played[(player_id, game_id)] / 60
        positive_p = min(0.95, REVIEW_POSITIVE_RATE - 0.10 + 0.04 * min(hours, 5))
        recommended = random.random() < positive_p
        body = None
        if random.random() < 0.7:
            body = random.choice(POSITIVE_REVIEWS if recommended else NEGATIVE_REVIEWS)
        d.reviews.append({
            "review_id": len(d.reviews) + 1,
            "player_id": player_id, "game_id": game_id,
            "recommended": recommended, "body": body, "created_at": created,
        })


def step12_wishlist(d):
    """Adım 12: istek listesi. Oyuncunun sahip olmadığı, satıştaki ürünler;
    added_at kullanıcının kayıt tarihinden sonra. Popüler oyunlar daha sık eklenir."""
    player_ids = sorted(d.players)
    listed_dlcs = [x["product_id"] for x in d.dlcs if d.product_by_id[x["product_id"]]["is_listed"]]
    target = d.n(N_WISHLIST)
    seen = set()
    attempts = 0
    while len(d.wishlist) < target and attempts < target * 20:
        attempts += 1
        player_id = random.choice(player_ids)
        if random.random() < 0.8 or not listed_dlcs:
            product_id = d.game_popularity.pick()
        else:
            product_id = random.choice(listed_dlcs)
        product = d.product_by_id[product_id]
        if not product["is_listed"]:
            continue
        key = (player_id, product_id)
        if key in seen or key in d.library:
            continue
        seen.add(key)
        added = rand_dt(d.players[player_id]["created_at"] + timedelta(minutes=1),
                        REFERENCE_NOW - timedelta(minutes=1))
        d.wishlist.append({"player_id": player_id, "product_id": product_id, "added_at": added})
    d.wishlist.sort(key=lambda r: (r["player_id"], r["product_id"]))


# ----------------------------------------------------------------------------
# CSV yazma
# ----------------------------------------------------------------------------

def fmt(value):
    if value is None:
        return ""
    if isinstance(value, bool):
        return "true" if value else "false"
    if isinstance(value, datetime):
        return value.strftime("%Y-%m-%d %H:%M:%S")
    if isinstance(value, date):
        return value.strftime("%Y-%m-%d")
    if isinstance(value, Decimal):
        return f"{value:.2f}"
    return str(value)


TABLES = [
    ("users", ["user_id", "username", "email", "password_hash", "country", "birth_date",
               "created_at", "is_active", "user_type"]),
    ("admins", ["user_id", "permission_level"]),
    ("publishers", ["user_id", "company_name", "tax_no", "website"]),
    ("players", ["user_id", "wallet_balance", "level"]),
    ("friendships", ["user_a", "user_b", "requester_id", "status", "since"]),
    ("products", ["product_id", "publisher_id", "title", "description", "base_price",
                  "release_date", "age_rating", "product_type", "is_listed"]),
    ("games", ["product_id", "developer", "min_ram_gb", "storage_gb"]),
    ("game_languages", ["game_id", "language_code"]),
    ("dlcs", ["product_id", "base_game_id"]),
    ("genres", ["genre_id", "name"]),
    ("game_genres", ["game_id", "genre_id"]),
    ("discounts", ["discount_id", "product_id", "percent", "start_at", "end_at"]),
    ("achievements", ["game_id", "ach_no", "name", "description", "points"]),
    ("orders", ["order_id", "buyer_id", "order_date", "total_amount", "status"]),
    ("order_items", ["item_id", "order_id", "product_id", "recipient_id", "unit_price", "discount_pct"]),
    ("library", ["player_id", "product_id", "item_id", "acquired_at", "source"]),
    ("wallet_transactions", ["tx_id", "player_id", "order_id", "amount", "tx_type", "created_at"]),
    ("refunds", ["refund_id", "item_id", "requested_at", "decided_at", "status", "reason",
                 "amount", "decided_by"]),
    ("play_sessions", ["session_id", "player_id", "game_id", "start_time", "end_time"]),
    ("player_achievements", ["player_id", "game_id", "ach_no", "unlocked_at"]),
    ("reviews", ["review_id", "player_id", "game_id", "recommended", "body", "created_at"]),
    ("wishlist", ["player_id", "product_id", "added_at"]),
]


def rows_for(d, table):
    return {
        "users": d.users,
        "admins": d.admins,
        "publishers": d.publishers,
        "players": list(d.players.values()),
        "friendships": d.friendships,
        "products": d.products,
        "games": d.games,
        "game_languages": d.game_languages,
        "dlcs": d.dlcs,
        "genres": d.genres,
        "game_genres": d.game_genres,
        "discounts": d.discounts,
        "achievements": d.achievements,
        "orders": d.orders,
        "order_items": d.order_items,
        "library": sorted(d.library.values(), key=lambda r: (r["player_id"], r["product_id"])),
        "wallet_transactions": d.wallet_transactions,
        "refunds": d.refunds,
        "play_sessions": d.play_sessions,
        "player_achievements": d.player_achievements,
        "reviews": d.reviews,
        "wishlist": d.wishlist,
    }[table]


def write_csvs(d, out_dir):
    os.makedirs(out_dir, exist_ok=True)
    counts = {}
    for table, columns in TABLES:
        rows = rows_for(d, table)
        path = os.path.join(out_dir, f"{table}.csv")
        with open(path, "w", encoding="utf-8", newline="") as f:
            writer = csv.writer(f, lineterminator="\n")
            writer.writerow(columns)
            for row in rows:
                writer.writerow([fmt(row[c]) for c in columns])
        counts[table] = len(rows)
    return counts


def main():
    parser = argparse.ArgumentParser(description="BİL372 sentetik veri üretici")
    parser.add_argument("--out", default="data-gen/out", help="CSV klasörü")
    parser.add_argument("--scale", type=float, default=1.0,
                        help="1.0 = tam veri (20.000 oyuncu); 0.025 = küçük deneme (500 oyuncu)")
    args = parser.parse_args()

    random.seed(SEED)
    d = Data(args.scale)

    step1_users(d)
    step2_products(d)
    step3_genres(d)
    step4_discounts(d)
    step5_achievements(d)
    step6_friendships(d)
    step7_orders(d)
    step9_refunds(d)      # bakiye hesabından önce (docs/13, adım 9)
    step8_wallet(d)
    step10_sessions_achievements(d)
    step11_reviews(d)
    step12_wishlist(d)

    counts = write_csvs(d, args.out)
    width = max(len(t) for t in counts)
    for table, _ in TABLES:
        print(f"{table:<{width}}  {counts[table]:>9,}".replace(",", "."))


if __name__ == "__main__":
    main()
