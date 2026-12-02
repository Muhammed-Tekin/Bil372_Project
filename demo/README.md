# Demo yedekleri

Demo sırasında bir adım çalışmazsa ([08 Demo senaryosu](../docs/08-demo-senaryosu.md)) gösterilecek malzeme. Veritabanı adımlarının çıktıları `yedek/` klasöründe (psql dökümü: komut, sonuç ve hata mesajı birlikte); uygulama adımları için Mustafa'nın aldığı ekran görüntüleri `rapor/ekran/` klasöründe.

## Adımlara göre

| # | Adım | Yedek |
| --- | --- | --- |
| 1 | Domain ve EER | `rapor/eer/eer_4_1_kullanicilar.png` … `eer_4_5_sahiplik.png`; şema: `rapor/sema/` |
| 2 | Tablolar ve satır sayıları | `yedek/02_satir_sayilari.txt` (`play_sessions` 597 bin, veritabanı boyutu) |
| 3 | `app_player` ile bakiyeyi güncelleme → reddedilir | `yedek/03_yetki_reddi.txt` (`permission denied for table players`, `library` de) |
| 4 | Giriş, mağaza, ürün detayı | `rapor/ekran/01_giris.jpg`, `02_magaza.jpg`, `03_urun_detay.jpg`, `05_urun_indirimli.jpg` |
| 5 | Sepette zaten sahip olunan ürün → bütün sepet geri alınır | `rapor/ekran/06_sepet_hata.jpg` |
| 6 | Sorunlu ürün çıkarılıp satın alma | `rapor/ekran/08_sepet_basarili.jpg`, `09_kutuphane_oynaniyor.jpg`, `10_cuzdan.jpg` |
| 7 | İki oturumda eşzamanlı satın alma | `yedek/07_eszamanli_satin_alma.txt` (A kilidi alır; B bekler, A commit edince `Bakiye yetersiz` ile geri alınır; zaman damgalarıyla) |
| 8 | Admin iade onayı | `rapor/ekran/24_admin_iade_talepleri.jpg`, `25_iade_onay.jpg`, `26_iade_onaylandi.jpg`, `31_iade_sonrasi_cuzdan.jpg` |
| 9 | Yayıncı yalnızca kendi ürünlerini görür (RLS) | `yedek/09_rls_yayinci.txt` (4.005 üründen 5'i görünür; başka yayıncının ürününe UPDATE 0 satır; `orders` kapalı); `rapor/ekran/20_yayinci_urunler.jpg`, `23_yayinci_satis.jpg` |
| 10 | İki analitik sorgu (biri window fonksiyonlu) | `yedek/10_sorgu_1.txt` … `10_sorgu_7.txt` (ilk 20 satır ve süre; window: 2 `RANK`, 5 `LAG`, 7 `ROW_NUMBER`); `rapor/ekran/27_analitik_sorgu7.jpg` |
| 11 | Performans ekranı: indeksli ve indekssiz | `yedek/11_explain_siparisler.txt`, `11_explain_cuzdan.txt`, `11_explain_oynama_suresi.txt`, `11_explain_sorgu6.txt`; `rapor/ekran/28_performans.jpg` |
| 12 | Siparişi olan oyuncuyu silme → RESTRICT | `yedek/12_silme_restrict.txt` (`orders_buyer_id_fkey`) |

Adım 11'in planları performans ekranıyla aynı yöntemle alındı: önce indeksler açık, sonra aynı transaction içinde `SET LOCAL enable_indexscan / enable_indexonlyscan / enable_bitmapscan = off`. 2 Aralık ölçümü:

| İş | İndeksli | İndekssiz |
| --- | --- | --- |
| Son 20 sipariş | Index Scan Backward, 0,3 ms | Seq Scan, 12 ms |
| Son 50 cüzdan hareketi | Index Scan Backward, 1,3 ms | Parallel Seq Scan, 58 ms |
| Bir oyundaki oynama süresi | Index Scan, 0,5 ms | Parallel Seq Scan, 79 ms |
| Sorgu 6 | Index Only Scan, 378 ms | Parallel Seq Scan, 604 ms |

## Yeniden üretme

```
python demo/yedek_uret.py
```

Proje kök klasöründe, `data-gen/demo.sql`'den sonra çalıştırın (~1 dk). Betik `psql -U postgres -d game_store` ile bağlanır; hiçbir şeyi kalıcı olarak değiştirmez (denemeler ROLLBACK ile geri alınır, adım 7'nin test verisi sonunda silinir). Çıktılardaki demo hesabı durumu (ör. `demo_player`'ın bakiyesi) betiğin çalıştığı andaki durumdur; demo günü `demo.sql`'den sonra yeniden üretmek en doğrusu.
