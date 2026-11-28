-- BİL372 Dijital Oyun Mağazası
-- tests/test_refunds_sessions.sql: iade, cüzdan, oturum ve değerlendirme fonksiyonlarının testleri
-- (docs/07-test-plani.md: T-12, T-25, T-26, T-27, T-29; docs/10 kod inceleme bulguları K-03–K-07,
--  v_library için S-12, create_publisher için T-31, v_publisher_sales için T-32)
--
-- Önkoşul: 01_schema.sql, 03_views.sql, 04_functions.sql ve 02_roles.sql çalışmış olmalı.
-- Çalıştırma (proje kök klasöründe, süper kullanıcıyla):
--   psql -U postgres -d game_store -v ON_ERROR_STOP=1 -f sql/tests/test_refunds_sessions.sql
--
-- Betik kendi test verisini 9100xx numaralı kayıtlarla ekler ve sonunda ROLLBACK yapar;
-- veritabanında hiçbir şey kalmaz. Her test "GEÇTİ" veya "KALDI" satırı yazar.
-- Her test bloğu kendi değişikliklerini geri alır (ZZ999), testler birbirinden bağımsızdır.
-- Fonksiyonlar uygulamadaki gibi giriş rolleriyle (SET LOCAL ROLE) çağrılır.

\set ON_ERROR_STOP on
SET client_min_messages TO notice;

BEGIN;
SET search_path TO store;
SELECT set_config('app.user_id', '', true);

------------------------------------------------------------
-- Test verisi
------------------------------------------------------------
-- Yayıncı: 910001. Oyuncular: 910011 Ali, 910012 Bora (Ali'nin arkadaşı). Admin: 910021.
-- Ürünler: 910101 Oyun A 100 TL, 910102 DLC A1 20 TL (Oyun A'nın), 910103 Oyun B 50 TL
--          (mağazadan kaldırılmış), 910104 Oyun C 40 TL, 910105 Oyun D 60 TL.
-- Sipariş 910201 (Ali, 3 gün önce): Oyun A, DLC A1, Oyun B — hepsi Ali'ye.
-- Sipariş 910202 (Ali, 3 gün önce): Oyun C Bora'ya hediye. Bora 150 dakika oynamış.
-- Sipariş 910203 (Ali, 20 gün önce): Oyun D Ali'ye.
-- Ali: 500 TL yükleme, 3 harcama; bakiye 230 TL. Ali Oyun A'yı 50 dakika oynamış.

INSERT INTO users (user_id, username, email, password_hash, country, birth_date, user_type) VALUES
    (910001, 'r_pub',   'r_pub@test.local',   'x', 'TR', '1990-01-01', 'PUBLISHER'),
    (910011, 'r_ali',   'r_ali@test.local',   'x', 'TR', '2000-01-01', 'PLAYER'),
    (910012, 'r_bora',  'r_bora@test.local',  'x', 'TR', '2000-01-01', 'PLAYER'),
    (910021, 'r_admin', 'r_admin@test.local', 'x', 'TR', '1990-01-01', 'ADMIN');
INSERT INTO publishers (user_id, company_name, tax_no) VALUES (910001, 'R Yayıncı', '9100000001');
INSERT INTO players (user_id, wallet_balance) VALUES (910011, 230), (910012, 0);
INSERT INTO admins (user_id) VALUES (910021);
INSERT INTO friendships VALUES (910011, 910012, 910011, 'ACCEPTED', now() - interval '30 days');

INSERT INTO products (product_id, publisher_id, title, base_price, release_date, age_rating, product_type, is_listed) VALUES
    (910101, 910001, 'R Oyun A',  100.00, '2025-01-01', 12, 'GAME', true),
    (910102, 910001, 'R DLC A1',   20.00, '2025-02-01', 12, 'DLC',  true),
    (910103, 910001, 'R Oyun B',   50.00, '2025-01-01', 12, 'GAME', false),
    (910104, 910001, 'R Oyun C',   40.00, '2025-01-01', 12, 'GAME', true),
    (910105, 910001, 'R Oyun D',   60.00, '2025-01-01', 12, 'GAME', true);
INSERT INTO games (product_id, developer, min_ram_gb, storage_gb) VALUES
    (910101, 'R', 4, 10), (910103, 'R', 4, 10), (910104, 'R', 4, 10), (910105, 'R', 4, 10);
INSERT INTO dlcs (product_id, base_game_id) VALUES (910102, 910101);

INSERT INTO orders (order_id, buyer_id, order_date, total_amount) VALUES
    (910201, 910011, now() - interval '3 days',  170),
    (910202, 910011, now() - interval '3 days',   40),
    (910203, 910011, now() - interval '20 days',  60);
INSERT INTO order_items (item_id, order_id, product_id, recipient_id, unit_price) VALUES
    (910301, 910201, 910101, 910011, 100),
    (910302, 910201, 910102, 910011,  20),
    (910303, 910201, 910103, 910011,  50),
    (910304, 910202, 910104, 910012,  40),
    (910305, 910203, 910105, 910011,  60);
INSERT INTO library (player_id, product_id, item_id, acquired_at, source) VALUES
    (910011, 910101, 910301, now() - interval '3 days',  'PURCHASE'),
    (910011, 910102, 910302, now() - interval '3 days',  'PURCHASE'),
    (910011, 910103, 910303, now() - interval '3 days',  'PURCHASE'),
    (910012, 910104, 910304, now() - interval '3 days',  'GIFT'),
    (910011, 910105, 910305, now() - interval '20 days', 'PURCHASE');
INSERT INTO wallet_transactions (player_id, order_id, amount, tx_type, created_at) VALUES
    (910011, NULL,   500, 'DEPOSIT',  now() - interval '31 days'),
    (910011, 910203, -60, 'PURCHASE', now() - interval '20 days'),
    (910011, 910201, -170, 'PURCHASE', now() - interval '3 days'),
    (910011, 910202, -40, 'PURCHASE', now() - interval '3 days');
INSERT INTO play_sessions (player_id, game_id, start_time, end_time) VALUES
    (910011, 910101, now() - interval '2 days', now() - interval '2 days' + interval '50 minutes'),
    (910012, 910104, now() - interval '2 days', now() - interval '2 days' + interval '150 minutes');

------------------------------------------------------------
-- deposit: sınırlar ve yalnızca oyuncu
------------------------------------------------------------

DO $$
DECLARE
    v_balance numeric;
BEGIN
    SET LOCAL ROLE app_player;
    PERFORM set_config('app.user_id', '910011', true);
    v_balance := store.deposit(100);
    ASSERT v_balance = 330, 'bakiye 330 olmalıydı: ' || v_balance;

    BEGIN
        PERFORM store.deposit(5000.01);
        RAISE NOTICE 'KALDI  deposit  5.000''den büyük tutar kabul edildi';
        RAISE EXCEPTION USING ERRCODE = 'ZZ998';
    EXCEPTION WHEN SQLSTATE 'GS012' THEN NULL;
    END;
    BEGIN
        PERFORM store.deposit(0);
        RAISE NOTICE 'KALDI  deposit  0 tutar kabul edildi';
        RAISE EXCEPTION USING ERRCODE = 'ZZ998';
    EXCEPTION WHEN SQLSTATE 'GS012' THEN NULL;
    END;

    RAISE NOTICE 'GEÇTİ  deposit  yükleme yapılır; 0 ve 5.000 üstü GS012';
    RAISE EXCEPTION USING ERRCODE = 'ZZ999';
EXCEPTION
    WHEN SQLSTATE 'ZZ999' THEN NULL;
    WHEN assert_failure THEN RAISE NOTICE 'KALDI  deposit  % %', SQLSTATE, SQLERRM;
    WHEN OTHERS THEN RAISE NOTICE 'KALDI  deposit  % %', SQLSTATE, SQLERRM;
END;
$$;

------------------------------------------------------------
-- K-06: record_session gelecek tarihli ve edinmeden önceki oturumları reddeder
------------------------------------------------------------

DO $$
BEGIN
    SET LOCAL ROLE app_player;
    PERFORM set_config('app.user_id', '910011', true);

    PERFORM store.record_session(910101, (now() - interval '1 hour')::timestamp, now()::timestamp);

    BEGIN
        PERFORM store.record_session(910101, now()::timestamp, (now() + interval '2 hours')::timestamp);
        RAISE NOTICE 'KALDI  K-06  gelecek tarihli oturum kabul edildi';
        RAISE EXCEPTION USING ERRCODE = 'ZZ998';
    EXCEPTION WHEN SQLSTATE 'GS015' THEN NULL;
    END;
    BEGIN
        PERFORM store.record_session(910101, (now() - interval '10 days')::timestamp,
                                             (now() - interval '10 days' + interval '1 hour')::timestamp);
        RAISE NOTICE 'KALDI  K-06  edinmeden önceki oturum kabul edildi';
        RAISE EXCEPTION USING ERRCODE = 'ZZ998';
    EXCEPTION WHEN SQLSTATE 'GS015' THEN NULL;
    END;
    BEGIN
        PERFORM store.record_session(910104, (now() - interval '1 hour')::timestamp, now()::timestamp);
        RAISE NOTICE 'KALDI  K-06  sahip olunmayan oyuna oturum kabul edildi';
        RAISE EXCEPTION USING ERRCODE = 'ZZ998';
    EXCEPTION WHEN foreign_key_violation THEN NULL;
    END;

    RAISE NOTICE 'GEÇTİ  K-06  geçerli oturum yazılır; gelecek tarihli ve edinmeden önceki GS015, sahip olunmayan 23503';
    RAISE EXCEPTION USING ERRCODE = 'ZZ999';
EXCEPTION
    WHEN SQLSTATE 'ZZ999' THEN NULL;
    WHEN assert_failure THEN RAISE NOTICE 'KALDI  K-06  % %', SQLSTATE, SQLERRM;
    WHEN OTHERS THEN RAISE NOTICE 'KALDI  K-06  % %', SQLSTATE, SQLERRM;
END;
$$;

------------------------------------------------------------
-- T-25: 50 dakika oynanmış oyuna değerlendirme reddedilir, 61 dakikada kabul edilir
------------------------------------------------------------

DO $$
BEGIN
    SET LOCAL ROLE app_player;
    PERFORM set_config('app.user_id', '910011', true);

    BEGIN
        INSERT INTO store.reviews (player_id, game_id, recommended) VALUES (910011, 910101, true);
        RAISE NOTICE 'KALDI  T-25  50 dakikada değerlendirme kabul edildi';
        RAISE EXCEPTION USING ERRCODE = 'ZZ998';
    EXCEPTION WHEN SQLSTATE 'GS009' THEN NULL;
    END;

    PERFORM store.record_session(910101, (now() - interval '1 day')::timestamp,
                                         (now() - interval '1 day' + interval '11 minutes')::timestamp);
    INSERT INTO store.reviews (player_id, game_id, recommended) VALUES (910011, 910101, true);

    BEGIN
        INSERT INTO store.reviews (player_id, game_id, recommended) VALUES (910012, 910104, true);
        RAISE NOTICE 'KALDI  T-25  başkası adına değerlendirme kabul edildi';
        RAISE EXCEPTION USING ERRCODE = 'ZZ998';
    EXCEPTION WHEN SQLSTATE 'GS010' OR insufficient_privilege THEN NULL;
    END;

    RAISE NOTICE 'GEÇTİ  T-25  50 dk GS009, 61 dk kabul; başkası adına yazılamaz';
    RAISE EXCEPTION USING ERRCODE = 'ZZ999';
EXCEPTION
    WHEN SQLSTATE 'ZZ999' THEN NULL;
    WHEN assert_failure THEN RAISE NOTICE 'KALDI  T-25  % %', SQLSTATE, SQLERRM;
    WHEN OTHERS THEN RAISE NOTICE 'KALDI  T-25  % %', SQLSTATE, SQLERRM;
END;
$$;

------------------------------------------------------------
-- T-29 ve T-12 (ikinci kısım): hediyenin iadesini yalnızca ödeyen ister; oynama süresi alıcının
------------------------------------------------------------

DO $$
BEGIN
    SET LOCAL ROLE app_player;
    PERFORM set_config('app.user_id', '910012', true);         -- Bora, hediyeyi alan
    BEGIN
        PERFORM store.request_refund(910304, 'x');
        RAISE NOTICE 'KALDI  T-29  hediyeyi alan iade isteyebildi';
        RAISE EXCEPTION USING ERRCODE = 'ZZ998';
    EXCEPTION WHEN SQLSTATE 'GS010' THEN NULL;
    END;

    PERFORM set_config('app.user_id', '910011', true);         -- Ali, ödeyen
    BEGIN
        PERFORM store.request_refund(910304, 'x');
        RAISE NOTICE 'KALDI  T-12  alıcı 150 dakika oynamışken iade talebi kabul edildi';
        RAISE EXCEPTION USING ERRCODE = 'ZZ998';
    EXCEPTION WHEN SQLSTATE 'GS007' THEN NULL;
    END;

    RAISE NOTICE 'GEÇTİ  T-29  hediyeyi alan GS010; ödeyen istese de alıcının 150 dakikası yüzünden GS007';
    RAISE EXCEPTION USING ERRCODE = 'ZZ999';
EXCEPTION
    WHEN SQLSTATE 'ZZ999' THEN NULL;
    WHEN assert_failure THEN RAISE NOTICE 'KALDI  T-29  % %', SQLSTATE, SQLERRM;
    WHEN OTHERS THEN RAISE NOTICE 'KALDI  T-29  % %', SQLSTATE, SQLERRM;
END;
$$;

------------------------------------------------------------
-- K-05: aynı kalem için ikinci talep GS013
-- (Eşzamanlı iki talepte ikinci INSERT'in unique_violation'ı da GS013'e çevrilir;
--  tek oturumda bekleyen talep kontrolü önce yakaladığı için o dal burada denenemez.)
------------------------------------------------------------

DO $$
DECLARE
    v_refund integer;
BEGIN
    SET LOCAL ROLE app_player;
    PERFORM set_config('app.user_id', '910011', true);
    v_refund := store.request_refund(910303, 'Beğenmedim');

    BEGIN
        PERFORM store.request_refund(910303, 'tekrar');
        RAISE NOTICE 'KALDI  K-05  ikinci talep kabul edildi';
        RAISE EXCEPTION USING ERRCODE = 'ZZ998';
    EXCEPTION WHEN SQLSTATE 'GS013' THEN NULL;
    END;

    RESET ROLE;   -- oyuncunun refunds tablosunu okuma yetkisi yok
    ASSERT (SELECT status FROM store.refunds WHERE refund_id = v_refund) = 'PENDING', 'talep PENDING değil';
    ASSERT (SELECT amount FROM store.refunds WHERE refund_id = v_refund) = 50, 'tutar kalem fiyatı değil';

    RAISE NOTICE 'GEÇTİ  K-05  ilk talep PENDING, ikinci talep GS013';
    RAISE EXCEPTION USING ERRCODE = 'ZZ999';
EXCEPTION
    WHEN SQLSTATE 'ZZ999' THEN NULL;
    WHEN assert_failure THEN RAISE NOTICE 'KALDI  K-05  % %', SQLSTATE, SQLERRM;
    WHEN OTHERS THEN RAISE NOTICE 'KALDI  K-05  % %', SQLSTATE, SQLERRM;
END;
$$;

------------------------------------------------------------
-- T-26 ve T-27 + K-03: fonksiyonların sahibi süper kullanıcı değilken admin onayı
-- Oyun B (kaldırılmış) iade edilir ve kaldırılmış kalır; Oyun A iade edilince DLC A1 de
-- otomatik iade edilir, oturumlar silinir, sipariş REFUNDED olur.
------------------------------------------------------------

DO $$
DECLARE
    v_ref_b integer;
    v_ref_a integer;
BEGIN
    -- Kurulum (süper kullanıcı): K-03 için fonksiyonların sahibi süper kullanıcı olmayan bir rol.
    -- Gerçek kurulumda bu rol tabloların da sahibi olur ve tablo sahibine RLS uygulanmaz;
    -- testte tabloların sahibini değiştirmek yerine bu durum BYPASSRLS ile taklit edilir.
    CREATE ROLE r_store_owner NOLOGIN BYPASSRLS;
    GRANT USAGE ON SCHEMA store TO r_store_owner;
    GRANT ALL ON ALL TABLES IN SCHEMA store TO r_store_owner;
    GRANT ALL ON ALL SEQUENCES IN SCHEMA store TO r_store_owner;
    GRANT EXECUTE ON ALL FUNCTIONS IN SCHEMA store TO r_store_owner;
    ALTER FUNCTION store.request_refund(integer, text)               OWNER TO r_store_owner;
    ALTER FUNCTION store.process_refund(integer, boolean)            OWNER TO r_store_owner;
    ALTER FUNCTION store.refund_to_wallet(integer, integer, numeric) OWNER TO r_store_owner;
    ALTER FUNCTION store.refresh_order_status(integer)               OWNER TO r_store_owner;

    SET LOCAL ROLE app_player;
    PERFORM set_config('app.user_id', '910011', true);
    v_ref_b := store.request_refund(910303, 'Kaldırılmış oyun');
    v_ref_a := store.request_refund(910301, 'Beğenmedim');

    SET LOCAL ROLE app_admin;
    PERFORM set_config('app.user_id', '910021', true);
    PERFORM store.process_refund(v_ref_b, true);
    PERFORM store.process_refund(v_ref_a, true);
    RESET ROLE;

    ASSERT (SELECT is_listed FROM store.products WHERE product_id = 910103) = false, 'T-26: ürün listeye döndü';
    ASSERT (SELECT count(*) FROM store.library WHERE player_id = 910011 AND product_id IN (910101, 910102, 910103)) = 0,
           'T-27: oyun, DLC veya Oyun B kütüphanede kaldı';
    ASSERT (SELECT count(*) FROM store.play_sessions WHERE player_id = 910011 AND game_id = 910101) = 0,
           'T-12: iade edilen oyunun oturumları silinmedi';
    ASSERT (SELECT status FROM store.refunds WHERE item_id = 910302) = 'APPROVED', 'T-27: DLC için APPROVED iade yok';
    ASSERT (SELECT wallet_balance FROM store.players WHERE user_id = 910011) = 230 + 50 + 100 + 20,
           'T-27: bakiye 400 olmalıydı';
    ASSERT (SELECT count(*) FROM store.wallet_transactions WHERE player_id = 910011 AND tx_type = 'REFUND') = 3,
           'üç REFUND hareketi olmalıydı';
    ASSERT (SELECT status FROM store.orders WHERE order_id = 910201) = 'REFUNDED', 'sipariş REFUNDED değil';
    ASSERT (SELECT wallet_balance FROM store.players WHERE user_id = 910011)
         = (SELECT sum(amount) FROM store.wallet_transactions WHERE player_id = 910011),
           'T-15: bakiye hareketlerin toplamına eşit değil';

    SET LOCAL ROLE app_admin;
    PERFORM set_config('app.user_id', '910021', true);
    BEGIN
        PERFORM store.process_refund(v_ref_a, false);
        RAISE NOTICE 'KALDI  GS008  sonuçlanmış talep tekrar karara bağlandı';
        RAISE EXCEPTION USING ERRCODE = 'ZZ998';
    EXCEPTION WHEN SQLSTATE 'GS008' THEN NULL;
    END;

    RAISE NOTICE 'GEÇTİ  T-26/T-27/K-03  süper kullanıcı olmayan sahip ile onay çalışır; DLC otomatik iade, bakiye ve sipariş durumu doğru';
    RAISE EXCEPTION USING ERRCODE = 'ZZ999';
EXCEPTION
    WHEN SQLSTATE 'ZZ999' THEN NULL;
    WHEN assert_failure THEN RAISE NOTICE 'KALDI  T-27/K-03  % %', SQLSTATE, SQLERRM;
    WHEN OTHERS THEN RAISE NOTICE 'KALDI  T-27/K-03  % %', SQLSTATE, SQLERRM;
END;
$$;

------------------------------------------------------------
-- K-04: süresinde açılmış talep, admin 14 günden sonra onaylasa da geçerlidir
------------------------------------------------------------

DO $$
DECLARE
    v_ok   integer;
    v_late integer;
BEGIN
    -- Oyun D 20 gün önce alındı: biri 10. gün (süresinde), diğeri 15. gün açılmış iki durum.
    INSERT INTO store.refunds (item_id, amount, requested_at)
    VALUES (910305, 60, now() - interval '10 days') RETURNING refund_id INTO v_ok;

    SET LOCAL ROLE app_admin;
    PERFORM set_config('app.user_id', '910021', true);
    PERFORM store.process_refund(v_ok, true);
    RESET ROLE;
    ASSERT (SELECT status FROM store.refunds WHERE refund_id = v_ok) = 'APPROVED', 'süresinde açılmış talep onaylanmadı';

    DELETE FROM store.refunds WHERE refund_id = v_ok;
    INSERT INTO store.library (player_id, product_id, item_id, acquired_at, source)
    VALUES (910011, 910105, 910305, now() - interval '20 days', 'PURCHASE');
    INSERT INTO store.refunds (item_id, amount, requested_at)
    VALUES (910305, 60, now() - interval '5 days') RETURNING refund_id INTO v_late;

    SET LOCAL ROLE app_admin;
    PERFORM set_config('app.user_id', '910021', true);
    BEGIN
        PERFORM store.process_refund(v_late, true);
        RAISE NOTICE 'KALDI  K-04  14 günden sonra açılmış talep onaylandı';
        RAISE EXCEPTION USING ERRCODE = 'ZZ998';
    EXCEPTION WHEN SQLSTATE 'GS007' THEN NULL;
    END;

    RAISE NOTICE 'GEÇTİ  K-04  14 gün kuralı talep anına göre; geç onay geçerli, geç talep GS007';
    RAISE EXCEPTION USING ERRCODE = 'ZZ999';
EXCEPTION
    WHEN SQLSTATE 'ZZ999' THEN NULL;
    WHEN assert_failure THEN RAISE NOTICE 'KALDI  K-04  % %', SQLSTATE, SQLERRM;
    WHEN OTHERS THEN RAISE NOTICE 'KALDI  K-04  % %', SQLSTATE, SQLERRM;
END;
$$;

------------------------------------------------------------
-- K-07: admin bağlantısında app.user_id ayarlı değilken view'lar çalışır
------------------------------------------------------------

DO $$
BEGIN
    SET LOCAL ROLE app_admin;
    PERFORM set_config('app.user_id', '', true);
    PERFORM count(*) FROM store.v_refund_eligibility;
    PERFORM count(*) FROM store.v_player_profile;
    PERFORM count(*) FROM store.v_publisher_sales;

    SET LOCAL ROLE app_player;
    BEGIN
        PERFORM count(*) FROM store.v_player_profile;
        RAISE NOTICE 'KALDI  K-07  oyuncu app.user_id olmadan profil view''ını okuyabildi';
        RAISE EXCEPTION USING ERRCODE = 'ZZ998';
    EXCEPTION WHEN SQLSTATE 'GS010' THEN NULL;
    END;

    RAISE NOTICE 'GEÇTİ  K-07  admin app.user_id olmadan view''ları okur; oyuncu GS010 alır';
    RAISE EXCEPTION USING ERRCODE = 'ZZ999';
EXCEPTION
    WHEN SQLSTATE 'ZZ999' THEN NULL;
    WHEN assert_failure THEN RAISE NOTICE 'KALDI  K-07  % %', SQLSTATE, SQLERRM;
    WHEN OTHERS THEN RAISE NOTICE 'KALDI  K-07  % %', SQLSTATE, SQLERRM;
END;
$$;

------------------------------------------------------------
-- friend_library: yalnızca kabul edilmiş arkadaş
------------------------------------------------------------

DO $$
BEGIN
    SET LOCAL ROLE app_player;
    PERFORM set_config('app.user_id', '910012', true);
    ASSERT (SELECT count(*) FROM store.friend_library(910011)) = 4, 'Ali''nin kütüphanesinde 4 ürün olmalıydı';

    PERFORM set_config('app.user_id', '910011', true);
    BEGIN
        PERFORM * FROM store.friend_library(910001);
        RAISE NOTICE 'KALDI  friend_library  arkadaş olmayanın kütüphanesi görüldü';
        RAISE EXCEPTION USING ERRCODE = 'ZZ998';
    EXCEPTION WHEN SQLSTATE 'GS005' THEN NULL;
    END;

    RAISE NOTICE 'GEÇTİ  friend_library  arkadaşın kütüphanesi görülür, diğerleri GS005';
    RAISE EXCEPTION USING ERRCODE = 'ZZ999';
EXCEPTION
    WHEN SQLSTATE 'ZZ999' THEN NULL;
    WHEN assert_failure THEN RAISE NOTICE 'KALDI  friend_library  % %', SQLSTATE, SQLERRM;
    WHEN OTHERS THEN RAISE NOTICE 'KALDI  friend_library  % %', SQLSTATE, SQLERRM;
END;
$$;

------------------------------------------------------------
-- S-12: v_library oyuncuya yalnızca kendi kütüphanesini, mağazadan kaldırılmış ürünlerle
-- birlikte gösterir (kütüphane ekranı, FR-06)
------------------------------------------------------------

DO $$
DECLARE
    r record;
BEGIN
    SET LOCAL ROLE app_player;
    PERFORM set_config('app.user_id', '910011', true);

    ASSERT (SELECT count(*) FROM store.v_library WHERE player_id = store.app_user_id()) = 4,
        'Ali''nin kütüphanesinde 4 ürün olmalıydı';
    -- Kullanıcı koşulu yazılmasa da view başkasının satırını göstermez
    ASSERT (SELECT count(*) FROM store.v_library) = 4, 'view başka oyuncunun satırlarını gösterdi';
    ASSERT (SELECT count(*) FROM store.v_library WHERE player_id = 910012) = 0,
        'Bora''nın kütüphanesi görüldü';

    SELECT * INTO r FROM store.v_library WHERE player_id = store.app_user_id() AND product_id = 910103;
    ASSERT r.title = 'R Oyun B' AND NOT r.is_listed, 'mağazadan kaldırılmış ürünün adı gelmedi';

    SELECT * INTO r FROM store.v_library WHERE player_id = store.app_user_id() AND product_id = 910101;
    ASSERT r.play_minutes = 50 AND r.last_played IS NOT NULL, 'Oyun A''nın oynama süresi 50 dakika olmalıydı';

    SELECT * INTO r FROM store.v_library WHERE player_id = store.app_user_id() AND product_id = 910102;
    ASSERT r.base_game_title = 'R Oyun A' AND r.play_minutes = 0 AND r.last_played IS NULL,
        'DLC satırında ana oyun adı olmalı, oynama süresi 0';

    RAISE NOTICE 'GEÇTİ  S-12  v_library yalnızca kendi kütüphanesini, kaldırılmış ürünlerin adıyla gösterir';
    RAISE EXCEPTION USING ERRCODE = 'ZZ999';
EXCEPTION
    WHEN SQLSTATE 'ZZ999' THEN NULL;
    WHEN assert_failure THEN RAISE NOTICE 'KALDI  S-12  % %', SQLSTATE, SQLERRM;
    WHEN OTHERS THEN RAISE NOTICE 'KALDI  S-12  % %', SQLSTATE, SQLERRM;
END;
$$;

------------------------------------------------------------
-- T-31: create_publisher — admin yayıncı hesabı açar; yeni hesap giriş yapabilir;
-- kullanılan ad GS016, geçersiz bilgi GS017, oyuncu çağıramaz (FR-17, S-13)
------------------------------------------------------------

DO $$
DECLARE
    v_id integer;
    r    record;
BEGIN
    SET LOCAL ROLE app_admin;
    PERFORM set_config('app.user_id', '910021', true);
    v_id := store.create_publisher('r_yeni_pub', 'R_Yeni@Test.local', 'Parola123', 'TR', '1990-01-01',
                                   ' R Yeni Stüdyo ', '9100000002', '');

    RESET ROLE;
    SELECT u.user_type, u.email, u.is_active, p.company_name, p.website, u.password_hash LIKE '$2a$08$%' AS bcrypt
      INTO r
      FROM store.users u JOIN store.publishers p USING (user_id)
     WHERE u.user_id = v_id;
    ASSERT r.user_type = 'PUBLISHER' AND r.email = 'r_yeni@test.local' AND r.is_active
           AND r.company_name = 'R Yeni Stüdyo' AND r.website IS NULL AND r.bcrypt,
        'yayıncı satırları beklendiği gibi yazılmadı';

    SET LOCAL ROLE app_auth;
    ASSERT (SELECT user_type FROM store.authenticate('r_yeni_pub', 'Parola123')) = 'PUBLISHER',
        'yeni yayıncı giriş yapamadı';
    RESET ROLE;

    SET LOCAL ROLE app_admin;
    BEGIN
        PERFORM store.create_publisher('r_yeni_pub', 'baska@test.local', 'Parola123', 'TR', '1990-01-01',
                                       'Başka', '9100000003', NULL);
        RAISE NOTICE 'KALDI  T-31  aynı kullanıcı adı kabul edildi';
        RAISE EXCEPTION USING ERRCODE = 'ZZ998';
    EXCEPTION WHEN SQLSTATE 'GS016' THEN NULL;
    END;
    BEGIN
        PERFORM store.create_publisher('r_baska', 'baska@test.local', 'Parola123', 'TR', '1990-01-01',
                                       'R Yayıncı', '9100000003', NULL);   -- şirket adı zaten var (910001)
        RAISE NOTICE 'KALDI  T-31  aynı şirket adı kabul edildi';
        RAISE EXCEPTION USING ERRCODE = 'ZZ998';
    EXCEPTION WHEN SQLSTATE 'GS016' THEN NULL;
    END;
    BEGIN
        PERFORM store.create_publisher('r_baska', 'baska@test.local', 'kisa', 'TR', '1990-01-01',
                                       'Başka', '123', NULL);
        RAISE NOTICE 'KALDI  T-31  geçersiz bilgi kabul edildi';
        RAISE EXCEPTION USING ERRCODE = 'ZZ998';
    EXCEPTION WHEN SQLSTATE 'GS017' THEN NULL;
    END;
    RESET ROLE;

    SET LOCAL ROLE app_player;
    PERFORM set_config('app.user_id', '910011', true);
    BEGIN
        PERFORM store.create_publisher('r_baska', 'baska@test.local', 'Parola123', 'TR', '1990-01-01',
                                       'Başka', '9100000004', NULL);
        RAISE NOTICE 'KALDI  T-31  oyuncu yayıncı hesabı açabildi';
        RAISE EXCEPTION USING ERRCODE = 'ZZ998';
    EXCEPTION WHEN insufficient_privilege THEN NULL;
    END;

    RAISE NOTICE 'GEÇTİ  T-31  admin yayıncı açar (bcrypt, giriş yapabilir); kullanılan ad GS016, geçersiz GS017, oyuncu 42501';
    RAISE EXCEPTION USING ERRCODE = 'ZZ999';
EXCEPTION
    WHEN SQLSTATE 'ZZ999' THEN NULL;
    WHEN assert_failure THEN RAISE NOTICE 'KALDI  T-31  % %', SQLSTATE, SQLERRM;
    WHEN OTHERS THEN RAISE NOTICE 'KALDI  T-31  % %', SQLSTATE, SQLERRM;
END;
$$;

------------------------------------------------------------
-- T-32: v_publisher_sales indirim sütunları; yayıncı yalnızca kendi satışlarını görür (FR-16)
------------------------------------------------------------

DO $$
DECLARE
    r record;
BEGIN
    -- Oyun A (910101) %20 indirimle satılmış olsun
    UPDATE store.order_items SET discount_pct = 20 WHERE item_id = 910301;

    SET LOCAL ROLE app_publisher;
    PERFORM set_config('app.user_id', '910001', true);
    SELECT sum(units_sold) AS units, sum(discounted_units) AS d_units,
           sum(gross_revenue) AS gross, sum(discounted_revenue) AS d_rev
      INTO r
      FROM store.v_publisher_sales
     WHERE publisher_id = store.app_user_id();
    ASSERT r.units = 5 AND r.d_units = 1 AND r.gross = 270 AND r.d_rev = 100,
        format('beklenen 5/1/270/100, gelen %s/%s/%s/%s', r.units, r.d_units, r.gross, r.d_rev);
    -- Kullanıcı koşulu yazılmasa da başka yayıncının satışı görünmez
    ASSERT NOT EXISTS (SELECT 1 FROM store.v_publisher_sales WHERE publisher_id <> 910001),
        'başka yayıncının satışı göründü';

    RAISE NOTICE 'GEÇTİ  T-32  indirimli adet ve gelir doğru; yayıncı yalnızca kendi satışlarını görür';
    RAISE EXCEPTION USING ERRCODE = 'ZZ999';
EXCEPTION
    WHEN SQLSTATE 'ZZ999' THEN NULL;
    WHEN assert_failure THEN RAISE NOTICE 'KALDI  T-32  % %', SQLSTATE, SQLERRM;
    WHEN OTHERS THEN RAISE NOTICE 'KALDI  T-32  % %', SQLSTATE, SQLERRM;
END;
$$;

ROLLBACK;
