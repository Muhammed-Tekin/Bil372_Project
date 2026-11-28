# Mimari

Sistem iki katmanlıdır: JavaFX masaüstü uygulaması doğrudan PostgreSQL'e JDBC ile bağlanır. Arayüz ve akış yönetimi uygulamada; veri, kısıtlar, yetkiler ve para/sahiplik değiştiren iş kuralları veritabanındadır.

## 1. Genel görünüm

```mermaid
flowchart LR
    subgraph Istemci["Katman 1 — JavaFX uygulaması"]
        UI["Ekranlar (FXML + controller)"]
        SVC["Servisler<br/>akış ve transaction sınırı"]
        DAO["Repository'ler<br/>düz JDBC, PreparedStatement"]
        UI --> SVC --> DAO
    end
    subgraph DB["Katman 2 — PostgreSQL 16"]
        T["22 tablo + kısıtlar"]
        V["6 view"]
        F["Saklı fonksiyonlar<br/>create_order, purchase_item,<br/>finalize_order, process_refund"]
        R["Roller + RLS"]
    end
    DAO -- "JDBC (rol bazlı oturum)" --> V
    DAO --> F
    DAO --> T
    GEN["data-gen (Python)"] -- "CSV + COPY" --> T
```

## 2. Veritabanı katmanı

Bütün nesneler `store` şemasındadır. Betikler numara sırasıyla çalıştırılır:

| Betik | İçerik | Bağımlılık |
| --- | --- | --- |
| `01_schema.sql` | 22 tablo, PK/FK/UNIQUE/CHECK/EXCLUDE, ON DELETE/UPDATE kuralları | — |
| `02_roles.sql` | Grup rolleri, giriş rolleri, GRANT/REVOKE, RLS politikaları | 01, 03, 04 (view ve fonksiyon yetkileri için) |
| `03_views.sql` | `app_user_id()` yardımcı fonksiyonu; `v_catalog`, `v_publisher_sales`, `v_player_profile`, `v_player_directory`, `v_refund_eligibility`, `v_achievement_stats` (ve fonksiyonların kullandığı filtresiz `v_refund_eligibility_all`) | 01 |
| `04_functions.sql` | Satın alma, iade, kimlik doğrulama fonksiyonları; değerlendirme trigger'ı | 01, 03 |
| `05_indexes.sql` | 7 performans indeksi | Veri yüklendikten sonra |
| `06_queries.sql` | 7 analitik sorgu | Veri |
| `07_index_benchmark.sql` | İndeksli/indekssiz EXPLAIN ANALYZE | 05, 06 |

Not: `02_roles.sql` view ve fonksiyonlara yetki verdiği için fiilen 03 ve 04'ten sonra çalıştırılmalı. Dosya numarası rapordaki anlatım sırasını izliyor; README'deki kurulum sırası bunu dikkate alır: 01 → 03 → 04 → 02 → veri → 05.

### Tablo grupları

| Grup | Tablolar |
| --- | --- |
| Kullanıcılar | users, players, publishers, admins, friendships |
| Katalog | products, games, game_languages, dlcs, genres, game_genres, discounts, achievements |
| Satın alma ve cüzdan | orders, order_items, library, wallet_transactions, refunds |
| Oynama ve sosyal | play_sessions, player_achievements, reviews, wishlist |

### Roller ve bağlantı

```mermaid
flowchart TB
    L["app_auth (LOGIN)<br/>yalnızca EXECUTE authenticate()"]
    P["app_player (LOGIN)"] --> PR["player_role"]
    B["app_publisher (LOGIN)"] --> BR["publisher_role"]
    A["app_admin (LOGIN)"] --> AR["admin_role"]
```

1. Uygulama açılışta `app_auth` ile bağlanır ve yalnızca `authenticate(username, password)` fonksiyonunu çağırabilir. Fonksiyon `user_id` ve `user_type` döndürür.
2. Uygulama bu bağlantıyı kapatır ve kullanıcının rolüne uygun giriş rolüyle (`app_player`, `app_publisher`, `app_admin`) yeni bağlantı açar.
3. Bağlantı açılır açılmaz `SET app.user_id = '<id>'` çalıştırılır. View'lar, fonksiyonlar ve RLS politikaları kullanıcının kim olduğunu bu değeri okuyan `app_user_id()` fonksiyonuyla öğrenir. Fonksiyon `03_views.sql`'de tanımlıdır ([TK-14](05-teknik-kararlar.md)).

Bu yaklaşımın sınırı [05 Teknik kararlar](05-teknik-kararlar.md) TK-06'da anlatılıyor.

## 3. Uygulama katmanı

Maven projesi, Java 21, JavaFX 21, PostgreSQL JDBC sürücüsü. ORM kullanılmaz.

```text
app/src/main/java/tr/edu/etu/bil372/store/
├── App.java                     JavaFX giriş noktası
├── db/
│   ├── Database.java            db.properties okur, rol bazlı Connection açar
│   └── Tx.java                  setAutoCommit(false) / commit / rollback yardımcısı
├── model/                       Product, Order, LibraryItem ... (salt veri sınıfları)
├── repository/                  Her tablo/view grubu için SQL sorguları
├── service/
│   ├── AuthService.java
│   ├── PurchaseService.java     Sepet → tek transaction
│   ├── RefundService.java
│   └── ReportService.java       Analitik sorgular, EXPLAIN ANALYZE
└── ui/
    ├── player/  publisher/  admin/   Controller sınıfları
    └── common/                       Hata gösterimi, tablo yardımcıları
app/src/main/resources/
├── fxml/                        Ekran tanımları
├── sql/queries/                 Analitik sorguların .sql dosyaları (06_queries.sql ile aynı)
└── db.properties.example
```

Kurallar:
- Bütün SQL `PreparedStatement` ile çalışır; kullanıcı girdisi hiçbir zaman SQL metnine eklenmez.
- Transaction sınırı servis katmanındadır. Repository'ler kendi başına commit yapmaz.
- Uzun süren sorgular (raporlar, EXPLAIN ANALYZE) JavaFX `Task` ile arka planda çalışır; arayüz donmaz.

## 4. Temel akışlar

### Satın alma ve hediye

Sepetteki her ürün ayrı bir fonksiyon çağrısıdır ama hepsi tek transaction içindedir. Üçüncü ürün başarısız olursa ilk ikisi de geri alınır.

```mermaid
sequenceDiagram
    participant U as Oyuncu (UI)
    participant S as PurchaseService
    participant DB as PostgreSQL
    U->>S: Sepeti onayla
    S->>DB: BEGIN (setAutoCommit false)
    S->>DB: create_order() → order_id
    loop Sepetteki her ürün
        S->>DB: purchase_item(order_id, product_id, recipient_id)
        Note over DB: bakiyeyi FOR UPDATE ile kilitle<br/>sahiplik, DLC ve arkadaşlık kontrolü<br/>fiyatı bakiyeden düş<br/>order_items + library yaz
    end
    S->>DB: finalize_order(order_id)
    Note over DB: total_amount yaz,<br/>tek PURCHASE hareketi ekle
    alt Hata yok
        S->>DB: COMMIT
        S-->>U: "Satın alma tamamlandı"
    else Bakiye yetersiz, ürün zaten var, kısıt ihlali
        S->>DB: ROLLBACK
        S-->>U: Anlaşılır hata mesajı
    end
```

### İade

1. Oyuncu "Siparişlerim" ekranından talep oluşturur; `request_refund` ile `refunds` tablosuna `PENDING` kayıt yazılır.
2. Admin "İade talepleri" ekranında talepleri `v_refund_eligibility` ile birlikte görür.
3. Onay tek transaction'dır: `process_refund(refund_id, approve)` uygunluğu tekrar kontrol eder, talebi `APPROVED` yapar, ödeyenin cüzdanına `REFUND` hareketi yazar, ürünü ve ona ait DLC'leri alıcının kütüphanesinden siler, siparişin durumunu günceller. Admin kimliği parametreyle değil `app.user_id` ile alınır. Ayrıntı: [12 SQL spesifikasyonu](12-sql-spesifikasyonu.md).

### İndeks karşılaştırması (performans ekranı)

Karar: S-10, TK-16 (28 Kasım). `app_admin` tabloların sahibi olmadığı için `DROP INDEX` yapamaz; ekran indeksleri planlayıcı ayarlarıyla devre dışı bırakır.

1. Admin bir sorgu seçer: 06'daki 7 analitik sorgudan biri ya da ekranların tekil aramalarından biri (`07_index_benchmark.sql`'deki işlerle aynı).
2. Servis sorguyu `EXPLAIN (ANALYZE, BUFFERS)` ile bir kez ısınma, sonra ölçüm için çalıştırır; planı ve süreyi saklar.
3. Aynı transaction içinde `SET LOCAL enable_indexscan = off`, `SET LOCAL enable_indexonlyscan = off`, `SET LOCAL enable_bitmapscan = off` çalıştırır, sorguyu tekrar ölçer ve `ROLLBACK` yapar. Ayarlar yalnızca o transaction için geçerlidir; DDL ve kilit yoktur.
4. İki plan ve iki süre yan yana gösterilir.

Fark: ekran bütün indeksleri birlikte kapatır (birincil anahtar indeksleri dahil); `07_index_benchmark.sql` ise tek bir indeksi kaldırarak ölçer. İndeks bazında karşılaştırma için raporda betiğin çıktısı kullanılır; ekran demoda canlı gösterim içindir.

## 5. Veri üretimi

```mermaid
flowchart LR
    G["generate.py<br/>(sabit seed)"] --> C["CSV dosyaları<br/>data-gen/out/"]
    C --> L["load.sql<br/>COPY ... FROM"]
    L --> DB[("store şeması")]
    DB --> X["ANALYZE"] --> I["05_indexes.sql"]
```

Üretim sırası yabancı anahtarlara göredir: users → players/publishers/admins → products → games/dlcs → genres → game_genres/game_languages → discounts → achievements → orders → order_items → library → wallet_transactions → refunds → play_sessions → player_achievements → reviews → wishlist → friendships.

Tutarlılık kuralları:
- Oturum yalnızca kütüphanedeki oyun için ve edinme tarihinden sonra üretilir.
- Başarım yalnızca en az bir oturumu olan oyun için üretilir.
- `players.wallet_balance`, o oyuncunun cüzdan hareketlerinin toplamına eşit yazılır.
- İndirim aralıkları aynı ürün için çakışmaz (EXCLUDE kısıtı).
- Sabit `seed` kullanılır; aynı komut her seferinde aynı veriyi üretir.
