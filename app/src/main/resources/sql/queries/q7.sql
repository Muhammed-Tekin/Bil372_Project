-- Sorgu 7
-- Soru: Ülkesinin ortalamasından fazla harcayan oyuncular ve en çok oynadıkları tür.
-- Yapılar: CTE'de net harcama (wallet_transactions: harcamalar eksi iadeler);
--          korelasyonlu alt sorgu (oyuncunun ülkesinin ortalaması; country_avg CTE'sinden);
--          play_sessions–game_genres–genres JOIN ve ROW_NUMBER() ile en çok oynanan tür.
-- İndeksler: ix_wallet_tx_player_created, ix_play_sessions_player_game.
-- Not: Birden fazla türü olan oyunun süresi her türüne sayılır.
-- Performans notu: Korelasyonlu alt sorgu ilk sürümde doğrudan spending CTE'sinin
--      ortalamasını alıyordu; her oyuncu için 20.000 satır tarandığı için sorgu ~19 sn
--      sürdü. Ülke ortalamaları country_avg CTE'sinde bir kez hesaplanır, alt sorgu yine
--      oyuncunun ülkesine bağlıdır (korelasyonlu) ama 7 satırlık tabloyu tarar.
WITH spending AS (
    SELECT pl.user_id                           AS player_id,
           u.username,
           u.country,
           -sum(w.amount)                       AS spent
      FROM players pl
      JOIN users u                ON u.user_id = pl.user_id
      JOIN wallet_transactions w  ON w.player_id = pl.user_id
     WHERE w.tx_type IN ('PURCHASE', 'REFUND')
     GROUP BY pl.user_id, u.username, u.country
),
country_avg AS (
    SELECT country, avg(spent) AS avg_spent
      FROM spending
     GROUP BY country
),
genre_minutes AS (
    SELECT s.player_id,
           g.name                               AS genre,
           sum(EXTRACT(EPOCH FROM (s.end_time - s.start_time))) / 60 AS minutes,
           ROW_NUMBER() OVER (PARTITION BY s.player_id
                              ORDER BY sum(EXTRACT(EPOCH FROM (s.end_time - s.start_time))) DESC,
                                       g.name) AS rn
      FROM play_sessions s
      JOIN game_genres gg ON gg.game_id = s.game_id
      JOIN genres g       ON g.genre_id = gg.genre_id
     GROUP BY s.player_id, g.name
)
SELECT sp.username,
       sp.country,
       sp.spent,
       round((SELECT ca.avg_spent
                FROM country_avg ca
               WHERE ca.country = sp.country), 2) AS country_avg,
       gm.genre                                   AS top_genre
  FROM spending sp
  LEFT JOIN genre_minutes gm ON gm.player_id = sp.player_id AND gm.rn = 1
 WHERE sp.spent > (SELECT ca.avg_spent
                     FROM country_avg ca
                    WHERE ca.country = sp.country)
 ORDER BY sp.spent DESC, sp.username
 LIMIT 50;
