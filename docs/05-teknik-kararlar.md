# Teknik Kararlar

Her karar için bağlam, seçenekler, seçim ve sonuç yazılır. Bir karar değişirse eski kayıt silinmez; durumu "Değiştirildi" yapılır ve yenisi eklenir. Son raporun "Tasarımın Uyarlanması" bölümü bu kayıtlardan beslenir.

| No | Karar | Durum |
| --- | --- | --- |
| TK-01 | VTYS olarak PostgreSQL 16 | Kabul |
| TK-02 | Java 21 + JavaFX masaüstü uygulaması, düz JDBC | Kabul |
| TK-03 | İki katmanlı mimari; para ve sahiplik kuralları saklı fonksiyonlarda | Kabul |
| TK-04 | Sepet satın alması: uygulama yönetimli transaction içinde ürün başına fonksiyon çağrısı | Kabul |
| TK-05 | Eşzamanlılık için `SELECT … FOR UPDATE` ve READ COMMITTED | Kabul |
| TK-06 | Rol bazlı giriş rolleri ve `app.user_id` oturum değişkeni | Kabul |
| TK-07 | `wallet_balance` ve `total_amount` için bilinçli denormalizasyon | Kabul |
| TK-08 | Türetilmiş nitelikler view'larda hesaplanır | Kabul |
| TK-09 | Silme yerine pasife alma (soft delete) | Kabul |
| TK-10 | Sentetik veri: Python, CSV + COPY, sabit seed | Kabul (Faker kısmı TK-15 ile değişti) |
| TK-11 | İndeksler veri yüklendikten sonra oluşturulur | Kabul |
| TK-12 | Parola hash'i: pgcrypto `crypt()` ile bcrypt | Kabul |
| TK-13 | İade edilen ürünün oturum ve başarım kayıtları silinir | Kabul |
| TK-14 | `app_user_id()` fonksiyonu `03_views.sql`'de tanımlanır | Kabul |
| TK-15 | Veri üretici dış kütüphane kullanmaz (Faker yerine sabit isim listeleri) | Kabul |
| TK-16 | Performans ekranı indeksleri planlayıcı ayarlarıyla kapatır, `DROP INDEX` kullanmaz | Kabul |

---

## TK-01 — VTYS olarak PostgreSQL 16

- **Bağlam:** Projede window fonksiyonları, CTE, Row Level Security, kısıt türleri ve okunabilir sorgu planları gerekiyor.
- **Seçenekler:** PostgreSQL, MySQL 8, SQL Server Express.
- **Seçim:** PostgreSQL 16.
- **Gerekçe:** `EXCLUDE` kısıtı (çakışan indirimleri veritabanında engeller), Row Level Security, `EXPLAIN (ANALYZE, BUFFERS)` çıktısı, `COPY` ile hızlı yükleme ve ücretsiz olması. MySQL'de EXCLUDE ve RLS yok.
- **Sonuç:** `btree_gist` eklentisi gerekir. Kurulumda `CREATE EXTENSION` için yetkili kullanıcı (postgres) kullanılır.

## TK-02 — Java 21 + JavaFX, düz JDBC

- **Bağlam:** Ders, uygulamanın ODBC/JDBC ile veritabanına erişmesini şart koşuyor.
- **Seçenekler:** JavaFX + JDBC; Spring Boot web + JDBC; Python + pyodbc.
- **Seçim:** JavaFX masaüstü, Maven, PostgreSQL JDBC sürücüsü. ORM yok.
- **Gerekçe:** JDBC şartını doğrudan karşılıyor, transaction yönetimi (`setAutoCommit`, `commit`, `rollback`) kodda açıkça görünüyor. ORM, demoda gösterilmesi gereken SQL ve transaction'ları gizlerdi.
- **Sonuç:** Bütün SQL elle yazılır; `PreparedStatement` zorunludur.

## TK-03 — İki katman; para ve sahiplik kuralları veritabanında

- **Bağlam:** Ders iki veya üç katman istiyor. İş kurallarının bir kısmı (bakiye, sahiplik, iade) tutarlılık için kritik.
- **Seçenekler:** (a) Kurallar Java'da, tablolara doğrudan yazma. (b) Kurallar saklı fonksiyonlarda, Java fonksiyonu çağırır. (c) Ayrı uygulama sunucusu (üç katman).
- **Seçim:** (b), iki katman.
- **Gerekçe:** Oyuncu rolünün `orders`, `library` ve `players.wallet_balance` üzerindeki yazma yetkisi REVOKE ile kaldırılıyor (ara rapor bölüm 6). Bu yüzden bu tablolara yazma yalnızca `SECURITY DEFINER` fonksiyonlarla mümkün. Kural veritabanında olduğu için uygulamadaki bir hata bakiyeyi negatife düşüremez.
- **Sonuç:** Fonksiyonlar `SET search_path = store` ile tanımlanır (SECURITY DEFINER fonksiyonlarda arama yolu saldırısını önler).

## TK-04 — Sepet satın alması: uygulama yönetimli transaction

- **Bağlam:** Ders, transaction yönetiminin uygulamada (BEGIN/COMMIT/ROLLBACK) gösterilmesini istiyor. Bütün satın alma tek bir fonksiyonda olsaydı uygulamanın transaction'ı tek satırlık kalırdı.
- **Seçim:** Ara rapordaki `purchase_products` üç fonksiyona bölünür: `create_order`, `purchase_item` (sepetteki her ürün için), `finalize_order`. Java tarafı `setAutoCommit(false)` ile transaction'ı açar, fonksiyonları sırayla çağırır, hata yoksa `commit`, varsa `rollback` yapar.
- **Gerekçe:** Sepetin üçüncü ürünü başarısız olduğunda ilk iki ürünün de geri alındığı demoda açıkça gösterilebilir.
- **Sonuç:** Son raporda fonksiyon adları ara rapordan farklı olacak; rapor buna göre güncellenmeli.

## TK-05 — Eşzamanlılık: FOR UPDATE ve READ COMMITTED

- **Bağlam:** Aynı oyuncu iki pencereden aynı anda satın alırsa bakiye iki kez okunup ikisi de geçebilir.
- **Seçenekler:** SERIALIZABLE izolasyon; satır kilidi (`SELECT … FOR UPDATE`); yalnızca CHECK kısıtına güvenmek.
- **Seçim:** Varsayılan READ COMMITTED + `purchase_item` başında oyuncunun `players` satırını `FOR UPDATE` ile kilitlemek.
- **Gerekçe:** SERIALIZABLE'da uygulamanın serileştirme hatalarını yakalayıp yeniden denemesi gerekir. Satır kilidi daha basit ve demoda gözlemlenebilir: ikinci pencere bekler. CHECK kısıtı da son savunma hattı olarak kalır.

## TK-06 — Rol bazlı giriş ve `app.user_id`

- **Bağlam:** Ara rapor, her kullanıcının veritabanına kendi rolünün yetkileriyle bağlanacağını söylüyor. 20.000 oyuncu için ayrı veritabanı kullanıcısı açmak pratik değil.
- **Seçim:** Üç ortak giriş rolü (`app_player`, `app_publisher`, `app_admin`) ve kimlik doğrulama için `app_auth`. Uygulama, kullanıcı kimliğini oturum değişkeni `app.user_id` ile veritabanına bildirir; fonksiyonlar ve RLS politikaları bunu okur.
- **Sınır:** Bir oyuncu veritabanına `app_player` parolasıyla doğrudan bağlanabilseydi `app.user_id` değerini değiştirebilirdi. Proje kapsamında giriş rolü parolaları yalnızca uygulamada bulunduğu için bu kabul edilebilir; raporda bu sınır açıkça yazılmalı.
- **Alternatif:** Fonksiyonlara her çağrıda imzalı bir oturum anahtarı gönderilmesi. Kapsam dışı bırakıldı.

## TK-07 — Bilinçli denormalizasyon

- **`players.wallet_balance`:** `wallet_transactions` toplamından türetilebilir. Her satın almada 250.000+ satırlık tabloyu toplamak yerine satırda tutulur ve yalnızca fonksiyonlarda güncellenir. Tutarlılık testi: [07 Test planı](07-test-plani.md) T-15.
- **`orders.total_amount`:** Sipariş kalemlerinden türetilebilir; sipariş listelerinde hız için saklanır, `finalize_order` içinde yazılır.
- **Sonuç:** Ara raporda "tüm tablolar BCNF'dedir" deniyor. Bu iki sütun fonksiyonel bağımlılık açısından BCNF'yi bozmaz (anahtara bağlılar), ama tekrar eden veri içerir. Son raporda bu ayrım açıkça yazılmalı.

## TK-08 — Türetilmiş nitelikler view'larda

- `age`, `current_price`, `recommend_ratio`, `duration` tabloda tutulmaz; view'larda hesaplanır. Fiyatın ve oranın iki yerde tutulup tutarsızlaşması böylece önlenir.

## TK-09 — Silme yerine pasife alma

- Kullanıcılar `is_active = false`, ürünler `is_listed = false` ile kaldırılır. Mali kayıtlara bağlı satırlar `ON DELETE RESTRICT` ile korunduğu için fiziksel silme zaten yalnızca hiç işlemi olmayan kayıtlarda mümkündür.

## TK-10 — Sentetik veri

- **Seçenekler:** Mockaroo; Python + Faker.
- **Seçim:** Python + Faker, `faker.seed_instance(372)` ile sabit seed; CSV üretip `COPY` ile yükleme.
- **Gerekçe:** Mockaroo tablolar arası tutarlılığı (oturumun yalnızca sahip olunan oyun için üretilmesi, bakiyenin hareketlerin toplamına eşit olması) sağlayamaz. `COPY`, satır satır INSERT'e göre çok daha hızlıdır ve ders "toplu yükleme" istiyor.
- **Sonuç:** Yükleme süreleri ölçülüp son rapora yazılır.

## TK-11 — İndeksler veri yüklendikten sonra

- Yüklemeden önce tanımlı indeksler her satırda güncellenir ve yüklemeyi yavaşlatır. PK, UNIQUE ve EXCLUDE kısıtlarının indeksleri şemayla gelir; `05_indexes.sql` yükleme ve `ANALYZE` sonrasında çalıştırılır.

## TK-12 — Parola hash'i

- **Seçim:** `pgcrypto` eklentisinin `crypt(password, gen_salt('bf'))` fonksiyonu; doğrulama `authenticate()` içinde.
- **Gerekçe:** Parola hiçbir zaman açık metin saklanmaz; Java tarafına ek kütüphane gerekmez.
- **Sonuç:** 20.000 sentetik kullanıcı için bcrypt hesaplamak yavaş olur. Bütün sentetik kullanıcılara aynı, önceden hesaplanmış hash verilir; demo hesapları ayrıca oluşturulur.

## TK-13 — İade edilen ürünün oturum ve başarım kayıtları silinir

- **Bağlam:** `play_sessions` ve `player_achievements`, `library` tablosuna `ON DELETE CASCADE` ile bağlı. İade onaylanıp ürün kütüphaneden silinince o oyunun oturumları ve başarımları da silinir.
- **Seçenekler:** (a) Silinsin: iade 2 saatten az oynanmış oyunlar için olduğundan kaybolan veri azdır. (b) Korunsun: `library` satırı silinmez, `is_refunded` gibi bir alanla işaretlenir; oynama ve sahiplik kontrolleri bu alana bakar.
- **Seçim:** (a), 19 Kasım'da ekip kararıyla ([10 Riskler ve açık sorular](10-riskler-ve-acik-sorular.md) S-03).
- **Gerekçe:** Model değişmez, kural tutarlıdır. Analitik sorgularda iade edilen oyunların oynama süresi zaten anlamlı değildir.
- **Sonuç:** Şemada değişiklik gerekmez; mevcut `ON DELETE CASCADE` bu davranışı sağlar (BR-14). Son raporda bu bilinçli bir veri kaybı olarak açıklanmalı.

## TK-14 — `app_user_id()` fonksiyonu `03_views.sql`'de tanımlanır

- **Bağlam:** Spesifikasyonda `app_user_id()` `04_functions.sql`'de yer alıyordu. Ancak `v_publisher_sales`, `v_player_profile` ve `v_refund_eligibility` bu fonksiyonu kullanıyor ve PostgreSQL bir view oluşturulurken içinde geçen fonksiyonun var olmasını istiyor. Kurulum sırası 01 → 03 → 04 olduğu için fonksiyon 04'te kalsaydı view'lar oluşturulamazdı.
- **Seçenekler:** (a) Fonksiyonu `03_views.sql`'in başına taşımak. (b) Ayrı bir `00_helpers.sql` dosyası. (c) Kurulum sırasını 01 → 04 → 03 yapmak. (d) View'larda fonksiyon yerine doğrudan `current_setting` kullanmak.
- **Seçim:** (a), 23 Kasım.
- **Gerekçe:** Kurulum sırası ve dosya sayısı değişmez. (c) README ve mimarideki sırayı değiştirirdi; (d) aynı kodu üç yerde tekrar eder ve anlaşılır `GS010` hatasını kaybettirirdi.
- **Sonuç:** `04_functions.sql` bu fonksiyonu tekrar tanımlamaz, yalnızca kullanır. Fonksiyonu T yazdı; checklist ve kodlama rehberi buna göre güncellendi.

## TK-15 — Veri üretici dış kütüphane kullanmaz

- **Bağlam:** TK-10'da isimler için Faker seçilmişti. `generate.py` yazılırken isim, e-posta, şirket ve oyun adlarının yalnızca birkaç sabit listeden türetilmesinin yettiği görüldü.
- **Seçenekler:** (a) Faker. (b) Betiğin içinde sabit Türkçe/İngilizce kelime listeleri ve Python'un `random` modülü.
- **Seçim:** (b), 25 Kasım.
- **Gerekçe:** Faker'ın çıktısı sürümüne göre değişebiliyor; sabit listelerle aynı seed (372) her bilgisayarda birebir aynı CSV'leri üretir (tam veri iki kez üretilip dosyalar karşılaştırıldı, aynı çıktı). Kurulacak ek paket yok; `requirements.txt` boş kalır. Veri, Faker'ın sağladığı çeşitliliğe ihtiyaç duymuyor: kurallar ve dağılımlar betiğin kendisinde.
- **Sonuç:** `generate.py` yalnızca standart kütüphaneyi kullanır. İsimler yine uydurmadır; gerçek kişi veya ürün içermez.

## TK-16 — Performans ekranı `DROP INDEX` kullanmaz

- **Bağlam:** FR-20, bir sorguyu indeksli ve indekssiz karşılaştırmayı istiyor. Mimaride ekranın indeksi `DROP INDEX` ile kaldırıp geri alması öngörülmüştü. Ancak `DROP INDEX` tablo sahipliği ister; `app_admin` sahip değil ve sahip yapılması bütün yetki modelini bozardı. Ayrıca tabloyu kilitler (R-06).
- **Seçenekler:** (a) `app_admin`'i tablo sahibi yapmak. (b) `DROP INDEX`'i SECURITY DEFINER bir fonksiyonda yapmak. (c) `SET LOCAL enable_indexscan/indexonlyscan/bitmapscan = off` ile planlayıcının indeks kullanmasını engellemek.
- **Seçim:** (c), 28 Kasım ([10](10-riskler-ve-acik-sorular.md) S-10).
- **Gerekçe:** DDL ve kilit yok, ek yetki gerekmiyor, ayarlar transaction bitince kendiliğinden geri dönüyor. (b) güvenlik açısından riskli: uygulama rolüne indeks silebilen bir fonksiyon açılmış olurdu.
- **Sonuç:** Ekran bütün indeksleri birlikte kapatır; tek bir indeksin etkisi `sql/07_index_benchmark.sql` ile ölçülür ve raporda o kullanılır. Demo adımı 11 ekranla canlı gösterilir.
