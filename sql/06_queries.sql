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
