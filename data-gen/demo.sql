-- BİL372 Dijital Oyun Mağazası
-- data-gen/demo.sql: demo hesapları ve demo senaryosunun gerektirdiği güncel tarihli veri
-- Spesifikasyon: docs/13-veri-uretimi.md "demo.sql"; senaryo: docs/08-demo-senaryosu.md
--
-- Önkoşul: load.sql çalışmış olmalı. Süper kullanıcıyla çalıştırılır.
-- Çalıştırma (proje kök klasöründe; parola load.sql'dekiyle aynı olabilir):
--   psql -U postgres -d game_store -v ON_ERROR_STOP=1 -v demo_pw=PAROLA -f data-gen/demo.sql
--
-- Tekrar çalıştırılabilir: önce önceki demo verisini siler, sonra her şeyi now()'a göre
-- yeniden kurar. Demo gününden önce bir kez daha çalıştırın ki tarihler güncel olsun
-- (iade 14 gün, indirim süresi now()'a bağlı).
--
-- Hazırlanan durum (docs/08 adım numaralarıyla):
--   demo_player   300 TL bakiye.
--                 Sahip: "Yıldız Avcıları" (40 gün önce, ~5 saat oynanmış, 3 başarım, değerlendirme).
--                 Sahip: "Demir Kale Taktikleri" (3 gün önce, 30 dk oynanmış) + BEKLEYEN iade talebi (adım 8).
--                 Satın alabilir: "Sessiz Orman" (%30 indirimde, 175 TL) ve
--                 "Yıldız Avcıları: Kayıp Gezegen" DLC'si (100 TL) → 275 TL (adım 6).
--                 Sepete eklenince hata: zaten sahip olunan "Yıldız Avcıları" (GS002, adım 5)
--                 ve ana oyunu olmayan "Sessiz Orman: Gece Modu" DLC'si (GS003).
--                 Siparişleri olduğu için silinemez (RESTRICT, adım 12).
--                 İstek listesi: "Sessiz Orman" (indirimde).
--   demo_friend   demo_player'ın arkadaşı; 60 gün önce demo_player'dan "Yıldız Avcıları" hediye almış.
--   demo_publisher "Demo Oyun Stüdyosu": 3 oyun + 2 DLC, biri indirimde; 5 alıcının son 4 aydaki
--                 satışları (adım 9: yalnızca kendi ürünleri ve satışları).
--   demo_admin    demo_player'ın bekleyen iade talebini görür ve onaylar (adım 8).
--   demo_buyer1–5 Yayıncının satışları için alıcılar.
--
-- Not: Ürün adları üretilen veride de geçebilir (ör. "Sessiz Orman"); demo ürünleri her zaman
-- "Demo Oyun Stüdyosu" yayıncısıyla birlikte aranmalıdır.

\set ON_ERROR_STOP on
\if :{?demo_pw}
\else
    \echo 'demo_pw verilmedi. Örnek: psql ... -v demo_pw=PAROLA -f data-gen/demo.sql'
    \quit
\endif

SET search_path TO store;
SET client_min_messages TO warning;

BEGIN;

-- Parola hash'i DO bloklarından okunabilsin diye oturum değişkenine konur
-- (psql değişkenleri $$ içinde açılmaz)
SELECT set_config('demo.password_hash', store.crypt(:'demo_pw', store.gen_salt('bf', 8)), true) AS demo_hash \gset

------------------------------------------------------------
-- 1. Önceki demo verisini sil
------------------------------------------------------------

DO $$
DECLARE
    v_users    integer[];
    v_products integer[];
BEGIN
    SELECT array_agg(user_id) INTO v_users FROM users WHERE username LIKE 'demo\_%';
    SELECT array_agg(product_id) INTO v_products FROM products WHERE publisher_id = ANY (v_users);
    IF v_users IS NULL THEN
        RETURN;
    END IF;
    v_products := COALESCE(v_products, '{}');

    DELETE FROM refunds
     WHERE item_id IN (SELECT oi.item_id FROM order_items oi JOIN orders o USING (order_id)
                        WHERE o.buyer_id = ANY (v_users) OR oi.recipient_id = ANY (v_users)
                           OR oi.product_id = ANY (v_products));
    DELETE FROM wallet_transactions WHERE player_id = ANY (v_users);
    DELETE FROM library WHERE player_id = ANY (v_users) OR product_id = ANY (v_products);
    DELETE FROM reviews WHERE player_id = ANY (v_users) OR game_id = ANY (v_products);
    DELETE FROM orders WHERE buyer_id = ANY (v_users);                 -- kalemler CASCADE
    DELETE FROM products WHERE product_id = ANY (v_products) AND product_type = 'DLC';
    DELETE FROM products WHERE product_id = ANY (v_products);         -- oyunlar, indirimler, başarımlar CASCADE
    DELETE FROM users WHERE user_id = ANY (v_users);                   -- players/publishers/admins, arkadaşlıklar, istek listesi CASCADE
END;
$$;

------------------------------------------------------------
-- 2. Yardımcılar (yalnızca bu oturumda)
------------------------------------------------------------

CREATE FUNCTION pg_temp.add_user(p_username text, p_type text, p_created timestamp)
RETURNS integer LANGUAGE sql AS $$
    INSERT INTO store.users (username, email, password_hash, country, birth_date, created_at, user_type)
    VALUES (p_username, p_username || '@demo.local', current_setting('demo.password_hash'),
            'TR', DATE '2000-01-01', p_created, p_type)
    RETURNING user_id;
$$;

CREATE FUNCTION pg_temp.deposit(p_player integer, p_amount numeric, p_at timestamp)
RETURNS void LANGUAGE sql AS $$
    UPDATE store.players SET wallet_balance = wallet_balance + p_amount WHERE user_id = p_player;
    INSERT INTO store.wallet_transactions (player_id, order_id, amount, tx_type, created_at)
    VALUES (p_player, NULL, p_amount, 'DEPOSIT', p_at);
$$;

-- Geçmiş tarihli tek kalemli sipariş: purchase_item/finalize_order ile aynı kurallar
-- (o anki indirim, kütüphane satırı, tek PURCHASE hareketi). Bakiye yetmezse önce yükleme.
CREATE FUNCTION pg_temp.buy(p_buyer integer, p_product integer, p_recipient integer, p_at timestamp)
RETURNS integer LANGUAGE plpgsql AS $$
DECLARE
    v_pct     smallint;
    v_price   numeric(8,2);
    v_balance numeric(10,2);
    v_order   integer;
    v_item    integer;
BEGIN
    SELECT COALESCE((SELECT d.percent FROM store.discounts d
                      WHERE d.product_id = p_product AND d.start_at <= p_at AND p_at < d.end_at), 0)
      INTO v_pct;
    SELECT CASE WHEN v_pct = 0 THEN base_price
                ELSE round(base_price * (100 - v_pct) / 100.0, 2) END
      INTO v_price
      FROM store.products WHERE product_id = p_product;

    SELECT wallet_balance INTO v_balance FROM store.players WHERE user_id = p_buyer;
    IF v_balance < v_price THEN
        PERFORM pg_temp.deposit(p_buyer, ceil((v_price - v_balance) / 100) * 100,
                                p_at - interval '10 minutes');
    END IF;

    INSERT INTO store.orders (buyer_id, order_date, total_amount, status)
    VALUES (p_buyer, p_at, v_price, 'COMPLETED') RETURNING order_id INTO v_order;
    INSERT INTO store.order_items (order_id, product_id, recipient_id, unit_price, discount_pct)
    VALUES (v_order, p_product, p_recipient, v_price, v_pct) RETURNING item_id INTO v_item;
    INSERT INTO store.library (player_id, product_id, item_id, acquired_at, source)
    VALUES (p_recipient, p_product, v_item, p_at,
            CASE WHEN p_recipient = p_buyer THEN 'PURCHASE' ELSE 'GIFT' END);
    IF v_price > 0 THEN
        UPDATE store.players SET wallet_balance = wallet_balance - v_price WHERE user_id = p_buyer;
        INSERT INTO store.wallet_transactions (player_id, order_id, amount, tx_type, created_at)
        VALUES (p_buyer, v_order, -v_price, 'PURCHASE', p_at);
    END IF;
    RETURN v_item;
END;
$$;

CREATE FUNCTION pg_temp.play(p_player integer, p_game integer, p_start timestamp, p_minutes integer)
RETURNS void LANGUAGE sql AS $$
    INSERT INTO store.play_sessions (player_id, game_id, start_time, end_time)
    VALUES (p_player, p_game, p_start, p_start + make_interval(mins => p_minutes));
$$;

------------------------------------------------------------
-- 3. Demo verisi
------------------------------------------------------------

DO $$
DECLARE
    t          timestamp := date_trunc('minute', now()::timestamp);
    v_player   integer;
    v_friend   integer;
    v_pub      integer;
    v_admin    integer;
    v_buyers   integer[] := '{}';
    g_stars    integer;   -- Yıldız Avcıları
    g_forest   integer;   -- Sessiz Orman (indirimde)
    g_castle   integer;   -- Demir Kale Taktikleri
    d_planet   integer;   -- Yıldız Avcıları: Kayıp Gezegen (DLC)
    d_night    integer;   -- Sessiz Orman: Gece Modu (DLC)
    v_item     integer;
    i          integer;
BEGIN
    -- Hesaplar
    v_player := pg_temp.add_user('demo_player',    'PLAYER',    t - interval '120 days');
    v_friend := pg_temp.add_user('demo_friend',    'PLAYER',    t - interval '120 days');
    v_pub    := pg_temp.add_user('demo_publisher', 'PUBLISHER', t - interval '200 days');
    v_admin  := pg_temp.add_user('demo_admin',     'ADMIN',     t - interval '300 days');
    INSERT INTO players (user_id, wallet_balance, level) VALUES (v_player, 0, 12), (v_friend, 0, 5);
    INSERT INTO publishers (user_id, company_name, tax_no, website)
    VALUES (v_pub, 'Demo Oyun Stüdyosu', '9999999999', 'https://demo.local');
    INSERT INTO admins (user_id, permission_level) VALUES (v_admin, 3);
    FOR i IN 1..5 LOOP
        v_buyers := v_buyers || pg_temp.add_user('demo_buyer' || i, 'PLAYER', t - interval '150 days');
        INSERT INTO players (user_id, wallet_balance) VALUES (v_buyers[i], 0);
    END LOOP;

    INSERT INTO friendships (user_a, user_b, requester_id, status, since)
    VALUES (LEAST(v_player, v_friend), GREATEST(v_player, v_friend), v_player, 'ACCEPTED',
            t - interval '100 days');

    -- Ürünler: 3 oyun + 2 DLC
    INSERT INTO products (publisher_id, title, description, base_price, release_date, age_rating, product_type)
    VALUES (v_pub, 'Yıldız Avcıları', 'Uzayda geçen aksiyon-macera oyunu.', 400, (t - interval '180 days')::date, 12, 'GAME')
    RETURNING product_id INTO g_stars;
    INSERT INTO products (publisher_id, title, description, base_price, release_date, age_rating, product_type)
    VALUES (v_pub, 'Sessiz Orman', 'Atmosferik bir korku oyunu.', 250, (t - interval '150 days')::date, 16, 'GAME')
    RETURNING product_id INTO g_forest;
    INSERT INTO products (publisher_id, title, description, base_price, release_date, age_rating, product_type)
    VALUES (v_pub, 'Demir Kale Taktikleri', 'Sıra tabanlı strateji oyunu.', 150, (t - interval '120 days')::date, 7, 'GAME')
    RETURNING product_id INTO g_castle;
    INSERT INTO products (publisher_id, title, description, base_price, release_date, age_rating, product_type)
    VALUES (v_pub, 'Yıldız Avcıları: Kayıp Gezegen', 'Yeni gezegen ve 5 görev.', 100, (t - interval '90 days')::date, 12, 'DLC')
    RETURNING product_id INTO d_planet;
    INSERT INTO products (publisher_id, title, description, base_price, release_date, age_rating, product_type)
    VALUES (v_pub, 'Sessiz Orman: Gece Modu', 'Daha zorlu gece modu.', 60, (t - interval '60 days')::date, 16, 'DLC')
    RETURNING product_id INTO d_night;

    INSERT INTO games (product_id, developer, min_ram_gb, storage_gb) VALUES
        (g_stars, 'Demo Oyun Stüdyosu', 8, 45),
        (g_forest, 'Demo Oyun Stüdyosu', 8, 30),
        (g_castle, 'Demo Oyun Stüdyosu', 4, 12);
    INSERT INTO dlcs (product_id, base_game_id) VALUES (d_planet, g_stars), (d_night, g_forest);
    INSERT INTO game_genres (game_id, genre_id)
    SELECT x.game_id, g.genre_id
      FROM (VALUES (g_stars, 'Aksiyon'), (g_stars, 'Macera'), (g_forest, 'Korku'),
                   (g_castle, 'Strateji')) AS x(game_id, genre)
      JOIN genres g ON g.name = x.genre;
    INSERT INTO game_languages (game_id, language_code)
    SELECT g, l FROM unnest(ARRAY[g_stars, g_forest, g_castle]) g, unnest(ARRAY['tr', 'en']) l;

    INSERT INTO achievements (game_id, ach_no, name, description, points) VALUES
        (g_stars, 1, 'İlk Uçuş',        'İlk görevi tamamla.', 10),
        (g_stars, 2, 'Avcı',            '100 düşman yen.', 25),
        (g_stars, 3, 'Kâşif',           'Bütün gezegenleri ziyaret et.', 50),
        (g_stars, 4, 'Usta Pilot',      'Hiç hasar almadan bölüm bitir.', 75),
        (g_stars, 5, 'Efsane',          'Oyunu en zor seviyede bitir.', 100),
        (g_castle, 1, 'İlk Zafer',      'İlk savaşı kazan.', 10),
        (g_castle, 2, 'Kale Ustası',    '10 kale fethet.', 50);

    -- Geçmiş indirim (satış grafiği için) ve ŞU AN geçerli indirim (adım 6: 250 → 175 TL)
    INSERT INTO discounts (product_id, percent, start_at, end_at) VALUES
        (g_stars,  25, t - interval '75 days', t - interval '68 days'),
        (g_forest, 30, t - interval '2 days',  t + interval '7 days');

    -- Yayıncının satışları: 5 alıcı, son 4 ay
    FOR i IN 1..5 LOOP
        PERFORM pg_temp.buy(v_buyers[i], g_stars, v_buyers[i], t - make_interval(days => 110 - i * 9));
        IF i <= 3 THEN
            PERFORM pg_temp.buy(v_buyers[i], d_planet, v_buyers[i], t - make_interval(days => 50 - i * 7));
        END IF;
        IF i >= 2 THEN
            PERFORM pg_temp.buy(v_buyers[i], g_forest, v_buyers[i], t - make_interval(days => 95 - i * 11));
        END IF;
        IF i = 4 THEN
            PERFORM pg_temp.buy(v_buyers[i], d_night, v_buyers[i], t - make_interval(days => 20));
        END IF;
        IF i IN (1, 5) THEN
            PERFORM pg_temp.buy(v_buyers[i], g_castle, v_buyers[i], t - make_interval(days => 30 + i));
        END IF;
        PERFORM pg_temp.play(v_buyers[i], g_stars, t - make_interval(days => 100 - i * 9), 90 + i * 10);
    END LOOP;

    -- demo_player ve demo_friend
    PERFORM pg_temp.deposit(v_player, 1000, t - interval '70 days');
    PERFORM pg_temp.deposit(v_friend, 100,  t - interval '70 days');
    -- 60 gün önce demo_friend'e hediye (hediye alıcısı)
    PERFORM pg_temp.buy(v_player, g_stars, v_friend, t - interval '60 days');
    -- 40 gün önce kendine aynı oyun; ~5 saat oynanmış, 3 başarım, değerlendirme
    PERFORM pg_temp.buy(v_player, g_stars, v_player, t - interval '40 days');
    PERFORM pg_temp.play(v_player, g_stars, t - interval '39 days', 95);
    PERFORM pg_temp.play(v_player, g_stars, t - interval '30 days', 80);
    PERFORM pg_temp.play(v_player, g_stars, t - interval '12 days', 125);
    INSERT INTO player_achievements (player_id, game_id, ach_no, unlocked_at) VALUES
        (v_player, g_stars, 1, t - interval '39 days' + interval '20 minutes'),
        (v_player, g_stars, 2, t - interval '30 days' + interval '50 minutes'),
        (v_player, g_stars, 3, t - interval '12 days' + interval '100 minutes');
    INSERT INTO reviews (player_id, game_id, recommended, body, created_at)
    VALUES (v_player, g_stars, true, 'Hikâyesi ve atmosferi harika.', t - interval '11 days');

    -- 3 gün önce "Demir Kale Taktikleri"; 30 dk oynanmış; dün iade talebi (adım 8)
    v_item := pg_temp.buy(v_player, g_castle, v_player, t - interval '3 days');
    PERFORM pg_temp.play(v_player, g_castle, t - interval '3 days' + interval '1 hour', 30);
    INSERT INTO refunds (item_id, requested_at, status, reason, amount)
    VALUES (v_item, t - interval '1 day', 'PENDING', 'Beklediğim gibi çıkmadı.',
            (SELECT unit_price FROM order_items WHERE item_id = v_item));

    -- Bakiyeyi 300 TL'ye tamamla (1000 - 400 - 400 - 150 = 50; +250)
    PERFORM pg_temp.deposit(v_player, 250, t - interval '1 day');

    INSERT INTO wishlist (player_id, product_id, added_at) VALUES (v_player, g_forest, t - interval '20 days');
END;
$$;

------------------------------------------------------------
-- 4. Kontrol: demo için gereken her şey hazır mı?
------------------------------------------------------------

SET app.user_id = '0';   -- view'lar için (postgres admin sayılır)

WITH ids AS (
    SELECT (SELECT user_id FROM users WHERE username = 'demo_player')    AS player,
           (SELECT user_id FROM users WHERE username = 'demo_friend')    AS friend,
           (SELECT user_id FROM users WHERE username = 'demo_publisher') AS pub
),
checks(no, kontrol, ok) AS (
    SELECT 1, 'demo_player bakiyesi 300 TL',
           (SELECT wallet_balance = 300 FROM players, ids WHERE user_id = ids.player)
    UNION ALL
    SELECT 2, 'Demo hesaplarında bakiye = hareketlerin toplamı (T-15)',
           NOT EXISTS (SELECT 1 FROM players p JOIN users u ON u.user_id = p.user_id
                        WHERE u.username LIKE 'demo\_%'
                          AND p.wallet_balance <> (SELECT COALESCE(sum(amount), 0)
                                                     FROM wallet_transactions w
                                                    WHERE w.player_id = p.user_id))
    UNION ALL
    SELECT 3, 'Bekleyen iade talebi uygun görünüyor (adım 8)',
           (SELECT bool_and(e.is_eligible) FROM v_refund_eligibility e, ids
             WHERE e.buyer_id = ids.player AND e.refund_status = 'PENDING')
    UNION ALL
    SELECT 4, '"Sessiz Orman" şu an indirimde: 175 TL (adım 6)',
           (SELECT current_price = 175 FROM v_catalog c, ids
             WHERE c.publisher_id = ids.pub AND c.title = 'Sessiz Orman')
    UNION ALL
    SELECT 5, 'Sessiz Orman + Kayıp Gezegen (275 TL) bakiyeye sığıyor (adım 6)',
           (SELECT sum(current_price) <= 300 FROM v_catalog c, ids
             WHERE c.publisher_id = ids.pub
               AND c.title IN ('Sessiz Orman', 'Yıldız Avcıları: Kayıp Gezegen'))
    UNION ALL
    SELECT 6, 'demo_player "Yıldız Avcıları"na sahip (adım 5: GS002)',
           EXISTS (SELECT 1 FROM library l JOIN products p USING (product_id), ids
                    WHERE l.player_id = ids.player AND p.publisher_id = ids.pub
                      AND p.title = 'Yıldız Avcıları')
    UNION ALL
    SELECT 7, '"Gece Modu" DLC''sinin ana oyunu demo_player''da yok (GS003)',
           NOT EXISTS (SELECT 1 FROM library l JOIN products p USING (product_id), ids
                        WHERE l.player_id = ids.player AND p.publisher_id = ids.pub
                          AND p.title = 'Sessiz Orman')
    UNION ALL
    SELECT 8, 'demo_friend kabul edilmiş arkadaş ve hediye almış',
           EXISTS (SELECT 1 FROM library l, ids WHERE l.player_id = ids.friend AND l.source = 'GIFT')
    UNION ALL
    SELECT 9, 'demo_publisher: 5 ürün, son 4 ayda satış var (adım 9)',
           (SELECT count(*) = 5 FROM products, ids WHERE publisher_id = ids.pub)
           AND EXISTS (SELECT 1 FROM v_publisher_sales s, ids
                        WHERE s.publisher_id = ids.pub AND s.month >= date_trunc('month', now()) - interval '4 months')
    UNION ALL
    SELECT 10, 'demo_player siparişli: silinemez (adım 12, RESTRICT)',
           EXISTS (SELECT 1 FROM orders, ids WHERE buyer_id = ids.player)
)
SELECT no, CASE WHEN ok THEN 'HAZIR' ELSE 'EKSİK' END AS durum, kontrol
  FROM checks
 ORDER BY no;

COMMIT;
