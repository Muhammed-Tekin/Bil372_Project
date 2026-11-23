# Kodlama Rehberi

Yazılacak bütün kodun listesi, yazım sırası ve ortak kurallar. Her parçanın ayrıntılı tanımı kendi spesifikasyonundadır:

- [12 SQL spesifikasyonu](12-sql-spesifikasyonu.md): roller, view'lar, fonksiyonlar, indeksler, sorgular, ölçüm betiği
- [13 Veri üretimi](13-veri-uretimi.md): `generate.py`, `load.sql`, `demo.sql`
- [14 Uygulama spesifikasyonu](14-uygulama-spesifikasyonu.md): JavaFX uygulaması

## Yazılacak dosyalar ve sıra

Sıra bağımlılıklara göredir: bir dosya, solundaki "Bağımlı olduğu" dosyalar bitmeden test edilemez.

| # | Dosya | Bağımlı olduğu | Spesifikasyon | Sorumlu | Hedef |
| --- | --- | --- | --- | --- | --- |
| 0 | `sql/01_schema.sql` (küçük ek: `pgcrypto`) | — | [12](12-sql-spesifikasyonu.md) authenticate | T | 20 Kasım |
| 1 | `sql/03_views.sql` (`app_user_id()` dahil) | 0 | [12](12-sql-spesifikasyonu.md) 03 | T | 22 Kasım |
| 2 | `sql/04_functions.sql` | 0, 1 | [12](12-sql-spesifikasyonu.md) 04 | M (satın alma, `authenticate`), T (iade, trigger, diğerleri); `app_user_id` burada değil, `03_views.sql`'de | 23 Kasım |
| 3 | `sql/02_roles.sql` | 1, 2 | [12](12-sql-spesifikasyonu.md) 02 | M | 23 Kasım |
| 4 | `data-gen/generate.py`, `load.sql` | 0, 2 (trigger adı) | [13](13-veri-uretimi.md) | T (1–9. adımlar), M (10–12. adımlar) | 24 Kasım |
| 5 | `data-gen/demo.sql` | 4 | [13](13-veri-uretimi.md) | M | 25 Kasım |
| 6 | `sql/05_indexes.sql` | 4 | [12](12-sql-spesifikasyonu.md) 05 | T | 25 Kasım |
| 7 | `sql/06_queries.sql` | 4 | [12](12-sql-spesifikasyonu.md) 06 | M (1–4), T (5–7) | 25 Kasım |
| 8 | `sql/07_index_benchmark.sql` | 6, 7 | [12](12-sql-spesifikasyonu.md) 07 | M | 26 Kasım |
| 9 | `app/` iskeleti: pom.xml, db, Session, Tx, DbErrors, giriş | 3 | [14](14-uygulama-spesifikasyonu.md) | M | 24 Kasım |
| 10 | `app/` öncelik 1 ekranları | 9, 5 | [14](14-uygulama-spesifikasyonu.md) | M, T | 28 Kasım |
| 11 | `app/` öncelik 2 ve 3 ekranları | 10 | [14](14-uygulama-spesifikasyonu.md) | M, T | 30 Kasım |

4 ve 9 numaralı işler, 2 ve 3 bitmeden de başlayabilir: veri üretimi Python'da, uygulama iskeleti Java'da bağımsız ilerler. İkisi paralel yürütülürse takvim rahatlar.

## Bitti sayılması için

Bir dosya ancak şunlar sağlanınca "bitti" sayılır ve checklist'te işaretlenir:

1. Spesifikasyondaki her madde var. Spesifikasyondan sapıldıysa doküman da aynı commit'te güncellendi.
2. Boş bir veritabanında README'deki sırayla, hatasız çalışıyor (SQL için); `mvn javafx:run` ile açılıyor (uygulama için).
3. İlgili testler ([07](07-test-plani.md)) geçti ve sonuçları test planındaki "Durum" sütununa yazıldı.
4. Diğer üye kodu bir kez okudu (kısa da olsa).

## Ortak kurallar

### SQL

- Anahtar kelimeler BÜYÜK harf, adlar `snake_case`.
- Her betik başında: dosya adı, amaç ve hangi betiklerden sonra çalıştığı (yorum olarak).
- Tekrar çalıştırılabilir: `CREATE OR REPLACE FUNCTION/VIEW`, `DROP … IF EXISTS`, `CREATE INDEX IF NOT EXISTS`.
- Fonksiyon parametreleri `p_` ile, yerel değişkenler `v_` ile başlar (sütun adlarıyla karışmasın diye).
- İş kuralı hatası yalnızca [12](12-sql-spesifikasyonu.md)'deki `GS0xx` kodlarıyla verilir; yeni bir kod gerekirse önce o tabloya eklenir, sonra [14](14-uygulama-spesifikasyonu.md)'deki mesaj tablosuna.
- Fonksiyonlar `COMMIT`/`ROLLBACK` içermez.
- Parola, kullanıcı adı veya yerel yol yazılmaz.

### Python (veri üretimi)

- Tek dosya yeterli: `generate.py`; her tablo grubu için bir fonksiyon (`gen_users`, `gen_catalog`, …).
- Sabitler (satır sayıları, tarih aralıkları, seed) dosyanın başında tek bir yerde.
- CSV yazmak için standart `csv` modülü; Pandas kullanılmaz (bağımlılık ve bellek).
- Betik, ürettiği her tablonun satır sayısını sonunda ekrana yazar.

### Java

- Paket ve sınıf düzeni [14](14-uygulama-spesifikasyonu.md)'deki gibi; yeni bir katman eklenmez.
- SQL yalnızca `repository` ve `ReportService` içinde; `PreparedStatement` zorunlu.
- `try-with-resources` ile her `PreparedStatement` ve `ResultSet` kapatılır.
- Çok tablolu her yazma işlemi `Tx.inTransaction` ile.
- Arayüz metinleri Türkçe; kod içi adlar (sınıf, metot, değişken) İngilizce.

## Git

- Her zaman `git pull` ile başlayın; iki kişi aynı dosyada çalışacaksa önceden konuşun (özellikle `04_functions.sql` ve `generate.py`).
- Küçük ve tek konulu commit'ler. Mesaj biçimi:

| Önek | Ne için | Örnek |
| --- | --- | --- |
| `feat(db):` | SQL betikleri | `feat(db): purchase_item ve finalize_order fonksiyonları` |
| `feat(data):` | Veri üretimi | `feat(data): sipariş ve cüzdan hareketi üretimi` |
| `feat(app):` | Uygulama | `feat(app): sepet ekranı ve checkout transaction'ı` |
| `fix:` | Hata düzeltme | `fix(db): iade sonrası sipariş durumu güncellenmiyordu` |
| `test:` | Test betikleri veya sonuçları | `test: T-07–T-12 sonuçları` |
| `docs:` | Dokümanlar, rapor | `docs: checklist güncellemesi` |
| `chore:` | Ayar, .gitignore vb. | `chore: pom.xml'e JDBC sürücüsü` |

- Bir checklist maddesi biterse kutusu aynı commit'te işaretlenir.
- Üretilen CSV'ler, `target/`, `db.properties` ve IDE dosyaları commit'lenmez (`.gitignore`).

## Spesifikasyonların dayandığı kararlar

Aşağıdaki sorular 19 Kasım'da kapandı; spesifikasyonlar bu kararlara göre yazıldı. Ayrıntı: [10 Riskler ve açık sorular](10-riskler-ve-acik-sorular.md).

| No | Soru | Karar |
| --- | --- | --- |
| S-07 | Ana oyun iade edilince oyuncunun satın aldığı DLC'lere ne olur? | DLC'ler de otomatik iade edilir, parası geri verilir |
| S-08 | Hediye edilen ürünün iadesini kim ister, para kime döner? | Ödeyen ister, para ödeyene döner, ürün alıcının kütüphanesinden çıkar |
| S-09 | Hediye herkese mi, yalnızca arkadaşlara mı gönderilebilir? | Yalnızca kabul edilmiş arkadaşlara (`GS005`) |
