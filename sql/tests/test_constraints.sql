-- BİL372 Dijital Oyun Mağazası
-- tests/test_constraints.sql: şema kısıtlarının ve silme kurallarının testleri
-- (docs/07-test-plani.md: T-01–T-06)
--
-- Önkoşul: 01_schema.sql, 03_views.sql, 04_functions.sql ve 02_roles.sql çalışmış olmalı.
-- Çalıştırma (proje kök klasöründe, süper kullanıcıyla):
--   psql -U postgres -d game_store -v ON_ERROR_STOP=1 -f sql/tests/test_constraints.sql
--
-- Betik kendi test verisini 9100xx numaralı kayıtlarla ekler ve sonunda ROLLBACK yapar;
-- veritabanında hiçbir şey kalmaz. Her test "GEÇTİ" veya "KALDI" satırı yazar.
-- Her test bloğu kendi değişikliklerini geri alır (ZZ999), testler birbirinden bağımsızdır.
-- Kısıtlar rolden bağımsız olduğu için testler süper kullanıcıyla çalışır (T-01'deki
-- "admin olarak" doğrudan UPDATE demektir; admin_role'ün players'a UPDATE yetkisi zaten yok).

\set ON_ERROR_STOP on
SET client_min_messages TO notice;

BEGIN;
SET search_path TO store;
SELECT set_config('app.user_id', '', true);

------------------------------------------------------------
-- Test verisi
------------------------------------------------------------
-- Yayıncı 910001. Oyuncular: 910011 Ali (siparişli), 910014 Cem (siparişsiz, cüzdan hareketi yok).
-- Admin 910021. Oyun A 910101 (100 TL), Oyun C 910104 (40 TL).
-- Sipariş 910201 (Ali, 3 gün önce): Oyun A. Ali'nin 100 TL yüklemesi ve harcaması var.
-- Cem: Oyun A ücretsiz (FREE), 70 dakika oturum, Oyun A'ya değerlendirme, istek listesinde
-- Oyun C, Ali'yle arkadaş.

INSERT INTO users (user_id, username, email, password_hash, country, birth_date, user_type) VALUES
    (910001, 'r_pub',   'r_pub@test.local',   'x', 'TR', '1990-01-01', 'PUBLISHER'),
    (910011, 'r_ali',   'r_ali@test.local',   'x', 'TR', '2000-01-01', 'PLAYER'),
    (910014, 'r_cem',   'r_cem@test.local',   'x', 'TR', '2000-01-01', 'PLAYER'),
    (910021, 'r_admin', 'r_admin@test.local', 'x', 'TR', '1990-01-01', 'ADMIN');
INSERT INTO publishers (user_id, company_name, tax_no) VALUES (910001, 'R Yayıncı', '9100000001');
INSERT INTO players (user_id, wallet_balance) VALUES (910011, 0), (910014, 0);
INSERT INTO admins (user_id) VALUES (910021);
INSERT INTO friendships VALUES (910011, 910014, 910011, 'ACCEPTED', now() - interval '10 days');

INSERT INTO products (product_id, publisher_id, title, base_price, release_date, age_rating, product_type, is_listed) VALUES
    (910101, 910001, 'R Oyun A', 100.00, '2025-01-01', 12, 'GAME', true),
    (910104, 910001, 'R Oyun C',  40.00, '2025-01-01', 12, 'GAME', true);
INSERT INTO games (product_id, developer, min_ram_gb, storage_gb) VALUES
    (910101, 'R', 4, 10), (910104, 'R', 4, 10);

INSERT INTO orders (order_id, buyer_id, order_date, total_amount) VALUES
    (910201, 910011, now() - interval '3 days', 100);
INSERT INTO order_items (item_id, order_id, product_id, recipient_id, unit_price) VALUES
    (910301, 910201, 910101, 910011, 100);
INSERT INTO library (player_id, product_id, item_id, acquired_at, source) VALUES
    (910011, 910101, 910301, now() - interval '3 days',  'PURCHASE'),
    (910014, 910101, NULL,   now() - interval '10 days', 'FREE');
INSERT INTO wallet_transactions (player_id, order_id, amount, tx_type, created_at) VALUES
    (910011, NULL,    100, 'DEPOSIT',  now() - interval '4 days'),
    (910011, 910201, -100, 'PURCHASE', now() - interval '3 days');
INSERT INTO play_sessions (player_id, game_id, start_time, end_time) VALUES
    (910014, 910101, now() - interval '5 days', now() - interval '5 days' + interval '70 minutes');
INSERT INTO reviews (review_id, player_id, game_id, recommended, body) VALUES
    (910401, 910014, 910101, true, 'R test değerlendirmesi');
INSERT INTO wishlist (player_id, product_id) VALUES (910014, 910104);
INSERT INTO discounts (discount_id, product_id, percent, start_at, end_at) VALUES
    (910501, 910101, 20, now() - interval '1 day', now() + interval '6 days');

------------------------------------------------------------
-- T-01: bakiye negatife çekilemez (CHECK wallet_balance >= 0)
------------------------------------------------------------

DO $$
BEGIN
    BEGIN
        UPDATE store.players SET wallet_balance = -1 WHERE user_id = 910011;
        RAISE NOTICE 'KALDI  T-01  negatif bakiye kabul edildi';
        RAISE EXCEPTION USING ERRCODE = 'ZZ998';
    EXCEPTION WHEN check_violation THEN NULL;
    END;
    ASSERT (SELECT wallet_balance FROM store.players WHERE user_id = 910011) = 0, 'bakiye değişti';

    RAISE NOTICE 'GEÇTİ  T-01  negatif bakiye CHECK ihlali (23514), satır değişmedi';
    RAISE EXCEPTION USING ERRCODE = 'ZZ999';
EXCEPTION
    WHEN SQLSTATE 'ZZ999' THEN NULL;
    WHEN assert_failure THEN RAISE NOTICE 'KALDI  T-01  % %', SQLSTATE, SQLERRM;
    WHEN OTHERS THEN RAISE NOTICE 'KALDI  T-01  % %', SQLSTATE, SQLERRM;
END;
$$;

------------------------------------------------------------
-- T-02: aynı ürün kütüphaneye ikinci kez eklenemez (PK (player_id, product_id))
------------------------------------------------------------

DO $$
BEGIN
    BEGIN
        INSERT INTO store.library (player_id, product_id, item_id, source)
        VALUES (910011, 910101, NULL, 'FREE');
        RAISE NOTICE 'KALDI  T-02  ikinci kütüphane satırı kabul edildi';
        RAISE EXCEPTION USING ERRCODE = 'ZZ998';
    EXCEPTION WHEN unique_violation THEN NULL;
    END;
    ASSERT (SELECT count(*) FROM store.library WHERE player_id = 910011 AND product_id = 910101) = 1,
        'kütüphanede iki satır var';

    RAISE NOTICE 'GEÇTİ  T-02  aynı (player_id, product_id) birincil anahtar ihlali (23505)';
    RAISE EXCEPTION USING ERRCODE = 'ZZ999';
EXCEPTION
    WHEN SQLSTATE 'ZZ999' THEN NULL;
    WHEN assert_failure THEN RAISE NOTICE 'KALDI  T-02  % %', SQLSTATE, SQLERRM;
    WHEN OTHERS THEN RAISE NOTICE 'KALDI  T-02  % %', SQLSTATE, SQLERRM;
END;
$$;

------------------------------------------------------------
-- T-03: aynı üründe tarihleri çakışan iki indirim olamaz (EXCLUDE); çakışmayan kabul edilir
------------------------------------------------------------

DO $$
BEGIN
    BEGIN
        INSERT INTO store.discounts (product_id, percent, start_at, end_at)
        VALUES (910101, 10, now() + interval '2 days', now() + interval '9 days');
        RAISE NOTICE 'KALDI  T-03  çakışan indirim kabul edildi';
        RAISE EXCEPTION USING ERRCODE = 'ZZ998';
    EXCEPTION WHEN exclusion_violation THEN NULL;
    END;
    -- Bitişik aralık çakışma sayılmaz: tsrange [başlangıç, bitiş)
    INSERT INTO store.discounts (product_id, percent, start_at, end_at)
    SELECT 910101, 10, end_at, end_at + interval '7 days' FROM store.discounts WHERE discount_id = 910501;
    -- Başka üründe aynı tarihler serbest
    INSERT INTO store.discounts (product_id, percent, start_at, end_at)
    VALUES (910104, 10, now() + interval '2 days', now() + interval '9 days');

    RAISE NOTICE 'GEÇTİ  T-03  çakışan indirim EXCLUDE ihlali (23P01); bitişik aralık ve başka ürün kabul';
    RAISE EXCEPTION USING ERRCODE = 'ZZ999';
EXCEPTION
    WHEN SQLSTATE 'ZZ999' THEN NULL;
    WHEN assert_failure THEN RAISE NOTICE 'KALDI  T-03  % %', SQLSTATE, SQLERRM;
    WHEN OTHERS THEN RAISE NOTICE 'KALDI  T-03  % %', SQLSTATE, SQLERRM;
END;
$$;

------------------------------------------------------------
-- T-04: kütüphanede olmayan oyuna oturum yazılamaz (bileşik FK play_sessions → library)
------------------------------------------------------------

DO $$
BEGIN
    BEGIN
        INSERT INTO store.play_sessions (player_id, game_id, start_time, end_time)
        VALUES (910011, 910104, now() - interval '2 hours', now() - interval '1 hour');
        RAISE NOTICE 'KALDI  T-04  kütüphanede olmayan oyuna oturum yazıldı';
        RAISE EXCEPTION USING ERRCODE = 'ZZ998';
    EXCEPTION WHEN foreign_key_violation THEN NULL;
    END;

    RAISE NOTICE 'GEÇTİ  T-04  kütüphanede olmayan oyuna oturum bileşik FK ihlali (23503)';
    RAISE EXCEPTION USING ERRCODE = 'ZZ999';
EXCEPTION
    WHEN SQLSTATE 'ZZ999' THEN NULL;
    WHEN assert_failure THEN RAISE NOTICE 'KALDI  T-04  % %', SQLSTATE, SQLERRM;
    WHEN OTHERS THEN RAISE NOTICE 'KALDI  T-04  % %', SQLSTATE, SQLERRM;
END;
$$;

------------------------------------------------------------
-- T-05: siparişi olan oyuncu silinemez (RESTRICT); siparişi olmayan oyuncu silinince
-- kütüphane, oturumlar, istek listesi ve arkadaşlıklar silinir (CASCADE), değerlendirmesi
-- player_id NULL olarak kalır (SET NULL; trg_reviews_rules NULL'da çalışmaz)
------------------------------------------------------------

DO $$
DECLARE
    v_player_id integer;
BEGIN
    BEGIN
        DELETE FROM store.users WHERE user_id = 910011;
        RAISE NOTICE 'KALDI  T-05  siparişi olan oyuncu silindi';
        RAISE EXCEPTION USING ERRCODE = 'ZZ998';
    EXCEPTION WHEN foreign_key_violation THEN NULL;
    END;
    ASSERT EXISTS (SELECT 1 FROM store.players WHERE user_id = 910011), 'Ali silinmiş';

    DELETE FROM store.users WHERE user_id = 910014;
    ASSERT NOT EXISTS (SELECT 1 FROM store.players WHERE user_id = 910014), 'Cem players''ta kaldı';
    ASSERT NOT EXISTS (SELECT 1 FROM store.library WHERE player_id = 910014), 'kütüphane silinmedi';
    ASSERT NOT EXISTS (SELECT 1 FROM store.play_sessions WHERE player_id = 910014), 'oturumlar silinmedi';
    ASSERT NOT EXISTS (SELECT 1 FROM store.wishlist WHERE player_id = 910014), 'istek listesi silinmedi';
    ASSERT NOT EXISTS (SELECT 1 FROM store.friendships WHERE 910014 IN (user_a, user_b)), 'arkadaşlık silinmedi';
    SELECT player_id INTO v_player_id FROM store.reviews WHERE review_id = 910401;
    ASSERT FOUND AND v_player_id IS NULL, 'değerlendirme kalmadı ya da player_id NULL olmadı';

    RAISE NOTICE 'GEÇTİ  T-05  siparişli oyuncu RESTRICT (23503); siparişsiz oyuncu CASCADE, değerlendirmesi player_id NULL ile kaldı';
    RAISE EXCEPTION USING ERRCODE = 'ZZ999';
EXCEPTION
    WHEN SQLSTATE 'ZZ999' THEN NULL;
    WHEN assert_failure THEN RAISE NOTICE 'KALDI  T-05  % %', SQLSTATE, SQLERRM;
    WHEN OTHERS THEN RAISE NOTICE 'KALDI  T-05  % %', SQLSTATE, SQLERRM;
END;
$$;

------------------------------------------------------------
-- T-06: iade kararı vermiş admin silinince karar kaydı kalır, decided_by NULL olur (SET NULL)
------------------------------------------------------------

DO $$
DECLARE
    r record;
BEGIN
    INSERT INTO store.refunds (refund_id, item_id, requested_at, decided_at, status, amount, decided_by)
    VALUES (910601, 910301, now() - interval '1 day', now(), 'REJECTED', 100, 910021);

    DELETE FROM store.users WHERE user_id = 910021;
    ASSERT NOT EXISTS (SELECT 1 FROM store.admins WHERE user_id = 910021), 'admin silinmedi';
    SELECT status, decided_by, decided_at INTO r FROM store.refunds WHERE refund_id = 910601;
    ASSERT FOUND AND r.status = 'REJECTED' AND r.decided_by IS NULL AND r.decided_at IS NOT NULL,
        'iade kaydı kalmadı ya da decided_by NULL olmadı';

    RAISE NOTICE 'GEÇTİ  T-06  admin silindi; iade kaydı duruyor, decided_by NULL';
    RAISE EXCEPTION USING ERRCODE = 'ZZ999';
EXCEPTION
    WHEN SQLSTATE 'ZZ999' THEN NULL;
    WHEN assert_failure THEN RAISE NOTICE 'KALDI  T-06  % %', SQLSTATE, SQLERRM;
    WHEN OTHERS THEN RAISE NOTICE 'KALDI  T-06  % %', SQLSTATE, SQLERRM;
END;
$$;

ROLLBACK;
