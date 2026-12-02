# 7. Sonuç

*Son rapor taslağı (M, 1 Aralık). Bölüm 7 ortaktır; Mustafa kendi kısımlarıyla ilgili (sorgu 5–7, iade fonksiyonları, yayıncı ve admin ekranları) eklemek istediklerini yazmalı.*

## 7.1 Yapılanlar

Ara raporda tasarlanan dijital oyun mağazası PostgreSQL 16 üzerinde uygulandı ve JavaFX ile bir masaüstü istemci yazıldı. Ara rapordaki 22 tablonun hepsi aynı sütunlarla gerçekleştirildi; şemadaki sapma yalnızca ilişki adlarında ve birkaç kısıtın ayrıntısında oldu (bölüm 3). Kurallardaki netleştirmeler bölüm 2.5'te; fonksiyon, view ve yetkilerdeki değişiklikler bölüm 5'te açıklanmıştır.

| | |
| --- | --- |
| Veritabanı | 22 tablo, 8 view, 15 saklı fonksiyon, 1 trigger, 7 performans indeksi, 99 kısıt (PK, FK, UNIQUE, CHECK, EXCLUDE), 41 RLS politikası, 7 rol |
| Veri | ~1,94 milyon satır sentetik veri (en büyük tablo `play_sessions`, 597 bin satır); üretim ~40 sn, yükleme ~56 sn |
| Sorgular | 7 analitik sorgu (JOIN, alt sorgu/CTE, GROUP BY/HAVING, window fonksiyonu) ve indeks karşılaştırması |
| Uygulama | 85 Java sınıfı (~9.000 satır), 23 FXML ekranı; oyuncu, yayıncı ve admin için 21 işlevsel gereksinim (FR-01–FR-21) |
| Kod | SQL ~4.000 satır, Python ~1.100 satır; ortak Git deposunda 295 commit (17 Ekim – 2 Aralık, merge commit'leri hariç) |
| Test | Test planındaki 35 testin hepsi geçti: SQL test betikleri (kısıtlar 6/6, satın alma ve roller 12/12, iade ve oturumlar 12/12, veri yükleme 19/19 ve 13/13) ve arayüz testleri |

Ara raporda verilen sözler tutuldu: çok tablolu her yazma işlemi tek transaction'dır ve hata olursa geri alınır; oyuncu bakiyesini, siparişlerini ve kütüphanesini doğrudan değiştiremez; parolalar bcrypt ile saklanır; veriler tekli INSERT değil `COPY` ile yüklenir; her performans indeksinin etkisi ölçüldü.

## 7.2 Karşılaşılan sorunlar ve çözümleri

**Tasarımda belirsiz kalan kurallar.** Ara rapordaki bazı iş kuralları uygulamaya geçerken yoruma açık çıktı: değerlendirme için gereken oynama süresi, hediye edilen ürünün iadesini kimin isteyeceği ve paranın kime döneceği, ana oyun iade edilince DLC'lerin ne olacağı, hediyenin yalnızca arkadaşlara mı yapılabileceği. Bunları bir açık sorular listesinde topladık, her birine gerekçeli bir karar verdik ve kararları hem koda hem teste yansıttık (ör. ana oyunun iadesinde DLC'ler de otomatik iade edilir; hediyenin iadesini ödeyen ister, para ona döner).

**Güvenlik ile işlevin çatışması.** Satır düzeyi güvenlik (RLS) bazı ekranları imkânsız hale getirdi: oyuncu yalnızca kendi başarımlarını görebildiği için başarımın "nadirlik yüzdesi" hesaplanamıyordu; mağazadan kaldırılmış bir oyunun adı kütüphanede gösterilemiyordu; yayıncı sipariş tablolarını okuyamadığı için indirim etkisi raporlanamıyordu. Çözüm, bu bilgileri kişisel veri içermeyen, toplanmış view'larla (`v_achievement_stats`, `v_library`, `v_publisher_sales`) vermek oldu; tablolara erişim açılmadı.

**Kod incelemesinde bulunan güvenlik açıkları.** PostgreSQL yeni fonksiyonları varsayılan olarak herkese (`PUBLIC`) açar; bu yüzden iç kullanım için yazılmış "cüzdana para iade et" fonksiyonunu herhangi bir giriş rolü çağırabiliyordu. Benzer şekilde oyuncu başkasının değerlendirme metnini değiştirebiliyordu. İkisi de karşılıklı kod incelemesinde fark edildi; şemadaki bütün fonksiyonlardan `PUBLIC` yetkisi kaldırıldı ve değerlendirmelere RLS politikası eklendi. Ayrıca `SECURITY DEFINER` fonksiyonlarının hepsine sabit `search_path` verildi.

**İade kurallarının zamanı ve yetkisi.** İade fonksiyonlarının kod incelemesinde iki sorun çıktı. Birincisi, 14 gün kuralı admin onayladığı anda kontrol ediliyordu; oyuncu talebi zamanında açsa bile admin geç onaylarsa talep reddediliyordu. Kural, talebin açıldığı ana göre değerlendirilecek şekilde değiştirildi; oynama süresi ise onay anında yeniden kontrol edilmeye devam ediyor. İkincisi, onay fonksiyonu uygunluğu oyuncuya göre süzülmüş view'dan okuduğu için, fonksiyonun sahibi süper kullanıcı olmadığında admin hiçbir talebi onaylayamıyordu. Fonksiyonlar için süzmesiz bir iç view (`v_refund_eligibility_all`) ayrıldı; ekranlar süzülmüş olanı kullanmaya devam etti. İki durum da test betiğine eklendi; düzeltmeden önceki kodda testler KALDI veriyordu.

**Kısıt hatalarının kullanıcıya anlatılması.** Yayıncı ve admin ekranlarında bazı kurallar fonksiyon yerine doğrudan kısıtla korunuyor: aynı ürüne çakışan ikinci indirim EXCLUDE kısıtına, aynı adlı ikinci ürün veya başarım ise UNIQUE kısıtına takılıyor. Bu hatalar kendi hata kodumuzla değil PostgreSQL'in genel kodlarıyla (`23P01`, `23505`) geliyor ve ham haliyle kullanıcıya anlamsız. Uygulama bu kodları da Türkçe mesaja çeviriyor; yayıncı hesabı açan `create_publisher` ise aynı kullanıcı adı veya şirket adı için kendi kodunu (`GS016`) veriyor. Böylece form, hangi alanın neden reddedildiğini söyleyebiliyor.

**Analitik sorgularda doğru soru.** Sorgu 5'te önceki aya göre değişim `LAG()` ile hesaplanıyor; oyuncunun hiç oynamadığı ay satır olarak çıkmadığı için "önceki ay" aslında oynadığı bir önceki ay oluyor. Takvim ayıyla karşılaştırma bütün ayları üreten bir tabloyla (`generate_series`) birleştirmeyi gerektirirdi; sorgunun amacına göre oynanan aylar arasındaki değişimin yeterli olduğuna karar verdik ve bunu sorgunun açıklamasına yazdık. Sorgu 6'da "oynanmamış oyun" NOT EXISTS ile oturum tablosunda aranıyor; bu arama oturum tablosunun bileşik indeksine indiği için 137 bin aramaya rağmen sorgu yarım saniyenin altında kalıyor.

**Uygulamada eşzamanlılık.** İlk sürümde arayüz her veritabanı işi için yeni bir iş parçacığı açıyordu. Oturumun tek bağlantısı olduğu için satın alma transaction'ı açıkken başka bir ekranın sorgusu araya girebilirdi. Bütün veritabanı işleri tek bir arka plan iş parçacığında sıraya alındı; uygulama kapanırken de sıradaki işlerin (açık oyun oturumunun kaydı gibi) bitmesi beklendi.

**Veri üretiminde tutarlılık.** Rastgele üretilen veride bakiye negatife düşebilir, hediye arkadaş olmayana gidebilir, oturum oyun alınmadan önceye düşebilirdi; yabancı anahtar ve CHECK kısıtları da böyle bir veriyi yüklemeyi reddeder. Her oyuncunun olayları zaman sırasıyla üretildi, bakiye yetmediğinde öncesine yükleme eklendi ve sonuç iki test betiğiyle (32 kontrol) doğrulandı. Yükleme süresi de bir sorundu: değerlendirme trigger'ı her satır için 600 bin satırlık oturum tablosunu taradığından yükleme sırasında kapatıldı ve kural veri testiyle ayrıca kontrol edildi.

**Performans ekranının yetkisi.** Ekranın indeksi `DROP INDEX` ile kaldırıp ölçmesi planlanmıştı; ancak bunun için tablonun sahibi olmak gerekiyordu ve admin rolüne bu yetkiyi vermek tasarımın amacına aykırıydı. Ekran bunun yerine indeks kullanımını planlayıcı ayarlarıyla (`SET LOCAL enable_indexscan = off` …) yalnızca o transaction için kapatıyor ve sonunda geri alıyor. Rapordaki asıl karşılaştırma ise `DROP INDEX` ile, süper kullanıcı olarak yapıldı.

## 7.3 Öğrendiklerimiz

- **Kuralı veritabanına koymak uygulamayı sadeleştiriyor.** Bakiye, sahiplik ve iade kurallarını kısıt, fonksiyon ve RLS ile veritabanında tutmak, aynı kuralın uygulamada ve veri üretiminde ayrı ayrı yazılmasını gereksiz kıldı. Uygulama yalnızca hata kodunu Türkçe mesaja çeviriyor; kural ihlal edilirse veri yine de bozulmuyor.
- **Transaction tek başına yetmiyor, kilit de gerekiyor.** READ COMMITTED altında iki eşzamanlı satın alma aynı bakiyeyi okuyup ikisi de geçebilirdi. Oyuncu satırını `FOR UPDATE` ile kilitlemek bunu önledi; iki ayrı `psql` oturumuyla denediğimizde ikinci oturumun kilitte beklediğini ve bakiye yetmediği için geri alındığını gördük.
- **İndeks her zaman hızlandırmıyor.** Tablonun küçük bir kısmını seçen aramalarda indeks süreyi yüzlerce kat kısalttı. Tablonun büyük kısmını okuyan analitik sorgularda ise planlayıcı indeksi kullanmadı ya da fark %10'u geçmedi; bir indeksimizin de mevcut bir kısıtın indeksiyle aynı işi yaptığını, yani gereksiz olduğunu gördük. Bir sorgudaki 10 katlık yavaşlığın nedeni ise indeks eksikliği değil, korelasyonlu alt sorgunun yazılış biçimiydi.
- **`EXPLAIN ANALYZE` tahmin ile gerçeği ayırıyor.** Planlayıcının maliyet tahmini en yüksek olan sorgu en yavaşı değildi; süre gerçekte sıralama ve gruplamada harcanıyordu.
- **Yetkileri en baştan dar tutmak.** PostgreSQL'in varsayılanları (fonksiyonların `PUBLIC`'e açık olması, RLS'in tablo sahibine uygulanmaması) dikkat edilmezse açık bırakıyor. Önce her şeyi kapatıp sonra yalnızca gerekeni açmak daha güvenli oldu.
- **Belgelemek ve birbirinin kodunu incelemek.** Kararları ve açık soruları ortak belgelerde tutmak, iki kişinin aynı kuralı farklı yorumlamasını önledi; bulunan güvenlik açıklarının hepsi karşılıklı incelemede çıktı.

## 7.4 Geliştirme önerileri

- **Ölçeklenme:** Oturum ve başarım tabloları en hızlı büyüyen tablolar; gerçek bir sistemde `play_sessions` tarihe göre bölümlenebilir (partitioning) ve eski oturumlar özet tablolara taşınabilir. Profil ve satış raporlarındaki toplamlar için materialized view'lar düzenli aralıklarla yenilenebilir.
- **Gereksiz indeksin kaldırılması:** `ix_discounts_product_period`, EXCLUDE kısıtının GiST indeksiyle aynı işi yapıyor; kaldırılırsa indirim yazma maliyeti azalır.
- **Yalıtım düzeyi:** Satır kilidi yerine SERIALIZABLE yalıtım ve yeniden deneme ile aynı güvence daha genel bir biçimde sağlanabilir; bu durumda uygulamanın serileştirme hatalarında işlemi tekrar etmesi gerekir.
- **Üç katmanlı mimari:** Masaüstü istemcinin veritabanına doğrudan bağlanması, veritabanı rollerinin parolalarının istemcide durması demek. Gerçek bir mağazada arada bir uygulama sunucusu (REST API) ve bağlantı havuzu olmalı; web ve mobil istemciler de aynı sunucuyu kullanabilir.
- **Kapsam dışı bırakılanlar:** Gerçek ödeme altyapısı, e-posta doğrulama ve parola sıfırlama, çoklu para birimi ve vergi, bildirimler bu projenin kapsamı dışında tutuldu; mağazanın gerçek kullanıma açılması için gerekli olurlar.
- **Yetki seviyeleri:** Şemada `admins.permission_level` sütunu var ama bütün adminler aynı yetkide; iade onayı ve kullanıcı yönetimi farklı seviyelere ayrılabilir.
- **Otomatik test:** SQL testleri betik olarak tekrar çalıştırılabiliyor; arayüz testleri elle yapıldı. Uygulama katmanına birim testleri (JUnit) ve test veritabanına karşı çalışan entegrasyon testleri eklenebilir.
