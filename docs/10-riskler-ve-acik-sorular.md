# Riskler ve Açık Sorular

Açık sorular kodlamaya başlamadan önce karara bağlanmalı; her kararı ilgili dokümana işleyin ve burada "Karar" sütununu doldurun.

## Açık sorular

| No | Soru | Neden önemli | Öneri | Karar |
| --- | --- | --- | --- | --- |
| S-01 | Değerlendirme yazmak için en az kaç saat oynamış olmak gerekir? Ara rapordaki iş kuralı 4 "belirli bir saat" diyor, sayı vermiyor. | Trigger ve test (BR-04b) bu sayıya bağlı | 1 saat; iade sınırı olan 2 saatten küçük olsun ki oyuncu iade süresi içinde de görüş bildirebilsin | **Kapandı (19 Kasım):** En az 1 saat toplam oynama. BR-04b, T-25 |
| S-02 | Ara rapordaki FR-4 "ürün kütüphaneden kaldırılmalıdır (Mağazadan kaldırılmışsa geri eklenmelidir)" diyor. Neyin neye geri ekleneceği belirsiz. | İade fonksiyonunun ne yapacağı değişir | Ürün mağazadan kaldırılmışsa (`is_listed = false`) iade yine yapılır, ürün mağazaya geri eklenmez. Cümle son raporda netleştirilmeli | **Kapandı (19 Kasım):** Öneri kabul. BR-13, T-26; son raporda FR-4 cümlesi düzeltilecek |
| S-03 | İade onaylanınca o oyunun oturum ve başarım kayıtları silinsin mi? | `library` silindiğinde CASCADE ile siliniyorlar | Silinsin ([05](05-teknik-kararlar.md) TK-13) | **Kapandı (19 Kasım):** Silinsin. BR-14, TK-13, T-12 |
| S-04 | Analitik sorguların her birinde alt sorgu zorunlu mu? | Rehberdeki cümle iki türlü okunabilir; ara rapordaki 2 sorguda (2 ve 5 numaralı) alt sorgu yok | Her sorguya anlamlı bir alt sorgu veya CTE ekleyin; gerekirse dersin asistanına sorun | **Kapandı (19 Kasım):** Her sorguda alt sorgu veya CTE olacak. [09](09-son-rapor-plani.md) |
| S-05 | Demo tarihi ve süresi | Senaryonun uzunluğu buna göre ayarlanacak | Duyurulduğunda [08](08-demo-senaryosu.md) güncellenecek | Açık: tarih duyurulmadı |
| S-07 | Ana oyun iade edilince oyuncunun o oyuna ait DLC'leri ne olur? Ara rapor "DLC'ler kütüphaneden silinir" diyor ama satın alınmış DLC'lerin parası söylenmiyor. | Parasını geri almadan DLC kaybetmek oyuncu için haksız olur | Ücretli DLC'ler aynı işlemde otomatik iade edilir (`APPROVED` iade kaydı + `REFUND` hareketi); ücretsiz veya hediye alınanlar yalnızca kütüphaneden çıkar | **Kapandı (19 Kasım):** Öneri kabul. BR-17, T-27 |
| S-08 | Hediye edilen ürünün iadesini kim ister, para kime döner? | `request_refund` ve `v_refund_eligibility` buna göre yazılır | Ödeyen ister; para ödeyene döner; ürün alıcının kütüphanesinden çıkar; oynama süresi alıcınınkidir | **Kapandı (19 Kasım):** Öneri kabul. BR-18, T-29 |
| S-09 | Hediye herkese mi, yalnızca arkadaşlara mı gönderilebilir? | `purchase_item` kontrolü ve veri üretimi buna bağlı | Yalnızca kabul edilmiş arkadaşlara; ara rapordaki "bir arkadaşa hediye edilebilir" ifadesiyle uyumlu | **Kapandı (19 Kasım):** Öneri kabul. BR-16, T-28 |
| S-06 | Bir sepette aynı ürün hem kendine hem bir arkadaşa alınabilir mi? | `UNIQUE (order_id, product_id, recipient_id)` buna izin veriyor | İzin verilsin; şema zaten destekliyor | **Kapandı (19 Kasım):** İzin verilir. BR-15 |
| S-10 | Performans ekranı (FR-20) indeksi `DROP INDEX` ile kaldırıp ölçecekti, ama bunun için tablonun sahibi olmak gerekir; `app_admin` sahip değil | Ekran yazıldığında `must be owner` hatası alınır | Uygulamadaki ekran indeksleri `SET LOCAL enable_indexscan = off`, `enable_bitmapscan = off`, `enable_indexonlyscan = off` ile devre dışı bırakıp ölçsün (DDL yok, kilit yok, yetki gerekmez). İndeks bazında karşılaştırma `07_index_benchmark.sql` ile `postgres` kullanıcısıyla yapılır. Kabul edilirse [04](04-mimari.md) bölüm 4, [14](14-uygulama-spesifikasyonu.md) `ReportService.compare` ve R-06 güncellenir || **Kapandı (28 Kasım):** Öneri kabul. Ekran `SET LOCAL enable_*scan = off` kullanır; indeks bazında karşılaştırma `07_index_benchmark.sql` çıktısından. TK-16 |
| S-11 | Başarımlarım ekranındaki nadirlik yüzdesi için bütün oyuncuların açtığı başarımları saymak gerekiyor; RLS oyuncunun yalnızca kendi kayıtlarını görmesine izin veriyor | FR-07 bu haliyle yazılamaz | `03_views.sql`'e başarım başına `owners`, `unlocked`, `unlock_pct` döndüren toplu bir `v_achievement_stats` view'ı eklensin (kişisel veri içermez); `player_role`'e SELECT verilsin || **Kapandı (28 Kasım):** Öneri kabul. `v_achievement_stats` `03_views.sql`'e eklendi (M), `player_role`'e SELECT verildi; tam veride denendi |

## Riskler

| No | Risk | Olasılık | Etki | Önlem |
| --- | --- | --- | --- | --- |
| R-01 | Teslime 14 gün kaldı; uygulamanın bütün ekranları yetişmeyebilir | Yüksek | Orta | Checklist'teki öncelik sırası: önce transaction'lar, raporlar ve performans ekranı. Sosyal ekranlar en sona |
| R-02 | `01_schema.sql` henüz gerçek bir sunucuda çalıştırılmadı (yalnızca sözdizimi kontrol edildi) | Orta | Yüksek | İlk gün çalıştırın (checklist 0) |
| R-03 | Sentetik veride tablolar arası tutarlılık (tarih sırası, bakiye toplamı) bozulabilir; `COPY` FK hatasıyla yarıda kalabilir | Orta | Yüksek | Üretim sırası ve kurallar [04](04-mimari.md) bölüm 5'te; önce küçük ölçekte (ör. 500 oyuncu) deneyin, T-15–T-17 testlerini çalıştırın. **Durum (25 Kasım):** adım 1–9 küçük ve tam ölçekte yüklendi; `sql/tests/test_data_load.sql`'deki 19 kontrol geçti |
| R-04 | Rapordaki tasarım ile kod birbirinden uzaklaşır (fonksiyon adları, yeni tablolar) | Yüksek | Orta | Her şema değişikliğinde [02](02-gereksinimler.md) ve [05](05-teknik-kararlar.md) aynı gün güncellenir; rapor yazılırken checklist 5'teki tutarlılık maddesi |
| R-05 | Küçük tablolarda indeks etkisi görünmeyebilir; planlayıcı Seq Scan'i seçebilir | Orta | Orta | Ölçümleri büyük tablolarda (play_sessions, player_achievements) yapın; `ANALYZE` unutulmasın. İndeksin işe yaramadığı durum da raporda anlatılabilir **Durum (25 Kasım):** Gerçekleşti ve raporlandı: büyük analitik sorgularda ve düşük seçicilikte indeks kullanılmıyor; tekil aramalarda belirgin fark var ([09](09-son-rapor-plani.md)) |
| R-06 | Performans ekranındaki `DROP INDEX` tabloyu kilitler | Düşük | Orta | Yalnızca admin kullanır, transaction içinde yapılıp ROLLBACK ile geri alınır; demo dışında kullanılmaz **Durum (28 Kasım):** Ortadan kalktı; ekran `DROP INDEX` kullanmıyor (S-10) |
| R-07 | JavaFX ve Maven kurulumu iki bilgisayarda farklı davranabilir | Orta | Orta | `javafx-maven-plugin` kullanın; ilk gün iki bilgisayarda boş bir pencere açarak deneyin |
| R-08 | Demo bilgisayarında kurulum veya veri yükleme uzun sürer | Orta | Yüksek | Demodan önce `pg_dump` yedeği; geri yükleme süresini ölçün |
| R-09 | Eşit katkının gösterilememesi | Düşük | Orta | Checklist'teki sorumlular; ortak depo kullanılıyorsa commit geçmişi |

## Kod inceleme bulguları (23 Kasım)

`03_views.sql` ve `04_functions.sql` (T'nin bölümü) incelemesinden çıkanlar. Çözülen bulgular `sql/tests/test_refunds_sessions.sql` ile test edilir; düzeltmeden önceki kodda K-03–K-07 testleri KALDI veriyordu. Durum: **Çözüldü** (hangi dosyada), **Açık** (sorumlu).

| No | Bulgu | Önem | Durum |
| --- | --- | --- | --- |
| K-01 | `refund_to_wallet` ve `refresh_order_status` varsayılan olarak `PUBLIC`'e açık; herhangi bir giriş rolü kendine para yükleyebilirdi | Yüksek | Çözüldü: `02_roles.sql` bütün fonksiyonlarda `PUBLIC` yetkisini kaldırıyor ve varsayılan yetkiyi kapatıyor; T-13 kontrol ediyor |
| K-02 | Oyuncu başkasının değerlendirme metnini değiştirebilir veya silebilirdi (trigger yalnızca INSERT ve player_id/game_id değişikliğini denetliyor) | Orta | Çözüldü: `02_roles.sql`'de `reviews` RLS politikaları; test betiğinde kontrol ediliyor |
| K-03 | `process_refund`, uygunluk kontrolünde filtreli `v_refund_eligibility`'yi kullanıyor; fonksiyon sahibi süper kullanıcı değilse admin onayları `GS007` verir | Orta | Çözüldü (28 Kasım): `03_views.sql`'de filtresiz `v_refund_eligibility_all`; `request_refund` ve `process_refund` onu kullanıyor. `test_refunds_sessions.sql` fonksiyonların sahibini süper kullanıcı olmayan bir role verip onayı deniyor |
| K-04 | 14 gün kuralı onay anında kontrol ediliyor; admin geç onaylarsa uygun talep reddedilir | Düşük | Çözüldü (28 Kasım): `process_refund` 14 gün kuralını `requested_at <= order_date + 14 gün` ile kontrol ediyor; testte geç onay ve geç talep ayrı ayrı deneniyor |
| K-05 | Aynı kalem için eşzamanlı iki `request_refund` `23505` verir | Düşük | Çözüldü (28 Kasım): `request_refund` `unique_violation`'ı `GS013`'e çeviriyor; iki psql oturumuyla eşzamanlı denendi (ikinci oturum GS013 aldı, tabloda tek talep kaldı) |
| K-06 | `record_session` gelecek tarihli ve edinmeden önceki oturumları kabul ediyor | Düşük | Çözüldü (28 Kasım): bitiş gerçek saatten 1 dakikadan fazla ileride veya başlangıç edinme zamanından önceyse yeni hata kodu `GS015`; `DbErrors` ve [14](14-uygulama-spesifikasyonu.md)'e mesajı eklendi |
| K-07 | `app.user_id` ayarlı değilken üç view `GS010` veriyor (`OR`'un sol tarafı önce çalışıyor) | Düşük | Çözüldü (28 Kasım): üç view'da filtre `CASE WHEN pg_has_role(...) THEN true ELSE ... = app_user_id() END`; `CASE` değerlendirme sırasını garanti eder |
| K-08 | `pgcrypto` başka bir şemada kuruluysa `crypt()` bulunamaz | Düşük | Not: `authenticate` `store` şemasındaki eklentiye dayanıyor; `01_schema.sql` eklentiyi oraya kuruyor |
| K-09 | `sql/tests/test_data_load.sql` kontrol 19 (tarihler 2026-11-15'ten önce), `demo.sql`'den sonra demo hesaplarının güncel tarihli verisi yüzünden KALDI veriyor | Düşük | Çözüldü (28 Kasım): kontrol 19 demo hesaplarını hariç tutuyor; `demo.sql` sonrası 19/19 GEÇTİ |
| K-10 | `Background.run` her iş için yeni thread açıyordu; işler oturumun tek bağlantısını aynı anda kullanabiliyordu. Satın alma `setAutoCommit(false)` ile transaction açıkken başka bir sorgu çalışırsa o transaction'a girer, hata verirse satın almayı "current transaction is aborted" durumuna düşürür (Melih'in incelemesi, 28 Kasım) | Orta | Çözüldü (28 Kasım): `Background` tek thread'li bir executor (`Executors.newSingleThreadExecutor`, daemon) kullanıyor; oturum bağlantısını kullanan bütün işler sırayla çalışıyor. Ekranların kodu değişmedi |
| K-11 | "Yalnızca indirimdekiler" filtresi az ürün gösteriyor (28 Kasım'da 3) | Bilgi | Hata değil: üretilen verideki indirimler `REFERENCE_NOW` (15 Kasım) öncesinde bitiyor; o an geçerli olanlar demo indirimi ve birkaç tane daha. Sunumda sorulursa nedeni bu |
