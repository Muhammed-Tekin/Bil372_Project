# Uygulama Spesifikasyonu (JavaFX)

`app/` klasöründeki masaüstü uygulamasının yapısını, sınıflarını ve ekranlarını tanımlar. Mimari özet: [04 Mimari](04-mimari.md) bölüm 3. Veritabanı tarafındaki fonksiyonlar ve hata kodları: [12 SQL spesifikasyonu](12-sql-spesifikasyonu.md).

## Proje kurulumu

| | |
| --- | --- |
| Derleme | Maven, `app/pom.xml` |
| groupId / artifactId | `tr.edu.etu.bil372` / `game-store` |
| Java | 21 (`maven.compiler.release` = 21); JDK 21 veya üstüyle derlenir |
| Bağımlılıklar | `org.openjfx:javafx-controls` ve `javafx-fxml` 21.0.x; `org.postgresql:postgresql` 42.7.x |
| Eklenti | `org.openjfx:javafx-maven-plugin` 0.0.8, `mainClass` = `tr.edu.etu.bil372.store.App` |
| Çalıştırma | `app` klasöründe `./mvnw javafx:run` (Maven Wrapper; Maven kurmak gerekmez) |

Başka kütüphane eklenmez (ORM, bağlantı havuzu vb. yok; [TK-02](05-teknik-kararlar.md)).

### db.properties

`app/src/main/resources/db.properties` (`.gitignore`'da). Depoda yalnızca değerleri boş `db.properties.example` bulunur.

```properties
db.url=jdbc:postgresql://localhost:5432/game_store
auth.user=app_auth
auth.password=
player.user=app_player
player.password=
publisher.user=app_publisher
publisher.password=
admin.user=app_admin
admin.password=
```

## Paketler ve sınıflar

Kök paket: `tr.edu.etu.bil372.store`

### db

| Sınıf | Sorumluluk |
| --- | --- |
| `Database` | `db.properties`'i okur. `Connection openAuth()` ve `Connection openFor(Role role, int userId)` sağlar. `openFor`, bağlantıyı açar ve hemen `SELECT set_config('app.user_id', ?, false)` çalıştırır ([TK-06](05-teknik-kararlar.md)). |
| `Role` | `PLAYER`, `PUBLISHER`, `ADMIN` enum'u; `users.user_type` değerleriyle aynı adlar |
| `Session` | Giriş yapan kullanıcının `userId`, `username`, `role` bilgisi ve tek bir açık `Connection`. Çıkışta bağlantıyı kapatır. |
| `Tx` | Transaction yardımcısı (aşağıda) |
| `DbErrors` | `SQLException`'ı kullanıcıya gösterilecek Türkçe mesaja çevirir |

`Tx` kalıbı; çok tablolu her yazma işlemi bununla yapılır:

```java
public static <T> T inTransaction(Connection c, SqlWork<T> work) throws SQLException {
    boolean old = c.getAutoCommit();
    c.setAutoCommit(false);          // BEGIN
    try {
        T result = work.run(c);
        c.commit();                  // COMMIT
        return result;
    } catch (SQLException | RuntimeException e) {
        c.rollback();                // ROLLBACK
        throw e;
    } finally {
        c.setAutoCommit(old);
    }
}
```

`DbErrors` eşlemesi:

| SQLSTATE | Mesaj |
| --- | --- |
| `GS001` | Bakiyeniz yetersiz. |
| `GS002` | Bu ürün zaten kütüphanenizde (veya alıcının kütüphanesinde). |
| `GS003` | Bu DLC için önce ana oyuna sahip olmalısınız. |
| `GS004` | Bu ürün artık satışta değil. |
| `GS005` | Hediye yalnızca arkadaşlarınıza gönderilebilir. |
| `GS006` | Sepetiniz boş. |
| `GS007` | Bu satın alma iade koşullarını sağlamıyor (2 saat / 14 gün). |
| `GS008` | Bu talep zaten sonuçlandırılmış. |
| `GS009` | Değerlendirme yazmak için oyunu en az 1 saat oynamış olmalısınız. |
| `GS010` | Bu işlem için yetkiniz yok. |
| `GS011` | Kullanıcı adı veya parola hatalı. |
| `GS012` | Yükleme tutarı 0'dan büyük ve en fazla 5.000 TL olmalı. |
| `GS013` | Bu ürün için zaten bekleyen bir iade talebiniz var. |
| `GS014` | Sipariş zaman aşımına uğradı; lütfen sepeti tekrar onaylayın. |
| `GS015` | Oturum zamanı geçersiz; gelecek tarihli veya oyunu edinmeden önceki bir oturum kaydedilemez. |
| `GS016` | Bu kullanıcı adı, e-posta, şirket adı veya vergi numarası zaten kullanılıyor. |
| `GS017` | Yayıncı bilgileri geçersiz; alanları kontrol edin. |
| `GS018` | Mevcut parolanız hatalı. |
| `GS019` | Yeni parola en az 8 karakter olmalı ve mevcut paroladan farklı olmalı. |
| `23P01` (EXCLUDE) | Bu ürünün bu tarihlerle çakışan bir indirimi zaten var. |
| `23505` (UNIQUE) | Bu kayıt zaten var (ör. aynı adla bir ürün, başarım ya da arkadaşlık isteği). |
| Diğer `23xxx` (kısıt ihlali) | Kaydedilemedi: girilen bilgiler kurallara uymuyor. (Ayrıntı log'a yazılır.) |
| `42501` (yetki) | Bu işlem için yetkiniz yok. |
| Diğer | Beklenmeyen bir veritabanı hatası oluştu. (Ayrıntı log'a yazılır.) |

### model

Salt veri sınıfları, Java `record` olarak: `CatalogItem`, `CartLine`, `Genre`, `AchievementStat` (`v_achievement_stats` satırı), `ProductReview`, `LibraryItem`, `OrderSummary`, `WalletTx`, `RefundRow`, `PendingRefund`, `Friend`, `FriendRow` (arkadaş, gelen/gönderilen istek), `FriendLibraryItem`, `WishlistItem`, `Review`, `PlayerProfile`, `AchievementGame`, `PlayerAchievement`, `PublisherProduct`, `ProductDraft` (ürün formu), `DiscountRow`, `PublisherAchievement`, `SalesRow`, `UserRow`, `NewPublisher`, `QueryResult` (sütun adları + satırlar), `AnalyticQuery`, `BenchmarkJob`, `PlanComparison`.

### repository

Her sınıf ilgili view veya tabloya `PreparedStatement` ile erişir ve `model` nesneleri döndürür. Kendi başına commit yapmaz; `Connection` dışarıdan verilir.

`CatalogRepository`, `LibraryRepository`, `OrderRepository`, `WalletRepository`, `RefundRepository`, `SocialRepository` (arkadaşlık, istek listesi, değerlendirme), `PublisherRepository`, `AdminRepository`.

### service

| Sınıf | Temel metotlar | Transaction |
| --- | --- | --- |
| `AuthService` | `Session login(String username, String password)`; `logout()`; `changePassword(old, new, repeat)` (tekrar ve uzunluk burada da denetlenir) | `change_password` tek çağrı |
| `CatalogService` | `search(Filter, page)`, `genres()`, `publisherNames()`, `detail(productId)` (ürün, sahiplik, DLC'ler veya ana oyun, başarımlar, son 20 değerlendirme; oyuncunun istek listesi durumu, kendi değerlendirmesi ve oyundaki süresi) | — (yalnızca okuma) |
| `Cart` | Bellekteki sepet: `addForSelf(item)`, `lines()`, `replace(i, line)` (alıcı değiştirme), `remove(i)`, `clear()`. Oturumdaki kullanıcı değişince kendiliğinden boşalır. Mağaza ve ürün detayı ürünü oyuncunun kendisi için ekler; sepet ekranı ve `PurchaseService` bu listeyi kullanır | — (veritabanına yazmaz) |
| `PurchaseService` | `Receipt checkout(List<CartLine>)` (sipariş no, kalem sayısı, toplam, yeni bakiye); `balance()`, `friends()`, `currentItems(lines)` (sepetteki ürünlerin güncel fiyatı) | `create_order` → her satır için `purchase_item` → `finalize_order`; tek transaction. Bir satır reddedilirse `Tx` ROLLBACK yapar ve `CheckoutException` reddedilen satırı ve nedenini (GS0xx) taşır; ekran "hiçbir ürün satın alınmadı" mesajıyla hangi satır olduğunu gösterir |
| `WalletService` | `balance()`, `deposit(BigDecimal)` (yeni bakiye), `history()`; `parseAmount(text)` kullanıcının yazdığı tutarı okur ("49,90", "1.250") ve 0 < tutar ≤ 5.000 kuralını önceden denetler | `deposit` tek çağrı; bakiye ve `DEPOSIT` hareketi fonksiyonun içinde birlikte yazılır |
| `LibraryService` | `items()` (`v_library`, S-12); `achievementGames()`, `achievements(gameId)` (Başarımlarım: açılanlar önce, nadirlik `v_achievement_stats`'tan) | — (yalnızca okuma) |
| `PlayService` | `running()`, `start(item)`, `stop()` → `record_session`, `stopOnLogout()`. Çalışan oyun bellekte tutulur (ekrandan çıkınca da sürer, aynı anda tek oyun); başlangıç ve bitiş veritabanı sunucusunun saatinden (`clock_timestamp()`) alınır, bilgisayarın saati farklı olsa da `GS015` çıkmaz. Kullanıcı değişince çalışan oyun bırakılır; çıkışta oturum kaydedilir | Tek çağrı |
| `RefundService` | `myOrders()`, `orderItems(orderId)`, `request(itemId, reason)` (gerekçe en fazla 300 karakter, boşsa NULL); `pending()` (admin: bekleyen talepler, onay anındaki uygunlukla); `decide(refundId, approve)` (admin, FR-18) | Talep tek çağrı; `decide` `process_refund`'ı `Tx.inTransaction` içinde çağırır (FR-18) |
| `SocialService` | Arkadaşlar: `friendships()`, `searchPlayers(text)` (en az 2 karakter, en fazla 50 sonuç), `sendRequest`, `accept`, `remove`, `friendLibrary`; istek listesi: `wishlist()`, `inWishlist`, `addToWishlist`, `removeFromWishlist`; değerlendirme: `myReview(gameId)`, `myReviews()`, `saveReview(reviewId?, gameId, recommended, body)` (en fazla 2.000 karakter), `deleteReview`; `profile()` | Tek tablolu işlemler; kurallar RLS'te ve `trg_reviews_rules`'ta (GS009) |
| `PublisherService` | `products()`, `draft(id)`, `save(ProductDraft)` (ekleme ya da düzenleme), `setListed`, `setPrice`; `discounts(id)`, `addDiscount` (başlangıç geçmişte olamaz), `cancelDiscount` (başlamamışı siler, geçerliyi şimdi bitirir, bitmiş değişmez); `achievements(gameId)`, `saveAchievement`; `monthly(months)`, `byProduct(months)` (`v_publisher_sales`) | Ürün ekleme/düzenleme tek transaction: products + games/dlcs + game_genres + game_languages (TK-04). Diğerleri tek ifade |
| `AdminService` | `search(text, type, onlyInactive)` (en fazla 200), `setActive(user, active)` (kendi hesabını pasife alamaz), `createPublisher(NewPublisher)` | `create_publisher()` tek çağrı (users + publishers aynı ifadede, S-13) |
| `ReportService` | `queries()` (7 sorgu, `sql/queries/qN.sql`'den); `QueryResult run(AnalyticQuery)`; `benchmarkJobs()` (6 tekil arama + 7 analitik sorgu; tekil aramaların değerleri veritabanından seçilir); `PlanComparison compare(BenchmarkJob)` | `compare` aşağıda |

`ReportService.compare` adımları ([04 Mimari](04-mimari.md) bölüm 4):

1. Sorguyu `qN.sql` dosyasından (ya da tekil aramalar için `app/src/main/resources/sql/benchmark/` altına eklenecek sabit dosyalardan; `07_index_benchmark.sql`'deki işlerle aynı) oku; `EXPLAIN (ANALYZE, BUFFERS, FORMAT TEXT)` ile bir kez ısınma, sonra ölç.
2. `setAutoCommit(false)`; `SET LOCAL enable_indexscan = off`, `SET LOCAL enable_indexonlyscan = off`, `SET LOCAL enable_bitmapscan = off`; tekrar ölç; `rollback()` (ayarlar geri döner).
3. İki planı ve `Execution Time` değerlerini döndür.

`DROP INDEX` kullanılmaz: `app_admin` tablo sahibi olmadığı için yetkisi yoktur ve tabloyu kilitlerdi (S-10, TK-16). Seçilebilecek sorgular sabit bir listedir; kullanıcı SQL yazamaz.

**Sosyal, yayıncı ve kullanıcı yönetimi ekranları (T, 28 Kasım):** `SocialRepository`'ye arkadaşlık, istek listesi, değerlendirme ve profil sorguları; `LibraryRepository`'ye başarım ve oynama süresi sorguları eklendi. `PublisherRepository` ve `AdminRepository` yazıldı. Ürün detayına "İstek listesine ekle" düğmesi ve oyuncunun kendi değerlendirmesi (yaz, düzenle, sil; 1 saatten az oynadıysa nedeni yazar) eklendi; ürün detayı `ProductController.open(ekran, ürün, geri metni)` ile mağazadan ve istek listesinden açılır. Yayıncı ürünü silemez: "mağazadan kaldırma" `is_listed = false`'tur. Yayıncı başarım silemez ve kaç oyuncunun açtığını göremez (player_achievements kişisel veri). Kullanıcının yazdığı TL tutarları `Amounts.parse` ile okunur (cüzdan ve fiyat aynı kural).

**Ayarlar ve tema (M, 28 Kasım):** `app.css`'teki renkler `.root`'ta değişken (`-app-bg`, `-app-surface`, `-app-muted` vb.), yazı boyutları `em` cinsinden. `dark.css` yalnızca bu değişkenleri ve Modena'nın `-fx-base`, `-fx-background`, `-fx-control-inner-background` renklerini yeniden tanımlar; `large.css` kök yazı boyutunu 13'ten 15 piksele çıkarır. `ui/common/Theme` seçimi `java.util.prefs`'e kaydeder ve `Window.getWindows()` dinleyicisiyle açılan her pencereye (uyarı ve diyaloglar dahil) aynı stil dosyalarını ekler; diyaloglarda yükseklik içeriğe göre ayarlanır, büyük yazıda metin kesilmez. Yeni ekranlar renk yazarken bu değişkenleri kullanmalı (sabit renk yazılırsa koyu temada okunmaz). **Düzeltme (T, 2 Aralık):** ürün detayındaki fiyat bir `Text` düğümü olduğu için koyu temada siyah kalıyordu; `-app-text` değişkeni ve `.price` sınıfına `-fx-fill` eklendi (Label'lar bu özelliği yok sayar). Odakta olmayan tablodaki seçili satırın açık gri zemini koyu temada okunmuyordu; `dark.css` `-fx-selection-bar-non-focused`'ı koyu maviye çeker.

**Admin ekranları (M, 28 Kasım):** `RefundRepository`'ye `pending()` ve `processRefund()` eklendi; bekleyen taleplerin uygunluğu `process_refund`'ın kuralıyla hesaplanır (14 gün talebin açıldığı ana göre, K-04; view'daki `is_eligible` bugüne göre saydığı için kullanılmaz). `ReportRepository`: `query()` (sonuç sütunları dinamik), `explain()` ve `explainWithoutIndexes()` (`SET LOCAL enable_indexscan / indexonlyscan / bitmapscan = off`, ısınma + ölçüm, sonra ROLLBACK), `sampleValues()`. `compare` her iki durumda bir ısınma, bir ölçüm yapar; analitik sorgularda 30 sn'yi bulabilir. Ekranlar: `ui/admin/RefundsController`, `ReportsController`, `PerformanceController`.

**Cüzdan, kütüphane, siparişlerim (T, 28 Kasım):** `WalletRepository`'ye `deposit()` ve `history()` eklendi; `LibraryRepository` (`v_library`, `serverNow()`, `record_session`) ve `RefundRepository` (oyuncunun siparişleri, sipariş kalemleri `v_refund_eligibility`'den, `request_refund`) yazıldı. Admin iade ekranı (FR-18) bekleyen talepleri ve `process_refund`'ı `RefundRepository`'ye eklemeli. `MainMenuController.onLogout` çıkıştan önce `PlayService.stopOnLogout()` çağırır.

**Sepet (M, 28 Kasım):** `OrderRepository` (create_order, purchase_item, finalize_order), `WalletRepository.balance()` ve `SocialRepository.acceptedFriends()` yazıldı. Cüzdan ekranı (FR-05) ve arkadaşlar ekranı (FR-09) yeni sınıf açmadan bu iki sınıfa ekleme yapmalı. Ana menüdeki çıkış da `Background` üzerinden yapılır; bekleyen sorgu bitmeden bağlantı kapanmaz (K-10).

### ui

Her ekran bir FXML dosyası ve bir controller. Uzun işlemler (raporlar, karşılaştırma, satın alma) `javafx.concurrent.Task` ile arka planda çalışır; bu sırada düğmeler devre dışı kalır. Hata `DbErrors` mesajıyla bir `Alert` içinde gösterilir.

Ortak yardımcılar (`ui/common`): `Background.run(ad, iş, başarıda, sonunda)` işi `Task` ile arka planda çalıştırır ve hatayı `Alerts.error` ile gösterir. Bütün işler tek bir arka plan thread'inde sırayla çalışır, çünkü oturumun tek bağlantısı var ve transaction durumu bağlantıya ait (K-10). Bu yüzden oturum bağlantısını kullanan her iş, satın alma gibi `Tx.inTransaction` çağıranlar dahil, `Background.run` ile çalıştırılmalı, kendi thread'ini açmamalı; `Formats` para (`1.234,50 TL`), tarih (`dd.MM.yyyy`), oran, oynama süresi (`5 sa 5 dk`) ve sayaç (`0:05:12`) biçimlerini verir. `Cells` tablo sütunları için kısa yollar verir: para ve sayı sütunları değeri kendi türünde tutar (başlığa tıklanınca sayısal sıralanır), ekranda Türkçe biçimde gösterir; satır düğmeleri ve özet kartları. Oyuncu ekranlarının controller'ları `ui/player`, yayıncınınkiler `ui/publisher`, admininkiler `ui/admin` paketindedir.

Mağaza ve ürün detayı: Ürün detayı ayrı bir menü öğesi değildir; mağazada ürüne çift tıklanınca (veya "Ürün detayı" düğmesiyle) ana menünün orta alanında açılır, "Mağazaya dön" aynı mağaza ekranını filtreleri ve sayfasıyla geri koyar. Başlık araması Türkçe harflerde büyük/küçük harf duyarsızdır: iki taraf `translate(lower(...), 'ıİ', 'ii')` ile karşılaştırılır ("KRALLIK" "Krallık"ı bulur); `%` ve `_` düz karakter olarak aranır. DLC detayında başarım ve değerlendirmeler ana oyununkilerdir; oyuncu ana oyuna sahip değilse uyarı gösterilir.

Cüzdan: bakiye, tutar kutusu ve hızlı tutar düğmeleri (50, 100, 250, 500 TL), hareketler yeniden eskiye (gelen para yeşil, harcama kırmızı, satın alma ve iadede sipariş no). Kütüphane: bütün liste bir kez yüklenir, arama (Türkçe harf duyarsız) ve tür filtresi bellekte uygulanır; mağazadan kaldırılmış ürünler "(mağazada yok)" etiketiyle görünür. Oyunlarda "Oyna", çalışırken üstte sayaç ve "Bitir"; DLC başlatılmaz. Oyun bu arada iade edilmişse (23503) "oyun artık kütüphanenizde değil" mesajı gösterilir. Siparişlerim: üstte siparişler (kalem ve hediye sayısı, durum), altta seçilen siparişin kalemleri; "İade durumu" sütunu talebin durumunu ya da neden istenemediğini yazar (kütüphanede değil, 2 saatten fazla oynandı, 14 gün geçti). "İade iste" yalnızca `is_eligible` ve talep açılmamış kalemlerde görünür; onay penceresi tutarı, isteğe bağlı gerekçeyi ve hediyede ürünün kimin kütüphanesinden çıkacağını gösterir.

## Ekranlar

Öncelik sütunu [checklist](06-checklist.md) sırasına göredir: 1 = demo için zorunlu.

| Ekran | FXML | Veri kaynağı / çağrı | FR | Öncelik |
| --- | --- | --- | --- | --- |
| Giriş | `login.fxml` | `authenticate` | FR-01 | 1 |
| Oyuncu ana menü | `player/main.fxml` | — | FR-01 | 1 |
| Mağaza | `player/store.fxml` | `v_catalog`; filtreler: başlık (`ILIKE`), tür, fiyat aralığı, yayıncı, yalnızca indirimdekiler; sayfa başına 50 satır | FR-02 | 1 |
| Ürün detayı | `player/product.fxml` | `v_catalog`, achievements, reviews; DLC listesi | FR-03 | 1 |
| Sepet | `player/cart.fxml` | Sepet bellekte tutulur; her satırda alıcı seçimi (kendim / arkadaş) | FR-04 | 1 |
| Cüzdan | `player/wallet.fxml` | `deposit`, wallet_transactions | FR-05 | 1 |
| Kütüphane | `player/library.fxml` | `v_library` (S-12) + oynama süresi; Oyna/Bitir → `record_session` | FR-06 | 1 |
| Siparişlerim | `player/orders.fxml` | orders, `v_refund_eligibility`; "İade iste" yalnızca `is_eligible` satırlarda aktif | FR-08 | 1 |
| Başarımlarım | `player/achievements.fxml` | `v_library` (oyunlar), achievements, player_achievements (kendi) + `v_achievement_stats` (nadirlik yüzdesi, S-11) | FR-07 | 3 |
| Arkadaşlar | `player/friends.fxml` | `v_player_directory`, friendships, `friend_library` | FR-09 | 3 |
| İstek listesi | `player/wishlist.fxml` | wishlist + `v_catalog` (güncel fiyat, indirim); "Yalnızca indirimdekiler" | FR-10 | 3 |
| Profil | `player/profile.fxml` | `v_player_profile`, reviews (kendi değerlendirmeleri: düzenle, sil) | FR-11, FR-12 | 3 |
| Yayıncı ana menü | `publisher/main.fxml` | — | FR-01 | 2 |
| Ürünlerim | `publisher/products.fxml` | products, games/dlcs, game_genres, game_languages (RLS); ekleme/düzenleme tek transaction | FR-13 | 2 |
| Fiyat ve indirim | `publisher/pricing.fxml` | products.base_price, discounts (EXCLUDE: çakışan indirim 23P01) | FR-14 | 2 |
| Başarımlar | `publisher/achievements.fxml` | achievements | FR-15 | 3 |
| Satış raporları | `publisher/sales.fxml` | `v_publisher_sales` (indirim sütunları S-14); dönem seçimi, aylık ve ürün tabloları | FR-16 | 2 |
| Admin ana menü | `admin/main.fxml` | — | FR-01 | 1 |
| Kullanıcı yönetimi | `admin/users.fxml` | users, publishers; `create_publisher()` (S-13) | FR-17 | 3 |
| İade talepleri | `admin/refunds.fxml` | refunds + `v_refund_eligibility`; Onayla/Reddet | FR-18 | 1 |
| Analitik raporlar | `admin/reports.fxml` | 7 sorgudan biri seçilir; sonuç dinamik `TableView` | FR-19 | 1 |
| Performans | `admin/performance.fxml` | Sorgu + indeks seçimi; iki plan yan yana, süreler | FR-20 | 1 |
| Ayarlar (üç rol) | `common/settings.fxml` | Tema ve yazı boyutu: `Theme` (java.util.prefs, veritabanına gitmez); parola: `change_password` | FR-21 | 3 |

## Kurallar

- SQL metni yalnızca `repository` ve `ReportService`'te bulunur; controller'lar SQL bilmez.
- Kullanıcı girdisi SQL metnine eklenmez; her zaman `PreparedStatement` parametresi (T-24).
- Kullanıcıya göre filtrelenen view'lar (`v_refund_eligibility`, `v_player_profile`, `v_publisher_sales`, `v_library`) sorgulanırken kullanıcı koşulu sorguya **açıkça** yazılır, ör. `SELECT … FROM v_refund_eligibility WHERE buyer_id = app_user_id()`. View'ın içindeki rol filtresi indeks kullanımını engeller: Siparişlerim sorgusu koşulsuz 456 ms, koşulla 0,07 ms (28 Kasım, tam veri). Admin ekranları için de mümkünse daraltıcı koşul (ör. `refund_status = 'PENDING'`) eklenir.
- Para değerleri `BigDecimal`; ekranda `"#,##0.00 TL"` biçiminde.
- Zamanlar `LocalDateTime`; JDBC'de `getObject(i, LocalDateTime.class)`.
- Uygulama kapanırken `Session` bağlantısını kapatır.
- Log: `java.util.logging`, `app.log` dosyasına; parolalar log'a yazılmaz.

## Kabul

Ekran testleri: [07 Test planı](07-test-plani.md) T-21–T-24. Demo akışındaki her adım ([08](08-demo-senaryosu.md)) arayüzden yapılabiliyorsa uygulama teslime hazırdır.
