-- BİL372 Dijital Oyun Mağazası
-- 07_index_benchmark.sql: indekslerin sorgu maliyetine etkisi (indeksli / indekssiz)
-- Spesifikasyon: docs/12-sql-spesifikasyonu.md, "07_index_benchmark.sql"; T-18.
--
-- Önkoşul: veri yüklü, ANALYZE yapılmış ve 05_indexes.sql çalışmış olmalı.
-- Süper kullanıcıyla (postgres) çalıştırılır: DROP INDEX tablo sahipliği ister.
-- Çalıştırma (proje kök klasöründe; çıktı dosyaya yazılır, ~2 dakika sürer):
--   psql -U postgres -d game_store -f sql/07_index_benchmark.sql -o sql/benchmark-results/sonuc.txt
--
-- Her ölçüm için:
--   1. Indeksli: 1 ısınma + 3 ölçüm (EXPLAIN ANALYZE, JSON), ortalaması alınır.
--   2. Indekssiz: alt transaction içinde DROP INDEX, 1 ısınma + 3 ölçüm, sonra hata
--      fırlatılarak alt transaction geri alınır; indeks kalıcı olarak silinmez.
-- Sonuç: özet tablo (süre, maliyet, okunan blok, plan düğümleri) ve her ölçümün
-- indeksli/indekssiz metin planı.
--
-- Seçilen işler iki türdür:
--   * Ekranlardaki tekil aramalar (bir oyuncunun siparişleri, cüzdanı vb.): indeksin
--     beklenen faydası burada görülür.
--   * Büyük analitik sorgular (06_queries.sql sorgu 1, 4, 5, 6): tablonun büyük kısmını
--     okudukları için indeksin işe yaramadığı ya da az etkilediği durumlar da raporlanır.

\set ON_ERROR_STOP on
SET search_path TO store;
SET client_min_messages TO warning;
-- View'lar app_user_id() çağırır; postgres admin sayıldığı için değerin kendisi önemsiz (K-07)
SET app.user_id = '1';

DROP TABLE IF EXISTS pg_temp.bench_runs, pg_temp.bench_plans, pg_temp.bench_params;

CREATE TEMP TABLE bench_runs (
    case_no     integer,
    label       text,
    index_name  text,
    variant     text,      -- 'indeksli' | 'indekssiz'
    run         integer,
    exec_ms     numeric,
    total_cost  numeric,
    blocks      bigint,    -- okunan + önbellekten gelen paylaşılan bloklar
    plan_nodes  text
);

CREATE TEMP TABLE bench_plans (
    case_no  integer,
    variant  text,
    plan     text
);

------------------------------------------------------------
-- Ölçüm yardımcıları
------------------------------------------------------------

-- EXPLAIN (ANALYZE, BUFFERS, FORMAT JSON) çalıştırır; süre, maliyet, blok sayısı ve
-- ilgili tablo/indeks üzerindeki plan düğümlerini döndürür.
CREATE FUNCTION pg_temp.measure(p_sql text, p_table text,
                                OUT exec_ms numeric, OUT total_cost numeric,
                                OUT blocks bigint, OUT plan_nodes text)
LANGUAGE plpgsql AS $$
DECLARE
    v jsonb;
BEGIN
    EXECUTE 'EXPLAIN (ANALYZE, BUFFERS, FORMAT JSON) ' || p_sql INTO v;
    exec_ms    := round((v -> 0 ->> 'Execution Time')::numeric, 3);
    total_cost := round((v -> 0 -> 'Plan' ->> 'Total Cost')::numeric);
    blocks     := (v -> 0 -> 'Plan' ->> 'Shared Hit Blocks')::bigint
                + (v -> 0 -> 'Plan' ->> 'Shared Read Blocks')::bigint;
    SELECT string_agg(DISTINCT node, ', ')
      INTO plan_nodes
      FROM (SELECT (n ->> 'Node Type') || COALESCE(' (' || (n ->> 'Index Name') || ')', '') AS node
              FROM jsonb_path_query(v,
                       'lax $.** ? (@."Relation Name" == $t || @."Index Name" starts with "ix_")',
                       jsonb_build_object('t', p_table)) AS n) s;
END;
$$;

-- Okunabilir metin planı
CREATE FUNCTION pg_temp.text_plan(p_sql text)
RETURNS text
LANGUAGE plpgsql AS $$
DECLARE
    r      record;
    v_plan text := '';
BEGIN
    FOR r IN EXECUTE 'EXPLAIN (ANALYZE, BUFFERS) ' || p_sql LOOP
        v_plan := v_plan || r."QUERY PLAN" || E'\n';
    END LOOP;
    RETURN v_plan;
END;
$$;

-- Bir işi indeksli ve indekssiz ölçer
CREATE FUNCTION pg_temp.bench(p_case integer, p_label text, p_index text,
                              p_table text, p_sql text, p_runs integer DEFAULT 3)
RETURNS void
LANGUAGE plpgsql AS $$
DECLARE
    m        record;
    i        integer;
    v_ms     numeric[] := '{}';
    v_cost   numeric[] := '{}';
    v_blocks bigint[]  := '{}';
    v_nodes  text[]    := '{}';
    v_plan   text;
BEGIN
    -- Indeksli
    PERFORM pg_temp.measure(p_sql, p_table);                        -- ısınma
    FOR i IN 1..p_runs LOOP
        SELECT * INTO m FROM pg_temp.measure(p_sql, p_table);
        INSERT INTO bench_runs VALUES (p_case, p_label, p_index, 'indeksli', i,
                                       m.exec_ms, m.total_cost, m.blocks, m.plan_nodes);
    END LOOP;
    INSERT INTO bench_plans VALUES (p_case, 'indeksli', pg_temp.text_plan(p_sql));

    -- Indekssiz: sonuçlar değişkenlerde tutulur, alt transaction geri alınınca kaybolmaz
    BEGIN
        EXECUTE format('DROP INDEX store.%I', p_index);
        PERFORM pg_temp.measure(p_sql, p_table);                    -- ısınma
        FOR i IN 1..p_runs LOOP
            SELECT * INTO m FROM pg_temp.measure(p_sql, p_table);
            v_ms     := v_ms || m.exec_ms;
            v_cost   := v_cost || m.total_cost;
            v_blocks := v_blocks || m.blocks;
            v_nodes  := v_nodes || m.plan_nodes;
        END LOOP;
        v_plan := pg_temp.text_plan(p_sql);
        RAISE EXCEPTION USING ERRCODE = 'ZZ998';                    -- DROP INDEX geri alınır
    EXCEPTION WHEN SQLSTATE 'ZZ998' THEN
        NULL;
    END;

    FOR i IN 1..p_runs LOOP
        INSERT INTO bench_runs VALUES (p_case, p_label, p_index, 'indekssiz', i,
                                       v_ms[i], v_cost[i], v_blocks[i], v_nodes[i]);
    END LOOP;
    INSERT INTO bench_plans VALUES (p_case, 'indekssiz', v_plan);

    IF to_regclass('store.' || p_index) IS NULL THEN
        RAISE EXCEPTION 'İndeks geri gelmedi: %', p_index;
    END IF;
END;
$$;

------------------------------------------------------------
-- Örnek değerler (veriden seçilir, her çalıştırmada aynı)
------------------------------------------------------------

CREATE TEMP TABLE bench_params AS
SELECT
    -- En çok siparişi olan oyuncu
    (SELECT buyer_id FROM orders GROUP BY buyer_id ORDER BY count(*) DESC, buyer_id LIMIT 1)       AS heavy_player,
    -- En çok ürünü olan yayıncı (satışların ~%19'u) ve ürün sayısı ortanca olan tipik yayıncı
    (SELECT publisher_id FROM products GROUP BY publisher_id ORDER BY count(*) DESC, publisher_id LIMIT 1) AS big_publisher,
    (SELECT publisher_id FROM (SELECT publisher_id, row_number() OVER (ORDER BY count(*), publisher_id) AS rn,
                                      count(*) OVER () AS n
                                 FROM products GROUP BY publisher_id) t
      WHERE rn = (n + 1) / 2)                                                                       AS typical_publisher,
    -- En çok başarım açılan oyun
    (SELECT game_id FROM player_achievements GROUP BY game_id ORDER BY count(*) DESC, game_id LIMIT 1) AS popular_game,
    -- En çok indirimi olan ürün ve o ürünün bir indiriminin ortası
    (SELECT product_id FROM discounts GROUP BY product_id ORDER BY count(*) DESC, product_id LIMIT 1) AS discounted_product;

ALTER TABLE bench_params ADD COLUMN discount_moment timestamp;
UPDATE bench_params bp
   SET discount_moment = (SELECT d.start_at + (d.end_at - d.start_at) / 2
                            FROM discounts d
                           WHERE d.product_id = bp.discounted_product
                           ORDER BY d.start_at
                           LIMIT 1);

------------------------------------------------------------
-- Ölçümler
------------------------------------------------------------

DO $bench$
DECLARE
    p        bench_params%ROWTYPE;
    v_player integer;
BEGIN
    SELECT * INTO p FROM bench_params;
    -- Değerler PERFORM'dan önce hesaplanır: PERFORM içindeki bir alt sorgu indeksi
    -- kullanırken aynı oturumda DROP INDEX yapılamaz ('used by active queries').
    SELECT player_id INTO v_player FROM play_sessions
     WHERE game_id = p.popular_game ORDER BY player_id LIMIT 1;

    -- 1. ix_play_sessions_player_game — sorgu 6 (NOT EXISTS ile oturum arama)
    PERFORM pg_temp.bench(1, 'Sorgu 6: hiç oynanmayan oyunlar', 'ix_play_sessions_player_game', 'play_sessions', $q$
        SELECT u.username, count(*) AS unplayed_count, sum(oi.unit_price) AS unplayed_value
          FROM library l
          JOIN users u        ON u.user_id = l.player_id
          JOIN products p     ON p.product_id = l.product_id
          JOIN order_items oi ON oi.item_id = l.item_id
         WHERE p.product_type = 'GAME'
           AND NOT EXISTS (SELECT 1 FROM play_sessions s
                            WHERE s.player_id = l.player_id AND s.game_id = l.product_id)
         GROUP BY u.user_id, u.username
        HAVING count(*) >= 3
         ORDER BY unplayed_count DESC, unplayed_value DESC, u.username
         LIMIT 20 $q$);

    -- 2. ix_play_sessions_player_game — bir oyuncunun bir oyundaki toplam süresi
    --    (iade uygunluğu ve değerlendirme trigger'ının yaptığı arama)
    PERFORM pg_temp.bench(2, 'Tekil: oyuncunun oyundaki süresi (iade/değerlendirme)', 'ix_play_sessions_player_game', 'play_sessions', format($q$
        SELECT sum(EXTRACT(EPOCH FROM (end_time - start_time))) / 60
          FROM play_sessions
         WHERE player_id = %s AND game_id = %s $q$,
        v_player, p.popular_game));

    -- 3. ix_play_sessions_start_time — sorgu 5 (son 6 ay; tablonun yarısından fazlası)
    PERFORM pg_temp.bench(3, 'Sorgu 5: aylık oynama (6 ay)', 'ix_play_sessions_start_time', 'play_sessions', $q$
        WITH monthly AS (
            SELECT pl.user_id AS player_id, u.username,
                   date_trunc('month', s.start_time)::date AS month,
                   round(sum(EXTRACT(EPOCH FROM (s.end_time - s.start_time))) / 60)::bigint AS minutes
              FROM players pl
              JOIN users u         ON u.user_id = pl.user_id
              JOIN play_sessions s ON s.player_id = pl.user_id
             WHERE s.start_time >= date_trunc('month', now()) - interval '6 months'
             GROUP BY pl.user_id, u.username, date_trunc('month', s.start_time)
        )
        SELECT username, month, minutes,
               LAG(minutes) OVER (PARTITION BY player_id ORDER BY month) AS prev_minutes,
               minutes - LAG(minutes) OVER (PARTITION BY player_id ORDER BY month) AS change
          FROM monthly
         ORDER BY username, month $q$);

    -- 4. ix_play_sessions_start_time — dar aralık (verinin son haftası)
    PERFORM pg_temp.bench(4, 'Dar aralık: son haftanın en çok oynanan oyunları', 'ix_play_sessions_start_time', 'play_sessions', $q$
        SELECT p.title, count(*) AS sessions,
               round(sum(EXTRACT(EPOCH FROM (s.end_time - s.start_time))) / 60) AS minutes
          FROM play_sessions s
          JOIN products p ON p.product_id = s.game_id
         WHERE s.start_time >= TIMESTAMP '2026-11-08' AND s.start_time < TIMESTAMP '2026-11-15'
         GROUP BY p.title
         ORDER BY minutes DESC
         LIMIT 10 $q$);

    -- 5. ix_orders_buyer_date — Siparişlerim ekranı
    PERFORM pg_temp.bench(5, 'Tekil: oyuncunun son 20 siparişi', 'ix_orders_buyer_date', 'orders', format($q$
        SELECT order_id, order_date, total_amount, status
          FROM orders
         WHERE buyer_id = %s
         ORDER BY order_date DESC
         LIMIT 20 $q$, p.heavy_player));

    -- 6. ix_order_items_product — tipik bir yayıncının satış raporu (v_publisher_sales)
    PERFORM pg_temp.bench(6, 'Tekil: tipik yayıncının aylık satış raporu', 'ix_order_items_product', 'order_items', format($q$
        SELECT * FROM v_publisher_sales WHERE publisher_id = %s ORDER BY month DESC, title $q$,
        p.typical_publisher));

    -- 7. ix_order_items_product — sorgu 1 (bütün satışlar; indeksin faydası beklenmez)
    PERFORM pg_temp.bench(7, 'Sorgu 1: tür bazında gelir', 'ix_order_items_product', 'order_items', $q$
        WITH genre_play AS (
            SELECT gg.genre_id, count(DISTINCT s.player_id) AS players,
                   sum(EXTRACT(EPOCH FROM (s.end_time - s.start_time))) / 60 AS minutes
              FROM play_sessions s
              JOIN game_genres gg ON gg.game_id = s.game_id
             GROUP BY gg.genre_id
        )
        SELECT g.name AS genre, count(oi.item_id) AS units_sold, sum(oi.unit_price) AS revenue,
               round((SELECT gp.minutes / NULLIF(gp.players, 0) FROM genre_play gp
                       WHERE gp.genre_id = g.genre_id), 1) AS avg_minutes_per_player
          FROM genres g
          JOIN game_genres gg ON gg.genre_id = g.genre_id
          JOIN products p     ON p.product_id = gg.game_id
          JOIN order_items oi ON oi.product_id = p.product_id
          LEFT JOIN refunds r ON r.item_id = oi.item_id AND r.status = 'APPROVED'
         WHERE r.refund_id IS NULL
         GROUP BY g.genre_id, g.name
        HAVING count(oi.item_id) > 500
         ORDER BY revenue DESC $q$);

    -- 8. ix_player_achievements_game_ach — bir oyunun başarımları ve açılma sayıları
    PERFORM pg_temp.bench(8, 'Tekil: oyunun başarım açılma sayıları', 'ix_player_achievements_game_ach', 'player_achievements', format($q$
        SELECT a.ach_no, a.name, count(pa.player_id) AS unlocked
          FROM achievements a
          LEFT JOIN player_achievements pa ON pa.game_id = a.game_id AND pa.ach_no = a.ach_no
         WHERE a.game_id = %s
         GROUP BY a.ach_no, a.name
         ORDER BY a.ach_no $q$, p.popular_game));

    -- 9. ix_player_achievements_game_ach — sorgu 4 (bütün başarımlar)
    PERFORM pg_temp.bench(9, 'Sorgu 4: en nadir başarımlar', 'ix_player_achievements_game_ach', 'player_achievements', $q$
        WITH owners AS (
            SELECT l.product_id AS game_id, count(*) AS owner_count FROM library l GROUP BY l.product_id
        )
        SELECT p.title AS game, a.name AS achievement, a.points, o.owner_count AS owners,
               count(pa.player_id) AS unlocked,
               round(100.0 * count(pa.player_id) / o.owner_count, 2) AS unlock_pct
          FROM achievements a
          JOIN products p ON p.product_id = a.game_id
          JOIN owners o   ON o.game_id = a.game_id
          JOIN player_achievements pa ON pa.game_id = a.game_id AND pa.ach_no = a.ach_no
         GROUP BY a.game_id, a.ach_no, p.title, a.name, a.points, o.owner_count
        HAVING o.owner_count >= 100
         ORDER BY unlock_pct, unlocked, game, achievement
         LIMIT 10 $q$);

    -- 10. ix_wallet_tx_player_created — Cüzdan ekranı
    PERFORM pg_temp.bench(10, 'Tekil: oyuncunun son 50 cüzdan hareketi', 'ix_wallet_tx_player_created', 'wallet_transactions', format($q$
        SELECT tx_id, created_at, tx_type, amount
          FROM wallet_transactions
         WHERE player_id = %s
         ORDER BY created_at DESC
         LIMIT 50 $q$, p.heavy_player));

    -- 11. ix_discounts_product_period — bir ürünün o anki indirimi
    --     (EXCLUDE kısıtının GiST indeksi de aynı aramayı yapabilir)
    PERFORM pg_temp.bench(11, 'Tekil: ürünün o anki indirimi', 'ix_discounts_product_period', 'discounts', format($q$
        SELECT percent, end_at
          FROM discounts
         WHERE product_id = %s
           AND start_at <= TIMESTAMP %L AND TIMESTAMP %L < end_at $q$,
        p.discounted_product, p.discount_moment, p.discount_moment));

    -- 12. ix_order_items_product — en büyük yayıncının raporu: satışların ~%19'u seçildiği
    --     için planlayıcı tabloyu sırayla okumayı seçer (seçicilik düşük)
    PERFORM pg_temp.bench(12, 'Tekil: en büyük yayıncının raporu (satışların %19''u)', 'ix_order_items_product', 'order_items', format($q$
        SELECT * FROM v_publisher_sales WHERE publisher_id = %s ORDER BY month DESC, title $q$,
        p.big_publisher));
END;
$bench$;

------------------------------------------------------------
-- Sonuçlar
------------------------------------------------------------

\echo ''
\echo '=== Ortam'
SELECT version()                          AS postgresql,
       current_setting('shared_buffers')  AS shared_buffers,
       current_setting('work_mem')        AS work_mem,
       to_char(now(), 'YYYY-MM-DD HH24:MI') AS olcum_zamani,
       (SELECT row_to_json(bench_params) FROM bench_params) AS ornek_degerler;

\echo ''
\echo '=== Özet (3 ölçümün ortalaması; süre ms, maliyet planlayıcı birimi)'
SELECT case_no                                                            AS "#",
       label                                                              AS "İş",
       index_name                                                         AS "İndeks",
       round(avg(exec_ms) FILTER (WHERE variant = 'indeksli'), 2)         AS "İndeksli ms",
       round(avg(exec_ms) FILTER (WHERE variant = 'indekssiz'), 2)        AS "İndekssiz ms",
       round(avg(exec_ms) FILTER (WHERE variant = 'indekssiz')
             / NULLIF(avg(exec_ms) FILTER (WHERE variant = 'indeksli'), 0), 1) AS "Hızlanma x",
       max(total_cost) FILTER (WHERE variant = 'indeksli')                AS "Maliyet (indeksli)",
       max(total_cost) FILTER (WHERE variant = 'indekssiz')               AS "Maliyet (indekssiz)",
       max(blocks) FILTER (WHERE variant = 'indeksli')                    AS "Blok (indeksli)",
       max(blocks) FILTER (WHERE variant = 'indekssiz')                   AS "Blok (indekssiz)",
       max(plan_nodes) FILTER (WHERE variant = 'indeksli')                AS "Plan (indeksli)",
       max(plan_nodes) FILTER (WHERE variant = 'indekssiz')               AS "Plan (indekssiz)"
  FROM bench_runs
 GROUP BY case_no, label, index_name
 ORDER BY case_no;

\echo ''
\echo '=== Tek tek ölçümler'
SELECT case_no AS "#", variant, run, exec_ms, total_cost, blocks
  FROM bench_runs
 ORDER BY case_no, variant, run;

\echo ''
\echo '=== Planlar (her işin indeksli ve indekssiz son çalıştırması)'
\pset format unaligned
\pset tuples_only on
SELECT E'\n----- #' || case_no || ' ' || variant || E' -----\n' || plan
  FROM bench_plans
 ORDER BY case_no, variant;
\pset tuples_only off
\pset format aligned
