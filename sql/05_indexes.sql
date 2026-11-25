-- BİL372 Dijital Oyun Mağazası
-- 05_indexes.sql: performans indeksleri
-- Spesifikasyon: docs/12-sql-spesifikasyonu.md, "05_indexes.sql".
--
-- Çalışma sırası: veri yüklendikten ve ANALYZE yapıldıktan sonra (TK-11).
-- Adlandırma: ix_<tablo>_<sütunlar>. Hepsi B-tree.
-- Öncesi/sonrası ölçümü 07_index_benchmark.sql'dedir; bu dosya tekrar
-- çalıştırılabilir (IF NOT EXISTS).

SET search_path TO store;

-- İade uygunluğu (v_refund_eligibility), değerlendirme trigger'ı, friend_library, sorgu 5, 6.
-- play_sessions'taki bileşik FK (player_id, game_id) için PostgreSQL kendiliğinden
-- indeks oluşturmaz; bu indeks aynı zamanda iade sonrası CASCADE silmeyi hızlandırır.
CREATE INDEX IF NOT EXISTS ix_play_sessions_player_game
    ON play_sessions (player_id, game_id);

-- Sorgu 5: tarih aralığına göre aylık oynama süresi
CREATE INDEX IF NOT EXISTS ix_play_sessions_start_time
    ON play_sessions (start_time);

-- Siparişlerim ekranı ve sorgu 7: bir oyuncunun siparişleri tarih sırasıyla
CREATE INDEX IF NOT EXISTS ix_orders_buyer_date
    ON orders (buyer_id, order_date);

-- v_publisher_sales, sorgu 1, 2, 3: bir ürünün satışları
CREATE INDEX IF NOT EXISTS ix_order_items_product
    ON order_items (product_id);

-- Sorgu 4 ve başarım nadirlik yüzdesi: bir başarımı açan oyuncular
CREATE INDEX IF NOT EXISTS ix_player_achievements_game_ach
    ON player_achievements (game_id, ach_no);

-- Cüzdan ekranı: bir oyuncunun hareketleri tarih sırasıyla
CREATE INDEX IF NOT EXISTS ix_wallet_tx_player_created
    ON wallet_transactions (player_id, created_at);

-- v_catalog ve sorgu 3: bir ürünün belirli andaki indirimi.
-- Not: discounts üzerindeki EXCLUDE kısıtı (product_id, tsrange) için zaten bir GiST
-- indeksi var; bu B-tree'nin ek fark yaratıp yaratmadığı 07_index_benchmark.sql'de ölçülür.
CREATE INDEX IF NOT EXISTS ix_discounts_product_period
    ON discounts (product_id, start_at, end_at);

ANALYZE play_sessions;
ANALYZE orders;
ANALYZE order_items;
ANALYZE player_achievements;
ANALYZE wallet_transactions;
ANALYZE discounts;
