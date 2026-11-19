# Sentetik Veri Üretimi Spesifikasyonu

`data-gen/` klasöründeki betiklerin ne üreteceğini ve veriyi nasıl yükleyeceğini tanımlar. Amaç: ana işlem tablolarında en az 250.000 satır, bütün kısıtlara uyan ve tablolar arası tutarlı veri ([NFR-01, NFR-02](02-gereksinimler.md)).

## Dosyalar

| Dosya | İçerik |
| --- | --- |
| `data-gen/generate.py` | CSV üretir |
| `data-gen/requirements.txt` | `Faker==30.*` (başka bağımlılık yok) |
| `data-gen/load.sql` | CSV'leri `\copy` ile yükler, sequence'leri ayarlar, `ANALYZE` yapar |
| `data-gen/demo.sql` | Demo hesaplarını, demo anına göre güncel tarihlerle ekler |
| `data-gen/out/` | Üretilen CSV'ler (`.gitignore`'da) |

## Çalıştırma

```bash
python data-gen/generate.py --out data-gen/out --scale 1.0
```

```bash
psql -U postgres -d game_store -v ON_ERROR_STOP=1 -v demo_pw=PAROLA -f data-gen/load.sql
```

- `--scale 0.025` ile küçük bir veri (500 oyuncu) üretilir. İlk denemeler bununla yapılmalı ([R-03](10-riskler-ve-acik-sorular.md)).
- `demo_pw` parolası komut satırında verilir, hiçbir dosyaya yazılmaz.
- `\copy` istemci tarafında çalışır; sunucu dosya erişimi veya süper kullanıcı gerekmez. Yollar, `psql`'in proje kök klasöründen çalıştırıldığı varsayımıyla `data-gen/out/...` şeklinde yazılır.

## Genel kurallar

- **Tekrarlanabilirlik:** `random.seed(372)` ve `Faker.seed(372)`. Aynı komut her seferinde aynı CSV'leri üretir.
- **Sabit "şimdi":** `REFERENCE_NOW = 2026-11-15 00:00`. Bütün tarihler 2024-01-01 ile bu an arasındadır. Demo için güncel tarih gereken veriler `demo.sql`'de `now()`'a göre eklenir.
- **Anahtarlar:** Bütün ID'ler betikte açıkça üretilir (1'den başlayarak). `load.sql` yüklemeden sonra her `SERIAL`/`BIGSERIAL` sequence'ini `setval(pg_get_serial_sequence(...), max(id))` ile ayarlar; yoksa uygulamanın ilk INSERT'i "duplicate key" hatası verir.
- **CSV biçimi:** UTF-8, başlık satırlı, sütun sırası tablodakiyle aynı, NULL = boş alan, zaman `YYYY-MM-DD HH:MM:SS`, ondalık ayırıcı nokta.
- **Parolalar:** CSV'deki `password_hash` sütunu `x` yer tutucusudur. `load.sql`, bütün kullanıcılara tek bir hash verir: `UPDATE store.users SET password_hash = (SELECT crypt(:'demo_pw', gen_salt('bf', 8)));` Alt sorgu bir kez hesaplanır ([TK-12](05-teknik-kararlar.md)).
- **Kural uyumu:** Betik, veritabanındaki kısıtları önceden kendisi uygular. Yükleme sırasında bir kısıt hatası alınıyorsa sorun betiktedir; kısıt gevşetilmez.

## Hedef satır sayıları

| Tablo | Satır | Nasıl |
| --- | --- | --- |
| users | ~20.105 | 5 admin + 100 yayıncı + 20.000 oyuncu |
| genres | 15 | Sabit liste (Aksiyon, Macera, RPG, Strateji, Simülasyon, Spor, Yarış, Bulmaca, Korku, Platform, Dövüş, Nişancı, Hayatta Kalma, Kart, Bağımsız) |
| products | 4.000 | 1.500 oyun + 2.500 DLC |
| game_genres | ~3.000 | Oyun başına 1–3 |
| game_languages | ~5.000 | Oyun başına 1–6 dil; `tr` ve `en` en sık |
| discounts | ~6.000 | Ürün başına 0–4, çakışmayan aralıklar |
| achievements | ~30.000 | Oyun başına 0–40, ortalama 20 |
| friendships | ~40.000 | %85'i `ACCEPTED` |
| orders | ~100.000 | |
| order_items | ~160.000 | Sipariş başına 1–4 kalem, ortalama 1,6; %10'u hediye |
| library | ~160.000 | Sipariş kalemleri (onaylanan iadeler hariç) + ücretsiz oyunlar |
| **wallet_transactions** | **~260.000** | ~160.000 yükleme + ~100.000 harcama + ~2.500 iade |
| refunds | ~4.000 | %60 `APPROVED`, %30 `REJECTED`, %10 `PENDING` |
| **play_sessions** | **~600.000** | Kütüphanedeki oyun başına ortalama 6 oturum |
| **player_achievements** | **~400.000** | |
| reviews | ~40.000 | |
| wishlist | ~60.000 | |

## Üretim sırası ve tablo kuralları

Sıra, yabancı anahtarlara ve zaman sırasına göredir. Betik her tabloyu bellekte tutar; sonraki tablolar öncekilere bakarak üretilir.

1. **users / admins / publishers / players**
   - `created_at` 2024-01-01 ile 2026-09-30 arasında; oyuncuların yaşı 13–60.
   - `country`: %60 TR, kalanı DE, US, GB, FR, NL, AZ.
   - Kullanıcı adı ve e-posta benzersiz olmalı; çakışırsa sonuna sayı eklenir.
   - `players.wallet_balance` bu aşamada 0'dır; 8. adımda hesaplanır.
2. **products / games / dlcs**
   - Oyunların %5'i ücretsizdir (`base_price = 0`). Diğer oyunlar 49,99–1.499,99 TL, DLC'ler 19,99–399,99 TL; fiyatlar ,99 ile biter.
   - DLC'ler oyunlara çarpık dağılır: popüler oyunların çok DLC'si olur. DLC'nin `release_date` değeri ana oyununkinden sonradır.
   - Ürünlerin %3'ü `is_listed = false`.
   - Yayıncı başına ürün sayısı da çarpıktır (bazı yayıncıların 100'den fazla ürünü olur); sorgu 2'nin anlamlı olması için.
3. **genres / game_genres / game_languages**
4. **discounts:** Her ürün için zaman sırasıyla, aralarında boşluk bırakılarak üretilir; süreler 3–14 gün, oranlar %10–%75. Aralıklar çakışamaz (EXCLUDE).
5. **achievements:** `ach_no` oyun içinde 1'den başlar. Her başarıma 0,01–0,9 arası bir "açılma olasılığı" atanır (CSV'ye yazılmaz, 10. adımda kullanılır).
6. **friendships:** `user_a < user_b`; `requester_id` ikisinden biri; `since` iki kullanıcının da `created_at` değerinden sonradır.
7. **orders / order_items / library (satın alma)**
   - Oyuncunun sipariş sayısı çarpık dağılır: az sayıda oyuncu çok alışveriş yapar.
   - Kalem kuralları, `purchase_item`'daki sırayla aynıdır ([12](12-sql-spesifikasyonu.md)): alıcı ürüne o anda sahip olmamalı; DLC'nin ana oyunu alıcının kütüphanesinde olmalı (aynı siparişte önce gelebilir); hediye alıcısı sipariş tarihinden önce `ACCEPTED` arkadaş olmalı.
   - `unit_price`: sipariş anında aktif indirim varsa indirimli fiyat, `discount_pct` o indirimin oranı; yoksa `base_price` ve 0.
   - İndirim dönemlerinde satış olasılığı artırılır (ör. 3 kat); sorgu 3 bir fark gösterebilsin.
   - Her kalem için alıcının `library` satırı: `acquired_at = order_date`, `source` = `PURCHASE` veya `GIFT`, `item_id` dolu.
   - Ücretsiz oyunlar için ayrıca `source = 'FREE'`, `item_id` boş kütüphane satırları.
8. **wallet_transactions ve bakiye**
   - Her oyuncunun olayları zaman sırasına göre dolaşılır. Bir sipariş anında bakiye yetmiyorsa, siparişten 1–60 dakika önce 50, 100, 200, 500 veya 1.000 TL'lik bir yükleme (`DEPOSIT`) eklenir. Böylece bakiye hiçbir anda negatif olmaz.
   - Bunlardan bağımsız olarak, toplam ~160.000'e ulaşacak sayıda rastgele yükleme de eklenir.
   - Her sipariş için bir `PURCHASE` hareketi: `amount = -total_amount`.
   - `orders.total_amount` = kalemlerin `unit_price` toplamı.
   - Son olarak `players.wallet_balance` = o oyuncunun bütün hareketlerinin toplamı (T-15 bunu kontrol eder).
9. **refunds**
   - Ücretli kalemlerin ~%2,5'i için talep; `requested_at` siparişten sonraki 0–13 gün içinde.
   - `APPROVED`: O kalemin kütüphane satırı hiç üretilmez (ya da üretildiyse silinir) ve o ürün için oturum/başarım üretilmez (BR-14). Ödeyene `REFUND` hareketi eklenir; sipariş durumu `REFUNDED` / `PARTIALLY_REFUNDED` yapılır. Bunlar 8. adımdaki bakiye hesabından önce yapılmalıdır.
   - Onaylanan iade bir oyunsa, alıcının o oyuna ait DLC'leri de kütüphanede bulunmaz; bunlardan satın alınmış olanlar için ayrıca `APPROVED` iade ve `REFUND` hareketi üretilir (BR-17). Basitlik için iade edilecek oyunlar, DLC'si olmayan kütüphane satırlarından seçilebilir.
   - Hediye kalemlerinin iadesinde para ödeyene döner, ürün alıcının kütüphanesinden çıkar (BR-18).
   - `REJECTED`: Kütüphane satırı kalır.
   - `PENDING`: `REFERENCE_NOW` öncesindeki son 14 güne düşen siparişlerden seçilir.
   - `decided_by` rastgele bir admin; `decided_at > requested_at`.
10. **play_sessions / player_achievements**
    - Yalnızca kütüphanedeki `GAME`'ler için; ilk oturum `acquired_at`'ten sonra, hepsi `REFERENCE_NOW`'dan önce.
    - Satın alınan oyunların ~%20'si hiç oynanmaz (sorgu 6 için).
    - Oturum sayısı oyun başına geometrik dağılır (ortalama 6); süre log-normal, medyan 45 dakika, 5–600 dakika arasında.
    - Başarımlar: oyuncunun o oyundaki toplam süresiyle artan olasılıkla, her başarımın kendi açılma olasılığına göre açılır. `unlocked_at` bir oturumun içine düşer.
11. **reviews:** Yalnızca toplam oynama süresi 60 dakika veya daha fazla olan oyunlar için (BR-04b); `created_at` 60. dakikadan sonra. `recommended` %75 `true`. Bir oyuncu bir oyuna en fazla bir değerlendirme yazar.
12. **wishlist:** Oyuncunun sahip olmadığı ürünler; `added_at` kullanıcının `created_at` değerinden sonra.

## load.sql

```text
\set ON_ERROR_STOP on
BEGIN;
ALTER TABLE store.reviews DISABLE TRIGGER trg_reviews_rules;
\copy store.users FROM 'data-gen/out/users.csv' WITH (FORMAT csv, HEADER true)
... (yukarıdaki sırayla, her tablo için bir \copy)
ALTER TABLE store.reviews ENABLE TRIGGER trg_reviews_rules;
UPDATE store.users SET password_hash = (SELECT crypt(:'demo_pw', gen_salt('bf', 8)));
SELECT setval(pg_get_serial_sequence('store.users', 'user_id'), max(user_id)) FROM store.users;
... (her SERIAL/BIGSERIAL sütun için)
COMMIT;
ANALYZE;
```

- Trigger yükleme sırasında kapatılır: 40.000 değerlendirmenin her biri için, henüz indeksi olmayan 600.000 satırlık `play_sessions` taranırsa yükleme saatler sürer. Verinin kurala uyduğu T-17 ile ayrıca kontrol edilir.
- `\timing on` ile her `\copy` süresi ölçülür ve son rapora yazılır ([09](09-son-rapor-plani.md) bölüm 5.6).

## demo.sql

Yüklemeden sonra çalıştırılır, tarihleri `now()`'a göre yazar ve demo senaryosundaki ([08](08-demo-senaryosu.md)) durumları hazırlar:

| Hesap | Hazırlanan durum |
| --- | --- |
| `demo_player` | 300 TL bakiye; 1 oyun 3 gün önce alınmış ve 30 dakika oynanmış (iade edilebilir); sahip olunan bir oyunun DLC'si alınmamış; ana oyunu olmayan bir DLC; `demo_friend` ile kabul edilmiş arkadaşlık |
| `demo_friend` | Hediye alıcısı |
| `demo_publisher` | 5 ürün, biri indirimde, son aylarda satışları var |
| `demo_admin` | `demo_player`'ın bekleyen bir iade talebi var |

Parolalar `load.sql` ile aynı `demo_pw` değişkeninden gelir.

## Kontrol

Yükleme sonrası [07 Test planı](07-test-plani.md)'ndaki T-15, T-16 ve T-17 çalıştırılır. Ek olarak: `SELECT count(*) FROM store.discounts` EXCLUDE yüzünden eksik değil, `orders` ile `PURCHASE` hareketi sayısı eşit, `APPROVED` iadelerin kalemleri kütüphanede yok.
