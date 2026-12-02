# Checklist

Son rapor teslimi **3 Aralık 2026, 23:59**. Bu liste 19 Kasım itibarıyla kalan işleri sıralar. Bir iş bitince kutusunu işaretleyin; tarihi kayarsa yanına yeni tarihi yazın.

Sorumlular öneridir: ders, her üyenin bütün aşamalarda görev almasını istediği için işler hem veritabanı hem uygulama tarafında paylaştırıldı. **M** = Melih Türker, **T** = Muhammed Mustafa Tekin.

## Özet takvim

| Tarih | Kilometre taşı |
| --- | --- |
| 20 Kasım | Ortam kurulu, şema sunucuda çalışıyor, açık sorular kapandı |
| 23 Kasım | Fonksiyonlar, view'lar, roller hazır; veri üretimi çalışıyor |
| 25 Kasım | 250.000+ satır yüklü, indeksler ve 7 sorgu ölçüldü |
| 30 Kasım | Uygulamanın bütün ekranları çalışıyor |
| 2 Aralık | Son rapor taslağı tamam, demo provası yapıldı |
| 3 Aralık | Teslim |

## 0. Hazırlık — 20 Kasım

- [ ] PostgreSQL 16, pgAdmin, Java 21, Maven, Python iki bilgisayara da kuruldu (M, T)
- [x] Ortak paylaşım: GitHub özel deposu (Muhammed-Tekin/Bil372_Project) kuruldu ve ilk commit'ler gönderildi (M) — 19 Kasım
- [x] `sql/01_schema.sql`'e `CREATE EXTENSION IF NOT EXISTS pgcrypto;` eklendi ve betik PostgreSQL 16'da hatasız çalıştı (T) — 23 Kasım
- [x] Açık sorular S-07, S-08, S-09 karara bağlandı; BR-16–BR-18 ve T-27–T-29 eklendi ([10](10-riskler-ve-acik-sorular.md)) (M, T) — 19 Kasım
- [x] Açık sorular S-10 ve S-11 karara bağlandı; `v_achievement_stats` eklendi, TK-16 yazıldı (M, T) — 28 Kasım
- [x] Açık sorular S-01, S-02, S-03, S-04, S-06 karara bağlandı ([10](10-riskler-ve-acik-sorular.md)) (M, T) — 19 Kasım
- [x] Kararlar [02](02-gereksinimler.md) (BR-04b, BR-13–BR-15), [05](05-teknik-kararlar.md) (TK-13) ve [07](07-test-plani.md) (T-25, T-26) dokümanlarına işlendi; şemada değişiklik gerekmedi — 19 Kasım

## 1. Veritabanı nesneleri — 23 Kasım

- [x] `03_views.sql`: app_user_id() ve v_catalog, v_publisher_sales, v_player_profile, v_player_directory, v_refund_eligibility (T) — 23 Kasım; örnek veriyle test edildi
Ayrıntılar: [12 SQL spesifikasyonu](12-sql-spesifikasyonu.md)

- [x] `04_functions.sql`: authenticate (M) — `app_user_id` artık `03_views.sql`'de (T, 23 Kasım; [TK-14](05-teknik-kararlar.md)); burada tekrar tanımlanmaz — yazıldı (23 Kasım), sunucuda test bekliyor; T-21 geçti
- [x] `04_functions.sql`: create_order, purchase_item, finalize_order (M) — 23 Kasım; T-07–T-11, T-28 geçti
- [x] `04_functions.sql`: request_refund, process_refund (T) — 23 Kasım; T-12, T-26, T-27, T-29 geçti
- [x] `04_functions.sql`: deposit, record_session, friend_library (T) — 23 Kasım
- [x] `04_functions.sql`: değerlendirme kuralı trigger'ı — en az 1 saat oynama (BR-04b) (T) — 23 Kasım; T-25 geçti
- [x] `02_roles.sql`: grup rolleri, giriş rolleri, GRANT/REVOKE (M) — 23 Kasım; T-13 geçti
- [x] `02_roles.sql`: Row Level Security — yayıncı, oyuncu ve `reviews` (M) — 23 Kasım; T-14 ve değerlendirme RLS testi geçti
- [x] `sql/tests/test_purchase_roles.sql` sunucuda çalıştırıldı, bütün satırlar GEÇTİ; iki açık bilerek geri açıldığında test KALDI verdi (M) — 23 Kasım
- [x] Kısıt, transaction ve yetki testleri T-01–T-14, T-25–T-29 geçti ([07](07-test-plani.md)) (M, T) — 28 Kasım; T-01–T-06 için yeni `sql/tests/test_constraints.sql` 6/6, `test_purchase_roles.sql` 10/10, `test_refunds_sessions.sql` 12/12 (tam veri + demo.sql)

## 2. Veri — 25 Kasım

Ayrıntılar: [13 Veri üretimi](13-veri-uretimi.md)

- [x] `data-gen/generate.py`: kullanıcılar, katalog, indirimler, başarımlar, arkadaşlıklar (adım 1–6) (T) — 25 Kasım; Faker yerine sabit listeler ([TK-15](05-teknik-kararlar.md))
- [x] `data-gen/generate.py`: siparişler, kütüphane, cüzdan, iadeler (adım 7–9) (T) — 25 Kasım
- [x] `data-gen/generate.py`: oturumlar, oyuncu başarımları, değerlendirmeler, istek listesi (adım 10–12) (M) — 25 Kasım; tam veri: 597.631 oturum, 399.373 başarım, 39.954 değerlendirme, 60.000 istek listesi
- [x] Önce `--scale 0.025` ile küçük veri üretilip yüklendi ve testler geçti (T) — 25 Kasım; `sql/tests/test_data_load.sql` 19/19, tam ölçekte de 19/19
- [x] `data-gen/load.sql`: `\copy` yüklemesi, sequence ayarı (`setval`), parola hash'i; süreler ölçüldü ve not edildi (T) — 25 Kasım; süreler [13](13-veri-uretimi.md) "Ölçülen süreler"
- [x] Satır sayıları kontrol edildi: play_sessions, player_achievements, wallet_transactions ≥ 250.000 (T) — 25 Kasım: 597.631 / 399.373 / 262.473 (`sql/tests/test_data_activity.sql` kontrol 1–2)
- [x] Bakiye tutarlılığı ve diğer veri testleri T-15–T-17 geçti (M) — 25 Kasım, `game_store` tam veri: `test_data_load.sql` 19/19, `test_data_activity.sql` 13/13
- [x] `data-gen/demo.sql`: demo hesapları ve demo senaryosunun gerektirdiği güncel tarihli veri (M) — 25 Kasım; 10 kontrol HAZIR, demo adımları 3, 5, 6, 8, 9, 12 veritabanında prova edildi. Demo gününden önce tekrar çalıştırılmalı

## 3. Sorgular ve performans — 25 Kasım

- [x] `06_queries.sql`: 7 analitik sorgu yazıldı; her biri şart listesine uyuyor (3+ tablo JOIN, subquery, GROUP BY/HAVING veya window) (M: 1–4, T: 5–7) — 25 Kasım; 1–4 (M) tam veride çalıştırıldı ve `app/.../sql/queries/`'e kopyalandı; şart tablosu [09](09-son-rapor-plani.md)'da
- [x] `05_indexes.sql`: 7 indeks (T) — 25 Kasım
- [x] `07_index_benchmark.sql`: her indeks için öncesi/sonrası EXPLAIN ANALYZE (M) — 25 Kasım; 12 ölçüm, otomatik, ~2 dk; çıktı `sql/benchmark-results/2026-11-25.txt`
- [x] Performans testleri T-18–T-20 geçti (M, T) — 25 Kasım
- [x] Sonuçlar tabloya geçirildi: sorgu, indeks, önceki süre, sonraki süre, plan değişimi (Seq Scan → Index Scan vb.) (M) — 25 Kasım, [09](09-son-rapor-plani.md) "İndeks ölçüm tablosu" ve yorumlar
- [x] İndeksin işe yaramadığı bir durum varsa nedeni not edildi (rapor için değerli) (T) — 25 Kasım, ön bulgular [09](09-son-rapor-plani.md); adım 10 sonrası tekrar ölçülecek

## 4. Uygulama — 30 Kasım

Öncelik sırası demoya göre: önce transaction ve raporlar, sonra diğer ekranlar.

- [x] Maven projesi (Maven Wrapper ile), `Database`, `Session`, `Tx`, `DbErrors`, `db.properties.example` (M) — 23 Kasım
- [x] Giriş ekranı ve role göre menü (FR-01) (M) — 23 Kasım; üç rolle giriş, yanlış parola ve ekran yüklemesi denendi
- [x] Mağaza ve ürün detayı (FR-02, FR-03) (T) — 28 Kasım; sorgular tam veride oyuncu rolüyle test edildi, kod derlendi; arayüzde denendi (M, 28 Kasım: arama, ürün detayı, indirimli fiyat, sepete ekleme; T-24)
- [x] Sepet, satın alma ve hediye — transaction (FR-04) (M) — 28 Kasım; demo adım 5–6 uygulama koduyla `game_store`'da denendi
- [x] Cüzdan (FR-05) (T) — 28 Kasım; sorgular ve `deposit` tam veride oyuncu rolüyle denendi, kod derlendi; arayüzde denendi (M, 28 Kasım: bakiye ve hareketler, 5.000 TL üstü tutar uyarısı)
- [x] Kütüphane, oyun başlat/bitir (FR-06) (T) — 28 Kasım; yeni `v_library` view'ı (S-12) ve `record_session` oyuncu rolüyle denendi; arayüzde denendi (M, 28 Kasım: oyna/bitir, pencere kapanınca kayıt K-13)
- [x] Siparişlerim ve iade talebi (FR-08) (T) — 28 Kasım; sipariş listesi, kalemler ve `request_refund` oyuncu rolüyle denendi; arayüzde denendi (M, 28 Kasım: sipariş listesi, hediye kalemi, bekleyen talep)
- [x] Admin: iade talepleri — transaction (FR-18) (M) — 28 Kasım; demo adım 8 arayüzden denendi (demo_player'ın talebi onaylandı: bakiye 300 → 450, ürün kütüphaneden çıktı, sipariş REFUNDED), sonra `demo.sql` tekrar çalıştırıldı (10/10 HAZIR)
- [x] Admin: analitik raporlar (FR-19) (M) — 28 Kasım; 7 sorgu `app_admin` ile çalışıyor (sorgu 1: 15 satır ~5,4 sn; sorgu 5: 65.062 satır ~1,6 sn)
- [x] Admin: performans ekranı (FR-20) (M) — 28 Kasım; 6 tekil arama + 7 analitik sorgu; ör. "son 20 sipariş" 0,03 ms (Index Scan) / 4,4 ms (Seq Scan)
- [x] Yayıncı: ürünlerim, fiyat ve indirim (FR-13, FR-14) (T) — 28 Kasım; ürün ekleme/düzenleme tek transaction, RLS ve çakışan indirim (23P01) yayıncı rolüyle denendi; arayüzde denendi (M, 28 Kasım: ürün formu, çakışan indirim uyarısı; dar pencerede "Yeni indirim" satırı artık kırılıyor)
- [x] Yayıncı: satış raporları (FR-16) (T) — 28 Kasım; `v_publisher_sales`'e indirim sütunları eklendi (S-14, T-32); en büyük yayıncıda ~50 ms; arayüzde denendi (M, 28 Kasım: `demo_publisher` toplamları 4.510 TL, indirimli satış payı tutarlı)
- [x] Başarımlarım, arkadaşlar, istek listesi, değerlendirme, profil (FR-07, FR-09–FR-12) (M, T) — 28 Kasım (T); sorgular ve yazma işlemleri tam veride oyuncu rolüyle denendi (RLS, GS009); arayüzde denendi (M, 28 Kasım: başarımlar ve nadirlik, arkadaş arama ve kütüphanesi, istek listesi, ürün detayındaki değerlendirme kutusu, profil)
- [x] Yayıncı: başarımlar; admin: kullanıcı yönetimi (FR-15, FR-17) (T) — 28 Kasım; yayıncı hesabı için yeni `create_publisher()` (S-13, T-31); arayüzde denendi (M, 28 Kasım: başarım listesi, kullanıcı arama, yeni yayıncı formunun denetimi; hata sırası formdaki alan sırasına çekildi)
- [x] Ayarlar: açık/koyu tema, yazı boyutu, parola değiştirme (FR-21) (M) — 28 Kasım; yeni `change_password()` (T-33), üç rolün menüsünde; arayüzde denendi (T-34)
- [x] Hata mesajları Türkçe ve anlaşılır (NFR-08) (M, T) — 28 Kasım; `DbErrors` veritabanının verdiği bütün iş kuralı kodlarını (GS001–GS017), kısıt ihlallerini ve bağlantı hatalarını Türkçe mesaja çeviriyor; teknik ayrıntı yalnızca log'a yazılıyor. Ekranların girdi denetimleri durum satırında Türkçe mesaj veriyor. Arayüzde görülenler: GS001, GS003, GS011, 23P01, form denetimleri
- [x] Uygulama testleri T-21–T-24 geçti (M, T) — 28 Kasım; dördü de arayüzden denendi ([07](07-test-plani.md))

## 5. Son rapor — 2 Aralık

Bölüm planı ve kaynakları: [09 Son rapor planı](09-son-rapor-plani.md)

- [x] 1. Gerçek dünya probleminin tanımı (T) — 2 Aralık; taslak `rapor/bolum1_problem.md`; rapor belgesine aktarılacak
- [x] 2. Gereksinim analizi (ara rapordan güncellenerek) (T) — 2 Aralık; taslak `rapor/bolum2_gereksinimler.md` (BR-01–BR-18, FR-01–FR-21, NFR, ders şartları, ara rapordan değişenler); rapor belgesine aktarılacak
- [x] 3. Kavramsal tasarım: EER diyagramları (ara rapordan; şema değiştiyse güncelle) (M) — 1 Aralık; diyagramlar yeniden çizildi (`rapor/eer/`), ara raporla karşılaştırma [09](09-son-rapor-plani.md)'da; rapor belgesine aktarılacak
- [x] 4. Mantıksal tasarım: şema diyagramı, EER → tablo dönüşüm adımları, fonksiyonel bağımlılıklar ve normalizasyon (M) — 1 Aralık; taslak `rapor/bolum4_mantiksal_tasarim.md`, şema diyagramları `rapor/sema/`; rapor belgesine aktarılacak
- [x] 5. Uyarlama: yazılım/donanım/VTYS bilgileri, tablolar, view'lar, veri yükleme, indeksler, sorgular ve maliyet analizleri (M, T) — 1 Aralık; taslak `rapor/bolum5_uyarlama.md` (M); (T) işaretli kısımlar (sorgu 5–7, `v_achievement_stats`, `v_library`) 2 Aralık'ta kodla karşılaştırıldı (T): `v_library`'nin kullanıldığı ekranlar tamamlandı, sorgu 5'in tarih aralığı açıklandı; rapor belgesine aktarılacak
- [x] 6. Uygulama tanıtımı ve örnek kullanım: ekran görüntüleri (T) — 2 Aralık; taslak `rapor/bolum6_uygulama.md` (21 ekran, satın alma ve iade akışı adım adım); 31 ekran görüntüsü `rapor/ekran/` klasöründe; rapor belgesine aktarılacak
- [x] 7. Sonuç (M) — 1 Aralık; taslak `rapor/bolum7_sonuc.md`; 2 Aralık'ta 7.2'ye T'nin eklemeleri (iade kurallarının zamanı ve yetkisi, kısıt hatalarının mesajları, sorgu 5–6); rapor belgesine aktarılacak
- [x] 8. Referanslar (T) — 2 Aralık; taslak `rapor/bolum8_referanslar.md`; rapor belgesine aktarılacak
- [x] Ara rapordan bu yana değişenler raporda tutarlı: fonksiyon adları (TK-04), 1 saat değerlendirme kuralı, FR-4'teki "mağazadan kaldırılmışsa" cümlesinin düzeltilmesi (S-02), iade sonrası silinen kayıtlar (TK-13) (M) — 2 Aralık; taslaklar ara rapor PDF'iyle karşılaştırıldı. Bölüm 2.5'e alıntılar düzeltildi, TK-13 gerekçesi ve 14 gün kuralının zamanı eklendi. Bölüm 5'e view (4 → 8), rol yetkileri (admin ALL, oyuncu oturum INSERT, RLS kapsamı), Faker, sorgulara eklenen CTE'ler (S-04) ve TK-06 sınırı eklendi
- [ ] Rapor PDF olarak dışa aktarıldı ve baştan sona okundu (M, T)

## 6. Demo hazırlığı — 2 Aralık

- [ ] Demo bilgisayarında sıfırdan kurulum README ile denendi (T)
- [ ] [08 Demo senaryosu](08-demo-senaryosu.md) baştan sona bir kez prova edildi (M, T)
- [ ] Veri ve indeksler demo öncesinde yüklü; yedek (`pg_dump`) alındı (T)
- [x] Bir şey çalışmazsa gösterilecek ekran görüntüleri ve EXPLAIN çıktıları hazır (M) — 2 Aralık; [demo/README.md](../demo/README.md): 12 adımın her biri için psql çıktısı (`demo/yedek/`, `demo/yedek_uret.py` ile üretilir) veya ekran görüntüsü (`rapor/ekran/`). Demo günü `demo.sql`'den sonra yeniden üretilmeli

## 7. Teslim — 3 Aralık

- [ ] Son rapor PDF'i
- [ ] `sql/`, `data-gen/`, `app/` klasörleri ve README tek arşivde (CSV çıktıları ve `target/` hariç)
- [ ] Arşiv başka bir klasöre açılıp içeriği kontrol edildi
- [ ] Teslim sistemine yüklendi ve yüklemenin göründüğü kontrol edildi

## Tamamlananlar

- [x] Konu ve miniworld seçimi
- [x] Gereksinim analizi
- [x] EER diyagramları (Chen gösterimi, 5 parça)
- [x] Tablo tasarımı ve `sql/01_schema.sql` (PostgreSQL ayrıştırıcısından geçti; sunucuda çalıştırılmadı)
- [x] Ara rapor teslimi (20 Ekim 2026)
