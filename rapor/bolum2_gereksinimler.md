# 2. Gereksinim Analizi

*Son rapor taslağı (T, 2 Aralık). Kaynak: ara rapor bölüm 3, `docs/02-gereksinimler.md`, açık sorular ve kararlar (`docs/10`, `docs/05`), test planı (`docs/07`). Ara rapordaki gereksinimler numaralandırıldı, uygulamaya geçerken netleşen kurallar eklendi (2.5).*

Sistem beş temel alanı destekler: katalog, satın alma ve cüzdan, kütüphane ve oynama, sosyal özellikler, raporlama ve yönetim. Gereksinimler üç grupta toplanır: iş kuralları (BR), fonksiyonel gereksinimler (FR) ve fonksiyonel olmayan gereksinimler (NFR). Ara raporda yoruma açık kalan kurallar (değerlendirme için gereken oynama süresi, 14 günün talep anına göre sayılması, hediyenin ve DLC'lerin iadesi, istek listesinin temizlenmesi) uygulamaya geçerken netleştirilip numaralandırıldı; ayarlar ekranı (FR-21) sonradan eklenen gereksinimdir.

## 2.1 İş kuralları

Mümkün olan her kural veritabanında zorlanır (kısıt, saklı fonksiyon, trigger); böylece uygulamadaki bir hata ya da doğrudan SQL ile kural delinemez. Uygulama yalnızca kuralın hata kodunu Türkçe mesaja çevirir. Her kuralın hangi kısıt, fonksiyon veya trigger ile zorlandığı bölüm 5.3, 5.5 ve 5.9'da verilmiştir.

| No | Kural |
| --- | --- |
| BR-01 | Bir oyuncu aynı ürüne yalnızca bir kez sahip olabilir; sahip olduğu ürünü tekrar satın alamaz veya hediye olarak alamaz |
| BR-02 | Satın alma yalnızca bakiye yeterliyse olur; bakiye hiçbir zaman negatif olamaz |
| BR-03 | Bir DLC tek bir ana oyuna aittir; ana oyuna sahip olmayan DLC alamaz |
| BR-04a | Oyuncu yalnızca kütüphanesindeki oyunu oynayabilir ve başarımını açabilir |
| BR-04b | Oyuncu yalnızca sahip olduğu ve toplam en az 1 saat oynadığı oyuna değerlendirme yazabilir |
| BR-05 | Alıcının toplam oynama süresi 2 saatten az ve satın almadan bu yana 14 gün geçmemişse iade edilebilir |
| BR-06 | Sipariş kaleminde satın alma anındaki fiyat ve indirim oranı saklanır; sonraki fiyat değişikliği geçmiş siparişi etkilemez |
| BR-07 | Bir üründe aynı anda en fazla bir aktif indirim olur; oran %1–%90 |
| BR-08 | Satışı yapılmış ürün ve kullanıcı silinmez, pasife alınır; mali kayıtlar korunur |
| BR-09 | Bir sipariş kalemi en fazla bir kez iade edilir; bekleyen talep varken yenisi açılamaz |
| BR-10 | Bakiye yükleme hiçbir siparişe bağlı değildir; harcama ve iade bir siparişe bağlıdır |
| BR-11 | Harcama negatif, yükleme ve iade pozitif tutarla yazılır |
| BR-12 | Arkadaşlık tek satırda tutulur; isteği gönderen taraflardan biridir |
| BR-13 | Mağazadan kaldırılmış bir ürün de koşulları sağlıyorsa iade edilebilir; iade ürünü mağazaya geri eklemez |
| BR-14 | İade onaylanınca ürün kütüphaneden çıkar; o oyunun oturum ve başarım kayıtları da silinir |
| BR-15 | Aynı sepette bir ürün hem kendine hem farklı arkadaşlara alınabilir |
| BR-16 | Hediye yalnızca kabul edilmiş arkadaşa gönderilebilir |
| BR-17 | Ana oyun iade edilince oyuncunun o oyuna ait ücretli DLC'leri de iade edilir ve parası geri verilir; ücretsiz veya hediye alınmış DLC'ler yalnızca kütüphaneden çıkar |
| BR-18 | Hediye edilen ürünün iadesini yalnızca ödeyen ister; para ödeyene döner, ürün alıcının kütüphanesinden çıkar, uygunlukta alıcının oynama süresi esas alınır |
| BR-19 | Satın alınan veya hediye edilen ürün alıcının istek listesinden çıkar |

## 2.2 Fonksiyonel gereksinimler

| No | Gereksinim | Rol | Ekran |
| --- | --- | --- | --- |
| FR-01 | Giriş yapma; role göre menünün açılması | Hepsi | Giriş |
| FR-02 | Ürünleri ada, türe, fiyata ve yayıncıya göre arama; indirimdeki ürünleri listeleme | Oyuncu | Mağaza |
| FR-03 | Ürün detayında güncel fiyat, DLC'ler, başarımlar ve değerlendirmeler | Oyuncu | Ürün detayı |
| FR-04 | Sepete ekleme; kendine satın alma veya arkadaşa hediye etme (tek transaction) | Oyuncu | Sepet |
| FR-05 | Bakiye yükleme ve cüzdan hareketlerini görme | Oyuncu | Cüzdan |
| FR-06 | Kütüphaneyi görme; oyunu başlatıp bitirme (oturum kaydı) | Oyuncu | Kütüphane |
| FR-07 | Açılan ve açılmayan başarımları nadirlik yüzdesiyle görme | Oyuncu | Başarımlarım |
| FR-08 | Sipariş geçmişi; iade talebi açma ve durumunu izleme | Oyuncu | Siparişlerim |
| FR-09 | Arkadaş arama, istek gönderme ve kabul etme; arkadaşın kütüphanesini görme | Oyuncu | Arkadaşlar |
| FR-10 | İstek listesi; listedeki ürünlerden indirime girenleri görme | Oyuncu | İstek listesi |
| FR-11 | Değerlendirme yazma, düzenleme ve silme | Oyuncu | Ürün detayı, Profil |
| FR-12 | Profilde oyun sayısı, toplam oynama süresi, başarım puanı ve değerlendirmeler | Oyuncu | Profil |
| FR-13 | Oyun veya DLC ekleme, düzenleme, mağazadan kaldırma | Yayıncı | Ürünlerim |
| FR-14 | Taban fiyatı değiştirme, süreli indirim tanımlama | Yayıncı | Fiyat ve indirim |
| FR-15 | Oyuna başarım ekleme ve düzenleme | Yayıncı | Başarımlar |
| FR-16 | Aylık satış, gelir, en çok satanlar, indirim etkisi ve iade raporları | Yayıncı | Satış raporları |
| FR-17 | Kullanıcı arama, hesabı pasife alma, yayıncı hesabı açma | Admin | Kullanıcı yönetimi |
| FR-18 | Bekleyen iade taleplerini uygunluk bilgisiyle görme, onaylama veya reddetme | Admin | İade talepleri |
| FR-19 | 7 analitik sorgunun sonuçlarını görme | Admin | Analitik raporlar |
| FR-20 | Seçilen işi indeksli ve indekssiz çalıştırıp süre ve planı karşılaştırma | Admin | Performans |
| FR-21 | Açık/koyu tema ve yazı boyutu seçme (bu bilgisayarda hatırlanır); kendi parolasını değiştirme | Hepsi | Ayarlar |

21 gereksinimin hepsi uygulamada karşılandı; ekranlar ve kullandıkları view ve fonksiyonlar bölüm 6'da gösterilmiştir.

## 2.3 Fonksiyonel olmayan gereksinimler

| No | Gereksinim | Ölçüt | Nasıl sağlandı |
| --- | --- | --- | --- |
| NFR-01 | Veri hacmi | Ana işlem tablolarında en az 250.000 satır | `play_sessions` 597 bin, `player_achievements` 399 bin, `wallet_transactions` 262 bin |
| NFR-02 | Toplu yükleme | Tekli INSERT yok | Python ile CSV üretimi, `\copy` ile yükleme; toplam ~56 sn (bölüm 5.6) |
| NFR-03 | Tutarlılık | Çok tablolu her yazma işlemi tek transaction; hata olursa ROLLBACK | Satın alma, hediye, iade ve ürün düzenleme tek transaction (bölüm 5.9) |
| NFR-04 | Eşzamanlılık | Eşzamanlı iki satın almada bakiye negatife düşmez | Oyuncu satırına `FOR UPDATE` kilidi |
| NFR-05 | Güvenlik | Uygulama rolün yetkileriyle bağlanır; oyuncu bakiyesini doğrudan değiştiremez; parolalar hash'li | GRANT/REVOKE, RLS, `SECURITY DEFINER` fonksiyonlar, bcrypt; bütün sorgular `PreparedStatement` ile parametreli |
| NFR-06 | Performans | Her performans indeksinin etkisi ölçülür | `EXPLAIN ANALYZE` ile indeksli/indekssiz ölçüm (bölüm 5.8) |
| NFR-07 | Taşınabilirlik | Kurulum yalnızca README'deki adımlarla, sıfırdan yapılabilir | README kurulum adımları |
| NFR-08 | Kullanılabilirlik | Hata mesajları Türkçe; veritabanı hata kodları kullanıcıya ham gösterilmez | `GS001`–`GS019` kodları uygulamada Türkçe mesaja çevrilir |
