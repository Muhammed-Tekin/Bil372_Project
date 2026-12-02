# 5. Tasarımın Uyarlanması

*Son rapor taslağı (M, 1 Aralık). Bölüm 5 ortaktır; (T) işaretli kısımlar Mustafa'nın yazdığı nesnelerdir, kendisi kontrol etmeli. Sayılar 1 Aralık'ta `game_store` (tam veri + `demo.sql`) üzerinde ölçüldü; indeks karşılaştırmaları 25 Kasım ölçümüdür (`sql/benchmark-results/2026-11-25.txt`).*

## 5.1 Mimari

Sistem iki katmanlıdır: JavaFX masaüstü uygulaması, PostgreSQL veritabanına JDBC (pgjdbc) ile doğrudan bağlanır; arada uygulama sunucusu yoktur. İş kurallarının veriyle ilgili olanları veritabanındadır (kısıtlar, saklı fonksiyonlar, trigger, Row Level Security); uygulama bu kuralları çağırır ve sonuçlarını Türkçe mesajlara çevirir.

- **Uygulamanın katmanları:** `ui` (ekranlar, FXML) → `service` (iş akışı, transaction sınırları) → `repository` (SQL, `PreparedStatement`) → `db` (`Database` bağlantı açar, `Session` oturumu tutar, `Tx` transaction yardımcısı, `DbErrors` hata kodlarını mesaja çevirir). SQL yalnızca `repository` sınıflarındadır.
- **İki adımlı giriş:** Uygulama önce yalnızca `authenticate()` fonksiyonunu çağırabilen `app_auth` rolüyle bağlanır, kullanıcı adı ve parolayı doğrular (parola veritabanında bcrypt ile tutulur). Ardından kullanıcının türüne göre `app_player`, `app_publisher` veya `app_admin` rolüyle yeni bir bağlantı açar ve oturumdaki kullanıcıyı `set_config('app.user_id', …)` ile bildirir. Fonksiyonlar, view'lar ve RLS politikaları kullanıcıyı `app_user_id()` ile buradan okur; kullanıcı kimliği hiçbir fonksiyona parametre olarak verilmez. Bu yaklaşımın sınırı: giriş rollerinin parolaları uygulamada durduğu için, bu parolayı bilen biri veritabanına doğrudan bağlanıp `app.user_id`'yi değiştirebilirdi. Proje kapsamında parolalar yalnızca uygulamada bulunduğu için bu kabul edildi; gerçek bir sistemde arada bir uygulama sunucusu olmalıdır (bölüm 7.4).
- **Para ve sahiplik tablolarına doğrudan yazma yoktur:** Oyuncu rolünün `players`, `orders`, `order_items`, `library`, `wallet_transactions` üzerinde INSERT/UPDATE yetkisi yoktur; satın alma, yükleme, iade ve oturum kaydı `SECURITY DEFINER` fonksiyonlarla yapılır.
- **Eşzamanlılık uygulama tarafında:** Bir oturumun tek bağlantısı vardır; bütün veritabanı işleri tek bir arka plan iş parçacığında sırayla çalışır, böylece bir transaction'ın ortasına başka bir sorgu girmez (K-10). Arayüz bu sırada donmaz.

## 5.2 Yazılım, donanım ve VTYS bilgileri

| | |
| --- | --- |
| İşletim sistemi | Windows 11 Home (10.0.26300) |
| İşlemci | Intel Core i5-12450H, 8 çekirdek / 12 iş parçacığı |
| Bellek | 16 GB |
| Disk | NVMe SSD (Intel SSDPEKNW512G) |
| VTYS | PostgreSQL 16.15, 64 bit; `shared_buffers` 128 MB, `work_mem` 4 MB, `effective_cache_size` 4 GB (varsayılan ayarlar); veritabanı boyutu 223 MB |
| Eklentiler | `pgcrypto` (parola hash'i), `btree_gist` (indirim EXCLUDE kısıtı) |
| Uygulama | Java 21 hedefli (JDK 23 ile `--release 21`), JavaFX 21.0.5, PostgreSQL JDBC sürücüsü 42.7.4, Maven 3.9.12 (Maven Wrapper) |
| Veri üretimi | Python 3.14, yalnızca standart kütüphane |

## 5.3 Tabloların oluşturulması

`sql/01_schema.sql` 22 tabloyu `store` şemasında oluşturur. Kısıtlar: 22 birincil anahtar, 33 yabancı anahtar, 10 UNIQUE, 33 CHECK ve 1 EXCLUDE. Önemli kısıtlar:

- Değer aralıkları: bakiye ≥ 0, fiyat ≥ 0, indirim yüzdesi 1–90, başarım puanı 5–100, yaş sınırı {3, 7, 12, 16, 18}, dil kodu iki harf.
- Durum alanları sabit listelerle sınırlı (`user_type`, `product_type`, sipariş, iade ve arkadaşlık durumları, cüzdan hareketi tipi, sahiplik kaynağı).
- Alanlar arası kurallar: cüzdan hareketinde satın alma negatif, yükleme ve iade pozitif; yüklemenin siparişi yok, diğerlerinin var. İade beklemedeyse karar tarihi boş, değilse dolu ve talepten sonra. Ücretsiz edinimin sipariş kalemi yok. Arkadaşlıkta `user_a < user_b`.
- `discounts` üzerinde `EXCLUDE USING gist (product_id WITH =, tsrange(start_at, end_at) WITH &&)`: aynı ürünün tarihleri çakışan iki indirimi olamaz.
- Bileşik yabancı anahtarlar: `play_sessions` ve `player_achievements` (player_id, game_id) → `library`. Oyuncu sahip olmadığı oyunu oynayamaz, başarımını açamaz.

**Silme kuralları.** Mali kayıtlar RESTRICT ile korunur; kişisel ve bağımlı veriler CASCADE ile silinir; kullanıcılar ve ürünler normalde silinmez, `is_active` / `is_listed` ile pasife alınır. Bütün yabancı anahtarlarda `ON UPDATE CASCADE` vardır.

| Yabancı anahtar | ON DELETE | Gerekçe |
| --- | --- | --- |
| players, publishers, admins → users | CASCADE | Alt sınıf satırı üst sınıfla birlikte silinir |
| orders.buyer_id, order_items.recipient_id, wallet_transactions.player_id → players | RESTRICT | Sipariş, kalem ve cüzdan hareketi mali kayıttır |
| order_items.order_id → orders | CASCADE | Kalem siparişin parçasıdır |
| order_items.product_id, library.product_id → products; dlcs.base_game_id → games; products.publisher_id → publishers | RESTRICT | Satılmış ya da sahip olunan ürün, DLC'si olan oyun ve ürünü olan yayıncı silinemez |
| wallet_transactions.order_id → orders; refunds.item_id → order_items | RESTRICT | Mali kayıtların bağlantısı korunur |
| library.item_id → order_items | SET NULL | Kalem silinse de sahiplik kalır |
| library, wishlist, friendships, play_sessions, player_achievements → players / library | CASCADE | Kişisel veri hesapla birlikte silinir |
| reviews.player_id → players | SET NULL | Değerlendirme "silinmiş kullanıcı" olarak kalır |
| refunds.decided_by → admins | SET NULL | Admin silinse de iade kaydı kalır |
| games, dlcs, discounts, game_genres, game_languages, achievements → products / games / genres | CASCADE | Ürüne bağımlı kayıtlar |

Bu kurallar `sql/tests/test_constraints.sql` ile denenmiştir (T-01–T-06): negatif bakiye, tekrarlanan kütüphane satırı, çakışan indirim ve sahip olunmayan oyuna oturum reddedilir; siparişli oyuncu silinemez, siparişsiz oyuncunun kişisel verileri silinir ve değerlendirmesi kalır; admin silinince iade kaydı kalır.

## 5.4 Görüntüler (view)

`sql/03_views.sql` sekiz view tanımlar. Ara raporda dört view vardı (`v_catalog`, `v_publisher_sales`, `v_player_profile`, `v_refund_eligibility`); diğer dördü uygulama yazılırken RLS'in engellediği ekranlar (S-11, S-12), arkadaş arama ve iade fonksiyonlarının süzmesiz uygunluk kontrolü (K-03) için eklendi. Oyuncuya veya yayıncıya özel view'lar satırları `app_user_id()`'ye göre süzer; admin bütün satırları görür. Süzme koşulu `CASE WHEN pg_has_role(current_user, 'admin_role', 'MEMBER') THEN true ELSE … = app_user_id() END` biçimindedir; `CASE` değerlendirme sırasını garanti ettiği için admin `app.user_id` ayarlanmadan da okuyabilir (K-07). Ekranların sorguları kullanıcı koşulunu yine de açıkça yazar (`WHERE buyer_id = app_user_id()`), böylece koşul indekse iner: `v_refund_eligibility`'de koşulsuz 456 ms, koşullu 0,07 ms.

| View | İçerik | Kullanıldığı yer |
| --- | --- | --- |
| `v_catalog` | Mağazadaki ürünler; o anki indirimle güncel fiyat, türler, yayıncı, tavsiye oranı ve değerlendirme sayısı | Mağaza, ürün detayı, istek listesi, sepet |
| `v_publisher_sales` | Yayıncı, ürün ve ay bazında satış adedi, brüt gelir, iade sayısı ve tutarı, net gelir, indirimle satılan adet ve gelir | Satış raporları |
| `v_player_profile` | Oyuncunun yaşı, bakiyesi, seviyesi, oyun sayısı, toplam oynama süresi, başarım sayısı ve puanı, arkadaş ve değerlendirme sayısı | Profil, sepet ve cüzdan (bakiye) |
| `v_player_directory` | Aktif oyuncuların adı ve ülkesi (kişisel olmayan alanlar) | Arkadaş arama, hediye alıcısı adı |
| `v_refund_eligibility_all` | Her sipariş kalemi için ödenen tutar, geçen gün, alıcının oynama süresi, sahiplik ve iade durumu (iç view, süzmesiz) | `request_refund`, `process_refund` (K-03) |
| `v_refund_eligibility` | Bir önceki view'ın oyuncuya göre süzülmüş hali, `is_eligible` ile | Siparişlerim, admin iade talepleri |
| `v_achievement_stats` (T) | Başarım başına sahip sayısı, açan sayısı ve açılma yüzdesi (kişisel veri içermez) | Başarımlarım, ürün detayı (S-11) |
| `v_library` (T) | Oyuncunun kütüphanesi; mağazadan kaldırılmış ürünlerin adıyla, DLC'nin ana oyunu, oynama süresi ve son oynama | Kütüphane, başarımlarım, ürün detayı (oynama süren), profil (değerlendirilen oyunların adı) (S-12) |

Türetilmiş nitelikler (bölüm 3) bu view'larda hesaplanır: `age` ve toplam oynama süresi `v_player_profile`'da, `current_price` ve `recommend_ratio` `v_catalog`'da, `unlock_pct` `v_achievement_stats`'ta.

## 5.5 Roller ve yetkiler

`sql/02_roles.sql` üç grup rolü (`player_role`, `publisher_role`, `admin_role`) ve dört giriş rolü (`app_auth`, `app_player`, `app_publisher`, `app_admin`) tanımlar. Önce `PUBLIC`'in şemadaki bütün tablo ve fonksiyon yetkileri kaldırılır (K-01), sonra her role yalnızca gerekenler verilir.

| Rol | SELECT | INSERT / UPDATE / DELETE | EXECUTE |
| --- | --- | --- | --- |
| `app_auth` | — | — | `authenticate` |
| `player_role` | `v_catalog`, `v_player_profile`, `v_player_directory`, `v_refund_eligibility`, `v_achievement_stats`, `v_library`, türler, başarımlar, değerlendirmeler; kendi satırları: kütüphane, istek listesi, arkadaşlık, başarımlar, oturumlar, siparişler, kalemler, cüzdan hareketleri | değerlendirme ve istek listesi; arkadaşlıkta ekleme, silme ve yalnızca `status` güncelleme | `create_order`, `purchase_item`, `finalize_order`, `request_refund`, `deposit`, `record_session`, `friend_library`, `change_password` |
| `publisher_role` | `v_publisher_sales`, türler; kendi ürünleri ve bunlara bağlı oyun, DLC, indirim, başarım, tür, dil satırları | aynı tablolarda ekleme ve güncelleme; indirim, tür ve dil satırlarında silme | `change_password` |
| `admin_role` | bütün tablo ve view'lar | `users.is_active` güncelleme; `users` ve `publishers`'a ekleme | `process_refund`, `create_publisher`, `change_password` |

Ara rapordaki kısıtlamalar korunmuştur: oyuncu bakiyesini, siparişini ve kütüphanesini doğrudan değiştiremez; yayıncı sipariş ve cüzdan tablolarına hiç erişemez. Ara rapordan farklar:

- Ara raporda `admin_role`'e bütün tablolarda ALL veriliyordu. Uygulamada admin bütün tabloları okur; doğrudan yazabildiği tek yerler `users.is_active` ve `users`/`publishers` satırı eklemedir. Uygulama yayıncı hesabını parolayı hash'leyen `create_publisher` fonksiyonuyla açar, iade onayı da `process_refund` ile yapılır. Böylece admin de mali kayıtları kurallar dışında değiştiremez.
- Ara raporda oyuncuya `play_sessions` üzerinde INSERT veriliyordu; oturum artık `record_session` fonksiyonuyla kaydedilir, fonksiyon geleceğe ve edinmeden önceye düşen oturumu reddeder (K-06).
- Satın alma ve iade ara rapordaki iki yordam yerine birkaç fonksiyonla yapılır (`purchase_products` → `create_order`, `purchase_item`, `finalize_order`, TK-04; iade talebi için `request_refund`).
- Ara rapor RLS'i yalnızca yayıncının kendi ürünlerini görmesi için öngörüyordu; uygulamada oyuncunun kişisel tabloları da RLS ile korunur.

**Row Level Security.** 16 tabloda RLS açıktır (41 politika). Oyuncu kütüphane, oturum, başarım, sipariş, kalem ve cüzdan tablolarında yalnızca kendi satırlarını görür; değerlendirme, istek listesi ve arkadaşlıkta yalnızca kendi satırını değiştirebilir. Yayıncı yalnızca kendi ürünlerini ve bunlara bağlı satırları görür ve değiştirir; yeni satırın kendisine ait olması `WITH CHECK` ile doğrulanır. Admin her şeyi görür. RLS testleri: T-14 ve değerlendirme RLS testi (`sql/tests/test_purchase_roles.sql`).

**SECURITY DEFINER fonksiyonlar.** Tablolara doğrudan yazma yetkisi olmayan roller işlemleri 15 fonksiyon üzerinden yapar. Her biri `SET search_path = store, pg_temp` ile tanımlıdır (arama yolu saldırısına karşı), kullanıcıyı `app_user_id()`'den alır ve iş kuralı ihlalinde kendi hata kodunu verir (`GS001`–`GS019`, ör. `GS001` bakiye yetersiz, `GS007` iade koşulları sağlanmıyor). Uygulama bu kodları Türkçe mesajlara çevirir (NFR-08).

## 5.6 Veri yükleme

Veri `data-gen/generate.py` ile üretilir (yalnızca Python standart kütüphanesi, sabit tohum 372; aynı komut her seferinde aynı veriyi üretir). Ara raporda Faker kütüphanesi planlanmıştı; ad ve tarih üretimi için standart kütüphane yettiği ve kurulumu sadeleştirdiği için kullanılmadı. Tarihler 15 Kasım 2026'ya göre geçmişe yayılır. Betik CSV yazar; `data-gen/load.sql` bunları `\copy` ile yükler, sequence'leri ayarlar, parolaları bcrypt ile hash'ler ve `ANALYZE` çalıştırır. Performans indeksleri yüklemeden sonra oluşturulur (TK-11).

**Tutarlılık kuralları:** Her oyuncunun olayları zaman sırasıyla dolaşılır; siparişe bakiye yetmiyorsa öncesine bir yükleme eklenir, böylece bakiye hiçbir anda negatif olmaz ve `wallet_balance` hareketlerin toplamına eşittir. Hediye yalnızca o tarihte kabul edilmiş arkadaşa yapılır. DLC yalnızca ana oyunu olan oyuncuya satılır. Oturumlar yalnızca sahip olunan oyunlarda ve edinmeden sonra, üst üste binmeden üretilir; başarım yalnızca oynanan oyunda, değerlendirme yalnızca en az 60 dakika oynanan oyunda yazılır. İndirimli satışlar indirim süresine düşer ve o indirimin fiyatıyla yazılır.

| Tablo | Satır | `\copy` süresi |
| --- | --- | --- |
| play_sessions | 597.641 | ~26 sn |
| player_achievements | 399.376 | ~18 sn |
| wallet_transactions | 262.510 | 1,7 sn |
| library | 180.237 | 2,3 sn |
| order_items | 165.037 | 2,1 sn |
| orders | 100.016 | 0,5 sn |
| wishlist | 60.001 | 2,2 sn |
| friendships | 40.001 | 0,3 sn |
| reviews | 39.955 | 1,6 sn |
| achievements | 30.686 | 0,2 sn |
| users | 20.114 | 0,1 sn |
| players | 20.007 | |
| discounts | 5.559 | |
| game_languages, refunds, products, game_genres, dlcs, games, publishers, genres, admins | 4.288; 4.126; 4.005; 2.729; 2.502; 1.503; 101; 15; 6 | toplam < 0,3 sn |
| **Toplam** | **~1,94 milyon** | **`generate.py` ~40 sn; `load.sql` ~56 sn** |

Satır sayıları 1 Aralık'ta ölçüldü; `demo.sql`'in eklediği demo hesapları ve test sırasında yapılan birkaç işlem dahildir (üretilen veri: ör. `play_sessions` 597.631). Ana işlem tabloları ara rapordaki 250.000 satır hedefini aşar (NFR-01). Yükleme süresini en çok `play_sessions` ve `player_achievements` belirler: her satırda `library`'ye bileşik yabancı anahtar kontrolü yapılır. Değerlendirme trigger'ı yükleme sırasında kapatılır (aksi halde her değerlendirme için indekssiz 600 bin satır taranırdı); kurala uyum veri testiyle ayrıca kontrol edilir.

**Veri testleri:** `sql/tests/test_data_load.sql` (19 kontrol; ör. T-15: 20.000 oyuncunun hepsinde bakiye = hareket toplamı; sipariş tutarı = kalem toplamı) ve `sql/tests/test_data_activity.sql` (13 kontrol; ör. T-17: oturumlar edinmeden sonra ve üst üste binmeden). Hepsi geçti.

**Demo verisi:** `data-gen/demo.sql` demo hesaplarını (oyuncu, arkadaşı, yayıncı, admin) ve demo senaryosunun gerektirdiği güncel tarihli kayıtları (şu an geçerli bir indirim, bekleyen iade talebi vb.) ekler; tekrar çalıştırılabilir ve 10 hazırlık kontrolü yapar.

## 5.7 İndeksler

Birincil anahtar, UNIQUE ve EXCLUDE kısıtları indekslerini kendileri oluşturur. `sql/05_indexes.sql` bunlara ek olarak yedi B-tree indeks tanımlar. Her biri için ekranların ve sorguların yaptığı aramalar esas alındı; etkileri 5.8'de ölçüldü.

| İndeks | Hızlandırdığı iş | Ölçülen etki |
| --- | --- | --- |
| `ix_play_sessions_player_game` (player_id, game_id) | Oyuncunun bir oyundaki toplam süresi: iade uygunluğu, değerlendirme trigger'ı, kütüphane; sorgu 6'nın NOT EXISTS araması. Bileşik yabancı anahtarın indeksi PostgreSQL'de kendiliğinden oluşmaz; iade sonrası CASCADE silmeyi de hızlandırır | Tekil arama ~1.170×; sorgu 6'da 1,6× |
| `ix_play_sessions_start_time` (start_time) | Tarih aralığına göre oynama: sorgu 5, son haftanın oyunları | Dar aralıkta 1,5×; sorgu 5'te (son 6 ay, oturumların %56'sı) kullanılmıyor |
| `ix_orders_buyer_date` (buyer_id, order_date) | Siparişlerim ekranı, sorgu 7 | ~210× |
| `ix_order_items_product` (product_id) | Yayıncı satış raporu (`v_publisher_sales`), sorgu 1–3 | Tipik yayıncıda 8,3×; en büyük yayıncıda (satışların %19'u) kullanılmıyor |
| `ix_player_achievements_game_ach` (game_id, ach_no) | Başarım açılma sayıları ve nadirlik yüzdesi, sorgu 4 | Tek oyunda 3,1×; sorgu 4'te 1,1× |
| `ix_wallet_tx_player_created` (player_id, created_at) | Cüzdan ekranı (hareketler tarih sırasıyla) | ~430× |
| `ix_discounts_product_period` (product_id, start_at, end_at) | Bir ürünün o anki indirimi (`v_catalog`, sorgu 3) | Gereksiz: indeks olmadan aynı aramayı EXCLUDE kısıtının GiST indeksi 0,06 ms'de yapıyor |

## 5.8 Sorgu tasarımları

Her sorgu en az 3 tablolu JOIN, bir alt sorgu veya CTE ve GROUP BY/HAVING ya da window fonksiyonu içerir. Sorular ara rapordaki yedi sorguyla aynıdır; ara raporda alt sorgusu olmayan sorgulara (1, 2 ve 5) şartı karşılamak için anlamlı birer CTE eklendi (S-04). Sorguların tamamı `sql/06_queries.sql`'dedir (raporun ekinde); uygulamadaki Analitik raporlar ekranı da aynı metni çalıştırır. Süreler 1 Aralık'ta tam veride, performans indeksleriyle, bir ısınmadan sonra iki ölçümün ortalamasıdır; maliyet, planlayıcının tahmini toplam maliyetidir (keyfi birim).

| # | Soru | JOIN | Alt sorgu / CTE | Gruplama | Window | Satır | Maliyet | Süre |
| --- | --- | --- | --- | --- | --- | --- | --- | --- |
| 1 | Tür bazında gelir ve oyuncu başına oynama | 5 tablo | CTE + korelasyonlu alt sorgu | GROUP BY + HAVING | — | 15 | 22.207 | 6,3 sn |
| 2 | Her yayıncının son 12 ayda en çok kazandıran 3 oyunu | 5 tablo | 2 CTE | GROUP BY | RANK() | 287 | 3.452 | 1,0 sn |
| 3 | İndirimin günlük satışa etkisi, indirim oranı aralıklarına göre | 4 tablo | 2 CTE + NOT EXISTS | GROUP BY | — | 3 | 12.151 | 0,46 sn |
| 4 | En nadir 10 başarım | 4 tablo | CTE | GROUP BY + HAVING | — | 10 | 22.697 | 0,84 sn |
| 5 (T) | Oyuncuların son 6 aydaki aylık oynaması ve önceki aya göre değişim | 3 tablo | CTE | GROUP BY | LAG() | 57.753 | 130.990 | 1,5 sn |
| 6 (T) | Satın alıp hiç oynamadığı oyunu en çok olanlar | 4 tablo | NOT EXISTS | GROUP BY + HAVING | — | 20 | 29.800 | 0,44 sn |
| 7 (T) | Ülke ortalamasının üstünde harcayan oyuncular ve en çok oynadıkları tür | 6 tablo | 3 CTE + korelasyonlu alt sorgu | GROUP BY | ROW_NUMBER() | 50 | 634.854 | 2,2 sn |

### Sorgu 1 · Tür bazında gelir ve oyuncu başına ortalama oynama

*Soru:* Hangi türler en çok gelir getiriyor ve o türde oyuncu başına ne kadar oynanıyor? Yalnızca 500'den fazla satışı olan türler. Gelir nettir (onaylanan iadeler düşülür).

*Örnek çıktı:*

| genre | units_sold | revenue | avg_minutes_per_player |
| --- | --- | --- | --- |
| Aksiyon | 35.642 | 11.346.746,04 | 834,0 |
| Macera | 35.195 | 11.067.234,12 | 802,3 |
| RPG | 20.947 | 5.291.490,05 | 616,0 |

*Maliyet analizi:* En pahalı sorgu (6,3 sn). Gelir kısmı ucuzdur: `order_items` (165 bin) ve `refunds` sırayla okunup hash join yapılır, ürün ve tür eşlemesi indeksle bulunur. Süreyi `genre_play` CTE'si belirler: planlayıcı CTE'yi korelasyonlu alt sorgunun içine yerleştirir ve tür başına bir kez, 15 kez çalıştırır (`loops=15`); her seferinde 597 bin oturum taranıp `count(DISTINCT player_id)` için ~72 bin satır sıralanır (toplam ~1,07 milyon satır sıralama, disk üstü geçici dosya kullanılır). CTE'yi `MATERIALIZED` yapmak süreyi değiştirmedi (4,1 → 4,0 sn, EXPLAIN yükü olmadan); maliyet sıralamanın kendisindedir. İndeks karşılaştırması: `ix_order_items_product` kullanılmıyor, indeksli ve indekssiz süre aynı (tablonun tamamı okunuyor).

### Sorgu 2 · Her yayıncının en çok kazandıran 3 oyunu

*Soru:* Her yayıncının son 12 ayda en çok net gelir getiren 3 oyunu. Eşit gelirde RANK aynı sırayı verir.

*Örnek çıktı:*

| company_name | title | units_sold | revenue | rank |
| --- | --- | --- | --- | --- |
| Anadolu Digital | Son City: Son Savaş | 101 | 25.248,99 | 1 |
| Anadolu Digital | Karanlık Fortress Origins | 38 | 22.799,62 | 2 |
| Anadolu Digital | Hollow Legend: Uyanış | 23 | 20.699,77 | 3 |

*Maliyet analizi:* Kalemler ve iadeler hash join ile birleşir; tarih filtresi için her kalemin siparişi birincil anahtar indeksiyle bulunur (162 bin döngü, sorgunun çoğu bu). Oyun başına toplam (1.430 satır) sıralanıp `RANK()` uygulanır, sonra 101 yayıncıyla birleşir. Window fonksiyonu küçük bir ara sonuç üzerinde çalıştığı için ucuzdur.

### Sorgu 3 · İndirimler satışı artırıyor mu?

*Soru:* İndirimden önceki 7 gün ile indirim süresindeki günlük ortalama satış, indirim oranı aralıklarına göre. Yalnızca bitmiş indirimler ve indirimden en az 7 gün önce çıkmış ürünler; önceki 7 günde başka indirimi olan ürünler NOT EXISTS ile dışarıda bırakılır.

*Örnek çıktı:*

| discount_band | discounts | daily_before | daily_during | change_pct |
| --- | --- | --- | --- | --- |
| %10–24 | 1.506 | 0,034 | 0,109 | 220,8 |
| %25–49 | 2.007 | 0,028 | 0,088 | 219,9 |
| %50–75 | 2.045 | 0,031 | 0,088 | 184,7 |

*Maliyet analizi:* Değerlendirilecek 5.558 indirim için satışlar `ix_order_items_product` ile ürün başına aranır (indirim başına ~48 kalem); NOT EXISTS araması EXCLUDE kısıtının GiST indeksine iner. Tablonun küçük bir kısmı seçildiği için indeks yolu ucuzdur (0,46 sn).

### Sorgu 4 · En nadir 10 başarım

*Soru:* Sahiplerinin en azının açabildiği 10 başarım; en az 100 sahibi olan oyunlar, en az bir kez açılmış başarımlar. Oran, oyuna sahip olanların yüzde kaçının başarımı açtığıdır.

*Örnek çıktı:*

| game | achievement | points | owners | unlocked | unlock_pct |
| --- | --- | --- | --- | --- | --- |
| Frozen Legend | Kusursuz Collector | 75 | 2.695 | 4 | 0,15 |
| Fallen Journey Racing | Swift Hayatta Kalan | 15 | 447 | 1 | 0,22 |

*Maliyet analizi:* Sahip sayıları `library` sırayla okunarak bir kez hesaplanır (CTE). Başarımlar ve oyunlar birincil anahtar sırasıyla merge join edilir; her başarımın açılmaları `player_achievements` indeksinde aranır (6.075 döngü, toplam 260 bin satır). İndeks karşılaştırması: `ix_player_achievements_game_ach` ile 844 ms, indekssiz 895 ms (1,1×); tablonun büyük kısmı okunduğu için fark küçük.

### Sorgu 5 (T) · Aylık oynama ve önceki aya göre değişim

*Soru:* Oyuncuların son 6 aydaki aylık toplam oynama süresi ve oynadıkları bir önceki aya göre değişim (`LAG`). Filtre `date_trunc('month', now()) - interval '6 months'` olduğu için içinde bulunulan ay da sonuçta yer alır (6 tam ay ve bu ay). Oyuncunun hiç oynamadığı ay satır olarak çıkmaz; `prev_minutes` oynadığı bir önceki aya aittir.

*Örnek çıktı:*

| username | month | minutes | prev_minutes | change |
| --- | --- | --- | --- | --- |
| ahmet1026 | 2026-07-01 | 110 | | |
| ahmet1026 | 2026-08-01 | 150 | 110 | 40 |
| ahmet1026 | 2026-09-01 | 89 | 150 | −61 |

*Maliyet analizi:* Son 6 ay oturumların ~%55'ini (305 bin satır) seçer. Planlayıcı tarih indeksini kullanmaz; seçicilik düşük olduğu için tabloyu başka bir indeks sırasıyla okur, oyuncu ve kullanıcı tablolarıyla hash join yapar, ay başına gruplar ve `LAG()` için sıralar. En yüksek tahmini maliyet sıralamalardadır (57 bin sonuç satırı). İndeks karşılaştırması: `ix_play_sessions_start_time` olsa da olmasa da aynı plan, 1,0×. Aynı indeks dar bir aralıkta (son hafta) 1,5× hızlandırıyor.

### Sorgu 6 (T) · Satın alıp hiç oynamadığı oyunu en çok olanlar

*Soru:* Kütüphanesinde oturumu olmayan oyun sayısı en yüksek 20 oyuncu (en az 3 oynanmamış oyun) ve bu oyunlara ödenen tutar.

*Örnek çıktı:*

| username | unplayed_count | unplayed_value |
| --- | --- | --- |
| nazliacar | 35 | 11.044,65 |
| emre2705 | 34 | 11.569,66 |
| annajones3 | 33 | 8.669,67 |

*Maliyet analizi:* PostgreSQL sorguyu iki paralel işçiyle çalıştırır. Kütüphanedeki her oyun için NOT EXISTS, `ix_play_sessions_player_game` üzerinde Index Only Scan yapar (137 bin arama, tablonun kendisine gitmeden). İndeks karşılaştırması: indeksli 332 ms, indekssiz 536 ms (1,6×). İlginç bir sonuç: indeksli plan 414.730 blok, indekssiz plan 8.485 blok okuyor; buna rağmen indeksli plan daha hızlı, çünkü blokların hepsi bellekten geliyor ve her arama yalnızca küçük bir indeks aralığını tarıyor.

### Sorgu 7 (T) · Ülke ortalamasının üstünde harcayan oyuncular

*Soru:* Net harcaması (harcamalar eksi iadeler) kendi ülkesinin ortalamasından fazla olan oyuncular ve en çok oynadıkları tür (`ROW_NUMBER()`), en çok harcayan 50.

*Örnek çıktı:*

| username | country | spent | country_avg | top_genre |
| --- | --- | --- | --- | --- |
| selin788 | GB | 72.384,39 | 2.674,73 | Aksiyon |
| annajones3 | TR | 58.216,73 | 2.482,38 | Aksiyon |
| jamesaydin2 | TR | 57.937,91 | 2.482,38 | Aksiyon |

*Maliyet analizi (yazım farkı):* İlk sürümde korelasyonlu alt sorgu ülke ortalamasını her oyuncu için 20.000 satırlık harcama CTE'si üzerinden yeniden hesaplıyordu; sorgu ~19 sn sürdü ve hiçbir indeks bunu düzeltemez. Ülke ortalamaları ayrı bir CTE'de bir kez hesaplanıp alt sorgu 7 satırlık bu tabloya bağlanınca süre ~2 sn'ye indi (alt sorgu hâlâ korelasyonlu: 16.549 kez çalışıyor ama her seferinde tek satır okuyor). Kalan süreyi en çok oynanan türün bulunması belirler: 600 bin oturum türlerle birleşip oyuncu ve tür başına gruplanır ve `ROW_NUMBER()` için sıralanır. Tahmini maliyetin yüksek görünmesi (634.854) CTE'lerin defalarca tarandığı varsayımından kaynaklanır; gerçek süre 2,2 sn.

### İndeks karşılaştırması

Ölçüm `sql/07_index_benchmark.sql` ile yapıldı: her indeks bir alt transaction'da `DROP INDEX` ile kaldırılıp iş tekrar ölçülür, sonra geri alınır; her satır bir ısınma ve üç ölçümün ortalamasıdır (25 Kasım, aynı ortam).

| İş | İndeks | İndeksli plan | İndeksli | İndekssiz plan | İndekssiz | Hızlanma |
| --- | --- | --- | --- | --- | --- | --- |
| Oyuncunun bir oyundaki süresi | ix_play_sessions_player_game | Index Scan | 0,05 ms | Seq Scan | 63,4 ms | ~1.170× |
| Oyuncunun son 50 cüzdan hareketi | ix_wallet_tx_player_created | Index Scan | 0,15 ms | Seq Scan | 65,5 ms | ~430× |
| Oyuncunun son 20 siparişi | ix_orders_buyer_date | Index Scan | 0,06 ms | Seq Scan | 13,0 ms | ~210× |
| Tipik yayıncının satış raporu | ix_order_items_product | Bitmap Index Scan | 5,8 ms | Seq Scan | 48,6 ms | 8,3× |
| Bir oyunun başarım açılma sayıları | ix_player_achievements_game_ach | Bitmap Index Scan | 20,4 ms | Seq Scan | 63,7 ms | 3,1× |
| Bir ürünün o anki indirimi | ix_discounts_product_period | Index Scan | 0,03 ms | GiST (EXCLUDE) | 0,06 ms | 2,2× |
| Sorgu 6 | ix_play_sessions_player_game | Index Only Scan | 332 ms | Seq Scan | 536 ms | 1,6× |
| Son haftanın en çok oynanan oyunları | ix_play_sessions_start_time | Index Scan | 71 ms | Seq Scan | 110 ms | 1,5× |
| Sorgu 4 | ix_player_achievements_game_ach | Index Scan | 844 ms | Seq Scan | 895 ms | 1,1× |
| Sorgu 5 | ix_play_sessions_start_time | (diğer indeks) | 2.077 ms | aynı plan | 2.198 ms | 1,0× |
| Sorgu 1 | ix_order_items_product | Seq Scan | 6.166 ms | Seq Scan | 5.979 ms | 1,0× |
| En büyük yayıncının raporu (satışların %19'u) | ix_order_items_product | Seq Scan | 195 ms | Seq Scan | 197 ms | 1,0× |

*Değerlendirme:*

- **İndeks, tablonun küçük bir kısmını seçen aramalarda belirleyici.** Ekranların ve iş kurallarının yaptığı tekil aramalar (bir oyuncunun cüzdanı, siparişleri, bir oyundaki süresi) indeksle milisaniyenin altına iniyor (210–1.170 kat); indeks yokken her biri 100–600 bin satırlık tabloyu baştan sona okuyor.
- **Seçicilik düştükçe fayda kayboluyor.** Aynı rapor tipik bir yayıncıda indeksi kullanıyor (8,3×), satışların %19'una sahip yayıncıda planlayıcı tabloyu sırayla okumayı seçiyor. Tarih indeksi de son hafta için kullanılıyor, oturumların yarısını seçen son 6 ay için kullanılmıyor.
- **Büyük analitik sorgularda süreyi gruplama ve sıralama belirliyor;** indeks %0–10 fark yaratıyor.
- **`ix_discounts_product_period` gereksiz:** EXCLUDE kısıtının GiST indeksi aynı aramayı yapabiliyor; bu indeks yalnızca yazma maliyeti ekliyor ve silinebilir.

Uygulamanın Performans ekranı (admin) aynı karşılaştırmayı canlı gösterir: seçilen iş önce indekslerle, sonra aynı transaction içinde `SET LOCAL enable_indexscan / enable_indexonlyscan / enable_bitmapscan = off` ile ölçülür ve `ROLLBACK` yapılır. `DROP INDEX` kullanılmaz, çünkü uygulamanın rolü tabloların sahibi değildir ve DDL tabloyu kilitlerdi (S-10). Örnek: "son 20 sipariş" 0,03 ms (Index Scan Backward) / 4,4 ms (Seq Scan).

## 5.9 Transaction yönetimi

Birden fazla tabloyu değiştiren her işlem tek bir transaction'dır. Uygulamada `Tx.inTransaction` yardımcısı `setAutoCommit(false)` ile başlar, iş bitince `COMMIT`, herhangi bir hata olursa `ROLLBACK` yapar ve bağlantıyı eski haline döndürür. Yalıtım düzeyi varsayılan READ COMMITTED'dır; eşzamanlı değişiklikler satır kilidiyle sıraya sokulur (TK-05).

**Satın alma ve hediye (FR-04):**

```
BEGIN
  create_order()                         → order_id
  purchase_item(order_id, ürün, alıcı)   (sepetteki her satır için)
  finalize_order(order_id)               → toplam
COMMIT   (hata varsa ROLLBACK)
```

- `purchase_item` önce oyuncunun `players` satırını `SELECT … FOR UPDATE` ile kilitler; aynı oyuncunun eşzamanlı ikinci alışverişi bu satırda bekler.
- Her satırda kurallar kontrol edilir: bakiye (`GS001`), alıcının ürüne zaten sahip olması (`GS002`), DLC'nin ana oyunu (`GS003`), ürünün satışta olması (`GS004`), hediyede arkadaşlık (`GS005`). Fiyat o anki indirimle veritabanında hesaplanır; bakiye düşülür, kalem ve kütüphane satırı yazılır; ürün alıcının istek listesindeyse oradan silinir (BR-19).
- `finalize_order` toplamı yazar ve tek bir `PURCHASE` cüzdan hareketi ekler; kalemsiz sipariş `GS006`.
- Fonksiyonlar siparişin aynı transaction'da açıldığını kontrol eder (`order_date = now()`, aksi halde `GS014`); sepet parça parça, ayrı transaction'larda satın alınamaz.
- Bir satır reddedilirse bütün sepet geri alınır: sipariş, kalemler, kütüphane ve bakiye hiç değişmemiş olur. Uygulama reddedilen satırı ve nedenini gösterir.

**İade (FR-08, FR-18):** Oyuncu talebi tek bir `request_refund` çağrısıyla açar (koşullar: ödeyen kişi, 14 gün, alıcının oynama süresi 2 saatten az; bekleyen talep varsa `GS013`). Admin onayı `process_refund`'dır ve uygulamada açık bir transaction içinde çağrılır:

- Talep satırı `FOR UPDATE` ile kilitlenir; sonuçlanmış talep `GS008`.
- Uygunluk onay anında tekrar kontrol edilir; 14 gün kuralı talebin açıldığı ana göre değerlendirilir (K-04).
- Talep `APPROVED` yapılır, ödeyenin cüzdanına `REFUND` hareketi yazılır ve bakiye artar, ürün alıcının kütüphanesinden silinir (oturum ve başarım kayıtları CASCADE ile gider); iade edilen bir oyunsa ona bağlı DLC'ler de otomatik iade edilir (TK-13). Siparişin durumu `PARTIALLY_REFUNDED` veya `REFUNDED` olur.
- Herhangi bir adım hata verirse hiçbir değişiklik kalmaz.

**Diğer işlemler:** Yayıncının ürün eklemesi ve düzenlemesi (`products` + `games`/`dlcs` + `game_genres` + `game_languages`) tek transaction'dır. Bakiye yükleme (`deposit`), oturum kaydı (`record_session`), yayıncı hesabı açma (`create_publisher`) ve parola değiştirme (`change_password`) tek fonksiyon çağrısıdır; fonksiyon kendi içinde atomiktir.

**Testler:**

| Test | Senaryo | Sonuç |
| --- | --- | --- |
| T-07 | Başarılı satın alma | Sipariş, kalemler, kütüphane, hareket ve bakiye tutarlı |
| T-08 | Bakiyesi yetmeyen sepet | `GS001`, hiçbir kayıt kalmadı |
| T-09 | Üçüncü ürünü zaten sahip olunan sepet | `GS002`, ilk iki ürün ve bakiye geri alındı |
| T-11 | İki `psql` oturumunda aynı oyuncu için eşzamanlı satın alma; birincisi COMMIT etmeden ikincisi başlar, bakiye yalnızca birine yeter (`sql/tests/t11/`) | İkinci oturum `FOR UPDATE` kilidinde bekledi; birincisi commit edince bakiye yetersiz hatasıyla geri alındı |
| K-05 | Aynı kalem için iki oturumda eşzamanlı iade talebi | İkinci oturum `GS013` aldı, tabloda tek talep kaldı |
| T-26, T-27 | İade onayı (DLC'li oyun dahil), geç onay | Bakiye, kütüphane ve sipariş durumu doğru; DLC'ler otomatik iade edildi |
| T-22 | Arayüzden T-08 ve T-09 | Türkçe mesaj; bakiye ve kütüphane değişmedi |

Bütün transaction ve rol testleri geçti: `test_purchase_roles.sql` 12/12, `test_refunds_sessions.sql` 12/12, `test_constraints.sql` 6/6.
