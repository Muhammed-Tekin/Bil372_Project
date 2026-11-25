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
