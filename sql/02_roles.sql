-- BİL372 Dijital Oyun Mağazası
-- 02_roles.sql: roller, GRANT/REVOKE ve Row Level Security politikaları
-- Çalışma sırası: 01_schema.sql, 03_views.sql ve 04_functions.sql'den SONRA
-- (view ve fonksiyonlara yetki verdiği için). Süper kullanıcı (postgres) ile çalıştırılır.
-- Spesifikasyon: docs/12-sql-spesifikasyonu.md, "02_roles.sql" bölümü.
--
-- Notlar:
-- * Roller veritabanına değil sunucuya aittir; DROP SCHEMA store onları silmez.
--   Betik tekrar çalıştırılabilir: roller varsa yeniden oluşturulmaz, yetkiler
--   önce geri alınıp sonra yeniden verilir.
-- * Giriş rolleri parolasız oluşturulur. Parolalar elle verilir (README):
--     ALTER ROLE app_player PASSWORD '...';
-- * Tablo sahibi (postgres) ve SECURITY DEFINER fonksiyonlar RLS'den etkilenmez.
--   View'lar tablo sahibine ait olduğu için onlar da RLS'den etkilenmez; view'lardaki
--   kullanıcı filtresi view'ın içinde yapılır (03_views.sql).

SET search_path TO store;

------------------------------------------------------------
-- 1. Roller
------------------------------------------------------------

DO $$
DECLARE
    v_role text;
BEGIN
    FOREACH v_role IN ARRAY ARRAY['player_role', 'publisher_role', 'admin_role'] LOOP
        IF NOT EXISTS (SELECT 1 FROM pg_roles WHERE rolname = v_role) THEN
            EXECUTE format('CREATE ROLE %I NOLOGIN', v_role);
        END IF;
    END LOOP;

    FOREACH v_role IN ARRAY ARRAY['app_auth', 'app_player', 'app_publisher', 'app_admin'] LOOP
        IF NOT EXISTS (SELECT 1 FROM pg_roles WHERE rolname = v_role) THEN
            EXECUTE format('CREATE ROLE %I LOGIN', v_role);
        END IF;
    END LOOP;
END;
$$;

GRANT player_role    TO app_player;
GRANT publisher_role TO app_publisher;
GRANT admin_role     TO app_admin;

------------------------------------------------------------
-- 2. Varsayılan yetkileri kapat
------------------------------------------------------------

-- PostgreSQL yeni tablolara PUBLIC için yetki vermez, ama yeni fonksiyonlara
-- PUBLIC için EXECUTE verir. refund_to_wallet gibi yardımcı fonksiyonlar herkese
-- açık kalırsa herhangi bir giriş rolü kendine para yükleyebilir. Bu yüzden önce
-- her şey kapatılır, sonra yalnızca gerekenler açılır.
REVOKE ALL     ON ALL TABLES    IN SCHEMA store FROM PUBLIC;
REVOKE ALL     ON ALL SEQUENCES IN SCHEMA store FROM PUBLIC;
REVOKE EXECUTE ON ALL FUNCTIONS IN SCHEMA store FROM PUBLIC;

-- Bu betikten sonra oluşturulacak fonksiyonlar da varsayılan olarak kapalı gelsin
ALTER DEFAULT PRIVILEGES IN SCHEMA store REVOKE EXECUTE ON FUNCTIONS FROM PUBLIC;

-- Tekrar çalıştırmada eski yetkileri temizle
REVOKE ALL     ON ALL TABLES    IN SCHEMA store FROM player_role, publisher_role, admin_role, app_auth;
REVOKE ALL     ON ALL SEQUENCES IN SCHEMA store FROM player_role, publisher_role, admin_role, app_auth;
REVOKE EXECUTE ON ALL FUNCTIONS IN SCHEMA store FROM player_role, publisher_role, admin_role, app_auth;

GRANT USAGE ON SCHEMA store TO player_role, publisher_role, admin_role, app_auth;

------------------------------------------------------------
-- 3. Yetkiler
------------------------------------------------------------

-- app_auth: yalnızca kimlik doğrulama
GRANT EXECUTE ON FUNCTION authenticate(text, text) TO app_auth;

-- Bütün uygulama rolleri: view'lar ve politikalar app_user_id() çağırır;
-- view içindeki fonksiyonlar çağıranın yetkisiyle çalıştığı için EXECUTE gerekir.
GRANT EXECUTE ON FUNCTION app_user_id() TO player_role, publisher_role, admin_role;
-- Ayarlar ekranı (FR-21): herkes yalnızca kendi parolasını değiştirir (app_user_id)
GRANT EXECUTE ON FUNCTION change_password(text, text) TO player_role, publisher_role, admin_role;

-- player_role -------------------------------------------------------------
GRANT SELECT ON v_catalog, v_player_profile, v_player_directory, v_refund_eligibility,
                v_achievement_stats, v_library,
                genres, game_genres, game_languages, achievements, reviews
             TO player_role;

-- Kendi satırları (RLS ile sınırlanır)
GRANT SELECT ON library, wishlist, friendships, player_achievements, play_sessions,
                orders, order_items, wallet_transactions
             TO player_role;

GRANT INSERT, UPDATE, DELETE ON reviews, wishlist TO player_role;
-- Arkadaşlıkta yalnızca durum değiştirilebilir (kabul); taraflar ve isteği gönderen değişmez
GRANT INSERT, DELETE ON friendships TO player_role;
GRANT UPDATE (status) ON friendships TO player_role;
GRANT USAGE ON SEQUENCE reviews_review_id_seq TO player_role;

GRANT EXECUTE ON FUNCTION
    create_order(),
    purchase_item(integer, integer, integer),
    finalize_order(integer),
    request_refund(integer, text),
    deposit(numeric),
    record_session(integer, timestamp, timestamp),
    friend_library(integer)
TO player_role;

-- Ara rapordaki REVOKE'lar: oyuncu bakiyesini, siparişini ve kütüphanesini doğrudan
-- değiştiremez. Yukarıdaki REVOKE ALL zaten kapatıyor; okunurluk için açıkça yazıldı.
REVOKE UPDATE ON players FROM player_role;
REVOKE INSERT, UPDATE, DELETE ON orders, order_items, library, wallet_transactions FROM player_role;

-- publisher_role ----------------------------------------------------------
GRANT SELECT ON v_publisher_sales, genres TO publisher_role;

-- Kendi ürünleri ve bağlı kayıtlar (RLS ile sınırlanır)
GRANT SELECT, INSERT, UPDATE ON products, games, dlcs, discounts, achievements,
                                game_languages, game_genres
                             TO publisher_role;
GRANT DELETE ON discounts, game_languages, game_genres TO publisher_role;
GRANT USAGE ON SEQUENCE products_product_id_seq, discounts_discount_id_seq TO publisher_role;

-- Ara rapordaki REVOKE'lar: yayıncı sipariş ve cüzdan tablolarına erişemez
REVOKE ALL ON orders, order_items, wallet_transactions, players FROM publisher_role;

-- admin_role --------------------------------------------------------------
GRANT SELECT ON ALL TABLES IN SCHEMA store TO admin_role;   -- view'lar dahil
GRANT UPDATE (is_active) ON users TO admin_role;
GRANT INSERT ON users, publishers TO admin_role;
GRANT USAGE ON SEQUENCE users_user_id_seq TO admin_role;
GRANT EXECUTE ON FUNCTION process_refund(integer, boolean) TO admin_role;
GRANT EXECUTE ON FUNCTION create_publisher(text, text, text, text, date, text, text, text) TO admin_role;

------------------------------------------------------------
-- 4. Row Level Security
------------------------------------------------------------

-- Tekrar çalıştırılabilmesi için her politika önce silinir.
-- Kural: publisher_role ve player_role yalnızca kendi satırlarını görür;
-- admin_role her şeyi görür.

DO $$
DECLARE
    v_table text;
BEGIN
    FOREACH v_table IN ARRAY ARRAY[
        'products', 'games', 'dlcs', 'discounts', 'achievements', 'game_languages',
        'game_genres', 'library', 'wishlist', 'player_achievements', 'play_sessions',
        'wallet_transactions', 'orders', 'order_items', 'friendships', 'reviews'
    ] LOOP
        EXECUTE format('ALTER TABLE store.%I ENABLE ROW LEVEL SECURITY', v_table);
        EXECUTE format('DROP POLICY IF EXISTS admin_all ON store.%I', v_table);
        EXECUTE format('CREATE POLICY admin_all ON store.%I FOR ALL TO admin_role '
                       'USING (true) WITH CHECK (true)', v_table);
    END LOOP;
END;
$$;

-- Katalog: yayıncı yalnızca kendi ürünleri --------------------------------

DROP POLICY IF EXISTS publisher_own ON products;
CREATE POLICY publisher_own ON products FOR ALL TO publisher_role
    USING (publisher_id = app_user_id())
    WITH CHECK (publisher_id = app_user_id());

DROP POLICY IF EXISTS publisher_own ON games;
CREATE POLICY publisher_own ON games FOR ALL TO publisher_role
    USING (EXISTS (SELECT 1 FROM products p
                    WHERE p.product_id = games.product_id
                      AND p.publisher_id = app_user_id()))
    WITH CHECK (EXISTS (SELECT 1 FROM products p
                         WHERE p.product_id = games.product_id
                           AND p.publisher_id = app_user_id()));

-- DLC hem yayıncının kendi ürünü olmalı hem de kendi oyununa bağlanmalı
DROP POLICY IF EXISTS publisher_own ON dlcs;
CREATE POLICY publisher_own ON dlcs FOR ALL TO publisher_role
    USING (EXISTS (SELECT 1 FROM products p
                    WHERE p.product_id = dlcs.product_id
                      AND p.publisher_id = app_user_id()))
    WITH CHECK (EXISTS (SELECT 1 FROM products p
                         WHERE p.product_id = dlcs.product_id
                           AND p.publisher_id = app_user_id())
            AND EXISTS (SELECT 1 FROM products g
                         WHERE g.product_id = dlcs.base_game_id
                           AND g.publisher_id = app_user_id()));

DROP POLICY IF EXISTS publisher_own ON discounts;
CREATE POLICY publisher_own ON discounts FOR ALL TO publisher_role
    USING (EXISTS (SELECT 1 FROM products p
                    WHERE p.product_id = discounts.product_id
                      AND p.publisher_id = app_user_id()))
    WITH CHECK (EXISTS (SELECT 1 FROM products p
                         WHERE p.product_id = discounts.product_id
                           AND p.publisher_id = app_user_id()));

DROP POLICY IF EXISTS publisher_own ON achievements;
CREATE POLICY publisher_own ON achievements FOR ALL TO publisher_role
    USING (EXISTS (SELECT 1 FROM products p
                    WHERE p.product_id = achievements.game_id
                      AND p.publisher_id = app_user_id()))
    WITH CHECK (EXISTS (SELECT 1 FROM products p
                         WHERE p.product_id = achievements.game_id
                           AND p.publisher_id = app_user_id()));

DROP POLICY IF EXISTS publisher_own ON game_languages;
CREATE POLICY publisher_own ON game_languages FOR ALL TO publisher_role
    USING (EXISTS (SELECT 1 FROM products p
                    WHERE p.product_id = game_languages.game_id
                      AND p.publisher_id = app_user_id()))
    WITH CHECK (EXISTS (SELECT 1 FROM products p
                         WHERE p.product_id = game_languages.game_id
                           AND p.publisher_id = app_user_id()));

DROP POLICY IF EXISTS publisher_own ON game_genres;
CREATE POLICY publisher_own ON game_genres FOR ALL TO publisher_role
    USING (EXISTS (SELECT 1 FROM products p
                    WHERE p.product_id = game_genres.game_id
                      AND p.publisher_id = app_user_id()))
    WITH CHECK (EXISTS (SELECT 1 FROM products p
                         WHERE p.product_id = game_genres.game_id
                           AND p.publisher_id = app_user_id()));

-- Katalog: oyuncu başarımları, dilleri ve türleri okuyabilir ----------------

DROP POLICY IF EXISTS player_read ON achievements;
CREATE POLICY player_read ON achievements FOR SELECT TO player_role USING (true);

DROP POLICY IF EXISTS player_read ON game_languages;
CREATE POLICY player_read ON game_languages FOR SELECT TO player_role USING (true);

DROP POLICY IF EXISTS player_read ON game_genres;
CREATE POLICY player_read ON game_genres FOR SELECT TO player_role USING (true);

-- Oyuncu: yalnızca kendi kayıtları -----------------------------------------

DROP POLICY IF EXISTS player_own ON library;
CREATE POLICY player_own ON library FOR SELECT TO player_role
    USING (player_id = app_user_id());

DROP POLICY IF EXISTS player_own ON player_achievements;
CREATE POLICY player_own ON player_achievements FOR SELECT TO player_role
    USING (player_id = app_user_id());

DROP POLICY IF EXISTS player_own ON play_sessions;
CREATE POLICY player_own ON play_sessions FOR SELECT TO player_role
    USING (player_id = app_user_id());

DROP POLICY IF EXISTS player_own ON wallet_transactions;
CREATE POLICY player_own ON wallet_transactions FOR SELECT TO player_role
    USING (player_id = app_user_id());

DROP POLICY IF EXISTS player_own ON orders;
CREATE POLICY player_own ON orders FOR SELECT TO player_role
    USING (buyer_id = app_user_id());

-- Oyuncu hem ödediği hem de kendisine hediye edilen kalemleri görür
DROP POLICY IF EXISTS player_own ON order_items;
CREATE POLICY player_own ON order_items FOR SELECT TO player_role
    USING (recipient_id = app_user_id()
           OR EXISTS (SELECT 1 FROM orders o
                       WHERE o.order_id = order_items.order_id
                         AND o.buyer_id = app_user_id()));

DROP POLICY IF EXISTS player_own ON wishlist;
CREATE POLICY player_own ON wishlist FOR ALL TO player_role
    USING (player_id = app_user_id())
    WITH CHECK (player_id = app_user_id());

-- Arkadaşlık: istek gönderen PENDING ekler; yalnızca karşı taraf kabul eder;
-- iki taraf da silebilir (reddetme veya arkadaşlıktan çıkarma).
DROP POLICY IF EXISTS player_select ON friendships;
CREATE POLICY player_select ON friendships FOR SELECT TO player_role
    USING (app_user_id() IN (user_a, user_b));

DROP POLICY IF EXISTS player_request ON friendships;
CREATE POLICY player_request ON friendships FOR INSERT TO player_role
    WITH CHECK (requester_id = app_user_id() AND status = 'PENDING');

DROP POLICY IF EXISTS player_accept ON friendships;
CREATE POLICY player_accept ON friendships FOR UPDATE TO player_role
    USING (app_user_id() IN (user_a, user_b)
           AND requester_id <> app_user_id()
           AND status = 'PENDING')
    WITH CHECK (app_user_id() IN (user_a, user_b));

DROP POLICY IF EXISTS player_remove ON friendships;
CREATE POLICY player_remove ON friendships FOR DELETE TO player_role
    USING (app_user_id() IN (user_a, user_b));

-- Değerlendirmeler: herkes okur, yalnızca sahibi ekler, değiştirir, siler.
-- trg_reviews_rules yalnızca INSERT ve player_id/game_id değişikliğini denetler;
-- başkasının yorum metnini değiştirmeyi veya silmeyi bu politikalar engeller.
DROP POLICY IF EXISTS player_read ON reviews;
CREATE POLICY player_read ON reviews FOR SELECT TO player_role USING (true);

DROP POLICY IF EXISTS player_write ON reviews;
CREATE POLICY player_write ON reviews FOR INSERT TO player_role
    WITH CHECK (player_id = app_user_id());

DROP POLICY IF EXISTS player_edit ON reviews;
CREATE POLICY player_edit ON reviews FOR UPDATE TO player_role
    USING (player_id = app_user_id())
    WITH CHECK (player_id = app_user_id());

DROP POLICY IF EXISTS player_delete ON reviews;
CREATE POLICY player_delete ON reviews FOR DELETE TO player_role
    USING (player_id = app_user_id());
