# Kapsam

Proje, bir dijital oyun mağazasının veri katmanını eksiksiz, uygulama katmanını ise bu veriyi kullanmaya ve göstermeye yetecek ölçüde kapsar. Ölçüt şudur: ders şartlarındaki her madde demoda gösterilebilmeli.

## Kapsam içi

### Veritabanı
- 22 tablo, bütün anahtarlar, UNIQUE ve CHECK kısıtları, iş kuralına uygun ON DELETE/UPDATE kuralları
- 6 view: `v_catalog`, `v_publisher_sales`, `v_player_profile`, `v_player_directory`, `v_refund_eligibility`, `v_achievement_stats` (ve iade fonksiyonlarının kullandığı iç view `v_refund_eligibility_all`)
- Saklı fonksiyonlar: `create_order`, `purchase_item`, `finalize_order`, `process_refund`, `authenticate` ve gerekirse değerlendirme kuralı için trigger
- Üç rol (`admin_role`, `publisher_role`, `player_role`), GRANT/REVOKE ve yayıncı için Row Level Security
- 7 performans indeksi ve bunların öncesi/sonrası ölçümleri
- 7 analitik sorgu
- Python ile üretilen ve `COPY` ile yüklenen sentetik veri (ana tablolarda en az 250.000 satır)

### Uygulama
- JavaFX masaüstü uygulaması, JDBC ile doğrudan PostgreSQL'e bağlanır
- Giriş ekranı ve role göre üç menü (oyuncu 10, yayıncı 4, admin 4 ekran; [02 Gereksinimler](02-gereksinimler.md) FR-01–FR-20)
- Satın alma, hediye ve iade akışlarında uygulama tarafında transaction yönetimi
- Analitik raporlar ve indeks karşılaştırma ekranı

### Dokümantasyon ve teslimler
- Son rapor (8 bölüm), bütün SQL ve kaynak kodun elektronik kopyası, demo sunumu

## Kapsam dışı

Bunlar gerçek bir mağazada olur ama ders şartlarına katkısı yoktur; bilinçli olarak yapılmayacak:

| Konu | Neden kapsam dışı | Yerine ne var |
| --- | --- | --- |
| Gerçek ödeme altyapısı (kart, banka) | Ders konusu değil, güvenlik riski | Cüzdan bakiyesi; yükleme tek tıkla simüle edilir |
| Oyun indirme ve çalıştırma | Veritabanıyla ilgisi yok | "Başlat/Bitir" düğmeleri oturum kaydı oluşturur |
| Oyun içinden otomatik başarım gönderimi | Gerçek oyun yok | Başarımlar sentetik veride üretilir; demo için elle açılabilir |
| E-posta doğrulama, parola sıfırlama | Ders konusu değil | Sabit test hesapları |
| Web veya mobil istemci | Tek istemci yeterli | JavaFX masaüstü |
| Çoklu para birimi, vergi hesabı | Modeli büyütür, şart değil | Tek para birimi (TL) |
| Gerçek zamanlı bildirim, sohbet | Şart değil | Yok |
| Üç katmanlı mimari (ayrı uygulama sunucusu) | İki katman ders şartını karşılıyor | İş kuralları saklı fonksiyonlarda |

## Varsayımlar

- Her kullanıcı tek bir role sahiptir (ayrık specialization).
- Tüm fiyatlar TL cinsindendir; vergi fiyatın içindedir.
- Zamanlar sunucu saatine göre `TIMESTAMP` olarak tutulur; saat dilimi ayrımı yapılmaz.
- Demo tek bir bilgisayarda, yerel PostgreSQL sunucusu ile yapılır.
- Sentetik verideki isimler, e-postalar ve oyun adları betikteki sabit kelime listelerinden üretilir ([TK-15](05-teknik-kararlar.md)); gerçek kişi veya ürün içermez.

## Kısıtlar

| Kısıt | Etkisi |
| --- | --- |
| Son rapor teslimi 3 Aralık 2026, 23:59 | Uygulama ekranları önceliğe göre sıralanır ([06 Checklist](06-checklist.md)) |
| Ekip 2 kişi | Her iki üye hem veritabanı hem uygulama işi alır |
| Uygulama ODBC/JDBC kullanmalı | ORM (Hibernate vb.) kullanılmaz; düz JDBC |
| Demo bilgisayarı | Veri yükleme ve indeks oluşturma demodan önce yapılmalı; süreleri ölçülüp not edilmeli |

## Teslimler

| Teslim | Tarih | İçerik |
| --- | --- | --- |
| Ara rapor | 20 Ekim 2026 | Teslim edildi: `rapor/BIL372_Proje_Ara_Rapor.pdf`, `sql/01_schema.sql` |
| Son rapor | 3 Aralık 2026, 23:59 | Rapor PDF'i + `sql/`, `data-gen/`, `app/` klasörlerinin arşivi |
| Demo | Dönem sonu (tarih duyurulacak) | Canlı gösterim, [08 Demo senaryosu](08-demo-senaryosu.md) |
