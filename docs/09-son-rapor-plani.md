# Son Rapor Planı

Son rapor, proje rehberindeki 8 bölümü bu sırayla içermelidir. Teslim: **3 Aralık 2026, 23:59**. Raporla birlikte bütün tasarım, uyarlama ve programlamaların elektronik kopyası teslim edilir.

## Bölümler

| # | Bölüm (rehberdeki adıyla) | İçerik | Kaynak | Ara rapordan değişen |
| --- | --- | --- | --- | --- |
| 1 | Gerçek dünya probleminin tanımı | Problem, miniworld, kullanıcılar | [01 Proje özeti](01-proje-ozeti.md), ara rapor 2 | Problem tanımı genişletilecek |
| 2 | Gereksinim analizi | İş kuralları, fonksiyonel ve fonksiyonel olmayan gereksinimler | [02 Gereksinimler](02-gereksinimler.md), ara rapor 3 | Numaralandırma; BR-04b süre eşiği |
| 3 | Kavramsal tasarım (EER) | 5 EER diyagramı, nitelik türleri, ilişki tablosu | Ara rapor 4 | Şema değişirse diyagramlar güncellenir |
| 4 | Mantıksal tasarım ve şema diyagramları | EER → ilişkisel dönüşüm adımları, şema diyagramı (tablolar ve FK okları), fonksiyonel bağımlılıklar, 1NF–BCNF | Ara rapor 5, `sql/01_schema.sql` | **Yeni:** şema diyagramı ve fonksiyonel bağımlılık listesi |
| 5 | Tasarımın uyarlanması | Aşağıdaki alt başlıklar | `sql/`, `data-gen/`, ölçümler | Büyük ölçüde yeni |
| 6 | Uygulama programı tanıtımı ve örnek kullanım | Her ekranın ekran görüntüsü ve kısa açıklaması; satın alma ve iade akışı adım adım | `app/` | Yeni |
| 7 | Sonuç | Neler yapıldı, karşılaşılan sorunlar, öğrenilenler, geliştirme önerileri | Ekip | Yeni |
| 8 | Referanslar | PostgreSQL belgeleri, JavaFX, JDBC sürücüsü, ders kitabı | Ekip | Yeni |

## Bölüm 3: ara rapor EER'i ile güncel şemanın karşılaştırması (M, 1 Aralık)

Ara raporun 5 EER diyagramı ve ilişki tablosu `game_store`'daki güncel şemayla (`information_schema`, `pg_constraint`) tek tek karşılaştırıldı.

**Aynı kalanlar.** 22 tablo ve bütün sütunları ara rapordakiyle birebir aynı; hiçbir sütun eklenmedi, çıkarılmadı. 15 varlık, 2 specialization (KULLANICI → OYUNCU/YAYINCI/ADMİN, ÜRÜN → OYUN/DLC; ayrık ve toplam), zayıf varlık BAŞARIM, recursive ARKADAŞTIR ve 20 ilişkinin kardinalite ve katılımları şemayla uyumlu. Nitelik türleri (bileşik `system_req` ve `period`, çok değerli `languages`, türetilmiş `age`, `current_price`, `recommend_ratio`, `total_amount`, `duration`) şemada anlatıldığı gibi.

**Değişmesi gerekenler:**

| # | Konu | Ara raporda | Güncel durum | Öneri |
| --- | --- | --- | --- | --- |
| 1 | Sahipliğin hangi sipariş kaleminden geldiği | 4.5'te SAHİP OLUR yalnızca OYUNCU–ÜRÜN arasında; `library.item_id`'nin karşılığı diyagramda yok | `library.item_id → order_items` (SET NULL), `source` ile birlikte iade ve hediye akışında kullanılıyor; FREE edinimde boş (CHECK) | SAHİP OLUR'u bir aggregation (kümeleme) kutusuna alıp SİPARİŞ KALEMİ ile **SAĞLAR** ilişkisi (1:1; sahiplik tarafı kısmi, çünkü ücretsiz edinimin kalemi yok). İlişki sayısı 20 → 21. 4.5 diyagramı yeniden çizilmeli |
| 2 | Başarım nadirliği | Yok | Başarımlarım ve ürün detayı "açan oyuncular %" gösteriyor; `v_achievement_stats` hesaplıyor (S-11) | BAŞARIM'a türetilmiş nitelik **unlock_pct** (kesikli elips); nitelik türleri tablosuna eklenir |
| 3 | Türetilmiş niteliklerin nerede hesaplandığı | "view'larda hesaplanır", 4 view | 8 view: `age` → `v_player_profile`; `current_price`, `recommend_ratio` → `v_catalog`; `duration` toplamı → `v_library`, `v_player_profile`; `unlock_pct` → `v_achievement_stats` | Nitelik türleri tablosunun altındaki cümleye view adları yazılır |

**Diyagramlar güncellendi (1 Aralık):** son raporun bölüm 3 görselleri `rapor/eer/` klasöründe: gösterim anahtarı (kümeleme simgesi eklendi), 4.1 kullanıcılar, 4.2 katalog, 4.3 oyun ve başarım (`unlock_pct` eklendi), 4.4 satın alma, 4.5 sahiplik (yeniden çizildi: SAHİPLİK kümelemesi ve SAĞLAR ilişkisi). 4.1, 4.2 ve 4.4 ara rapordakiyle aynı. Yeniden üretmek için `rapor/eer/eer_draw.py`. Bölüm 3 metninde "15 varlık ve 20 ilişki" → "15 varlık ve 21 ilişki" olmalı; ilişki tablosuna SAĞLAR satırı eklenir: *SAĞLAR · SİPARİŞ KALEMİ – SAHİPLİK (kümeleme) · 1:1 · ikisi de kısmi (ücretsiz edinimin kalemi yok; iade edilen kalemin sahipliği silinir) · —*.

**Diyagramda gösterilmeyen ama raporda metinle anlatılması gerekenler** (EER'de çizilemeyen kurallar; bölüm 4'te kısıt olarak da yer almalı):

- Aynı yayıncıda aynı başlıklı iki ürün olamaz (`UNIQUE (publisher_id, title)`); aynı oyunda aynı adlı iki başarım olamaz (`UNIQUE (game_id, name)`).
- Cüzdan hareketinde işaret kuralı: satın alma negatif, yükleme ve iade pozitif; yükleme hiçbir siparişe bağlı değil, satın alma ve iade bir siparişe bağlı (iki CHECK).
- İade kararı: PENDING ise karar tarihi boş, değilse dolu ve talepten sonra (iki CHECK).
- Sipariş kalemindeki indirim yüzdesi 0–90; ürün indirimi 1–90 ve aynı üründe çakışmaz (EXCLUDE).

**Değişmeyen ama dikkat:** `admins.permission_level` şemada ve diyagramda var, uygulama kullanmıyor (bütün adminler aynı yetkide). Raporda "ileride yetki seviyeleri için" diye bir cümleyle açıklanabilir ya da olduğu gibi bırakılır.

## Bölüm 4: taslak hazır (M, 1 Aralık)

Metin taslağı `rapor/bolum4_mantiksal_tasarim.md`: EER → tablo dönüşümü (Elmasri adımları 1–9, iki M:N istisnası, "yalnızca sahip olunan oyun" bileşik FK'leri), aday anahtarlar ve fonksiyonel bağımlılıklar (22 tablo), 1NF–BCNF gerekçesi, bilinçli tablolar arası tekrarlar ve tutarlılıklarının nasıl sağlandığı. Şema diyagramları `rapor/sema/` (dört parça, Elmasri tarzı; yeniden üretmek için `rapor/sema/sema_draw.py`). Taslaktaki sayılar 1 Aralık'ta `game_store`'da doğrulandı: alt sınıf tutarlılığı (20.114 kullanıcı, 4.005 ürün), `library.item_id` (162.562 satır) ve `refunds.amount` (4.126 iade) tutarlı.

## Bölüm 5: taslak hazır (M, 1 Aralık)

Metin taslağı `rapor/bolum5_uyarlama.md`, aşağıdaki 5.1–5.9 başlıklarıyla: mimari, ortam bilgileri, kısıtlar ve silme kuralları, sekiz view, rol/yetki tablosu ve RLS, veri yükleme (satır sayıları ve süreler), yedi indeks, yedi sorgunun örnek çıktısı ve maliyet analizi, indeks karşılaştırması, transaction akışları ve testleri. Sorgu süreleri ve maliyetleri 1 Aralık'ta yeniden ölçüldü; indeks tablosu 25 Kasım ölçümüdür. (T) işaretli kısımlar (sorgu 5–7, `v_achievement_stats`, `v_library`) Mustafa'nın kontrolünde.

## Bölüm 7: taslak hazır (M, 1 Aralık)

Metin taslağı `rapor/bolum7_sonuc.md`: 7.1 yapılanlar (sayılarla), 7.2 karşılaşılan sorunlar ve çözümleri (açık sorular, RLS ile işlev çatışması, K-01/K-02, K-10, veri tutarlılığı, S-10), 7.3 öğrendiklerimiz, 7.4 geliştirme önerileri. Sayılar 1 Aralık'ta depodan ve `game_store`'dan sayıldı (commit sayısı merge'ler hariç). Mustafa kendi kısımlarıyla ilgili ekleme yapmalı.

## Bölüm 1, 2 ve 8: taslak hazır (T, 2 Aralık)

- `rapor/bolum1_problem.md`: domain, problem (tutarlılık, kurala bağlı işlemler, büyük tablolarda analiz), miniworld, kullanıcılar, kavramlar, kapsam. Ara rapor bölüm 2'den genişletildi; sayılar bölüm 5.6 ile aynı.
- `rapor/bolum2_gereksinimler.md`: BR-01–BR-18 (nerede zorlandığı ve testi), FR-01–FR-21 (ekran ve veritabanı karşılığı), NFR-01–NFR-08, ders şartlarıyla eşleştirme, ara rapordan bu yana değişenler (BR-04b, S-02, TK-13, hediye kuralları, BR-17, FR-21, TK-04).
- `rapor/bolum8_referanslar.md`: Elmasri–Navathe, bcrypt makalesi, PostgreSQL 16, pgJDBC, Java SE 21, JavaFX 21, Maven, Python belgeleri, domain kaynakları.

Bölüm 5'te (T) işaretli kısımlar kodla karşılaştırıldı; bölüm 7.2'ye T'nin eklemeleri yazıldı.

- `rapor/bolum6_uygulama.md`: üç rolün bütün ekranları (kısaltmadan sonra Şekil 6.1–6.18) ve iki örnek kullanım: sepetle satın alma (reddedilen ve başarılı transaction) ve iade talebi ile onayı. Görüntüler 2 Aralık'ta demo hesaplarıyla alındı (31 dosya, `rapor/ekran/NN_ad.jpg`); koyu temadaki üç küçük hata düzeltildikten sonra Şekil 6.5, 6.9, 6.11 ve 6.24 yeniden alındı. Bu akışlar demo verisini değiştirdiği için demodan önce `data-gen/demo.sql` tekrar çalıştırılmalı.

## Rapor belgesi (M, 2 Aralık)

Bölüm taslakları `rapor/rapor_olustur.py` ile tek belgede birleşir: `rapor/BIL372_Son_Rapor.docx` (stiller ara rapordan, kapak, içindekiler, sayfa numaraları; 8 bölüm, 44 sayfa). PDF için `rapor/pdf_olustur.ps1` Word'de içindekileri günceller ve `rapor/BIL372_Son_Rapor.pdf`'i yazar. Metin değişikliği `.md` dosyalarında yapılır, sonra iki komut yeniden çalıştırılır:

```
python rapor/rapor_olustur.py
powershell -ExecutionPolicy Bypass -File rapor/pdf_olustur.ps1
```

Bölüm 3'ün metni bu adımda yazıldı (`rapor/bolum3_kavramsal.md`: ara rapor bölüm 4 + 1 Aralık karşılaştırması); bölüm 4'ün şema diyagramları metne resim olarak eklendi. Bölüm 5'teki "(T)" işaretleri belgede çıkarılır.

**Kısaltma (2 Aralık, 73 → 58 sayfa):** ekran görüntüleri 11 cm, EER 13 cm, şema 14,5 cm genişlikte; bölüm 6'dan 7 görüntü çıkarıldı (değerlendirme, indirimli ürün, hediye sepeti, talep bekliyor, koyu tema ayarları, yayıncı başarımları, yeni yayıncı penceresi; açıklamaları kalan şekillere taşındı, şekiller 6.1–6.24); 5.7'deki "Ölçülen etki" sütunu (5.8'deki tabloyla aynı) ve 5.9'daki iki test satırı çıkarıldı; 3.10 tek paragrafa indi. Bölüm 3 ve 4'ün diyagramları okunaklı kalsın diye daha fazla küçültülmedi.

**İkinci kısaltma (2 Aralık, 58 → 49 sayfa):** bölüm 6'nın ekran görüntüleri ikişer yan yana (7,9 cm); içindekiler yalnızca bölüm başlıklarını gösterir; 4.3'te yalnızca birden fazla aday anahtarı olan veya bağımlılığı açık olmayan 9 tablo, kalan 13'ü tek paragrafta; bölüm 2'deki BR tablosundan "Nerede zorlanır" ve "Test", FR tablosundan "Veritabanı karşılığı" sütunları çıkarıldı (bilgi 5.3–5.9'da ve test planında); 1.5 terimler tablosu çıkarıldı (1.6 → 1.5); 5.3'teki silme kuralları tablosu paragrafa, 5.6'daki satır tablosu 8 satıra indi, sorguların örnek çıktıları 2 satır; 7.2 dokuz paragraftan altı maddeye indi.

**Üçüncü kısaltma (3 Aralık, 49 → 47 sayfa):** proje rehberinin son rapor listesinde olmayan kısımlar çıkarıldı: 2.4 ders şartlarıyla eşleştirme, 2.5 ara rapordan değişenler (bölüm 2'nin girişinde bir cümle; kuralların kendisi 2.1'de), 3.10 ara rapordan farklar, 5.5'teki ara rapor farkları listesi (bir paragraf), 5.9'daki test tablosu (bir paragraf) ve metindeki iç kodlar (T-, K-, TK-, S- numaraları). Ardından bölümler arasındaki sayfa sonları kaldırıldı (47 → 44 sayfa); yalnızca bölüm 1 içindekilerden sonra yeni sayfada başlar.

**Depo bağlantısı (T, 3 Aralık):** repo public yapıldı; bağlantı kapağa (tıklanabilir, `rapor_olustur.py`), 7.1'deki "Kod" satırına ve referanslara ("Proje deposu") eklendi. Belge Word'de içindekiler güncellenip PDF'e aktarıldı; sayfa sayısı değişmedi (44).

## Bölüm 5'in alt başlıkları

Rehber bu başlıkları açıkça sayıyor:

1. **Mimari:** İki katmanlı yapı, JDBC ile erişim ([04 Mimari](04-mimari.md)).
2. **Yazılım, donanım ve VTYS bilgileri:** İşletim sistemi, işlemci, RAM, disk türü; PostgreSQL sürümü ve önemli ayarlar (`shared_buffers`, `work_mem`); Java, JavaFX, JDBC sürücüsü, Python sürümleri.
3. **Tabloların oluşturulması:** Betik özeti, kısıtlar ve ON DELETE kuralları tablosu.
4. **Görüntüler (view):** 6 view'ın (ve iç view'ın) tanımı ve hangi ekranda kullanıldığı.
5. **Roller ve yetkiler:** GRANT/REVOKE tablosu, RLS politikası.
6. **Veri yükleme:** Üretim yöntemi, tutarlılık kuralları, tablo başına satır sayısı ve yükleme süresi.
7. **İndisler (index):** 7 indeksin her biri için gerekçe.
8. **Sorgu tasarımları:** Her sorgu için SQL, ne sorduğu, kullandığı yapılar, örnek çıktı, sorgu maliyeti analizi ve indeks karşılaştırması.
9. **Transaction yönetimi:** Satın alma ve iade akışları, eşzamanlılık testi sonucu.

## Sorgu şart kontrol tablosu

Her sorgu en az 3 tablolu JOIN, alt sorgu ve GROUP BY/HAVING veya window fonksiyonu içermeli. Sorgular yazıldıkça doldurun:

| # | Sorgu | JOIN'deki tablo sayısı | Alt sorgu / CTE | GROUP BY / HAVING | Window | Şartı sağlıyor |
| --- | --- | --- | --- | --- | --- | --- |
| 1 | Tür bazında gelir ve oyuncu başına ortalama oynama süresi | 5 (genres, game_genres, products, order_items, refunds) | CTE + korelasyonlu alt sorgu | GROUP BY + HAVING | — | Evet |
| 2 | Yayıncı başına en çok gelir getiren 3 oyun | 5 (order_items, orders, products, refunds, publishers) | 2 CTE | GROUP BY | RANK() | Evet |
| 3 | İndirim öncesi ve sırasında günlük satış (indirim oranı aralıklarına göre) | 4 (discounts, products, order_items, orders; CTE'ler içinde) | 2 CTE + NOT EXISTS | GROUP BY | — | Evet |
| 4 | En nadir 10 başarım (en az bir kez açılmış) | 4 (achievements, products, player_achievements, library CTE'de) | CTE | GROUP BY + HAVING | — | Evet |
| 5 | Aylık oynama süresi ve önceki aya göre değişim | 3 (players, users, play_sessions) | CTE | GROUP BY | LAG() | Evet |
| 6 | Satın alıp hiç oynamadığı oyunu en çok olanlar | 4 (library, users, products, order_items) | NOT EXISTS | GROUP BY + HAVING | — | Evet |
| 7 | Ülke ortalamasının üstünde harcayan oyuncular ve en çok oynadıkları tür | 6 (players, users, wallet_transactions, play_sessions, game_genres, genres) | 3 CTE + korelasyonlu alt sorgu | GROUP BY | ROW_NUMBER() | Evet |

Tablo 25 Kasım'da (M) sorguların kodundan dolduruldu. Tam veride (`game_store`, performans indeksleriyle) süreler: sorgu 1 4,3 sn, 2 1,1 sn, 3 0,46 sn, 4 0,78 sn, 5 2,3 sn, 6 0,38 sn, 7 2,0 sn. Sorgu 1 en yavaşı: tür başına `count(DISTINCT player_id)` yaklaşık 1,1 milyon satırı sıralıyor; indeks karşılaştırmasında ve maliyet analizinde örnek olarak kullanılabilir.

**Karar (S-04, 19 Kasım):** Her sorguda 3+ tablolu JOIN, alt sorgu veya CTE ve GROUP BY/HAVING ya da window fonksiyonu birlikte bulunacak. Ara rapordaki plana göre 2 ve 5 numaralı sorgularda alt sorgu yok; bunlara anlamlı bir alt sorgu veya CTE eklenmeli. Örneğin 2'de yayıncı gelirleri bir CTE'de toplanıp RANK dışarıda uygulanabilir; 5'te aylık süreler bir CTE'de hesaplanıp LAG dışarıda uygulanabilir.

Son raporda da bu ifade aynen kullanılmalı: "Her sorgu en az 3 tablolu JOIN, bir alt sorgu veya CTE ve GROUP BY/HAVING ya da window fonksiyonu içerir."

## İndeks ölçüm tablosu

Ölçüm: 25 Kasım (M), `game_store` tam veri, PostgreSQL 16.15, `shared_buffers` 128 MB, `work_mem` 4 MB. Her satır 1 ısınma + 3 ölçümün ortalaması. Kaynak: `sql/07_index_benchmark.sql`, ham çıktı ve bütün planlar: `sql/benchmark-results/2026-11-25.txt`.

| # | İş | İndeks | İndeksli: plan | İndeksli (ms) | İndekssiz: plan | İndekssiz (ms) | Hızlanma |
| --- | --- | --- | --- | --- | --- | --- | --- |
| 2 | Oyuncunun bir oyundaki toplam süresi (iade, değerlendirme kuralı) | ix_play_sessions_player_game | Index Scan | 0,05 | Seq Scan | 63,4 | ~1.170× |
| 10 | Oyuncunun son 50 cüzdan hareketi (Cüzdan ekranı) | ix_wallet_tx_player_created | Index Scan | 0,15 | Seq Scan | 65,5 | ~430× |
| 5 | Oyuncunun son 20 siparişi (Siparişlerim ekranı) | ix_orders_buyer_date | Index Scan | 0,06 | Seq Scan | 13,0 | ~210× |
| 6 | Tipik bir yayıncının aylık satış raporu (`v_publisher_sales`) | ix_order_items_product | Bitmap Index Scan | 5,8 | Seq Scan | 48,6 | 8,3× |
| 8 | Bir oyunun başarım açılma sayıları | ix_player_achievements_game_ach | Bitmap Index Scan | 20,4 | Seq Scan | 63,7 | 3,1× |
| 11 | Bir ürünün o anki indirimi | ix_discounts_product_period | Index Scan | 0,03 | Bitmap Index Scan (EXCLUDE kısıtının GiST indeksi) | 0,06 | 2,2× |
| 1 | Sorgu 6: hiç oynanmayan oyunlar | ix_play_sessions_player_game | Index Only Scan | 332 | Seq Scan | 536 | 1,6× |
| 4 | Son haftanın en çok oynanan oyunları (dar tarih aralığı) | ix_play_sessions_start_time | Index Scan | 71 | Seq Scan | 110 | 1,5× |
| 9 | Sorgu 4: en nadir başarımlar | ix_player_achievements_game_ach | Index Scan | 844 | Seq Scan | 895 | 1,1× |
| 3 | Sorgu 5: aylık oynama (son 6 ay) | ix_play_sessions_start_time | Index Scan (diğer indeks) | 2.077 | aynı plan | 2.198 | 1,0× |
| 7 | Sorgu 1: tür bazında gelir | ix_order_items_product | Seq Scan | 6.166 | Seq Scan | 5.979 | 1,0× |
| 12 | En büyük yayıncının raporu (satışların %19'u) | ix_order_items_product | Seq Scan | 195 | Seq Scan | 197 | 1,0× |

### Yorum (rapor bölüm 5.8 için)

- **İndeks, tablonun küçük bir kısmını seçen aramalarda belirleyici.** Bir oyuncunun cüzdanı, siparişleri ya da bir oyundaki süresi gibi ekranların ve iş kurallarının yaptığı aramalar indeksle milisaniyenin altına iniyor (210–1.170 kat). İndeks yokken her biri 100–600 bin satırlık tabloyu baştan sona okuyor.
- **Seçicilik düştükçe fayda kayboluyor.** Aynı rapor (`v_publisher_sales`), tipik bir yayıncıda indeksi kullanıyor (8,3×). Satışların %19'una sahip en büyük yayıncıda ise planlayıcı tabloyu sırayla okumayı seçiyor; indeks varken de yokken de süre aynı (#6 ve #12). Tarih indeksi de aynı davranışı gösteriyor: son hafta için kullanılıyor (#4), oturumların %56'sını seçen son 6 ay için kullanılmıyor (#3).
- **Büyük analitik sorgularda indeks belirleyici değil.** Sorgu 1, 4 ve 5 tabloların büyük kısmını okuyup grupluyor; süreyi sıralama ve gruplama belirliyor, indeks %0–10 fark yaratıyor. Sorgu 1'in süresini `genre_play` CTE'si belirliyor. Plana göre PostgreSQL bu CTE'yi korelasyonlu alt sorgunun içine yerleştiriyor ve tür başına bir kez, yani 15 kez çalıştırıyor (`loops=15`). Her seferinde `count(DISTINCT player_id)` için ~72 bin oturum sıralanıyor, toplam ~1,07 milyon satır. `MATERIALIZED` ile CTE'yi tek seferde hesaplatmak süreyi değiştirmedi (4,1 → 4,0 sn): maliyet sıralamanın kendisinde. Ölçüm tablosundaki 6,2 sn, `EXPLAIN ANALYZE`'ın düğüm başına zaman ölçmesinin ek yükünü de içeriyor; sorgu tek başına ~4,1 sn sürüyor.
- **Index Only Scan daha fazla blok okuyabilir ama daha hızlıdır.** Sorgu 6'da indeksli plan 414.730, indekssiz plan 8.485 blok okuyor. Buna rağmen indeksli plan daha hızlı (332 ms / 536 ms): blokların neredeyse tamamı bellekten (shared hit) geliyor ve her kütüphane satırı için yalnızca küçük bir indeks aralığı taranıyor.
- **`ix_discounts_product_period` gereksiz.** İndeks kaldırıldığında planlayıcı aynı aramayı EXCLUDE kısıtının GiST indeksiyle 0,06 ms'de yapıyor. Bu B-tree indeksi yalnızca yazma maliyeti ekliyor; silinmesi önerilebilir (ön bulgu doğrulandı).

Her ölçüm aynı koşullarda yapıldı: önce bir kez ısınma, sonra 3 ölçümün ortalaması. EXPLAIN çıktısının tamamı ekte, rapor içinde özet.

### İndeksin işe yaramadığı durumlar (ön bulgular, 25 Kasım, T)

Ölçümler tam veriyle (20.000 oyuncu) ama `play_sessions` için geçici test verisiyle yapıldı; 10. adım tamamlanınca `07_index_benchmark.sql` ile tekrar ölçülmeli.

- **`ix_discounts_product_period` (B-tree):** Tek bir ürünün o anki indirimi arandığında B-tree 0,04 ms, yalnızca EXCLUDE kısıtının GiST indeksi 0,6 ms; ikisi de ihmal edilebilir. `v_catalog` ise bütün ürünlerin indirimine baktığı ve tablo küçük olduğu için (~5.500 satır) her iki durumda da Seq Scan seçiyor (1,2 ms). Sonuç: bu indeks ekranda fark yaratmıyor; EXCLUDE kısıtının GiST indeksi tek ürün aramasına zaten yetiyor.
- **`ix_play_sessions_start_time` (sorgu 5):** Sorgu son 6 ayı istediği ve test verisinde oturumların büyük kısmı bu aralığa düştüğü için planlayıcı indeksi kullanmadı (seçicilik düşük, Seq Scan daha ucuz). İndeksin fayda sağlaması için tarih filtresinin tablonun küçük bir kısmını seçmesi gerekir; gerçek veride oturumlar 2024'ten bugüne yayılacağı için tekrar ölçülmeli.
- **Güncelleme (25 Kasım, M, adım 10 sonrası gerçek veri):** Sorgu 5'in "son 6 ay" filtresi 597.631 oturumun 331.987'sini (%56) seçiyor; planlayıcı `ix_play_sessions_start_time` yerine `ix_play_sessions_player_game` üzerinden bütün tabloyu sırayla okuyor (2,3 sn). Ön bulgu gerçek veride de doğrulandı. Tarih indeksinin farkını göstermek için ölçümde dar bir aralık (ör. son 7 gün) kullanılabilir. Sorgu 6: 0,38 sn, sorgu 7: 2,0 sn.
- **Sorgu 7, indeks değil sorgu yazımı:** Korelasyonlu alt sorgu ülke ortalamasını her oyuncu için 20.000 satırlık CTE üzerinden yeniden hesapladığında sorgu ~19 sn sürdü; hiçbir indeks bunu düzeltemez. Ülke ortalamaları ayrı bir CTE'de bir kez hesaplanıp alt sorgu 7 satırlık tabloya bağlanınca 1,5 sn'ye indi. Raporda "sorgu maliyeti analizi" örneği olarak kullanılabilir.

## Teslim edilecek dosyalar

- `BIL372_Son_Rapor.pdf`
- `sql/` (01–07 betikleri)
- `data-gen/` (betikler; CSV çıktıları hariç)
- `app/` (kaynak kod ve `pom.xml`; `target/` hariç)
- `README.md` ve `docs/`
