-- BİL372 Dijital Oyun Mağazası
-- 03_views.sql: mağaza, yayıncı raporu, profil, oyuncu arama ve iade uygunluğu view'ları
-- Çalışma sırası: 01_schema.sql'den sonra, 04_functions.sql'den önce.
-- Spesifikasyon: docs/12-sql-spesifikasyonu.md, "03_views.sql" bölümü.
--
-- Notlar:
-- * View'lar tablo sahibine aittir ve security_invoker kullanmaz; rollerin alttaki
--   tablolara yetkisi gerekmez.
-- * v_publisher_sales, v_player_profile ve v_refund_eligibility oturumdaki kullanıcıyı
--   app_user_id() ile öğrenir. View oluşturulurken fonksiyonun var olması gerektiği için
--   app_user_id() bu dosyada tanımlanır (04_functions.sql'den önce çalışır).
-- * Admin kontrolü pg_has_role(current_user, 'admin_role', 'MEMBER') ile yapılır.
--   Filtreler CASE ile yazılır: önce admin kontrolü yapılır, app_user_id() yalnızca
--   admin olmayanlar için çağrılır. OR'un hangi tarafının önce çalışacağı garanti
--   olmadığından, app.user_id ayarlanmamış bir admin bağlantısı GS010 alabiliyordu (K-07).
--   admin_role, 02_roles.sql ile oluşturulur; o çalışmadan bu üç view sorgulanırsa
--   "role does not exist" hatası alınır.

SET search_path TO store;

------------------------------------------------------------
-- Oturumdaki kullanıcı
------------------------------------------------------------

-- app.user_id oturum değişkenini integer olarak döndürür; yoksa GS010 (NOT_AUTHORIZED)
CREATE OR REPLACE FUNCTION app_user_id()
RETURNS integer
LANGUAGE plpgsql
STABLE
AS $$
DECLARE
    v_setting text := current_setting('app.user_id', true);
BEGIN
    IF v_setting IS NULL OR btrim(v_setting) = '' THEN
        RAISE EXCEPTION 'Oturumda kullanıcı yok (app.user_id ayarlanmamış)'
            USING ERRCODE = 'GS010';
    END IF;
    RETURN v_setting::integer;
END;
$$;

------------------------------------------------------------
-- v_catalog — mağaza ekranı
------------------------------------------------------------

CREATE OR REPLACE VIEW v_catalog AS
SELECT
    p.product_id,
    p.title,
    p.description,
    p.product_type,
    p.release_date,
    p.age_rating,
    p.publisher_id,
    pub.company_name                                   AS publisher_name,
    d.base_game_id,
    p.base_price,
    COALESCE(ad.percent, 0)::smallint                  AS discount_pct,
    -- Türetilmiş nitelik: ödenen fiyat kuralı (indirim yoksa taban fiyat)
    CASE
        WHEN ad.percent IS NULL THEN p.base_price
        ELSE round(p.base_price * (100 - ad.percent) / 100.0, 2)
    END                                                AS current_price,
    ad.end_at                                          AS discount_ends_at,
    -- DLC için ana oyunun türleri
    (SELECT string_agg(g.name, ', ' ORDER BY g.name)
       FROM game_genres gg
       JOIN genres g ON g.genre_id = gg.genre_id
      WHERE gg.game_id = COALESCE(d.base_game_id, p.product_id)) AS genres,
    COALESCE(rv.review_count, 0)                       AS review_count,
    -- Türetilmiş nitelik: tavsiye oranı (0–1); değerlendirme yoksa NULL
    rv.recommend_ratio
FROM products p
JOIN publishers pub ON pub.user_id = p.publisher_id
LEFT JOIN dlcs d    ON d.product_id = p.product_id
-- EXCLUDE kısıtı sayesinde en fazla bir aktif indirim olur
LEFT JOIN discounts ad
       ON ad.product_id = p.product_id
      AND ad.start_at <= now()
      AND now() < ad.end_at
LEFT JOIN (
    SELECT game_id,
           count(*)                                          AS review_count,
           round(avg(CASE WHEN recommended THEN 1 ELSE 0 END), 2) AS recommend_ratio
      FROM reviews
     GROUP BY game_id
) rv ON rv.game_id = p.product_id
WHERE p.is_listed;

------------------------------------------------------------
-- v_publisher_sales — yayıncı raporları (ay ve ürün bazında)
------------------------------------------------------------

CREATE OR REPLACE VIEW v_publisher_sales AS
SELECT
    p.publisher_id,
    p.product_id,
    p.title,
    date_trunc('month', o.order_date)::date            AS month,
    count(*)                                           AS units_sold,
    sum(oi.unit_price)                                 AS gross_revenue,
    count(r.refund_id)                                 AS refund_count,
    COALESCE(sum(r.amount), 0)                         AS refunded_amount,
    sum(oi.unit_price) - COALESCE(sum(r.amount), 0)    AS net_revenue,
    -- İndirim etkisi (FR-16): indirimle satılan adet ve geliri (T, 28 Kasım).
    -- Sütunlar sona eklendi; CREATE OR REPLACE VIEW yalnızca sona eklemeye izin verir.
    count(*) FILTER (WHERE oi.discount_pct > 0)        AS discounted_units,
    COALESCE(sum(oi.unit_price) FILTER (WHERE oi.discount_pct > 0), 0) AS discounted_revenue
FROM order_items oi
JOIN orders   o ON o.order_id = oi.order_id
JOIN products p ON p.product_id = oi.product_id
-- refunds.item_id UNIQUE olduğu için bu birleştirme satırları çoğaltmaz
LEFT JOIN refunds r
       ON r.item_id = oi.item_id
      AND r.status = 'APPROVED'
WHERE CASE WHEN pg_has_role(current_user, 'admin_role', 'MEMBER') THEN true
           ELSE p.publisher_id = app_user_id() END
GROUP BY p.publisher_id, p.product_id, p.title, date_trunc('month', o.order_date)::date;

------------------------------------------------------------
-- v_player_profile — profil ekranı
------------------------------------------------------------

CREATE OR REPLACE VIEW v_player_profile AS
SELECT
    pl.user_id                                         AS player_id,
    u.username,
    u.country,
    -- Türetilmiş nitelik: yaş
    date_part('year', age(u.birth_date))::integer      AS age,
    pl.wallet_balance,
    pl.level,
    (SELECT count(*)
       FROM library l
       JOIN products p ON p.product_id = l.product_id
      WHERE l.player_id = pl.user_id
        AND p.product_type = 'GAME')                   AS game_count,
    -- Türetilmiş nitelik: oturum sürelerinin (duration) toplamı, dakika
    (SELECT COALESCE(round(sum(EXTRACT(EPOCH FROM (s.end_time - s.start_time))) / 60), 0)::bigint
       FROM play_sessions s
      WHERE s.player_id = pl.user_id)                  AS total_play_minutes,
    (SELECT count(*)
       FROM player_achievements pa
      WHERE pa.player_id = pl.user_id)                 AS achievement_count,
    (SELECT COALESCE(sum(a.points), 0)
       FROM player_achievements pa
       JOIN achievements a
         ON a.game_id = pa.game_id AND a.ach_no = pa.ach_no
      WHERE pa.player_id = pl.user_id)                 AS achievement_points,
    (SELECT count(*)
       FROM friendships f
      WHERE f.status = 'ACCEPTED'
        AND pl.user_id IN (f.user_a, f.user_b))        AS friend_count,
    (SELECT count(*)
       FROM reviews r
      WHERE r.player_id = pl.user_id)                  AS review_count
FROM players pl
JOIN users u ON u.user_id = pl.user_id
-- Bakiye kişisel bilgi: oyuncu yalnızca kendi satırını görür, admin hepsini
WHERE CASE WHEN pg_has_role(current_user, 'admin_role', 'MEMBER') THEN true
           ELSE pl.user_id = app_user_id() END;

------------------------------------------------------------
-- v_player_directory — arkadaş arama
------------------------------------------------------------

CREATE OR REPLACE VIEW v_player_directory AS
SELECT
    pl.user_id AS player_id,
    u.username,
    u.country
FROM players pl
JOIN users u ON u.user_id = pl.user_id
WHERE u.is_active;

------------------------------------------------------------
-- v_refund_eligibility_all — filtresiz iade uygunluğu (iç view, K-03)
------------------------------------------------------------
-- request_refund ve process_refund bu view'ı kullanır. Fonksiyonlar SECURITY DEFINER
-- olduğu için içlerinde current_user fonksiyon sahibidir; filtreli view'ı
-- kullansalardı, sahip süper kullanıcı değilse admin onayında hiçbir satır görünmez ve
-- uygun talepler GS007 ile reddedilirdi. Bu view'a giriş rollerine yetki verilmez
-- (02_roles.sql yalnızca admin_role'e bütün tablo ve view'larda SELECT verir).

CREATE OR REPLACE VIEW v_refund_eligibility_all AS
SELECT
    x.*,
    (x.owned
     AND x.play_minutes < 120
     AND x.order_date > now() - interval '14 days'
     AND (x.refund_status IS NULL OR x.refund_status = 'PENDING')) AS is_eligible
FROM (
    SELECT
        oi.item_id,
        oi.order_id,
        o.buyer_id,
        oi.recipient_id,
        oi.product_id,
        p.title,
        p.product_type,
        oi.unit_price                                  AS paid_amount,
        o.order_date,
        (CURRENT_DATE - o.order_date::date)            AS days_since_purchase,
        -- Oyun: alıcının o oyundaki oturumları.
        -- DLC: alıcının ana oyundaki, DLC'yi edindikten sonraki oturumları.
        -- Oynama süresi her zaman alıcınındır (hediyede de, BR-18).
        (SELECT COALESCE(round(sum(EXTRACT(EPOCH FROM (s.end_time - s.start_time))) / 60), 0)::integer
           FROM play_sessions s
          WHERE s.player_id = oi.recipient_id
            AND s.game_id = COALESCE(d.base_game_id, oi.product_id)
            AND (d.product_id IS NULL
                 OR s.start_time >= COALESCE(l.acquired_at, o.order_date))) AS play_minutes,
        (l.player_id IS NOT NULL)                      AS owned,
        r.refund_id,
        r.status                                       AS refund_status
    FROM order_items oi
    JOIN orders   o ON o.order_id = oi.order_id
    JOIN products p ON p.product_id = oi.product_id
    LEFT JOIN dlcs d    ON d.product_id = oi.product_id
    LEFT JOIN library l ON l.player_id = oi.recipient_id
                       AND l.product_id = oi.product_id
    LEFT JOIN refunds r ON r.item_id = oi.item_id
) x;

------------------------------------------------------------
-- v_refund_eligibility — iade ekranları (her sipariş kalemi için bir satır)
------------------------------------------------------------

CREATE OR REPLACE VIEW v_refund_eligibility AS
SELECT *
  FROM v_refund_eligibility_all
 -- Oyuncu yalnızca ödediği kalemleri görür, admin hepsini
 WHERE CASE WHEN pg_has_role(current_user, 'admin_role', 'MEMBER') THEN true
            ELSE buyer_id = app_user_id() END;

------------------------------------------------------------
-- v_achievement_stats — başarım nadirliği (S-11; M, 28 Kasım)
------------------------------------------------------------
-- Başarımlarım ekranındaki nadirlik yüzdesi bütün oyuncuların açtığı başarımları
-- saymayı gerektirir; RLS oyuncuya yalnızca kendi kayıtlarını gösterdiği için bu sayım
-- tablo sahibine ait bu view'da yapılır. Yalnızca toplam sayıları içerir, kişisel veri
-- içermez; bu yüzden filtre yoktur. Oran, oyuna sahip olanların yüzdesidir (sorgu 4 ile
-- aynı tanım). Ekran tek oyun için sorgular (WHERE game_id = ?); filtre CTE'lerin içine
-- iner ve indeksle çalışır.

CREATE OR REPLACE VIEW v_achievement_stats AS
WITH owners AS (
    SELECT product_id AS game_id, count(*) AS owner_count
      FROM library
     GROUP BY product_id
),
unlocks AS (
    SELECT game_id, ach_no, count(*) AS unlocked
      FROM player_achievements
     GROUP BY game_id, ach_no
)
SELECT a.game_id,
       a.ach_no,
       a.name,
       a.description,
       a.points,
       COALESCE(o.owner_count, 0)                                 AS owners,
       COALESCE(u.unlocked, 0)                                    AS unlocked,
       CASE WHEN o.owner_count > 0
            THEN round(100.0 * COALESCE(u.unlocked, 0) / o.owner_count, 2)
       END                                                        AS unlock_pct
  FROM achievements a
  LEFT JOIN owners  o ON o.game_id = a.game_id
  LEFT JOIN unlocks u ON u.game_id = a.game_id AND u.ach_no = a.ach_no;

------------------------------------------------------------
-- v_library — kütüphane ekranı (S-12; T, 28 Kasım)
------------------------------------------------------------
-- Oyuncu products tablosunu okuyamaz; v_catalog ise yalnızca mağazadaki ürünleri
-- gösterir. Mağazadan kaldırılmış (is_listed = false) ama oyuncunun sahip olduğu ürünlerin
-- adı bu yüzden ancak tablo sahibine ait bir view'dan gelir. Her kütüphane satırı için bir
-- satır; oyuncu yalnızca kendi kütüphanesini, admin hepsini görür (filtre K-07'deki gibi
-- CASE ile). Ekran sorgusu kullanıcı koşulunu yine açıkça yazar (WHERE player_id =
-- app_user_id()); koşul ix_play_sessions_player_game indeksine iner.
-- play_minutes ve last_played yalnızca oyunlar için dolar (oturumlar oyuna yazılır);
-- DLC'de 0 ve NULL'dır.

CREATE OR REPLACE VIEW v_library AS
SELECT
    l.player_id,
    l.product_id,
    p.title,
    p.product_type,
    d.base_game_id,
    bp.title                                           AS base_game_title,
    l.acquired_at,
    l.source,
    p.is_listed,
    COALESCE(s.play_minutes, 0)::bigint                AS play_minutes,
    s.last_played
FROM library l
JOIN products p        ON p.product_id = l.product_id
LEFT JOIN dlcs d       ON d.product_id = l.product_id
LEFT JOIN products bp  ON bp.product_id = d.base_game_id
LEFT JOIN LATERAL (
    SELECT round(sum(EXTRACT(EPOCH FROM (ps.end_time - ps.start_time))) / 60) AS play_minutes,
           max(ps.end_time)                                                   AS last_played
      FROM play_sessions ps
     WHERE ps.player_id = l.player_id
       AND ps.game_id = l.product_id
) s ON true
WHERE CASE WHEN pg_has_role(current_user, 'admin_role', 'MEMBER') THEN true
           ELSE l.player_id = app_user_id() END;
