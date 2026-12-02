# 6. Uygulama Programı Tanıtımı ve Örnek Kullanım

*Son rapor taslağı (T, 2 Aralık; M, 2 Aralık: rapor kısaltılırken 7 görüntü çıkarıldı, açıklamaları kalan şekillere taşındı). Ekran görüntüleri 2 Aralık'ta `game_store` (tam veri + `demo.sql`) üzerinde, demo hesaplarıyla alındı: `rapor/ekran/`. Görüntülerdeki sayılar o anki veridir.*

Uygulama, JavaFX ile yazılmış bir masaüstü programıdır ve PostgreSQL'e JDBC ile doğrudan bağlanır (bölüm 5.1). Tek bir giriş ekranı vardır; kullanıcının rolü veritabanındaki kaydından anlaşılır ve uygulama o role ait menüyü açar. Her rolün sol menüsü kendi ekranlarını içerir; bütün rollerde sol altta Ayarlar bulunur. Üst çubukta oturumdaki kullanıcı ve rolü ile Çıkış düğmesi yer alır. Görüntüler koyu temada alınmıştır; açık tema Şekil 6.18'de görülebilir.

| Rol | Ekranlar |
| --- | --- |
| Oyuncu | Mağaza (ürün detayıyla), Sepet, Kütüphane, Cüzdan, Siparişlerim, Başarımlarım, Arkadaşlar, İstek listesi, Profil, Ayarlar |
| Yayıncı | Ürünlerim, Fiyat ve indirim, Başarımlar, Satış raporları, Ayarlar |
| Admin | İade talepleri, Analitik raporlar, Performans, Kullanıcı yönetimi, Ayarlar |

Bir işlem veritabanındaki bir kurala takılırsa (ör. yetersiz bakiye, çakışan indirim), uygulama hata kodunu yakalar ve ekranın altında Türkçe bir mesaj gösterir; başarılı işlemler yeşil bir mesajla onaylanır.

## 6.1 Giriş

![Şekil 6.1 Giriş ekranı](ekran/01_giris.jpg)

*Şekil 6.1 Giriş ekranı.* Kullanıcı adı ve parola `authenticate()` fonksiyonuyla doğrulanır (parola veritabanında bcrypt ile saklanır). Doğrulama başarılıysa uygulama, kullanıcının rolüne karşılık gelen giriş rolüyle yeni bir bağlantı açar; yanlış parolada anlaşılır bir hata mesajı çıkar.

## 6.2 Oyuncu ekranları

Oyuncu `demo_player` hesabıyla giriş yapınca mağaza açılır. Sol menüde mağaza, sepet, kütüphane, cüzdan, siparişler, başarımlar, arkadaşlar, istek listesi ve profil ekranları vardır. Oyuncu bütün bu ekranlarda yalnızca kendi verisini görür; para ve sahiplik değiştiren işlemler doğrudan tablolara değil, veritabanı fonksiyonlarına yapılır.

![Şekil 6.2 Mağaza](ekran/02_magaza.jpg)

*Şekil 6.2 Mağaza (FR-02).* Mağazadaki 3.891 ürün sayfalı olarak listelenir. Ad, tür, fiyat aralığı ve yayıncıya göre aranabilir; "Yalnızca indirimdekiler" o an indirimde olan ürünleri gösterir. Fiyat, indirim ve olumlu değerlendirme oranı `v_catalog` view'ından gelir. Bir satıra çift tıklamak ürün detayını açar.

![Şekil 6.3 Ürün detayı](ekran/03_urun_detay.jpg)

*Şekil 6.3 Ürün detayı (FR-03, FR-11).* Oyunun yayıncısı, çıkış tarihi, yaş sınırı, türleri, fiyatı, DLC'leri ve başarımları. Oyuncu ürüne zaten sahipse "Sepete ekle" yerine "Kütüphanenizde" görünür. "Açan oyuncular" sütunu, oyuna sahip olanların yüzde kaçının başarımı açtığını gösterir (`v_achievement_stats`); oyuncu diğer oyuncuların başarım kayıtlarını göremediği için bu oran kişisel veri içermeyen bir view'dan okunur. İndirimdeki üründe taban fiyat üstü çizili, indirimli fiyat ve bitiş zamanı yeşil etiketle gösterilir. Sayfanın altında değerlendirmeler yer alır: oyuncu sahip olduğu ve en az 1 saat oynadığı oyuna değerlendirme yazabilir, düzenleyebilir ve silebilir; kural `reviews` tablosundaki trigger ile veritabanında zorlanır (BR-04b).

![Şekil 6.4 Kütüphane](ekran/09_kutuphane_oynaniyor.jpg)

*Şekil 6.4 Kütüphane (FR-06).* Oyuncunun sahip olduğu oyunlar ve DLC'ler; nasıl edinildiği (satın alma, hediye, ücretsiz), edinme tarihi, toplam oynama süresi ve son oynama zamanı (`v_library`). "Oyna" düğmesi bir oturum başlatır, üstte süre sayılır; "Bitir"e basılınca oturum `record_session()` ile başlangıç ve bitiş zamanıyla kaydedilir. Mağazadan kaldırılmış ürünler de kütüphanede adıyla görünür.

![Şekil 6.5 Cüzdan](ekran/10_cuzdan.jpg)

*Şekil 6.5 Cüzdan (FR-05).* Bakiye ve bütün cüzdan hareketleri (yükleme, satın alma, iade) ilgili sipariş numarasıyla. Bakiye yükleme `deposit()` fonksiyonuyla yapılır (tek seferde en fazla 5.000 TL); oyuncu bakiyesini doğrudan değiştiremez.

![Şekil 6.6 Siparişlerim](ekran/11_siparisler.jpg)

*Şekil 6.6 Siparişlerim (FR-08).* Üstte oyuncunun siparişleri, altta seçili siparişin kalemleri: ödenen tutar, alıcının oynama süresi ve iade durumu (`v_refund_eligibility`). İade koşullarını sağlayan kalemde "İade iste" düğmesi çıkar; talep açılmış kalemin durumu "Talep bekliyor" olur ve aynı kalem için ikinci talep açılamaz (BR-09).

![Şekil 6.7 Başarımlarım](ekran/14_basarimlarim.jpg)

*Şekil 6.7 Başarımlarım (FR-07).* Solda oyuncunun oyunları ve her oyunda açtığı başarım sayısı ve puanı; sağda seçili oyunun başarımları, açılma tarihleri ve nadirlik yüzdeleri. Açılmamış başarımlar soluk gösterilir.

![Şekil 6.8 Arkadaşlar](ekran/15_arkadaslar.jpg)

*Şekil 6.8 Arkadaşlar (FR-09).* Oyuncu kullanıcı adıyla arama yapıp arkadaşlık isteği gönderebilir, gelen istekleri kabul edebilir ve bir arkadaşının kütüphanesini görebilir. Arkadaşın kütüphanesi doğrudan tablodan değil, yalnızca kabul edilmiş arkadaşlar için çalışan `friend_library()` fonksiyonundan okunur.

![Şekil 6.9 İstek listesi](ekran/16_istek_listesi.jpg)

*Şekil 6.9 İstek listesi (FR-10).* Listedeki ürünlerin güncel fiyatı ve indirimi; "Yalnızca indirimdekiler" indirime girenleri ayırır. Ürün buradan doğrudan sepete eklenebilir.

![Şekil 6.10 Profil](ekran/17_profil.jpg)

*Şekil 6.10 Profil (FR-12).* Oyuncunun ülkesi, yaşı, seviyesi, oyun sayısı, toplam oynama süresi, başarım sayısı ve puanı, arkadaş ve değerlendirme sayısı ve bakiyesi; hepsi `v_player_profile` view'ında hesaplanan türetilmiş değerlerdir. Altta oyuncunun değerlendirmeleri düzenlenip silinebilir.

## 6.3 Yayıncı ekranları

Yayıncı `demo_publisher` hesabıyla giriş yapınca ürünlerinin listesi açılır. Yayıncının bütün ekranları satır düzeyi güvenlikle (RLS) kendi ürünlerine sınırlıdır: başka bir yayıncının ürününü, oyuncuların siparişlerini veya cüzdanlarını göremez.

![Şekil 6.11 Ürünlerim](ekran/20_yayinci_urunler.jpg)

*Şekil 6.11 Ürünlerim (FR-13).* Yayıncı yalnızca kendi ürünlerini görür (Row Level Security). Yeni oyun veya DLC eklenebilir, mevcut ürünün bilgileri, türleri ve dilleri düzenlenebilir; bu bilgiler birkaç tabloya (`products`, `games`/`dlcs`, `game_genres`, `game_languages`) tek transaction'da yazılır. Satışı yapılmış ürün silinmez; "Mağazada satışta" işareti kaldırılarak mağazadan çekilir ve satın alanların kütüphanesinde kalır.

![Şekil 6.12 Fiyat ve indirim](ekran/21_yayinci_fiyat.jpg)

*Şekil 6.12 Fiyat ve indirim (FR-14).* Taban fiyat değiştirilebilir ve süreli indirim tanımlanabilir; geçerli bir indirim "Şimdi bitir" ile sonlandırılabilir. Görüntüde, %30'luk geçerli indirimle tarihleri çakışan yeni bir %20 indirim eklenmeye çalışılmıştır: veritabanındaki EXCLUDE kısıtı bunu reddeder ve uygulama "Bu ürünün bu tarihlerle çakışan bir indirimi zaten var." mesajını gösterir (BR-07). Fiyat değişikliği geçmiş satışları etkilemez; her satışta ödenen fiyat ayrıca saklanır. Başarımlar ekranı (FR-15) aynı düzendedir: seçilen oyuna başarım eklenir, adı, açıklaması ve puanı (5–100) düzenlenir; oyuncuların açtığı başarımlar bunlara bağlı olduğu için başarım silinmez.

![Şekil 6.13 Satış raporları](ekran/23_yayinci_satis.jpg)

*Şekil 6.13 Satış raporları (FR-16).* Seçilen dönemde satılan adet, brüt gelir, iadeler, net gelir, iade oranı ve indirimli satışların payı; altta ürün bazında ve aylık tablolar. Veriler `v_publisher_sales` view'ından gelir; yayıncı sipariş tablolarını okuyamaz, yalnızca kendi ürünlerinin toplanmış satışlarını görür.

## 6.4 Admin ekranları

Admin `demo_admin` hesabıyla giriş yapınca bekleyen iade talepleri açılır. Admin bütün tabloları ve view'ları okuyabilir, ama veriyi yalnızca belirli yollarla değiştirebilir: iadeyi `process_refund()`, yayıncı hesabını `create_publisher()` ile açar ve kullanıcıların yalnızca `is_active` alanını değiştirebilir.

![Şekil 6.14 İade talepleri](ekran/24_admin_iade_talepleri.jpg)

*Şekil 6.14 İade talepleri (FR-18).* Bekleyen bütün talepler; ödeyen, alıcı, tutar, alıcının oynama süresi, satın almadan sonra kaçıncı günde istendiği ve uygunluk durumu. Seçilen talebin ayrıntısında oyuncunun yazdığı gerekçe görünür; talep onaylanabilir veya reddedilebilir.

![Şekil 6.15 Analitik raporlar](ekran/27_analitik_sorgu7.jpg)

*Şekil 6.15 Analitik raporlar (FR-19).* Bölüm 5.8'deki 7 sorgudan biri seçilip çalıştırılır; sorgunun SQL metni açılır bir bölümde görülebilir, altta sonuç tablosu, satır sayısı ve süre gösterilir. Görüntüde sorgu 7 (ülke ortalamasının üstünde harcayan oyuncular ve en çok oynadıkları tür, `ROW_NUMBER()`) çalıştırılmıştır.

![Şekil 6.16 Performans](ekran/28_performans.jpg)

*Şekil 6.16 Performans (FR-20).* Seçilen iş önce indekslerle, sonra aynı transaction içinde indeks taramaları planlayıcıda kapatılarak (`SET LOCAL enable_indexscan = off` vb.) çalıştırılır ve sonunda `ROLLBACK` yapılır; iki süre ve iki `EXPLAIN ANALYZE` planı yan yana gösterilir. Görüntüde "oyuncunun son 20 siparişi" işi `ix_orders_buyer_date` ile Index Scan kullanarak 0,017 ms, indekssiz Seq Scan ile 2,365 ms sürmüştür (139 kat).

![Şekil 6.17 Kullanıcı yönetimi](ekran/29_admin_kullanicilar.jpg)

*Şekil 6.17 Kullanıcı yönetimi (FR-17).* Kullanıcılar ad, e-posta veya şirkete ve türe göre aranır; bir hesap pasife alınabilir ve tekrar etkinleştirilebilir. Pasif hesap giriş yapamaz ama siparişleri, kütüphanesi ve ürünleri silinmez. "Yeni yayıncı" penceresi şirket ve giriş bilgileriyle yeni bir yayıncı hesabı açar; kullanıcı ve yayıncı kaydı `create_publisher()` fonksiyonuyla birlikte oluşturulur, form hataları alan sırasıyla denetler, aynı kullanıcı adı veya şirket adı veritabanında reddedilir.

## 6.5 Ayarlar (bütün roller)

![Şekil 6.18 Ayarlar, açık tema](ekran/19_ayarlar_acik.jpg)

*Şekil 6.18 Ayarlar (FR-21).* Ekran üç rolde de aynıdır ve sol menünün altından açılır. Açık veya koyu tema ve normal ya da büyük yazı boyutu seçilir; seçim anında bütün ekranlara uygulanır ve yalnızca bu bilgisayarda saklanır. Kullanıcı mevcut parolasını girerek parolasını değiştirebilir (`change_password()`); parola değişikliği veritabanında yapılır.

## 6.6 Örnek kullanım 1: sepetle satın alma

Bu akış, satın almanın tek bir transaction olduğunu ve bir satır reddedilince bütün sepetin geri alındığını gösterir (bölüm 5.9; FR-04, BR-02). Başlangıçta `demo_player`'ın bakiyesi 300 TL'dir.

1. **Sepete ürün ekleme.** Oyuncu mağazadan indirimdeki "Sessiz Orman"ı (175 TL) ve sahip olduğu "Yıldız Avcıları"nın DLC'si "Kayıp Gezegen"i (100 TL) sepete ekler. Bakiyesini aşacak şekilde üçüncü bir oyun da ekler ("Ancient Ada", 299,99 TL; toplam 574,99 TL). Her satırın "Alıcı" sütunundan oyuncunun kendisi ya da kabul edilmiş bir arkadaşı seçilebilir; arkadaş seçilirse ürün onun kütüphanesine eklenir, ödemeyi oyuncu yapar (BR-16).
2. **Reddedilen satın alma.** "Satın al"a basıldığında uygulama transaction'ı açar, `create_order()` ile siparişi oluşturur ve her satır için `purchase_item()` çağırır. İlk iki satır geçer; üçüncüde bakiye yetmez ve fonksiyon `GS001` hatası verir. Uygulama `ROLLBACK` yapar: sipariş, ilk iki satırın kalemleri, kütüphane kayıtları ve bakiye düşüşü geri alınır. Ekranda hangi satırın neden reddedildiği ve "Sepetteki hiçbir ürün satın alınmadı, bakiyeniz değişmedi" mesajı görünür; bakiye hâlâ 300 TL'dir (Şekil 6.19).
3. **Başarılı satın alma.** Sorunlu satır çıkarılıp tekrar "Satın al"a basılır. Bu kez iki `purchase_item()` çağrısı da geçer, `finalize_order()` toplamı yazar ve tek bir harcama hareketi ekler, uygulama `COMMIT` yapar. Mesaj: "Satın alma tamamlandı: 2 ürün, toplam 275,00 TL … Yeni bakiye: 25,00 TL" (Şekil 6.20).
4. **Sonuç.** İki ürün kütüphanede "Satın alma" kaynağıyla görünür (Şekil 6.4), cüzdanda −275,00 TL'lik tek bir hareket ve sipariş numarası yer alır (Şekil 6.5). İstek listesindeki "Sessiz Orman" da listeden çıkar (BR-19).

![Şekil 6.19 Bakiye yetmeyen sepet: bütün sepet geri alındı](ekran/06_sepet_hata.jpg)

![Şekil 6.20 Başarılı satın alma](ekran/08_sepet_basarili.jpg)

## 6.7 Örnek kullanım 2: iade talebi ve onayı

Bu akış, iade kurallarının (14 gün, 2 saatten az oynama) iki yerde kontrol edildiğini ve onayın bakiye, kütüphane ve sipariş durumunu tek transaction'da değiştirdiğini gösterir (FR-08, FR-18; BR-05, BR-14).

1. **Talep.** Oyuncu Siparişlerim'de az önce aldığı "Sessiz Orman" kalemini seçer; kalem "İade edilebilir" durumdadır (Şekil 6.6). "İade iste"ye basınca açılan pencerede tutar ve sonucu görür, isteğe bağlı bir gerekçe yazar (Şekil 6.21). Talep `request_refund()` ile açılır; fonksiyon ödeyenin kendisi olduğunu, 14 günün geçmediğini ve alıcının 2 saatten az oynadığını kontrol eder. Kalemin durumu "Talep bekliyor" olur.
2. **Admin onayı.** Admin İade talepleri ekranında oyuncuyu arar, talebi seçer ve uygunluk bilgisini ve gerekçeyi görür (Şekil 6.14). "Onayla"ya bastığında onay penceresi tutarın kime döneceğini ve ürünün (varsa DLC'leriyle) kütüphaneden çıkacağını söyler (Şekil 6.22).
3. **Onayın etkisi.** `process_refund()` talep satırını kilitler, uygunluğu onay anında tekrar kontrol eder, talebi onaylar, oyuncunun cüzdanına iade hareketi yazar ve ürünü kütüphanesinden siler; hepsi tek transaction'dır. Mesaj: "Talep #4134 onaylandı: 175,00 TL demo_player kullanıcısının cüzdanına döndü, "Sessiz Orman" onun kütüphanesinden çıktı." (Şekil 6.23)
4. **Sonuç.** Oyuncunun cüzdanında +175,00 TL'lik "İade" hareketi görünür ve bakiye 25 TL'den 200 TL'ye çıkar (Şekil 6.24).

![Şekil 6.21 İade talebi penceresi](ekran/12_iade_talebi.jpg)

![Şekil 6.22 Admin onay penceresi](ekran/25_iade_onay.jpg)

![Şekil 6.23 İade onaylandı](ekran/26_iade_onaylandi.jpg)

![Şekil 6.24 İade sonrası cüzdan](ekran/31_iade_sonrasi_cuzdan.jpg)
