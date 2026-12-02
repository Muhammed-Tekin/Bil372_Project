-- BİL372 Dijital Oyun Mağazası
-- 04_functions.sql: saklı fonksiyonlar ve değerlendirme trigger'ı
-- Çalışma sırası: 01_schema.sql ve 03_views.sql'den sonra, 02_roles.sql'den önce.
-- Spesifikasyon: docs/12-sql-spesifikasyonu.md, "04_functions.sql" bölümü.
--
-- Ortak kurallar:
-- * Para veya sahiplik değiştiren fonksiyonlar SECURITY DEFINER ve
--   SET search_path = store, pg_temp ile tanımlanır.
-- * Hiçbir fonksiyon COMMIT/ROLLBACK yapmaz; transaction'ı Java yönetir (TK-04).
-- * Kullanıcı kimliği parametre olarak alınmaz, app_user_id() ile öğrenilir.
--   app_user_id() 03_views.sql'de tanımlıdır (TK-14); burada tekrar tanımlanmaz.
-- * İş kuralı hataları GS0xx kodlarıyla verilir (docs/12, "Hata kodları").
--
-- Dosya iki bölümdür; iki kişi aynı dosyada çalıştığı için her üye yalnızca
-- kendi bölümünü değiştirir:
--   Bölüm 1 (M): authenticate, change_password, create_order, purchase_item, finalize_order
--   Bölüm 2 (T): request_refund, process_refund, deposit, record_session,
--                friend_library, değerlendirme trigger'ı, create_publisher

SET search_path TO store;

------------------------------------------------------------
-- BÖLÜM 1 (M): kimlik doğrulama ve satın alma
------------------------------------------------------------

-- authenticate: kullanıcı adı ve parolayı doğrular; pasif hesaplar giriş yapamaz.
-- Yalnızca app_auth rolüne EXECUTE yetkisi verilir (02_roles.sql).
-- crypt() pgcrypto'dan gelir; 01_schema.sql eklentiyi store şemasına kurar.
CREATE OR REPLACE FUNCTION authenticate(p_username text, p_password text)
RETURNS TABLE (user_id integer, user_type text)
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = store, pg_temp
AS $$
DECLARE
    v_user users%ROWTYPE;
BEGIN
    SELECT u.* INTO v_user
      FROM users u
     WHERE u.username = p_username;

    -- Kullanıcı yok, pasif veya parola yanlış: hepsine aynı hata (hangisi olduğu söylenmez)
    IF NOT FOUND
       OR NOT v_user.is_active
       OR v_user.password_hash <> crypt(p_password, v_user.password_hash) THEN
        RAISE EXCEPTION 'Kullanıcı adı veya parola hatalı'
            USING ERRCODE = 'GS011';
    END IF;

    RETURN QUERY SELECT v_user.user_id, v_user.user_type::text;
END;
$$;

-- change_password: oturumdaki kullanıcı kendi parolasını değiştirir (Ayarlar, FR-21; M, 28 Kasım).
-- Kullanıcı app_user_id()'den alınır; başkasının parolası değiştirilemez. Mevcut parola yanlışsa
-- GS018; yeni parola 8 karakterden kısa, 72 karakterden uzun (bcrypt yalnızca ilk 72 baytı
-- kullanır) ya da mevcut parolayla aynıysa GS019. Satır FOR UPDATE ile kilitlenir; aynı anda
-- iki değişiklik birbirini ezmez. Üç grup role de EXECUTE verilir (02_roles.sql).
CREATE OR REPLACE FUNCTION change_password(p_old text, p_new text)
RETURNS void
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = store, pg_temp
AS $$
DECLARE
    v_user integer := app_user_id();
    v_hash text;
BEGIN
    SELECT password_hash INTO v_hash
      FROM users
     WHERE user_id = v_user AND is_active
       FOR UPDATE;

    IF NOT FOUND OR p_old IS NULL OR v_hash <> crypt(p_old, v_hash) THEN
        RAISE EXCEPTION 'Mevcut parola hatalı'
            USING ERRCODE = 'GS018';
    END IF;

    IF p_new IS NULL OR length(p_new) < 8 OR octet_length(p_new) > 72 OR p_new = p_old THEN
        RAISE EXCEPTION 'Yeni parola en az 8 karakter olmalı ve mevcut paroladan farklı olmalı'
            USING ERRCODE = 'GS019';
    END IF;

    UPDATE users
       SET password_hash = crypt(p_new, gen_salt('bf', 8))
     WHERE user_id = v_user;
END;
$$;

-- create_order: oturumdaki oyuncu için boş bir sipariş açar. Döndürür: order_id
-- order_date = now() = transaction'ın başlangıç zamanı. purchase_item ve
-- finalize_order bunu kullanarak siparişin aynı transaction'da açıldığını
-- doğrular (GS014); böylece sepet tek transaction'da tamamlanmak zorundadır (TK-04).
CREATE OR REPLACE FUNCTION create_order()
RETURNS integer
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = store, pg_temp
AS $$
DECLARE
    v_user     integer := app_user_id();
    v_order_id integer;
BEGIN
    IF NOT EXISTS (SELECT 1 FROM players WHERE user_id = v_user) THEN
        RAISE EXCEPTION 'Sipariş yalnızca oyuncu hesabıyla verilebilir'
            USING ERRCODE = 'GS010';
    END IF;

    INSERT INTO orders (buyer_id, order_date, total_amount, status)
    VALUES (v_user, now(), 0, 'COMPLETED')
    RETURNING order_id INTO v_order_id;

    RETURN v_order_id;
END;
$$;

-- purchase_item: sepetteki bir ürünü siparişe ekler, bakiyeden düşer ve ürünü
-- alıcının kütüphanesine yazar. p_recipient_id NULL ise alıcı = ödeyen.
-- Döndürür: item_id. Adımlar docs/12'deki sırayla.
CREATE OR REPLACE FUNCTION purchase_item(p_order_id     integer,
                                         p_product_id   integer,
                                         p_recipient_id integer DEFAULT NULL)
RETURNS integer
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = store, pg_temp
AS $$
DECLARE
    v_user      integer := app_user_id();
    v_recipient integer := COALESCE(p_recipient_id, app_user_id());
    v_order     orders%ROWTYPE;
    v_product   products%ROWTYPE;
    v_balance   numeric(10,2);
    v_base_game integer;
    v_pct       smallint;
    v_price     numeric(8,2);
    v_item_id   integer;
BEGIN
    -- 1. Sipariş bu oyuncuya ait ve bu transaction'da açılmış olmalı
    SELECT * INTO v_order FROM orders WHERE order_id = p_order_id;
    IF NOT FOUND OR v_order.buyer_id <> v_user THEN
        RAISE EXCEPTION 'Bu sipariş size ait değil'
            USING ERRCODE = 'GS010';
    END IF;
    IF v_order.order_date <> now()::timestamp THEN
        RAISE EXCEPTION 'Bu sipariş kapanmış; yeni bir sipariş açın'
            USING ERRCODE = 'GS014';
    END IF;

    -- 2. Ödeyenin bakiye satırını kilitle (TK-05); eşzamanlı satın alma burada bekler
    SELECT wallet_balance INTO v_balance
      FROM players
     WHERE user_id = v_user
       FOR UPDATE;

    -- 3. Ürün var ve satışta olmalı
    SELECT * INTO v_product FROM products WHERE product_id = p_product_id;
    IF NOT FOUND OR NOT v_product.is_listed THEN
        RAISE EXCEPTION 'Ürün satışta değil: %', p_product_id
            USING ERRCODE = 'GS004';
    END IF;

    -- 4. Hediye yalnızca kabul edilmiş arkadaşa (BR-16, S-09)
    IF v_recipient <> v_user AND NOT EXISTS (
        SELECT 1
          FROM friendships f
         WHERE f.status = 'ACCEPTED'
           AND f.user_a = LEAST(v_user, v_recipient)
           AND f.user_b = GREATEST(v_user, v_recipient)
    ) THEN
        RAISE EXCEPTION 'Hediye yalnızca arkadaşa gönderilebilir'
            USING ERRCODE = 'GS005';
    END IF;

    -- 5. Alıcı ürüne zaten sahip olmamalı (BR-01)
    IF EXISTS (SELECT 1 FROM library
                WHERE player_id = v_recipient AND product_id = p_product_id) THEN
        RAISE EXCEPTION 'Ürün zaten kütüphanede'
            USING ERRCODE = 'GS002';
    END IF;

    -- 6. DLC ise ana oyun alıcının kütüphanesinde olmalı (BR-03).
    --    Aynı siparişte önce eklenen ana oyun da sayılır: 9. adımda kütüphaneye yazıldı.
    IF v_product.product_type = 'DLC' THEN
        SELECT base_game_id INTO v_base_game FROM dlcs WHERE product_id = p_product_id;
        IF NOT EXISTS (SELECT 1 FROM library
                        WHERE player_id = v_recipient AND product_id = v_base_game) THEN
            RAISE EXCEPTION 'DLC için önce ana oyuna sahip olunmalı'
                USING ERRCODE = 'GS003';
        END IF;
    END IF;

    -- 7. Ödenen fiyat: aktif indirim varsa indirimli (EXCLUDE sayesinde en fazla bir tane)
    SELECT d.percent INTO v_pct
      FROM discounts d
     WHERE d.product_id = p_product_id
       AND d.start_at <= now()
       AND now() < d.end_at;
    v_pct := COALESCE(v_pct, 0);
    v_price := CASE
                   WHEN v_pct = 0 THEN v_product.base_price
                   ELSE round(v_product.base_price * (100 - v_pct) / 100.0, 2)
               END;

    IF v_balance < v_price THEN
        RAISE EXCEPTION 'Bakiye yetersiz (bakiye %, fiyat %)', v_balance, v_price
            USING ERRCODE = 'GS001';
    END IF;

    -- 8. Bakiyeden düş (PURCHASE hareketini finalize_order yazar)
    UPDATE players
       SET wallet_balance = wallet_balance - v_price
     WHERE user_id = v_user;

    -- 9. Sipariş kalemi ve alıcının kütüphane satırı
    INSERT INTO order_items (order_id, product_id, recipient_id, unit_price, discount_pct)
    VALUES (p_order_id, p_product_id, v_recipient, v_price, v_pct)
    RETURNING item_id INTO v_item_id;

    BEGIN
        INSERT INTO library (player_id, product_id, item_id, acquired_at, source)
        VALUES (v_recipient, p_product_id, v_item_id, now(),
                CASE WHEN v_recipient = v_user THEN 'PURCHASE' ELSE 'GIFT' END);
    EXCEPTION WHEN unique_violation THEN
        -- 5. adımdan sonra başka bir transaction aynı ürünü aynı alıcıya verdiyse
        RAISE EXCEPTION 'Ürün zaten kütüphanede'
            USING ERRCODE = 'GS002';
    END;

    -- 10. Alıcının istek listesindeki aynı ürün artık gereksiz (BR-19); hediyede de
    --     alıcının satırı silinir. Oyuncu başkasının satırını silemediği için burada.
    DELETE FROM wishlist
     WHERE player_id = v_recipient AND product_id = p_product_id;

    RETURN v_item_id;
END;
$$;

-- finalize_order: siparişin toplamını yazar ve tek bir PURCHASE hareketi ekler.
-- Bakiye purchase_item'da düşüldüğü için burada tekrar düşülmez. Döndürür: toplam
CREATE OR REPLACE FUNCTION finalize_order(p_order_id integer)
RETURNS numeric
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = store, pg_temp
AS $$
DECLARE
    v_user  integer := app_user_id();
    v_order orders%ROWTYPE;
    v_count integer;
    v_total numeric(10,2);
BEGIN
    SELECT * INTO v_order FROM orders WHERE order_id = p_order_id FOR UPDATE;
    IF NOT FOUND OR v_order.buyer_id <> v_user THEN
        RAISE EXCEPTION 'Bu sipariş size ait değil'
            USING ERRCODE = 'GS010';
    END IF;

    -- Başka bir transaction'da açılmış ya da zaten tamamlanmış sipariş
    IF v_order.order_date <> now()::timestamp
       OR EXISTS (SELECT 1 FROM wallet_transactions
                   WHERE order_id = p_order_id AND tx_type = 'PURCHASE') THEN
        RAISE EXCEPTION 'Bu sipariş kapanmış; yeni bir sipariş açın'
            USING ERRCODE = 'GS014';
    END IF;

    SELECT count(*), COALESCE(sum(unit_price), 0)
      INTO v_count, v_total
      FROM order_items
     WHERE order_id = p_order_id;

    IF v_count = 0 THEN
        RAISE EXCEPTION 'Sepet boş'
            USING ERRCODE = 'GS006';
    END IF;

    UPDATE orders SET total_amount = v_total WHERE order_id = p_order_id;

    -- Ücretsiz ürünlerden oluşan siparişte hareket yazılmaz (amount <> 0 kısıtı)
    IF v_total > 0 THEN
        INSERT INTO wallet_transactions (player_id, order_id, amount, tx_type)
        VALUES (v_user, p_order_id, -v_total, 'PURCHASE');
    END IF;

    RETURN v_total;
END;
$$;


------------------------------------------------------------
-- BÖLÜM 2 (T): iade, cüzdan, oturum, arkadaş kütüphanesi, değerlendirme kuralı
------------------------------------------------------------

-- Yardımcı: siparişin durumunu iade edilmiş kalem sayısına göre günceller.
-- Bütün kalemler APPROVED iade edildiyse REFUNDED, bir kısmıysa PARTIALLY_REFUNDED.
-- Yalnızca process_refund içinden çağrılır; rollere EXECUTE yetkisi verilmez.
CREATE OR REPLACE FUNCTION refresh_order_status(p_order_id integer)
RETURNS void
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = store, pg_temp
AS $$
DECLARE
    v_total    integer;
    v_refunded integer;
BEGIN
    SELECT count(*),
           count(*) FILTER (WHERE r.status = 'APPROVED')
      INTO v_total, v_refunded
      FROM order_items oi
      LEFT JOIN refunds r ON r.item_id = oi.item_id
     WHERE oi.order_id = p_order_id;

    UPDATE orders
       SET status = CASE
                        WHEN v_refunded = 0       THEN 'COMPLETED'
                        WHEN v_refunded = v_total THEN 'REFUNDED'
                        ELSE 'PARTIALLY_REFUNDED'
                    END
     WHERE order_id = p_order_id;
END;
$$;

-- Yardımcı: ödeyenin bakiyesine iade tutarını ekler ve REFUND hareketi yazar.
-- Tutar 0 ise (ücretsiz fiyatlı kalem) hareket yazılmaz, çünkü amount <> 0 kısıtı var.
CREATE OR REPLACE FUNCTION refund_to_wallet(p_player_id integer, p_order_id integer, p_amount numeric)
RETURNS void
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = store, pg_temp
AS $$
BEGIN
    IF p_amount <= 0 THEN
        RETURN;
    END IF;

    -- Bakiye satırı kilitlenir (TK-05); aynı oyuncunun eşzamanlı satın alması bekler
    PERFORM 1 FROM players WHERE user_id = p_player_id FOR UPDATE;

    UPDATE players
       SET wallet_balance = wallet_balance + p_amount
     WHERE user_id = p_player_id;

    INSERT INTO wallet_transactions (player_id, order_id, amount, tx_type)
    VALUES (p_player_id, p_order_id, p_amount, 'REFUND');
END;
$$;

-- request_refund: oyuncu (ödeyen) bir sipariş kalemi için iade talebi oluşturur.
-- Döndürür: refund_id
CREATE OR REPLACE FUNCTION request_refund(p_item_id integer, p_reason text)
RETURNS integer
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = store, pg_temp
AS $$
DECLARE
    v_user      integer := app_user_id();
    v_elig      record;
    v_refund_id integer;
BEGIN
    -- Filtresiz iç view: sahiplik kontrolü aşağıda açıkça yapılır (K-03)
    SELECT item_id, buyer_id, paid_amount, refund_id, refund_status, is_eligible
      INTO v_elig
      FROM v_refund_eligibility_all
     WHERE item_id = p_item_id;

    -- İadeyi yalnızca ödeyen ister; hediyeyi alan isteyemez (BR-18, S-08)
    IF NOT FOUND OR v_elig.buyer_id <> v_user THEN
        RAISE EXCEPTION 'Bu sipariş kalemi size ait değil'
            USING ERRCODE = 'GS010';
    END IF;

    IF v_elig.refund_status = 'PENDING' THEN
        RAISE EXCEPTION 'Bu kalem için zaten bekleyen bir iade talebi var'
            USING ERRCODE = 'GS013';
    END IF;

    IF NOT v_elig.is_eligible THEN
        RAISE EXCEPTION 'İade koşulları sağlanmıyor (2 saat / 14 gün)'
            USING ERRCODE = 'GS007';
    END IF;

    -- Aynı kalem için eşzamanlı iki talepte ikincisi UNIQUE (item_id) kısıtına takılır;
    -- ham 23505 yerine anlamlı hata verilir (K-05)
    BEGIN
        INSERT INTO refunds (item_id, reason, amount)
        VALUES (p_item_id, p_reason, v_elig.paid_amount)
        RETURNING refund_id INTO v_refund_id;
    EXCEPTION WHEN unique_violation THEN
        RAISE EXCEPTION 'Bu kalem için zaten bekleyen bir iade talebi var'
            USING ERRCODE = 'GS013';
    END;

    RETURN v_refund_id;
END;
$$;

-- process_refund: admin bekleyen bir iade talebini onaylar veya reddeder.
-- Yalnızca admin_role'e EXECUTE yetkisi verilir (02_roles.sql).
CREATE OR REPLACE FUNCTION process_refund(p_refund_id integer, p_approve boolean)
RETURNS void
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = store, pg_temp
AS $$
DECLARE
    v_admin   integer := app_user_id();
    v_refund  refunds%ROWTYPE;
    v_item    record;
    v_elig    record;
    v_dlc     record;
BEGIN
    -- 1. Talebi kilitle; PENDING değilse GS008
    SELECT * INTO v_refund
      FROM refunds
     WHERE refund_id = p_refund_id
       FOR UPDATE;

    IF NOT FOUND THEN
        RAISE EXCEPTION 'İade talebi bulunamadı: %', p_refund_id
            USING ERRCODE = 'no_data_found';
    END IF;

    IF v_refund.status <> 'PENDING' THEN
        RAISE EXCEPTION 'Bu talep zaten sonuçlandırılmış'
            USING ERRCODE = 'GS008';
    END IF;

    -- 2. Red
    IF NOT p_approve THEN
        UPDATE refunds
           SET status = 'REJECTED', decided_at = now(), decided_by = v_admin
         WHERE refund_id = p_refund_id;
        RETURN;
    END IF;

    -- 3. Onay: uygunluğu tekrar kontrol et. is_listed bakılmaz (BR-13).
    --    Filtresiz iç view kullanılır (K-03). 14 gün kuralı talebin açıldığı ana göre
    --    değerlendirilir; admin geç onaylasa da süresinde açılmış talep geçerlidir (K-04).
    --    Oynama süresi ve sahiplik onay anındaki duruma göre kontrol edilir: talepten
    --    sonra oynanan süre de sayılır.
    SELECT owned, play_minutes, order_date INTO v_elig
      FROM v_refund_eligibility_all
     WHERE item_id = v_refund.item_id;

    IF NOT (COALESCE(v_elig.owned, false)
            AND v_elig.play_minutes < 120
            AND v_refund.requested_at <= v_elig.order_date + interval '14 days') THEN
        RAISE EXCEPTION 'İade koşulları sağlanmıyor (2 saat / 14 gün)'
            USING ERRCODE = 'GS007';
    END IF;

    SELECT oi.item_id, oi.order_id, oi.product_id, oi.recipient_id,
           o.buyer_id, p.product_type
      INTO v_item
      FROM order_items oi
      JOIN orders   o ON o.order_id = oi.order_id
      JOIN products p ON p.product_id = oi.product_id
     WHERE oi.item_id = v_refund.item_id;

    -- 4. Para ödeyene döner (hediyede de ödeyene, BR-18)
    PERFORM refund_to_wallet(v_item.buyer_id, v_item.order_id, v_refund.amount);

    -- 5. Ürün alıcının kütüphanesinden çıkar; CASCADE ile o oyunun
    --    oturumları ve başarımları da silinir (BR-14, TK-13)
    DELETE FROM library
     WHERE player_id = v_item.recipient_id
       AND product_id = v_item.product_id;

    -- 6. Ürün oyunsa alıcının bu oyuna ait DLC'leri de çıkar (BR-17, S-07)
    IF v_item.product_type = 'GAME' THEN
        FOR v_dlc IN
            SELECT l.product_id, l.source, l.item_id,
                   oi.order_id, oi.unit_price, o.buyer_id
              FROM library l
              JOIN dlcs d ON d.product_id = l.product_id
              LEFT JOIN order_items oi ON oi.item_id = l.item_id
              LEFT JOIN orders      o  ON o.order_id = oi.order_id
             WHERE l.player_id = v_item.recipient_id
               AND d.base_game_id = v_item.product_id
        LOOP
            -- Satın alınmış DLC: otomatik APPROVED iade + para iadesi.
            -- 2 saat / 14 gün kuralı aranmaz. Daha önce açılmış bir talep varsa
            -- o kayıt onaylanır (refunds.item_id UNIQUE).
            IF v_dlc.source = 'PURCHASE' AND v_dlc.item_id IS NOT NULL THEN
                INSERT INTO refunds (item_id, status, reason, amount, decided_at, decided_by)
                VALUES (v_dlc.item_id, 'APPROVED', 'Ana oyun iadesi',
                        v_dlc.unit_price, now(), v_admin)
                ON CONFLICT (item_id) DO UPDATE
                   SET status     = 'APPROVED',
                       reason     = 'Ana oyun iadesi',
                       amount     = EXCLUDED.amount,
                       decided_at = now(),
                       decided_by = v_admin;

                PERFORM refund_to_wallet(v_dlc.buyer_id, v_dlc.order_id, v_dlc.unit_price);
            END IF;

            -- Hediye (GIFT) veya ücretsiz (FREE) DLC yalnızca kütüphaneden çıkar;
            -- hediye edenin parası iade edilmez (bilinçli basitleştirme).
            DELETE FROM library
             WHERE player_id = v_item.recipient_id
               AND product_id = v_dlc.product_id;

            IF v_dlc.order_id IS NOT NULL AND v_dlc.source = 'PURCHASE' THEN
                PERFORM refresh_order_status(v_dlc.order_id);
            END IF;
        END LOOP;
    END IF;

    -- 7. Talebi onayla ve siparişin durumunu güncelle
    UPDATE refunds
       SET status = 'APPROVED', decided_at = now(), decided_by = v_admin
     WHERE refund_id = p_refund_id;

    PERFORM refresh_order_status(v_item.order_id);
END;
$$;

-- deposit: oyuncunun cüzdanına bakiye yükler. Döndürür: yeni bakiye
CREATE OR REPLACE FUNCTION deposit(p_amount numeric)
RETURNS numeric
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = store, pg_temp
AS $$
DECLARE
    v_user    integer := app_user_id();
    v_amount  numeric(10,2) := round(p_amount, 2);
    v_balance numeric(10,2);
BEGIN
    IF v_amount IS NULL OR v_amount <= 0 OR v_amount > 5000 THEN
        RAISE EXCEPTION 'Yükleme tutarı 0''dan büyük ve en fazla 5.000 olmalı'
            USING ERRCODE = 'GS012';
    END IF;

    UPDATE players
       SET wallet_balance = wallet_balance + v_amount
     WHERE user_id = v_user
    RETURNING wallet_balance INTO v_balance;

    IF NOT FOUND THEN
        RAISE EXCEPTION 'Bakiye yalnızca oyuncu hesabına yüklenebilir'
            USING ERRCODE = 'GS010';
    END IF;

    INSERT INTO wallet_transactions (player_id, order_id, amount, tx_type)
    VALUES (v_user, NULL, v_amount, 'DEPOSIT');

    RETURN v_balance;
END;
$$;

-- record_session: biten bir oyun oturumunu tek seferde yazar. Döndürür: session_id
-- Kütüphane kontrolü play_sessions üzerindeki bileşik FK ile yapılır (BR-04a);
-- oyuncu oyuna sahip değilse 23503 (foreign_key_violation) hatası oluşur.
CREATE OR REPLACE FUNCTION record_session(p_game_id integer, p_start timestamp, p_end timestamp)
RETURNS bigint
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = store, pg_temp
AS $$
DECLARE
    v_user        integer := app_user_id();
    v_acquired_at timestamp;
    v_session_id  bigint;
BEGIN
    -- Gelecek tarihli veya oyun edinilmeden önce başlayan oturum kaydedilemez (K-06).
    -- Oyuncu oyuna sahip değilse v_acquired_at NULL kalır ve INSERT'teki bileşik FK
    -- 23503 (foreign_key_violation) verir; davranış öncekiyle aynıdır.
    SELECT acquired_at INTO v_acquired_at
      FROM library
     WHERE player_id = v_user
       AND product_id = p_game_id;

    -- clock_timestamp(): transaction başlangıcı değil gerçek saat; 1 dakika pay, uygulama
    -- ile sunucu saati arasındaki küçük farklar için
    IF p_end > clock_timestamp() + interval '1 minute' OR p_start < v_acquired_at THEN
        RAISE EXCEPTION 'Oturum zamanı geçersiz (gelecek tarihli veya oyun edinilmeden önce)'
            USING ERRCODE = 'GS015';
    END IF;

    INSERT INTO play_sessions (player_id, game_id, start_time, end_time)
    VALUES (v_user, p_game_id, p_start, p_end)
    RETURNING session_id INTO v_session_id;

    RETURN v_session_id;
END;
$$;

-- friend_library: kabul edilmiş bir arkadaşın kütüphanesini döndürür (FR-09).
-- Arkadaş değilse GS005.
CREATE OR REPLACE FUNCTION friend_library(p_friend_id integer)
RETURNS TABLE (
    product_id    integer,
    title         text,
    product_type  text,
    acquired_at   timestamp,
    play_minutes  bigint
)
LANGUAGE plpgsql
STABLE
SECURITY DEFINER
SET search_path = store, pg_temp
AS $$
DECLARE
    v_user integer := app_user_id();
BEGIN
    IF NOT EXISTS (
        SELECT 1
          FROM friendships f
         WHERE f.status = 'ACCEPTED'
           AND f.user_a = LEAST(v_user, p_friend_id)
           AND f.user_b = GREATEST(v_user, p_friend_id)
    ) THEN
        RAISE EXCEPTION 'Bu oyuncu arkadaşınız değil'
            USING ERRCODE = 'GS005';
    END IF;

    RETURN QUERY
    SELECT l.product_id,
           p.title::text,
           p.product_type::text,
           l.acquired_at,
           (SELECT COALESCE(round(sum(EXTRACT(EPOCH FROM (s.end_time - s.start_time))) / 60), 0)::bigint
              FROM play_sessions s
             WHERE s.player_id = l.player_id
               AND s.game_id = l.product_id)
      FROM library l
      JOIN products p ON p.product_id = l.product_id
     WHERE l.player_id = p_friend_id
     ORDER BY p.product_type DESC, p.title;
END;
$$;

-- Değerlendirme kuralı (BR-04b): oyuncu oyuna sahip olmalı ve toplam en az
-- 60 dakika oynamış olmalı; değilse GS009.
-- Ek güvenlik: app.user_id ayarlıysa (uygulama bağlantısı) oyuncu yalnızca kendi
-- adına değerlendirme yazabilir; admin hariç. Değilse GS010.
-- Veri yüklenirken devre dışı bırakılır (docs/13, load.sql).
CREATE OR REPLACE FUNCTION reviews_rules()
RETURNS trigger
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = store, pg_temp
AS $$
DECLARE
    v_setting text := current_setting('app.user_id', true);
    v_minutes numeric;
BEGIN
    IF NEW.player_id IS NULL THEN
        RETURN NEW;
    END IF;

    IF v_setting IS NOT NULL AND btrim(v_setting) <> ''
       AND NEW.player_id <> v_setting::integer
       AND NOT EXISTS (
           SELECT 1 FROM admins WHERE user_id = v_setting::integer
       ) THEN
        RAISE EXCEPTION 'Başka bir oyuncu adına değerlendirme yazılamaz'
            USING ERRCODE = 'GS010';
    END IF;

    IF NOT EXISTS (
        SELECT 1 FROM library
         WHERE player_id = NEW.player_id
           AND product_id = NEW.game_id
    ) THEN
        RAISE EXCEPTION 'Değerlendirme için oyuna sahip olmalısınız'
            USING ERRCODE = 'GS009';
    END IF;

    SELECT COALESCE(sum(EXTRACT(EPOCH FROM (end_time - start_time))) / 60, 0)
      INTO v_minutes
      FROM play_sessions
     WHERE player_id = NEW.player_id
       AND game_id = NEW.game_id;

    IF v_minutes < 60 THEN
        RAISE EXCEPTION 'Değerlendirme için oyunu en az 1 saat oynamış olmalısınız'
            USING ERRCODE = 'GS009';
    END IF;

    RETURN NEW;
END;
$$;

DROP TRIGGER IF EXISTS trg_reviews_rules ON reviews;
CREATE TRIGGER trg_reviews_rules
    BEFORE INSERT OR UPDATE OF player_id, game_id ON reviews
    FOR EACH ROW
    EXECUTE FUNCTION reviews_rules();

-- create_publisher: admin yeni bir yayıncı hesabı açar (FR-17). Döndürür: user_id
-- users ve publishers satırları birlikte yazılır (fonksiyon tek ifade olduğu için atomik).
-- Parola pgcrypto ile hash'lenir; giriş rolleri crypt()'i doğrudan çağıramadığı için
-- (02_roles.sql bütün fonksiyonlarda PUBLIC yetkisini kaldırıyor) bu iş burada yapılır.
-- Yalnızca admin_role'e EXECUTE verilir; ayrıca çağıranın admins tablosunda olduğu
-- app_user_id() ile kontrol edilir (GS010).
-- Geçersiz bilgi GS017; kullanıcı adı, e-posta, şirket adı veya vergi no kullanılıyorsa GS016.
CREATE OR REPLACE FUNCTION create_publisher(p_username   text,
                                            p_email      text,
                                            p_password   text,
                                            p_country    text,
                                            p_birth_date date,
                                            p_company    text,
                                            p_tax_no     text,
                                            p_website    text)
RETURNS integer
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = store, pg_temp
AS $$
DECLARE
    v_admin   integer := app_user_id();
    v_user_id integer;
BEGIN
    IF NOT EXISTS (SELECT 1 FROM admins WHERE user_id = v_admin) THEN
        RAISE EXCEPTION 'Yayıncı hesabını yalnızca admin açabilir'
            USING ERRCODE = 'GS010';
    END IF;

    IF p_username IS NULL OR p_username !~ '^[A-Za-z0-9_.]{3,30}$'
       OR p_email IS NULL OR p_email !~ '^[^@\s]+@[^@\s]+\.[^@\s]+$' OR length(p_email) > 100
       OR p_password IS NULL OR length(p_password) < 8
       OR p_country IS NULL OR p_country !~ '^[A-Z]{2}$'
       OR p_birth_date IS NULL OR p_birth_date > CURRENT_DATE - interval '18 years'
       OR p_company IS NULL OR length(btrim(p_company)) NOT BETWEEN 2 AND 100
       OR p_tax_no IS NULL OR p_tax_no !~ '^[0-9]{10}$'
       OR length(p_website) > 200 THEN
        RAISE EXCEPTION 'Yayıncı bilgileri geçersiz'
            USING ERRCODE = 'GS017';
    END IF;

    BEGIN
        INSERT INTO users (username, email, password_hash, country, birth_date, user_type)
        VALUES (p_username, lower(p_email), crypt(p_password, gen_salt('bf', 8)),
                p_country, p_birth_date, 'PUBLISHER')
        RETURNING user_id INTO v_user_id;

        INSERT INTO publishers (user_id, company_name, tax_no, website)
        VALUES (v_user_id, btrim(p_company), p_tax_no, NULLIF(btrim(p_website), ''));
    EXCEPTION WHEN unique_violation THEN
        RAISE EXCEPTION 'Kullanıcı adı, e-posta, şirket adı veya vergi no zaten kullanılıyor'
            USING ERRCODE = 'GS016';
    END;

    RETURN v_user_id;
END;
$$;
