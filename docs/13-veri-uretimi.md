# Sentetik Veri Üretimi Spesifikasyonu

`data-gen/` klasöründeki betiklerin ne üreteceğini ve veriyi nasıl yükleyeceğini tanımlar. Amaç: ana işlem tablolarında en az 250.000 satır, bütün kısıtlara uyan ve tablolar arası tutarlı veri ([NFR-01, NFR-02](02-gereksinimler.md)).

## Dosyalar

| Dosya | İçerik |
| --- | --- |
| `data-gen/generate.py` | CSV üretir |
| `data-gen/requirements.txt` | Boş: betik yalnızca Python standart kütüphanesini kullanır ([TK-15](05-teknik-kararlar.md)) |
| `data-gen/load.sql` | CSV'leri `\copy` ile yükler, sequence'leri ayarlar, `ANALYZE` yapar |
| `data-gen/demo.sql` | Demo hesaplarını, demo anına göre güncel tarihlerle ekler |
| `data-gen/out/` | Üretilen CSV'ler (`.gitignore`'da) |
| `sql/tests/test_data_load.sql` | Yüklenen verinin kurallara uyduğunu kontrol eden 19 sorgu |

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

- **Tekrarlanabilirlik:** `random.seed(372)`. Faker kullanılmaz; isimler betikteki sabit listelerden üretilir ([TK-15](05-teknik-kararlar.md)). Aynı komut her bilgisayarda aynı CSV'leri üretir.
- **Dosya düzeni:** `generate.py` iki bölümdür: "Bölüm 1 (T)" adım 1–9, "Bölüm 2 (M)" adım 10–12. Adımlar arasındaki veri `Data` nesnesinde tutulur; 10–12. adımların kullanabileceği alanlar Bölüm 2'nin başındaki yorumda listelidir.
- **Sabit "şimdi":** `REFERENCE_NOW = 2026-11-15 00:00`. Bütün tarihler 2024-01-01 ile bu an arasındadır. Demo için güncel tarih gereken veriler `demo.sql`'de `now()`'a göre eklenir.
- **Anahtarlar:** Bütün ID'ler betikte açıkça üretilir (1'den başlayarak). `load.sql` yüklemeden sonra her `SERIAL`/`BIGSERIAL` sequence'ini `setval(pg_get_serial_sequence(...), max(id))` ile ayarlar; yoksa uygulamanın ilk INSERT'i "duplicate key" hatası verir.
- **CSV biçimi:** UTF-8, başlık satırlı, sütun sırası tablodakiyle aynı, NULL = boş alan, zaman `YYYY-MM-DD HH:MM:SS`, ondalık ayırıcı nokta.
- **Parolalar:** CSV'deki `password_hash` sütunu `x` yer tutucusudur. `load.sql`, bütün kullanıcılara tek bir hash verir: `UPDATE store.users SET password_hash = (SELECT store.crypt(:'demo_pw', store.gen_salt('bf', 8)));` Alt sorgu bir kez hesaplanır ([TK-12](05-teknik-kararlar.md)). `pgcrypto` `store` şemasına kurulu olduğu için fonksiyonlar şema adıyla çağrılır.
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
   - Ücretli kalemlerin ~%2,5'i için talep; `requested_at` siparişten sonraki 0–13 gün içinde. Kararlı (`APPROVED`/`REJECTED`) talepler, `REFERENCE_NOW`'dan en az 17 gün önceki siparişlerden seçilir.
   - `APPROVED`: O kalemin kütüphane satırı hiç üretilmez (ya da üretildiyse silinir) ve o ürün için oturum/başarım üretilmez (BR-14). Ödeyene `REFUND` hareketi eklenir; sipariş durumu `REFUNDED` / `PARTIALLY_REFUNDED` yapılır. Bunlar 8. adımdaki bakiye hesabından önce yapılmalıdır.
   - Onaylanan iade bir oyunsa, alıcının o oyuna ait DLC'leri de kütüphanede bulunmaz; bunlardan satın alınmış olanlar için ayrıca `APPROVED` iade ve `REFUND` hareketi üretilir (BR-17). Basitlik için iade edilecek oyunlar, DLC'si olmayan kütüphane satırlarından seçilebilir. **Uygulanan:** alıcının o oyun için hiç DLC satın almadığı oyun kalemleri onaylanır; aksi halde onaydan sonra DLC alınmış olurdu (BR-03).
   - Hediye kalemlerinin iadesinde para ödeyene döner, ürün alıcının kütüphanesinden çıkar (BR-18).
   - `REJECTED`: Kütüphane satırı kalır.
   - `PENDING`: `REFERENCE_NOW` öncesindeki son 14 güne düşen siparişlerden seçilir.
   - `decided_by` rastgele bir admin; `decided_at > requested_at`.
10. **play_sessions / player_achievements**
    - Yalnızca kütüphanedeki `GAME`'ler için; ilk oturum `acquired_at`'ten sonra, hepsi `REFERENCE_NOW`'dan önce.
    - Satın alınan oyunların ~%20'si hiç oynanmaz (sorgu 6 için).
    - Oturum sayısı oyun başına geometrik dağılır (ortalama 6); süre log-normal, medyan 45 dakika, 5–600 dakika arasında.
    - Başarımlar: oyuncunun o oyundaki toplam süresiyle artan olasılıkla, her başarımın kendi açılma olasılığına göre açılır. `unlocked_at` bir oturumun içine düşer.
11. **reviews:** Yalnızca toplam oynama süresi 60 dakika veya daha fazla olan oyunlar için (BR-04b); `created_at` 60. dakikadan sonra. `recommended` %75 `true`. Bir oyuncu bir oyuna en fazla bir değerlendirme yazar. `body` metni Faker olmadan, betikte tanımlanan kısa bir hazır yorum listesinden seçilir ([TK-15](05-teknik-kararlar.md)); bazı değerlendirmelerde boş (NULL) bırakılabilir.
12. **wishlist:** Oyuncunun sahip olmadığı ürünler; `added_at` kullanıcının `created_at` değerinden sonra.

## load.sql

```text
\set ON_ERROR_STOP on
BEGIN;
ALTER TABLE store.reviews DISABLE TRIGGER trg_reviews_rules;
\copy store.users FROM 'data-gen/out/users.csv' WITH (FORMAT csv, HEADER true)
... (yukarıdaki sırayla, her tablo için bir \copy)
ALTER TABLE store.reviews ENABLE TRIGGER trg_reviews_rules;
UPDATE store.users SET password_hash = (SELECT store.crypt(:'demo_pw', store.gen_salt('bf', 8)));
SELECT setval(pg_get_serial_sequence('store.users', 'user_id'), max(user_id)) FROM store.users;
... (her SERIAL/BIGSERIAL sütun için)
COMMIT;
ANALYZE;
```

- Trigger yükleme sırasında kapatılır: 40.000 değerlendirmenin her biri için, henüz indeksi olmayan 600.000 satırlık `play_sessions` taranırsa yükleme saatler sürer. Verinin kurala uyduğu T-17 ile ayrıca kontrol edilir.
- `\timing on` ile her `\copy` süresi ölçülür ve son rapora yazılır ([09](09-son-rapor-plani.md) bölüm 5.6).

## Ölçülen süreler (25 Kasım, adım 1–9)

Ölçüm PostgreSQL 16 test sunucusunda, tam veriyle (`--scale 1.0`) yapıldı; demo bilgisayarında tekrar ölçülüp son rapora yazılmalı. Adım 10–12 tabloları henüz boştu.

| Adım | Satır | Süre |
| --- | --- | --- |
| `generate.py` (adım 1–9, CSV yazma dahil) | ~760.000 | 11 sn |
| `\copy` users | 20.105 | 77 ms |
| `\copy` friendships | 40.000 | 304 ms |
| `\copy` achievements | 30.679 | 178 ms |
| `\copy` orders | 99.998 | 458 ms |
| `\copy` order_items | 165.019 | 2.078 ms |
| `\copy` library | 180.219 | 2.305 ms |
| `\copy` wallet_transactions | 262.473 | 1.709 ms |
| Diğer 13 tablo | ~23.000 | < 300 ms |
| `\copy` play_sessions (adım 10) | 597.631 | ~26 sn |
| `\copy` player_achievements (adım 10) | 399.373 | ~18 sn |
| `\copy` reviews (adım 11) | 39.954 | 1,6 sn |
| `\copy` wishlist (adım 12) | 60.000 | 2,2 sn |
| Parola hash'i (`UPDATE users`) | 20.105 | 201 ms |
| `ANALYZE` | — | 335 ms |
| **Toplam `load.sql`** | | **~8 sn (adım 1–9) + ~48 sn (adım 10–12)** |

Adım 10–12 süreleri M tarafından aynı gün, `game_store`'da, performans indeksleri oluşturulmadan önce ölçüldü; `generate.py`'nin tamamı (adım 1–12) ~40 sn sürüyor. `play_sessions` ve `player_achievements` en yavaş tablolar: her satırda `library`'ye bileşik FK ve `games`/`achievements` FK kontrolü yapılıyor.

`order_items` ve `library` daha yavaş çünkü her satırda yabancı anahtar kontrolleri (sırasıyla 3 ve 3 FK) ve UNIQUE indeksi güncellemesi yapılıyor.

Üretilen sayılar (tam veri): users 20.105, products 4.000, discounts 5.557, achievements 30.679, friendships 40.000, orders 99.998, order_items 165.019, library 180.219, wallet_transactions 262.473 (160.000 DEPOSIT, 99.998 PURCHASE, 2.475 REFUND), refunds 4.125 (%60 APPROVED, %30 REJECTED, %10 PENDING). Kalemlerin %12,9'u hediye, sipariş başına ortalama 1,65 kalem. Adım 10–12: play_sessions 597.631, player_achievements 399.373, reviews 39.954, wishlist 60.000; kütüphanedeki oyunların 27.000 kadarı hiç oynanmamış (sorgu 6).

**Adım 10–12'de uygulanan ek kurallar (M):** Aynı oyunun oturumları üst üste binmez (ilk denemede tek bir değerlendirme, çakışan oturumlar yüzünden 60. dakika kontrolünü geçemedi). Bekleyen (`PENDING`) iade talebi olan oyunların toplam süresi 120 dakikanın altında tutulur; aksi halde talep `v_refund_eligibility`'de uygun görünmezdi. Oturum ve başarım sayıları hedefe göre ölçeklenir. Kontroller: `sql/tests/test_data_activity.sql` (13 kontrol).

## demo.sql

Yüklemeden sonra çalıştırılır, tarihleri `now()`'a göre yazar ve demo senaryosundaki ([08](08-demo-senaryosu.md)) durumları hazırlar (25 Kasım, M):

```bash
psql -U postgres -d game_store -v ON_ERROR_STOP=1 -v demo_pw=PAROLA -f data-gen/demo.sql
```

- **Tekrar çalıştırılabilir:** önce eski demo verisini (`demo_*` hesapları ve "Demo Oyun Stüdyosu" ürünleri) siler, sonra her şeyi yeniden kurar. İade için 14 gün ve indirim süresi `now()`'a bağlı olduğu için **demo gününden önce bir kez daha çalıştırılmalı**.
- **Kendi kendini kontrol eder:** sonunda 10 kontrol yazdırır; hepsi "HAZIR" olmalı.
- Parola, `load.sql`'deki gibi `demo_pw` değişkeninden gelir; aynı parola kullanılabilir.
- Ürün adları üretilen veride de geçebilir (ör. "Sessiz Orman"); demo ürünleri her zaman "Demo Oyun Stüdyosu" yayıncısıyla birlikte aranmalı.

| Hesap | Hazırlanan durum | Demo adımı |
| --- | --- | --- |
| `demo_player` | 300 TL bakiye. "Yıldız Avcıları"na sahip (40 gün önce, ~5 saat, 3 başarım, değerlendirme). "Demir Kale Taktikleri"ne sahip (3 gün önce, 30 dk) ve bu oyun için **bekleyen iade talebi** var. İstek listesinde "Sessiz Orman" | 3, 5, 6, 8, 12 |
| | Sepete "Sessiz Orman" (%30 indirimle 175 TL) + "Yıldız Avcıları: Kayıp Gezegen" (100 TL) + zaten sahip olunan "Yıldız Avcıları" eklenince `GS002` ve her şey geri alınır; sonuncusu çıkarılınca 275 TL'ye satın alınır, bakiye 25 TL kalır | 5, 6 |
| | "Sessiz Orman: Gece Modu" DLC'si, ana oyunu olmadığı için `GS003` verir | 5 (isteğe bağlı) |
| `demo_friend` | `demo_player`'ın kabul edilmiş arkadaşı; 60 gün önce ondan "Yıldız Avcıları" hediye almış | Hediye |
| `demo_publisher` | "Demo Oyun Stüdyosu": 3 oyun + 2 DLC, "Sessiz Orman" şu an indirimde; 5 alıcının son 4 aydaki satışları | 9 |
| `demo_admin` | `demo_player`'ın bekleyen talebini uygun olarak görür; onaylayınca 150 TL iade edilir | 8 |
| `demo_buyer1–5` | Yayıncının satışları için alıcılar | — |

**Prova (25 Kasım):** 3, 5, 6, 8, 9 ve 12. adımlar `game_store`'da uygulamanın giriş rolleriyle (app_player, app_admin, app_publisher) denendi ve geri alındı; hepsi beklendiği gibi çalıştı. Bakiye ve iade sonuçları: 300 → 25 TL (satın alma), 25 → 175 TL (iade onayı).

**Veri kontrolleriyle ilişkisi:** `test_data_activity.sql` demo hesaplarını tarih kontrolünün dışında tutar. `test_data_load.sql`'in 19. kontrolü (tarihler 2026-11-15'ten önce) `demo.sql`'den sonra demo verisi yüzünden "KALDI" verir; bu kontrol `demo.sql`'den önce çalıştırılmalı ya da demo hesaplarını hariç tutacak şekilde güncellenmeli (K-09).

## Kontrol

Yükleme sonrası [07 Test planı](07-test-plani.md)'ndaki T-15, T-16 ve T-17 çalıştırılır. Adım 1–9 için hazır kontroller: `psql -U postgres -d game_store -f sql/tests/test_data_load.sql` (19 kontrol; her biri "GEÇTİ" olmalı). Ek olarak: `SELECT count(*) FROM store.discounts` EXCLUDE yüzünden eksik değil, `orders` ile `PURCHASE` hareketi sayısı eşit, `APPROVED` iadelerin kalemleri kütüphanede yok.
