# Test Planı

Testler elle, `psql` veya pgAdmin üzerinden çalıştırılır; uygulama testleri arayüzden yapılır. Her testin beklenen sonucu yazılıdır. Sonuçlar son raporda kanıt olarak kullanılabilir; özellikle hata veren testlerin ekran görüntüsünü alın.

Durum sütununu test edildikçe doldurun: **Geçti**, **Kaldı** (nedeniyle), boş = henüz denenmedi.

## 1. Kısıtlar

| No | Test | Beklenen | Durum |
| --- | --- | --- | --- |
| T-01 | Bir oyuncunun bakiyesini `UPDATE` ile negatife çek (admin olarak) | `CHECK (wallet_balance >= 0)` ihlali, satır değişmez | Geçti (28 Kasım, `sql/tests/test_constraints.sql`, tam veri): 23514, bakiye değişmedi |
| T-02 | Aynı (player_id, product_id) çiftini `library`'ye ikinci kez ekle | Birincil anahtar ihlali | Geçti (28 Kasım, `sql/tests/test_constraints.sql`): 23505 |
| T-03 | Aynı ürün için zaman aralığı çakışan ikinci indirim ekle | `EXCLUDE` ihlali | Geçti (28 Kasım, `sql/tests/test_constraints.sql`): 23P01; bitişik aralık ([başlangıç, bitiş)) ve başka üründe aynı tarihler kabul edildi. Arayüzde de denendi: fiyat ekranında çakışan indirim anlaşılır mesaj verdi |
| T-04 | Oyuncunun kütüphanesinde olmayan bir oyun için `play_sessions` satırı ekle | Bileşik FK ihlali | Geçti (28 Kasım, `sql/tests/test_constraints.sql`): 23503 |
| T-05 | Siparişi olan bir oyuncuyu sil / siparişi olmayan bir oyuncuyu sil | İlki RESTRICT hatası; ikincisinde kütüphane, istek listesi, oturumlar CASCADE ile silinir, değerlendirmelerde player_id NULL olur | Geçti (28 Kasım, `sql/tests/test_constraints.sql`): siparişli oyuncu 23503; siparişsiz oyuncunun kütüphanesi, oturumları, istek listesi ve arkadaşlığı silindi, değerlendirmesi `player_id` NULL ile kaldı (`trg_reviews_rules` NULL'da çalışmıyor). Not: siparişi olmayan ama cüzdan hareketi olan oyuncu da silinemez (`wallet_transactions` RESTRICT; para hareketi kaydı korunur) |
| T-06 | İade kararı vermiş bir admini sil | `refunds.decided_by` NULL olur, iade kaydı kalır | Geçti (28 Kasım, `sql/tests/test_constraints.sql`): admin silindi, iade kaydı durdu, `decided_by` NULL |

## 2. Fonksiyonlar ve transaction'lar

| No | Test | Beklenen | Durum |
| --- | --- | --- | --- |
| T-07 | Yeterli bakiyeyle iki ürünlü sepet satın al | 1 sipariş, 2 kalem, 2 kütüphane satırı, 1 PURCHASE hareketi; bakiye toplam kadar azalır | Geçti (23 Kasım, `game_store_test`) |
| T-08 | Yetersiz bakiyeyle satın al | Hata; sipariş, kalem, kütüphane ve hareket tablolarında yeni satır yok | Geçti (23 Kasım, `game_store_test`) |
| T-09 | Üç ürünlü sepet; üçüncüsüne zaten sahip | Bütün transaction geri alınır; ilk iki ürün de kütüphanede yok | Geçti (23 Kasım, `game_store_test`) |
| T-10 | Ana oyuna sahip olmadan DLC satın al / hediye et | Hata; hiçbir şey yazılmaz | Geçti (23 Kasım, `game_store_test`) |
| T-11 | İki `psql` oturumunda (betikler: `sql/tests/t11/`) aynı oyuncu için eşzamanlı satın alma (birincisi COMMIT etmeden ikincisini başlat; bakiye yalnızca birine yeter) | İkinci oturum bekler; birincisi commit edince ikincisi bakiye yetersiz hatasıyla geri alınır | Geçti (23 Kasım, `game_store_test`) |
| T-12 | Uygun bir iadeyi onayla / 2 saatten fazla oynanmış bir ürünün iadesini onaylamaya çalış | İlkinde bakiye artar, REFUND hareketi yazılır, ürün ve DLC'leri kütüphaneden çıkar; ikincisinde hata, hiçbir şey değişmez; ilkinde o oyunun oturum ve başarım kayıtları da silinmiş olur (BR-14) | Geçti (23 Kasım, örnek veriyle; 28 Kasım `sql/tests/test_refunds_sessions.sql`, tam veri + demo.sql üzerinde) |
| T-25 | Toplam 50 dakika oynanmış oyuna değerlendirme yaz / 61 dakika oynanmış oyuna yaz | İlki trigger hatasıyla reddedilir; ikincisi eklenir (BR-04b) | Geçti (23 Kasım, örnek veriyle; 28 Kasım `sql/tests/test_refunds_sessions.sql`, tam veri + demo.sql üzerinde) |
| T-26 | `is_listed = false` olan bir ürünün uygun iadesini onayla | İade yapılır; ürün `is_listed = false` olarak kalır (BR-13) | Geçti (23 Kasım, örnek veriyle; 28 Kasım `sql/tests/test_refunds_sessions.sql`, tam veri + demo.sql üzerinde) |
| T-27 | Oyuncunun satın aldığı bir DLC'si ve hediye aldığı bir DLC'si olan ana oyunun iadesini onayla | Ana oyun ve iki DLC kütüphaneden çıkar; satın alınan DLC için ek `APPROVED` iade ve `REFUND` hareketi oluşur, hediye DLC için para iadesi olmaz (BR-17) | Geçti (23 Kasım, örnek veriyle; 28 Kasım `sql/tests/test_refunds_sessions.sql`, tam veri + demo.sql üzerinde) |
| T-28 | Arkadaş olmayan bir oyuncuya hediye gönder | `GS005`; hiçbir şey yazılmaz (BR-16) | Geçti (23 Kasım, `game_store_test`) |
| T-29 | Hediye alan oyuncu, aldığı ürün için `request_refund` çağırsın | `GS010`; talebi yalnızca ödeyen oluşturabilir (BR-18) | Geçti (23 Kasım, örnek veriyle; 28 Kasım `sql/tests/test_refunds_sessions.sql`, tam veri + demo.sql üzerinde) |

## 3. Yetkiler

| No | Test | Beklenen | Durum |
| --- | --- | --- | --- |
| T-13 | `app_player` ile bağlanıp `UPDATE players SET wallet_balance = …` ve `INSERT INTO orders …` çalıştır | İkisi de `permission denied` | Geçti (23 Kasım, `game_store_test`) |
| T-14 | `app_publisher` ile, `app.user_id` = yayıncı A iken ürünleri listele | Yalnızca A'nın ürünleri görünür (RLS) | Geçti (23 Kasım, `game_store_test`) |
| T-30 | `app_player` ile, `app.user_id` = oyuncu A iken `v_library`'yi kullanıcı koşulu olmadan oku (S-12) | Yalnızca A'nın kütüphanesi gelir; mağazadan kaldırılmış ürünün adı da görünür; DLC satırında ana oyunun adı, oynama süresi 0 | Geçti (28 Kasım, `sql/tests/test_refunds_sessions.sql`, tam veri + demo.sql üzerinde) |
| T-31 | `app_admin` ile `create_publisher` çağır; aynı kullanıcı adı veya şirket adıyla tekrar çağır; geçersiz bilgiyle çağır; `app_player` ile çağır (S-13, FR-17) | Hesap açılır, parola bcrypt ile saklanır, yeni yayıncı giriş yapabilir; tekrarlarda `GS016`, geçersizde `GS017`, oyuncuda `permission denied` | Geçti (28 Kasım, `sql/tests/test_refunds_sessions.sql`, tam veri + demo.sql üzerinde) |
| T-32 | Bir satış kalemini indirimli yap; `app_publisher` ile `v_publisher_sales`'i oku (S-14, FR-16) | `discounted_units` ve `discounted_revenue` doğru; kullanıcı koşulu olmadan da başka yayıncının satışı görünmez | Geçti (28 Kasım, `sql/tests/test_refunds_sessions.sql`) |
| T-33 | `app_player`, `app_publisher` ve `app_admin` ile `change_password` çağır; yanlış mevcut parola, kısa ve aynı yeni parola dene; `app_auth` ile çağır (FR-21) | Kendi parolası değişir (yeni parolayla girer, eskisiyle giremez); başkasınınki değişmez; yanlış mevcut `GS018`, kısa/aynı `GS019`; `app_auth` 42501 | Geçti (28 Kasım, `sql/tests/test_purchase_roles.sql`, tam veri + demo.sql) |
| T-35 | Oyuncunun istek listesindeki bir ürünü kendine, arkadaşının listesindeki bir ürünü ona hediye olarak satın al (BR-19) | İki satır da istek listesinden silinir; alınmayan ürün listede kalır | Geçti (2 Aralık, `sql/tests/test_purchase_roles.sql`; dosya 12/12) |
| T-34 | Ayarlar ekranında koyu temayı ve büyük yazıyı seç; uygulamayı kapatıp aç; bir onay penceresi aç | Bütün ekranlar ve diyaloglar hemen değişir; ayar hatırlanır; büyük yazıda diyalog metni kesilmez | Geçti (28 Kasım, `demo_player` ve `demo_admin`): tema ve yazı boyutu anında uygulandı, yeniden açılışta hatırlandı; koyu temada yer tutucu yazılar ve onay penceresi düzeltmeden sonra okunur. Parola değiştirme arayüzden denendi (yanlış mevcut parola mesajı, başarılı değişiklik), sonra demo parolası geri yazıldı |

## 4. Veri

| No | Test | Beklenen | Durum |
| --- | --- | --- | --- |
| T-15 | Her oyuncu için `wallet_balance` ile cüzdan hareketlerinin toplamını karşılaştır | Fark eden oyuncu sayısı 0 | Geçti (25 Kasım, tam veri; `sql/tests/test_data_load.sql` kontrol 1) |
| T-16 | Tablo satır sayıları | play_sessions, player_achievements, wallet_transactions ≥ 250.000; diğerleri hedeflere yakın | Geçti (25 Kasım, tam veri): play_sessions 597.631, player_achievements 399.373, wallet_transactions 262.473 |
| T-17 | Zaman tutarlılığı: edinme tarihinden önce başlayan oturum, oturumu olmayan oyunda açılmış başarım | İkisi de 0 satır | Geçti (25 Kasım, tam veri; `sql/tests/test_data_activity.sql` kontrol 3, 6, 7) |

Örnek sorgu (T-15):

```sql
SELECT count(*)
FROM store.players p
LEFT JOIN (SELECT player_id, sum(amount) AS s
           FROM store.wallet_transactions GROUP BY player_id) w
       ON w.player_id = p.user_id
WHERE p.wallet_balance <> coalesce(w.s, 0);
```

## 5. Performans

| No | Test | Beklenen | Durum |
| --- | --- | --- | --- |
| T-18 | Yükleme sonrası `ANALYZE` ve her indeks için EXPLAIN ANALYZE öncesi/sonrası | Planda Seq Scan yerine Index Scan / Bitmap Index Scan; süre azalır | Geçti (25 Kasım, `sql/07_index_benchmark.sql`; tekil aramalarda 2–1.170× hızlanma, büyük analitik sorgularda fark yok; sonuçlar [09](09-son-rapor-plani.md)) |
| T-19 | 7 analitik sorgunun her biri | Hatasız çalışır, anlamlı sonuç döndürür, süresi kaydedilir | Geçti (25 Kasım, tam veri; süreler [09](09-son-rapor-plani.md)) |
| T-20 | Her sorgu ders şartına uygun | Şart kontrol tablosu ([09](09-son-rapor-plani.md)) dolu | Geçti (25 Kasım) |

## 6. Uygulama

| No | Test | Beklenen | Durum |
| --- | --- | --- | --- |
| T-21 | Üç demo hesabıyla giriş; yanlış parola | Her rol kendi menüsünü görür; yanlış parolada anlaşılır mesaj | Geçti (23 Kasım, `game_store_test`): SQL düzeyinde ve uygulamanın `AuthService`'iyle; üç rol kendi giriş rolüyle bağlanıyor, menüler yükleniyor. Arayüzde de geçti (28 Kasım, `game_store`): üç demo hesabı kendi menüsüyle açıldı; yanlış parolada "Kullanıcı adı veya parola hatalı." |
| T-22 | Arayüzden T-08 ve T-09 senaryoları | Türkçe hata mesajı; veritabanında iz kalmaz | Uygulama kodu düzeyinde geçti (28 Kasım, `game_store`, `demo_player`): `Cart` + `PurchaseService.checkout` ile zaten sahip olunan ürün `GS002`, ana oyunsuz DLC `GS003`, boş sepet `GS006`; reddedilen satır doğru bulunuyor, bakiye ve kütüphane değişmiyor, `autocommit` eski haline dönüyor. Arayüzde de geçti (28 Kasım, `demo_player`): ana oyunsuz DLC (GS003) ve bakiyeyi aşan oyun (GS001) sepetten reddedildi, "Sepetteki hiçbir ürün satın alınmadı, bakiyeniz değişmedi" mesajı; bakiye 300 TL, sipariş 3, kütüphane 2 olarak kaldı |
| T-23 | Performans ekranında bir sorguyu karşılaştır | İki plan ve iki süre görünür; indeks ekrandan sonra hâlâ var | Geçti (28 Kasım, `demo_admin`, tam veri): "son 20 sipariş" indeksli 0,03 ms (Index Scan Backward using `ix_orders_buyer_date`), indekssiz 4,4 ms (Seq Scan); sorgu 4 908 / 930 ms (fark yok, 07'deki ölçümle tutarlı). İndeksler `SET LOCAL` + ROLLBACK ile kapatıldığı için hiçbir şey silinmiyor |
| T-24 | Mağaza aramasına `' OR 1=1 --` yaz | Normal arama gibi davranır (PreparedStatement), hata veya fazladan sonuç yok | SQL düzeyinde geçti (28 Kasım): `CatalogRepository`'nin arama sorgusu bu metinle ve `'; DROP TABLE …` ile 0 sonuç döndü, tablo yerinde. Arayüzde de geçti (28 Kasım): mağaza aramasına `\' OR 1=1 --` yazıldı, "Aramanıza uyan ürün yok", hata yok |
