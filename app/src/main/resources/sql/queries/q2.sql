-- Sorgu 2
-- Soru: Her yayıncının son 12 ayda en çok gelir getiren 3 oyunu.
-- Yapılar: CTE'de oyun başına net gelir (order_items–orders–products–refunds JOIN,
--          GROUP BY); ikinci CTE'de RANK() OVER (PARTITION BY publisher_id ORDER BY revenue DESC);
--          dışarıda publishers JOIN ve rank <= 3.
-- İndeksler: orders tarih filtresi; ix_order_items_product.
-- Not: RANK eşit gelirde aynı sırayı verir; bir yayıncıdan 3'ten fazla satır gelebilir.
WITH game_revenue AS (
    SELECT p.publisher_id,
           p.product_id,
           p.title,
           count(*)            AS units_sold,
           sum(oi.unit_price)  AS revenue
      FROM order_items oi
      JOIN orders   o ON o.order_id = oi.order_id
      JOIN products p ON p.product_id = oi.product_id
      LEFT JOIN refunds r ON r.item_id = oi.item_id AND r.status = 'APPROVED'
     WHERE o.order_date >= now() - interval '12 months'
       AND p.product_type = 'GAME'
       AND r.refund_id IS NULL
     GROUP BY p.publisher_id, p.product_id, p.title
),
ranked AS (
    SELECT gr.*,
           RANK() OVER (PARTITION BY gr.publisher_id ORDER BY gr.revenue DESC) AS rnk
      FROM game_revenue gr
)
SELECT pub.company_name,
       r.title,
       r.units_sold,
       r.revenue,
       r.rnk          AS rank
  FROM ranked r
  JOIN publishers pub ON pub.user_id = r.publisher_id
 WHERE r.rnk <= 3
 ORDER BY pub.company_name, r.rnk, r.title;
