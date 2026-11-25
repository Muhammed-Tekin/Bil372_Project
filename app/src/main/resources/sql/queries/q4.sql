-- Sorgu 4
-- Soru: Sahiplerinin en azının açabildiği 10 başarım (en nadir başarımlar).
-- Yapılar: CTE'de oyun başına sahip sayısı (library, GROUP BY); achievements–products–
--          player_achievements JOIN; GROUP BY + HAVING (en az 100 sahibi olan oyunlar).
-- İndeksler: ix_player_achievements_game_ach.
-- Not: Oran, oyuna sahip olanların (oynamamış olanlar dahil) yüzde kaçının başarımı
--      açtığıdır. Yalnızca en az bir kez açılmış başarımlar listelenir; hiç açılmamışlar
--      (oran 0) listenin tamamını kaplıyor ve bilgi vermiyordu.
WITH owners AS (
    SELECT l.product_id AS game_id,
           count(*)     AS owner_count
      FROM library l
     GROUP BY l.product_id
)
SELECT p.title                                                    AS game,
       a.name                                                     AS achievement,
       a.points,
       o.owner_count                                              AS owners,
       count(pa.player_id)                                        AS unlocked,
       round(100.0 * count(pa.player_id) / o.owner_count, 2)      AS unlock_pct
  FROM achievements a
  JOIN products p ON p.product_id = a.game_id
  JOIN owners o   ON o.game_id = a.game_id
  JOIN player_achievements pa ON pa.game_id = a.game_id AND pa.ach_no = a.ach_no
 GROUP BY a.game_id, a.ach_no, p.title, a.name, a.points, o.owner_count
HAVING o.owner_count >= 100
 ORDER BY unlock_pct, unlocked, game, achievement
 LIMIT 10;
