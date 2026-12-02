# SQL Betikleri Spesifikasyonu

`sql/02`–`07` betiklerinin ne içereceğini, fonksiyonların imzalarını ve davranışlarını tanımlar. Kod bu dokümana göre yazılır; davranış değişirse önce burası güncellenir. Genel kurallar: [11 Kodlama rehberi](11-kodlama-rehberi.md).

Bütün nesneler `store` şemasında. Her betik `SET search_path TO store;` ile başlar ve tekrar çalıştırılabilir olmalıdır (`CREATE OR REPLACE`, `DROP … IF EXISTS`).

## Ortak tanımlar

### Fiyat ve tutar kuralları

- `order_items.unit_price` = **ödenen birim fiyat** (indirim uygulanmış). `discount_pct` yalnızca bilgi içindir.
- Ödenen fiyat: `round(base_price * (100 - percent) / 100.0, 2)`; aktif indirim yoksa `base_price`.
- Aktif indirim: `start_at <= now() AND now() < end_at`. EXCLUDE kısıtı sayesinde en fazla bir tane olur.
- İade tutarı = o kalemin `unit_price` değeri.

### Hata kodları

Fonksiyonlar iş kuralı ihlalinde `RAISE EXCEPTION … USING ERRCODE = '<kod>'` ile hata verir. Java tarafı `SQLException.getSQLState()` ile kodu okuyup Türkçe mesaj gösterir ([14](14-uygulama-spesifikasyonu.md)). Kodlar PostgreSQL'in kullanmadığı `GS` sınıfındadır.

| SQLSTATE | Ad | Ne zaman |
| --- | --- | --- |
| `GS001` | INSUFFICIENT_BALANCE | Bakiye ürünün fiyatına yetmiyor |
| `GS002` | ALREADY_OWNED | Alıcı ürüne zaten sahip |
| `GS003` | BASE_GAME_REQUIRED | DLC'nin ana oyunu alıcının kütüphanesinde yok |
| `GS004` | PRODUCT_NOT_AVAILABLE | Ürün yok ya da `is_listed = false` |
| `GS005` | NOT_A_FRIEND | Hediye alıcısı kabul edilmiş arkadaş değil |
| `GS006` | EMPTY_ORDER | Kalemi olmayan sipariş tamamlanmaya çalışıldı |
| `GS007` | REFUND_NOT_ELIGIBLE | 2 saat / 14 gün kuralı sağlanmıyor |
| `GS008` | REFUND_ALREADY_DECIDED | Talep `PENDING` değil |
| `GS009` | REVIEW_NOT_ALLOWED | Oyuna sahip değil ya da toplam oynama 60 dakikadan az |
| `GS010` | NOT_AUTHORIZED | `app.user_id` yok ya da işlem başka bir kullanıcıya ait |
| `GS011` | INVALID_CREDENTIALS | Kullanıcı adı veya parola hatalı ya da hesap pasif |
| `GS012` | INVALID_AMOUNT | Yükleme tutarı 0 veya negatif ya da 5.000'den büyük (`deposit`) |
| `GS013` | REFUND_ALREADY_REQUESTED | Kalem için zaten bekleyen (`PENDING`) bir iade talebi var (`request_refund`) |
| `GS014` | ORDER_CLOSED | Sipariş başka bir transaction'da açılmış ya da zaten tamamlanmış (`purchase_item`, `finalize_order`) |
| `GS015` | INVALID_SESSION | Oturum gelecek tarihli veya oyun edinilmeden önce başlıyor (`record_session`, K-06) |
| `GS016` | PUBLISHER_EXISTS | Kullanıcı adı, e-posta, şirket adı veya vergi no zaten kullanılıyor (`create_publisher`, S-13) |
| `GS017` | INVALID_PUBLISHER | Yayıncı bilgileri geçersiz (`create_publisher`) |
| `GS018` | WRONG_PASSWORD | Mevcut parola hatalı (`change_password`) |
| `GS019` | INVALID_PASSWORD | Yeni parola 8 karakterden kısa, 72 bayttan uzun ya da mevcut parolayla aynı (`change_password`) |

### Oturumdaki kullanıcı

```sql
store.app_user_id() RETURNS integer   -- STABLE
```

`current_setting('app.user_id', true)` değerini integer'a çevirir. Değer yoksa veya boşsa `GS010` hatası verir. Bütün fonksiyonlar, view'lar ve RLS politikaları kullanıcıyı bu fonksiyonla öğrenir; parametre olarak kullanıcı kimliği almazlar. Böylece bir oyuncu başkası adına satın alma yapamaz.

**Tanımlandığı yer:** `03_views.sql`. Üç view bu fonksiyonu kullandığı ve view oluşturulurken fonksiyonun var olması gerektiği için, kurulum sırasında view'lardan sonra gelen `04_functions.sql`'de tanımlanamaz. `04_functions.sql` bu fonksiyonu tekrar tanımlamaz, yalnızca kullanır ([TK-14](05-teknik-kararlar.md)).

## 03_views.sql

Bütün view'lar tablo sahibine aittir ve `security_invoker` kullanmaz; böylece rollerin alttaki tablolara yetkisi gerekmez.

Kullanıcıya göre filtrelenen view'larda (`v_publisher_sales`, `v_player_profile`, `v_refund_eligibility`, `v_library`) filtre `CASE WHEN pg_has_role(current_user, 'admin_role', 'MEMBER') THEN true ELSE <sahip sütunu> = app_user_id() END` biçimindedir. Önce admin kontrolü yapılır; `OR` ile yazıldığında hangi tarafın önce çalışacağı garanti olmadığından `app.user_id` ayarlanmamış bir admin bağlantısı `GS010` alabiliyordu (K-07).

### v_catalog — mağaza ekranı

Yalnızca `is_listed = true` ürünler. Her satır bir ürün.

| Sütun | Açıklama |
| --- | --- |
| product_id, title, description, product_type, release_date, age_rating | `products` |
| publisher_id, publisher_name | `publishers.company_name` |
| base_game_id | DLC ise ana oyun, değilse NULL |
| base_price | |
| discount_pct | Aktif indirim yoksa 0 |
| current_price | Ödenen fiyat kuralına göre (türetilmiş nitelik) |
| discount_ends_at | Aktif indirim yoksa NULL |
| genres | `string_agg(name, ', ' ORDER BY name)`; DLC için ana oyunun türleri |
| review_count, recommend_ratio | `recommended = true` oranı, 0–1 arası; değerlendirme yoksa NULL (türetilmiş nitelik) |

### v_publisher_sales — yayıncı raporları

Ay ve ürün bazında. Görünürlük view'ın içinde filtrelenir:
`WHERE p.publisher_id = app_user_id() OR pg_has_role(current_user, 'admin_role', 'MEMBER')`

| Sütun | Açıklama |
| --- | --- |
| publisher_id, product_id, title | |
| month | `date_trunc('month', order_date)::date` |
| units_sold | Kalem sayısı |
| gross_revenue | `sum(unit_price)` |
| refund_count, refunded_amount | `APPROVED` iadeler |
| net_revenue | `gross_revenue - refunded_amount` |
| discounted_units, discounted_revenue | Satış anında indirimde olan (`discount_pct > 0`) kalemlerin sayısı ve tutarı; indirim etkisi raporu (FR-16, S-14). Sona eklendi |

### v_player_profile — profil ekranı

| Sütun | Açıklama |
| --- | --- |
| player_id, username, country, age | `age` = `date_part('year', age(birth_date))` (türetilmiş) |
| wallet_balance, level | |
| game_count | Kütüphanedeki `GAME` sayısı |
| total_play_minutes | Bütün oturumların süresi (türetilmiş `duration` toplamı) |
| achievement_count, achievement_points | |
| friend_count | `ACCEPTED` arkadaşlıklar |
| review_count | |

Bakiye gibi kişisel bilgi içerdiği için oyuncu yalnızca kendi satırını görür: `WHERE player_id = app_user_id() OR pg_has_role(current_user, 'admin_role', 'MEMBER')`.

### v_player_directory — arkadaş arama

Yalnızca `player_id`, `username`, `country`; `is_active = true` oyuncular. Arkadaş arama ekranı bu view'ı kullanır, böylece başka oyuncuların bakiyesi görünmez.

### v_achievement_stats — başarım nadirliği (S-11)

Başarım başına toplam sayılar; kişisel veri içermediği için filtresi yoktur. RLS oyuncuya yalnızca kendi `player_achievements` satırlarını gösterdiği için nadirlik bu view'da hesaplanır.

| Sütun | Açıklama |
| --- | --- |
| game_id, ach_no, name, description, points | `achievements` |
| owners | Oyuna sahip oyuncu sayısı (`library`) |
| unlocked | Başarımı açan oyuncu sayısı |
| unlock_pct | `100 * unlocked / owners`, 2 hane; sahibi yoksa NULL (sorgu 4 ile aynı tanım) |

Ekran tek oyun için sorgular (`WHERE game_id = ?`); tam veride ~20 ms.

### v_library — kütüphane ekranı (S-12)

Her kütüphane satırı için bir satır. Oyuncu `products` tablosunu okuyamadığı ve `v_catalog` yalnızca mağazadaki ürünleri gösterdiği için, mağazadan kaldırılmış ürünlerin adı bu view'dan gelir.

| Sütun | Açıklama |
| --- | --- |
| player_id, product_id, title, product_type | |
| base_game_id, base_game_title | Yalnızca DLC'de dolu |
| acquired_at, source | `library` (`PURCHASE`, `GIFT`, `FREE`) |
| is_listed | Ürün hâlâ mağazada mı |
| play_minutes, last_played | Oyunun bütün oturumlarının süresi ve son bitişi; DLC'de 0 ve NULL |

Filtre K-07'deki gibi: `CASE WHEN pg_has_role(current_user, 'admin_role', 'MEMBER') THEN true ELSE player_id = app_user_id() END`. Ekran sorgusu kullanıcı koşulunu yine açıkça yazar; oynama süresi `ix_play_sessions_player_game` ile hesaplanır (en kalabalık kütüphanede ~2 ms).

### v_refund_eligibility — iade ekranları

Her sipariş kalemi için bir satır.

| Sütun | Açıklama |
| --- | --- |
| item_id, order_id, buyer_id, recipient_id, product_id, title, product_type | |
| paid_amount | `unit_price` |
| order_date, days_since_purchase | |
| play_minutes | Oyun: alıcının o oyundaki oturumları. DLC: alıcının ana oyunda, DLC'yi edindikten sonraki oturumları |
| owned | Ürün hâlâ alıcının kütüphanesinde mi |
| refund_id, refund_status | Talep yoksa NULL |
| is_eligible | `owned AND play_minutes < 120 AND order_date > now() - interval '14 days' AND (refund_status IS NULL OR refund_status = 'PENDING')` |

İki view olarak yazılır (K-03): `v_refund_eligibility_all` filtresizdir ve yalnızca `request_refund` ile `process_refund` içinde kullanılır; giriş rollerine yetkisi verilmez (admin_role bütün view'ları okuyabildiği için onu da görür). `v_refund_eligibility` aynı sütunları kullanıcıya göre filtreleyerek gösterir. Fonksiyonlar SECURITY DEFINER olduğu için içlerinde `current_user` fonksiyonun sahibidir; filtreli view kullanılsaydı, sahip süper kullanıcı değilse admin onayında satır görünmez ve uygun talepler `GS007` ile reddedilirdi.

Oyuncu bu view'da yalnızca `buyer_id = app_user_id()` satırlarını görür (admin hepsini); filtre v_publisher_sales'teki gibi view içinde yapılır.

## 04_functions.sql

Para veya sahiplik değiştiren bütün fonksiyonlar `SECURITY DEFINER` ve `SET search_path = store, pg_temp` ile tanımlanır. Hiçbiri `COMMIT` veya `ROLLBACK` yapmaz; transaction'ı Java yönetir ([TK-04](05-teknik-kararlar.md)).

### authenticate

```sql
authenticate(p_username text, p_password text)
  RETURNS TABLE (user_id integer, user_type text)
```

`users.password_hash = crypt(p_password, password_hash) AND is_active` ise satırı döndürür, değilse `GS011`. `pgcrypto` eklentisi `01_schema.sql`'e eklenmeli: `CREATE EXTENSION IF NOT EXISTS pgcrypto;`.

### change_password (FR-21; M, 28 Kasım)

```sql
change_password(p_old text, p_new text) RETURNS void
```

Oturumdaki kullanıcı (`app_user_id()`) kendi parolasını değiştirir; başkasının parolası değiştirilemez. Satır `FOR UPDATE` ile kilitlenir. Mevcut parola yanlışsa ya da hesap pasifse `GS018`; yeni parola 8 karakterden kısa, 72 bayttan uzun (bcrypt yalnızca ilk 72 baytı kullanır) ya da mevcut parolayla aynıysa `GS019`. Yeni parola `crypt(p_new, gen_salt('bf', 8))` ile yazılır. `player_role`, `publisher_role` ve `admin_role`'e EXECUTE verilir; `app_auth`'a verilmez.

### create_order

```sql
create_order() RETURNS integer   -- order_id
```

`buyer_id = app_user_id()`, `total_amount = 0`, `status = 'COMPLETED'` ile `orders` satırı ekler.

### purchase_item

```sql
purchase_item(p_order_id integer, p_product_id integer, p_recipient_id integer DEFAULT NULL)
  RETURNS integer   -- item_id
```

`p_recipient_id` NULL ise alıcı = ödeyen. Adımlar sırasıyla:

1. Sipariş `app_user_id()`'ye ait değilse `GS010`. Sipariş bu transaction'da açılmamışsa (`order_date <> now()`) `GS014`; böylece sepet tek transaction'da tamamlanmak zorundadır (TK-04). Java tarafında `autocommit` açık kalırsa bu hata alınır.
2. Ödeyenin `players` satırını `SELECT … FOR UPDATE` ile kilitle ([TK-05](05-teknik-kararlar.md)).
3. Ürün yoksa veya `is_listed = false` ise `GS004`.
4. Alıcı ödeyenden farklıysa iki oyuncu arasında `ACCEPTED` arkadaşlık yoksa `GS005`.
5. Alıcının kütüphanesinde ürün varsa `GS002` (BR-01).
6. Ürün DLC ise ve ana oyun alıcının kütüphanesinde yoksa `GS003` (BR-03). Aynı siparişte daha önce eklenmiş ana oyun da sayılır, çünkü 9. adımda kütüphaneye yazılmıştır.
7. Ödenen fiyatı hesapla; bakiye yetmiyorsa `GS001` (BR-02).
8. Bakiyeden fiyatı düş.
9. `order_items` satırını, ardından alıcı için `library` satırını ekle (`source` = alıcı ödeyense `PURCHASE`, değilse `GIFT`).
10. Alıcının istek listesinde bu ürün varsa sil (BR-19; 2 Aralık). Hediyede alıcının satırı silinir; oyuncu başkasının istek listesine yazamadığı için bu adım fonksiyondadır.

### finalize_order

```sql
finalize_order(p_order_id integer) RETURNS numeric   -- toplam tutar
```

1. Sipariş `app_user_id()`'ye ait değilse `GS010`. Bu transaction'da açılmamışsa veya zaten bir `PURCHASE` hareketi varsa `GS014`. Kalemi yoksa `GS006`.
2. `total_amount = sum(unit_price)` yaz.
3. Toplam 0'dan büyükse tek bir `PURCHASE` hareketi ekle: `amount = -total`, `order_id = p_order_id`. Bakiye 8. adımda zaten düşüldüğü için burada tekrar düşülmez.

### request_refund

```sql
request_refund(p_item_id integer, p_reason text) RETURNS integer   -- refund_id
```

Kalemin siparişi `app_user_id()`'ye ait değilse `GS010` (iadeyi yalnızca ödeyen ister, [S-08](10-riskler-ve-acik-sorular.md)). Kalem için zaten `PENDING` talep varsa `GS013`. `v_refund_eligibility_all.is_eligible` false ise `GS007`. `PENDING` talep ekler, `amount = unit_price`. Aynı kalem için eşzamanlı iki talepte ikinci INSERT'in `unique_violation` hatası da `GS013`'e çevrilir (K-05).

### process_refund

```sql
process_refund(p_refund_id integer, p_approve boolean) RETURNS void
```

Yalnızca admin çağırır (yetkiyle sınırlanır).

1. Talebi `FOR UPDATE` ile kilitle; talep yoksa `P0002` (no_data_found), `PENDING` değilse `GS008`.
2. Red: `status = 'REJECTED'`, `decided_at = now()`, `decided_by = app_user_id()`; bitti.
3. Onay: uygunluğu tekrar kontrol et, değilse `GS007`: ürün hâlâ alıcıda, oynama süresi 120 dakikanın altında ve talep sipariş tarihinden sonraki 14 gün içinde açılmış (`requested_at <= order_date + 14 gün`). 14 gün kuralı talebin açıldığı ana göre değerlendirilir; admin geç onaylasa da süresinde açılmış talep geçerlidir (K-04). Oynama süresi onay anındaki değerdir. Ürün mağazadan kaldırılmış olabilir; bu kontrol edilmez (BR-13).
4. Ödeyenin bakiyesine `amount` ekle; `REFUND` hareketi yaz (`order_id` = kalemin siparişi).
5. Alıcının kütüphanesinden ürünü sil. CASCADE ile o oyunun oturumları ve başarımları da silinir (BR-14).
6. Ürün oyunsa, alıcının kütüphanesindeki bu oyuna ait DLC'leri de sil (BR-17, [S-07](10-riskler-ve-acik-sorular.md)):
   - DLC satın alınmışsa (`source = 'PURCHASE'` ve kalemi iade edilmemişse): o kalem için `APPROVED` bir `refunds` satırı ekle (o kalem için daha önce açılmış bir talep varsa o kayıt `APPROVED` yapılır) (`reason` = 'Ana oyun iadesi', `decided_by` = `app_user_id()`), tutarını kalemin ödeyenine `REFUND` hareketiyle geri ver ve o siparişin durumunu da güncelle. 2 saat / 14 gün kuralı bu otomatik iadelerde aranmaz.
   - DLC hediye (`GIFT`) veya ücretsiz (`FREE`) alınmışsa: yalnızca kütüphaneden sil.
   - Hediye alınmış bir DLC'nin parası, onu hediye eden oyuncuya iade edilmez; bu bilinçli bir basitleştirmedir ve raporda belirtilmelidir.
7. Talebi `APPROVED` yap. Siparişin bütün kalemleri iade edildiyse sipariş `REFUNDED`, bir kısmıysa `PARTIALLY_REFUNDED` olur.

Uygulama notları: Tutarı 0 olan kalemlerde `REFUND` hareketi yazılmaz (`wallet_transactions.amount <> 0` kısıtı). Bakiyeye ekleme ve hareket yazma `refund_to_wallet`, sipariş durumu `refresh_order_status` yardımcı fonksiyonlarıyla yapılır; bu ikisine rollere EXECUTE yetkisi verilmez.

### deposit

```sql
deposit(p_amount numeric) RETURNS numeric   -- yeni bakiye
```

`p_amount` 0'dan büyük ve en fazla 5.000 olmalı, değilse `GS012`. Tutar 2 haneye yuvarlanır. Bakiyeyi artırır, `DEPOSIT` hareketi yazar. Çağıran oyuncu değilse `GS010`.

### start_session / end_session

```sql
start_session(p_game_id integer) RETURNS bigint
end_session(p_session_id bigint) RETURNS void
```

`play_sessions.end_time NOT NULL` olduğu için açık oturum tabloda tutulamaz. Uygulama başlangıç zamanını bellekte tutar ve "Bitir"de tek seferde yazar. Bu yüzden yalnızca şu fonksiyon gerekir:

```sql
record_session(p_game_id integer, p_start timestamp, p_end timestamp) RETURNS bigint
```

Oyuncu `app_user_id()`; kütüphane kontrolü bileşik FK ile yapılır (BR-04a), sahip olunmayan oyunda `23503`. Bitiş zamanı gerçek saatten (`clock_timestamp()`) 1 dakikadan fazla ileride ise veya başlangıç oyunun edinilme zamanından önceyse `GS015` (K-06). `start_session`/`end_session` yazılmaz.

### Değerlendirme trigger'ı

```sql
trg_reviews_rules  BEFORE INSERT OR UPDATE OF player_id, game_id ON reviews
```

Trigger fonksiyonu: `reviews_rules()`. `player_id` NULL değilse: oyuncu oyuna sahip değilse veya `play_sessions` toplamı 60 dakikadan azsa `GS009` (BR-04b). Veri yüklenirken devre dışı bırakılır ([13](13-veri-uretimi.md)).

Ek güvenlik kontrolü: `app.user_id` ayarlıysa (uygulama bağlantısı) ve `player_id` bu değerden farklıysa `GS010`; admin hariç. `reviews` tablosu RLS listesinde olmadığı için bu kontrol, bir oyuncunun başkası adına değerlendirme yazmasını engeller.

### friend_library

```sql
friend_library(p_friend_id integer)
  RETURNS TABLE (product_id integer, title text, product_type text, acquired_at timestamp, play_minutes bigint)
```

`app_user_id()` ile `p_friend_id` arasında `ACCEPTED` arkadaşlık yoksa `GS005`. Arkadaşın kütüphanesini önce oyunlar, sonra DLC'ler olmak üzere başlığa göre sıralı döndürür; `play_minutes` arkadaşın o oyundaki toplam oynama süresidir (DLC için 0).

### create_publisher (S-13)

```sql
create_publisher(p_username text, p_email text, p_password text, p_country text, p_birth_date date,
                 p_company text, p_tax_no text, p_website text) RETURNS integer   -- user_id
```

Admin'in yayıncı hesabı açması (FR-17). Çağıran `admins`'te değilse `GS010`. Kurallar: kullanıcı adı 3–30 karakter (harf, rakam, `_`, `.`), geçerli e-posta, parola en az 8 karakter, ülke iki büyük harf, yetkili 18 yaşından büyük, şirket adı 2–100 karakter, vergi no 10 rakam; değilse `GS017`. Parola `crypt(p_password, gen_salt('bf', 8))` ile hash'lenir, e-posta küçük harfe çevrilir; users ve publishers aynı ifadede yazılır. Kullanıcı adı, e-posta, şirket adı veya vergi no kullanılıyorsa (`unique_violation`) `GS016`. Yalnızca `admin_role`'e EXECUTE verilir.

## 02_roles.sql

### Roller

| Rol | Tür | Üyeliği |
| --- | --- | --- |
| `player_role`, `publisher_role`, `admin_role` | NOLOGIN grup rolü | — |
| `app_auth` | LOGIN | Hiçbiri |
| `app_player` | LOGIN | `player_role` |
| `app_publisher` | LOGIN | `publisher_role` |
| `app_admin` | LOGIN | `admin_role` |

Parolalar betikte yazmaz. Betik `\set` ile psql değişkeni okur ya da rolleri parolasız oluşturur ve parolalar elle `ALTER ROLE … PASSWORD` ile verilir. README'de anlatılacak.

### Yetkiler

Önce `REVOKE ALL ON ALL TABLES IN SCHEMA store FROM PUBLIC;` ve `REVOKE EXECUTE ON ALL FUNCTIONS IN SCHEMA store FROM PUBLIC;`. Sonra:

| Rol | SELECT | INSERT / UPDATE / DELETE | EXECUTE |
| --- | --- | --- | --- |
| `app_auth` | — | — | authenticate |
| `player_role` | v_catalog, v_player_profile, v_player_directory, v_refund_eligibility, v_achievement_stats, v_library, genres, game_genres, achievements, game_languages, reviews; kendi satırları: library, wishlist, friendships, player_achievements, play_sessions, orders, order_items, wallet_transactions | reviews, wishlist (INSERT, UPDATE, DELETE); friendships (INSERT, DELETE, yalnızca `status` sütununda UPDATE) | create_order, purchase_item, finalize_order, request_refund, deposit, record_session, friend_library, change_password, app_user_id |
| `publisher_role` | v_publisher_sales; kendi satırları: products, games, dlcs, discounts, achievements, game_languages, game_genres; genres | products, games, dlcs, discounts, achievements, game_languages, game_genres (INSERT, UPDATE); discounts, game_languages, game_genres (DELETE; tür ve dil düzenlemek için) | change_password, app_user_id |
| `admin_role` | Bütün tablo ve view'lar | users (UPDATE is_active), publishers ve users (INSERT) | process_refund, create_publisher, change_password, app_user_id |

Ara rapordaki REVOKE örnekleri sağlanır: oyuncunun `players`, `orders`, `library` üzerinde doğrudan yazma yetkisi yoktur; yayıncının sipariş ve cüzdan tablolarına hiçbir yetkisi yoktur.

### Row Level Security

"Kendi satırları" yazan tablolarda RLS açılır (`ALTER TABLE … ENABLE ROW LEVEL SECURITY`). Tablo sahibi ve SECURITY DEFINER fonksiyonlar RLS'den etkilenmez.

| Tablo | Rol | Politika |
| --- | --- | --- |
| products | publisher_role | `publisher_id = app_user_id()` |
| games, dlcs, discounts, achievements, game_languages, game_genres | publisher_role | İlgili ürünün `publisher_id = app_user_id()` |
| library, wishlist, player_achievements, play_sessions, wallet_transactions, orders | player_role | `player_id` / `buyer_id = app_user_id()` |
| order_items | player_role | Siparişin `buyer_id` ya da `recipient_id = app_user_id()` |
| friendships | player_role | Okuma ve silme: `app_user_id() IN (user_a, user_b)`. Ekleme: `requester_id = app_user_id()` ve `PENDING`. Güncelleme (kabul): yalnızca isteği almış taraf, `PENDING` iken |
| reviews | player_role | Okuma herkese açık; ekleme, güncelleme, silme yalnızca `player_id = app_user_id()` |
| achievements, game_languages, game_genres | player_role | Yalnızca okuma, `USING (true)` |
| Hepsi | admin_role | `USING (true)` |

Arkadaşın kütüphanesini görme (FR-09) için `friend_library(p_friend_id)` SECURITY DEFINER fonksiyonu yazılır; kabul edilmiş arkadaş değilse `GS005`.

## 05_indexes.sql

Veri yüklendikten ve `ANALYZE` yapıldıktan sonra çalıştırılır. Adlandırma `ix_<tablo>_<sütunlar>`.

| İndeks | Hangi sorgu / ekran |
| --- | --- |
| `ix_play_sessions_player_game (player_id, game_id)` | İade uygunluğu, değerlendirme trigger'ı, sorgu 5, 6 |
| `ix_play_sessions_start_time (start_time)` | Sorgu 5 |
| `ix_orders_buyer_date (buyer_id, order_date)` | Siparişlerim, sorgu 7 |
| `ix_order_items_product (product_id)` | v_publisher_sales, sorgu 1, 2, 3 |
| `ix_player_achievements_game_ach (game_id, ach_no)` | Sorgu 4, nadirlik yüzdesi |
| `ix_wallet_tx_player_created (player_id, created_at)` | Cüzdan ekranı |
| `ix_discounts_product_period (product_id, start_at, end_at)` | v_catalog, sorgu 3 |

`discounts` üzerinde EXCLUDE kısıtının GiST indeksi zaten var. Son indeksin B-tree olarak fark yaratıp yaratmadığı ölçülmeli; yaratmıyorsa bu da raporda yazılır.

## 06_queries.sql

Her sorgu yorum satırıyla başlar: numarası, sorduğu soru, kullandığı yapılar. Hepsi en az 3 tablolu JOIN, bir alt sorgu veya CTE ve GROUP BY/HAVING ya da window fonksiyonu içerir ([S-04](10-riskler-ve-acik-sorular.md)).

| # | Soru | Çıktı sütunları | Zorunlu yapılar |
| --- | --- | --- | --- |
| 1 | Hangi türler en çok gelir getiriyor ve oyuncu başına ne kadar oynanıyor? 500'den fazla satışı olan türler | genre, units_sold, revenue, avg_minutes_per_player | genres–game_genres–order_items–products JOIN; oynama süresi alt sorgusu; GROUP BY + HAVING |
| 2 | Her yayıncının son 12 ayda en çok gelir getiren 3 oyunu | company_name, title, revenue, rank | CTE'de gelir toplamı; dışarıda `RANK() OVER (PARTITION BY publisher_id ORDER BY revenue DESC)`; `rank <= 3` |
| 3 | İndirimler satışı artırıyor mu? İndirimden önceki 7 gün ile indirim süresindeki günlük ortalama satış, indirim oranı aralıklarına göre | discount_band, discounts, daily_before, daily_during, change_pct | CTE; discounts–products–order_items–orders JOIN; NOT EXISTS (önceki 7 günde başka indirim yok); GROUP BY |
| 4 | Sahiplerinin en azının açabildiği 10 başarım (en az bir kez açılmış; en az 100 sahibi olan oyunlar) | game, achievement, points, owners, unlocked, unlock_pct | achievements–player_achievements–products JOIN; library'den sahip sayısı CTE'si; GROUP BY + HAVING |
| 5 | Oyuncuların aylık oynama süresi ve önceki aya göre değişimi | username, month, minutes, prev_minutes, change | CTE'de aylık toplam (players–users–play_sessions); dışarıda `LAG() OVER (PARTITION BY player_id ORDER BY month)` |
| 6 | Satın alıp hiç oynamadığı oyun sayısı en yüksek oyuncular | username, unplayed_count, unplayed_value | library–users–products–order_items JOIN; `NOT EXISTS` alt sorgusu; GROUP BY + HAVING |
| 7 | Ülke ortalamasının üstünde harcayan oyuncular ve en çok oynadıkları tür | username, country, spent, country_avg, top_genre | Korelasyonlu alt sorgu (ülke ortalaması); play_sessions–game_genres–genres JOIN; `ROW_NUMBER()` ile en çok oynanan tür |

Sorgular uygulamada da kullanılacağı için her biri ayrıca `app/src/main/resources/sql/queries/qN.sql` dosyasına aynen kopyalanır.

## 07_index_benchmark.sql

Her indeks için aynı kalıp; `psql` ile çalıştırılır ve çıktı `sql/benchmark-results/` klasörüne kaydedilir:

```sql
-- Isınma
EXPLAIN (ANALYZE, BUFFERS) <sorgu>;
-- İndeksli (3 kez)
EXPLAIN (ANALYZE, BUFFERS) <sorgu>;
-- İndekssiz
BEGIN;
DROP INDEX store.<indeks>;
EXPLAIN (ANALYZE, BUFFERS) <sorgu>;   -- 3 kez
ROLLBACK;                              -- indeks geri gelir
```

**Uygulama (25 Kasım, M):** Kalıp elle değil, betik içindeki `pg_temp.bench()` fonksiyonuyla otomatik uygulanır. `DROP INDEX` bir alt transaction'da yapılır ve hata fırlatılarak geri alınır; sonuçlar değişkenlerde tutulduğu için kaybolmaz. Planlar `EXPLAIN (ANALYZE, BUFFERS, FORMAT JSON)` ile okunur ve özet tabloya dönüştürülür. 7 indeks için 12 iş ölçülür: ekranların yaptığı tekil aramalar ve 06'daki büyük analitik sorgular. Dikkat: ölçülen işe verilen değerler `PERFORM`'dan önce hesaplanmalı; `PERFORM` içindeki bir alt sorgu indeksi kullanırken aynı oturumda `DROP INDEX` yapılamıyor.

Her ölçümün planı (Seq Scan / Index Scan / Bitmap), `Execution Time` ve `Buffers` değerleri [son rapor planındaki](09-son-rapor-plani.md) ölçüm tablosuna geçirilir.
