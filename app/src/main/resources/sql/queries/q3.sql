-- Sorgu 3
-- Soru: İndirimler satışı artırıyor mu? İndirimden önceki 7 gün ile indirim süresindeki
--       günlük ortalama satış, indirim oranı aralıklarına göre.
-- Yapılar: CTE'de değerlendirilebilir indirimler (discounts–products JOIN; önceki 7 günde
--          başka indirim olmadığını NOT EXISTS alt sorgusuyla kontrol); ikinci CTE'de
--          order_items–orders JOIN ve FILTER'lı sayımlar; dışarıda GROUP BY.
-- İndeksler: ix_order_items_product, ix_discounts_product_period (NOT EXISTS).
-- Not: Bitmiş indirimler ve indirimden 7 gün önce çıkmış ürünler değerlendirilir.
WITH windows AS (
    SELECT d.discount_id,
           d.product_id,
           d.percent,
           d.start_at,
           d.end_at,
           EXTRACT(EPOCH FROM (d.end_at - d.start_at)) / 86400 AS days
      FROM discounts d
      JOIN products p ON p.product_id = d.product_id
     WHERE d.end_at <= now()
       AND p.release_date <= (d.start_at - interval '7 days')::date
       AND NOT EXISTS (
           SELECT 1
             FROM discounts d2
            WHERE d2.product_id = d.product_id
              AND d2.discount_id <> d.discount_id
              AND d2.start_at < d.start_at
              AND d2.end_at > d.start_at - interval '7 days'
       )
),
sales AS (
    SELECT w.discount_id,
           count(*) FILTER (WHERE o.order_date <  w.start_at) AS before_count,
           count(*) FILTER (WHERE o.order_date >= w.start_at) AS during_count
      FROM windows w
      JOIN order_items oi ON oi.product_id = w.product_id
      JOIN orders o       ON o.order_id = oi.order_id
     WHERE o.order_date >= w.start_at - interval '7 days'
       AND o.order_date <  w.end_at
     GROUP BY w.discount_id
)
SELECT CASE
           WHEN w.percent < 25 THEN '%10–24'
           WHEN w.percent < 50 THEN '%25–49'
           ELSE '%50–75'
       END                                                         AS discount_band,
       count(*)                                                    AS discounts,
       round(sum(COALESCE(s.before_count, 0))::numeric / (7 * count(*)), 3) AS daily_before,
       round(sum(COALESCE(s.during_count, 0)) / sum(w.days), 3)    AS daily_during,
       round(100 * ((sum(COALESCE(s.during_count, 0)) / sum(w.days))
                    / NULLIF(sum(COALESCE(s.before_count, 0))::numeric / (7 * count(*)), 0)
                    - 1), 1)                                       AS change_pct
  FROM windows w
  LEFT JOIN sales s ON s.discount_id = w.discount_id
 GROUP BY 1
 ORDER BY min(w.percent);
