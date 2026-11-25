-- Sorgu 1
-- Soru: Hangi türler en çok gelir getiriyor ve o türde oyuncu başına ne kadar oynanıyor?
--       Yalnızca 500'den fazla satışı olan türler.
-- Yapılar: genres–game_genres–products–order_items–refunds JOIN; CTE'de tür başına
--          oynama süresi (play_sessions–game_genres) ve korelasyonlu alt sorgu;
--          GROUP BY + HAVING.
-- İndeksler: ix_order_items_product (ürün → satış), ix_play_sessions_player_game.
-- Not: Gelir nettir (onaylanan iadeler düşülür). Yalnızca oyun satışları sayılır; DLC'lerin
--      türü yoktur. Birden fazla türü olan oyunun satışı her türüne sayılır.
WITH genre_play AS (
    SELECT gg.genre_id,
           count(DISTINCT s.player_id)                                AS players,
           sum(EXTRACT(EPOCH FROM (s.end_time - s.start_time))) / 60  AS minutes
      FROM play_sessions s
      JOIN game_genres gg ON gg.game_id = s.game_id
     GROUP BY gg.genre_id
)
SELECT g.name                                   AS genre,
       count(oi.item_id)                        AS units_sold,
       sum(oi.unit_price)                       AS revenue,
       round((SELECT gp.minutes / NULLIF(gp.players, 0)
                FROM genre_play gp
               WHERE gp.genre_id = g.genre_id), 1) AS avg_minutes_per_player
  FROM genres g
  JOIN game_genres gg  ON gg.genre_id = g.genre_id
  JOIN products p      ON p.product_id = gg.game_id
  JOIN order_items oi  ON oi.product_id = p.product_id
  LEFT JOIN refunds r  ON r.item_id = oi.item_id AND r.status = 'APPROVED'
 WHERE r.refund_id IS NULL
 GROUP BY g.genre_id, g.name
HAVING count(oi.item_id) > 500
 ORDER BY revenue DESC;
