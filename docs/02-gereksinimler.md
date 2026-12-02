# Gereksinimler

Bu doküman ara rapordaki gereksinimleri numaralandırır, her birinin nerede sağlanacağını gösterir ve ders şartlarıyla eşleştirir. Bir gereksinim değişirse önce burası, sonra şema ve uygulama güncellenir.

Durum değerleri: **Tamam** (yazıldı ve doğrulandı), **Yazıldı** (kodu var, test edilmedi), **Planlandı** (henüz kod yok).

## 1. İş kuralları

Her kuralın hangi katmanda zorlandığı önemlidir. Veritabanında zorlanan kural uygulamadaki bir hatayla delinemez; bu yüzden mümkün olan her kural veritabanında tutulur.

| No | Kural | Nerede zorlanır | Durum |
| --- | --- | --- | --- |
| BR-01 | Bir oyuncu aynı ürüne yalnızca bir kez sahip olabilir; sahip olduğu ürünü tekrar satın alamaz veya hediye olarak alamaz | `library` birincil anahtarı (player_id, product_id); `purchase_item` içinde kontrol | Tamam (T-09) |
| BR-02 | Satın alma yalnızca bakiye yeterliyse olur; bakiye negatif olamaz | `CHECK (wallet_balance >= 0)`; `purchase_item` içinde `SELECT … FOR UPDATE` | Tamam (T-08, T-11) |
| BR-03 | Bir DLC tek bir oyuna aittir; ana oyuna sahip olmayan DLC satın alamaz | `dlcs.base_game_id NOT NULL`; sahiplik kontrolü `purchase_item` içinde | Tamam (T-10) |
| BR-04a | Oyuncu yalnızca kütüphanesindeki oyunu oynayabilir ve başarımını açabilir | `play_sessions` ve `player_achievements` üzerinde `library`'ye bileşik FK | Yazıldı |
| BR-04b | Oyuncu yalnızca sahip olduğu ve toplam en az 1 saat oynadığı oyuna değerlendirme yazabilir | Trigger: `reviews` eklenmeden önce sahiplik ve `play_sessions` üzerinden toplam süre kontrolü | Tamam (`trg_reviews_rules`, T-25) |
| BR-05 | Toplam oynama süresi 2 saatten az ve satın almadan bu yana 14 gün geçmemişse iade edilebilir | `v_refund_eligibility` view'ı; `process_refund` içinde tekrar kontrol | Tamam (T-12) |
| BR-06 | Sipariş kaleminde satın alma anındaki fiyat ve indirim oranı saklanır | `order_items.unit_price`, `discount_pct` | Yazıldı |
| BR-07 | Bir üründe aynı anda en fazla bir aktif indirim olur; oran %1–%90 | `EXCLUDE USING gist` ve `CHECK (percent BETWEEN 1 AND 90)` | Yazıldı |
| BR-08 | Satışı yapılmış ürün silinmez, mağazadan kaldırılır; mali kayıtlar korunur | `ON DELETE RESTRICT` (orders, order_items, wallet_transactions); `is_listed`, `is_active` | Yazıldı |
| BR-09 | Bir sipariş kalemi en fazla bir kez iade edilir | `refunds.item_id UNIQUE` | Yazıldı |
| BR-10 | Bakiye yükleme hiçbir siparişe bağlı değildir; harcama ve iade bir siparişe bağlıdır | `CHECK ((tx_type = 'DEPOSIT') = (order_id IS NULL))` | Yazıldı |
| BR-11 | Harcama negatif, yükleme ve iade pozitif tutarla yazılır | `wallet_transactions` üzerinde CHECK | Yazıldı |
| BR-12 | Arkadaşlık tek satırda tutulur; isteği gönderen taraflardan biridir | `CHECK (user_a < user_b)`, `CHECK (requester_id IN (user_a, user_b))` | Yazıldı |
| BR-13 | Mağazadan kaldırılmış (`is_listed = false`) bir ürün de iade kurallarına uyuyorsa iade edilebilir; iade ürünü mağazaya geri eklemez | `process_refund` `is_listed` değerine bakmaz | Tamam (S-02, T-26) |
| BR-14 | İade onaylanınca ürün ve ona ait DLC'ler kütüphaneden çıkar; o oyunun oturum ve başarım kayıtları da silinir | `play_sessions` ve `player_achievements` üzerinde `library`'ye `ON DELETE CASCADE` | Tamam (S-03, T-12) |
| BR-15 | Aynı sepette bir ürün hem kendine hem farklı arkadaşlara alınabilir | `UNIQUE (order_id, product_id, recipient_id)` | Yazıldı (S-06) |
| BR-16 | Hediye yalnızca kabul edilmiş arkadaşa gönderilebilir | `purchase_item` içinde arkadaşlık kontrolü (`GS005`) | Tamam (S-09, T-28) |
| BR-17 | Ana oyun iade edilince oyuncunun o oyuna ait ücretli DLC'leri de otomatik iade edilir ve parası geri verilir; ücretsiz veya hediye alınmış DLC'ler yalnızca kütüphaneden çıkar | `process_refund` içinde | Tamam (S-07, T-27) |
| BR-18 | Hediye edilen ürünün iadesini yalnızca ödeyen ister; para ödeyene döner, ürün alıcının kütüphanesinden çıkar, oynama süresi alıcınınkidir | `request_refund`, `v_refund_eligibility` | Tamam (S-08, T-29) |
| BR-19 | Satın alınan veya hediye edilen ürün alıcının istek listesinden çıkar | `purchase_item` 10. adım | Tamam (2 Aralık, T-35) |

## 2. Fonksiyonel gereksinimler

| No | Gereksinim | Rol | Ekran | Durum |
| --- | --- | --- | --- | --- |
| FR-01 | Giriş yapma; role göre menü açılması | Hepsi | Giriş | Tamam (T-21) |
| FR-02 | Ürünleri ada, türe, fiyata ve yayıncıya göre arama; indirimdeki ürünleri listeleme | Oyuncu | Mağaza | Yazıldı (28 Kasım) |
| FR-03 | Ürün detayında güncel fiyat, DLC'ler, başarımlar ve değerlendirmeler | Oyuncu | Ürün detayı | Yazıldı (28 Kasım) |
| FR-04 | Sepete ekleme; kendine satın alma veya arkadaşa hediye etme (tek transaction) | Oyuncu | Sepet | Tamam (28 Kasım) |
| FR-05 | Bakiye yükleme ve cüzdan hareketlerini görme | Oyuncu | Cüzdan | Yazıldı (28 Kasım) |
| FR-06 | Kütüphaneyi görme, oyunu başlatıp bitirme (oturum kaydı) | Oyuncu | Kütüphane | Yazıldı (28 Kasım) |
| FR-07 | Açılan ve açılmayan başarımları nadirlik yüzdesiyle görme | Oyuncu | Başarımlarım | Yazıldı (28 Kasım) |
| FR-08 | Sipariş geçmişi; iade talebi oluşturma ve durumunu izleme | Oyuncu | Siparişlerim | Yazıldı (28 Kasım) |
| FR-09 | Arkadaş arama, istek gönderme, kabul etme; arkadaşın kütüphanesini görme | Oyuncu | Arkadaşlar | Yazıldı (28 Kasım) |
| FR-10 | İstek listesi; listedeki ürünlerden indirime girenleri görme | Oyuncu | İstek listesi | Yazıldı (28 Kasım) |
| FR-11 | Değerlendirme yazma, düzenleme, silme | Oyuncu | Ürün detayı / Profil | Yazıldı (28 Kasım) |
| FR-12 | Profilde oyun sayısı, toplam süre, başarım puanı, değerlendirmeler | Oyuncu | Profil | Yazıldı (28 Kasım) |
| FR-13 | Oyun veya DLC ekleme, düzenleme, mağazadan kaldırma | Yayıncı | Ürünlerim | Yazıldı (28 Kasım) |
| FR-14 | Taban fiyatı değiştirme, süreli indirim tanımlama | Yayıncı | Fiyat ve indirim | Yazıldı (28 Kasım) |
| FR-15 | Oyuna başarım ekleme ve düzenleme | Yayıncı | Başarımlar | Yazıldı (28 Kasım) |
| FR-16 | Aylık satış, gelir, en çok satanlar, indirim etkisi, iade oranı raporları | Yayıncı | Satış raporları | Yazıldı (28 Kasım) |
| FR-17 | Kullanıcı arama, hesabı pasife alma, yayıncı hesabı oluşturma | Admin | Kullanıcı yönetimi | Yazıldı (28 Kasım) |
| FR-18 | Bekleyen iade taleplerini uygunlukla görme, onaylama veya reddetme | Admin | İade talepleri | Tamam (28 Kasım) |
| FR-19 | 7 analitik sorgunun sonuçlarını görme | Admin | Analitik raporlar | Tamam (28 Kasım) |
| FR-20 | Seçilen sorguyu indeksli ve indekssiz çalıştırıp süre ve planı karşılaştırma | Admin | Performans ekranı | Tamam (28 Kasım) |
| FR-21 | Ayarlar: açık/koyu tema ve yazı boyutu (bu bilgisayarda hatırlanır); kendi parolasını değiştirme | Hepsi | Ayarlar | Tamam (28 Kasım) |

## 3. Fonksiyonel olmayan gereksinimler

| No | Gereksinim | Ölçüt |
| --- | --- | --- |
| NFR-01 | Veri hacmi | Ana işlem tablolarında en az 250.000 satır (hedefler: [01 Proje özeti](01-proje-ozeti.md)) |
| NFR-02 | Toplu yükleme | Tekli INSERT yok; CSV + `COPY` ile yükleme |
| NFR-03 | Tutarlılık | Çok tablolu her yazma işlemi tek transaction içinde; hata olursa ROLLBACK |
| NFR-04 | Eşzamanlılık | Aynı bakiyeye iki eşzamanlı satın almada bakiye negatife düşmez |
| NFR-05 | Güvenlik | Uygulama veritabanına rolün yetkileriyle bağlanır; oyuncu bakiyesini doğrudan değiştiremez; parolalar hash'li saklanır |
| NFR-06 | Performans | Her performans indeksi için EXPLAIN ANALYZE öncesi/sonrası ölçümü raporda yer alır |
| NFR-07 | Taşınabilirlik | Kurulum yalnızca README'deki adımlarla, sıfırdan yapılabilir |
| NFR-08 | Kullanılabilirlik | Hata mesajları Türkçe ve anlaşılır; veritabanı hata kodları kullanıcıya ham gösterilmez |

## 4. Ders şartlarının izlenebilirliği

Proje rehberindeki her şartın projede nerede karşılandığı:

| Ders şartı | Projede karşılığı | Durum |
| --- | --- | --- |
| B2C/B2B, yüksek veri hacimli miniworld | Dijital oyun mağazası (B2C) | Tamam |
| 2–3 kişilik grup, eşit katkı | 2 kişi; işler checklist'te paylaştırılır | Devam ediyor |
| Gereksinim analizi | Ara rapor bölüm 3, bu doküman | Tamam |
| Varlıklar, nitelikler, ilişkiler, yapısal kısıtlar, EER | Ara rapor bölüm 4 (Chen gösterimi, 5 diyagram) | Tamam |
| EER → mantıksal model, normalizasyon (1NF–BCNF) | Ara rapor bölüm 5; son raporda fonksiyonel bağımlılıklarla genişletilecek | Kısmen |
| Tablolar, anahtarlar, UNIQUE, CHECK | `sql/01_schema.sql` | Yazıldı |
| İş mantığına uygun ON DELETE/UPDATE kuralları | `sql/01_schema.sql`, ara rapor bölüm 6 | Yazıldı |
| İndeksler | `sql/05_indexes.sql` | Tamam (T-18) |
| Rol bazlı erişim (GRANT/REVOKE) | `sql/02_roles.sql` | Tamam (T-13, T-14) |
| Toplu veri yükleme (Bulk/Batch) | `data-gen/` + `COPY` | Tamam (25 Kasım; süreler [13](13-veri-uretimi.md)) |
| Ana tablolarda ≥ 250.000 satır | play_sessions, player_achievements, wallet_transactions | Tamam (597.631 / 399.373 / 262.473; T-16) |
| Kullanıcı etkileşimli uygulama | JavaFX masaüstü uygulaması | Planlandı |
| İki veya üç katmanlı mimari, ODBC/JDBC | İki katmanlı, PostgreSQL JDBC sürücüsü | Planlandı |
| Transaction yönetimi (BEGIN/COMMIT/ROLLBACK) | Satın alma, hediye, iade akışları | Planlandı |
| View'lar | `sql/03_views.sql` (6 view + 1 iç view) | Tamam |
| En az 5 analitik sorgu (3+ tablo JOIN, subquery, GROUP BY/HAVING veya window) | `sql/06_queries.sql` (7 sorgu) | Tamam (T-19, T-20) |
| Sorgu maliyeti analizi ve indeks karşılaştırması | `sql/07_index_benchmark.sql`, performans ekranı | Kısmen (ölçüm betiği ve sonuçlar tamam; performans ekranı yapılacak) |
| Yazılım, donanım ve VTYS bilgileri | Son rapor bölüm 5 | Planlandı |
| Ara rapor ve tasarımların elektronik kopyası | `rapor/BIL372_Proje_Ara_Rapor.pdf`, `sql/01_schema.sql` | Tamam |
| Son rapor (8 bölüm) ve tüm kodun elektronik kopyası | [09 Son rapor planı](09-son-rapor-plani.md) | Planlandı |
| Demo sunumu | [08 Demo senaryosu](08-demo-senaryosu.md) | Planlandı |
