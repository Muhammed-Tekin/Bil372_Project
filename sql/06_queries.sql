-- BİL372 Dijital Oyun Mağazası
-- 06_queries.sql: 7 analitik sorgu
-- Spesifikasyon: docs/12-sql-spesifikasyonu.md, "06_queries.sql" ve S-04.
--
-- Her sorgu en az 3 tablolu JOIN, bir alt sorgu veya CTE ve GROUP BY/HAVING ya da
-- window fonksiyonu içerir. Sorgular uygulamada da kullanıldığı için her biri ayrıca
-- app/src/main/resources/sql/queries/qN.sql dosyasına aynen kopyalanır.
--
-- Dosya iki bölümdür; her üye yalnızca kendi bölümünü değiştirir:
--   Bölüm 1 (M): sorgu 1–4
--   Bölüm 2 (T): sorgu 5–7

SET search_path TO store;

------------------------------------------------------------
-- BÖLÜM 1 (M): sorgu 1–4
------------------------------------------------------------

-- Sorgu 1–4 buraya gelecek.


------------------------------------------------------------
-- BÖLÜM 2 (T): sorgu 5–7
------------------------------------------------------------

-- Sorgu 5
-- Soru: Oyuncuların son 6 aydaki aylık oynama süresi ve önceki aya göre değişimi.
-- Yapılar: CTE'de aylık toplam (players–users–play_sessions JOIN, GROUP BY);
--          dışarıda LAG() OVER (PARTITION BY player_id ORDER BY month) window fonksiyonu.
-- İndeks: ix_play_sessions_start_time (tarih aralığı filtresi).
-- Not: Bir oyuncunun hiç oynamadığı ay satır olarak çıkmaz; prev_minutes, oynadığı
--      bir önceki aya aittir.
WITH monthly AS (
    SELECT pl.user_id                                   AS player_id,
           u.username,
           date_trunc('month', s.start_time)::date      AS month,
           round(sum(EXTRACT(EPOCH FROM (s.end_time - s.start_time))) / 60)::bigint AS minutes
      FROM players pl
      JOIN users u          ON u.user_id = pl.user_id
      JOIN play_sessions s  ON s.player_id = pl.user_id
     WHERE s.start_time >= date_trunc('month', now()) - interval '6 months'
     GROUP BY pl.user_id, u.username, date_trunc('month', s.start_time)
)
SELECT username,
       month,
       minutes,
       LAG(minutes) OVER (PARTITION BY player_id ORDER BY month)            AS prev_minutes,
       minutes - LAG(minutes) OVER (PARTITION BY player_id ORDER BY month)  AS change
  FROM monthly
 ORDER BY username, month;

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
