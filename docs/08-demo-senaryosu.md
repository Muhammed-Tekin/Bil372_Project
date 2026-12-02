# Demo Senaryosu

Dönem sonu sunumu için önerilen akış. Hedef süre 15 dakika; her adım bir ders şartını gösterir. Adımlar bu sırayla prova edilmeli.

## Hazırlık (demodan önce)

- Veritabanı kurulu, veri yüklü, `ANALYZE` yapılmış, indeksler oluşturulmuş.
- `data-gen/demo.sql` demo gününden önce yeniden çalıştırılmış ve 10 kontrolün hepsi "HAZIR" (tarihler `now()`'a bağlı).
- Demo hesapları: `demo_player`, `demo_friend`, `demo_publisher`, `demo_admin`; ayrıntılı durum [13 Veri üretimi](13-veri-uretimi.md) "demo.sql".
- Adım 5 için sepete: "Sessiz Orman", "Yıldız Avcıları: Kayıp Gezegen", "Yıldız Avcıları" (zaten sahip → hata). Adım 6: "Yıldız Avcıları" çıkarılır, 275 TL ödenir. Demo ürünleri "Demo Oyun Stüdyosu" yayıncısına aittir; aynı adlı başka ürünler de olabilir.
- İki `psql` penceresi eşzamanlılık gösterimi için açık; komutlar bir metin dosyasında hazır.
- Her şeyin ekran görüntüsü ve EXPLAIN çıktısı yedek olarak bir klasörde: [demo/README.md](../demo/README.md) adım adım listeler (psql çıktıları `demo/yedek/`, ekran görüntüleri `rapor/ekran/`). `demo.sql`'den sonra `python demo/yedek_uret.py` ile yeniden üretin.

## Akış

| # | Süre | Ne gösterilir | Ders şartı | Kim |
| --- | --- | --- | --- | --- |
| 1 | 1 dk | Domain ve EER'in özeti (rapordaki diyagram) | Miniworld, kavramsal tasarım | M |
| 2 | 1 dk | pgAdmin'de tablolar ve satır sayıları (`play_sessions` ~600 bin) | Veri hacmi, toplu yükleme | T |
| 3 | 1 dk | `app_player` ile bakiyeyi doğrudan güncelleme denemesi → `permission denied` | GRANT/REVOKE | M |
| 4 | 2 dk | Oyuncu olarak giriş, mağazada arama, ürün detayı | Uygulama, view (v_catalog) | T |
| 5 | 2 dk | Sepete üç ürün (üçüncüsü zaten sahip olunan) → hata; kütüphanede hiçbir şey eklenmemiş | Transaction, ROLLBACK | M |
| 6 | 1 dk | Sorunlu ürünü çıkar, satın al → kütüphane ve cüzdan güncellendi | Transaction, COMMIT | M |
| 7 | 2 dk | İki `psql` penceresinde eşzamanlı satın alma; ikincisi bekler ve geri alınır | Eşzamanlılık, satır kilidi | T |
| 8 | 1 dk | Admin olarak iade talebini uygunluk bilgisiyle onaylama | Transaction, view (v_refund_eligibility) | T |
| 9 | 1 dk | Yayıncı olarak yalnızca kendi ürünlerinin ve satışlarının görünmesi | RLS, view (v_publisher_sales) | M |
| 10 | 2 dk | Admin: iki analitik sorgu (biri window fonksiyonlu) | Karmaşık sorgular | T |
| 11 | 2 dk | Performans ekranı: aynı sorgu indeksli ve indekssiz; plan ve süre farkı | İndeks, execution plan | M |
| 12 | 1 dk | Silme kuralı: siparişi olan oyuncuyu silme denemesi → RESTRICT | ON DELETE kuralları | T |

## Sorulabilecek sorular

| Soru | Kısa cevap |
| --- | --- |
| Neden bakiyeyi ayrı sütunda tutuyorsunuz? | Her satın almada büyük hareket tablosunu toplamamak için; yalnızca fonksiyonlarda güncelleniyor ve tutarlılığı test edildi (TK-07, T-15). |
| İki kişi aynı anda alırsa? | `FOR UPDATE` satır kilidi; ikinci işlem bekler (TK-05, adım 7). |
| Neden ORM kullanmadınız? | JDBC şartı ve transaction'ların açıkça görünmesi için (TK-02). |
| BCNF'de misiniz? | Evet; `wallet_balance` ve `total_amount` anahtara bağlı türetilmiş değerler, bilinçli olarak saklanıyor (TK-07). |
| İndeks hangi durumda işe yaramadı? | Tablonun büyük kısmını seçen sorgularda: sorgu 5'in "son 6 ay" filtresi oturumların %56'sını seçtiği için tarih indeksi kullanılmadı, en büyük yayıncının raporunda da (satışların %19'u) Seq Scan seçildi. `ix_discounts_product_period` ise gereksiz çıktı: EXCLUDE kısıtının GiST indeksi aynı aramayı yapıyor. Tekil aramalarda fark 200–1.000 kat (rapor bölüm 5.8). |
| Yayıncı başkasının ürününü nasıl göremiyor? | Row Level Security, `app.user_id` oturum değişkeniyle (TK-06). |
