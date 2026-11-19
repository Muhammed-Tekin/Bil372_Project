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
| 8 | Referanslar | PostgreSQL belgeleri, JavaFX, JDBC sürücüsü, Faker, ders kitabı | Ekip | Yeni |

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
| 1 | Tür bazında gelir ve oyuncu başına ortalama oynama süresi | | | | | |
| 2 | Yayıncı başına en çok gelir getiren 3 oyun | | | | | |
| 3 | İndirim öncesi ve sırasında günlük satış | | | | | |
| 4 | En nadir 10 başarım | | | | | |
| 5 | Aylık oynama süresi ve önceki aya göre değişim | | | | | |
| 6 | Satın alıp hiç oynamadığı oyunu en çok olanlar | | | | | |
| 7 | Ülke ortalamasının üstünde harcayan oyuncular ve en çok oynadıkları tür | | | | | |

**Karar (S-04, 19 Kasım):** Her sorguda 3+ tablolu JOIN, alt sorgu veya CTE ve GROUP BY/HAVING ya da window fonksiyonu birlikte bulunacak. Ara rapordaki plana göre 2 ve 5 numaralı sorgularda alt sorgu yok; bunlara anlamlı bir alt sorgu veya CTE eklenmeli. Örneğin 2'de yayıncı gelirleri bir CTE'de toplanıp RANK dışarıda uygulanabilir; 5'te aylık süreler bir CTE'de hesaplanıp LAG dışarıda uygulanabilir.

Son raporda da bu ifade aynen kullanılmalı: "Her sorgu en az 3 tablolu JOIN, bir alt sorgu veya CTE ve GROUP BY/HAVING ya da window fonksiyonu içerir."

## İndeks ölçüm tablosu

| Sorgu | İndeks | Önce: plan | Önce: süre (ms) | Sonra: plan | Sonra: süre (ms) | Yorum |
| --- | --- | --- | --- | --- | --- | --- |
| | | | | | | |

Her ölçüm aynı koşullarda yapılmalı: önce bir kez ısınma çalıştırması, sonra 3 ölçümün ortalaması. EXPLAIN çıktısının tamamı ekte, rapor içinde özet.

## Teslim edilecek dosyalar

- `BIL372_Son_Rapor.pdf`
- `sql/` (01–07 betikleri)
- `data-gen/` (betikler; CSV çıktıları hariç)
- `app/` (kaynak kod ve `pom.xml`; `target/` hariç)
- `README.md` ve `docs/`
