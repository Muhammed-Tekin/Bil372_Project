# Dijital Oyun Mağazası — BİL372 Veritabanı Sistemleri Projesi

Steam ve Epic Games Store örnek alınarak tasarlanan bir dijital oyun mağazasının PostgreSQL veritabanı ve JavaFX masaüstü uygulaması.

| | |
| --- | --- |
| Ders | BİL372 Veritabanı Sistemleri, TOBB ETÜ |
| Ekip | Melih Türker (231101023), Muhammed Mustafa Tekin (231101009) |
| VTYS | PostgreSQL 16 |
| Uygulama | Java 21 + JavaFX, JDBC ile iki katmanlı |
| Son rapor teslimi | 3 Aralık 2026, 23:59 |

## Durum

| Aşama | Durum |
| --- | --- |
| Gereksinim analizi, EER, mantıksal tasarım | Tamamlandı (ara rapor, 20 Ekim 2026) |
| Tablolar ve kısıtlar (`sql/01_schema.sql`) | Yazıldı; `pgcrypto` eklendi, PostgreSQL 16'da hatasız çalıştı |
| View'lar (`sql/03_views.sql`) | Yazıldı; örnek veriyle test edildi |
| Saklı fonksiyonlar (`sql/04_functions.sql`) | Yazıldı ve test edildi |
| Roller, GRANT/REVOKE, RLS (`sql/02_roles.sql`) | Yazıldı ve test edildi (`sql/tests/`) |
| İndeksler (`sql/05_indexes.sql`) | Yazıldı |
| Sentetik veri üretimi ve yükleme (`data-gen/`) | Tamam (adım 1–12 ve `demo.sql`), tam ölçekte yüklendi ve test edildi |
| Analitik sorgular ve indeks ölçümleri | Tamam: 7 sorgu ve 12 indeks ölçümü (`sql/benchmark-results/`) |
| JavaFX uygulaması | Giriş, role göre menü, `db` katmanı. Oyuncu: mağaza, ürün detayı (istek listesi, değerlendirme), sepet ve satın alma, cüzdan, kütüphane (oyun başlat/bitir), siparişlerim (iade talebi), başarımlarım, arkadaşlar, istek listesi, profil. Yayıncı: ürünlerim, fiyat ve indirim, başarımlar, satış raporları. Admin: kullanıcı yönetimi, iade talepleri, analitik raporlar, performans ekranı. Üç rolde ortak Ayarlar: açık/koyu tema, yazı boyutu, parola değiştirme. Bütün ekranlar yazıldı ve arayüzde denendi (28 Kasım) |
| Son rapor ve demo | Yapılacak |

Ayrıntılı iş listesi: [docs/06-checklist.md](docs/06-checklist.md)

## Klasör yapısı

Aşağıdaki yapı hedeflenen yapıdır. "(planlandı)" ile işaretli olanlar henüz oluşturulmadı.

```text
372proje/
├── README.md
├── Proje_Tanımı.docx            Dersin proje rehberi
├── docs/                        Proje dokümantasyonu
├── rapor/                       Ara rapor (Word, PDF); son rapor buraya gelecek
├── sql/
│   ├── 01_schema.sql            Tablolar, anahtarlar, kısıtlar, ON DELETE kuralları
│   ├── 02_roles.sql             Roller, GRANT/REVOKE, Row Level Security
│   ├── 03_views.sql             app_user_id(), iç view v_refund_eligibility_all ve 6 view: v_catalog, v_publisher_sales, v_player_profile, v_player_directory, v_refund_eligibility, v_achievement_stats
│   ├── 04_functions.sql         authenticate, create_order, purchase_item, finalize_order, iade, cüzdan, oturum, friend_library, değerlendirme trigger'ı
│   ├── 05_indexes.sql           7 performans indeksi
│   ├── 06_queries.sql           7 analitik sorgu
│   ├── 07_index_benchmark.sql   İndeksli/indekssiz EXPLAIN ANALYZE karşılaştırması (otomatik, ~2 dk)
│   ├── benchmark-results/       Ölçüm çıktıları ve planlar
│   └── tests/                   Test betikleri (fonksiyon/rol testleri kendi verisini ekleyip ROLLBACK yapar; test_data_load.sql ve test_data_activity.sql yüklenen veriyi kontrol eder; test_refunds_sessions.sql iade, cüzdan, oturum fonksiyonlarını, K-03–K-07 düzeltmelerini ve `v_library`'yi, `create_publisher`'ı ve satış raporunun indirim sütunlarını dener; test_constraints.sql şema kısıtlarını ve silme kurallarını (T-01–T-06) dener)
├── data-gen/                    Sentetik veri: generate.py (CSV üretir), load.sql (\copy ile yükler)
│   ├── generate.py
│   ├── load.sql                 \copy komutları, sequence ayarı
│   ├── demo.sql                 Demo hesapları ve güncel tarihli demo verisi (tekrar çalıştırılabilir)
│   └── requirements.txt
└── app/                         Maven tabanlı JavaFX uygulaması
    ├── pom.xml
    ├── mvnw, mvnw.cmd           Maven Wrapper (Maven kurmadan derler)
    └── src/main/
        ├── java/tr/edu/etu/bil372/store/   App, db, repository, service, ui
        └── resources/                      fxml/, css/, db.properties.example
```

## Kurulum

### Gerekli yazılımlar

- PostgreSQL 16 (pgAdmin ile birlikte)
- Java 21 veya üstü JDK (Maven kurmak gerekmez; `app/mvnw` kullanılır)
- Python 3.11+ (veri üretimi için)

### Veritabanını kurma

```bash
createdb -U postgres game_store
```

```bash
psql -U postgres -d game_store -f sql/01_schema.sql
```

Betik `store` şemasını sıfırdan kurar: varsa önce siler. Diğer betikler yazıldıkça şu sırayla çalıştırılacak:

1. `01_schema.sql`
2. `03_views.sql`
3. `04_functions.sql`
4. `02_roles.sql` (view ve fonksiyonlara yetki verdiği için onlardan sonra)
5. Veri yükleme ve `ANALYZE`
6. `05_indexes.sql` (veriden sonra; nedeni [TK-11](docs/05-teknik-kararlar.md))
7. `06_queries.sql`, `07_index_benchmark.sql`

### Veri üretme ve yükleme

Ek paket gerekmez; betik yalnızca Python standart kütüphanesini kullanır. Önce küçük veriyle denemek için `--scale 0.025` (500 oyuncu) eklenebilir.

```bash
python data-gen/generate.py --out data-gen/out
```

```bash
psql -U postgres -d game_store -v ON_ERROR_STOP=1 -v demo_pw=PAROLA -f data-gen/load.sql
```

`PAROLA` bütün kullanıcıların uygulamaya giriş parolası olur. Kontrol: `psql -U postgres -d game_store -f sql/tests/test_data_load.sql` (her satır "GEÇTİ").

### Uygulamayı çalıştırma

1. Giriş rollerine parola verin (bir kez, `psql` ile; parolayı kendiniz seçin):

   ```sql
   ALTER ROLE app_auth PASSWORD '...';
   ALTER ROLE app_player PASSWORD '...';
   ALTER ROLE app_publisher PASSWORD '...';
   ALTER ROLE app_admin PASSWORD '...';
   ```

2. `app/src/main/resources/db.properties.example` dosyasını aynı klasöre `db.properties` adıyla kopyalayın; veritabanı adresini ve bu parolaları yazın. `db.properties` `.gitignore`'dadır, depoya girmez.
3. `app` klasöründe çalıştırın (Windows'ta `mvnw.cmd`, Git Bash'te `./mvnw`). İlk çalıştırmada Maven ve kütüphaneler bir kez indirilir:

```bash
cd app
```

```bash
./mvnw javafx:run
```

Hatalar `app/app.log` dosyasına yazılır.

#### Sorun giderme: ekranlar "Beklenmeyen bir hata oluştu" diyor

`app.log`'da `Unresolved compilation problems` (ör. "FriendRow cannot be resolved to a type") ya da yeni bir sınıf için `ClassNotFoundException` görüyorsanız sorun kodda değil, derleme çıktısındadır. VS Code'un Java eklentisi (Red Hat) arka planda projeyi Maven'ın kullandığı `app/target/classes` klasörüne derler. `git pull`'dan sonra yeni dosyaları henüz görmeden derlerse hatalı `.class` dosyaları yazar; Maven bu dosyaları kaynaktan yeni gördüğü için tekrar derlemez ve uygulama hatalı sınıfları yükler (28 Kasım'da yaşandı).

Çözüm: uygulamayı kapatın ve temiz derlemeyle başlatın (`clean` eski çıktıyı siler):

```bash
./mvnw clean javafx:run
```

Tekrarlanmaması için `git pull`'dan sonra uygulamayı `clean` ile başlatın ya da VS Code'da bu proje için otomatik Java derlemesini kapatın (ayarlar → "Java › Autobuild: Enabled", `java.autobuild.enabled`). Hata altını çizmeleri çalışmaya devam eder; yalnızca `.class` dosyası yazılmaz.

## Dokümanlar

| Doküman | İçerik |
| --- | --- |
| [01 Proje özeti](docs/01-proje-ozeti.md) | Problem, miniworld, kullanıcılar, kavramlar sözlüğü |
| [02 Gereksinimler](docs/02-gereksinimler.md) | İş kuralları, fonksiyonel ve fonksiyonel olmayan gereksinimler, ders şartlarının izlenebilirliği |
| [03 Kapsam](docs/03-kapsam.md) | Kapsam içi ve dışı, varsayımlar, kısıtlar, teslimler |
| [04 Mimari](docs/04-mimari.md) | Katmanlar, veritabanı nesneleri, uygulama paketleri, akışlar |
| [05 Teknik kararlar](docs/05-teknik-kararlar.md) | Alınan kararlar, alternatifler ve gerekçeleri |
| [06 Checklist](docs/06-checklist.md) | Teslime kadar yapılacak işler, sorumlular ve tarihler |
| [07 Test planı](docs/07-test-plani.md) | Kısıt, transaction, yetki ve performans testleri |
| [08 Demo senaryosu](docs/08-demo-senaryosu.md) | Dönem sonu sunumunun akışı |
| [09 Son rapor planı](docs/09-son-rapor-plani.md) | Son raporun bölümleri ve kaynakları |
| [10 Riskler ve açık sorular](docs/10-riskler-ve-acik-sorular.md) | Karar bekleyen konular ve riskler |
| [11 Kodlama rehberi](docs/11-kodlama-rehberi.md) | Yazılacak dosyalar, sıra, sorumlular, ortak kurallar, commit biçimi |
| [12 SQL spesifikasyonu](docs/12-sql-spesifikasyonu.md) | View'lar, fonksiyon imzaları, hata kodları, roller, RLS, indeksler, sorgular |
| [13 Veri üretimi](docs/13-veri-uretimi.md) | Sentetik veri kuralları, satır sayıları, yükleme ve demo verisi |
| [14 Uygulama spesifikasyonu](docs/14-uygulama-spesifikasyonu.md) | JavaFX projesi, sınıflar, ekranlar, hata mesajları |

## Çalışma kuralları

- Her iki üye de projenin bütün aşamalarında görev alır (ders şartı). İşler [checklist](docs/06-checklist.md) üzerinden paylaştırılır.
- Şemada yapılan her değişiklik aynı gün ilgili dokümana (özellikle [02](docs/02-gereksinimler.md) ve [04](docs/04-mimari.md)) işlenir.
- Parolalar ve bağlantı bilgileri hiçbir dosyada açık yazılmaz.
- Üretilen CSV dosyaları (`data-gen/out/`) büyük olduğu için paylaşılmaz; betikten yeniden üretilir.
