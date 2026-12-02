-- BİL372 Dijital Oyun Mağazası
-- tests/test_purchase_roles.sql: satın alma fonksiyonları, kimlik doğrulama,
-- yetkiler ve RLS testleri (docs/07-test-plani.md: T-07–T-10, T-13, T-14, T-21, T-28, T-33, T-35)
--
-- Önkoşul: 01_schema.sql, 03_views.sql, 04_functions.sql ve 02_roles.sql çalışmış olmalı.
-- Çalıştırma (proje kök klasöründe):
--   psql -U postgres -d game_store -v ON_ERROR_STOP=1 -f sql/tests/test_purchase_roles.sql
--
-- Betik kendi test verisini 9000xx numaralı kayıtlarla ekler ve sonunda ROLLBACK yapar;
-- veritabanında hiçbir şey kalmaz. Her test "GEÇTİ" veya "KALDI" satırı yazar.
-- Her test bloğu kendi değişikliklerini de geri alır (ZZ999), testler birbirinden bağımsızdır.
-- Not: WHEN OTHERS, ASSERT hatalarını yakalamaz; bu yüzden her blokta ayrıca
-- WHEN assert_failure vardır.

\set ON_ERROR_STOP on
SET client_min_messages TO notice;

BEGIN;
SET search_path TO store;
SELECT set_config('app.user_id', '', true);

------------------------------------------------------------
-- Test verisi
------------------------------------------------------------
-- Yayıncılar: 900001 (P1), 900002 (P2)
-- Oyuncular:  900011 Ali (bakiye 150), 900012 Bora (0), 900013 Cem (0)
-- Admin:      900021
-- Ali ile Bora arkadaş; Cem kimseyle arkadaş değil.
-- Ürünler:    900101 Oyun 1, 100 TL, %20 indirimde (P1)
--             900102 Oyun 2, 50 TL (P1)
--             900103 DLC 1, 20 TL, Oyun 1'in DLC'si (P1)
--             900104 Kaldırılmış oyun, 10 TL (P1, is_listed = false)
--             900105 Oyun 5, 30 TL (P2)
-- Bora, Oyun 2'ye ücretsiz sahip, 90 dakika oynamış ve değerlendirme yazmış.

INSERT INTO users (user_id, username, email, password_hash, country, birth_date, user_type) VALUES
    (900001, 't_pub1',  't_pub1@test.local',  crypt('test-parola', gen_salt('bf', 4)), 'TR', '1990-01-01', 'PUBLISHER'),
    (900002, 't_pub2',  't_pub2@test.local',  crypt('test-parola', gen_salt('bf', 4)), 'TR', '1990-01-01', 'PUBLISHER'),
    (900011, 't_ali',   't_ali@test.local',   crypt('test-parola', gen_salt('bf', 4)), 'TR', '2000-01-01', 'PLAYER'),
    (900012, 't_bora',  't_bora@test.local',  crypt('test-parola', gen_salt('bf', 4)), 'TR', '2000-01-01', 'PLAYER'),
    (900013, 't_cem',   't_cem@test.local',   crypt('test-parola', gen_salt('bf', 4)), 'TR', '2000-01-01', 'PLAYER'),
    (900021, 't_admin', 't_admin@test.local', crypt('test-parola', gen_salt('bf', 4)), 'TR', '1990-01-01', 'ADMIN');

INSERT INTO publishers (user_id, company_name, tax_no) VALUES
    (900001, 'Test Yayıncı 1', '9000000001'),
    (900002, 'Test Yayıncı 2', '9000000002');
INSERT INTO players (user_id, wallet_balance) VALUES
    (900011, 150), (900012, 0), (900013, 0);
INSERT INTO admins (user_id) VALUES (900021);

INSERT INTO products (product_id, publisher_id, title, base_price, release_date, age_rating, product_type, is_listed) VALUES
    (900101, 900001, 'T Oyun 1',          100.00, '2025-01-01', 12, 'GAME', true),
    (900102, 900001, 'T Oyun 2',           50.00, '2025-01-01', 12, 'GAME', true),
    (900103, 900001, 'T DLC 1',            20.00, '2025-02-01', 12, 'DLC',  true),
    (900104, 900001, 'T Kaldırılmış Oyun', 10.00, '2025-01-01', 12, 'GAME', false),
    (900105, 900002, 'T Oyun 5',           30.00, '2025-01-01', 12, 'GAME', true);
INSERT INTO games (product_id, developer, min_ram_gb, storage_gb) VALUES
    (900101, 'Test', 4, 10), (900102, 'Test', 4, 10),
    (900104, 'Test', 4, 10), (900105, 'Test', 4, 10);
INSERT INTO dlcs (product_id, base_game_id) VALUES (900103, 900101);
INSERT INTO discounts (product_id, percent, start_at, end_at)
    VALUES (900101, 20, now() - interval '1 day', now() + interval '1 day');

INSERT INTO friendships (user_a, user_b, requester_id, status) VALUES (900011, 900012, 900011, 'ACCEPTED');

INSERT INTO library (player_id, product_id, item_id, acquired_at, source)
    VALUES (900012, 900102, NULL, now() - interval '2 days', 'FREE');
INSERT INTO play_sessions (player_id, game_id, start_time, end_time)
    VALUES (900012, 900102, now() - interval '1 day', now() - interval '1 day' + interval '90 minutes');
INSERT INTO reviews (player_id, game_id, recommended, body)
    VALUES (900012, 900102, true, 'Bora''nın yorumu');

------------------------------------------------------------
-- T-21: kimlik doğrulama
------------------------------------------------------------

DO $$
DECLARE
    v_id   integer;
    v_type text;
BEGIN
    SET LOCAL ROLE app_auth;
    SELECT user_id, user_type INTO v_id, v_type FROM store.authenticate('t_ali', 'test-parola');
    ASSERT v_id = 900011 AND v_type = 'PLAYER', 'yanlış kullanıcı döndü';

    BEGIN
        PERFORM store.authenticate('t_ali', 'yanlis');
        RAISE NOTICE 'KALDI  T-21  yanlış parola kabul edildi';
    EXCEPTION WHEN SQLSTATE 'GS011' THEN
        RAISE NOTICE 'GEÇTİ  T-21  doğru parola girer, yanlış parola GS011';
    END;
    RAISE EXCEPTION USING ERRCODE = 'ZZ999';
EXCEPTION
    WHEN SQLSTATE 'ZZ999' THEN NULL;
    WHEN assert_failure THEN RAISE NOTICE 'KALDI  T-21  % %', SQLSTATE, SQLERRM;
    WHEN OTHERS THEN RAISE NOTICE 'KALDI  T-21  % %', SQLSTATE, SQLERRM;
END;
$$;

------------------------------------------------------------
-- T-07: iki ürünlü sepet, biri indirimli
------------------------------------------------------------

DO $$
DECLARE
    v_order integer;
    v_total numeric;
BEGIN
    SET LOCAL ROLE app_player;
    PERFORM set_config('app.user_id', '900011', true);

    v_order := store.create_order();
    PERFORM store.purchase_item(v_order, 900102);          -- 50
    PERFORM store.purchase_item(v_order, 900101);          -- 100, %20 indirimle 80
    v_total := store.finalize_order(v_order);

    ASSERT v_total = 130, format('toplam %s, beklenen 130', v_total);
    ASSERT (SELECT wallet_balance FROM store.v_player_profile) = 20, 'bakiye 20 olmalı';
    ASSERT (SELECT count(*) FROM store.library
             WHERE player_id = 900011 AND product_id IN (900101, 900102)
               AND source = 'PURCHASE') = 2, 'kütüphanede 2 ürün olmalı';
    ASSERT (SELECT count(*) FROM store.wallet_transactions
             WHERE order_id = v_order AND tx_type = 'PURCHASE' AND amount = -130) = 1,
           'tek PURCHASE hareketi (-130) olmalı';
    ASSERT (SELECT unit_price = 80 AND discount_pct = 20 FROM store.order_items
             WHERE order_id = v_order AND product_id = 900101), 'indirimli fiyat 80 olmalı';
    ASSERT (SELECT total_amount FROM store.orders WHERE order_id = v_order) = 130,
           'sipariş toplamı 130 olmalı';

    RAISE NOTICE 'GEÇTİ  T-07  sipariş, kalemler, kütüphane, hareket ve bakiye tutarlı';
    RAISE EXCEPTION USING ERRCODE = 'ZZ999';
EXCEPTION
    WHEN SQLSTATE 'ZZ999' THEN NULL;
    WHEN assert_failure THEN RAISE NOTICE 'KALDI  T-07  % %', SQLSTATE, SQLERRM;
    WHEN OTHERS THEN RAISE NOTICE 'KALDI  T-07  % %', SQLSTATE, SQLERRM;
END;
$$;

------------------------------------------------------------
-- T-35: satın alınan ürün alıcının istek listesinden düşer (BR-19)
------------------------------------------------------------

DO $$
DECLARE
    v_order integer;
BEGIN
    -- Ali'nin listesinde Oyun 2 ve Oyun 5, Bora'nın listesinde Oyun 1 var
    INSERT INTO store.wishlist (player_id, product_id) VALUES
        (900011, 900102), (900011, 900105), (900012, 900101);

    SET LOCAL ROLE app_player;
    PERFORM set_config('app.user_id', '900011', true);
    v_order := store.create_order();
    PERFORM store.purchase_item(v_order, 900102);           -- kendine
    PERFORM store.purchase_item(v_order, 900101, 900012);   -- Bora'ya hediye
    PERFORM store.finalize_order(v_order);
    RESET ROLE;

    ASSERT NOT EXISTS (SELECT 1 FROM store.wishlist WHERE player_id = 900011 AND product_id = 900102),
           'Ali''nin aldığı ürün listesinde kaldı';
    ASSERT NOT EXISTS (SELECT 1 FROM store.wishlist WHERE player_id = 900012 AND product_id = 900101),
           'Bora''ya hediye edilen ürün onun listesinde kaldı';
    ASSERT EXISTS (SELECT 1 FROM store.wishlist WHERE player_id = 900011 AND product_id = 900105),
           'alınmayan ürün listeden silinmemeli';

    RAISE NOTICE 'GEÇTİ  T-35  alınan ürün alıcının istek listesinden düştü, diğerleri kaldı';
    RAISE EXCEPTION USING ERRCODE = 'ZZ999';
EXCEPTION
    WHEN SQLSTATE 'ZZ999' THEN NULL;
    WHEN assert_failure THEN RAISE NOTICE 'KALDI  T-35  % %', SQLSTATE, SQLERRM;
    WHEN OTHERS THEN RAISE NOTICE 'KALDI  T-35  % %', SQLSTATE, SQLERRM;
END;
$$;

------------------------------------------------------------
-- T-08: yetersiz bakiye
------------------------------------------------------------

DO $$
DECLARE
    v_order integer;
BEGIN
    SET LOCAL ROLE app_player;
    PERFORM set_config('app.user_id', '900012', true);       -- Bora, bakiye 0

    BEGIN
        v_order := store.create_order();
        PERFORM store.purchase_item(v_order, 900105);
        RAISE NOTICE 'KALDI  T-08  bakiye yetmediği halde satın alındı';
    EXCEPTION WHEN SQLSTATE 'GS001' THEN
        ASSERT (SELECT count(*) FROM store.orders WHERE buyer_id = 900012) = 0,
               'geri alınan sipariş kalmamalı';
        RAISE NOTICE 'GEÇTİ  T-08  GS001, hiçbir kayıt kalmadı';
    END;
    RAISE EXCEPTION USING ERRCODE = 'ZZ999';
EXCEPTION
    WHEN SQLSTATE 'ZZ999' THEN NULL;
    WHEN assert_failure THEN RAISE NOTICE 'KALDI  T-08  % %', SQLSTATE, SQLERRM;
    WHEN OTHERS THEN RAISE NOTICE 'KALDI  T-08  % %', SQLSTATE, SQLERRM;
END;
$$;

------------------------------------------------------------
-- T-09: üçüncü ürün hata verince bütün sepet geri alınır
------------------------------------------------------------

DO $$
DECLARE
    v_order integer;
BEGIN
    SET LOCAL ROLE app_player;
    PERFORM set_config('app.user_id', '900011', true);

    -- Java'daki transaction'ın karşılığı: iç blok hata verirse içindeki her şey geri alınır
    BEGIN
        v_order := store.create_order();
        PERFORM store.purchase_item(v_order, 900102);
        PERFORM store.purchase_item(v_order, 900101);
        PERFORM store.purchase_item(v_order, 900102);        -- zaten sahip: GS002
        PERFORM store.finalize_order(v_order);
        RAISE NOTICE 'KALDI  T-09  aynı ürün ikinci kez alındı';
    EXCEPTION WHEN SQLSTATE 'GS002' THEN
        ASSERT (SELECT count(*) FROM store.library
                 WHERE player_id = 900011 AND product_id IN (900101, 900102)) = 0,
               'ilk iki ürün de geri alınmalıydı';
        ASSERT (SELECT wallet_balance FROM store.v_player_profile) = 150,
               'bakiye 150 kalmalıydı';
        RAISE NOTICE 'GEÇTİ  T-09  GS002, ilk iki ürün ve bakiye geri alındı';
    END;
    RAISE EXCEPTION USING ERRCODE = 'ZZ999';
EXCEPTION
    WHEN SQLSTATE 'ZZ999' THEN NULL;
    WHEN assert_failure THEN RAISE NOTICE 'KALDI  T-09  % %', SQLSTATE, SQLERRM;
    WHEN OTHERS THEN RAISE NOTICE 'KALDI  T-09  % %', SQLSTATE, SQLERRM;
END;
$$;

------------------------------------------------------------
-- T-10: ana oyunsuz DLC reddedilir; aynı siparişte önce ana oyun alınırsa olur
------------------------------------------------------------

DO $$
DECLARE
    v_order integer;
BEGIN
    SET LOCAL ROLE app_player;
    PERFORM set_config('app.user_id', '900011', true);

    BEGIN
        v_order := store.create_order();
        PERFORM store.purchase_item(v_order, 900103);
        RAISE NOTICE 'KALDI  T-10  ana oyunsuz DLC alındı';
    EXCEPTION WHEN SQLSTATE 'GS003' THEN
        NULL;
    END;

    v_order := store.create_order();
    PERFORM store.purchase_item(v_order, 900101);
    PERFORM store.purchase_item(v_order, 900103);
    PERFORM store.finalize_order(v_order);
    ASSERT (SELECT count(*) FROM store.library
             WHERE player_id = 900011 AND product_id = 900103) = 1, 'DLC kütüphanede olmalı';

    RAISE NOTICE 'GEÇTİ  T-10  ana oyunsuz DLC GS003; aynı siparişte ana oyunla birlikte alınabiliyor';
    RAISE EXCEPTION USING ERRCODE = 'ZZ999';
EXCEPTION
    WHEN SQLSTATE 'ZZ999' THEN NULL;
    WHEN assert_failure THEN RAISE NOTICE 'KALDI  T-10  % %', SQLSTATE, SQLERRM;
    WHEN OTHERS THEN RAISE NOTICE 'KALDI  T-10  % %', SQLSTATE, SQLERRM;
END;
$$;

------------------------------------------------------------
-- T-28: hediye yalnızca arkadaşa; aynı ürün hem kendine hem arkadaşa (BR-15, BR-16)
------------------------------------------------------------

DO $$
DECLARE
    v_order integer;
BEGIN
    SET LOCAL ROLE app_player;
    PERFORM set_config('app.user_id', '900011', true);

    BEGIN
        v_order := store.create_order();
        PERFORM store.purchase_item(v_order, 900105, 900013);   -- Cem arkadaş değil
        RAISE NOTICE 'KALDI  T-28  arkadaş olmayana hediye gönderildi';
    EXCEPTION WHEN SQLSTATE 'GS005' THEN
        NULL;
    END;

    v_order := store.create_order();
    PERFORM store.purchase_item(v_order, 900105);              -- kendine
    PERFORM store.purchase_item(v_order, 900105, 900012);      -- Bora'ya hediye
    PERFORM store.finalize_order(v_order);

    ASSERT (SELECT count(*) FROM store.order_items WHERE order_id = v_order) = 2,
           'iki kalem olmalı';
    ASSERT (SELECT count(*) FROM store.order_items
             WHERE order_id = v_order AND recipient_id = 900012) = 1,
           'Bora alıcı olmalı';
    ASSERT (SELECT wallet_balance FROM store.v_player_profile) = 90, 'bakiye 90 olmalı';

    RAISE NOTICE 'GEÇTİ  T-28  arkadaş olmayana GS005; arkadaşa hediye ve aynı ürünü kendine alma çalışıyor';
    RAISE EXCEPTION USING ERRCODE = 'ZZ999';
EXCEPTION
    WHEN SQLSTATE 'ZZ999' THEN NULL;
    WHEN assert_failure THEN RAISE NOTICE 'KALDI  T-28  % %', SQLSTATE, SQLERRM;
    WHEN OTHERS THEN RAISE NOTICE 'KALDI  T-28  % %', SQLSTATE, SQLERRM;
END;
$$;

------------------------------------------------------------
-- Diğer hata kodları: GS004 (satışta değil), GS006 (boş sepet), GS010 (başkasının siparişi)
------------------------------------------------------------

DO $$
DECLARE
    v_order integer;
    v_ok    integer := 0;
BEGIN
    SET LOCAL ROLE app_player;
    PERFORM set_config('app.user_id', '900011', true);

    BEGIN
        v_order := store.create_order();
        PERFORM store.purchase_item(v_order, 900104);
    EXCEPTION WHEN SQLSTATE 'GS004' THEN v_ok := v_ok + 1;
    END;

    BEGIN
        v_order := store.create_order();
        PERFORM store.finalize_order(v_order);
    EXCEPTION WHEN SQLSTATE 'GS006' THEN v_ok := v_ok + 1;
    END;

    v_order := store.create_order();
    PERFORM set_config('app.user_id', '900013', true);        -- Cem, Ali'nin siparişine ekleyemez
    BEGIN
        PERFORM store.purchase_item(v_order, 900105);
    EXCEPTION WHEN SQLSTATE 'GS010' THEN v_ok := v_ok + 1;
    END;

    ASSERT v_ok = 3, format('%s/3 hata kodu doğru', v_ok);
    RAISE NOTICE 'GEÇTİ  GS004, GS006, GS010 beklenen durumlarda veriliyor';
    RAISE EXCEPTION USING ERRCODE = 'ZZ999';
EXCEPTION
    WHEN SQLSTATE 'ZZ999' THEN NULL;
    WHEN assert_failure THEN RAISE NOTICE 'KALDI  hata kodları  % %', SQLSTATE, SQLERRM;
    WHEN OTHERS THEN RAISE NOTICE 'KALDI  hata kodları  % %', SQLSTATE, SQLERRM;
END;
$$;

------------------------------------------------------------
-- T-13: oyuncu bakiyesini, siparişi ve yardımcı fonksiyonları doğrudan kullanamaz
------------------------------------------------------------

DO $$
DECLARE
    v_ok integer := 0;
BEGIN
    SET LOCAL ROLE app_player;
    PERFORM set_config('app.user_id', '900011', true);

    BEGIN
        UPDATE store.players SET wallet_balance = 99999 WHERE user_id = 900011;
    EXCEPTION WHEN insufficient_privilege THEN v_ok := v_ok + 1;
    END;

    BEGIN
        INSERT INTO store.orders (buyer_id, total_amount) VALUES (900011, 0);
    EXCEPTION WHEN insufficient_privilege THEN v_ok := v_ok + 1;
    END;

    -- İnceleme bulgusu: yardımcı fonksiyon herkese açık kalırsa oyuncu kendine para yükleyebilirdi
    BEGIN
        PERFORM store.refund_to_wallet(900011, 1, 99999);
    EXCEPTION WHEN insufficient_privilege THEN v_ok := v_ok + 1;
    END;

    BEGIN
        PERFORM store.process_refund(1, true);
    EXCEPTION WHEN insufficient_privilege THEN v_ok := v_ok + 1;
    END;

    ASSERT v_ok = 4, format('%s/4 yasak işlem reddedildi', v_ok);
    RAISE NOTICE 'GEÇTİ  T-13  bakiye, sipariş, refund_to_wallet, process_refund oyuncuya kapalı';
    RAISE EXCEPTION USING ERRCODE = 'ZZ999';
EXCEPTION
    WHEN SQLSTATE 'ZZ999' THEN NULL;
    WHEN assert_failure THEN RAISE NOTICE 'KALDI  T-13  % %', SQLSTATE, SQLERRM;
    WHEN OTHERS THEN RAISE NOTICE 'KALDI  T-13  % %', SQLSTATE, SQLERRM;
END;
$$;

------------------------------------------------------------
-- T-14: yayıncı yalnızca kendi ürünlerini görür ve ekleyebilir (RLS)
------------------------------------------------------------

DO $$
BEGIN
    SET LOCAL ROLE app_publisher;
    PERFORM set_config('app.user_id', '900001', true);

    ASSERT (SELECT count(*) FROM store.products WHERE publisher_id <> 900001) = 0,
           'başka yayıncının ürünü görünüyor';
    ASSERT (SELECT count(*) FROM store.products WHERE publisher_id = 900001) >= 4,
           'kendi ürünleri görünmüyor';

    BEGIN
        INSERT INTO store.products (publisher_id, title, base_price, release_date, age_rating, product_type)
        VALUES (900002, 'Başkası adına', 10, '2026-01-01', 3, 'GAME');
        RAISE NOTICE 'KALDI  T-14  başka yayıncı adına ürün eklendi';
    EXCEPTION WHEN insufficient_privilege THEN
        NULL;
    END;

    BEGIN
        PERFORM 1 FROM store.orders LIMIT 1;
        RAISE NOTICE 'KALDI  T-14  yayıncı siparişleri okuyabildi';
    EXCEPTION WHEN insufficient_privilege THEN
        NULL;
    END;

    RAISE NOTICE 'GEÇTİ  T-14  yayıncı yalnızca kendi ürünlerini görüyor; başkası adına ekleyemiyor; siparişlere erişemiyor';
    RAISE EXCEPTION USING ERRCODE = 'ZZ999';
EXCEPTION
    WHEN SQLSTATE 'ZZ999' THEN NULL;
    WHEN assert_failure THEN RAISE NOTICE 'KALDI  T-14  % %', SQLSTATE, SQLERRM;
    WHEN OTHERS THEN RAISE NOTICE 'KALDI  T-14  % %', SQLSTATE, SQLERRM;
END;
$$;

------------------------------------------------------------
-- RLS: oyuncu başkasının değerlendirmesini değiştiremez/silemez; profilde yalnızca kendini görür
------------------------------------------------------------

DO $$
DECLARE
    v_rows integer;
BEGIN
    SET LOCAL ROLE app_player;
    PERFORM set_config('app.user_id', '900011', true);

    ASSERT (SELECT count(*) FROM store.reviews WHERE player_id = 900012) = 1,
           'başkasının değerlendirmesi okunabilmeli';

    UPDATE store.reviews SET body = 'değiştirildi' WHERE player_id = 900012;
    GET DIAGNOSTICS v_rows = ROW_COUNT;
    ASSERT v_rows = 0, 'başkasının değerlendirmesi değiştirildi';

    DELETE FROM store.reviews WHERE player_id = 900012;
    GET DIAGNOSTICS v_rows = ROW_COUNT;
    ASSERT v_rows = 0, 'başkasının değerlendirmesi silindi';

    ASSERT (SELECT count(*) FROM store.v_player_profile) = 1,
           'profil view''ı yalnızca oyuncunun kendi satırını göstermeli';

    RAISE NOTICE 'GEÇTİ  RLS  değerlendirmeler korunuyor, profil yalnızca kendi satırını gösteriyor';
    RAISE EXCEPTION USING ERRCODE = 'ZZ999';
EXCEPTION
    WHEN SQLSTATE 'ZZ999' THEN NULL;
    WHEN assert_failure THEN RAISE NOTICE 'KALDI  RLS değerlendirme  % %', SQLSTATE, SQLERRM;
    WHEN OTHERS THEN RAISE NOTICE 'KALDI  RLS değerlendirme  % %', SQLSTATE, SQLERRM;
END;
$$;

------------------------------------------------------------
-- T-33: change_password (Ayarlar, FR-21) — kendi parolasını değiştirir; yanlış mevcut
-- parola GS018, kısa/aynı yeni parola GS019; başkasının parolasına dokunamaz; üç rol çağırabilir
------------------------------------------------------------

DO $$
DECLARE
    v_ok boolean;
BEGIN
    -- Oyuncu Ali kendi parolasını değiştirir; yeni parolayla girer, eskisiyle giremez
    SET LOCAL ROLE app_player;
    PERFORM set_config('app.user_id', '900011', true);
    PERFORM store.change_password('test-parola', 'yeni-parola-1');
    RESET ROLE;

    SET LOCAL ROLE app_auth;
    ASSERT (SELECT user_id FROM store.authenticate('t_ali', 'yeni-parola-1')) = 900011,
        'yeni parolayla giriş yapılamadı';
    BEGIN
        PERFORM store.authenticate('t_ali', 'test-parola');
        RAISE NOTICE 'KALDI  T-33  eski parola hâlâ geçerli';
        RAISE EXCEPTION USING ERRCODE = 'ZZ998';
    EXCEPTION WHEN SQLSTATE 'GS011' THEN NULL;
    END;
    RESET ROLE;

    -- Yanlış mevcut parola GS018; kısa ya da aynı yeni parola GS019
    SET LOCAL ROLE app_player;
    PERFORM set_config('app.user_id', '900011', true);
    BEGIN
        PERFORM store.change_password('yanlis-parola', 'baska-parola-2');
        RAISE NOTICE 'KALDI  T-33  yanlış mevcut parola kabul edildi';
        RAISE EXCEPTION USING ERRCODE = 'ZZ998';
    EXCEPTION WHEN SQLSTATE 'GS018' THEN NULL;
    END;
    BEGIN
        PERFORM store.change_password('yeni-parola-1', 'kisa');
        RAISE NOTICE 'KALDI  T-33  kısa parola kabul edildi';
        RAISE EXCEPTION USING ERRCODE = 'ZZ998';
    EXCEPTION WHEN SQLSTATE 'GS019' THEN NULL;
    END;
    BEGIN
        PERFORM store.change_password('yeni-parola-1', 'yeni-parola-1');
        RAISE NOTICE 'KALDI  T-33  aynı parola kabul edildi';
        RAISE EXCEPTION USING ERRCODE = 'ZZ998';
    EXCEPTION WHEN SQLSTATE 'GS019' THEN NULL;
    END;
    RESET ROLE;

    -- Bora'nın parolası değişmedi (fonksiyon yalnızca app_user_id'nin satırını günceller)
    SELECT password_hash = crypt('test-parola', password_hash) INTO v_ok
      FROM store.users WHERE user_id = 900012;
    ASSERT v_ok, 'başka kullanıcının parolası değişti';

    -- Yayıncı ve admin de kendi parolasını değiştirebilir
    SET LOCAL ROLE app_publisher;
    PERFORM set_config('app.user_id', '900001', true);
    PERFORM store.change_password('test-parola', 'yeni-parola-p');
    RESET ROLE;
    SET LOCAL ROLE app_admin;
    PERFORM set_config('app.user_id', '900021', true);
    PERFORM store.change_password('test-parola', 'yeni-parola-a');
    RESET ROLE;
    SELECT bool_and(password_hash = crypt(CASE user_id WHEN 900001 THEN 'yeni-parola-p' ELSE 'yeni-parola-a' END,
                                          password_hash))
      INTO v_ok
      FROM store.users WHERE user_id IN (900001, 900021);
    ASSERT v_ok, 'yayıncı veya admin parolası değişmedi';

    -- Giriş rolü (app_auth) fonksiyonu çağıramaz
    SET LOCAL ROLE app_auth;
    BEGIN
        PERFORM store.change_password('x', 'yyyyyyyy');
        RAISE NOTICE 'KALDI  T-33  app_auth change_password çağırabildi';
        RAISE EXCEPTION USING ERRCODE = 'ZZ998';
    EXCEPTION WHEN insufficient_privilege THEN NULL;
    END;

    RAISE NOTICE 'GEÇTİ  T-33  kendi parolası değişir (bcrypt); yanlış mevcut GS018, kısa/aynı GS019; başkasınınki değişmez; üç rol çağırabilir, app_auth 42501';
    RAISE EXCEPTION USING ERRCODE = 'ZZ999';
EXCEPTION
    WHEN SQLSTATE 'ZZ999' THEN NULL;
    WHEN assert_failure THEN RAISE NOTICE 'KALDI  T-33  % %', SQLSTATE, SQLERRM;
    WHEN OTHERS THEN RAISE NOTICE 'KALDI  T-33  % %', SQLSTATE, SQLERRM;
END;
$$;

ROLLBACK;
