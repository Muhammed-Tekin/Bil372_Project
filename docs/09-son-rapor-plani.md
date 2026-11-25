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

## Bölüm 5'in alt başlıkları

Rehber bu başlıkları açıkça sayıyor:

1. **Mimari:** İki katmanlı yapı, JDBC ile erişim ([04 Mimari](04-mimari.md)).
2. **Yazılım, donanım ve VTYS bilgileri:** İşletim sistemi, işlemci, RAM, disk türü; PostgreSQL sürümü ve önemli ayarlar (`shared_buffers`, `work_mem`); Java, JavaFX, JDBC sürücüsü, Python sürümleri.
3. **Tabloların oluşturulması:** Betik özeti, kısıtlar ve ON DELETE kuralları tablosu.
4. **Görüntüler (view):** 5 view'ın tanımı ve hangi ekranda kullanıldığı.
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

| Sorgu | İndeks | Önce: plan | Önce: süre (ms) | Sonra: plan | Sonra: süre (ms) | Yorum |
| --- | --- | --- | --- | --- | --- | --- |
| | | | | | | |

Her ölçüm aynı koşullarda yapılmalı: önce bir kez ısınma çalıştırması, sonra 3 ölçümün ortalaması. EXPLAIN çıktısının tamamı ekte, rapor içinde özet.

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
