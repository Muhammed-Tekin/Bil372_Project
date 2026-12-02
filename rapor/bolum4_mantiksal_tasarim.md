# 4. Mantıksal Tasarım ve Şema Diyagramları

*Son rapor taslağı (M, 1 Aralık). Kaynak: `sql/01_schema.sql`, bölüm 3'teki EER (rapor/eer/). Şekiller: `rapor/sema/`.*

Kavramsal model (15 varlık, 21 ilişki) EER'den ilişkisel modele Elmasri ve Navathe'nin dönüşüm adımlarıyla aktarılmıştır. Sonuçta 22 tablo oluşur. Tablolar `store` şemasındadır; bütün yabancı anahtarlarda `ON UPDATE CASCADE` kullanılır, `ON DELETE` kuralları iş kurallarına göre seçilmiştir (bölüm 5.3).

## 4.1 EER'den tablolara dönüşüm

| Adım | EER yapısı | Tablo karşılığı |
| --- | --- | --- |
| 1. Güçlü varlıklar | KULLANICI, ÜRÜN, TÜR, İNDİRİM, SİPARİŞ, SİPARİŞ KALEMİ, CÜZDAN HAREKETİ, İADE, OTURUM | `users`, `products`, `genres`, `discounts`, `orders`, `order_items`, `wallet_transactions`, `refunds`, `play_sessions`. Bileşik nitelikler alt parçalarıyla sütun olur: `system_req` → `min_ram_gb`, `storage_gb`; `period` → `start_at`, `end_at`. Türetilmiş nitelikler (`age`, `current_price`, `recommend_ratio`, `duration`, `unlock_pct`) tabloda tutulmaz, view'larda hesaplanır; tek istisna `total_amount` (4.4) |
| 2. Zayıf varlık | BAŞARIM, OYUN'a SAHİPTİR ile bağlı | `achievements`; birincil anahtar sahip varlığın anahtarı ile kısmi anahtardan oluşur: (`game_id`, `ach_no`). `game_id → games` `ON DELETE CASCADE` (oyun silinirse başarımları da silinir) |
| 3. 1:1 ilişkiler | İADE EDİLİR (SİPARİŞ KALEMİ – İADE); SAĞLAR (SİPARİŞ KALEMİ – SAHİPLİK) | Yabancı anahtar yaklaşımı. `refunds.item_id → order_items` + `UNIQUE (item_id)`; iade tarafı toplam katılımlı olduğu için `NOT NULL`. `library.item_id → order_items`; sahiplik tarafı kısmi (ücretsiz edinimin kalemi yok) olduğu için boş olabilir, `ON DELETE SET NULL` |
| 4. 1:N ilişkiler | YAYINLAR, EKLENTİSİDİR, İNDİRİM ALIR, VERİR, İÇERİR, SATILIR, ALICISIDIR, KARAR VERİR, HAREKET YAPAR, İLİŞKİLİDİR, OYNAR, OYNANIR | N tarafına 1 tarafın anahtarı eklenir: `products.publisher_id`, `dlcs.base_game_id`, `discounts.product_id`, `orders.buyer_id`, `order_items.order_id`, `order_items.product_id`, `order_items.recipient_id`, `refunds.decided_by`, `wallet_transactions.player_id`, `wallet_transactions.order_id`, `play_sessions.player_id`, `play_sessions.game_id`. Toplam katılımda sütun `NOT NULL`; KARAR VERİR ve İLİŞKİLİDİR kısmi olduğu için `decided_by` ve `wallet_transactions.order_id` boş olabilir |
| 5. M:N ilişkiler | TÜRÜDÜR, SAHİP OLUR, İSTEK LİSTESİ, AÇAR, DEĞERLENDİRİR, ARKADAŞTIR (recursive) | Her biri ayrı tablo; anahtarı iki tarafın anahtarlarından oluşur, ilişki nitelikleri sütun olur: `game_genres`, `library` (+ `acquired_at`, `source`), `wishlist` (+ `added_at`), `player_achievements` (+ `unlocked_at`), `friendships` (+ `requester_id`, `status`, `since`). İki istisna aşağıda |
| 6. Çok değerli nitelik | OYUN.`languages` | `game_languages (game_id, language_code)` |
| 7. n'li ilişki | Yok | Oyuncu–oyun–zaman üçlüsü ilişki değil, OTURUM varlığı olarak modellendi (bir oyuncu aynı oyunu birçok kez oynar) |
| 8. Specialization | KULLANICI → OYUNCU / YAYINCI / ADMİN; ÜRÜN → OYUN / DLC (ikisi de ayrık ve toplam) | Seçenek 8A: üst sınıf ve her alt sınıf için ayrı tablo; alt sınıf tablosunun birincil anahtarı üst sınıfınkine yabancı anahtardır (`players.user_id → users`, `games.product_id → products` …), `ON DELETE CASCADE`. Ayırt edici nitelikler `users.user_type` ve `products.product_type` CHECK ile kısıtlıdır |
| 9. Kümeleme | SAHİPLİK (OYUNCU – SAHİP OLUR – ÜRÜN) | Kümelemenin tablosu `library`'dir; SAĞLAR ilişkisi bu tabloya `item_id` olarak eklenir (adım 3) |

**M:N istisnaları:**

- **DEĞERLENDİRİR → `reviews`:** Anahtar (`player_id`, `game_id`) olarak değil, yapay `review_id` ile tanımlandı; (`player_id`, `game_id`) `UNIQUE` olarak kaldı. Nedeni: oyuncu hesabı silindiğinde değerlendirme "silinmiş kullanıcı" olarak kalır (`player_id` `ON DELETE SET NULL`); birincil anahtarın parçası boş olamayacağı için yapay anahtar gerekti.
- **ARKADAŞTIR → `friendships`:** Recursive M:N ilişkide aynı ikili iki kez (A–B ve B–A) yazılmasın diye roller sıralandı: `CHECK (user_a < user_b)`. İsteği kimin gönderdiği `requester_id` ile tutulur (`CHECK (requester_id IN (user_a, user_b))`).

**"Yalnızca sahip olunan oyun" kuralı:** EER'de çizilemeyen bu kural (OYNAR, AÇAR yalnızca SAHİP OLUR'daki oyun için geçerli) bileşik yabancı anahtarlarla tabloya taşındı: `play_sessions (player_id, game_id) → library (player_id, product_id)` ve `player_achievements (player_id, game_id) → library`. Oyuncu sahip olmadığı oyunu oynayamaz ve başarımını açamaz; test T-04 bunu doğrular.

## 4.2 Şema diyagramları

Şema dört parçada gösterilmiştir (Şekil 4.1–4.4). Her tablo bir satır hücredir; birincil anahtar sütunları altı çizilidir; oklar yabancı anahtardan başvurulan anahtara gider, bileşik anahtarlar köşeli parantezle gruplanır. Başka parçada tanımlanan tablolar kesikli çerçeveyle ve yalnızca başvurulan sütunlarıyla çizilmiştir.

![Şekil 4.1](sema/sema_1_kullanicilar.png)

*Şekil 4.1 Şema diyagramı:* `users`, `players`, `publishers`, `admins`, `friendships`

![Şekil 4.2](sema/sema_2_katalog.png)

*Şekil 4.2 Şema diyagramı:* `products`, `discounts`, `games`, `dlcs`, `achievements`, `game_languages`, `game_genres`, `genres`

![Şekil 4.3](sema/sema_3_satin_alma.png)

*Şekil 4.3 Şema diyagramı:* `orders`, `wallet_transactions`, `order_items`, `refunds`

![Şekil 4.4](sema/sema_4_sahiplik.png)

*Şekil 4.4 Şema diyagramı:* `library`, `play_sessions`, `player_achievements`, `reviews`, `wishlist`

## 4.3 Aday anahtarlar ve fonksiyonel bağımlılıklar

Her tablonun aday anahtarları ve fonksiyonel bağımlılıkları (FB) aşağıdadır. Birincil anahtar ilk yazılan aday anahtardır. Bütün sütunları anahtar olan tablolarda (`game_genres`, `game_languages`) yalnızca önemsiz bağımlılıklar vardır.

| Tablo | Aday anahtarlar | Fonksiyonel bağımlılıklar |
| --- | --- | --- |
| `users` | {user_id}, {username}, {email} | user_id → username, email, password_hash, country, birth_date, created_at, is_active, user_type; username → user_id; email → user_id |
| `players` | {user_id} | user_id → wallet_balance, level |
| `publishers` | {user_id}, {company_name}, {tax_no} | user_id → company_name, tax_no, website; company_name → user_id; tax_no → user_id |
| `admins` | {user_id} | user_id → permission_level |
| `friendships` | {user_a, user_b} | user_a, user_b → requester_id, status, since |
| `products` | {product_id}, {publisher_id, title} | product_id → publisher_id, title, description, base_price, release_date, age_rating, product_type, is_listed; publisher_id, title → product_id |
| `games` | {product_id} | product_id → developer, min_ram_gb, storage_gb |
| `dlcs` | {product_id} | product_id → base_game_id |
| `genres` | {genre_id}, {name} | genre_id → name; name → genre_id |
| `game_genres` | {game_id, genre_id} | yalnızca önemsiz |
| `game_languages` | {game_id, language_code} | yalnızca önemsiz |
| `discounts` | {discount_id} | discount_id → product_id, percent, start_at, end_at. EXCLUDE kısıtı aynı ürünün iki indiriminin zaman aralıklarının çakışmasını engellediği için {product_id, start_at} de aday anahtardır |
| `achievements` | {game_id, ach_no}, {game_id, name} | game_id, ach_no → name, description, points; game_id, name → ach_no |
| `orders` | {order_id} | order_id → buyer_id, order_date, total_amount, status |
| `order_items` | {item_id}, {order_id, product_id, recipient_id} | item_id → order_id, product_id, recipient_id, unit_price, discount_pct; order_id, product_id, recipient_id → item_id |
| `library` | {player_id, product_id} | player_id, product_id → item_id, acquired_at, source; item_id → player_id, product_id (boş olmayan değerler için; bir sipariş kalemi tek bir ürünü tek bir alıcıya verir) |
| `wallet_transactions` | {tx_id} | tx_id → player_id, order_id, amount, tx_type, created_at |
| `refunds` | {refund_id}, {item_id} | refund_id → item_id, requested_at, decided_at, status, reason, amount, decided_by; item_id → refund_id |
| `play_sessions` | {session_id} | session_id → player_id, game_id, start_time, end_time |
| `player_achievements` | {player_id, game_id, ach_no} | player_id, game_id, ach_no → unlocked_at |
| `reviews` | {review_id}, {player_id, game_id} | review_id → player_id, game_id, recommended, body, created_at; player_id, game_id → review_id |
| `wishlist` | {player_id, product_id} | player_id, product_id → added_at |

Bilinçli olarak **var olmayan** bağımlılıklar da önemlidir, çünkü ilk bakışta varmış gibi görünürler:

- product_id ↛ unit_price (`order_items`): Satış fiyatı ürünün o anki fiyatına ve indirimine göre değişir; kalem satış anındaki fiyatı saklar.
- product_id ↛ percent (`discounts`): Bir ürünün zaman içinde birden fazla indirimi olur.
- game_id ↛ name (`achievements`): Bir oyunun birçok başarımı vardır; ad yalnızca (game_id, ach_no) ile belirlenir.

## 4.4 Normalizasyon

**1NF:** Bütün sütunlar atomiktir. Çok değerli `languages` ayrı `game_languages` tablosuna, bileşik `system_req` ve `period` alt sütunlarına ayrılmıştır; tekrar eden grup yoktur.

**2NF:** Bileşik birincil anahtarlı tablolarda (`friendships`, `game_genres`, `game_languages`, `achievements`, `library`, `player_achievements`, `wishlist`) anahtar olmayan hiçbir sütun anahtarın yalnızca bir parçasına bağlı değildir. Örneğin `library.acquired_at` hem oyuncuya hem ürüne, `achievements.points` (game_id, ach_no) çiftine bağlıdır; game_id tek başına bir başarımın puanını belirlemez.

**3NF ve BCNF:** 4.3'teki her bağımlılığın sol tarafı bir aday anahtardır (ya da bir süper anahtar). `library`'deki item_id → player_id, product_id bağımlılığında da item_id, birincil anahtarı belirlediği için bir süper anahtardır; tablodaki bir kalem iki satırda tekrar edemez. Geçişli bağımlılık yoktur: örneğin `users`'ta country veya birth_date başka bir anahtar olmayan sütunu belirlemez, `products`'ta publisher_id yayıncının şirket adını taşımaz (o `publishers`'tadır). **Bütün tablolar BCNF'dedir.**

**Bilinçli tekrarlar (tablolar arası):** Aşağıdaki değerler başka tablolardan türetilebilir; tablo içinde BCNF'yi bozmazlar ama veri iki yerde tutulduğu için tutarlılıkları ayrıca sağlanır:

| Değer | Neyden türetilebilir | Neden tutuluyor | Tutarlılık nasıl sağlanıyor |
| --- | --- | --- | --- |
| `players.wallet_balance` | Oyuncunun cüzdan hareketlerinin toplamı | Her satın almada bakiye kontrolü hızlı olsun; satır `FOR UPDATE` ile kilitlenip eşzamanlı alışverişler sıraya girsin | Yalnızca fonksiyonlar değiştirir (`purchase_item`, `deposit`, `process_refund`), hareketle aynı transaction'da; oyuncu rolü `UPDATE` yapamaz. Test T-15: 20.000 oyuncuda bakiye = hareket toplamı |
| `orders.total_amount` | Kalemlerin `unit_price` toplamı | Sipariş listelerinde hız | `finalize_order` aynı transaction'da yazar; veri testi kalem toplamıyla karşılaştırır |
| `orders.status` | Siparişin kalemlerine ait onaylı iadeler | Siparişlerim ekranında hız | `process_refund` her onaydan sonra `refresh_order_status` çağırır |
| `refunds.amount` | İade edilen kalemin `unit_price`'ı | İade kaydının kendi başına okunabilmesi | `request_refund` ve `process_refund` değeri kalemden kopyalar; veride 4.126 iadenin hepsinde eşit |
| `library.player_id`, `library.product_id` (satın alınan ürünlerde) | `item_id` üzerinden `order_items.recipient_id`, `order_items.product_id` | Ücretsiz edinimin kalemi yoktur; kalem silinse (SET NULL) de sahiplik korunur; oynama ve başarım tabloları sahipliğe bu anahtarla bağlanır | `purchase_item` iki satırı aynı transaction'da yazar; veride 162.562 kalemli kütüphane satırının hepsinde tutarlı |
| `users.user_type`, `products.product_type` | Satırın hangi alt sınıf tablosunda olduğu | Rol ve tip kontrolleri tek tablodan, birleştirme yapmadan yapılsın | Hesap ve ürün açan akışlar (veri yükleme, `create_publisher`, yayıncının ürün ekleme transaction'ı) üst ve alt sınıf satırını birlikte yazar; veride 20.114 kullanıcı ve 4.005 ürünün hepsi tek ve doğru alt sınıfta |

`order_items.unit_price` ve `discount_pct` bu listede değildir: bunlar tekrar değil, satış anının kaydıdır (4.3'teki "var olmayan bağımlılıklar"). Ürünün fiyatı sonradan değişse de geçmiş satışın tutarı değişmez.

**Not (veritabanında zorlanmayan kurallar):** Ayrık ve toplam specialization (her kullanıcının tam olarak bir alt sınıf tablosunda olması) ve `library.item_id`'nin işaret ettiği kalemin aynı oyuncu ve ürüne ait olması, CHECK veya yabancı anahtarla değil, kayıtları yazan transaction'larla sağlanır. Bunlar veritabanında da zorlanmak istenirse ilki için ertelenmiş (deferrable) bir kısıt trigger'ı, ikincisi için `order_items (item_id, recipient_id, product_id)` üzerinde UNIQUE ve `library`'den bu üçlüye bileşik yabancı anahtar eklenebilir.
