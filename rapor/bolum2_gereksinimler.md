# 2. Gereksinim Analizi

*Son rapor taslağı (T, 2 Aralık). Kaynak: ara rapor bölüm 3, `docs/02-gereksinimler.md`, açık sorular ve kararlar (`docs/10`, `docs/05`), test planı (`docs/07`). Ara rapordaki gereksinimler numaralandırıldı, uygulamaya geçerken netleşen kurallar eklendi (2.5).*

Sistem beş temel alanı destekler: katalog, satın alma ve cüzdan, kütüphane ve oynama, sosyal özellikler, raporlama ve yönetim. Gereksinimler üç grupta toplanır: iş kuralları (BR), fonksiyonel gereksinimler (FR) ve fonksiyonel olmayan gereksinimler (NFR). Her iş kuralı için nerede zorlandığı, her fonksiyonel gereksinim için hangi ekranda ve hangi veritabanı nesnesiyle karşılandığı belirtilmiştir.

## 2.1 İş kuralları

Mümkün olan her kural veritabanında zorlanır (kısıt, saklı fonksiyon, trigger); böylece uygulamadaki bir hata ya da doğrudan SQL ile kural delinemez. Uygulama yalnızca kuralın hata kodunu Türkçe mesaja çevirir.

| No | Kural | Nerede zorlanır | Test |
| --- | --- | --- | --- |
| BR-01 | Bir oyuncu aynı ürüne yalnızca bir kez sahip olabilir; sahip olduğu ürünü tekrar satın alamaz veya hediye olarak alamaz | `library` birincil anahtarı (player_id, product_id); `purchase_item` kontrolü (`GS002`) | T-02, T-09 |
| BR-02 | Satın alma yalnızca bakiye yeterliyse olur; bakiye hiçbir zaman negatif olamaz | `CHECK (wallet_balance >= 0)`; `purchase_item` oyuncu satırını `FOR UPDATE` ile kilitler (`GS001`) | T-01, T-08, T-11 |
| BR-03 | Bir DLC tek bir ana oyuna aittir; ana oyuna sahip olmayan DLC alamaz | `dlcs.base_game_id NOT NULL`; `purchase_item` kontrolü (`GS003`) | T-10 |
| BR-04a | Oyuncu yalnızca kütüphanesindeki oyunu oynayabilir ve başarımını açabilir | `play_sessions` ve `player_achievements` üzerinde `library`'ye bileşik yabancı anahtar | T-04, T-17 |
| BR-04b | Oyuncu yalnızca sahip olduğu ve toplam en az 1 saat oynadığı oyuna değerlendirme yazabilir | `reviews` üzerinde trigger (`trg_reviews_rules`) | T-25 |
| BR-05 | Alıcının toplam oynama süresi 2 saatten az ve satın almadan bu yana 14 gün geçmemişse iade edilebilir | `v_refund_eligibility`; `request_refund` ve `process_refund` içinde tekrar kontrol (`GS007`) | T-12 |
| BR-06 | Sipariş kaleminde satın alma anındaki fiyat ve indirim oranı saklanır; sonraki fiyat değişikliği geçmiş siparişi etkilemez | `order_items.unit_price`, `discount_pct` | T-07, T-32 |
| BR-07 | Bir üründe aynı anda en fazla bir aktif indirim olur; oran %1–%90 | `EXCLUDE USING gist` ve CHECK | T-03 |
| BR-08 | Satışı yapılmış ürün ve kullanıcı silinmez, pasife alınır; mali kayıtlar korunur | `ON DELETE RESTRICT` (siparişler, kalemler, cüzdan hareketleri); `is_listed`, `is_active` | T-05 |
| BR-09 | Bir sipariş kalemi en fazla bir kez iade edilir; bekleyen talep varken yenisi açılamaz | `refunds.item_id UNIQUE`; `request_refund` (`GS013`) | T-12 |
| BR-10 | Bakiye yükleme hiçbir siparişe bağlı değildir; harcama ve iade bir siparişe bağlıdır | `wallet_transactions` üzerinde CHECK | T-15 |
| BR-11 | Harcama negatif, yükleme ve iade pozitif tutarla yazılır | `wallet_transactions` üzerinde CHECK | T-15 |
| BR-12 | Arkadaşlık tek satırda tutulur; isteği gönderen taraflardan biridir | `CHECK (user_a < user_b)`, `CHECK (requester_id IN (user_a, user_b))` | — |
| BR-13 | Mağazadan kaldırılmış bir ürün de koşulları sağlıyorsa iade edilebilir; iade ürünü mağazaya geri eklemez | `process_refund` `is_listed` değerine bakmaz | T-26 |
| BR-14 | İade onaylanınca ürün kütüphaneden çıkar; o oyunun oturum ve başarım kayıtları da silinir | `play_sessions`, `player_achievements` → `library` `ON DELETE CASCADE` | T-12 |
| BR-15 | Aynı sepette bir ürün hem kendine hem farklı arkadaşlara alınabilir | `UNIQUE (order_id, product_id, recipient_id)` | — |
| BR-16 | Hediye yalnızca kabul edilmiş arkadaşa gönderilebilir | `purchase_item` kontrolü (`GS005`) | T-28 |
| BR-17 | Ana oyun iade edilince oyuncunun o oyuna ait ücretli DLC'leri de iade edilir ve parası geri verilir; ücretsiz veya hediye alınmış DLC'ler yalnızca kütüphaneden çıkar | `process_refund` | T-27 |
| BR-18 | Hediye edilen ürünün iadesini yalnızca ödeyen ister; para ödeyene döner, ürün alıcının kütüphanesinden çıkar, uygunlukta alıcının oynama süresi esas alınır | `request_refund` (`GS010`), `v_refund_eligibility` | T-29 |
| BR-19 | Satın alınan veya hediye edilen ürün alıcının istek listesinden çıkar | `purchase_item` | T-35 |

## 2.2 Fonksiyonel gereksinimler

| No | Gereksinim | Rol | Ekran | Veritabanı karşılığı |
| --- | --- | --- | --- | --- |
| FR-01 | Giriş yapma; role göre menünün açılması | Hepsi | Giriş | `authenticate`, rol başına giriş rolü |
| FR-02 | Ürünleri ada, türe, fiyata ve yayıncıya göre arama; indirimdeki ürünleri listeleme | Oyuncu | Mağaza | `v_catalog` |
| FR-03 | Ürün detayında güncel fiyat, DLC'ler, başarımlar ve değerlendirmeler | Oyuncu | Ürün detayı | `v_catalog`, `v_achievement_stats`, `reviews` |
| FR-04 | Sepete ekleme; kendine satın alma veya arkadaşa hediye etme (tek transaction) | Oyuncu | Sepet | `create_order`, `purchase_item`, `finalize_order` |
| FR-05 | Bakiye yükleme ve cüzdan hareketlerini görme | Oyuncu | Cüzdan | `deposit`, `wallet_transactions` |
| FR-06 | Kütüphaneyi görme; oyunu başlatıp bitirme (oturum kaydı) | Oyuncu | Kütüphane | `v_library`, `record_session` |
| FR-07 | Açılan ve açılmayan başarımları nadirlik yüzdesiyle görme | Oyuncu | Başarımlarım | `v_library`, `v_achievement_stats` |
| FR-08 | Sipariş geçmişi; iade talebi açma ve durumunu izleme | Oyuncu | Siparişlerim | `v_refund_eligibility`, `request_refund` |
| FR-09 | Arkadaş arama, istek gönderme ve kabul etme; arkadaşın kütüphanesini görme | Oyuncu | Arkadaşlar | `v_player_directory`, `friendships`, `friend_library` |
| FR-10 | İstek listesi; listedeki ürünlerden indirime girenleri görme | Oyuncu | İstek listesi | `wishlist`, `v_catalog` |
| FR-11 | Değerlendirme yazma, düzenleme ve silme | Oyuncu | Ürün detayı, Profil | `reviews` (trigger, RLS) |
| FR-12 | Profilde oyun sayısı, toplam oynama süresi, başarım puanı ve değerlendirmeler | Oyuncu | Profil | `v_player_profile` |
| FR-13 | Oyun veya DLC ekleme, düzenleme, mağazadan kaldırma | Yayıncı | Ürünlerim | `products`, `games`, `dlcs`, `game_genres`, `game_languages` (RLS) |
| FR-14 | Taban fiyatı değiştirme, süreli indirim tanımlama | Yayıncı | Fiyat ve indirim | `products`, `discounts` (RLS) |
| FR-15 | Oyuna başarım ekleme ve düzenleme | Yayıncı | Başarımlar | `achievements` (RLS) |
| FR-16 | Aylık satış, gelir, en çok satanlar, indirim etkisi ve iade raporları | Yayıncı | Satış raporları | `v_publisher_sales` |
| FR-17 | Kullanıcı arama, hesabı pasife alma, yayıncı hesabı açma | Admin | Kullanıcı yönetimi | `users.is_active`, `create_publisher` |
| FR-18 | Bekleyen iade taleplerini uygunluk bilgisiyle görme, onaylama veya reddetme | Admin | İade talepleri | `v_refund_eligibility`, `process_refund` |
| FR-19 | 7 analitik sorgunun sonuçlarını görme | Admin | Analitik raporlar | `sql/06_queries.sql` |
| FR-20 | Seçilen işi indeksli ve indekssiz çalıştırıp süre ve planı karşılaştırma | Admin | Performans | `EXPLAIN ANALYZE`, `SET LOCAL enable_*` |
| FR-21 | Açık/koyu tema ve yazı boyutu seçme (bu bilgisayarda hatırlanır); kendi parolasını değiştirme | Hepsi | Ayarlar | `change_password` |

21 gereksinimin hepsi uygulamada karşılandı; ekranlar bölüm 6'da gösterilmiştir.

## 2.3 Fonksiyonel olmayan gereksinimler

| No | Gereksinim | Ölçüt | Nasıl sağlandı |
| --- | --- | --- | --- |
| NFR-01 | Veri hacmi | Ana işlem tablolarında en az 250.000 satır | `play_sessions` 597 bin, `player_achievements` 399 bin, `wallet_transactions` 262 bin (T-16) |
| NFR-02 | Toplu yükleme | Tekli INSERT yok | Python ile CSV üretimi, `\copy` ile yükleme; toplam ~56 sn (bölüm 5.6) |
| NFR-03 | Tutarlılık | Çok tablolu her yazma işlemi tek transaction; hata olursa ROLLBACK | Satın alma, hediye, iade ve ürün düzenleme tek transaction (bölüm 5.9; T-07–T-09) |
| NFR-04 | Eşzamanlılık | Eşzamanlı iki satın almada bakiye negatife düşmez | Oyuncu satırına `FOR UPDATE` kilidi (T-11) |
| NFR-05 | Güvenlik | Uygulama rolün yetkileriyle bağlanır; oyuncu bakiyesini doğrudan değiştiremez; parolalar hash'li | GRANT/REVOKE, RLS, `SECURITY DEFINER` fonksiyonlar, bcrypt; bütün sorgular `PreparedStatement` ile parametreli, SQL enjeksiyonu denemesi etkisiz (T-13, T-14, T-24, T-30) |
| NFR-06 | Performans | Her performans indeksinin etkisi ölçülür | `EXPLAIN ANALYZE` ile indeksli/indekssiz ölçüm (bölüm 5.8; T-18) |
| NFR-07 | Taşınabilirlik | Kurulum yalnızca README'deki adımlarla, sıfırdan yapılabilir | README kurulum adımları |
| NFR-08 | Kullanılabilirlik | Hata mesajları Türkçe; veritabanı hata kodları kullanıcıya ham gösterilmez | `GS001`–`GS019` kodları uygulamada Türkçe mesaja çevrilir (T-22) |

## 2.4 Ders şartlarıyla eşleştirme

| Ders şartı | Projede karşılığı | Bölüm |
| --- | --- | --- |
| B2C ve yüksek veri hacimli miniworld | Dijital oyun mağazası | 1 |
| Varlıklar, nitelikler, ilişkiler, yapısal kısıtlar, EER | 15 varlık, 21 ilişki, 5 diyagram | 3 |
| EER → mantıksal model, normalizasyon (1NF–BCNF) | 22 tablo, fonksiyonel bağımlılıklar | 4 |
| Anahtarlar, UNIQUE, CHECK, ON DELETE/UPDATE kuralları | `sql/01_schema.sql` | 5.3 |
| View'lar | 8 view | 5.4 |
| Rol bazlı erişim (GRANT/REVOKE) | 3 grup rolü, 4 giriş rolü, RLS | 5.5 |
| Toplu veri yükleme, ana tablolarda ≥ 250.000 satır | `data-gen/`, `\copy` | 5.6 |
| İndeksler | 7 performans indeksi | 5.7 |
| En az 5 karmaşık sorgu, maliyet analizi, indeks karşılaştırması | 7 sorgu, `EXPLAIN ANALYZE` | 5.8 |
| Transaction yönetimi | Satın alma, hediye, iade | 5.9 |
| Kullanıcı etkileşimli uygulama, JDBC | JavaFX masaüstü uygulaması | 6 |

## 2.5 Ara rapordan bu yana değişenler

Gereksinimler uygulamaya geçerken yoruma açık kalan noktalar bir açık sorular listesinde toplandı; her biri gerekçeli bir kararla kapatıldı ve kod ile teste yansıtıldı.

- **Numaralandırma.** Ara rapordaki iş kuralları ve gereksinimler BR, FR ve NFR olarak numaralandırıldı; her biri bir ekrana, veritabanı nesnesine ve teste bağlandı.
- **Değerlendirme için süre eşiği (BR-04b).** Ara rapordaki 4. iş kuralı "belirli bir saat oynamışsa değerlendirme yazabilir" diyordu, sayı vermiyordu; eşik 1 saat olarak belirlendi. İade sınırı olan 2 saatten küçük seçildi, böylece oyuncu iade süresi içinde de görüş bildirebilir.
- **İade ve mağazadan kaldırılmış ürün (BR-13).** Ara rapordaki iade gereksinimi "ürün kütüphaneden kaldırılmalıdır (Mağazadan kaldırılmışsa geri eklenmelidir)" diyordu; neyin neye geri ekleneceği belirsizdi. Karar: kaldırılmış ürün de iade edilebilir, iade ürünü mağazaya geri eklemez.
- **İadede silinen kayıtlar (BR-14).** İade edilen oyunun oturum ve başarım kayıtları da silinir; oyuncu iade ettiği oyunun başarımlarını korumaz. Bu bilinçli bir veri kaybıdır: iade yalnızca 2 saatten az oynanmış oyunlarda mümkün olduğundan kaybolan kayıt azdır, buna karşılık şema değişmez ve "yalnızca sahip olunan oyun oynanır" kuralı tutarlı kalır.
- **14 gün kuralının zamanı (BR-05).** Ara rapor iade onayında "2 saat ve 14 gün kuralına göre kontrol" diyordu. Admin talebi geç onaylarsa zamanında açılmış bir talep reddedilecekti; 14 gün, talebin açıldığı ana göre değerlendirilir, oynama süresi ise onay anında yeniden kontrol edilir.
- **Hediye kuralları (BR-15, BR-16, BR-18).** Hediye yalnızca kabul edilmiş arkadaşa gönderilir; aynı sepette bir ürün hem kendine hem arkadaşlara alınabilir; hediyenin iadesini ödeyen ister ve para ona döner.
- **DLC'lerin iadesi (BR-17).** Ana oyun iade edilince oyuncunun ücretli DLC'leri de parası geri verilerek iade edilir.
- **İstek listesinin temizlenmesi (BR-19).** Uygulama denenirken satın alınan oyunun istek listesinde kaldığı görüldü; `purchase_item` artık ürünü alıcının listesinden siler.
- **Yeni gereksinim (FR-21).** Ayarlar ekranı: tema, yazı boyutu ve parola değiştirme.
- **Fonksiyon adları.** Ara rapordaki `purchase_products` fonksiyonu üçe bölündü: `create_order`, `purchase_item` (sepetteki her ürün için) ve `finalize_order`. Uygulama bunları kendi açtığı tek bir transaction içinde çağırır; sepetin bir satırı reddedilirse bütün sepet geri alınır ve reddedilen satır kullanıcıya gösterilir.
- **Uygulama düzeyindeki farklar.** Rol yetkileri (admin'e bütün tablolarda ALL yerine okuma ve fonksiyonlar; oyuncu oturumu fonksiyonla kaydeder), view sayısı (4'ten 8'e), RLS'in kapsamı, veri üretim aracı (Faker yerine Python standart kütüphanesi) ve analitik sorgulara eklenen CTE'ler bölüm 5'te ilgili başlıklarda açıklanmıştır. Eşzamanlılık gösterimi uygulamanın iki penceresi yerine iki `psql` oturumuyla yapılır (bölüm 5.9).
