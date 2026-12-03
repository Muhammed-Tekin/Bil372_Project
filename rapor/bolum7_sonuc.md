# 7. Sonuç

*Son rapor taslağı (M, 1 Aralık). Bölüm 7 ortaktır; Mustafa kendi kısımlarıyla ilgili (sorgu 5–7, iade fonksiyonları, yayıncı ve admin ekranları) eklemek istediklerini yazmalı.*

## 7.1 Yapılanlar

Ara raporda tasarlanan dijital oyun mağazası PostgreSQL 16 üzerinde uygulandı ve JavaFX ile bir masaüstü istemci yazıldı. Ara rapordaki 22 tablonun hepsi aynı sütunlarla gerçekleştirildi; şemadaki sapma yalnızca ilişki adlarında ve birkaç kısıtın ayrıntısında oldu (bölüm 3). Kurallardaki netleştirmeler bölüm 2.1'de; fonksiyon, view ve yetkilerdeki değişiklikler bölüm 5'te açıklanmıştır.

| | |
| --- | --- |
| Veritabanı | 22 tablo, 8 view, 15 saklı fonksiyon, 1 trigger, 7 performans indeksi, 99 kısıt (PK, FK, UNIQUE, CHECK, EXCLUDE), 41 RLS politikası, 7 rol |
| Veri | ~1,94 milyon satır sentetik veri (en büyük tablo `play_sessions`, 597 bin satır); üretim ~40 sn, yükleme ~56 sn |
| Sorgular | 7 analitik sorgu (JOIN, alt sorgu/CTE, GROUP BY/HAVING, window fonksiyonu) ve indeks karşılaştırması |
| Uygulama | 85 Java sınıfı (~9.000 satır), 23 FXML ekranı; oyuncu, yayıncı ve admin için 21 işlevsel gereksinim (FR-01–FR-21) |
| Kod | SQL ~4.000 satır, Python ~1.100 satır; ortak Git deposunda (https://github.com/Muhammed-Tekin/Bil372_Project) 343 commit (17 Ekim – 3 Aralık, merge commit'leri hariç) |
| Test | Test planındaki 35 testin hepsi geçti: SQL test betikleri (kısıtlar 6/6, satın alma ve roller 12/12, iade ve oturumlar 12/12, veri yükleme 19/19 ve 13/13) ve arayüz testleri |

Ara raporda verilen sözler tutuldu: çok tablolu her yazma işlemi tek transaction'dır ve hata olursa geri alınır; oyuncu bakiyesini, siparişlerini ve kütüphanesini doğrudan değiştiremez; parolalar bcrypt ile saklanır; veriler tekli INSERT değil `COPY` ile yüklenir; her performans indeksinin etkisi ölçüldü.

## 7.2 Karşılaşılan sorunlar ve çözümleri

- **Tasarımda belirsiz kalan kurallar.** Değerlendirme için gereken oynama süresi, hediyenin iadesini kimin isteyeceği, ana oyun iade edilince DLC'lerin ne olacağı gibi noktalar ara raporda yoruma açıktı. Bunları bir açık sorular listesinde topladık, her birine gerekçeli bir karar verip koda ve teste yansıttık (bölüm 2.1).
- **Güvenlik ile işlevin çatışması.** RLS bazı ekranları imkânsız hale getirdi: başarımın nadirlik yüzdesi, mağazadan kaldırılmış oyunun adı ve yayıncının indirim etkisi raporu, oyuncunun veya yayıncının okuyamadığı satırlara dayanıyordu. Tablolara erişim açmak yerine bu bilgiler kişisel veri içermeyen, toplanmış view'larla verildi (`v_achievement_stats`, `v_library`, `v_publisher_sales`).
- **Kod incelemesinde bulunanlar.** PostgreSQL fonksiyonları varsayılan olarak herkese açtığı için iç kullanımdaki "cüzdana iade" fonksiyonunu her giriş rolü çağırabiliyordu; oyuncu başkasının değerlendirmesini değiştirebiliyordu; iade onayı 14 günü talep anına değil onay anına göre sayıyor ve süzülmüş view yüzünden admin hiçbir talebi onaylayamıyordu. Hepsi karşılıklı incelemede bulundu ve düzeltildi: `PUBLIC` yetkileri kaldırıldı, değerlendirmelere RLS eklendi, kural talep anına bağlandı, fonksiyonlara süzmesiz bir iç view ayrıldı; her biri için test yazıldı. Kısıtların PostgreSQL'e özgü hata kodları (`23P01`, `23505`) da uygulamada Türkçe mesaja çevrildi.
- **Uygulamada eşzamanlılık.** Arayüz her veritabanı işi için yeni bir iş parçacığı açtığından, satın alma transaction'ı açıkken başka bir ekranın sorgusu aynı bağlantıya girebiliyordu. Bütün veritabanı işleri tek bir arka plan iş parçacığında sıraya alındı.
- **Veri üretiminde tutarlılık.** Rastgele veride bakiye negatife düşebilir, oturum oyun alınmadan önceye düşebilirdi; kısıtlar böyle bir veriyi yüklemeyi zaten reddeder. Her oyuncunun olayları zaman sırasıyla üretildi, bakiye yetmediğinde öncesine yükleme eklendi ve sonuç 32 kontrolle doğrulandı. Değerlendirme trigger'ı yüklemeyi çok yavaşlattığı için yükleme sırasında kapatıldı, kural veri testiyle ayrıca kontrol edildi.
- **Performans ekranının yetkisi.** Ekranın `DROP INDEX` ile ölçmesi tablo sahipliği gerektiriyordu; admin rolüne bu yetkiyi vermek yerine indeks kullanımı yalnızca o transaction için planlayıcı ayarlarıyla kapatılıp sonunda geri alınıyor. Rapordaki asıl karşılaştırma `DROP INDEX` ile, süper kullanıcı olarak yapıldı.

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
