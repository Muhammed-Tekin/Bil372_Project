# Proje Özeti

Dijital oyun mağazası, oyuncuların oyun ve DLC satın aldığı, oynadığı ve paylaştığı; yayıncıların ürünlerini sattığı; yöneticilerin sistemi denetlediği bir B2C platformdur. Projenin amacı bu domain için yüksek hacimli veriyi tutarlı biçimde saklayan bir PostgreSQL veritabanı ve ona JDBC ile bağlanan bir masaüstü uygulaması geliştirmektir.

## Problem

Steam ve Epic Games Store gibi mağazalar her gün milyonlarca satın alma, oyun oturumu ve başarım kaydı üretir. Bu veride üç sorun öne çıkar:

1. **Para ve sahiplik tutarlılığı:** Bir satın almada sipariş, cüzdan bakiyesi ve kütüphane birlikte güncellenmelidir. Herhangi biri yarıda kalırsa oyuncu ya parasını ya da oyununu kaybeder.
2. **Kurallara bağlı işlemler:** İade, hediye ve DLC satın alma, oynama süresine, tarihe ve sahipliğe bağlı kurallara uymalıdır.
3. **Büyük tablolarda analiz:** Yayıncılar ve yöneticiler yüz binlerce satırlık tablolar üzerinde satış, oynama ve başarım analizleri ister; bu sorguların indekslerle hızlandırılması gerekir.

## Miniworld

Oyuncular mağazada oyun ve DLC arar, istek listesine ekler ve cüzdan bakiyeleriyle satın alır. Bir ürün kendine alınabileceği gibi bir arkadaşa hediye de edilebilir. Satın alınan ürün alıcının kütüphanesine eklenir. Oyuncunun oyun oturumları ve açtığı başarımlar kaydedilir. Oyuncular sahip oldukları oyunlara değerlendirme yazabilir ve birbirleriyle arkadaş olabilir.

Yayıncılar kendi oyunlarını ve DLC'lerini mağazaya ekler, fiyat ve süreli indirim tanımlar, oyunlarına başarımlar ekler ve satış raporlarını izler. Yöneticiler kullanıcıları, iade taleplerini ve sistem genelindeki analitik raporları yönetir.

## Kullanıcılar

| Rol | Ne yapar | Veritabanı rolü |
| --- | --- | --- |
| Oyuncu | Mağazayı gezer, satın alır, hediye eder, oynar, iade ister, değerlendirme yazar, arkadaş ekler | `player_role` |
| Yayıncı | Kendi ürünlerini, fiyatlarını, indirimlerini ve başarımlarını yönetir; satış raporlarını görür | `publisher_role` |
| Admin | Kullanıcıları ve iadeleri yönetir, analitik raporları ve performans ekranını kullanır | `admin_role` |

## Model özeti

- **15 varlık, 20 ilişki, 22 tablo.** Ayrıntı: ara rapor bölüm 4 ve 5, [sql/01_schema.sql](../sql/01_schema.sql).
- **İki specialization:** Kullanıcı → Oyuncu / Yayıncı / Admin ve Ürün → Oyun / DLC; ikisi de ayrık ve toplam.
- **Bir zayıf varlık:** Başarım, oyuna bağlıdır; anahtarı (game_id, ach_no).
- **Büyük tablolar:** play_sessions (~600 bin), player_achievements (~400 bin), wallet_transactions (~250 bin), order_items (~160 bin).

## Kavramlar sözlüğü

| Terim | Anlamı |
| --- | --- |
| Ürün | Mağazada satılan her şey; ya oyun ya DLC |
| DLC | Bir oyuna bağlı, ayrıca satılan ek içerik |
| Kütüphane | Oyuncunun sahip olduğu ürünler (`library` tablosu) |
| Hediye | Alıcının, ödemeyi yapandan farklı olduğu sipariş kalemi |
| Cüzdan hareketi | Bakiye yükleme (DEPOSIT), harcama (PURCHASE) veya iade (REFUND) kaydı |
| Oturum | Bir oyunun bir kez başlatılıp bitirilmesi (`play_sessions`) |
| Başarım | Oyunun içinde açılabilen, puanı olan hedef |
| İade uygunluğu | Toplam oynama süresinin 2 saatten, satın almadan geçen sürenin 14 günden az olması |
| Aktif indirim | Başlangıç ve bitiş zamanı şu anı kapsayan indirim; bir ürünün en fazla bir aktif indirimi olur |
