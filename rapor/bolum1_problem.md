# 1. Gerçek Dünya Probleminin Tanımı

*Son rapor taslağı (T, 2 Aralık). Kaynak: ara rapor bölüm 2, `docs/01-proje-ozeti.md`, `docs/03-kapsam.md`. Sayılar 1 Aralık'ta `game_store`'da ölçülen değerlerdir (bölüm 5.6).*

## 1.1 Domain

Projemiz, Steam ve Epic Games Store örnek alınarak tasarlanan bir dijital oyun mağazasının veritabanı ve uygulamasıdır. Mağaza, oyunu ve indirilebilir içeriği (DLC) son kullanıcıya doğrudan satar (B2C). Satıcılar oyun yayıncılarıdır; mağaza yayıncılarla oyuncuları buluşturan bir pazar yeridir.

Bu domain'in veritabanı açısından iki özelliği öne çıkar:

- **Veri sürekli ve hızlı büyür.** Satın almanın yanında her oyun oturumu, açılan her başarım ve her cüzdan hareketi bir kayıttır. Gerçek mağazalarda bu kayıtlar günde milyonlarcadır; projemizin sentetik verisinde en büyük tablo olan oyun oturumları 597 bin, başarım kayıtları 399 bin, cüzdan hareketleri 262 bin satırdır.
- **Para ile sahiplik iç içedir.** Oyuncu ürünü cüzdan bakiyesiyle alır; sipariş, bakiye ve kütüphane aynı anda değişir. Bir ürün başkasına hediye edilebilir, belirli koşullarda iade edilebilir ve iade bakiyeyi, kütüphaneyi ve oynama kayıtlarını birlikte etkiler.

## 1.2 Problem

Böyle bir mağazanın veri katmanı üç sorunu birlikte çözmelidir:

1. **Para ve sahiplik tutarlılığı.** Bir satın almada sipariş, sipariş kalemleri, cüzdan bakiyesi, cüzdan hareketi ve alıcının kütüphanesi birlikte güncellenmelidir. Bu adımlardan biri yarıda kalırsa oyuncu ya parasını ya da oyununu kaybeder. Aynı oyuncu iki pencereden aynı anda alışveriş yaptığında da bakiye negatife düşmemelidir.
2. **Kurala bağlı işlemler.** Satın alma, hediye ve iade sahipliğe, tarihe ve oynama süresine bağlı kurallara uyar: oyuncu aynı ürüne ikinci kez sahip olamaz, ana oyunu olmadan DLC alamaz, hediyeyi yalnızca arkadaşına gönderebilir, ancak 2 saatten az oynadığı ve 14 günü geçmemiş bir satın almayı iade edebilir. Bu kuralların uygulamadaki bir hatayla delinememesi gerekir.
3. **Büyük tablolarda analiz.** Yayıncılar kendi satışlarını, indirimlerin etkisini ve iadeleri; yöneticiler de tür bazında gelir, oynama alışkanlıkları ve nadir başarımlar gibi sistem geneli bilgileri ister. Bu sorgular yüz binlerce satırlık tabloları birleştirip gruplar; doğru indekslerle hızlandırılmalı ve maliyetleri ölçülmelidir.

Bunlara ek olarak her kullanıcı yalnızca kendi verisini görmeli ve değiştirebilmelidir: oyuncu başkasının siparişini, yayıncı rakibinin satışlarını görememelidir.

## 1.3 Miniworld

Oyuncular mağazada oyun ve DLC arar, beğendiklerini istek listesine ekler ve cüzdan bakiyeleriyle satın alır. Bir ürün kendine alınabileceği gibi kabul edilmiş bir arkadaşa hediye de edilebilir; birden fazla ürün tek sepette, tek siparişte alınır. Satın alınan ürün alıcının kütüphanesine eklenir. Oyuncu kütüphanesindeki oyunları oynar; her oyun oturumu başlangıç ve bitiş zamanıyla, açılan her başarım tarihiyle kaydedilir. Oyuncular en az 1 saat oynadıkları oyunlara değerlendirme yazabilir, birbirleriyle arkadaş olabilir ve arkadaşlarının kütüphanesini görebilir. Koşulları sağlayan bir satın alma için iade talebi açabilirler.

Yayıncılar kendi oyunlarını ve DLC'lerini mağazaya ekler, taban fiyatı belirler, süreli indirim tanımlar, oyunlarına başarım ekler ve aylık satış, gelir, indirim etkisi ve iade raporlarını izler. Satışı yapılmış bir ürün silinmez, mağazadan kaldırılır; ona sahip olan oyuncular oynamaya devam eder.

Yöneticiler (admin) kullanıcıları arar ve gerekirse hesabı pasife alır, yayıncı hesaplarını açar, iade taleplerini uygunluk bilgisiyle onaylar veya reddeder, sistem geneli analitik raporları çalıştırır ve indekslerin etkisini performans ekranında karşılaştırır.

## 1.4 Kullanıcılar

| Rol | Ne yapar | Veritabanı rolü | Sentetik veride |
| --- | --- | --- | --- |
| Oyuncu | Mağazayı gezer, satın alır, hediye eder, oynar, iade ister, değerlendirme yazar, arkadaş ekler | `player_role` | ~20.000 |
| Yayıncı | Kendi ürünlerini, fiyatlarını, indirimlerini ve başarımlarını yönetir; satış raporlarını görür | `publisher_role` | ~100 (4.005 ürün) |
| Admin | Kullanıcıları ve iadeleri yönetir, yayıncı hesabı açar, analitik raporları ve performans ekranını kullanır | `admin_role` | 6 |

Her kullanıcının tek bir rolü vardır. Uygulama veritabanına kullanıcının rolüne karşılık gelen bir giriş rolüyle bağlanır; böylece yetkiler uygulamada değil veritabanında sınırlanır (bölüm 5.5).

## 1.5 Temel kavramlar

| Terim | Anlamı |
| --- | --- |
| Ürün | Mağazada satılan her şey; ya oyun ya DLC |
| DLC | Bir oyuna bağlı, ayrıca satılan ek içerik; yalnızca ana oyuna sahip olan alabilir |
| Kütüphane | Oyuncunun sahip olduğu ürünler; satın alma, hediye veya ücretsiz edinimle dolar |
| Hediye | Alıcısı ödemeyi yapandan farklı olan sipariş kalemi |
| Cüzdan hareketi | Bakiye yükleme, harcama veya iade kaydı; bakiye bu hareketlerin toplamıdır |
| Oturum | Bir oyunun bir kez başlatılıp bitirilmesi |
| Başarım | Oyunun içinde açılabilen, puanı olan hedef; nadirliği, oyuna sahip olanların yüzde kaçının açtığıdır |
| Aktif indirim | Başlangıç ve bitiş zamanı şu anı kapsayan indirim; bir üründe en fazla bir tane olur |
| İade uygunluğu | Alıcının toplam oynama süresinin 2 saatten, satın almadan geçen sürenin 14 günden az olması |

## 1.6 Kapsam

Proje, mağazanın veri katmanını eksiksiz; uygulama katmanını ise bu veriyi kullanmaya ve dersin şartlarını göstermeye yetecek ölçüde kapsar. Gerçek bir mağazada olan ama veritabanı tasarımına katkısı olmayan konular bilinçli olarak dışarıda bırakıldı:

| Kapsam dışı | Yerine |
| --- | --- |
| Gerçek ödeme altyapısı (kart, banka) | Cüzdan bakiyesi; yükleme tek tıkla yapılır |
| Oyunu indirme ve çalıştırma | "Oyna" ve "Bitir" düğmeleri oturum kaydı oluşturur |
| Oyun içinden otomatik başarım gönderimi | Başarımlar sentetik veride üretilir |
| E-posta doğrulama, parola sıfırlama | Sabit demo hesapları; kullanıcı kendi parolasını Ayarlar'dan değiştirebilir |
| Web veya mobil istemci, ayrı uygulama sunucusu | JavaFX masaüstü uygulaması, iki katmanlı mimari |
| Çoklu para birimi, vergi | Tek para birimi (TL), vergi fiyatın içinde |

Varsayımlar: her kullanıcı tek bir role sahiptir; zamanlar sunucu saatiyle tutulur; sentetik verideki isimler ve oyun adları sabit kelime listelerinden üretilir, gerçek kişi veya ürün içermez.
