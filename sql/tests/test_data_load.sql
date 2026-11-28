-- BİL372 Dijital Oyun Mağazası
-- tests/test_data_load.sql: yüklenen sentetik verinin iş kurallarına uyup uymadığını kontrol eder.
-- (docs/07-test-plani.md: T-15 ve docs/13 "Kontrol" bölümü; adım 1–9'un ürettiği tablolar)
--
-- Önkoşul: data-gen/load.sql çalışmış olmalı. demo.sql'den sonra da çalıştırılabilir:
-- demo hesaplarının (username 'demo_' ile başlar) güncel tarihli verisi kontrol 19'da
-- hariç tutulur, diğer kontroller demo verisine de uygulanır.
-- Çalıştırma (proje kök klasöründe):
--   psql -U postgres -d game_store -f sql/tests/test_data_load.sql
--
-- Her kontrol kuralı bozan satır sayısını sayar; "GEÇTİ" için 0 olmalı.
-- Veritabanında hiçbir şey değiştirmez.

SET search_path TO store;

WITH checks(no, kontrol, ihlal) AS (
    -- T-15: bakiye = cüzdan hareketlerinin toplamı
    SELECT 1, 'T-15 bakiye = hareketlerin toplamı', count(*)
      FROM players p
      LEFT JOIN (SELECT player_id, sum(amount) AS s FROM wallet_transactions GROUP BY player_id) w
             ON w.player_id = p.user_id
     WHERE p.wallet_balance <> COALESCE(w.s, 0)

    -- Bakiye hiçbir anda negatif olmamış (hareketlerin zaman sırasıyla birikimli toplamı)
    UNION ALL
    SELECT 2, 'Bakiye hiçbir anda negatif değil', count(*)
      FROM (SELECT sum(amount) OVER (PARTITION BY player_id ORDER BY created_at, tx_id) AS running
              FROM wallet_transactions) t
     WHERE running < 0

    -- Her siparişin bir PURCHASE hareketi var ve tutarı sipariş toplamının eksisi
    UNION ALL
    SELECT 3, 'Her siparişe bir PURCHASE hareketi', count(*)
      FROM orders o
      LEFT JOIN wallet_transactions w ON w.order_id = o.order_id AND w.tx_type = 'PURCHASE'
     WHERE w.tx_id IS NULL OR w.amount <> -o.total_amount OR w.player_id <> o.buyer_id

    -- Sipariş toplamı = kalem fiyatlarının toplamı
    UNION ALL
    SELECT 4, 'Sipariş toplamı = kalemlerin toplamı', count(*)
      FROM orders o
      JOIN (SELECT order_id, sum(unit_price) AS s FROM order_items GROUP BY order_id) i
        ON i.order_id = o.order_id
     WHERE i.s <> o.total_amount

    -- Kalem fiyatı sipariş anındaki indirim kuralına uyuyor (v_catalog ile aynı formül)
    UNION ALL
    SELECT 5, 'Kalem fiyatı ve indirim oranı doğru', count(*)
      FROM order_items oi
      JOIN orders   o ON o.order_id = oi.order_id
      JOIN products p ON p.product_id = oi.product_id
      LEFT JOIN discounts d ON d.product_id = oi.product_id
                           AND d.start_at <= o.order_date AND o.order_date < d.end_at
     WHERE oi.discount_pct <> COALESCE(d.percent, 0)
        OR oi.unit_price <> CASE WHEN d.percent IS NULL THEN p.base_price
                                 ELSE round(p.base_price * (100 - d.percent) / 100.0, 2) END

    -- Hediye alıcısı sipariş tarihinden önce kabul edilmiş arkadaş (BR-16)
    UNION ALL
    SELECT 6, 'Hediye yalnızca arkadaşa', count(*)
      FROM order_items oi
      JOIN orders o ON o.order_id = oi.order_id
     WHERE oi.recipient_id <> o.buyer_id
       AND NOT EXISTS (
           SELECT 1 FROM friendships f
            WHERE f.status = 'ACCEPTED' AND f.since < o.order_date
              AND f.user_a = LEAST(o.buyer_id, oi.recipient_id)
              AND f.user_b = GREATEST(o.buyer_id, oi.recipient_id))

    -- DLC alınırken ana oyun alıcıda vardı (BR-03): ana oyun aynı anda veya önce edinilmiş
    UNION ALL
    SELECT 7, 'DLC için ana oyun önceden sahipliği', count(*)
      FROM order_items oi
      JOIN orders o ON o.order_id = oi.order_id
      JOIN dlcs   d ON d.product_id = oi.product_id
     WHERE NOT EXISTS (
           SELECT 1 FROM order_items oi2
             JOIN orders o2 ON o2.order_id = oi2.order_id
            WHERE oi2.recipient_id = oi.recipient_id AND oi2.product_id = d.base_game_id
              AND o2.order_date <= o.order_date)
       AND NOT EXISTS (
           SELECT 1 FROM library l
            WHERE l.player_id = oi.recipient_id AND l.product_id = d.base_game_id
              AND l.source = 'FREE' AND l.acquired_at <= o.order_date)

    -- Ürün sipariş anında yayınlanmıştı
    UNION ALL
    SELECT 8, 'Ürün çıkış tarihinden sonra satıldı', count(*)
      FROM order_items oi
      JOIN orders   o ON o.order_id = oi.order_id
      JOIN products p ON p.product_id = oi.product_id
     WHERE p.release_date > o.order_date::date

    -- Onaylanan iadelerin ürünleri alıcının kütüphanesinde yok (BR-14, BR-18)
    UNION ALL
    SELECT 9, 'Onaylanan iade kütüphanede yok', count(*)
      FROM refunds r
      JOIN order_items oi ON oi.item_id = r.item_id
      JOIN library l ON l.player_id = oi.recipient_id AND l.product_id = oi.product_id
     WHERE r.status = 'APPROVED'

    -- İade edilmemiş her kalemin kütüphane satırı var
    UNION ALL
    SELECT 10, 'İade edilmemiş kalemler kütüphanede', count(*)
      FROM order_items oi
      LEFT JOIN refunds r ON r.item_id = oi.item_id AND r.status = 'APPROVED'
      LEFT JOIN library l ON l.item_id = oi.item_id
     WHERE r.refund_id IS NULL AND l.player_id IS NULL

    -- Onaylanan her iadenin ödeyene REFUND hareketi var
    UNION ALL
    SELECT 11, 'Onaylanan iadeye REFUND hareketi', count(*)
      FROM refunds r
      JOIN order_items oi ON oi.item_id = r.item_id
      JOIN orders o ON o.order_id = oi.order_id
     WHERE r.status = 'APPROVED' AND r.amount > 0
       AND NOT EXISTS (SELECT 1 FROM wallet_transactions w
                        WHERE w.tx_type = 'REFUND' AND w.order_id = o.order_id
                          AND w.player_id = o.buyer_id AND w.amount = r.amount)

    -- REFUND hareketi sayısı = onaylanan ücretli iade sayısı
    UNION ALL
    SELECT 12, 'REFUND sayısı = onaylı iade sayısı',
           abs((SELECT count(*) FROM wallet_transactions WHERE tx_type = 'REFUND')
             - (SELECT count(*) FROM refunds WHERE status = 'APPROVED' AND amount > 0))

    -- Sipariş durumu onaylanan iadelerle tutarlı
    UNION ALL
    SELECT 13, 'Sipariş durumu doğru', count(*)
      FROM orders o
      JOIN (SELECT oi.order_id, count(*) AS n,
                   count(r.refund_id) FILTER (WHERE r.status = 'APPROVED') AS approved
              FROM order_items oi LEFT JOIN refunds r ON r.item_id = oi.item_id
             GROUP BY oi.order_id) x ON x.order_id = o.order_id
     WHERE o.status <> CASE WHEN x.approved = 0 THEN 'COMPLETED'
                            WHEN x.approved = x.n THEN 'REFUNDED'
                            ELSE 'PARTIALLY_REFUNDED' END

    -- İade talebi siparişten sonraki 14 gün içinde; tutar kalem fiyatı
    UNION ALL
    SELECT 14, 'İade talebi 14 gün içinde, tutar doğru', count(*)
      FROM refunds r
      JOIN order_items oi ON oi.item_id = r.item_id
      JOIN orders o ON o.order_id = oi.order_id
     WHERE r.requested_at <= o.order_date
        OR r.requested_at > o.order_date + interval '14 days'
        OR r.amount <> oi.unit_price

    -- Onaylanan oyun iadesinde alıcıda o oyunun DLC'si kalmadı (BR-17)
    UNION ALL
    SELECT 15, 'İade edilen oyunun DLC''si kütüphanede yok', count(*)
      FROM refunds r
      JOIN order_items oi ON oi.item_id = r.item_id
      JOIN dlcs d ON d.base_game_id = oi.product_id
      JOIN library l ON l.player_id = oi.recipient_id AND l.product_id = d.product_id
     WHERE r.status = 'APPROVED'

    -- Kütüphane edinme tarihi kullanıcının kayıt tarihinden sonra
    UNION ALL
    SELECT 16, 'Edinme tarihi kayıttan sonra', count(*)
      FROM library l JOIN users u ON u.user_id = l.player_id
     WHERE l.acquired_at < u.created_at

    -- Arkadaşlık tarihi iki kullanıcının da kayıt tarihinden sonra
    UNION ALL
    SELECT 17, 'Arkadaşlık kayıttan sonra', count(*)
      FROM friendships f
      JOIN users a ON a.user_id = f.user_a
      JOIN users b ON b.user_id = f.user_b
     WHERE f.since < a.created_at OR f.since < b.created_at

    -- DLC'nin çıkış tarihi ana oyundan sonra
    UNION ALL
    SELECT 18, 'DLC ana oyundan sonra çıktı', count(*)
      FROM dlcs d
      JOIN products g ON g.product_id = d.base_game_id
      JOIN products x ON x.product_id = d.product_id
     WHERE x.release_date <= g.release_date

    -- Siparişlerin hepsi REFERENCE_NOW (2026-11-15) öncesinde.
    -- demo.sql'in demo hesapları güncel tarihli veri eklediği için hariç tutulur (K-09)
    UNION ALL
    SELECT 19, 'Tarihler 2024-01-01 ile 2026-11-15 arasında', count(*)
      FROM orders o
      JOIN users u ON u.user_id = o.buyer_id
     WHERE (o.order_date < '2024-01-01' OR o.order_date >= '2026-11-15')
       AND u.username NOT LIKE 'demo\_%'
)
SELECT no, kontrol, ihlal, CASE WHEN ihlal = 0 THEN 'GEÇTİ' ELSE 'KALDI' END AS sonuc
  FROM checks
 ORDER BY no;

-- Bilgi: dağılımlar (hedefler docs/13)
SELECT status, count(*), round(100.0 * count(*) / sum(count(*)) OVER (), 1) AS yuzde
  FROM refunds GROUP BY status ORDER BY status;
SELECT tx_type, count(*) FROM wallet_transactions GROUP BY tx_type ORDER BY tx_type;
SELECT round(100.0 * count(*) FILTER (WHERE oi.recipient_id <> o.buyer_id) / count(*), 1) AS hediye_yuzdesi,
       round(count(*)::numeric / count(DISTINCT oi.order_id), 2) AS siparis_basina_kalem
  FROM order_items oi JOIN orders o ON o.order_id = oi.order_id;
