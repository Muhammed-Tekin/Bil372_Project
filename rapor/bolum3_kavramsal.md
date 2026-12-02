# 3. Kavramsal Tasarım

*Son rapor taslağı (M, 2 Aralık). Kaynak: ara rapor bölüm 4 ve 1 Aralık'taki karşılaştırma (`docs/09-son-rapor-plani.md`). Diyagramlar `rapor/eer/`, yeniden üretmek için `rapor/eer/eer_draw.py`.*

Model 15 varlık ve 21 ilişkiden oluşur; iki specialization, bir zayıf varlık, bir recursive ilişki, bir kümeleme (aggregation) ve bütün nitelik türlerini içerir. Diyagramlar Chen gösterimiyle çizilmiştir ve okunabilirlik için beş parçaya bölünmüştür (Şekil 3.2–3.6). Kesikli çerçeveli varlıkların nitelikleri, tanımlandıkları diyagramdadır.

![Şekil 3.1 EER gösterim anahtarı](eer/eer_gosterim_anahtari.png)

*Şekil 3.1 EER gösterim anahtarı.*

## 3.1 Kullanıcılar ve arkadaşlık

![Şekil 3.2 Kullanıcılar ve arkadaşlık](eer/eer_4_1_kullanicilar.png)

*Şekil 3.2 Kullanıcılar: specialization ve recursive ilişki.* KULLANICI, `user_type` niteliğine göre ayrık ve toplam olarak OYUNCU, YAYINCI ve ADMİN alt sınıflarına ayrılır; ortak nitelikler (kullanıcı adı, e-posta, parola özeti, ülke, doğum tarihi) üst sınıftadır. ARKADAŞTIR, OYUNCU üzerinde `user_a` ve `user_b` rolleriyle tanımlanan recursive bir M:N ilişkidir; isteği kimin gönderdiği (`requester_id`), durum ve tarih ilişkinin nitelikleridir.

## 3.2 Katalog

![Şekil 3.3 Katalog](eer/eer_4_2_katalog.png)

*Şekil 3.3 Katalog: ürün, indirim ve oyun/DLC alt sınıfları.* ÜRÜN, `product_type` niteliğine göre ayrık ve toplam olarak OYUN ve DLC alt sınıflarına ayrılır. Fiyat, yayıncı ve çıkış tarihi üründe; sistem gereksinimleri oyunda, bağlı olduğu oyun DLC'dedir. Her DLC tek bir oyuna bağlıdır. İndirimin geçerlilik dönemi (`period`) bileşik bir niteliktir.

## 3.3 Oyun, tür ve başarım

![Şekil 3.4 Oyun, tür ve başarım](eer/eer_4_3_oyun_basarim.png)

*Şekil 3.4 Oyun: tür ve zayıf varlık BAŞARIM.* BAŞARIM, OYUN'a SAHİPTİR tanımlayıcı ilişkisiyle bağlı zayıf bir varlıktır; kısmi anahtarı `ach_no`, tam anahtarı (`game_id`, `ach_no`) olur. `languages` çok değerli, `system_req` bileşik, `recommend_ratio` türetilmiş bir niteliktir. Başarımın türetilmiş niteliği `unlock_pct`, oyuna sahip olanların yüzde kaçının başarımı açtığını verir; ara rapordan sonra, başarım ekranlarındaki nadirlik bilgisi için eklenmiştir.

## 3.4 Satın alma, cüzdan ve iade

![Şekil 3.5 Satın alma, cüzdan ve iade](eer/eer_4_4_satin_alma.png)

*Şekil 3.5 Satın alma: sipariş, cüzdan ve iade.* Siparişi veren oyuncu VERİR, ürünü alan oyuncu ALICISIDIR ilişkisiyle bağlanır; ikisi farklıysa satın alma bir hediyedir. Bir sipariş kalemi en fazla bir kez iade edilebilir; iade kararını bir admin verir. Para yükleme hareketleri hiçbir siparişle ilişkili değildir; satın alma ve iade hareketleri bir siparişe bağlıdır.

## 3.5 Sahiplik, oynama ve değerlendirme

![Şekil 3.6 Sahiplik, oynama ve değerlendirme](eer/eer_4_5_sahiplik.png)

*Şekil 3.6 Sahiplik: kütüphane, istek listesi, başarım, değerlendirme ve oturum.* SAHİP OLUR ilişkisi oyuncunun kütüphanesidir. OYNAR, AÇAR ve DEĞERLENDİRİR yalnızca bu ilişkide yer alan oyun için geçerlidir; bu kural tabloda `library`'ye bağlanan bileşik yabancı anahtarlarla sağlanır (bölüm 4). Sahipliğin hangi sipariş kaleminden geldiğini göstermek için SAHİP OLUR bir kümeleme olarak (SAHİPLİK) çizilmiş ve SİPARİŞ KALEMİ ile SAĞLAR ilişkisine bağlanmıştır: satın alınan veya hediye edilen ürünün sahipliği bir kalemden gelir, ücretsiz edinimin kalemi yoktur. Bu ilişki ara raporda yoktu; iade ve hediye akışı sahipliği bu bağla bulur.

Bir oyuncu aynı oyunu birçok kez oynayabildiği için oyun oturumu bir ilişki niteliği olarak değil, kendi anahtarı olan OTURUM varlığı olarak modellenmiştir.

## 3.6 Nitelik türleri

| Tür | Örnekler |
| --- | --- |
| Anahtar | `user_id`, `product_id`, `order_id`, `item_id`, `refund_id`, `discount_id`, `genre_id`, `tx_id`, `session_id` |
| Kısmi anahtar | `ach_no` (BAŞARIM zayıf varlığı) |
| Bileşik | `system_req` (`min_ram_gb`, `storage_gb`), `period` (`start_at`, `end_at`) |
| Çok değerli | `languages` (oyunun desteklediği diller) |
| Türetilmiş | `age` (doğum tarihinden), `current_price` (geçerli indirimden), `recommend_ratio` (değerlendirmelerden), `unlock_pct` (açılma oranı), `total_amount` (sipariş kalemlerinden), `duration` (oturum başlangıç ve bitişinden) |
| İlişki niteliği | `acquired_at` ve `source` (SAHİP OLUR), `added_at` (İSTEK LİSTESİ), `unlocked_at` (AÇAR), `recommended`, `body` ve `created_at` (DEĞERLENDİRİR), `status`, `since` ve `requester_id` (ARKADAŞTIR) |

Türetilmiş nitelikler tabloda tutulmaz, view'larda hesaplanır: `age` ve toplam oynama süresi `v_player_profile`'da, `current_price` ve `recommend_ratio` `v_catalog`'da, `unlock_pct` `v_achievement_stats`'ta, oyun başına oynama süresi `v_library`'de. Tek istisna `total_amount`'tur: sipariş listelerinde hız için saklanır (bölüm 4.4). Bileşik nitelikler tabloya alt parçalarıyla ayrı sütunlar olarak yazılır; çok değerli `languages` için ayrı bir `game_languages` tablosu kullanılır.

## 3.7 Specialization ve zayıf varlık

- **Kullanıcı → Oyuncu / Yayıncı / Admin:** ayrık (disjoint) ve toplam (total). Her kullanıcı tam olarak bir alt sınıfa aittir. Admin'in `permission_level` niteliği ileride yetki seviyeleri için ayrılmıştır; uygulamada bütün adminler aynı yetkidedir.
- **Ürün → Oyun / DLC:** ayrık ve toplam.
- **Başarım:** oyuna bağlı zayıf varlık; kısmi anahtarı `ach_no`, tam anahtarı (`game_id`, `ach_no`).

## 3.8 İlişkiler

| İlişki | Varlıklar | Kardinalite | Katılım | İlişki nitelikleri |
| --- | --- | --- | --- | --- |
| YAYINLAR | Yayıncı – Ürün | 1:N | Ürün toplam | — |
| EKLENTİSİDİR | Oyun – DLC | 1:N | DLC toplam | — |
| TÜRÜDÜR | Oyun – Tür | M:N | Kısmi | — |
| İNDİRİM ALIR | Ürün – İndirim | 1:N | İndirim toplam | — |
| SAHİPTİR (tanımlayıcı) | Oyun – Başarım | 1:N | Başarım toplam | — |
| VERİR | Oyuncu – Sipariş | 1:N | Sipariş toplam | — |
| İÇERİR | Sipariş – Sipariş kalemi | 1:N | Her ikisi toplam | — |
| SATILIR | Sipariş kalemi – Ürün | N:1 | Kalem toplam | — |
| ALICISIDIR | Sipariş kalemi – Oyuncu | N:1 | Kalem toplam | — |
| İADE EDİLİR | Sipariş kalemi – İade | 1:1 | İade toplam | — |
| KARAR VERİR | Admin – İade | 1:N | Kısmi | — |
| HAREKET YAPAR | Oyuncu – Cüzdan hareketi | 1:N | Hareket toplam | — |
| İLİŞKİLİDİR | Sipariş – Cüzdan hareketi | 1:N | Kısmi | — |
| SAHİP OLUR | Oyuncu – Ürün | M:N | Kısmi | `acquired_at`, `source` |
| SAĞLAR | Sipariş kalemi – SAHİPLİK (kümeleme) | 1:1 | İkisi de kısmi | — |
| İSTEK LİSTESİ | Oyuncu – Ürün | M:N | Kısmi | `added_at` |
| AÇAR | Oyuncu – Başarım | M:N | Kısmi | `unlocked_at` |
| DEĞERLENDİRİR | Oyuncu – Oyun | M:N | Kısmi | `recommended`, `body`, `created_at` |
| OYNAR | Oyuncu – Oturum | 1:N | Oturum toplam | — |
| OYNANIR | Oyun – Oturum | 1:N | Oturum toplam | — |
| ARKADAŞTIR (recursive) | Oyuncu – Oyuncu | M:N | Kısmi | `status`, `since`, `requester_id` |

SAĞLAR'da iki taraf da kısmidir: ücretsiz edinimin kalemi yoktur, iade edilen kalemin sahipliği ise silinir.

## 3.9 Diyagramda gösterilemeyen kurallar

EER gösteriminde çizilemeyen bazı kurallar şemada kısıt olarak yer alır (bölüm 5.3):

- Aynı yayıncının aynı başlıklı iki ürünü, aynı oyunun aynı adlı iki başarımı olamaz.
- Cüzdan hareketinde satın alma negatif, yükleme ve iade pozitiftir; yükleme hiçbir siparişe bağlı değildir, satın alma ve iade bir siparişe bağlıdır.
- İade beklemedeyse karar tarihi boştur; karar verildiyse doludur ve talepten sonradır.
- Ürün indirimi %1–90 arasındadır ve aynı ürünün indirimlerinin dönemleri çakışmaz.

## 3.10 Ara rapordan farklar

Ara rapordaki model büyük ölçüde korunmuştur: 15 varlık, iki specialization, zayıf varlık, recursive ilişki ve 20 ilişkinin kardinalite ve katılımları uygulanan şemayla uyumludur; tabloların hiçbirine sütun eklenmemiş veya çıkarılmamıştır. Değişen üç nokta:

| Konu | Ara raporda | Son durum |
| --- | --- | --- |
| Sahipliğin kaynağı | SAHİP OLUR yalnızca Oyuncu–Ürün arasında; `library.item_id`'nin karşılığı diyagramda yoktu | SAHİP OLUR kümelemeye alındı, SİPARİŞ KALEMİ ile SAĞLAR ilişkisi eklendi (ilişki sayısı 20 → 21; Şekil 3.6) |
| Başarım nadirliği | Yoktu | BAŞARIM'a türetilmiş `unlock_pct` niteliği eklendi (Şekil 3.4) |
| Türetilmiş niteliklerin yeri | "View'larda hesaplanır" (4 view) | Hangi view'da hesaplandığı yazıldı (8 view; bölüm 5.4) |
