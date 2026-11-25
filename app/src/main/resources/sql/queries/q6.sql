-- Sorgu 6
-- Soru: Satın alıp (veya hediye alıp) hiç oynamadığı oyun sayısı en yüksek oyuncular.
-- Yapılar: library–users–products–order_items JOIN; NOT EXISTS alt sorgusu
--          (oturumu olmayan oyunlar); GROUP BY + HAVING (en az 3 oynanmamış oyun).
-- İndeks: ix_play_sessions_player_game (NOT EXISTS içindeki arama).
SELECT u.username,
       count(*)           AS unplayed_count,
       sum(oi.unit_price) AS unplayed_value
  FROM library l
  JOIN users u        ON u.user_id = l.player_id
  JOIN products p     ON p.product_id = l.product_id
  JOIN order_items oi ON oi.item_id = l.item_id
 WHERE p.product_type = 'GAME'
   AND NOT EXISTS (
       SELECT 1
         FROM play_sessions s
        WHERE s.player_id = l.player_id
          AND s.game_id = l.product_id
   )
 GROUP BY u.user_id, u.username
HAVING count(*) >= 3
 ORDER BY unplayed_count DESC, unplayed_value DESC, u.username
 LIMIT 20;
